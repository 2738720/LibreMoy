package dev.libremoy.companion.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dagger.hilt.android.AndroidEntryPoint
import dev.libremoy.companion.ble.BleConnectionState
import dev.libremoy.companion.ble.CrrepaBleManager
import dev.libremoy.companion.ble.protocol.CrrepaProtocolCodec
import dev.libremoy.companion.data.local.dao.HealthDao
import dev.libremoy.companion.data.prefs.AppPreferences
import dev.libremoy.companion.data.remote.GeminiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

@AndroidEntryPoint
class SmartNotificationListenerService : NotificationListenerService() {

    @Inject lateinit var bleManager: CrrepaBleManager
    @Inject lateinit var dao: HealthDao
    @Inject lateinit var prefs: AppPreferences
    @Inject lateinit var geminiClient: GeminiClient

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pendingBatches = ConcurrentHashMap<String, MutableList<String>>()
    private val batchJobs = ConcurrentHashMap<String, Job>()

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (sbn.packageName == packageName) return
        if (bleManager.connectionState.value != BleConnectionState.READY) return

        val extras = sbn.notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        // Turn-by-Turn Navigation Relay for Google Maps / Waze
        if (prefs.navRelayEnabled && isNavigationPackage(sbn.packageName)) {
            val navText = formatTurnByTurn(title, text)
            if (navText.isNotBlank()) {
                pushToWatch("Nav", navText, appType = 1)
                return
            }
        }

        scope.launch {
            val rule = dao.getNotificationRule(sbn.packageName) ?: return@launch
            if (!rule.enabled) return@launch

            val combinedLower = "$title $text".lowercase()
            if (rule.keywordBlacklist.isNotBlank()) {
                val blocked = rule.keywordBlacklist.split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }
                if (blocked.any { combinedLower.contains(it) }) return@launch
            }
            if (rule.keywordWhitelist.isNotBlank()) {
                val allowed = rule.keywordWhitelist.split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }
                if (allowed.isNotEmpty() && allowed.none { combinedLower.contains(it) }) return@launch
            }

            if (prefs.geminiBatchEnabled && geminiClient.isConfigured()) {
                enqueueGeminiBatch(sbn.packageName, rule.appLabel, "$title: $text")
            } else {
                pushToWatch(title.ifBlank { rule.appLabel }, text, appType = mapAppType(sbn.packageName))
            }
        }
    }

    private fun enqueueGeminiBatch(pkg: String, appLabel: String, line: String) {
        val list = pendingBatches.getOrPut(pkg) { mutableListOf() }
        synchronized(list) { list.add(line) }
        if (batchJobs[pkg]?.isActive == true) return

        batchJobs[pkg] = scope.launch {
            delay(prefs.geminiBatchWindowSec * 1000L)
            val snapshot = synchronized(list) {
                val copy = list.toList()
                list.clear()
                copy
            }
            if (snapshot.isEmpty()) return@launch
            val maxBytes = bleManager.capabilities.value.maxMessageBytes
            if (snapshot.size == 1) {
                pushToWatch(appLabel, snapshot.first(), mapAppType(pkg))
            } else {
                val summary = geminiClient.summarizeNotifications(appLabel, snapshot, maxBytes)
                    ?: "${snapshot.size} msgs: ${snapshot.last()}"
                pushToWatch(appLabel, summary, mapAppType(pkg))
            }
        }
    }

    private fun pushToWatch(title: String, body: String, appType: Int) {
        val maxBytes = bleManager.capabilities.value.maxMessageBytes
        val pkt = CrrepaProtocolCodec.buildNotification(
            appType = appType,
            title = title,
            body = body,
            maxBodyBytes = maxBytes,
            mtu = bleManager.currentMtu()
        )
        bleManager.sendCommandAsync(pkt, "Notif: $title")
    }

    private fun isNavigationPackage(pkg: String): Boolean =
        pkg == "com.google.android.apps.maps" || pkg == "com.waze"

    private fun formatTurnByTurn(title: String, text: String): String {
        val raw = "$title $text"
            .replace(Regex("Turn left", RegexOption.IGNORE_CASE), "LEFT")
            .replace(Regex("Turn right", RegexOption.IGNORE_CASE), "RIGHT")
            .replace(Regex("Continue onto", RegexOption.IGNORE_CASE), "CONT")
            .replace(Regex("Arrive at", RegexOption.IGNORE_CASE), "ARRIVE")
            .replace(Regex("\\s+"), " ")
            .trim()
        return raw.take(120)
    }

    private fun mapAppType(pkg: String): Int = when {
        pkg.contains("mms") || pkg.contains("messaging") -> 1
        pkg.contains("whatsapp") -> 3
        pkg.contains("facebook") || pkg.contains("orca") -> 4
        pkg.contains("twitter") || pkg.contains("x.") -> 5
        pkg.contains("instagram") -> 7
        else -> 1
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

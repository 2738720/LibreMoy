package dev.libremoy.companion.data.health

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dev.libremoy.companion.ble.BleConnectionState
import dev.libremoy.companion.ble.CrrepaBleManager
import dev.libremoy.companion.ble.protocol.CrrepaProtocolCodec
import dev.libremoy.companion.data.prefs.AppPreferences
import dev.libremoy.companion.data.remote.GeminiClient
import dev.libremoy.companion.data.remote.OpenMeteoClient
import java.util.Calendar

@HiltWorker
class HealthSyncWorker @AssistedInject constructor(
    @Assisted private val context: Context,
    @Assisted params: WorkerParameters,
    private val healthConnectManager: HealthConnectManager,
    private val prefs: AppPreferences,
    private val bleManager: CrrepaBleManager,
    private val openMeteoClient: OpenMeteoClient,
    private val geminiClient: GeminiClient
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (healthConnectManager.isAvailable() && healthConnectManager.hasAllPermissions()) {
            healthConnectManager.syncAll()
        }

        // Optional Morning AI Briefing (between 6 AM and 10 AM, once per day)
        if (prefs.morningBriefingEnabled && geminiClient.isConfigured() &&
            bleManager.connectionState.value == BleConnectionState.READY
        ) {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            if (hour in 6..10) {
                val weather = openMeteoClient.fetchWeather(prefs.weatherCity, prefs.weatherLat, prefs.weatherLon)
                val weatherStr = weather?.let { "${it.city}: ${it.tempC}C" } ?: "Weather unavailable"
                val events = readTodayCalendarEvents()
                val briefing = geminiClient.buildMorningBriefing(weatherStr, events)
                if (!briefing.isNullOrBlank()) {
                    val pkt = CrrepaProtocolCodec.buildNotification(
                        appType = 1,
                        title = "Morning",
                        body = briefing,
                        maxBodyBytes = bleManager.capabilities.value.maxMessageBytes,
                        mtu = bleManager.currentMtu()
                    )
                    bleManager.sendCommand(pkt, "Morning Briefing")
                }
            }
        }
        return Result.success()
    }

    private fun readTodayCalendarEvents(): List<String> {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            return emptyList()
        }
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        val startMs = cal.timeInMillis
        val endMs = startMs + 86_400_000L
        val events = mutableListOf<String>()
        runCatching {
            context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                arrayOf(CalendarContract.Events.TITLE),
                "${CalendarContract.Events.DTSTART} >= ? AND ${CalendarContract.Events.DTSTART} <= ?",
                arrayOf(startMs.toString(), endMs.toString()),
                "${CalendarContract.Events.DTSTART} ASC"
            )?.use { cursor ->
                while (cursor.moveToNext() && events.size < 5) {
                    cursor.getString(0)?.let { events.add(it) }
                }
            }
        }
        return events
    }
}

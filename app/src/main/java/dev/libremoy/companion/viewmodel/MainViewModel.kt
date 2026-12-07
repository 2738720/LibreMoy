package dev.libremoy.companion.viewmodel

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.libremoy.companion.ble.BleConnectionState
import dev.libremoy.companion.ble.CrrepaBleManager
import dev.libremoy.companion.ble.protocol.AlarmEntry
import dev.libremoy.companion.ble.protocol.CrrepaProtocolCodec
import dev.libremoy.companion.data.health.DataExportManager
import dev.libremoy.companion.data.health.HealthConnectManager
import dev.libremoy.companion.data.local.dao.HealthDao
import dev.libremoy.companion.data.local.entity.AlarmEntity
import dev.libremoy.companion.data.local.entity.AppNotificationRuleEntity
import dev.libremoy.companion.data.prefs.AppPreferences
import dev.libremoy.companion.data.prefs.WatchMacroAction
import dev.libremoy.companion.data.remote.OpenMeteoClient
import dev.libremoy.companion.service.BleForegroundService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainViewModel @Inject constructor(
    private val app: Application,
    val bleManager: CrrepaBleManager,
    private val dao: HealthDao,
    val prefs: AppPreferences,
    private val healthConnectManager: HealthConnectManager,
    private val dataExportManager: DataExportManager,
    private val openMeteoClient: OpenMeteoClient
) : AndroidViewModel(app) {

    val recentSteps = dao.observeRecentSteps(30).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val recentHeartRate = dao.observeRecentHeartRate(100).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val recentSleep = dao.observeRecentSleep(30).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val recentSpO2 = dao.observeRecentSpO2(50).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val recentBp = dao.observeRecentBp(50).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val recentTemp = dao.observeRecentTemp(50).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val recentWorkouts = dao.observeRecentWorkouts(30).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val batteryLogs = dao.observeBatteryLogs(100).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val notificationRules = dao.observeNotificationRules().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val alarms = dao.observeAlarms().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Gym Rest Timer state
    private val _restTimerRemainingSec = MutableStateFlow<Int?>(null)
    val restTimerRemainingSec: StateFlow<Int?> = _restTimerRemainingSec.asStateFlow()
    private var restTimerJob: Job? = null

    // Health Connect status
    private val _hcPermissionsGranted = MutableStateFlow(false)
    val hcPermissionsGranted: StateFlow<Boolean> = _hcPermissionsGranted.asStateFlow()

    private val _hcSyncMessage = MutableStateFlow<String?>(null)
    val hcSyncMessage: StateFlow<String?> = _hcSyncMessage.asStateFlow()

    // Installed apps cache for notification rules
    private val _installedApps = MutableStateFlow<List<Pair<String, String>>>(emptyList())
    val installedApps: StateFlow<List<Pair<String, String>>> = _installedApps.asStateFlow()

    init {
        refreshHealthConnectStatus()
        loadInstalledApps()
        if (!prefs.pairedMac.isNullOrBlank() && bleManager.connectionState.value == BleConnectionState.DISCONNECTED) {
            BleForegroundService.start(app)
        }
    }

    fun startScan() {
        bleManager.startScan(10_000L)
    }

    fun connectWatch(mac: String, name: String) {
        prefs.pairedMac = mac
        prefs.pairedName = name
        BleForegroundService.start(app)
        bleManager.connect(mac, name)
    }

    fun disconnectWatch() {
        bleManager.disconnect()
    }

    fun findWatch() {
        bleManager.sendCommandAsync(CrrepaProtocolCodec.findWatch(true, bleManager.currentMtu()), "Find Watch")
    }

    fun syncTimeNow() {
        bleManager.sendCommandAsync(CrrepaProtocolCodec.syncTime(bleManager.currentMtu()), "Sync Time")
        bleManager.sendCommandAsync(CrrepaProtocolCodec.syncTimezone(bleManager.currentMtu()), "Sync TZ")
    }

    fun syncWeatherNow() {
        viewModelScope.launch {
            val w = openMeteoClient.fetchWeather(prefs.weatherCity, prefs.weatherLat, prefs.weatherLon)
            if (w != null) {
                CrrepaProtocolCodec.buildTodayWeatherPackets(w, bleManager.currentMtu()).forEach {
                    bleManager.sendCommand(it, "Weather")
                }
            }
        }
    }

    fun measureHeartRate() {
        bleManager.sendCommandAsync(CrrepaProtocolCodec.startMeasureHeartRate(true, bleManager.currentMtu()), "Measure HR")
    }

    fun measureSpO2() {
        bleManager.sendCommandAsync(CrrepaProtocolCodec.startMeasureSpO2(true, bleManager.currentMtu()), "Measure SpO2")
    }

    fun measureBp() {
        bleManager.sendCommandAsync(CrrepaProtocolCodec.startMeasureBloodPressure(true, bleManager.currentMtu()), "Measure BP")
    }

    fun setRaiseToWake(enabled: Boolean) {
        prefs.raiseToWake = enabled
        bleManager.sendCommandAsync(CrrepaProtocolCodec.setQuickView(enabled, bleManager.currentMtu()), "RaiseToWake=$enabled")
    }

    fun setSedentary(enabled: Boolean) {
        prefs.sedentaryReminder = enabled
        bleManager.sendCommandAsync(CrrepaProtocolCodec.setSedentaryReminder(enabled, bleManager.currentMtu()), "Sedentary=$enabled")
    }

    fun set24Hour(is24: Boolean) {
        prefs.is24HourTime = is24
        bleManager.sendCommandAsync(CrrepaProtocolCodec.setTimeSystem(is24, bleManager.currentMtu()), "24h=$is24")
    }

    fun setMetric(metric: Boolean) {
        prefs.isMetricUnits = metric
        bleManager.sendCommandAsync(CrrepaProtocolCodec.setMetricSystem(metric, bleManager.currentMtu()), "Metric=$metric")
    }

    fun setBrightness(level: Int) {
        bleManager.sendCommandAsync(CrrepaProtocolCodec.setBrightness(level, bleManager.currentMtu()), "Brightness=$level")
    }

    fun setDnd(enabled: Boolean) {
        prefs.dndEnabled = enabled
        val pkt = if (enabled) {
            CrrepaProtocolCodec.setDoNotDisturbPeriod(22, 0, 7, 0, bleManager.currentMtu())
        } else {
            CrrepaProtocolCodec.setDoNotDisturbPeriod(0, 0, 0, 0, bleManager.currentMtu())
        }
        bleManager.sendCommandAsync(pkt, "DND=$enabled")
    }

    fun saveAlarm(alarm: AlarmEntity) {
        viewModelScope.launch {
            dao.upsertAlarm(alarm)
            bleManager.sendCommand(
                CrrepaProtocolCodec.setAlarm(
                    AlarmEntry(alarm.id, alarm.enabled, alarm.hour, alarm.minute, alarm.repeatMask),
                    bleManager.currentMtu()
                ),
                "Alarm ${alarm.id}"
            )
        }
    }

    fun deleteAlarm(alarm: AlarmEntity) {
        viewModelScope.launch {
            dao.deleteAlarm(alarm.id)
            bleManager.sendCommand(
                CrrepaProtocolCodec.setAlarm(
                    AlarmEntry(alarm.id, false, alarm.hour, alarm.minute, alarm.repeatMask),
                    bleManager.currentMtu()
                ),
                "Disable Alarm ${alarm.id}"
            )
        }
    }

    fun startRestTimer(seconds: Int) {
        restTimerJob?.cancel()
        restTimerJob = viewModelScope.launch {
            var rem = seconds
            while (rem > 0) {
                _restTimerRemainingSec.value = rem
                delay(1000L)
                rem--
            }
            _restTimerRemainingSec.value = null
            bleManager.sendCommand(CrrepaProtocolCodec.buzzWatch(bleManager.currentMtu()), "Rest Timer Done")
        }
    }

    fun cancelRestTimer() {
        restTimerJob?.cancel()
        _restTimerRemainingSec.value = null
    }

    fun uploadWatchFaceFromUri(uri: Uri, timePosition: Int, textColor: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            val caps = bleManager.capabilities.value
            val w = caps.screenWidth.coerceAtLeast(120)
            val h = caps.screenHeight.coerceAtLeast(120)
            val stream = app.contentResolver.openInputStream(uri) ?: return@launch
            val decoded = stream.use { BitmapFactory.decodeStream(it) } ?: return@launch
            val scaled = Bitmap.createScaledBitmap(decoded, w, h, true)
            bleManager.uploadWatchFaceBitmap(scaled, timePosition, 1, 0, textColor)
        }
    }

    fun loadInstalledApps() {
        viewModelScope.launch(Dispatchers.IO) {
            val pm = app.packageManager
            val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
                .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
                .map { it.packageName to pm.getApplicationLabel(it).toString() }
                .sortedBy { it.second.lowercase() }
            _installedApps.value = apps
        }
    }

    fun toggleAppNotification(pkg: String, label: String, enabled: Boolean, whitelist: String = "", blacklist: String = "") {
        viewModelScope.launch {
            dao.upsertNotificationRule(AppNotificationRuleEntity(pkg, label, enabled, whitelist, blacklist))
        }
    }

    fun sendTestNotification() {
        val pkt = CrrepaProtocolCodec.buildNotification(
            appType = 1,
            title = "LibreMoy",
            body = "Test alert from privacy-first companion",
            maxBodyBytes = bleManager.capabilities.value.maxMessageBytes,
            mtu = bleManager.currentMtu()
        )
        bleManager.sendCommandAsync(pkt, "Test Notif")
    }

    fun sendRawHex(hexInput: String) {
        val clean = hexInput.replace(Regex("[^0-9A-Fa-f]"), "")
        if (clean.length < 2 || clean.length % 2 != 0) return
        val bytes = ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        bleManager.sendCommandAsync(bytes, "Manual Hex")
    }

    fun refreshHealthConnectStatus() {
        viewModelScope.launch {
            _hcPermissionsGranted.value = healthConnectManager.hasAllPermissions()
        }
    }

    fun isHealthConnectAvailable(): Boolean = healthConnectManager.isAvailable()

    fun getHealthConnectPermissions(): Set<String> = healthConnectManager.requiredPermissions

    fun syncHealthConnectNow() {
        viewModelScope.launch {
            val res = healthConnectManager.syncAll()
            _hcSyncMessage.value = res.fold(
                onSuccess = { count -> "Synced $count records to Health Connect" },
                onFailure = { err -> "Sync failed: ${err.message}" }
            )
            refreshHealthConnectStatus()
        }
    }

    fun exportCsv(onIntent: (Intent) -> Unit) {
        viewModelScope.launch { onIntent(dataExportManager.exportCsvAndShare()) }
    }

    fun exportJson(onIntent: (Intent) -> Unit) {
        viewModelScope.launch { onIntent(dataExportManager.exportJsonAndShare()) }
    }

    fun updateMacroCamera(action: WatchMacroAction) { prefs.macroCameraShutter = action }
    fun updateMacroFindPhone(action: WatchMacroAction) { prefs.macroFindPhone = action }
    fun updateMacroSos(action: WatchMacroAction) { prefs.macroSos = action }
}

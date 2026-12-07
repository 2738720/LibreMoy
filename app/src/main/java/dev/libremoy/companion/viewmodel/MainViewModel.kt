package dev.libremoy.companion.viewmodel

import android.app.Application
import android.content.Intent
import android.content.pm.ApplicationInfo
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
import dev.libremoy.companion.data.health.MorningBriefingHelper
import dev.libremoy.companion.data.local.dao.HealthDao
import dev.libremoy.companion.data.local.entity.AlarmEntity
import dev.libremoy.companion.data.local.entity.AppNotificationRuleEntity
import dev.libremoy.companion.data.local.entity.VoiceRecordingEntity
import dev.libremoy.companion.data.prefs.AppPreferences
import dev.libremoy.companion.data.prefs.WatchMacroAction
import dev.libremoy.companion.data.remote.GeminiClient
import dev.libremoy.companion.data.remote.GeocodingCity
import dev.libremoy.companion.data.remote.OpenMeteoClient
import dev.libremoy.companion.service.BackgroundAudioManager
import dev.libremoy.companion.service.BleForegroundService
import dev.libremoy.companion.service.RestTimerManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class InstalledAppEntry(
    val packageName: String,
    val label: String,
    val isSystemApp: Boolean
)

@HiltViewModel
class MainViewModel @Inject constructor(
    private val app: Application,
    val bleManager: CrrepaBleManager,
    private val dao: HealthDao,
    val prefs: AppPreferences,
    private val healthConnectManager: HealthConnectManager,
    private val dataExportManager: DataExportManager,
    private val openMeteoClient: OpenMeteoClient,
    private val geminiClient: GeminiClient,
    val audioManager: BackgroundAudioManager,
    val restTimerManager: RestTimerManager,
    val morningBriefingHelper: MorningBriefingHelper
) : AndroidViewModel(app) {

    val recentSteps = dao.observeRecentSteps(30).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val recentHeartRate = dao.observeRecentHeartRate(500).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val recentSleep = dao.observeRecentSleep(30).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val recentSpO2 = dao.observeRecentSpO2(50).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val recentBp = dao.observeRecentBp(50).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val recentTemp = dao.observeRecentTemp(50).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val recentWorkouts = dao.observeRecentWorkouts(30).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val batteryLogs = dao.observeBatteryLogs(100).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val notificationRules = dao.observeNotificationRules().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val alarms = dao.observeAlarms().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val voiceRecordings = dao.observeVoiceRecordings().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val locationPins = dao.observeLocationPins().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Health Connect
    private val _hcPermissionsGranted = MutableStateFlow(false)
    val hcPermissionsGranted: StateFlow<Boolean> = _hcPermissionsGranted.asStateFlow()

    private val _hcSyncMessage = MutableStateFlow<String?>(null)
    val hcSyncMessage: StateFlow<String?> = _hcSyncMessage.asStateFlow()

    // Installed apps
    private val _installedApps = MutableStateFlow<List<InstalledAppEntry>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppEntry>> = _installedApps.asStateFlow()

    // Open-Meteo Geocoding suggestions
    private val _cityResults = MutableStateFlow<List<GeocodingCity>>(emptyList())
    val cityResults: StateFlow<List<GeocodingCity>> = _cityResults.asStateFlow()
    private var citySearchJob: Job? = null

    // Gemini verification & insight
    private val _geminiVerifyStatus = MutableStateFlow<String?>(null)
    val geminiVerifyStatus: StateFlow<String?> = _geminiVerifyStatus.asStateFlow()

    private val _readinessInsight = MutableStateFlow<String?>(null)
    val readinessInsight: StateFlow<String?> = _readinessInsight.asStateFlow()

    private val _briefingStatus = MutableStateFlow<String?>(null)
    val briefingStatus: StateFlow<String?> = _briefingStatus.asStateFlow()

    init {
        refreshHealthConnectStatus()
        loadInstalledApps()
        if (!prefs.pairedMac.isNullOrBlank() && bleManager.connectionState.value == BleConnectionState.DISCONNECTED) {
            BleForegroundService.start(app)
        }
    }

    fun startScan() = bleManager.startScan(10_000L)

    fun connectWatch(mac: String, name: String) {
        prefs.pairedMac = mac
        prefs.pairedName = name
        BleForegroundService.start(app)
        bleManager.connect(mac, name)
    }

    fun disconnectWatch() = bleManager.disconnect()

    fun findWatch() = bleManager.sendCommandAsync(CrrepaProtocolCodec.findWatch(true, bleManager.currentMtu()), "Find Watch")

    fun syncTimeNow() {
        bleManager.sendCommandAsync(CrrepaProtocolCodec.syncTime(bleManager.currentMtu()), "Sync Time")
        bleManager.sendCommandAsync(CrrepaProtocolCodec.syncTimezone(bleManager.currentMtu()), "Sync TZ")
    }

    fun searchCities(query: String) {
        citySearchJob?.cancel()
        if (query.trim().length < 2) {
            _cityResults.value = emptyList()
            return
        }
        citySearchJob = viewModelScope.launch {
            delay(300L)
            _cityResults.value = openMeteoClient.searchCities(query)
        }
    }

    fun selectCity(city: GeocodingCity) {
        prefs.weatherCity = city.name
        prefs.weatherRegionLabel = city.displayLabel
        prefs.weatherLat = city.latitude
        prefs.weatherLon = city.longitude
        _cityResults.value = emptyList()
        syncWeatherNow()
    }

    fun syncWeatherNow() {
        viewModelScope.launch {
            val w = openMeteoClient.fetchWeather(prefs.weatherCity, prefs.weatherLat, prefs.weatherLon)
            if (w != null && bleManager.connectionState.value == BleConnectionState.READY) {
                CrrepaProtocolCodec.buildTodayWeatherPackets(w, bleManager.currentMtu()).forEach {
                    bleManager.sendCommand(it, "Weather")
                }
            }
        }
    }

    fun measureHeartRate() = bleManager.sendCommandAsync(CrrepaProtocolCodec.startMeasureHeartRate(true, bleManager.currentMtu()), "Measure HR")
    fun measureSpO2() = bleManager.sendCommandAsync(CrrepaProtocolCodec.startMeasureSpO2(true, bleManager.currentMtu()), "Measure SpO2")
    fun measureBp() = bleManager.sendCommandAsync(CrrepaProtocolCodec.startMeasureBloodPressure(true, bleManager.currentMtu()), "Measure BP")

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

    fun setBrightness(level: Int) = bleManager.sendCommandAsync(CrrepaProtocolCodec.setBrightness(level, bleManager.currentMtu()), "Brightness=$level")

    fun setDndSchedule(enabled: Boolean, startHour: Int, startMin: Int, endHour: Int, endMin: Int) {
        prefs.dndEnabled = enabled
        prefs.dndStartHour = startHour
        prefs.dndStartMinute = startMin
        prefs.dndEndHour = endHour
        prefs.dndEndMinute = endMin
        val pkt = if (enabled) {
            CrrepaProtocolCodec.setDoNotDisturbPeriod(startHour, startMin, endHour, endMin, bleManager.currentMtu())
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

    fun decodeBitmapFromUri(uri: Uri): Bitmap? = runCatching {
        app.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
    }.getOrNull()

    fun uploadRenderedWatchFace(bitmap: Bitmap, timePosition: Int, textColor: Int) {
        bleManager.uploadWatchFaceBitmap(bitmap, timePosition, 1, 0, textColor)
    }

    fun getNextCalendarEvent(): String =
        morningBriefingHelper.readTodayCalendarEvents().firstOrNull().orEmpty()

    fun loadInstalledApps() {
        viewModelScope.launch(Dispatchers.IO) {
            val pm = app.packageManager
            val apps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
                .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
                .map { info ->
                    val isSys = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                        (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                    InstalledAppEntry(
                        packageName = info.packageName,
                        label = pm.getApplicationLabel(info).toString(),
                        isSystemApp = isSys
                    )
                }
                .sortedBy { it.label.lowercase() }
            _installedApps.value = apps
        }
    }

    fun toggleAppNotification(pkg: String, label: String, enabled: Boolean, whitelist: String = "", blacklist: String = "") {
        viewModelScope.launch {
            dao.upsertNotificationRule(AppNotificationRuleEntity(pkg, label, enabled, whitelist, blacklist))
        }
    }

    fun sendTestNotification() = bleManager.sendWatchMessage("LibreMoy", "Test alert from privacy-first companion")

    fun sendRawHex(hexInput: String) {
        val clean = hexInput.replace(Regex("[^0-9A-Fa-f]"), "")
        if (clean.length < 2 || clean.length % 2 != 0) return
        val bytes = ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        bleManager.sendCommandAsync(bytes, "Manual Hex")
    }

    fun refreshHealthConnectStatus() {
        viewModelScope.launch { _hcPermissionsGranted.value = healthConnectManager.hasAllPermissions() }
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

    fun verifyGeminiKey() {
        _geminiVerifyStatus.value = "Verifying..."
        viewModelScope.launch {
            val res = geminiClient.verifyApiKey()
            _geminiVerifyStatus.value = res.fold(
                onSuccess = { it },
                onFailure = { "Error: ${it.message}" }
            )
        }
    }

    fun sendTestMorningBriefing() {
        _briefingStatus.value = "Generating..."
        viewModelScope.launch {
            val res = morningBriefingHelper.sendBriefing(isTest = true)
            _briefingStatus.value = res.fold(
                onSuccess = { "Sent: $it" },
                onFailure = { "Error: ${it.message}" }
            )
        }
    }

    fun refreshReadinessInsight(score: Int, sleepMin: Int, restingHr: Int?, steps: Int) {
        if (!geminiClient.isConfigured()) return
        viewModelScope.launch {
            _readinessInsight.value = geminiClient.generateDailyReadinessInsight(score, sleepMin, restingHr, steps)
        }
    }

    // Voice Recordings management
    fun renameRecording(rec: VoiceRecordingEntity, newTitle: String) {
        viewModelScope.launch { dao.updateVoiceRecording(rec.copy(title = newTitle.trim().ifBlank { rec.title })) }
    }

    fun deleteRecording(rec: VoiceRecordingEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { File(rec.filePath).delete() }
            dao.deleteVoiceRecording(rec.id)
        }
    }

    fun shareRecordingMarkdown(rec: VoiceRecordingEntity, onIntent: (Intent) -> Unit) {
        viewModelScope.launch { onIntent(dataExportManager.exportRecordingMarkdownAndShare(rec)) }
    }

    fun deleteLocationPin(id: Long) {
        viewModelScope.launch { dao.deleteLocationPin(id) }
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
    fun updateMacroMedia(action: WatchMacroAction) { prefs.macroMediaPlayPause = action }
}

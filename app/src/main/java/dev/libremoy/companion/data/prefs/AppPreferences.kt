package dev.libremoy.companion.data.prefs

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

enum class WatchMacroAction(val id: String, val label: String) {
    NONE("none", "Disabled"),
    RECORDER_TOGGLE("record_audio", "Toggle Voice Recorder (Lecture Mode)"),
    GEMINI_VOICE("gemini_voice", "Ask Gemini (Voice)"),
    MEDIA_PLAY_PAUSE("media_play_pause", "Media Play / Pause"),
    MEDIA_NEXT("media_next", "Media Next Track"),
    MEDIA_PREV("media_prev", "Media Previous Track"),
    VOLUME_UP("volume_up", "Volume Up"),
    VOLUME_DOWN("volume_down", "Volume Down"),
    TOGGLE_FLASHLIGHT("flashlight", "Toggle Flashlight"),
    GYM_REST_TIMER("gym_rest_timer", "Start / Reset Gym Rest Timer"),
    CYCLE_RINGER("cycle_ringer", "Cycle Phone Ringer Mode"),
    TOGGLE_DND("toggle_dnd", "Toggle Phone Do Not Disturb"),
    DROP_LOCATION_PIN("drop_location_pin", "Drop Location Pin / Quick Note"),
    SPEAK_STATUS("speak_status", "Speak Status (TTS)"),
    WEBHOOK("webhook", "Trigger HTTPS Webhook"),
    BROADCAST("broadcast", "Send Custom Broadcast Intent");

    companion object {
        fun fromId(id: String?): WatchMacroAction = entries.firstOrNull { it.id == id } ?: NONE
    }
}

enum class GeminiModelOption(val modelId: String, val label: String) {
    GEMINI_3_8_FLASH("gemini-3.8-flash", "Gemini 3.8 Flash (Recommended)"),
    GEMINI_3_5_FLASH_LITE("gemini-3.5-flash-lite", "Gemini 3.5 Flash Lite");

    companion object {
        fun fromId(id: String?): GeminiModelOption = entries.firstOrNull { it.modelId == id } ?: GEMINI_3_8_FLASH
    }
}

@Singleton
class AppPreferences @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs = context.getSharedPreferences("libremoy_prefs", Context.MODE_PRIVATE)
    private val encryptedPrefs by lazy {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "libremoy_secure_prefs",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    private val _developerMode = MutableStateFlow(isDeveloperMode)
    val developerModeFlow: StateFlow<Boolean> = _developerMode.asStateFlow()

    private val _showUnsupportedSensors = MutableStateFlow(showUnsupportedSensors)
    val showUnsupportedSensorsFlow: StateFlow<Boolean> = _showUnsupportedSensors.asStateFlow()

    private val _dailyStepGoal = MutableStateFlow(dailyStepGoal)
    val dailyStepGoalFlow: StateFlow<Int> = _dailyStepGoal.asStateFlow()

    private val _weatherSummary = MutableStateFlow(lastWeatherDisplay)
    val weatherSummaryFlow: StateFlow<String> = _weatherSummary.asStateFlow()

    var pairedMac: String?
        get() = prefs.getString("paired_mac", null)
        set(v) = prefs.edit().putString("paired_mac", v).apply()

    var pairedName: String?
        get() = prefs.getString("paired_name", null)
        set(v) = prefs.edit().putString("paired_name", v).apply()

    var autoReconnect: Boolean
        get() = prefs.getBoolean("auto_reconnect", true)
        set(v) = prefs.edit().putBoolean("auto_reconnect", v).apply()

    var is24HourTime: Boolean
        get() = prefs.getBoolean("time_24h", true)
        set(v) = prefs.edit().putBoolean("time_24h", v).apply()

    var isMetricUnits: Boolean
        get() = prefs.getBoolean("metric_units", true)
        set(v) = prefs.edit().putBoolean("metric_units", v).apply()

    var raiseToWake: Boolean
        get() = prefs.getBoolean("raise_to_wake", true)
        set(v) = prefs.edit().putBoolean("raise_to_wake", v).apply()

    var sedentaryReminder: Boolean
        get() = prefs.getBoolean("sedentary_reminder", false)
        set(v) = prefs.edit().putBoolean("sedentary_reminder", v).apply()

    var dndEnabled: Boolean
        get() = prefs.getBoolean("dnd_enabled", false)
        set(v) = prefs.edit().putBoolean("dnd_enabled", v).apply()

    var dndStartHour: Int
        get() = prefs.getInt("dnd_start_hour", 22)
        set(v) = prefs.edit().putInt("dnd_start_hour", v.coerceIn(0, 23)).apply()

    var dndStartMinute: Int
        get() = prefs.getInt("dnd_start_minute", 0)
        set(v) = prefs.edit().putInt("dnd_start_minute", v.coerceIn(0, 59)).apply()

    var dndEndHour: Int
        get() = prefs.getInt("dnd_end_hour", 7)
        set(v) = prefs.edit().putInt("dnd_end_hour", v.coerceIn(0, 23)).apply()

    var dndEndMinute: Int
        get() = prefs.getInt("dnd_end_minute", 0)
        set(v) = prefs.edit().putInt("dnd_end_minute", v.coerceIn(0, 59)).apply()

    var antiLeaveBehind: Boolean
        get() = prefs.getBoolean("anti_leave_behind", false)
        set(v) = prefs.edit().putBoolean("anti_leave_behind", v).apply()

    var lowBatteryAlert: Boolean
        get() = prefs.getBoolean("low_battery_alert", true)
        set(v) = prefs.edit().putBoolean("low_battery_alert", v).apply()

    var navRelayEnabled: Boolean
        get() = prefs.getBoolean("nav_relay_enabled", true)
        set(v) = prefs.edit().putBoolean("nav_relay_enabled", v).apply()

    var showSystemApps: Boolean
        get() = prefs.getBoolean("show_system_apps", false)
        set(v) = prefs.edit().putBoolean("show_system_apps", v).apply()

    var showUnsupportedSensors: Boolean
        get() = prefs.getBoolean("show_unsupported_sensors", false)
        set(v) {
            prefs.edit().putBoolean("show_unsupported_sensors", v).apply()
            _showUnsupportedSensors.value = v
        }

    var dailyStepGoal: Int
        get() = prefs.getInt("daily_step_goal", 10_000)
        set(v) {
            val clean = v.coerceIn(1_000, 100_000)
            prefs.edit().putInt("daily_step_goal", clean).apply()
            _dailyStepGoal.value = clean
        }

    var weatherCity: String
        get() = prefs.getString("weather_city", "New York") ?: "New York"
        set(v) = prefs.edit().putString("weather_city", v).apply()

    var weatherRegionLabel: String
        get() = prefs.getString("weather_region_label", "New York, US") ?: "New York, US"
        set(v) = prefs.edit().putString("weather_region_label", v).apply()

    var weatherLat: Double
        get() = prefs.getFloat("weather_lat", 40.7128f).toDouble()
        set(v) = prefs.edit().putFloat("weather_lat", v.toFloat()).apply()

    var weatherLon: Double
        get() = prefs.getFloat("weather_lon", -74.0060f).toDouble()
        set(v) = prefs.edit().putFloat("weather_lon", v.toFloat()).apply()

    var lastWeatherDisplay: String
        get() = prefs.getString("last_weather_display", "") ?: ""
        set(v) {
            prefs.edit().putString("last_weather_display", v).apply()
            _weatherSummary.value = v
        }

    var lastWeatherTempC: Int
        get() = prefs.getInt("last_weather_temp_c", Int.MIN_VALUE)
        set(v) = prefs.edit().putInt("last_weather_temp_c", v).apply()

    // Background Mic & Gemini Settings
    var useWatchBluetoothMic: Boolean
        get() = prefs.getBoolean("use_watch_bt_mic", false)
        set(v) = prefs.edit().putBoolean("use_watch_bt_mic", v).apply()

    var autoSummarizeRecordings: Boolean
        get() = prefs.getBoolean("auto_summarize_recordings", true)
        set(v) = prefs.edit().putBoolean("auto_summarize_recordings", v).apply()

    var geminiTtsReadAloud: Boolean
        get() = prefs.getBoolean("gemini_tts_read_aloud", false)
        set(v) = prefs.edit().putBoolean("gemini_tts_read_aloud", v).apply()

    var geminiModel: GeminiModelOption
        get() = GeminiModelOption.fromId(prefs.getString("gemini_model_id", GeminiModelOption.GEMINI_3_8_FLASH.modelId))
        set(v) = prefs.edit().putString("gemini_model_id", v.modelId).apply()

    var geminiBatchEnabled: Boolean
        get() = prefs.getBoolean("gemini_batch_enabled", false)
        set(v) = prefs.edit().putBoolean("gemini_batch_enabled", v).apply()

    var geminiBatchWindowSec: Int
        get() = prefs.getInt("gemini_batch_window_sec", 7)
        set(v) = prefs.edit().putInt("gemini_batch_window_sec", v.coerceIn(5, 10)).apply()

    var morningBriefingEnabled: Boolean
        get() = prefs.getBoolean("morning_briefing_enabled", false)
        set(v) = prefs.edit().putBoolean("morning_briefing_enabled", v).apply()

    var morningBriefingHour: Int
        get() = prefs.getInt("morning_briefing_hour", 7)
        set(v) = prefs.edit().putInt("morning_briefing_hour", v.coerceIn(0, 23)).apply()

    var morningBriefingMinute: Int
        get() = prefs.getInt("morning_briefing_minute", 30)
        set(v) = prefs.edit().putInt("morning_briefing_minute", v.coerceIn(0, 59)).apply()

    var lastMorningBriefingDate: String
        get() = prefs.getString("last_morning_briefing_date", "") ?: ""
        set(v) = prefs.edit().putString("last_morning_briefing_date", v).apply()

    var lastHealthConnectSyncMs: Long
        get() = prefs.getLong("hc_last_sync_ms", 0L)
        set(v) = prefs.edit().putLong("hc_last_sync_ms", v).apply()

    var defaultRestTimerSec: Int
        get() = prefs.getInt("default_rest_timer_sec", 90)
        set(v) = prefs.edit().putInt("default_rest_timer_sec", v.coerceIn(10, 3600)).apply()

    var isDeveloperMode: Boolean
        get() = prefs.getBoolean("developer_mode", false)
        set(v) {
            prefs.edit().putBoolean("developer_mode", v).apply()
            _developerMode.value = v
        }

    // Watch Action Hijacker macros
    var macroCameraShutter: WatchMacroAction
        get() = WatchMacroAction.fromId(prefs.getString("macro_camera", WatchMacroAction.MEDIA_PLAY_PAUSE.id))
        set(v) = prefs.edit().putString("macro_camera", v.id).apply()

    var macroFindPhone: WatchMacroAction
        get() = WatchMacroAction.fromId(prefs.getString("macro_find_phone", WatchMacroAction.NONE.id))
        set(v) = prefs.edit().putString("macro_find_phone", v.id).apply()

    var macroSos: WatchMacroAction
        get() = WatchMacroAction.fromId(prefs.getString("macro_sos", WatchMacroAction.TOGGLE_FLASHLIGHT.id))
        set(v) = prefs.edit().putString("macro_sos", v.id).apply()

    var hijackMediaControls: Boolean
        get() = prefs.getBoolean("hijack_media_controls", false)
        set(v) = prefs.edit().putBoolean("hijack_media_controls", v).apply()

    var macroMediaPlayPause: WatchMacroAction
        get() = WatchMacroAction.fromId(prefs.getString("macro_media_pp", WatchMacroAction.MEDIA_PLAY_PAUSE.id))
        set(v) = prefs.edit().putString("macro_media_pp", v.id).apply()

    var webhookUrl: String
        get() = prefs.getString("macro_webhook_url", "") ?: ""
        set(v) = prefs.edit().putString("macro_webhook_url", v).apply()

    var customBroadcastAction: String
        get() = prefs.getString("macro_broadcast_action", "dev.libremoy.companion.CUSTOM_ACTION") ?: "dev.libremoy.companion.CUSTOM_ACTION"
        set(v) = prefs.edit().putString("macro_broadcast_action", v).apply()

    // Encrypted BYO Gemini API Key
    var geminiApiKey: String
        get() = encryptedPrefs.getString("gemini_api_key", "") ?: ""
        set(v) = encryptedPrefs.edit().putString("gemini_api_key", v.trim()).apply()
}

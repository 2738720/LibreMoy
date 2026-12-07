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
    MEDIA_PLAY_PAUSE("media_play_pause", "Media Play / Pause"),
    MEDIA_NEXT("media_next", "Media Next Track"),
    MEDIA_PREV("media_prev", "Media Previous Track"),
    TOGGLE_FLASHLIGHT("flashlight", "Toggle Flashlight"),
    RECORD_AUDIO("record_audio", "Toggle Voice Recorder"),
    GEMINI_VOICE("gemini_voice", "Trigger Gemini Voice Prompt"),
    WEBHOOK("webhook", "Trigger HTTP Webhook"),
    BROADCAST("broadcast", "Send Custom Broadcast Intent");

    companion object {
        fun fromId(id: String?): WatchMacroAction = entries.firstOrNull { it.id == id } ?: NONE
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

    var dndSyncPhone: Boolean
        get() = prefs.getBoolean("dnd_sync_phone", false)
        set(v) = prefs.edit().putBoolean("dnd_sync_phone", v).apply()

    var antiLeaveBehind: Boolean
        get() = prefs.getBoolean("anti_leave_behind", false)
        set(v) = prefs.edit().putBoolean("anti_leave_behind", v).apply()

    var lowBatteryAlert: Boolean
        get() = prefs.getBoolean("low_battery_alert", true)
        set(v) = prefs.edit().putBoolean("low_battery_alert", v).apply()

    var navRelayEnabled: Boolean
        get() = prefs.getBoolean("nav_relay_enabled", true)
        set(v) = prefs.edit().putBoolean("nav_relay_enabled", v).apply()

    var weatherCity: String
        get() = prefs.getString("weather_city", "New York") ?: "New York"
        set(v) = prefs.edit().putString("weather_city", v).apply()

    var weatherLat: Double
        get() = prefs.getFloat("weather_lat", 40.7128f).toDouble()
        set(v) = prefs.edit().putFloat("weather_lat", v.toFloat()).apply()

    var weatherLon: Double
        get() = prefs.getFloat("weather_lon", -74.0060f).toDouble()
        set(v) = prefs.edit().putFloat("weather_lon", v.toFloat()).apply()

    var geminiBatchEnabled: Boolean
        get() = prefs.getBoolean("gemini_batch_enabled", false)
        set(v) = prefs.edit().putBoolean("gemini_batch_enabled", v).apply()

    var geminiBatchWindowSec: Int
        get() = prefs.getInt("gemini_batch_window_sec", 7)
        set(v) = prefs.edit().putInt("gemini_batch_window_sec", v.coerceIn(5, 10)).apply()

    var morningBriefingEnabled: Boolean
        get() = prefs.getBoolean("morning_briefing_enabled", false)
        set(v) = prefs.edit().putBoolean("morning_briefing_enabled", v).apply()

    var lastHealthConnectSyncMs: Long
        get() = prefs.getLong("hc_last_sync_ms", 0L)
        set(v) = prefs.edit().putLong("hc_last_sync_ms", v).apply()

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

package dev.libremoy.companion.service

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.Location
import android.location.LocationManager
import android.media.AudioManager
import android.os.BatteryManager
import android.os.SystemClock
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.libremoy.companion.ble.CrrepaBleManager
import dev.libremoy.companion.ble.protocol.PhoneOperationType
import dev.libremoy.companion.data.local.dao.HealthDao
import dev.libremoy.companion.data.local.entity.LocationPinEntity
import dev.libremoy.companion.data.prefs.AppPreferences
import dev.libremoy.companion.data.prefs.WatchMacroAction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WatchMacroExecutor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefs: AppPreferences,
    private val bleManager: CrrepaBleManager,
    private val audioManager: BackgroundAudioManager,
    private val restTimerManager: RestTimerManager,
    private val ttsSpeaker: TtsSpeaker,
    private val dao: HealthDao,
    private val httpClient: OkHttpClient
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var torchOn = false

    fun executePhoneOp(op: PhoneOperationType) {
        if (prefs.hijackMediaControls && op == PhoneOperationType.MUSIC_PLAY_OR_PAUSE &&
            prefs.macroMediaPlayPause != WatchMacroAction.MEDIA_PLAY_PAUSE &&
            prefs.macroMediaPlayPause != WatchMacroAction.NONE
        ) {
            executeMacro(prefs.macroMediaPlayPause)
            return
        }
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        when (op) {
            PhoneOperationType.MUSIC_PLAY_OR_PAUSE -> dispatchMediaKey(am, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            PhoneOperationType.MUSIC_PLAY -> dispatchMediaKey(am, KeyEvent.KEYCODE_MEDIA_PLAY)
            PhoneOperationType.MUSIC_PAUSE -> dispatchMediaKey(am, KeyEvent.KEYCODE_MEDIA_PAUSE)
            PhoneOperationType.MUSIC_NEXT -> dispatchMediaKey(am, KeyEvent.KEYCODE_MEDIA_NEXT)
            PhoneOperationType.MUSIC_PREVIOUS -> dispatchMediaKey(am, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            PhoneOperationType.VOLUME_UP -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
            PhoneOperationType.VOLUME_DOWN -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0)
            PhoneOperationType.REJECT_INCOMING -> context.sendBroadcast(Intent("dev.libremoy.companion.CALL_REJECT"))
        }
    }

    fun executeMacro(action: WatchMacroAction) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        when (action) {
            WatchMacroAction.NONE -> Unit
            WatchMacroAction.RECORDER_TOGGLE -> audioManager.toggleLectureRecording()
            WatchMacroAction.GEMINI_VOICE -> audioManager.triggerGeminiVoice()
            WatchMacroAction.MEDIA_PLAY_PAUSE -> dispatchMediaKey(am, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            WatchMacroAction.MEDIA_NEXT -> dispatchMediaKey(am, KeyEvent.KEYCODE_MEDIA_NEXT)
            WatchMacroAction.MEDIA_PREV -> dispatchMediaKey(am, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            WatchMacroAction.VOLUME_UP -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            WatchMacroAction.VOLUME_DOWN -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            WatchMacroAction.TOGGLE_FLASHLIGHT -> toggleFlashlight()
            WatchMacroAction.GYM_REST_TIMER -> restTimerManager.startOrResetFromWatch()
            WatchMacroAction.CYCLE_RINGER -> cycleRingerMode(am)
            WatchMacroAction.TOGGLE_DND -> togglePhoneDnd()
            WatchMacroAction.DROP_LOCATION_PIN -> dropLocationPin()
            WatchMacroAction.SPEAK_STATUS -> speakStatus()
            WatchMacroAction.WEBHOOK -> triggerWebhook()
            WatchMacroAction.BROADCAST -> {
                context.sendBroadcast(Intent(prefs.customBroadcastAction).apply {
                    putExtra("source", "libremoy_watch")
                })
                bleManager.sendWatchMessage("Macro", "Broadcast sent")
            }
        }
    }

    private fun dispatchMediaKey(am: AudioManager, keyCode: Int) {
        val now = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
    }

    private fun toggleFlashlight() {
        runCatching {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val camId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return
            torchOn = !torchOn
            cm.setTorchMode(camId, torchOn)
        }
    }

    private fun cycleRingerMode(am: AudioManager) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.isNotificationPolicyAccessGranted && am.ringerMode == AudioManager.RINGER_MODE_VIBRATE) {
            // Changing to SILENT requires Notification Policy access on Android 7+; cycle Normal <-> Vibrate
            am.ringerMode = AudioManager.RINGER_MODE_NORMAL
            bleManager.sendWatchMessage("Ringer", "Mode: Normal")
            return
        }
        val next = when (am.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
            AudioManager.RINGER_MODE_VIBRATE -> AudioManager.RINGER_MODE_SILENT
            else -> AudioManager.RINGER_MODE_NORMAL
        }
        runCatching {
            am.ringerMode = next
            val label = when (next) {
                AudioManager.RINGER_MODE_NORMAL -> "Normal"
                AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
                else -> "Silent"
            }
            bleManager.sendWatchMessage("Ringer", "Mode: $label")
        }.onFailure {
            bleManager.sendWatchMessage("Ringer", "Grant DND Policy")
        }
    }

    private fun togglePhoneDnd() {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!nm.isNotificationPolicyAccessGranted) {
            bleManager.sendWatchMessage("DND", "Grant DND Access")
            bleManager.logAppEvent("SYS", "DND toggle failed: Notification Policy access not granted")
            return
        }
        val currentlyOn = nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
        val nextFilter = if (currentlyOn) NotificationManager.INTERRUPTION_FILTER_ALL else NotificationManager.INTERRUPTION_FILTER_PRIORITY
        nm.setInterruptionFilter(nextFilter)
        bleManager.sendWatchMessage("DND", if (currentlyOn) "Phone DND: OFF" else "Phone DND: ON")
    }

    private fun dropLocationPin() {
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine && !hasCoarse) {
            bleManager.sendWatchMessage("Pin", "Err: Grant Location")
            bleManager.logAppEvent("LOC", "Drop pin failed: Location permission missing")
            return
        }
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val loc: Location? = runCatching {
            val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            providers.mapNotNull { p ->
                runCatching { lm.getLastKnownLocation(p) }.getOrNull()
            }.maxByOrNull { it.time }
        }.getOrNull()

        if (loc == null) {
            bleManager.sendWatchMessage("Pin", "Saved Note (No GPS)")
            scope.launch {
                dao.insertLocationPin(
                    LocationPinEntity(timestampMs = System.currentTimeMillis(), latitude = 0.0, longitude = 0.0, note = "Quick note (GPS unavailable)")
                )
            }
            return
        }

        val coords = "%.4f, %.4f".format(Locale.US, loc.latitude, loc.longitude)
        scope.launch {
            dao.insertLocationPin(
                LocationPinEntity(timestampMs = System.currentTimeMillis(), latitude = loc.latitude, longitude = loc.longitude, note = "Watch pin")
            )
            bleManager.sendWatchMessage("Pin Saved", coords)
            bleManager.logAppEvent("LOC", "Dropped pin at $coords")
        }
    }

    private fun speakStatus() {
        val timeStr = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date())
        val batIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val phonePct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val batText = if (phonePct >= 0) "Phone battery is $phonePct percent." else ""
        val weather = prefs.lastWeatherDisplay.takeIf { it.isNotBlank() }?.let { "Weather in $it." } ?: ""
        val spoken = "It is $timeStr. $batText $weather"
        ttsSpeaker.speak(spoken)
        bleManager.sendWatchMessage("Status", "$timeStr | Phone $phonePct%")
    }

    private fun triggerWebhook() {
        val url = prefs.webhookUrl.trim()
        if (!url.startsWith("https://")) {
            bleManager.sendWatchMessage("Webhook", "Err: Set HTTPS URL")
            return
        }
        scope.launch {
            runCatching {
                val req = Request.Builder()
                    .url(url)
                    .post("{\"event\":\"watch_macro\",\"ts\":${System.currentTimeMillis()}}".toRequestBody("application/json".toMediaType()))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    bleManager.sendWatchMessage("Webhook", "Sent (${resp.code})")
                }
            }.onFailure { err ->
                bleManager.sendWatchMessage("Webhook", "Err: ${(err.message ?: "Fail").take(24)}")
            }
        }
    }
}

package dev.libremoy.companion.service

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.libremoy.companion.ble.CrrepaBleManager
import dev.libremoy.companion.ble.protocol.CrrepaProtocolCodec
import dev.libremoy.companion.ble.protocol.PhoneOperationType
import dev.libremoy.companion.data.prefs.AppPreferences
import dev.libremoy.companion.data.prefs.WatchMacroAction
import dev.libremoy.companion.data.remote.GeminiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WatchMacroExecutor @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefs: AppPreferences,
    private val bleManager: CrrepaBleManager,
    private val geminiClient: GeminiClient,
    private val httpClient: OkHttpClient
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var torchOn = false
    private var recorder: MediaRecorder? = null
    private var isRecording = false

    fun executePhoneOp(op: PhoneOperationType) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        when (op) {
            PhoneOperationType.MUSIC_PLAY_OR_PAUSE -> dispatchMediaKey(am, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            PhoneOperationType.MUSIC_PLAY -> dispatchMediaKey(am, KeyEvent.KEYCODE_MEDIA_PLAY)
            PhoneOperationType.MUSIC_PAUSE -> dispatchMediaKey(am, KeyEvent.KEYCODE_MEDIA_PAUSE)
            PhoneOperationType.MUSIC_NEXT -> dispatchMediaKey(am, KeyEvent.KEYCODE_MEDIA_NEXT)
            PhoneOperationType.MUSIC_PREVIOUS -> dispatchMediaKey(am, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            PhoneOperationType.VOLUME_UP -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0)
            PhoneOperationType.VOLUME_DOWN -> am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0)
            PhoneOperationType.REJECT_INCOMING -> {
                // Standard TelecomManager endCall requires ANSWER_PHONE_CALLS; broadcast fallback
                context.sendBroadcast(Intent("dev.libremoy.companion.CALL_REJECT"))
            }
        }
    }

    fun executeMacro(action: WatchMacroAction, contextHint: String = "") {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        when (action) {
            WatchMacroAction.NONE -> Unit
            WatchMacroAction.MEDIA_PLAY_PAUSE -> dispatchMediaKey(am, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            WatchMacroAction.MEDIA_NEXT -> dispatchMediaKey(am, KeyEvent.KEYCODE_MEDIA_NEXT)
            WatchMacroAction.MEDIA_PREV -> dispatchMediaKey(am, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            WatchMacroAction.TOGGLE_FLASHLIGHT -> toggleFlashlight()
            WatchMacroAction.RECORD_AUDIO -> toggleRecording()
            WatchMacroAction.GEMINI_VOICE -> triggerGeminiPrompt(contextHint)
            WatchMacroAction.WEBHOOK -> triggerWebhook()
            WatchMacroAction.BROADCAST -> {
                context.sendBroadcast(Intent(prefs.customBroadcastAction).apply {
                    putExtra("source", "libremoy_watch")
                })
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

    private fun toggleRecording() {
        runCatching {
            if (isRecording) {
                recorder?.stop()
                recorder?.release()
                recorder = null
                isRecording = false
            } else {
                val dir = File(context.filesDir, "recordings").apply { mkdirs() }
                val out = File(dir, "watch_rec_${System.currentTimeMillis()}.m4a")
                val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    MediaRecorder(context)
                } else {
                    @Suppress("DEPRECATION")
                    MediaRecorder()
                }
                rec.setAudioSource(MediaRecorder.AudioSource.MIC)
                rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                rec.setOutputFile(out.absolutePath)
                rec.prepare()
                rec.start()
                recorder = rec
                isRecording = true
            }
        }
    }

    private fun triggerGeminiPrompt(hint: String) {
        if (!geminiClient.isConfigured()) return
        scope.launch {
            val prompt = hint.ifBlank { "Give me a quick 1-sentence status tip for right now." }
            val reply = geminiClient.generateWatchText(prompt, maxChars = bleManager.capabilities.value.maxMessageBytes)
                ?: return@launch
            val pkt = CrrepaProtocolCodec.buildNotification(
                appType = 1,
                title = "Gemini",
                body = reply,
                maxBodyBytes = bleManager.capabilities.value.maxMessageBytes,
                mtu = bleManager.currentMtu()
            )
            bleManager.sendCommand(pkt, "Gemini Reply")
        }
    }

    private fun triggerWebhook() {
        val url = prefs.webhookUrl.trim()
        if (!url.startsWith("https://")) return
        scope.launch {
            runCatching {
                val req = Request.Builder()
                    .url(url)
                    .post("{\"event\":\"watch_macro\"}".toRequestBody())
                    .build()
                httpClient.newCall(req).execute().close()
            }
        }
    }
}

package dev.libremoy.companion.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRecorder
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.libremoy.companion.ble.CrrepaBleManager
import dev.libremoy.companion.data.local.dao.HealthDao
import dev.libremoy.companion.data.local.entity.VoiceRecordingEntity
import dev.libremoy.companion.data.prefs.AppPreferences
import dev.libremoy.companion.data.remote.GeminiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

enum class AudioCaptureMode {
    IDLE,
    LECTURE_RECORDING,
    GEMINI_LISTENING
}

data class AudioCaptureState(
    val mode: AudioCaptureMode = AudioCaptureMode.IDLE,
    val elapsedSec: Int = 0,
    val statusText: String = ""
)

@Singleton
class BackgroundAudioManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val bleManager: CrrepaBleManager,
    private val dao: HealthDao,
    private val prefs: AppPreferences,
    private val geminiClient: GeminiClient,
    private val ttsSpeaker: TtsSpeaker
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(AudioCaptureState())
    val state: StateFlow<AudioCaptureState> = _state.asStateFlow()

    private var recorder: MediaRecorder? = null
    private var activeFile: File? = null
    private var startTimeMs: Long = 0L
    private var timerJob: Job? = null
    private var geminiTimeoutJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var scoActive = false

    fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun toggleLectureRecording() {
        when (_state.value.mode) {
            AudioCaptureMode.LECTURE_RECORDING -> stopLectureRecording()
            AudioCaptureMode.GEMINI_LISTENING -> {
                stopAndSubmitGeminiClip()
            }
            AudioCaptureMode.IDLE -> startLectureRecording()
        }
    }

    fun triggerGeminiVoice() {
        when (_state.value.mode) {
            AudioCaptureMode.GEMINI_LISTENING -> {
                stopAndSubmitGeminiClip()
                return
            }
            AudioCaptureMode.LECTURE_RECORDING -> {
                bleManager.sendWatchMessage("Gemini", "Stop lecture REC first")
                return
            }
            AudioCaptureMode.IDLE -> Unit
        }

        if (!hasMicPermission()) {
            bleManager.logAppEvent("MIC", "Gemini Voice aborted: RECORD_AUDIO not granted")
            bleManager.sendWatchMessage("Gemini", "Gemini Err: Grant Mic")
            return
        }
        if (!geminiClient.isConfigured()) {
            bleManager.logAppEvent("AI", "Gemini Voice aborted: API key not configured")
            bleManager.sendWatchMessage("Gemini", "Gemini Err: No Key")
            return
        }

        val dir = File(context.cacheDir, "gemini_clips").apply { mkdirs() }
        val clipFile = File(dir, "ask_${System.currentTimeMillis()}.m4a")

        val started = startRecorderInternal(clipFile, AudioCaptureMode.GEMINI_LISTENING)
        if (!started) {
            bleManager.sendWatchMessage("Gemini", "Gemini Err: Mic Busy")
            return
        }

        bleManager.sendWatchMessage("Gemini", "Listening...")
        bleManager.logAppEvent("AI", "Gemini Voice listening (7s max)...")
        geminiTimeoutJob?.cancel()
        geminiTimeoutJob = scope.launch {
            delay(7_000L)
            if (_state.value.mode == AudioCaptureMode.GEMINI_LISTENING) {
                stopAndSubmitGeminiClip()
            }
        }
    }

    private fun startLectureRecording() {
        if (!hasMicPermission()) {
            bleManager.logAppEvent("MIC", "Lecture REC aborted: RECORD_AUDIO not granted")
            bleManager.sendWatchMessage("Recorder", "Rec Err: Grant Mic")
            return
        }

        val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir
        val recDir = File(baseDir, "LibreMoyRecordings").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val outFile = File(recDir, "Lecture_$stamp.m4a")

        if (!startRecorderInternal(outFile, AudioCaptureMode.LECTURE_RECORDING)) {
            bleManager.sendWatchMessage("Recorder", "Rec Err: Mic Failed")
            return
        }

        bleManager.sendWatchMessage("Recorder", "REC Started")
        bleManager.logAppEvent("MIC", "Lecture recording started: ${outFile.name}")
    }

    fun stopLectureRecording() {
        if (_state.value.mode != AudioCaptureMode.LECTURE_RECORDING) return
        val file = activeFile
        val durationSec = ((System.currentTimeMillis() - startTimeMs) / 1000L).toInt().coerceAtLeast(1)
        stopRecorderInternal()

        if (file == null || !file.exists()) {
            bleManager.sendWatchMessage("Recorder", "Rec Err: Save Failed")
            return
        }

        val mmss = "%02d:%02d".format(durationSec / 60, durationSec % 60)
        val shouldSummarize = prefs.autoSummarizeRecordings && geminiClient.isConfigured()
        bleManager.sendWatchMessage(
            "Recorder",
            if (shouldSummarize) "Saved ($mmss) - Summarizing..." else "Saved ($mmss)"
        )
        bleManager.logAppEvent("MIC", "Saved recording ${file.name} (${durationSec}s)")

        scope.launch {
            val title = "Recording ${SimpleDateFormat("MMM dd HH:mm", Locale.getDefault()).format(Date(startTimeMs))}"
            val id = dao.insertVoiceRecording(
                VoiceRecordingEntity(
                    title = title,
                    filePath = file.absolutePath,
                    createdAtMs = startTimeMs,
                    durationSec = durationSec,
                    aiStatus = if (shouldSummarize) "PENDING" else "NONE"
                )
            )
            if (shouldSummarize) {
                summarizeRecording(id)
            }
        }
    }

    private fun stopAndSubmitGeminiClip() {
        geminiTimeoutJob?.cancel()
        if (_state.value.mode != AudioCaptureMode.GEMINI_LISTENING) return
        val clipFile = activeFile
        stopRecorderInternal()

        if (clipFile == null || !clipFile.exists() || clipFile.length() == 0L) {
            bleManager.sendWatchMessage("Gemini", "Gemini Err: Empty Clip")
            return
        }

        bleManager.sendWatchMessage("Gemini", "Thinking...")
        scope.launch {
            val maxChars = bleManager.capabilities.value.maxMessageBytes
            val res = geminiClient.askWithAudio(clipFile, maxChars)
            clipFile.delete()
            res.fold(
                onSuccess = { reply ->
                    bleManager.sendWatchMessage("Gemini", reply)
                    bleManager.logAppEvent("AI", "Gemini reply pushed (${reply.length} chars)")
                    if (prefs.geminiTtsReadAloud) {
                        ttsSpeaker.speak(reply)
                    }
                },
                onFailure = { err ->
                    val shortErr = "Gemini Err: ${(err.message ?: "Failed").take(28)}"
                    bleManager.sendWatchMessage("Gemini", shortErr)
                    bleManager.logAppEvent("AI", "Gemini Voice failed: ${err.message}")
                }
            )
        }
    }

    fun summarizeRecording(recordingId: Long) {
        scope.launch {
            val existing = dao.getVoiceRecording(recordingId) ?: return@launch
            if (!geminiClient.isConfigured()) {
                dao.updateVoiceRecording(existing.copy(aiStatus = "ERROR", aiError = "Gemini API key not configured"))
                return@launch
            }
            dao.updateVoiceRecording(existing.copy(aiStatus = "PENDING", aiError = ""))
            val file = File(existing.filePath)
            val result = geminiClient.transcribeAndSummarizeLecture(file)
            result.fold(
                onSuccess = { ai ->
                    dao.updateVoiceRecording(
                        existing.copy(
                            title = ai.title,
                            watchSummary = ai.watchSummary,
                            studyNotes = ai.studyNotes,
                            transcript = ai.transcript,
                            aiStatus = "DONE",
                            aiError = ""
                        )
                    )
                    bleManager.sendWatchMessage("Notes Ready", ai.watchSummary)
                    bleManager.logAppEvent("AI", "Lecture notes ready: ${ai.title}")
                },
                onFailure = { err ->
                    val msg = err.message ?: "Summarization failed"
                    dao.updateVoiceRecording(existing.copy(aiStatus = "ERROR", aiError = msg))
                    bleManager.sendWatchMessage("Gemini", "Gemini Err: ${msg.take(28)}")
                    bleManager.logAppEvent("AI", "Lecture summary failed: $msg")
                }
            )
        }
    }

    private fun startRecorderInternal(outputFile: File, mode: AudioCaptureMode): Boolean {
        return runCatching {
            acquireWakeLock()
            configureMicRouting()

            // Ensure BleForegroundService upgrades foreground type to include MICROPHONE before MediaRecorder starts
            BleForegroundService.promoteMicrophoneForeground(context)

            val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            rec.setAudioSource(MediaRecorder.AudioSource.MIC)
            rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            rec.setAudioChannels(1)
            rec.setAudioSamplingRate(44_100)
            rec.setAudioEncodingBitRate(64_000)
            rec.setOutputFile(outputFile.absolutePath)
            rec.prepare()
            rec.start()

            recorder = rec
            activeFile = outputFile
            startTimeMs = System.currentTimeMillis()
            _state.value = AudioCaptureState(
                mode = mode,
                elapsedSec = 0,
                statusText = if (mode == AudioCaptureMode.GEMINI_LISTENING) "Listening..." else "Recording 00:00"
            )
            startTimerLoop(mode)
            true
        }.getOrElse { err ->
            bleManager.logAppEvent("MIC", "MediaRecorder start error: ${err.message}")
            stopRecorderInternal()
            false
        }
    }

    private fun stopRecorderInternal() {
        timerJob?.cancel()
        timerJob = null
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null
        releaseMicRouting()
        releaseWakeLock()
        _state.value = AudioCaptureState(mode = AudioCaptureMode.IDLE, elapsedSec = 0, statusText = "")
        BleForegroundService.restoreDeviceForeground(context)
    }

    private fun startTimerLoop(mode: AudioCaptureMode) {
        timerJob?.cancel()
        timerJob = scope.launch {
            while (_state.value.mode == mode) {
                delay(1000L)
                val sec = ((System.currentTimeMillis() - startTimeMs) / 1000L).toInt().coerceAtLeast(0)
                val txt = if (mode == AudioCaptureMode.GEMINI_LISTENING) {
                    "Listening... (${sec}s)"
                } else {
                    "Recording %02d:%02d".format(sec / 60, sec % 60)
                }
                _state.value = AudioCaptureState(mode = mode, elapsedSec = sec, statusText = txt)
            }
        }
    }

    private fun configureMicRouting() {
        if (!prefs.useWatchBluetoothMic) return
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val btSco = am.availableCommunicationDevices.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
            }
            if (btSco != null) {
                scoActive = am.setCommunicationDevice(btSco)
            }
        } else {
            @Suppress("DEPRECATION")
            if (am.isBluetoothScoAvailableOffCall) {
                @Suppress("DEPRECATION")
                am.startBluetoothSco()
                scoActive = true
            }
        }
    }

    private fun releaseMicRouting() {
        if (!scoActive) return
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            am.clearCommunicationDevice()
        } else {
            @Suppress("DEPRECATION")
            am.stopBluetoothSco()
        }
        scoActive = false
    }

    private fun acquireWakeLock() {
        releaseWakeLock()
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "LibreMoy:AudioRecording").apply {
            acquire(3 * 60 * 60 * 1000L) // up to 3 hours for lectures
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
    }
}

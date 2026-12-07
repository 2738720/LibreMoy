package dev.libremoy.companion.service

import dev.libremoy.companion.ble.CrrepaBleManager
import dev.libremoy.companion.ble.protocol.CrrepaProtocolCodec
import dev.libremoy.companion.data.prefs.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

data class RestTimerState(
    val totalSeconds: Int = 90,
    val remainingSeconds: Int = 0,
    val isRunning: Boolean = false,
    val isPaused: Boolean = false
) {
    val isActive: Boolean get() = isRunning || isPaused
}

@Singleton
class RestTimerManager @Inject constructor(
    private val bleManager: CrrepaBleManager,
    private val prefs: AppPreferences
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(RestTimerState(totalSeconds = prefs.defaultRestTimerSec))
    val state: StateFlow<RestTimerState> = _state.asStateFlow()
    private var timerJob: Job? = null

    fun start(seconds: Int = prefs.defaultRestTimerSec) {
        timerJob?.cancel()
        val clean = seconds.coerceIn(5, 3600)
        prefs.defaultRestTimerSec = clean
        _state.value = RestTimerState(totalSeconds = clean, remainingSeconds = clean, isRunning = true, isPaused = false)
        launchTicker()
    }

    fun startOrResetFromWatch() {
        val dur = prefs.defaultRestTimerSec
        start(dur)
        bleManager.sendWatchMessage("Rest Timer", "Started ${dur}s rest")
    }

    fun togglePause() {
        val cur = _state.value
        if (!cur.isActive) return
        if (cur.isPaused) {
            _state.value = cur.copy(isRunning = true, isPaused = false)
            launchTicker()
        } else {
            timerJob?.cancel()
            _state.value = cur.copy(isRunning = false, isPaused = true)
        }
    }

    fun reset() {
        val cur = _state.value
        if (cur.totalSeconds <= 0) return
        start(cur.totalSeconds)
    }

    fun cancel() {
        timerJob?.cancel()
        _state.value = RestTimerState(totalSeconds = prefs.defaultRestTimerSec)
    }

    private fun launchTicker() {
        timerJob?.cancel()
        timerJob = scope.launch {
            while (true) {
                delay(1000L)
                val cur = _state.value
                if (!cur.isRunning) break
                val next = cur.remainingSeconds - 1
                if (next <= 0) {
                    _state.value = RestTimerState(totalSeconds = cur.totalSeconds)
                    bleManager.sendCommand(CrrepaProtocolCodec.buzzWatch(bleManager.currentMtu()), "Rest Timer Done")
                    bleManager.sendWatchMessage("Rest Timer", "Time is up! Next set.")
                    break
                } else {
                    _state.value = cur.copy(remainingSeconds = next)
                }
            }
        }
    }
}

package dev.libremoy.companion.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import dagger.hilt.android.AndroidEntryPoint
import dev.libremoy.companion.LibreMoyApp
import dev.libremoy.companion.MainActivity
import dev.libremoy.companion.R
import dev.libremoy.companion.ble.BleConnectionState
import dev.libremoy.companion.ble.CrrepaBleManager
import dev.libremoy.companion.ble.WatchEvent
import dev.libremoy.companion.ble.protocol.CrrepaProtocolCodec
import dev.libremoy.companion.data.local.dao.HealthDao
import dev.libremoy.companion.data.local.entity.BatteryLogEntity
import dev.libremoy.companion.data.local.entity.BloodPressureEntity
import dev.libremoy.companion.data.local.entity.DailyStepsEntity
import dev.libremoy.companion.data.local.entity.HeartRateEntity
import dev.libremoy.companion.data.local.entity.SleepRecordEntity
import dev.libremoy.companion.data.local.entity.SpO2Entity
import dev.libremoy.companion.data.prefs.AppPreferences
import dev.libremoy.companion.data.remote.OpenMeteoClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

@AndroidEntryPoint
class BleForegroundService : Service() {

    @Inject lateinit var bleManager: CrrepaBleManager
    @Inject lateinit var dao: HealthDao
    @Inject lateinit var prefs: AppPreferences
    @Inject lateinit var openMeteoClient: OpenMeteoClient
    @Inject lateinit var macroExecutor: WatchMacroExecutor

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var findPhonePlayer: MediaPlayer? = null
    private var lastLowBatAlertMs = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForegroundCompat()
        observeConnectionForNotification()
        observeWatchEvents()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_FIND_PHONE) {
            stopFindPhoneRing()
            return START_STICKY
        }
        val mac = prefs.pairedMac
        if (!mac.isNullOrBlank() && bleManager.connectionState.value == BleConnectionState.DISCONNECTED) {
            bleManager.connect(mac, prefs.pairedName)
        }
        return START_STICKY
    }

    private fun startForegroundCompat() {
        val notif = buildStatusNotification(BleConnectionState.DISCONNECTED, null)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID_STATUS, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        } else {
            startForeground(NOTIF_ID_STATUS, notif)
        }
    }

    private fun observeConnectionForNotification() {
        scope.launch {
            combine(bleManager.connectionState, bleManager.batteryPercent) { state, bat ->
                state to bat
            }.collect { (state, bat) ->
                val nm = getSystemService(NotificationManager::class.java)
                nm.notify(NOTIF_ID_STATUS, buildStatusNotification(state, bat))
            }
        }
    }

    private fun observeWatchEvents() {
        scope.launch {
            bleManager.watchEvents.collect { event ->
                val today = LocalDate.now().toString()
                when (event) {
                    is WatchEvent.StepsSample -> {
                        dao.upsertDailySteps(
                            DailyStepsEntity(
                                dateIso = today,
                                steps = event.summary.steps,
                                calories = event.summary.calories,
                                distanceMeters = event.summary.distanceMeters,
                                activeMinutes = event.summary.activeMinutes
                            )
                        )
                    }
                    is WatchEvent.HeartRateSample -> {
                        dao.insertHeartRate(HeartRateEntity(timestampMs = System.currentTimeMillis(), bpm = event.bpm))
                    }
                    is WatchEvent.SpO2Sample -> {
                        dao.insertSpO2(SpO2Entity(timestampMs = System.currentTimeMillis(), percent = event.spo2))
                    }
                    is WatchEvent.BloodPressureSample -> {
                        dao.insertBloodPressure(
                            BloodPressureEntity(
                                timestampMs = System.currentTimeMillis(),
                                systolic = event.systolic,
                                diastolic = event.diastolic
                            )
                        )
                    }
                    is WatchEvent.SleepSample -> {
                        dao.upsertSleep(
                            SleepRecordEntity(
                                dateIso = today,
                                deepMinutes = event.summary.deepMinutes,
                                lightMinutes = event.summary.lightMinutes,
                                remMinutes = event.summary.remMinutes,
                                awakeMinutes = event.summary.awakeMinutes,
                                totalMinutes = event.summary.totalMinutes
                            )
                        )
                    }
                    is WatchEvent.BatterySample -> {
                        dao.insertBatteryLog(BatteryLogEntity(timestampMs = System.currentTimeMillis(), percent = event.percent))
                        if (prefs.lowBatteryAlert && event.percent <= 15 && System.currentTimeMillis() - lastLowBatAlertMs > 3_600_000L) {
                            lastLowBatAlertMs = System.currentTimeMillis()
                            postAlertNotification("Watch Battery Low", "iTime Elite battery is at ${event.percent}%.")
                        }
                    }
                    WatchEvent.WeatherRequested -> {
                        val weather = openMeteoClient.fetchWeather(prefs.weatherCity, prefs.weatherLat, prefs.weatherLon)
                        if (weather != null) {
                            CrrepaProtocolCodec.buildTodayWeatherPackets(weather, bleManager.currentMtu()).forEach {
                                bleManager.sendCommand(it, "Weather Sync")
                            }
                        }
                    }
                    is WatchEvent.FindPhone -> {
                        if (event.active) {
                            if (prefs.macroFindPhone.id != "none") {
                                macroExecutor.executeMacro(prefs.macroFindPhone)
                            } else {
                                startFindPhoneRing()
                            }
                        } else {
                            stopFindPhoneRing()
                        }
                    }
                    WatchEvent.CameraShutter -> macroExecutor.executeMacro(prefs.macroCameraShutter)
                    WatchEvent.SosTriggered -> macroExecutor.executeMacro(prefs.macroSos)
                    is WatchEvent.PhoneOperation -> macroExecutor.executePhoneOp(event.op)
                    is WatchEvent.AiAgentEvent -> {
                        if (event.subCmd == 1 || event.subCmd == 6) {
                            macroExecutor.executeMacro(dev.libremoy.companion.data.prefs.WatchMacroAction.GEMINI_VOICE)
                        }
                    }
                    is WatchEvent.UnexpectedDisconnect -> {
                        if (prefs.antiLeaveBehind) {
                            postAlertNotification(
                                "Watch Disconnected",
                                "Lost BLE connection to ${prefs.pairedName ?: event.mac}. Did you leave your watch or phone behind?"
                            )
                        }
                    }
                    is WatchEvent.IncomingCallNumber -> Unit
                }
            }
        }
    }

    private fun startFindPhoneRing() {
        stopFindPhoneRing()
        runCatching {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            am.setStreamVolume(AudioManager.STREAM_ALARM, maxVol, 0)
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            findPhonePlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(this@BleForegroundService, uri)
                isLooping = true
                prepare()
                start()
            }
            val stopIntent = PendingIntent.getService(
                this,
                1,
                Intent(this, BleForegroundService::class.java).setAction(ACTION_STOP_FIND_PHONE),
                PendingIntent.FLAG_IMMUTABLE
            )
            val nm = getSystemService(NotificationManager::class.java)
            nm.notify(
                NOTIF_ID_ALERT,
                NotificationCompat.Builder(this, LibreMoyApp.CHANNEL_ALERTS)
                    .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                    .setContentTitle("Find My Phone")
                    .setContentText("Triggered from watch. Tap to silence.")
                    .addAction(0, "Stop Ringing", stopIntent)
                    .setContentIntent(stopIntent)
                    .setAutoCancel(true)
                    .build()
            )
        }
    }

    private fun stopFindPhoneRing() {
        runCatching {
            findPhonePlayer?.stop()
            findPhonePlayer?.release()
        }
        findPhonePlayer = null
    }

    private fun postAlertNotification(title: String, text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(
            NOTIF_ID_ALERT,
            NotificationCompat.Builder(this, LibreMoyApp.CHANNEL_ALERTS)
                .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
                .setContentTitle(title)
                .setContentText(text)
                .setAutoCancel(true)
                .build()
        )
    }

    private fun buildStatusNotification(state: BleConnectionState, battery: Int?): Notification {
        val statusText = when (state) {
            BleConnectionState.READY -> {
                val batStr = battery?.let { " | Battery $it%" } ?: ""
                "Connected to ${prefs.pairedName ?: prefs.pairedMac ?: "Watch"}$batStr"
            }
            BleConnectionState.CONNECTING, BleConnectionState.DISCOVERING_SERVICES -> "Connecting to watch..."
            BleConnectionState.SCANNING -> "Scanning for watch..."
            BleConnectionState.DISCONNECTED -> "Disconnected"
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, LibreMoyApp.CHANNEL_BLE_STATUS)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("LibreMoy")
            .setContentText(statusText)
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        stopFindPhoneRing()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val NOTIF_ID_STATUS = 1001
        private const val NOTIF_ID_ALERT = 1002
        const val ACTION_STOP_FIND_PHONE = "dev.libremoy.companion.STOP_FIND_PHONE"

        fun start(context: Context) {
            val intent = Intent(context, BleForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}

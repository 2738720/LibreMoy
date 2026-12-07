package dev.libremoy.companion

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.HiltAndroidApp
import dev.libremoy.companion.data.health.HealthSyncWorker
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@HiltAndroidApp
class LibreMoyApp : Application(), Configuration.Provider {

    @Inject lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder()
            .setWorkerFactory(workerFactory)
            .build()

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        scheduleBackgroundSync()
    }

    private fun createNotificationChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_BLE_STATUS,
                "Watch Connection",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Persistent connection status and battery level"
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ALERTS,
                "Watch Alerts & Timers",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Find My Phone, Anti-Leave-Behind, Low Battery, and Rest Timer alerts"
            }
        )
    }

    private fun scheduleBackgroundSync() {
        val work = PeriodicWorkRequestBuilder<HealthSyncWorker>(4, TimeUnit.HOURS).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "libremoy_health_sync",
            ExistingPeriodicWorkPolicy.KEEP,
            work
        )
    }

    companion object {
        const val CHANNEL_BLE_STATUS = "ble_status"
        const val CHANNEL_ALERTS = "watch_alerts"
    }
}

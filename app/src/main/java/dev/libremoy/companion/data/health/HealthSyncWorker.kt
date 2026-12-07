package dev.libremoy.companion.data.health

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dev.libremoy.companion.ble.BleConnectionState
import dev.libremoy.companion.ble.CrrepaBleManager
import dev.libremoy.companion.data.prefs.AppPreferences
import dev.libremoy.companion.data.remote.GeminiClient
import java.time.LocalDate
import java.util.Calendar

@HiltWorker
class HealthSyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val healthConnectManager: HealthConnectManager,
    private val prefs: AppPreferences,
    private val bleManager: CrrepaBleManager,
    private val geminiClient: GeminiClient,
    private val morningBriefingHelper: MorningBriefingHelper
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (healthConnectManager.isAvailable() && healthConnectManager.hasAllPermissions()) {
            healthConnectManager.syncAll()
        }

        val today = LocalDate.now().toString()
        if (prefs.morningBriefingEnabled &&
            prefs.lastMorningBriefingDate != today &&
            geminiClient.isConfigured() &&
            bleManager.connectionState.value == BleConnectionState.READY
        ) {
            val now = Calendar.getInstance()
            val nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
            val targetMin = prefs.morningBriefingHour * 60 + prefs.morningBriefingMinute
            if (nowMin >= targetMin && nowMin <= targetMin + 240) {
                morningBriefingHelper.sendBriefing(isTest = false).onSuccess {
                    prefs.lastMorningBriefingDate = today
                }
            }
        }
        return Result.success()
    }
}

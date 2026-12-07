package dev.libremoy.companion.data.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Length
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.libremoy.companion.data.local.dao.HealthDao
import dev.libremoy.companion.data.prefs.AppPreferences
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class HealthConnectManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: HealthDao,
    private val prefs: AppPreferences
) {
    val requiredPermissions = setOf(
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getWritePermission(StepsRecord::class),
        HealthPermission.getWritePermission(HeartRateRecord::class),
        HealthPermission.getWritePermission(SleepSessionRecord::class),
        HealthPermission.getWritePermission(DistanceRecord::class),
        HealthPermission.getWritePermission(TotalCaloriesBurnedRecord::class),
        HealthPermission.getWritePermission(ExerciseSessionRecord::class)
    )

    fun getSdkStatus(): Int = HealthConnectClient.getSdkStatus(context)

    fun isAvailable(): Boolean = getSdkStatus() == HealthConnectClient.SDK_AVAILABLE

    private fun clientOrNull(): HealthConnectClient? =
        if (isAvailable()) HealthConnectClient.getOrCreate(context) else null

    suspend fun hasAllPermissions(): Boolean {
        val client = clientOrNull() ?: return false
        val granted = client.permissionController.getGrantedPermissions()
        return granted.containsAll(requiredPermissions)
    }

    suspend fun syncAll(): Result<Int> = runCatching {
        val client = clientOrNull() ?: throw IllegalStateException("Health Connect not available")
        val granted = client.permissionController.getGrantedPermissions()
        if (!granted.containsAll(requiredPermissions)) {
            throw SecurityException("Missing Health Connect permissions")
        }

        val zone = ZoneId.systemDefault()
        val zoneOffset = zone.rules.getOffset(Instant.now())
        val recordMeta = Metadata.unknownRecordingMethod()
        var syncedCount = 0

        // 1. Steps, Distance, Calories
        val stepsList = dao.getAllSteps().take(7)
        for (day in stepsList) {
            val date = runCatching { LocalDate.parse(day.dateIso) }.getOrNull() ?: continue
            val start = date.atStartOfDay(zone).toInstant()
            val end = date.plusDays(1).atStartOfDay(zone).toInstant().minusSeconds(1)
            if (day.steps > 0) {
                client.insertRecords(
                    listOf(
                        StepsRecord(
                            count = day.steps.toLong(),
                            startTime = start,
                            endTime = end,
                            startZoneOffset = zoneOffset,
                            endZoneOffset = zoneOffset,
                            metadata = recordMeta
                        )
                    )
                )
                syncedCount++
            }
            if (day.distanceMeters > 0) {
                client.insertRecords(
                    listOf(
                        DistanceRecord(
                            distance = Length.meters(day.distanceMeters.toDouble()),
                            startTime = start,
                            endTime = end,
                            startZoneOffset = zoneOffset,
                            endZoneOffset = zoneOffset,
                            metadata = recordMeta
                        )
                    )
                )
            }
            if (day.calories > 0) {
                client.insertRecords(
                    listOf(
                        TotalCaloriesBurnedRecord(
                            energy = Energy.kilocalories(day.calories.toDouble()),
                            startTime = start,
                            endTime = end,
                            startZoneOffset = zoneOffset,
                            endZoneOffset = zoneOffset,
                            metadata = recordMeta
                        )
                    )
                )
            }
        }

        // 2. Heart Rate samples
        val hrList = dao.getAllHeartRate().take(100)
        if (hrList.isNotEmpty()) {
            val samples = hrList.map {
                HeartRateRecord.Sample(Instant.ofEpochMilli(it.timestampMs), it.bpm.toLong())
            }.sortedBy { it.time }
            client.insertRecords(
                listOf(
                    HeartRateRecord(
                        startTime = samples.first().time,
                        endTime = samples.last().time.plusSeconds(1),
                        startZoneOffset = zoneOffset,
                        endZoneOffset = zoneOffset,
                        samples = samples,
                        metadata = recordMeta
                    )
                )
            )
            syncedCount += samples.size
        }

        // 3. Sleep sessions
        val sleepList = dao.getAllSleep().take(7)
        for (sleep in sleepList) {
            if (sleep.totalMinutes <= 0) continue
            val date = runCatching { LocalDate.parse(sleep.dateIso) }.getOrNull() ?: continue
            val end = date.atTime(7, 0).atZone(zone).toInstant()
            val start = end.minusSeconds(sleep.totalMinutes * 60L)
            client.insertRecords(
                listOf(
                    SleepSessionRecord(
                        startTime = start,
                        endTime = end,
                        startZoneOffset = zoneOffset,
                        endZoneOffset = zoneOffset,
                        title = "LibreMoy Sleep",
                        metadata = recordMeta
                    )
                )
            )
            syncedCount++
        }

        // 4. Workouts
        val workouts = dao.getAllWorkouts().take(20)
        for (w in workouts) {
            client.insertRecords(
                listOf(
                    ExerciseSessionRecord(
                        startTime = Instant.ofEpochMilli(w.startTimeMs),
                        endTime = Instant.ofEpochMilli(w.endTimeMs.coerceAtLeast(w.startTimeMs + 60_000L)),
                        startZoneOffset = zoneOffset,
                        endZoneOffset = zoneOffset,
                        exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT,
                        title = w.typeName,
                        metadata = recordMeta
                    )
                )
            )
            syncedCount++
        }

        prefs.lastHealthConnectSyncMs = System.currentTimeMillis()
        syncedCount
    }
}

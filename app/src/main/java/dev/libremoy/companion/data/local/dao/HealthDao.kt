package dev.libremoy.companion.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import dev.libremoy.companion.data.local.entity.AlarmEntity
import dev.libremoy.companion.data.local.entity.AppNotificationRuleEntity
import dev.libremoy.companion.data.local.entity.BatteryLogEntity
import dev.libremoy.companion.data.local.entity.BloodPressureEntity
import dev.libremoy.companion.data.local.entity.BodyTempEntity
import dev.libremoy.companion.data.local.entity.DailyStepsEntity
import dev.libremoy.companion.data.local.entity.HeartRateEntity
import dev.libremoy.companion.data.local.entity.LocationPinEntity
import dev.libremoy.companion.data.local.entity.SleepRecordEntity
import dev.libremoy.companion.data.local.entity.SpO2Entity
import dev.libremoy.companion.data.local.entity.VoiceRecordingEntity
import dev.libremoy.companion.data.local.entity.WorkoutEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface HealthDao {
    // Steps
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailySteps(entity: DailyStepsEntity)

    @Query("SELECT * FROM daily_steps ORDER BY dateIso DESC LIMIT :limit")
    fun observeRecentSteps(limit: Int = 30): Flow<List<DailyStepsEntity>>

    @Query("SELECT * FROM daily_steps ORDER BY dateIso DESC")
    suspend fun getAllSteps(): List<DailyStepsEntity>

    // Heart Rate
    @Insert
    suspend fun insertHeartRate(entity: HeartRateEntity)

    @Query("SELECT * FROM heart_rate ORDER BY timestampMs DESC LIMIT :limit")
    fun observeRecentHeartRate(limit: Int = 500): Flow<List<HeartRateEntity>>

    @Query("SELECT * FROM heart_rate ORDER BY timestampMs DESC")
    suspend fun getAllHeartRate(): List<HeartRateEntity>

    // Sleep
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSleep(entity: SleepRecordEntity)

    @Query("SELECT * FROM sleep_records ORDER BY dateIso DESC LIMIT :limit")
    fun observeRecentSleep(limit: Int = 30): Flow<List<SleepRecordEntity>>

    @Query("SELECT * FROM sleep_records ORDER BY dateIso DESC")
    suspend fun getAllSleep(): List<SleepRecordEntity>

    // SpO2
    @Insert
    suspend fun insertSpO2(entity: SpO2Entity)

    @Query("SELECT * FROM spo2_records ORDER BY timestampMs DESC LIMIT :limit")
    fun observeRecentSpO2(limit: Int = 50): Flow<List<SpO2Entity>>

    @Query("SELECT * FROM spo2_records ORDER BY timestampMs DESC")
    suspend fun getAllSpO2(): List<SpO2Entity>

    // Blood Pressure
    @Insert
    suspend fun insertBloodPressure(entity: BloodPressureEntity)

    @Query("SELECT * FROM bp_records ORDER BY timestampMs DESC LIMIT :limit")
    fun observeRecentBp(limit: Int = 50): Flow<List<BloodPressureEntity>>

    @Query("SELECT * FROM bp_records ORDER BY timestampMs DESC")
    suspend fun getAllBp(): List<BloodPressureEntity>

    // Body Temp
    @Insert
    suspend fun insertBodyTemp(entity: BodyTempEntity)

    @Query("SELECT * FROM temp_records ORDER BY timestampMs DESC LIMIT :limit")
    fun observeRecentTemp(limit: Int = 50): Flow<List<BodyTempEntity>>

    @Query("SELECT * FROM temp_records ORDER BY timestampMs DESC")
    suspend fun getAllTemp(): List<BodyTempEntity>

    // Workouts
    @Insert
    suspend fun insertWorkout(entity: WorkoutEntity)

    @Query("SELECT * FROM workout_records ORDER BY startTimeMs DESC LIMIT :limit")
    fun observeRecentWorkouts(limit: Int = 30): Flow<List<WorkoutEntity>>

    @Query("SELECT * FROM workout_records ORDER BY startTimeMs DESC")
    suspend fun getAllWorkouts(): List<WorkoutEntity>

    // Battery Logs
    @Insert
    suspend fun insertBatteryLog(entity: BatteryLogEntity)

    @Query("SELECT * FROM battery_logs ORDER BY timestampMs DESC LIMIT :limit")
    fun observeBatteryLogs(limit: Int = 100): Flow<List<BatteryLogEntity>>

    // Notification Rules
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertNotificationRule(rule: AppNotificationRuleEntity)

    @Query("SELECT * FROM app_notification_rules ORDER BY appLabel ASC")
    fun observeNotificationRules(): Flow<List<AppNotificationRuleEntity>>

    @Query("SELECT * FROM app_notification_rules WHERE packageName = :pkg LIMIT 1")
    suspend fun getNotificationRule(pkg: String): AppNotificationRuleEntity?

    // Alarms
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAlarm(alarm: AlarmEntity)

    @Query("SELECT * FROM alarm_entries ORDER BY id ASC")
    fun observeAlarms(): Flow<List<AlarmEntity>>

    @Query("DELETE FROM alarm_entries WHERE id = :id")
    suspend fun deleteAlarm(id: Int)

    // Voice Recordings
    @Insert
    suspend fun insertVoiceRecording(rec: VoiceRecordingEntity): Long

    @Update
    suspend fun updateVoiceRecording(rec: VoiceRecordingEntity)

    @Query("SELECT * FROM voice_recordings ORDER BY createdAtMs DESC")
    fun observeVoiceRecordings(): Flow<List<VoiceRecordingEntity>>

    @Query("SELECT * FROM voice_recordings WHERE id = :id LIMIT 1")
    suspend fun getVoiceRecording(id: Long): VoiceRecordingEntity?

    @Query("DELETE FROM voice_recordings WHERE id = :id")
    suspend fun deleteVoiceRecording(id: Long)

    // Location Pins
    @Insert
    suspend fun insertLocationPin(pin: LocationPinEntity): Long

    @Query("SELECT * FROM location_pins ORDER BY timestampMs DESC LIMIT 50")
    fun observeLocationPins(): Flow<List<LocationPinEntity>>

    @Query("DELETE FROM location_pins WHERE id = :id")
    suspend fun deleteLocationPin(id: Long)
}

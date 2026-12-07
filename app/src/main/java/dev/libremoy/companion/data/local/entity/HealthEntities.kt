package dev.libremoy.companion.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "daily_steps")
data class DailyStepsEntity(
    @PrimaryKey val dateIso: String, // yyyy-MM-dd
    val steps: Int,
    val calories: Int,
    val distanceMeters: Int,
    val activeMinutes: Int,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "heart_rate")
data class HeartRateEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val bpm: Int
)

@Entity(tableName = "sleep_records")
data class SleepRecordEntity(
    @PrimaryKey val dateIso: String,
    val deepMinutes: Int,
    val lightMinutes: Int,
    val remMinutes: Int,
    val awakeMinutes: Int,
    val totalMinutes: Int,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "spo2_records")
data class SpO2Entity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val percent: Int
)

@Entity(tableName = "bp_records")
data class BloodPressureEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val systolic: Int,
    val diastolic: Int
)

@Entity(tableName = "temp_records")
data class BodyTempEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val celsius: Float
)

@Entity(tableName = "workout_records")
data class WorkoutEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startTimeMs: Long,
    val endTimeMs: Long,
    val typeName: String,
    val calories: Int,
    val distanceMeters: Int,
    val avgHeartRate: Int
)

@Entity(tableName = "battery_logs")
data class BatteryLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val percent: Int
)

@Entity(tableName = "app_notification_rules")
data class AppNotificationRuleEntity(
    @PrimaryKey val packageName: String,
    val appLabel: String,
    val enabled: Boolean,
    val keywordWhitelist: String = "",
    val keywordBlacklist: String = ""
)

@Entity(tableName = "alarm_entries")
data class AlarmEntity(
    @PrimaryKey val id: Int,
    val enabled: Boolean,
    val hour: Int,
    val minute: Int,
    val repeatMask: Int = 127,
    val label: String = ""
)

@Entity(tableName = "voice_recordings")
data class VoiceRecordingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val filePath: String,
    val createdAtMs: Long,
    val durationSec: Int,
    val watchSummary: String = "",
    val studyNotes: String = "",
    val transcript: String = "",
    val aiStatus: String = "NONE", // NONE, PENDING, DONE, ERROR
    val aiError: String = ""
)

@Entity(tableName = "location_pins")
data class LocationPinEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val latitude: Double,
    val longitude: Double,
    val note: String = ""
)

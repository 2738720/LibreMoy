package dev.libremoy.companion.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import dev.libremoy.companion.data.local.dao.HealthDao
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

@Database(
    entities = [
        DailyStepsEntity::class,
        HeartRateEntity::class,
        SleepRecordEntity::class,
        SpO2Entity::class,
        BloodPressureEntity::class,
        BodyTempEntity::class,
        WorkoutEntity::class,
        BatteryLogEntity::class,
        AppNotificationRuleEntity::class,
        AlarmEntity::class,
        VoiceRecordingEntity::class,
        LocationPinEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class LibreMoyDatabase : RoomDatabase() {
    abstract fun healthDao(): HealthDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE alarm_entries ADD COLUMN label TEXT NOT NULL DEFAULT ''")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS voice_recordings (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        title TEXT NOT NULL,
                        filePath TEXT NOT NULL,
                        createdAtMs INTEGER NOT NULL,
                        durationSec INTEGER NOT NULL,
                        watchSummary TEXT NOT NULL,
                        studyNotes TEXT NOT NULL,
                        transcript TEXT NOT NULL,
                        aiStatus TEXT NOT NULL,
                        aiError TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS location_pins (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        timestampMs INTEGER NOT NULL,
                        latitude REAL NOT NULL,
                        longitude REAL NOT NULL,
                        note TEXT NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }
    }
}

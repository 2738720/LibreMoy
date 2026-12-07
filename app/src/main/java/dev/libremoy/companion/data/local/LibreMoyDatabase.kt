package dev.libremoy.companion.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import dev.libremoy.companion.data.local.dao.HealthDao
import dev.libremoy.companion.data.local.entity.AlarmEntity
import dev.libremoy.companion.data.local.entity.AppNotificationRuleEntity
import dev.libremoy.companion.data.local.entity.BatteryLogEntity
import dev.libremoy.companion.data.local.entity.BloodPressureEntity
import dev.libremoy.companion.data.local.entity.BodyTempEntity
import dev.libremoy.companion.data.local.entity.DailyStepsEntity
import dev.libremoy.companion.data.local.entity.HeartRateEntity
import dev.libremoy.companion.data.local.entity.SleepRecordEntity
import dev.libremoy.companion.data.local.entity.SpO2Entity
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
        AlarmEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class LibreMoyDatabase : RoomDatabase() {
    abstract fun healthDao(): HealthDao
}

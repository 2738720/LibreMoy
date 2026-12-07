# LibreMoy ProGuard / R8 Rules

# Keep Room entities & DAOs
-keep class dev.libremoy.companion.data.local.entity.** { *; }
-keep class dev.libremoy.companion.data.local.dao.** { *; }

# Keep BLE protocol models
-keep class dev.libremoy.companion.ble.protocol.** { *; }

# Keep Health Connect client classes
-keep class androidx.health.connect.client.** { *; }

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**

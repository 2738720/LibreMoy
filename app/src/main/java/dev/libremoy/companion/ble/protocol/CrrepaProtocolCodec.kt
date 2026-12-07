package dev.libremoy.companion.ble.protocol

import android.graphics.Bitmap
import android.graphics.Color
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class StepSummary(val steps: Int, val calories: Int, val distanceMeters: Int, val activeMinutes: Int = 0)

data class SleepSummary(
    val deepMinutes: Int,
    val lightMinutes: Int,
    val remMinutes: Int,
    val awakeMinutes: Int,
    val totalMinutes: Int,
    val segments: List<SleepSegment>
)

data class SleepSegment(val type: Int, val startMinutesOfDay: Int, val endMinutesOfDay: Int, val durationMinutes: Int)

data class WatchFaceLayout(
    val timePosition: Int = 0,
    val timeTopContent: Int = 1,
    val timeBottomContent: Int = 0,
    val textColorRgb565: Int = 0xFFFF,
    val backgroundMd5: String = "",
    val width: Int = 240,
    val height: Int = 240,
    val thumbWidth: Int = 120,
    val thumbHeight: Int = 120,
    val compressionType: CompressionType = CompressionType.ORIGINAL
)

data class AlarmEntry(
    val id: Int,
    val enabled: Boolean,
    val hour: Int,
    val minute: Int,
    val repeatMask: Int = 127 // 127 = every day, 0 = once, bitmask Mon..Sun
)

data class WeatherPayload(
    val city: String,
    val tempC: Int,
    val weatherId: Int,
    val sunriseHour: Int = 6,
    val sunriseMinute: Int = 30,
    val sunsetHour: Int = 18,
    val sunsetMinute: Int = 30,
    val futureDays: List<Triple<Int, Int, Int>> = emptyList() // (weatherId, lowC, highC)
)

object CrrepaProtocolCodec {

    // --- Outgoing Command Builders ---

    fun queryDeviceInfo(mtu: Int): ByteArray =
        FeEaFramer.buildPacket(CrrepaOpcodes.CMD_QUERY_DEVICE_INFO, byteArrayOf(0), mtu)

    fun queryWatchFaceLayout(mtu: Int): ByteArray =
        FeEaFramer.buildPacket(CrrepaOpcodes.CMD_QUERY_WF_LAYOUT, null, mtu)

    fun queryMessageLength(mtu: Int): ByteArray =
        FeEaFramer.buildPacket(CrrepaOpcodes.CMD_QUERY_MSG_LEN, byteArrayOf(11), mtu)

    fun syncTime(mtu: Int): ByteArray {
        // mp8.b(): converts local wall-clock time to GMT+8 epoch seconds + weekday/8
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val wallStr = fmt.format(Date())
        fmt.timeZone = TimeZone.getTimeZone("GMT+8")
        val gmt8EpochSec = (fmt.parse(wallStr)?.time ?: System.currentTimeMillis()) / 1000L
        val payload = ByteArray(5)
        payload[0] = ((gmt8EpochSec shr 24) and 0xFF).toByte()
        payload[1] = ((gmt8EpochSec shr 16) and 0xFF).toByte()
        payload[2] = ((gmt8EpochSec shr 8) and 0xFF).toByte()
        payload[3] = (gmt8EpochSec and 0xFF).toByte()
        payload[4] = 8
        return FeEaFramer.buildPacket(CrrepaOpcodes.CMD_SYNC_TIME, payload, mtu)
    }

    fun syncTimezone(mtu: Int): ByteArray {
        // mp8.c()
        val offsetSec = TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 1000
        val payload = ByteArray(6)
        payload[0] = 7
        payload[1] = 0
        payload[2] = ((offsetSec shr 24) and 0xFF).toByte()
        payload[3] = ((offsetSec shr 16) and 0xFF).toByte()
        payload[4] = ((offsetSec shr 8) and 0xFF).toByte()
        payload[5] = (offsetSec and 0xFF).toByte()
        return FeEaFramer.buildPacket(CrrepaOpcodes.CMD_QUERY_MSG_LEN, payload, mtu)
    }

    fun setTimeSystem(is24Hour: Boolean, mtu: Int): ByteArray =
        FeEaFramer.buildPacket(CrrepaOpcodes.CMD_TIME_SYSTEM, byteArrayOf(if (is24Hour) 1 else 0), mtu)

    fun setMetricSystem(isMetric: Boolean, mtu: Int): ByteArray =
        FeEaFramer.buildPacket(CrrepaOpcodes.CMD_METRIC_SYSTEM, byteArrayOf(if (isMetric) 0 else 1), mtu)

    fun setTempUnit(isCelsius: Boolean, mtu: Int): ByteArray =
        FeEaFramer.buildPacket(CrrepaOpcodes.CMD_TEMP_UNIT, byteArrayOf(if (isCelsius) 0 else 1), mtu)

    fun setQuickView(enabled: Boolean, mtu: Int): ByteArray =
        FeEaFramer.buildPacket(CrrepaOpcodes.CMD_QUICK_VIEW, byteArrayOf(if (enabled) 1 else 0), mtu)

    fun setBrightness(level: Int, mtu: Int): ByteArray =
        FeEaFramer.buildPacket(CrrepaOpcodes.CMD_BRIGHTNESS, byteArrayOf(level.coerceIn(1, 100).toByte()), mtu)

    fun setDoNotDisturbPeriod(startHour: Int, startMin: Int, endHour: Int, endMin: Int, mtu: Int): ByteArray =
        FeEaFramer.buildPacket(
            0x06,
            byteArrayOf(startHour.toByte(), startMin.toByte(), endHour.toByte(), endMin.toByte()),
            mtu
        )

    fun setSedentaryReminder(enabled: Boolean, mtu: Int): ByteArray =
        FeEaFramer.buildPacket(CrrepaOpcodes.CMD_SEDENTARY, byteArrayOf(if (enabled) 1 else 0), mtu)

    fun setHeartRateInterval(minutes: Int, mtu: Int): ByteArray =
        FeEaFramer.buildPacket(CrrepaOpcodes.CMD_HEART_RATE_INTERVAL, byteArrayOf((minutes / 5).coerceAtLeast(0).toByte()), mtu)

    fun findWatch(start: Boolean, mtu: Int): ByteArray =
        FeEaFramer.buildPacket(CrrepaOpcodes.CMD_FIND_WATCH, byteArrayOf(if (start) 1 else 0xFF.toByte()), mtu)

    fun buzzWatch(mtu: Int): ByteArray =
        FeEaFramer.buildPacket(CrrepaOpcodes.CMD_BOUND_VIBRATION, byteArrayOf(12), mtu)

    fun syncSleep(mtu: Int): ByteArray =
        FeEaFramer.buildPacket(CrrepaOpcodes.CMD_SYNC_SLEEP, null, mtu)

    fun syncHeartRateHistory(mtu: Int): ByteArray =
        FeEaFramer.buildPacket(CrrepaOpcodes.CMD_SYNC_HIST_EXT, byteArrayOf(1, 0), mtu)

    fun startMeasureHeartRate(start: Boolean, mtu: Int): ByteArray =
        FeEaFramer.buildPacket(CrrepaOpcodes.CMD_START_ONCE_HR, byteArrayOf(if (start) 0 else 0xFF.toByte()), mtu)

    fun startMeasureSpO2(start: Boolean, mtu: Int): ByteArray =
        FeEaFramer.buildPacket(CrrepaOpcodes.CMD_START_SPO2, byteArrayOf(if (start) 0 else 0xFF.toByte()), mtu)

    fun startMeasureBloodPressure(start: Boolean, mtu: Int): ByteArray =
        FeEaFramer.buildPacket(
            CrrepaOpcodes.CMD_START_BP,
            if (start) byteArrayOf(0, 0, 0) else byteArrayOf(-1, -1, -1),
            mtu
        )

    fun setAlarm(alarm: AlarmEntry, mtu: Int): ByteArray {
        val payload = ByteArray(8)
        payload[0] = alarm.id.toByte()
        payload[1] = if (alarm.enabled) 1 else 0
        val mode: Int
        val dateEncoded: Int
        if (alarm.repeatMask == 0) {
            val cal = Calendar.getInstance()
            dateEncoded = ((cal.get(Calendar.YEAR) - 2015) shl 12) +
                ((cal.get(Calendar.MONTH) + 1) shl 8) +
                cal.get(Calendar.DAY_OF_MONTH)
            mode = 0
        } else {
            dateEncoded = 0
            mode = if (alarm.repeatMask == 127) 1 else 2
        }
        payload[2] = mode.toByte()
        payload[3] = alarm.hour.toByte()
        payload[4] = alarm.minute.toByte()
        payload[5] = ((dateEncoded shr 8) and 0xFF).toByte()
        payload[6] = (dateEncoded and 0xFF).toByte()
        payload[7] = alarm.repeatMask.toByte()
        return FeEaFramer.buildPacket(CrrepaOpcodes.CMD_SET_ALARM, payload, mtu)
    }

    fun buildNotification(appType: Int, title: String, body: String, maxBodyBytes: Int, mtu: Int): ByteArray {
        val cleanTitle = EmojiSanitizer.truncateUtf8(EmojiSanitizer.sanitize(title), 64, addEllipsis = false)
        val combined = if (cleanTitle.isNotBlank()) "$cleanTitle: ${EmojiSanitizer.sanitize(body)}" else EmojiSanitizer.sanitize(body)
        val limit = if (appType == 0) 38 else maxBodyBytes.coerceIn(38, 230)
        val truncated = EmojiSanitizer.truncateUtf8(combined, limit, addEllipsis = true)
        val textBytes = truncated.toByteArray(StandardCharsets.UTF_8)
        val payload = ByteArray(textBytes.size + 1)
        payload[0] = (appType and 0xFF).toByte()
        System.arraycopy(textBytes, 0, payload, 1, textBytes.size)
        return FeEaFramer.buildPacket(CrrepaOpcodes.CMD_SEND_NOTIFICATION, payload, mtu)
    }

    fun buildTodayWeatherPackets(weather: WeatherPayload, mtu: Int): List<ByteArray> {
        val packets = mutableListOf<ByteArray>()
        val cityUtf8 = EmojiSanitizer.truncateUtf8(weather.city, 25, addEllipsis = false)
            .toByteArray(StandardCharsets.UTF_8)
        val extPayload = ByteArray(9 + cityUtf8.size)
        extPayload[0] = 0
        extPayload[1] = weather.weatherId.toByte()
        extPayload[2] = weather.tempC.toByte()
        extPayload[3] = 0
        extPayload[4] = 0
        extPayload[5] = weather.sunriseHour.toByte()
        extPayload[6] = weather.sunriseMinute.toByte()
        extPayload[7] = weather.sunsetHour.toByte()
        extPayload[8] = weather.sunsetMinute.toByte()
        System.arraycopy(cityUtf8, 0, extPayload, 9, cityUtf8.size)
        packets.add(FeEaFramer.buildPacket(CrrepaOpcodes.CMD_TODAY_WEATHER_EXT, extPayload, mtu))

        if (weather.futureDays.isNotEmpty()) {
            val fut = ByteArray(21)
            var idx = 0
            for ((wId, low, high) in weather.futureDays.take(7)) {
                fut[idx++] = wId.toByte()
                fut[idx++] = low.toByte()
                fut[idx++] = high.toByte()
            }
            packets.add(FeEaFramer.buildPacket(CrrepaOpcodes.CMD_FUTURE_WEATHER, fut, mtu))
        }
        return packets
    }

    fun buildWatchFaceLayoutPacket(
        timePosition: Int,
        topContent: Int,
        bottomContent: Int,
        colorInt: Int,
        md5Hex: String,
        mtu: Int
    ): ByteArray {
        val payload = ByteArray(37)
        payload[0] = timePosition.toByte()
        payload[1] = topContent.toByte()
        payload[2] = bottomContent.toByte()
        val r = (Color.red(colorInt) shr 3) and 0x1F
        val g = (Color.green(colorInt) shr 2) and 0x3F
        val b = (Color.blue(colorInt) shr 3) and 0x1F
        val rgb565 = (r shl 11) or (g shl 5) or b
        payload[3] = ((rgb565 shr 8) and 0xFF).toByte()
        payload[4] = (rgb565 and 0xFF).toByte()
        val md5Bytes = md5Hex.take(32).toByteArray(StandardCharsets.US_ASCII)
        System.arraycopy(md5Bytes, 0, payload, 5, md5Bytes.size)
        return FeEaFramer.buildPacket(CrrepaOpcodes.CMD_SET_WF_LAYOUT, payload, mtu)
    }

    fun bitmapToRgb565Bytes(bitmap: Bitmap): ByteArray {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val out = ByteArray(w * h * 2)
        var idx = 0
        for (px in pixels) {
            val r = (Color.red(px) shr 3) and 0x1F
            val g = (Color.green(px) shr 2) and 0x3F
            val b = (Color.blue(px) shr 3) and 0x1F
            val rgb565 = (r shl 11) or (g shl 5) or b
            out[idx++] = ((rgb565 shr 8) and 0xFF).toByte()
            out[idx++] = (rgb565 and 0xFF).toByte()
        }
        return out
    }

    fun md5Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("MD5").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun crc16Modbus(bytes: ByteArray): Int {
        var crc = 0xFFFF
        for (b in bytes) {
            crc = crc xor (b.toInt() and 0xFF)
            for (i in 0 until 8) {
                crc = if ((crc and 1) != 0) (crc ushr 1) xor 0xA001 else crc ushr 1
            }
        }
        return crc and 0xFFFF
    }

    // --- Incoming Parsers ---

    fun parseSteps(data: ByteArray): StepSummary? {
        if (data.isEmpty()) return null
        return when {
            data.size % 4 == 0 && data.size >= 12 -> {
                val steps = leInt(data, 0, 4)
                val distMeters = leInt(data, 4, 4) / 100
                val kcal = leInt(data, 8, 4) / 10000
                val time = if (data.size >= 16) leInt(data, 12, 4) else 0
                StepSummary(steps, kcal, distMeters, time)
            }
            data.size % 3 == 0 && data.size >= 9 -> {
                val steps = leInt(data, 0, 3)
                val distMeters = leInt(data, 3, 3)
                val kcal = leInt(data, 6, 3)
                val time = if (data.size >= 12) leInt(data, 9, 3) else 0
                StepSummary(steps, kcal, distMeters, time)
            }
            else -> null
        }
    }

    fun parseDeviceInfo(payload: ByteArray): DeviceCapabilities? {
        // jh8.a(): payload[0]==0, [1..3]=firmwareType (3 chars), [4]=mcuPlatform, [5]=chipId, [6..]=feature
        if (payload.size < 7 || payload[0].toInt() != 0) return null
        val fwType = String(payload, 1, 3, StandardCharsets.US_ASCII)
        val platform = McuPlatform.fromId(payload[4].toInt() and 0xFF)
        val chipId = payload[5].toInt() and 0xFF
        val feature = if (payload.size >= 8) {
            ((payload[7].toInt() and 0xFF) shl 8) or (payload[6].toInt() and 0xFF)
        } else {
            payload[6].toInt() and 0xFF
        }
        return DeviceCapabilities(
            firmwareType = fwType,
            mcuPlatform = platform,
            chipId = chipId,
            featureBitmask = feature
        )
    }

    fun parseWatchFaceLayout(payload: ByteArray): WatchFaceLayout? {
        // go8.a()
        if (payload.size < 37) return null
        val timePos = payload[0].toInt() and 0xFF
        val top = payload[1].toInt() and 0xFF
        val bottom = payload[2].toInt() and 0xFF
        val color = ((payload[3].toInt() and 0xFF) shl 8) or (payload[4].toInt() and 0xFF)
        val md5 = String(payload, 5, 32, StandardCharsets.US_ASCII).trim('\u0000')
        val extra = payload.size - 37
        return when (extra) {
            4 -> {
                val size = ((payload[37].toInt() and 0xFF) shl 8) or (payload[38].toInt() and 0xFF)
                val tSize = ((payload[39].toInt() and 0xFF) shl 8) or (payload[40].toInt() and 0xFF)
                WatchFaceLayout(timePos, top, bottom, color, md5, size, size, tSize, tSize, CompressionType.LZO)
            }
            9 -> {
                val w = ((payload[37].toInt() and 0xFF) shl 8) or (payload[38].toInt() and 0xFF)
                val tw = ((payload[39].toInt() and 0xFF) shl 8) or (payload[40].toInt() and 0xFF)
                val h = ((payload[41].toInt() and 0xFF) shl 8) or (payload[42].toInt() and 0xFF)
                val th = ((payload[43].toInt() and 0xFF) shl 8) or (payload[44].toInt() and 0xFF)
                val comp = CompressionType.fromValue(payload[45].toInt() and 0xFF)
                WatchFaceLayout(timePos, top, bottom, color, md5, w, h, tw, th, comp)
            }
            else -> WatchFaceLayout(timePos, top, bottom, color, md5, 240, 240, 120, 120, CompressionType.ORIGINAL)
        }
    }

    fun parseSleep(payload: ByteArray): SleepSummary? {
        // cl8.a(): triplets [state, hour, min]
        if (payload.isEmpty() || payload.size % 3 != 0) return null
        var awake = 0
        var light = 0
        var deep = 0
        var rem = 0
        var prevType = -1
        var prevH = 0
        var prevM = 0
        val segments = mutableListOf<SleepSegment>()

        for (i in payload.indices step 3) {
            val state = payload[i].toInt() and 0xFF
            val h = (payload[i + 1].toInt() and 0xFF) % 24
            val m = payload[i + 2].toInt() and 0xFF
            var adjH = h
            if (prevH > adjH) adjH += 24
            val dur = ((adjH - prevH) * 60) + m - prevM
            if (dur >= 0) {
                if (prevType >= 0) {
                    when (prevType) {
                        0 -> awake += dur
                        1 -> light += dur
                        2 -> deep += dur
                        3 -> rem += dur
                    }
                    segments.add(SleepSegment(prevType, prevH * 60 + prevM, (h * 60 + m), dur))
                }
                prevType = state
                prevH = h
                prevM = m
            }
        }
        return SleepSummary(deep, light, rem, awake, deep + light + rem, segments)
    }

    private fun leInt(data: ByteArray, offset: Int, len: Int): Int {
        var result = 0
        for (i in 0 until len) {
            result = result or ((data[offset + i].toInt() and 0xFF) shl (8 * i))
        }
        return result
    }
}

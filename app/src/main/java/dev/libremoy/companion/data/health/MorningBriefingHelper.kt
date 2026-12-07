package dev.libremoy.companion.data.health

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.libremoy.companion.ble.BleConnectionState
import dev.libremoy.companion.ble.CrrepaBleManager
import dev.libremoy.companion.data.prefs.AppPreferences
import dev.libremoy.companion.data.remote.GeminiClient
import dev.libremoy.companion.data.remote.OpenMeteoClient
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MorningBriefingHelper @Inject constructor(
    @ApplicationContext private val context: Context,
    private val prefs: AppPreferences,
    private val bleManager: CrrepaBleManager,
    private val openMeteoClient: OpenMeteoClient,
    private val geminiClient: GeminiClient
) {
    suspend fun sendBriefing(isTest: Boolean = false): Result<String> {
        if (!geminiClient.isConfigured()) {
            return Result.failure(IllegalStateException("Gemini API key not configured"))
        }
        val weather = openMeteoClient.fetchWeather(prefs.weatherCity, prefs.weatherLat, prefs.weatherLon)
        val weatherStr = weather?.let { "${it.city}: ${it.tempC}C" } ?: "Weather unavailable"
        val events = readTodayCalendarEvents()
        val briefing = geminiClient.buildMorningBriefing(weatherStr, events)
            ?: return Result.failure(IllegalStateException("Gemini briefing request failed"))

        if (bleManager.connectionState.value == BleConnectionState.READY) {
            bleManager.sendWatchMessage("Morning", briefing)
        } else if (!isTest) {
            return Result.failure(IllegalStateException("Watch disconnected"))
        }
        return Result.success(briefing)
    }

    fun readTodayCalendarEvents(): List<String> {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            return emptyList()
        }
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        val startMs = cal.timeInMillis
        val endMs = startMs + 86_400_000L
        val events = mutableListOf<String>()
        runCatching {
            context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                arrayOf(CalendarContract.Events.TITLE),
                "${CalendarContract.Events.DTSTART} >= ? AND ${CalendarContract.Events.DTSTART} <= ?",
                arrayOf(startMs.toString(), endMs.toString()),
                "${CalendarContract.Events.DTSTART} ASC"
            )?.use { cursor ->
                while (cursor.moveToNext() && events.size < 5) {
                    cursor.getString(0)?.let { events.add(it) }
                }
            }
        }
        return events
    }
}

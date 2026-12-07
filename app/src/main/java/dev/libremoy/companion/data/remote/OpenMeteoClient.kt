package dev.libremoy.companion.data.remote

import dev.libremoy.companion.ble.protocol.WeatherPayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

@Singleton
class OpenMeteoClient @Inject constructor(
    private val httpClient: OkHttpClient
) {
    suspend fun fetchWeather(city: String, lat: Double, lon: Double): WeatherPayload? = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://api.open-meteo.com/v1/forecast" +
                "?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,weather_code" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset" +
                "&timezone=auto&forecast_days=7"
            val req = Request.Builder().url(url).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string() ?: return@withContext null
                val json = JSONObject(body)
                val current = json.getJSONObject("current")
                val tempC = current.getDouble("temperature_2m").roundToInt()
                val wmo = current.getInt("weather_code")

                val daily = json.getJSONObject("daily")
                val codes = daily.getJSONArray("weather_code")
                val highs = daily.getJSONArray("temperature_2m_max")
                val lows = daily.getJSONArray("temperature_2m_min")
                val sunrises = daily.getJSONArray("sunrise")
                val sunsets = daily.getJSONArray("sunset")

                val (srH, srM) = parseIsoHourMin(sunrises.optString(0), 6, 30)
                val (ssH, ssM) = parseIsoHourMin(sunsets.optString(0), 18, 30)

                val future = mutableListOf<Triple<Int, Int, Int>>()
                for (i in 0 until minOf(7, codes.length())) {
                    future.add(
                        Triple(
                            wmoToMoYoungCode(codes.getInt(i)),
                            lows.getDouble(i).roundToInt(),
                            highs.getDouble(i).roundToInt()
                        )
                    )
                }

                WeatherPayload(
                    city = city,
                    tempC = tempC,
                    weatherId = wmoToMoYoungCode(wmo),
                    sunriseHour = srH,
                    sunriseMinute = srM,
                    sunsetHour = ssH,
                    sunsetMinute = ssM,
                    futureDays = future
                )
            }
        }.getOrNull()
    }

    private fun parseIsoHourMin(iso: String, defH: Int, defM: Int): Pair<Int, Int> {
        val tIdx = iso.indexOf('T')
        if (tIdx < 0 || iso.length < tIdx + 6) return defH to defM
        val parts = iso.substring(tIdx + 1, tIdx + 6).split(":")
        return (parts.getOrNull(0)?.toIntOrNull() ?: defH) to (parts.getOrNull(1)?.toIntOrNull() ?: defM)
    }

    private fun wmoToMoYoungCode(wmo: Int): Int = when (wmo) {
        0 -> 0 // Sunny
        1, 2 -> 1 // Partly cloudy
        3 -> 2 // Overcast
        45, 48 -> 6 // Fog
        51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> 3 // Rain
        71, 73, 75, 77, 85, 86 -> 5 // Snow
        95, 96, 99 -> 4 // Thunderstorm
        else -> 1
    }
}

package dev.libremoy.companion.data.remote

import dev.libremoy.companion.ble.protocol.WeatherPayload
import dev.libremoy.companion.data.prefs.AppPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

data class GeocodingCity(
    val name: String,
    val admin1: String,
    val countryCode: String,
    val latitude: Double,
    val longitude: Double
) {
    val displayLabel: String
        get() = listOf(name, admin1, countryCode).filter { it.isNotBlank() }.joinToString(", ")
}

@Singleton
class OpenMeteoClient @Inject constructor(
    private val httpClient: OkHttpClient,
    private val prefs: AppPreferences
) {
    suspend fun searchCities(query: String): List<GeocodingCity> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return@withContext emptyList()
        runCatching {
            val encoded = URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name())
            val url = "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=6&language=en&format=json"
            val req = Request.Builder().url(url).get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                val body = resp.body?.string() ?: return@withContext emptyList()
                val json = JSONObject(body)
                val results = json.optJSONArray("results") ?: return@withContext emptyList()
                buildList {
                    for (i in 0 until results.length()) {
                        val obj = results.getJSONObject(i)
                        add(
                            GeocodingCity(
                                name = obj.optString("name"),
                                admin1 = obj.optString("admin1"),
                                countryCode = obj.optString("country_code"),
                                latitude = obj.optDouble("latitude"),
                                longitude = obj.optDouble("longitude")
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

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

                prefs.lastWeatherTempC = tempC
                prefs.lastWeatherDisplay = "${prefs.weatherRegionLabel}: ${tempC}°C (${wmoLabel(wmo)})"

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
        0 -> 0
        1, 2 -> 1
        3 -> 2
        45, 48 -> 6
        51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> 3
        71, 73, 75, 77, 85, 86 -> 5
        95, 96, 99 -> 4
        else -> 1
    }

    private fun wmoLabel(wmo: Int): String = when (wmo) {
        0 -> "Clear"
        1, 2 -> "Partly Cloudy"
        3 -> "Overcast"
        45, 48 -> "Fog"
        51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> "Rain"
        71, 73, 75, 77, 85, 86 -> "Snow"
        95, 96, 99 -> "Thunderstorm"
        else -> "Cloudy"
    }
}

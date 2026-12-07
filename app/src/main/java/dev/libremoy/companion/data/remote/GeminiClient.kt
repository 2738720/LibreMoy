package dev.libremoy.companion.data.remote

import dev.libremoy.companion.data.prefs.AppPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class GeminiClient @Inject constructor(
    private val httpClient: OkHttpClient,
    private val prefs: AppPreferences
) {
    fun isConfigured(): Boolean = prefs.geminiApiKey.isNotBlank()

    suspend fun generateWatchText(prompt: String, maxChars: Int = 180): String? = withContext(Dispatchers.IO) {
        val apiKey = prefs.geminiApiKey
        if (apiKey.isBlank()) return@withContext null

        runCatching {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key=$apiKey"
            val bodyJson = JSONObject().apply {
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().put(
                            "parts",
                            JSONArray().put(
                                JSONObject().put(
                                    "text",
                                    "$prompt\n\nRules: Reply in plain ASCII text only (no markdown, no emojis), under $maxChars characters, suitable for a tiny smartwatch screen."
                                )
                            )
                        )
                    )
                )
            }
            val req = Request.Builder()
                .url(url)
                .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val raw = resp.body?.string() ?: return@withContext null
                val root = JSONObject(raw)
                val candidates = root.optJSONArray("candidates") ?: return@withContext null
                if (candidates.length() == 0) return@withContext null
                val parts = candidates.getJSONObject(0)
                    .getJSONObject("content")
                    .getJSONArray("parts")
                parts.getJSONObject(0).getString("text").trim().take(maxChars)
            }
        }.getOrNull()
    }

    suspend fun summarizeNotifications(appName: String, messages: List<String>, maxChars: Int): String? {
        val joined = messages.joinToString("\n- ")
        return generateWatchText(
            "Summarize these rapid notifications from $appName into one ultra-concise smartwatch alert:\n- $joined",
            maxChars = maxChars
        )
    }

    suspend fun buildMorningBriefing(weatherSummary: String, calendarEvents: List<String>): String? {
        val eventsText = if (calendarEvents.isEmpty()) "No calendar events today." else calendarEvents.joinToString("; ")
        return generateWatchText(
            "Create a crisp morning briefing for a smartwatch. Weather: $weatherSummary. Today's calendar: $eventsText",
            maxChars = 200
        )
    }
}

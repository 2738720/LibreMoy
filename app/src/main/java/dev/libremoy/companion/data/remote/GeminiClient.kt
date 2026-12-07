package dev.libremoy.companion.data.remote

import android.util.Base64
import dev.libremoy.companion.data.prefs.AppPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.source
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class LectureAiResult(
    val title: String,
    val watchSummary: String,
    val studyNotes: String,
    val transcript: String
)

@Singleton
class GeminiClient @Inject constructor(
    private val httpClient: OkHttpClient,
    private val prefs: AppPreferences
) {
    fun isConfigured(): Boolean = prefs.geminiApiKey.isNotBlank()

    private fun activeModel(): String = prefs.geminiModel.modelId

    suspend fun verifyApiKey(): Result<String> = withContext(Dispatchers.IO) {
        val apiKey = prefs.geminiApiKey
        if (apiKey.isBlank()) return@withContext Result.failure(IllegalStateException("API key is empty"))
        val model = activeModel()
        runCatching {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
            val bodyJson = JSONObject().apply {
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", "Reply with OK."))
                        )
                    )
                )
            }
            val req = Request.Builder()
                .url(url)
                .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = extractErrorMessage(raw, resp.code)
                    throw IllegalStateException(msg)
                }
                "Valid — Connected ($model)"
            }
        }
    }

    suspend fun generateWatchText(prompt: String, maxChars: Int = 180): String? = withContext(Dispatchers.IO) {
        val apiKey = prefs.geminiApiKey
        if (apiKey.isBlank()) return@withContext null
        val model = activeModel()
        runCatching {
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
            val bodyJson = JSONObject().apply {
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject().put(
                            "parts",
                            JSONArray().put(
                                JSONObject().put(
                                    "text",
                                    "$prompt\n\nRules: Reply in plain ASCII text only (no markdown, no emojis), under $maxChars characters, suitable for a smartwatch screen."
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
                extractCandidateText(raw)?.trim()?.take(maxChars)
            }
        }.getOrNull()
    }

    suspend fun askWithAudio(audioFile: File, maxChars: Int = 180): Result<String> = withContext(Dispatchers.IO) {
        val apiKey = prefs.geminiApiKey
        if (apiKey.isBlank()) return@withContext Result.failure(IllegalStateException("No API Key"))
        if (!audioFile.exists() || audioFile.length() == 0L) {
            return@withContext Result.failure(IllegalStateException("Empty audio"))
        }
        val model = activeModel()
        runCatching {
            val audioB64 = Base64.encodeToString(audioFile.readBytes(), Base64.NO_WRAP)
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
            val parts = JSONArray().apply {
                put(
                    JSONObject().put(
                        "text",
                        "Listen to the user's spoken question in this audio clip and answer concisely in plain ASCII text (no markdown, no emojis) under $maxChars characters for a smartwatch screen."
                    )
                )
                put(
                    JSONObject().put(
                        "inline_data",
                        JSONObject()
                            .put("mime_type", "audio/mp4")
                            .put("data", audioB64)
                    )
                )
            }
            val bodyJson = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", parts)))
            val req = Request.Builder()
                .url(url)
                .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException("HTTP ${resp.code}")
                }
                extractCandidateText(raw)?.trim()?.take(maxChars)
                    ?: throw IllegalStateException("Empty reply")
            }
        }
    }

    suspend fun transcribeAndSummarizeLecture(audioFile: File): Result<LectureAiResult> = withContext(Dispatchers.IO) {
        val apiKey = prefs.geminiApiKey
        if (apiKey.isBlank()) return@withContext Result.failure(IllegalStateException("No API Key"))
        if (!audioFile.exists() || audioFile.length() == 0L) {
            return@withContext Result.failure(IllegalStateException("Audio file missing"))
        }

        val model = activeModel()
        val prompt = """
            Listen carefully to this audio recording (lecture, voice note, or meeting).
            Return ONLY valid JSON with these 4 string fields:
            {
              "title": "Concise descriptive title",
              "watch_summary": "Plain ASCII summary under 140 characters",
              "study_notes": "Structured markdown study notes covering key concepts, bullet points, definitions, and any dates or homework/action items mentioned",
              "transcript": "Clean verbatim transcript with paragraph breaks"
            }
        """.trimIndent()

        runCatching {
            val mediaPart: JSONObject = if (audioFile.length() <= 18_000_000L) {
                val b64 = Base64.encodeToString(audioFile.readBytes(), Base64.NO_WRAP)
                JSONObject().put(
                    "inline_data",
                    JSONObject().put("mime_type", "audio/mp4").put("data", b64)
                )
            } else {
                val fileUri = uploadViaFilesApi(apiKey, audioFile)
                JSONObject().put(
                    "file_data",
                    JSONObject().put("mime_type", "audio/mp4").put("file_uri", fileUri)
                )
            }

            val parts = JSONArray().apply {
                put(JSONObject().put("text", prompt))
                put(mediaPart)
            }
            val bodyJson = JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().put("parts", parts)))
                put(
                    "generationConfig",
                    JSONObject().put("responseMimeType", "application/json")
                )
            }
            val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
            val req = Request.Builder()
                .url(url)
                .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IllegalStateException(extractErrorMessage(raw, resp.code))
                }
                val text = extractCandidateText(raw) ?: throw IllegalStateException("Empty Gemini response")
                parseLectureJson(text)
            }
        }
    }

    private suspend fun uploadViaFilesApi(apiKey: String, file: File): String {
        val startUrl = "https://generativelanguage.googleapis.com/upload/v1beta/files?key=$apiKey"
        val metaJson = JSONObject().put("file", JSONObject().put("display_name", file.name))
        val startReq = Request.Builder()
            .url(startUrl)
            .addHeader("X-Goog-Upload-Protocol", "resumable")
            .addHeader("X-Goog-Upload-Command", "start")
            .addHeader("X-Goog-Upload-Header-Content-Length", file.length().toString())
            .addHeader("X-Goog-Upload-Header-Content-Type", "audio/mp4")
            .post(metaJson.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val uploadUrl = httpClient.newCall(startReq).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Files API start HTTP ${resp.code}")
            resp.header("X-Goog-Upload-URL") ?: throw IllegalStateException("Missing X-Goog-Upload-URL")
        }

        val streamingBody = object : RequestBody() {
            override fun contentType() = "audio/mp4".toMediaType()
            override fun contentLength() = file.length()
            override fun writeTo(sink: BufferedSink) {
                file.source().use { sink.writeAll(it) }
            }
        }
        val uploadReq = Request.Builder()
            .url(uploadUrl)
            .addHeader("X-Goog-Upload-Offset", "0")
            .addHeader("X-Goog-Upload-Command", "upload, finalize")
            .post(streamingBody)
            .build()

        val (fileName, fileUri, state) = httpClient.newCall(uploadReq).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("Files API upload HTTP ${resp.code}")
            val fileObj = JSONObject(raw).getJSONObject("file")
            Triple(fileObj.getString("name"), fileObj.getString("uri"), fileObj.optString("state"))
        }

        var currentState = state
        var attempts = 0
        while (currentState == "PROCESSING" && attempts < 20) {
            delay(2000L)
            attempts++
            val pollReq = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/$fileName?key=$apiKey")
                .get()
                .build()
            httpClient.newCall(pollReq).execute().use { resp ->
                if (resp.isSuccessful) {
                    val obj = JSONObject(resp.body?.string().orEmpty())
                    currentState = obj.optString("state")
                }
            }
        }
        return fileUri
    }

    private fun parseLectureJson(rawText: String): LectureAiResult {
        val cleaned = rawText.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        return runCatching {
            val obj = JSONObject(cleaned)
            LectureAiResult(
                title = obj.optString("title", "Voice Recording").ifBlank { "Voice Recording" },
                watchSummary = obj.optString("watch_summary", "Summary ready").take(145),
                studyNotes = obj.optString("study_notes", ""),
                transcript = obj.optString("transcript", "")
            )
        }.getOrElse {
            LectureAiResult(
                title = "Voice Recording",
                watchSummary = cleaned.take(140),
                studyNotes = cleaned,
                transcript = ""
            )
        }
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

    suspend fun generateDailyReadinessInsight(score: Int, sleepMin: Int, restingHr: Int?, steps: Int): String? {
        return generateWatchText(
            "Give a 1-sentence practical readiness insight (no fluff, no emojis). Readiness $score/100, Sleep ${sleepMin}m, Resting HR ${restingHr ?: "N/A"}, Steps $steps.",
            maxChars = 140
        )
    }

    private fun extractCandidateText(raw: String): String? {
        val root = JSONObject(raw)
        val candidates = root.optJSONArray("candidates") ?: return null
        if (candidates.length() == 0) return null
        val parts = candidates.getJSONObject(0)
            .getJSONObject("content")
            .getJSONArray("parts")
        return parts.getJSONObject(0).optString("text")
    }

    private fun extractErrorMessage(raw: String, code: Int): String {
        return runCatching {
            val msg = JSONObject(raw).getJSONObject("error").getString("message")
            "HTTP $code: $msg"
        }.getOrDefault("HTTP $code")
    }
}

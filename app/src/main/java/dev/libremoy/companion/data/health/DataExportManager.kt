package dev.libremoy.companion.data.health

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.libremoy.companion.data.local.dao.HealthDao
import dev.libremoy.companion.data.local.entity.VoiceRecordingEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DataExportManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: HealthDao
) {
    suspend fun exportCsvAndShare(): Intent = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "libremoy_health_export.csv")
        val sb = StringBuilder()
        sb.appendLine("type,timestamp_or_date,value1,value2,value3,value4")
        dao.getAllSteps().forEach {
            sb.appendLine("steps,${it.dateIso},${it.steps},${it.calories},${it.distanceMeters},${it.activeMinutes}")
        }
        dao.getAllHeartRate().forEach {
            sb.appendLine("heart_rate,${it.timestampMs},${it.bpm},,,")
        }
        dao.getAllSleep().forEach {
            sb.appendLine("sleep,${it.dateIso},${it.deepMinutes},${it.lightMinutes},${it.remMinutes},${it.awakeMinutes}")
        }
        dao.getAllSpO2().forEach {
            sb.appendLine("spo2,${it.timestampMs},${it.percent},,,")
        }
        dao.getAllBp().forEach {
            sb.appendLine("blood_pressure,${it.timestampMs},${it.systolic},${it.diastolic},,")
        }
        dao.getAllTemp().forEach {
            sb.appendLine("body_temp,${it.timestampMs},${it.celsius},,,")
        }
        dao.getAllWorkouts().forEach {
            sb.appendLine("workout,${it.startTimeMs},${it.typeName},${it.calories},${it.distanceMeters},${it.avgHeartRate}")
        }
        file.writeText(sb.toString())
        shareFileIntent(file, "text/csv")
    }

    suspend fun exportJsonAndShare(): Intent = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "libremoy_health_export.json")
        val root = JSONObject().apply {
            put("exportedAtMs", System.currentTimeMillis())
            put("steps", JSONArray().apply {
                dao.getAllSteps().forEach {
                    put(JSONObject().apply {
                        put("date", it.dateIso)
                        put("steps", it.steps)
                        put("calories", it.calories)
                        put("distanceMeters", it.distanceMeters)
                    })
                }
            })
            put("heartRate", JSONArray().apply {
                dao.getAllHeartRate().forEach {
                    put(JSONObject().put("timestampMs", it.timestampMs).put("bpm", it.bpm))
                }
            })
            put("sleep", JSONArray().apply {
                dao.getAllSleep().forEach {
                    put(JSONObject().apply {
                        put("date", it.dateIso)
                        put("deepMin", it.deepMinutes)
                        put("lightMin", it.lightMinutes)
                        put("remMin", it.remMinutes)
                        put("awakeMin", it.awakeMinutes)
                    })
                }
            })
            put("spo2", JSONArray().apply {
                dao.getAllSpO2().forEach {
                    put(JSONObject().put("timestampMs", it.timestampMs).put("percent", it.percent))
                }
            })
            put("bloodPressure", JSONArray().apply {
                dao.getAllBp().forEach {
                    put(JSONObject().put("timestampMs", it.timestampMs).put("systolic", it.systolic).put("diastolic", it.diastolic))
                }
            })
        }
        file.writeText(root.toString(2))
        shareFileIntent(file, "application/json")
    }

    suspend fun exportRecordingMarkdownAndShare(rec: VoiceRecordingEntity): Intent = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = rec.title.replace(Regex("[^A-Za-z0-9._-]"), "_").take(40).ifBlank { "recording_${rec.id}" }
        val file = File(dir, "$safeName.md")
        val md = buildString {
            appendLine("# ${rec.title}")
            appendLine()
            appendLine("- **Duration:** %02d:%02d".format(rec.durationSec / 60, rec.durationSec % 60))
            if (rec.watchSummary.isNotBlank()) {
                appendLine("- **Summary:** ${rec.watchSummary}")
            }
            appendLine()
            if (rec.studyNotes.isNotBlank()) {
                appendLine("## Study Notes")
                appendLine(rec.studyNotes)
                appendLine()
            }
            if (rec.transcript.isNotBlank()) {
                appendLine("## Transcript")
                appendLine(rec.transcript)
            }
        }
        file.writeText(md)
        shareFileIntent(file, "text/markdown")
    }

    private fun shareFileIntent(file: File, mimeType: String): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}

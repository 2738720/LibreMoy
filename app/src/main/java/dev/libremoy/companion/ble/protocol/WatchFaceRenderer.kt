package dev.libremoy.companion.ble.protocol

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.cos
import kotlin.math.sin

enum class WatchFacePreset(val id: String, val label: String) {
    GALLERY_PHOTO("photo", "Gallery Photo"),
    MINIMAL_DARK("minimal_dark", "Minimal Dark"),
    BOLD_SPORT("bold_sport", "Bold Sport"),
    ANALOG_DIGITAL("analog_digital", "Analog-Digital Hybrid"),
    MATRIX_TECH("matrix_tech", "Matrix / Tech"),
    HIGH_CONTRAST_MONO("hc_mono", "High-Contrast Mono"),
    MATERIAL_DYNAMIC("material_dynamic", "Material You Dynamic")
}

enum class WatchFaceFontStyle(val label: String, val typeface: Typeface) {
    SANS("Clean Sans", Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)),
    BOLD("Bold", Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)),
    MONO("Monospace", Typeface.create(Typeface.MONOSPACE, Typeface.BOLD))
}

data class WatchFaceBakeConfig(
    val width: Int = 320,
    val height: Int = 380,
    val preset: WatchFacePreset = WatchFacePreset.MINIMAL_DARK,
    val galleryBitmap: Bitmap? = null,
    val accentColor: Int = Color.parseColor("#80D5D4"),
    val textColor: Int = Color.WHITE,
    val fontStyle: WatchFaceFontStyle = WatchFaceFontStyle.BOLD,
    val timePosition: Int = 0, // 0=Top, 1=Bottom
    val bakeWeather: Boolean = true,
    val weatherText: String = "",
    val bakeNextEvent: Boolean = false,
    val nextEventText: String = "",
    val bakeStepBar: Boolean = true,
    val currentSteps: Int = 0,
    val stepGoal: Int = 10_000,
    val customTag: String = ""
)

object WatchFaceRenderer {

    fun render(config: WatchFaceBakeConfig): Bitmap {
        val w = config.width.coerceAtLeast(120)
        val h = config.height.coerceAtLeast(120)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        drawBackground(canvas, w, h, config)
        drawLiveOverlays(canvas, w, h, config)
        return bmp
    }

    private fun drawBackground(canvas: Canvas, w: Int, h: Int, cfg: WatchFaceBakeConfig) {
        when (cfg.preset) {
            WatchFacePreset.GALLERY_PHOTO -> {
                val photo = cfg.galleryBitmap
                if (photo != null) {
                    val scaled = Bitmap.createScaledBitmap(photo, w, h, true)
                    canvas.drawBitmap(scaled, 0f, 0f, null)
                    // Subtle scrim for legibility of baked info
                    val scrim = Paint().apply {
                        shader = LinearGradient(
                            0f, h * 0.55f, 0f, h.toFloat(),
                            Color.TRANSPARENT, Color.argb(170, 0, 0, 0),
                            Shader.TileMode.CLAMP
                        )
                    }
                    canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), scrim)
                } else {
                    canvas.drawColor(Color.parseColor("#111618"))
                }
            }
            WatchFacePreset.MINIMAL_DARK -> {
                canvas.drawColor(Color.parseColor("#0D1114"))
                val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 3f
                    color = Color.argb(55, Color.red(cfg.accentColor), Color.green(cfg.accentColor), Color.blue(cfg.accentColor))
                }
                canvas.drawRoundRect(RectF(14f, 14f, w - 14f, h - 14f), 36f, 36f, ring)
            }
            WatchFacePreset.BOLD_SPORT -> {
                canvas.drawColor(Color.parseColor("#121417"))
                val stripe = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = cfg.accentColor
                    alpha = 40
                }
                canvas.drawRect(0f, 0f, w.toFloat(), h * 0.24f, stripe)
                val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cfg.accentColor }
                canvas.drawRect(0f, h * 0.24f - 4f, w.toFloat(), h * 0.24f, bar)
            }
            WatchFacePreset.ANALOG_DIGITAL -> {
                canvas.drawColor(Color.parseColor("#10151A"))
                val cx = w / 2f
                val cy = h * 0.45f
                val radius = minOf(w, h) * 0.34f
                val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(160, 220, 230, 235)
                    strokeWidth = 3f
                    strokeCap = Paint.Cap.ROUND
                }
                for (i in 0 until 12) {
                    val angle = Math.toRadians((i * 30).toDouble())
                    val r1 = radius * if (i % 3 == 0) 0.80f else 0.88f
                    val x1 = cx + (r1 * sin(angle)).toFloat()
                    val y1 = cy - (r1 * cos(angle)).toFloat()
                    val x2 = cx + (radius * sin(angle)).toFloat()
                    val y2 = cy - (radius * cos(angle)).toFloat()
                    canvas.drawLine(x1, y1, x2, y2, tickPaint)
                }
                val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2f
                    color = cfg.accentColor
                    alpha = 110
                }
                canvas.drawCircle(cx, cy, radius, ringPaint)
            }
            WatchFacePreset.MATRIX_TECH -> {
                canvas.drawColor(Color.parseColor("#080E0B"))
                val gridPaint = Paint().apply {
                    color = Color.argb(36, 60, 210, 120)
                    strokeWidth = 1f
                }
                var x = 0f
                while (x < w) {
                    canvas.drawLine(x, 0f, x, h.toFloat(), gridPaint)
                    x += 24f
                }
                var y = 0f
                while (y < h) {
                    canvas.drawLine(0f, y, w.toFloat(), y, gridPaint)
                    y += 24f
                }
                val accent = Paint().apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 2f
                    color = Color.parseColor("#39D377")
                }
                canvas.drawRect(12f, 12f, w - 12f, h - 12f, accent)
            }
            WatchFacePreset.HIGH_CONTRAST_MONO -> {
                canvas.drawColor(Color.BLACK)
                val border = Paint().apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 4f
                    color = Color.WHITE
                }
                canvas.drawRoundRect(RectF(8f, 8f, w - 8f, h - 8f), 28f, 28f, border)
            }
            WatchFacePreset.MATERIAL_DYNAMIC -> {
                val bgGrad = Paint().apply {
                    shader = LinearGradient(
                        0f, 0f, 0f, h.toFloat(),
                        Color.parseColor("#182424"), Color.parseColor("#0F1515"),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgGrad)
                val pill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = cfg.accentColor
                    alpha = 35
                }
                canvas.drawRoundRect(RectF(20f, h * 0.62f, w - 20f, h - 20f), 26f, 26f, pill)
            }
        }
    }

    private fun drawLiveOverlays(canvas: Canvas, w: Int, h: Int, cfg: WatchFaceBakeConfig) {
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = cfg.textColor
            typeface = cfg.fontStyle.typeface
            textSize = 20f
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(215, Color.red(cfg.textColor), Color.green(cfg.textColor), Color.blue(cfg.textColor))
            typeface = cfg.fontStyle.typeface
            textSize = 16f
        }

        // Leave top or bottom area clear for the watch's native digital clock overlay
        var cursorY = if (cfg.timePosition == 0) h * 0.68f else 36f

        if (cfg.customTag.isNotBlank()) {
            textPaint.color = cfg.accentColor
            canvas.drawText(cfg.customTag.take(22), 26f, cursorY, textPaint)
            cursorY += 26f
        }

        if (cfg.bakeWeather && cfg.weatherText.isNotBlank()) {
            subPaint.color = cfg.textColor
            canvas.drawText(cfg.weatherText.take(26), 26f, cursorY, subPaint)
            cursorY += 24f
        }

        if (cfg.bakeNextEvent && cfg.nextEventText.isNotBlank()) {
            subPaint.color = cfg.accentColor
            canvas.drawText("Next: ${cfg.nextEventText.take(22)}", 26f, cursorY, subPaint)
            cursorY += 24f
        }

        if (cfg.bakeStepBar) {
            val pct = (cfg.currentSteps.toFloat() / cfg.stepGoal.coerceAtLeast(1)).coerceIn(0f, 1f)
            val barLeft = 26f
            val barRight = w - 26f
            val barTop = cursorY + 4f
            val barBottom = barTop + 10f
            val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(70, 255, 255, 255)
            }
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = cfg.accentColor
            }
            canvas.drawRoundRect(RectF(barLeft, barTop, barRight, barBottom), 5f, 5f, track)
            val fillRight = barLeft + (barRight - barLeft) * pct
            if (fillRight > barLeft + 2f) {
                canvas.drawRoundRect(RectF(barLeft, barTop, fillRight, barBottom), 5f, 5f, fill)
            }
            subPaint.textSize = 13f
            subPaint.color = cfg.textColor
            canvas.drawText("${cfg.currentSteps} / ${cfg.stepGoal} steps", barLeft, barBottom + 18f, subPaint)
        }
    }
}

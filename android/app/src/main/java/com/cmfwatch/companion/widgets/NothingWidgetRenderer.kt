package com.cmfwatch.companion.widgets

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.cmfwatch.companion.R
import com.cmfwatch.companion.domain.models.isConnecting
import com.cmfwatch.companion.domain.models.isReady
import com.cmfwatch.companion.storage.AppThemeManager
import com.cmfwatch.companion.storage.AppThemeMode
import java.text.NumberFormat
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pixel-faithful Canvas renderer for the Nothing OS CMF Watch home-screen widgets
 * (2x2 circular Steps, 2x2 Watch Battery, 2x2/4x2 BPM, 2x2/4x2 Sleep, 2x2/2x1 SpO2, 2x2/2x1 Workout).
 * Adapts to Light, Dark, or System night mode matching [AppThemeManager].
 */
object NothingWidgetRenderer {

    internal data class WidgetPalette(
        val dark: Boolean,
        val cardBg: Int,
        val cardBorder: Int,
        val trackBg: Int,
        val textPrimary: Int,
        val textMuted: Int,
        val textSubtle: Int,
        val sleepCore: Int,
        val scorePillBg: Int,
        val scorePillText: Int
    )

    private const val CMF_ORANGE = 0xFFFF4B14.toInt()
    private const val STATUS_GREEN = 0xFF22C55E.toInt()
    private const val SLEEP_DEEP = 0xFF5B5CE6.toInt()
    private const val SLEEP_REM = 0xFF22B8CF.toInt()
    private const val SLEEP_AWAKE = CMF_ORANGE

    private val DARK_PALETTE = WidgetPalette(
        dark = true,
        cardBg = 0xFF1A1B1D.toInt(),
        cardBorder = 0xFF2A2D33.toInt(),
        trackBg = 0xFF2D2F33.toInt(),
        textPrimary = 0xFFF5F5F7.toInt(),
        textMuted = 0xFF9EA3AC.toInt(),
        textSubtle = 0xFF7B808A.toInt(),
        sleepCore = 0xFF424752.toInt(),
        scorePillBg = 0xFFF5F5F7.toInt(),
        scorePillText = 0xFF111315.toInt()
    )

    private val LIGHT_PALETTE = WidgetPalette(
        dark = false,
        cardBg = 0xFFF4F4F6.toInt(),
        cardBorder = 0xFFE2E4E9.toInt(),
        trackBg = 0xFFD6D8DC.toInt(),
        textPrimary = 0xFF111315.toInt(),
        textMuted = 0xFF5D6067.toInt(),
        textSubtle = 0xFF767980.toInt(),
        sleepCore = 0xFF181A1C.toInt(),
        scorePillBg = 0xFF111315.toInt(),
        scorePillText = Color.WHITE
    )

    internal fun resolveIsDark(mode: AppThemeMode, systemNight: Boolean): Boolean = when (mode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> systemNight
    }

    internal fun paletteFor(dark: Boolean): WidgetPalette = if (dark) DARK_PALETTE else LIGHT_PALETTE

    private fun paletteFor(context: Context): WidgetPalette {
        val systemNight = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val mode = AppThemeManager.currentMode(context)
        return paletteFor(resolveIsDark(mode, systemNight))
    }

    private fun boldFace(): Typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    private fun regularFace(): Typeface = Typeface.create("sans-serif", Typeface.NORMAL)

    private fun createScaledCanvas(context: Context, widthDp: Int, heightDp: Int): Triple<Bitmap, Canvas, Float> {
        val density = context.resources.displayMetrics.density.coerceIn(1.5f, 3.0f)
        val maxEdgePx = 640f
        val rawW = widthDp * density
        val rawH = heightDp * density
        val maxRaw = maxOf(rawW, rawH).coerceAtLeast(1f)
        val scale = if (maxRaw > maxEdgePx) density * (maxEdgePx / maxRaw) else density
        val pxW = (widthDp * scale).roundToInt().coerceAtLeast(96)
        val pxH = (heightDp * scale).roundToInt().coerceAtLeast(64)
        val bmp = Bitmap.createBitmap(pxW, pxH, Bitmap.Config.ARGB_8888)
        return Triple(bmp, Canvas(bmp), scale)
    }

    private fun drawCard(
        canvas: Canvas,
        w: Float,
        h: Float,
        dp: Float,
        palette: WidgetPalette
    ) {
        val radius = 26f * dp
        val pad = 0.75f * dp
        val rect = RectF(pad, pad, w - pad, h - pad)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.cardBg }
        canvas.drawRoundRect(rect, radius, radius, fill)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = palette.cardBorder
            style = Paint.Style.STROKE
            strokeWidth = 1f * dp
        }
        canvas.drawRoundRect(rect, radius, radius, stroke)
    }

    // ------------------------------------------------------------------------
    // 1. Steps Widget (2x2 Circular Ring)
    // ------------------------------------------------------------------------
    fun renderSteps(context: Context, data: WidgetSnapshotData, widthDp: Int, heightDp: Int): Bitmap {
        val p = paletteFor(context)
        val (bmp, c, dp) = createScaledCanvas(context, widthDp, heightDp)
        val side = min(bmp.width.toFloat(), bmp.height.toFloat())
        val cx = bmp.width / 2f
        val cy = bmp.height / 2f
        val outerR = side / 2f - 1.5f * dp

        c.drawCircle(cx, cy, outerR, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = p.cardBg })
        c.drawCircle(
            cx,
            cy,
            outerR,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = p.cardBorder
                style = Paint.Style.STROKE
                strokeWidth = 1f * dp
            }
        )

        val ringInset = 10.5f * dp
        val ringR = (outerR - ringInset).coerceAtLeast(16f * dp)
        val ringStroke = (5.8f * dp).coerceAtLeast(4f)
        val oval = RectF(cx - ringR, cy - ringR, cx + ringR, cy + ringR)

        c.drawArc(
            oval,
            0f,
            360f,
            false,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = p.trackBg
                style = Paint.Style.STROKE
                strokeWidth = ringStroke
            }
        )

        val stepsVal = (data.steps ?: 0).coerceAtLeast(0)
        val sweep = if (data.stepGoal > 0) {
            ((stepsVal / data.stepGoal.toFloat()).coerceIn(0f, 1f)) * 360f
        } else 0f

        if (sweep > 0f) {
            c.drawArc(
                oval,
                -90f,
                sweep,
                false,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = CMF_ORANGE
                    style = Paint.Style.STROKE
                    strokeWidth = ringStroke
                    strokeCap = Paint.Cap.ROUND
                }
            )
        }

        val stepsText = if (data.steps == null) "--" else WidgetFormatter.formatSteps(data.steps)
        val formattedGoal = NumberFormat.getIntegerInstance().format(data.stepGoal.coerceAtLeast(1000))
        val goalText = context.getString(R.string.widget_steps_goal, formattedGoal)

        val mainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.textPrimary
            typeface = boldFace()
            textSize = (side * 0.195f).coerceIn(18f * dp, 28f * dp)
            textAlign = Paint.Align.CENTER
            letterSpacing = -0.02f
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.textMuted
            typeface = boldFace()
            textSize = (side * 0.068f).coerceIn(7.5f * dp, 10.5f * dp)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.06f
        }
        c.drawText(stepsText, cx, cy + mainPaint.textSize * 0.14f, mainPaint)
        c.drawText(goalText, cx, cy + mainPaint.textSize * 0.72f, subPaint)

        return bmp
    }

    // ------------------------------------------------------------------------
    // 2. Watch Battery & Status Widget (2x2)
    // ------------------------------------------------------------------------
    fun renderWatchBattery(context: Context, data: WidgetSnapshotData, widthDp: Int, heightDp: Int): Bitmap {
        val p = paletteFor(context)
        val (bmp, c, dp) = createScaledCanvas(context, widthDp, heightDp)
        val w = bmp.width.toFloat()
        val h = bmp.height.toFloat()
        drawCard(c, w, h, dp, p)

        val pad = 14f * dp

        val iconCx = pad + 8.5f * dp
        val iconCy = pad + 8f * dp
        val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.textPrimary
            style = Paint.Style.STROKE
            strokeWidth = 1.6f * dp
        }
        val watchR = 5.4f * dp
        c.drawCircle(iconCx, iconCy, watchR, iconPaint)
        val lugPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = p.textPrimary }
        c.drawRoundRect(
            RectF(iconCx - 3f * dp, iconCy - watchR - 2.6f * dp, iconCx + 3f * dp, iconCy - watchR + 0.6f * dp),
            1.2f * dp, 1.2f * dp, lugPaint
        )
        c.drawRoundRect(
            RectF(iconCx - 3f * dp, iconCy + watchR - 0.6f * dp, iconCx + 3f * dp, iconCy + watchR + 2.6f * dp),
            1.2f * dp, 1.2f * dp, lugPaint
        )
        c.drawRoundRect(
            RectF(iconCx + watchR + 0.2f * dp, iconCy - 1.6f * dp, iconCx + watchR + 2.1f * dp, iconCy + 1.6f * dp),
            0.8f * dp, 0.8f * dp, lugPaint
        )

        val statusText = when {
            data.connectionState.name == "SYNCING" -> context.getString(R.string.widget_conn_syncing)
            data.connectionState.isReady() -> context.getString(R.string.widget_conn_connected)
            data.isReconnecting || data.connectionState.isConnecting() -> context.getString(R.string.widget_conn_connecting)
            else -> context.getString(R.string.widget_conn_offline)
        }
        val statusColor = when {
            data.connectionState.isReady() || data.connectionState.name == "SYNCING" -> STATUS_GREEN
            data.isReconnecting || data.connectionState.name.contains("CONNECT") -> CMF_ORANGE
            else -> 0xFF9CA3AF.toInt()
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.textMuted
            typeface = boldFace()
            textSize = 8.6f * dp
            textAlign = Paint.Align.RIGHT
            letterSpacing = 0.06f
        }
        val labelY = pad + 11f * dp
        c.drawText(statusText, w - pad, labelY, labelPaint)
        val labelW = labelPaint.measureText(statusText)
        c.drawCircle(w - pad - labelW - 5.5f * dp, labelY - 3f * dp, 2.7f * dp, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = statusColor })

        val pctText = data.batteryLevel?.let { "$it%" } ?: "--%"
        val pctPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.textPrimary
            typeface = boldFace()
            textSize = (min(w, h) * 0.23f).coerceIn(22f * dp, 34f * dp)
            letterSpacing = -0.03f
        }
        c.drawText(pctText, pad, h * 0.60f, pctPaint)

        val lit = WidgetFormatter.batteryLitSegments(data.batteryLevel)
        val totalSegs = 10
        val gap = 3.2f * dp
        val availW = w - pad * 2f - gap * (totalSegs - 1)
        val segW = availW / totalSegs
        val segH = 4.6f * dp
        val segY = h - pad - segH

        for (i in 0 until totalSegs) {
            val left = pad + i * (segW + gap)
            val rect = RectF(left, segY, left + segW, segY + segH)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (i < lit) CMF_ORANGE else p.trackBg
            }
            c.drawRoundRect(rect, segH / 2f, segH / 2f, paint)
        }

        return bmp
    }

    // ------------------------------------------------------------------------
    // 3. Heart Rate BPM Widget (2x2 Spline & 4x2 7-Bar)
    // ------------------------------------------------------------------------
    fun renderHeartRate(
        context: Context,
        data: WidgetSnapshotData,
        mode: WidgetLayoutMode,
        widthDp: Int,
        heightDp: Int
    ): Bitmap {
        val p = paletteFor(context)
        val (bmp, c, dp) = createScaledCanvas(context, widthDp, heightDp)
        val w = bmp.width.toFloat()
        val h = bmp.height.toFloat()
        drawCard(c, w, h, dp, p)

        val pad = 14f * dp
        val bpmText = data.latestHeartRate?.toString() ?: "--"
        val rangeText = if (data.minHeartRate != null && data.maxHeartRate != null) {
            "${data.minHeartRate}-${data.maxHeartRate}"
        } else "--"

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.textMuted
            typeface = boldFace()
            textSize = 9.2f * dp
            letterSpacing = 0.08f
        }

        val bpmLabel = context.getString(R.string.widget_bpm_label)
        if (mode == WidgetLayoutMode.WIDE_4X2) {
            val dividerX = w * 0.39f
            c.drawCircle(pad + 3f * dp, pad + 7f * dp, 3f * dp, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CMF_ORANGE })
            c.drawText(bpmLabel, pad + 9f * dp, pad + 10.5f * dp, labelPaint)

            val bpmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = p.textPrimary
                typeface = boldFace()
                textSize = (h * 0.28f).coerceIn(26f * dp, 38f * dp)
                letterSpacing = -0.03f
            }
            c.drawText(bpmText, pad, h * 0.62f, bpmPaint)

            val rangePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = p.textSubtle
                typeface = boldFace()
                textSize = 9.5f * dp
            }
            c.drawText(rangeText, pad, h - pad - 1f * dp, rangePaint)

            c.drawLine(
                dividerX,
                pad + 2f * dp,
                dividerX,
                h - pad - 2f * dp,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = p.cardBorder
                    strokeWidth = 1f * dp
                }
            )

            val chartLeft = dividerX + 14f * dp
            val chartRight = w - pad
            val chartTop = pad + 4f * dp
            val chartBottom = h - pad - 2f * dp
            val chartH = (chartBottom - chartTop).coerceAtLeast(24f * dp)
            val bars = data.hrBars
            val barCount = bars.size.coerceAtLeast(1)
            val gap = ((chartRight - chartLeft) / barCount) * 0.34f
            val barW = (((chartRight - chartLeft) - gap * (barCount - 1)) / barCount).coerceAtLeast(6f * dp)

            bars.forEachIndexed { i, bar ->
                val x = chartLeft + i * (barW + gap)
                val barH = (chartH * bar.normalizedHeight).coerceAtLeast(barW * 1.1f)
                val top = chartBottom - barH
                val rect = RectF(x, top, x + barW, chartBottom)
                val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (bar.isHighlighted && data.latestHeartRate != null) CMF_ORANGE else p.trackBg
                }
                c.drawRoundRect(rect, barW / 2f, barW / 2f, barPaint)
            }
        } else {
            c.drawCircle(pad + 3f * dp, pad + 7f * dp, 3f * dp, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CMF_ORANGE })
            c.drawText(bpmLabel, pad + 9f * dp, pad + 10.5f * dp, labelPaint)

            val rangePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = p.textSubtle
                typeface = boldFace()
                textSize = 9f * dp
                textAlign = Paint.Align.RIGHT
            }
            c.drawText(rangeText, w - pad, pad + 10.5f * dp, rangePaint)

            val bpmPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = p.textPrimary
                typeface = boldFace()
                textSize = (min(w, h) * 0.25f).coerceIn(24f * dp, 34f * dp)
                letterSpacing = -0.03f
            }
            c.drawText(bpmText, pad, h * 0.56f, bpmPaint)

            val pts = data.hrSplineValues
            if (pts.size >= 2) {
                val cLeft = pad
                val cRight = w - pad
                val cTop = h * 0.66f
                val cBottom = h - pad
                val cH = (cBottom - cTop).coerceAtLeast(16f * dp)
                val stepX = (cRight - cLeft) / (pts.size - 1)

                val linePath = Path()
                val fillPath = Path()
                val xs = FloatArray(pts.size) { i -> cLeft + i * stepX }
                val ys = FloatArray(pts.size) { i -> cBottom - pts[i] * cH * 0.85f }

                linePath.moveTo(xs[0], ys[0])
                fillPath.moveTo(xs[0], cBottom)
                fillPath.lineTo(xs[0], ys[0])
                for (i in 0 until pts.size - 1) {
                    val midX = (xs[i] + xs[i + 1]) / 2f
                    linePath.cubicTo(midX, ys[i], midX, ys[i + 1], xs[i + 1], ys[i + 1])
                    fillPath.cubicTo(midX, ys[i], midX, ys[i + 1], xs[i + 1], ys[i + 1])
                }
                fillPath.lineTo(xs.last(), cBottom)
                fillPath.close()

                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f, cTop, 0f, cBottom,
                        0x4DFF4B14, 0x00FF4B14,
                        Shader.TileMode.CLAMP
                    )
                }
                c.drawPath(fillPath, fillPaint)

                val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = CMF_ORANGE
                    style = Paint.Style.STROKE
                    strokeWidth = 2.4f * dp
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }
                c.drawPath(linePath, strokePaint)
            }
        }
        return bmp
    }

    // ------------------------------------------------------------------------
    // 4. Sleep Widget (2x2 & 4x2)
    // ------------------------------------------------------------------------
    fun renderSleep(
        context: Context,
        data: WidgetSnapshotData,
        mode: WidgetLayoutMode,
        widthDp: Int,
        heightDp: Int
    ): Bitmap {
        val p = paletteFor(context)
        val (bmp, c, dp) = createScaledCanvas(context, widthDp, heightDp)
        val w = bmp.width.toFloat()
        val h = bmp.height.toFloat()
        drawCard(c, w, h, dp, p)

        val pad = 14f * dp
        val isWide = mode == WidgetLayoutMode.WIDE_4X2

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.textMuted
            typeface = boldFace()
            textSize = 9.2f * dp
            letterSpacing = 0.08f
        }
        c.drawText(context.getString(R.string.widget_sleep_label), pad, pad + 11f * dp, labelPaint)

        val scoreText = data.sleepScore?.let { context.getString(R.string.widget_sleep_score, it) }
            ?: context.getString(R.string.widget_sleep_score_empty)
        val scorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.scorePillText
            typeface = boldFace()
            textSize = 8.4f * dp
            letterSpacing = 0.06f
            textAlign = Paint.Align.CENTER
        }
        val pillW = scorePaint.measureText(scoreText) + 16f * dp
        val pillH = 16.5f * dp
        val pillRect = RectF(w - pad - pillW, pad + 1f * dp, w - pad, pad + 1f * dp + pillH)
        c.drawRoundRect(pillRect, pillH / 2f, pillH / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = p.scorePillBg })
        c.drawText(scoreText, pillRect.centerX(), pillRect.centerY() + scorePaint.textSize * 0.35f, scorePaint)

        val durText = WidgetFormatter.formatSleepDuration(data.sleepTotalMinutes)
        val durPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.textPrimary
            typeface = boldFace()
            textSize = if (isWide) (h * 0.25f).coerceIn(24f * dp, 34f * dp) else (min(w, h) * 0.20f).coerceIn(20f * dp, 28f * dp)
            letterSpacing = -0.025f
        }
        c.drawText(durText, pad, if (isWide) h * 0.56f else h * 0.57f, durPaint)

        val barH = if (isWide) 8f * dp else 6.8f * dp
        val barY = h - pad - 18f * dp - barH
        val stages = data.sleepStages
        val entries = if (stages != null && stages.totalMinutes > 0) {
            listOf(
                Triple(stages.deepMinutes, SLEEP_DEEP, "Deep"),
                Triple(stages.coreMinutes, p.sleepCore, "Core"),
                Triple(stages.remMinutes, SLEEP_REM, "REM"),
                Triple(stages.awakeMinutes, SLEEP_AWAKE, "Awake")
            ).filter { it.first > 0 }
        } else emptyList()

        val barAvailW = w - pad * 2f
        if (entries.isEmpty()) {
            c.drawRoundRect(
                RectF(pad, barY, w - pad, barY + barH),
                barH / 2f, barH / 2f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = p.trackBg }
            )
        } else {
            val gap = 2.2f * dp
            val totalGap = gap * (entries.size - 1)
            val usableW = (barAvailW - totalGap).coerceAtLeast(10f * dp)
            val sumMins = entries.sumOf { it.first }.toFloat()
            val minSegW = 6f * dp
            val rawWidths = entries.map { (it.first / sumMins) * usableW }
            val clamped = rawWidths.map { it.coerceAtLeast(minSegW) }
            val scaleDown = usableW / clamped.sum()

            var curX = pad
            entries.forEachIndexed { idx, (_, color, _) ->
                val segW = clamped[idx] * scaleDown
                c.drawRoundRect(
                    RectF(curX, barY, curX + segW, barY + barH),
                    barH / 2f, barH / 2f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
                )
                curX += segW + gap
            }
        }

        val legendItems = listOf(
            SLEEP_DEEP to context.getString(R.string.widget_sleep_deep),
            p.sleepCore to context.getString(R.string.widget_sleep_core),
            SLEEP_REM to context.getString(R.string.widget_sleep_rem),
            SLEEP_AWAKE to context.getString(R.string.widget_sleep_awake)
        )
        val legendPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.textMuted
            typeface = regularFace()
            textSize = if (isWide) 9.4f * dp else 8.2f * dp
        }
        val dotR = if (isWide) 2.7f * dp else 2.3f * dp
        val legendY = h - pad - 1.5f * dp
        val stepSlot = (w - pad * 2f) / legendItems.size
        legendItems.forEachIndexed { idx, (color, label) ->
            val x = if (isWide) pad + idx * stepSlot else pad + idx * ((w - pad * 2f) / 4f)
            c.drawCircle(x + dotR, legendY - 2.8f * dp, dotR, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
            c.drawText(label, x + dotR * 2f + 3f * dp, legendY, legendPaint)
        }

        return bmp
    }

    // ------------------------------------------------------------------------
    // 5. Blood Oxygen (SpO2) Widget (2x2 & 2x1 Compact)
    // ------------------------------------------------------------------------
    fun renderSpo2(
        context: Context,
        data: WidgetSnapshotData,
        mode: WidgetLayoutMode,
        widthDp: Int,
        heightDp: Int
    ): Bitmap {
        val p = paletteFor(context)
        val (bmp, c, dp) = createScaledCanvas(context, widthDp, heightDp)
        val w = bmp.width.toFloat()
        val h = bmp.height.toFloat()
        drawCard(c, w, h, dp, p)

        val pad = 14f * dp
        val pctText = data.latestSpo2?.let { "$it%" } ?: "--%"

        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = p.textMuted
            typeface = boldFace()
            textSize = 9.2f * dp
            letterSpacing = 0.08f
        }

        val spo2Label = context.getString(R.string.widget_spo2_label)
        if (mode == WidgetLayoutMode.COMPACT_2X1) {
            val midY = h / 2f
            c.drawText(spo2Label, pad + 2f * dp, midY + labelPaint.textSize * 0.35f, labelPaint)
            val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = p.textPrimary
                typeface = boldFace()
                textSize = (h * 0.36f).coerceIn(18f * dp, 24f * dp)
                textAlign = Paint.Align.RIGHT
                letterSpacing = -0.02f
            }
            c.drawText(pctText, w - pad - 2f * dp, midY + valPaint.textSize * 0.35f, valPaint)
        } else {
            c.drawText(spo2Label, pad, pad + 10.5f * dp, labelPaint)

            val rawStatus = WidgetFormatter.spo2StatusLabel(data.latestSpo2)
            val status = when (rawStatus) {
                "NORMAL" -> context.getString(R.string.widget_spo2_normal)
                "LOW" -> context.getString(R.string.widget_spo2_low)
                else -> "--"
            }
            val statusColor = when (rawStatus) {
                "NORMAL" -> STATUS_GREEN
                "LOW" -> CMF_ORANGE
                else -> p.textSubtle
            }
            val statusPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = statusColor
                typeface = boldFace()
                textSize = 8.8f * dp
                textAlign = Paint.Align.RIGHT
                letterSpacing = 0.08f
            }
            c.drawText(status, w - pad, pad + 10.5f * dp, statusPaint)

            val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = p.textPrimary
                typeface = boldFace()
                textSize = (min(w, h) * 0.24f).coerceIn(22f * dp, 34f * dp)
                letterSpacing = -0.03f
            }
            c.drawText(pctText, pad, h * 0.62f, valPaint)

            val barH = 5.5f * dp
            val barY = h - pad - barH
            val track = RectF(pad, barY, w - pad, barY + barH)
            c.drawRoundRect(track, barH / 2f, barH / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = p.trackBg })

            val frac = data.latestSpo2?.let { (it / 100f).coerceIn(0.05f, 1f) } ?: 0f
            if (frac > 0f) {
                val fillW = (w - pad * 2f) * frac
                c.drawRoundRect(
                    RectF(pad, barY, pad + fillW, barY + barH),
                    barH / 2f, barH / 2f,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = p.textPrimary }
                )
            }
        }

        return bmp
    }

    // ------------------------------------------------------------------------
    // 6. Start Workout Widget (2x2 & 2x1 Compact)
    // ------------------------------------------------------------------------
    fun renderWorkout(
        context: Context,
        data: WidgetSnapshotData,
        mode: WidgetLayoutMode,
        widthDp: Int,
        heightDp: Int
    ): Bitmap {
        val p = paletteFor(context)
        val (bmp, c, dp) = createScaledCanvas(context, widthDp, heightDp)
        val w = bmp.width.toFloat()
        val h = bmp.height.toFloat()
        drawCard(c, w, h, dp, p)

        val pad = 14f * dp
        val isActive = data.isWorkoutActive

        if (mode == WidgetLayoutMode.COMPACT_2X1) {
            val cy = h / 2f
            drawRunnerIcon(c, pad + 9f * dp, cy, 8.5f * dp, p.textPrimary, dp)
            val title = context.getString(if (isActive) R.string.widget_workout_active_inline else R.string.widget_workout_start_inline)
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = p.textPrimary
                typeface = boldFace()
                textSize = (h * 0.23f).coerceIn(13f * dp, 16f * dp)
                letterSpacing = -0.01f
            }
            c.drawText(title, pad + 24f * dp, cy + textPaint.textSize * 0.35f, textPaint)
            c.drawCircle(w - pad - 5f * dp, cy, 4.2f * dp, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CMF_ORANGE })
        } else {
            drawRunnerIcon(c, pad + 10f * dp, pad + 11f * dp, 9.5f * dp, p.textPrimary, dp)
            c.drawCircle(w - pad - 4.5f * dp, pad + 8f * dp, 4.5f * dp, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CMF_ORANGE })

            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = p.textPrimary
                typeface = boldFace()
                textSize = (min(w, h) * 0.125f).coerceIn(15f * dp, 20f * dp)
                letterSpacing = -0.02f
            }
            val line1 = context.getString(if (isActive) R.string.widget_workout_active_line1 else R.string.widget_workout_start_line1)
            val line2 = context.getString(if (isActive) R.string.widget_workout_active_line2 else R.string.widget_workout_start_line2)
            val lineGap = textPaint.textSize * 1.15f
            c.drawText(line1, pad, h - pad - lineGap, textPaint)
            c.drawText(line2, pad, h - pad, textPaint)
        }

        return bmp
    }

    private fun drawRunnerIcon(canvas: Canvas, cx: Float, cy: Float, radius: Float, color: Int, dp: Float) {
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = 2.0f * dp
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        canvas.drawCircle(cx + radius * 0.22f, cy - radius * 0.65f, radius * 0.22f, fill)
        canvas.drawLine(cx + radius * 0.08f, cy - radius * 0.34f, cx - radius * 0.14f, cy + radius * 0.16f, stroke)
        val arms = Path().apply {
            moveTo(cx - radius * 0.55f, cy - radius * 0.12f)
            lineTo(cx - radius * 0.15f, cy - radius * 0.30f)
            lineTo(cx + radius * 0.08f, cy - radius * 0.28f)
            lineTo(cx + radius * 0.42f, cy - radius * 0.06f)
            lineTo(cx + radius * 0.68f, cy - radius * 0.16f)
        }
        canvas.drawPath(arms, stroke)
        val legs = Path().apply {
            moveTo(cx - radius * 0.14f, cy + radius * 0.16f)
            lineTo(cx + radius * 0.26f, cy + radius * 0.36f)
            lineTo(cx + radius * 0.16f, cy + radius * 0.85f)
            moveTo(cx - radius * 0.14f, cy + radius * 0.16f)
            lineTo(cx - radius * 0.38f, cy + radius * 0.52f)
            lineTo(cx - radius * 0.72f, cy + radius * 0.68f)
        }
        canvas.drawPath(legs, stroke)
    }
}

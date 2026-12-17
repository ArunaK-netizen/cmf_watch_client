package com.cmfwatch.companion.ui.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.widget.Toast
import androidx.core.content.FileProvider
import com.cmfwatch.companion.domain.algorithms.WorkoutAnalytics
import com.cmfwatch.companion.domain.models.CmfSport
import com.cmfwatch.companion.domain.models.DashboardSummary
import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.domain.models.WorkoutGpsPoint
import com.cmfwatch.companion.features.AppTimeFormat
import com.cmfwatch.companion.storage.SavedWorkout
import com.cmfwatch.companion.ui.activity.StreetMapRenderer
import com.cmfwatch.companion.ui.activity.formatDurationDisplay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.time.Duration
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Renders a Strava-style 1080x1350 shareable PNG card combining the workout's real street route map
 * (OpenStreetMap tiles when GPS coordinates are available) with bold typographic workout telemetry.
 */
object WorkoutShareImageRenderer {

    private const val WIDTH = 1080
    private const val HEIGHT = 1350
    private const val PAD = 64f
    private const val COLOR_ORANGE = 0xFFFF5722.toInt()
    private const val COLOR_BG_DARK = 0xFF0E1014.toInt()

    private val shareScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sharing = AtomicBoolean(false)

    fun shareWorkoutImage(context: Context, workout: SavedWorkout, summary: DashboardSummary) {
        if (!sharing.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        val gpsTrack = WorkoutAnalytics.gpsForWorkout(workout, summary.gpsPointsAll)
        if (gpsTrack.size >= 2) {
            Toast.makeText(context, "Generating workout image…", Toast.LENGTH_SHORT).show()
        }

        shareScope.launch {
            try {
                val mapResult = if (gpsTrack.size >= 2) {
                    StreetMapRenderer.renderStreetMapBitmap(
                        context = appContext,
                        points = gpsTrack,
                        widthPx = WIDTH,
                        heightPx = HEIGHT,
                        topReserveFraction = 0.16,
                        bottomReserveFraction = 0.36,
                        showAttribution = false
                    )
                } else {
                    null
                }
                val bmp = composeShareBitmap(
                    context = appContext,
                    workout = workout,
                    summary = summary,
                    gpsTrack = gpsTrack,
                    mapBitmap = mapResult?.bitmap,
                    hasStreetTiles = mapResult?.hasStreetTiles == true
                )
                val slug = workout.type.lowercase(Locale.US)
                    .replace(Regex("[^a-z0-9]+"), "-")
                    .trim('-')
                    .ifEmpty { "workout" }
                val dir = File(appContext.cacheDir, "exports").apply { mkdirs() }
                val cutoff = System.currentTimeMillis() - 10 * 60_000L
                dir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
                val file = File(dir, "cmf-share-$slug-${workout.startTime.epochSecond}.png")
                FileOutputStream(file).use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
                }

                withContext(Dispatchers.Main) {
                    val uri = FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", file)
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "image/png"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_SUBJECT, "${workout.type} · CMF Watch")
                        clipData = ClipData.newRawUri(workout.type, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(intent, "Share workout image"))
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "Couldn't create workout image: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            } finally {
                sharing.set(false)
            }
        }
    }

    private fun composeShareBitmap(
        context: Context,
        workout: SavedWorkout,
        summary: DashboardSummary,
        gpsTrack: List<WorkoutGpsPoint>,
        mapBitmap: Bitmap?,
        hasStreetTiles: Boolean
    ): Bitmap {
        val out = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)

        val zone = ZoneId.systemDefault()
        val is24h = AppTimeFormat.is24Hour(context)
        val sport = if (workout.sportCode >= 0) CmfSport.fromId(workout.sportCode) else CmfSport.fromName(workout.type)
        val tracksDistance = if (sport != CmfSport.UNKNOWN) sport.tracksDistance else workout.distanceKm >= 0.05f
        val isCycling = sport == CmfSport.OUTDOOR_CYCLE || sport == CmfSport.INDOOR_CYCLE
        val durSec = if (workout.durationSeconds > 0) workout.durationSeconds.toLong() else workout.durationMinutes * 60L
        val resolvedHr = WorkoutAnalytics.resolveHr(workout, summary.hrSamplesAll)
        val hrSamples = WorkoutAnalytics.samplesForWorkout(workout, summary.hrSamplesAll)

        if (mapBitmap != null) {
            c.drawBitmap(mapBitmap, Rect(0, 0, mapBitmap.width, mapBitmap.height), RectF(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
            // Top & bottom scrims so text pops like Strava photo/map cards while keeping middle street map crystal clear
            c.drawRect(
                0f, 0f, WIDTH.toFloat(), 320f,
                Paint().apply {
                    shader = LinearGradient(0f, 0f, 0f, 320f, 0xDF0D1014.toInt(), 0x000D1014, Shader.TileMode.CLAMP)
                }
            )
            c.drawRect(
                0f, 700f, WIDTH.toFloat(), HEIGHT.toFloat(),
                Paint().apply {
                    shader = LinearGradient(0f, 700f, 0f, HEIGHT.toFloat(), intArrayOf(0x000B0D11, 0xDC0B0D11.toInt(), 0xF70B0D11.toInt()), floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP)
                }
            )
        } else {
            c.drawColor(COLOR_BG_DARK)
            c.drawCircle(
                WIDTH * 0.78f,
                HEIGHT * 0.34f,
                520f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        WIDTH * 0.78f,
                        HEIGHT * 0.34f,
                        520f,
                        intArrayOf(0x44FF5722, 0x00FF5722),
                        null,
                        Shader.TileMode.CLAMP
                    )
                }
            )
            if (hrSamples.size >= 2) {
                drawBackdropHrWave(c, hrSamples)
            }
        }

        // Top Header: Sport title + Date/Time + Watch pill
        val timeFmt = DateTimeFormatter.ofPattern(if (is24h) "HH:mm" else "h:mm a", Locale.getDefault())
        val dateFmt = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())
        val sZ = workout.startTime.atZone(zone)
        val dateTimeText = "${sZ.format(dateFmt)} · ${sZ.format(timeFmt)}"

        val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_ORANGE }
        c.drawCircle(PAD + 8f, 82f, 8f, badgePaint)
        val eyebrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFD0D5DD.toInt()
            textSize = 24f
            letterSpacing = 0.12f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val eyebrow = if (sport != CmfSport.UNKNOWN) sport.category.displayName.uppercase(Locale.US) else "WORKOUT"
        c.drawText(eyebrow, PAD + 28f, 90f, eyebrowPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            textSize = 62f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        c.drawText(workout.type.ifBlank { "Workout" }, PAD, 160f, titlePaint)

        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFD0D5DD.toInt()
            textSize = 28f
        }
        c.drawText(dateTimeText, PAD, 202f, subPaint)

        val brandTxt = "CMF WATCH"
        val brandTxtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            textSize = 22f
            letterSpacing = 0.08f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bw = brandTxtPaint.measureText(brandTxt) + 40f
        val brandRect = RectF(WIDTH - PAD - bw, 62f, WIDTH - PAD, 108f)
        c.drawRoundRect(brandRect, 23f, 23f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33FFFFFF })
        c.drawText(brandTxt, brandRect.left + 20f, 93f, brandTxtPaint)

        // Hero Stats (3 primary Strava-style metrics)
        val durPair = formatDurationDisplay(workout)
        val durFormatted = formatClockDuration(durSec)
        val avgSpeed = workout.watchAvgSpeedKmh?.takeIf { it > 0f }?.toDouble()
            ?: if (workout.distanceKm > 0f && durSec > 0L) workout.distanceKm * 3600.0 / durSec else null
        val avgPaceSec = workout.avgPaceSec.takeIf { it > 0 }?.toDouble()
            ?: avgSpeed?.takeIf { it > 0.0 }?.let { 3600.0 / it }
            ?: if (workout.distanceKm > 0f && durSec > 0L) durSec.toDouble() / workout.distanceKm else null
        val maxPaceSec = fastestGpsPaceSecPerKm(gpsTrack)

        val primaryMetrics = buildList<Pair<String, String>> {
            if (tracksDistance && workout.distanceKm > 0f) {
                add("DISTANCE" to String.format(Locale.US, "%.2f km", workout.distanceKm))
            }
            add("DURATION" to if (durFormatted.isNotBlank()) durFormatted else "${durPair.first}${durPair.second}")
            when {
                isCycling && avgSpeed != null -> add("AVG SPEED" to String.format(Locale.US, "%.2f km/h", avgSpeed))
                tracksDistance && avgPaceSec != null -> add("AVG PACE" to formatPace(avgPaceSec))
                else -> add("CALORIES" to "${workout.caloriesKcal} kcal")
            }
        }

        val secondaryMetrics = buildList<Pair<String, String>> {
            if (isCycling && avgPaceSec != null) add("AVG PACE" to formatPace(avgPaceSec))
            else if (!isCycling && avgSpeed != null) add("AVG SPEED" to String.format(Locale.US, "%.1f km/h", avgSpeed))
            maxPaceSec?.let { add("MAX PACE" to formatPace(it)) }
            resolvedHr.avgHr?.let { add("AVG HR" to "$it bpm") }
            resolvedHr.maxHr?.let { add("MAX HR" to "$it bpm") }
            if (primaryMetrics.none { it.first == "CALORIES" } && workout.caloriesKcal > 0) {
                add("CALORIES" to "${workout.caloriesKcal} kcal")
            }
            workout.watchTrainingLoad?.let { add("TRAINING LOAD" to it.toString()) }
        }.take(4)

        val heroY = 1010f
        val heroColW = (WIDTH - PAD * 2f) / primaryMetrics.size.coerceAtLeast(1)
        primaryMetrics.forEachIndexed { idx, (label, value) ->
            val x = PAD + idx * heroColW
            drawLabelValue(
                c = c,
                x = x,
                y = heroY,
                label = label,
                value = value,
                labelSize = 22f,
                valueSize = 54f,
                valueColor = if (idx == 0) COLOR_ORANGE else 0xFFFFFFFF.toInt()
            )
        }

        if (secondaryMetrics.isNotEmpty()) {
            c.drawLine(
                PAD,
                1115f,
                WIDTH - PAD,
                1115f,
                Paint().apply { color = 0x33FFFFFF; strokeWidth = 2f }
            )
            val secColW = (WIDTH - PAD * 2f) / secondaryMetrics.size
            secondaryMetrics.forEachIndexed { idx, (label, value) ->
                val x = PAD + idx * secColW
                drawLabelValue(
                    c = c,
                    x = x,
                    y = 1152f,
                    label = label,
                    value = value,
                    labelSize = 20f,
                    valueSize = 36f,
                    valueColor = 0xFFF2F4F7.toInt()
                )
            }
        }

        val footPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x99FFFFFF.toInt()
            textSize = 22f
        }
        c.drawText("CMF Watch Companion · On-device telemetry", PAD, HEIGHT - 48f, footPaint)
        if (hasStreetTiles) {
            val attrPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x99FFFFFF.toInt()
                textSize = 22f
                textAlign = Paint.Align.RIGHT
            }
            c.drawText("© OpenStreetMap", WIDTH - PAD, HEIGHT - 48f, attrPaint)
        }

        return out
    }

    private fun drawLabelValue(
        c: Canvas,
        x: Float,
        y: Float,
        label: String,
        value: String,
        labelSize: Float,
        valueSize: Float,
        valueColor: Int
    ) {
        val lp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFB0B7C3.toInt()
            textSize = labelSize
            letterSpacing = 0.08f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val vp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = valueColor
            textSize = valueSize
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        c.drawText(label, x, y, lp)
        c.drawText(value, x, y + valueSize + 8f, vp)
    }

    private fun drawBackdropHrWave(c: Canvas, samples: List<HeartRateSample>) {
        val minBpm = (samples.minOf { it.bpm } - 8).coerceAtLeast(30)
        val maxBpm = (samples.maxOf { it.bpm } + 8).coerceAtLeast(minBpm + 20)
        val top = 340f
        val bottom = 840f
        val h = bottom - top
        val w = WIDTH - PAD * 2f
        val startE = samples.first().timestamp.epochSecond.toFloat()
        val span = Duration.between(samples.first().timestamp, samples.last().timestamp).seconds.coerceAtLeast(1L).toFloat()

        val p = Path()
        samples.forEachIndexed { idx, s ->
            val px = PAD + (((s.timestamp.epochSecond - startE) / span).coerceIn(0f, 1f) * w)
            val py = bottom - (((s.bpm - minBpm) / (maxBpm - minBpm).toFloat()).coerceIn(0f, 1f) * h)
            if (idx == 0) p.moveTo(px, py) else p.lineTo(px, py)
        }
        c.drawPath(
            p,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x99FF5722.toInt()
                style = Paint.Style.STROKE
                strokeWidth = 6f
                strokeCap = Paint.Cap.ROUND
            }
        )
    }

    private fun formatClockDuration(durSec: Long): String {
        val h = durSec / 3600L
        val m = (durSec % 3600L) / 60L
        val s = durSec % 60L
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    private fun formatPace(secondsPerKm: Double): String {
        val secs = secondsPerKm.toInt().coerceAtLeast(0)
        return "%d:%02d /km".format(secs / 60, secs % 60)
    }

    private fun fastestGpsPaceSecPerKm(points: List<WorkoutGpsPoint>): Double? {
        if (points.size < 2) return null
        return points.zipWithNext().mapNotNull { (start, end) ->
            val seconds = Duration.between(start.timestamp, end.timestamp).seconds
            if (seconds !in 2..120) return@mapNotNull null
            val earthRadius = 6_371_000.0
            val dLat = Math.toRadians(end.latitude - start.latitude)
            val dLon = Math.toRadians(end.longitude - start.longitude)
            val a = kotlin.math.sin(dLat / 2) * kotlin.math.sin(dLat / 2) +
                kotlin.math.cos(Math.toRadians(start.latitude)) * kotlin.math.cos(Math.toRadians(end.latitude)) *
                kotlin.math.sin(dLon / 2) * kotlin.math.sin(dLon / 2)
            val distM = earthRadius * 2.0 * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt(1.0 - a))
            if (distM < 3.0) return@mapNotNull null
            val speedMps = distM / seconds
            if (speedMps > 40.0) return@mapNotNull null
            1000.0 / speedMps
        }.minOrNull()
    }
}

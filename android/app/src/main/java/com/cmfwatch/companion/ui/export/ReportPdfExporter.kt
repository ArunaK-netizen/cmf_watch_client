package com.cmfwatch.companion.ui.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.widget.Toast
import androidx.core.content.FileProvider
import com.cmfwatch.companion.domain.algorithms.HrZone
import com.cmfwatch.companion.domain.algorithms.SleepAnalytics
import com.cmfwatch.companion.domain.algorithms.WorkoutAnalytics
import com.cmfwatch.companion.domain.models.CmfSport
import com.cmfwatch.companion.domain.models.DashboardSummary
import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.features.AppTimeFormat
import com.cmfwatch.companion.features.AppUnits
import com.cmfwatch.companion.storage.SavedWorkout
import com.cmfwatch.companion.ui.activity.StreetMapRenderer
import com.cmfwatch.companion.ui.activity.formatDurationDisplay
import com.cmfwatch.companion.ui.activity.formatPace
import com.cmfwatch.companion.ui.vitals.stressLevel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.NumberFormat
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/**
 * Generates vector-crisp A4 PDF reports styled in the CMF Companion palette
 * (alabaster `#F8F9FA` canvas, rounded white cards, `#FF5722` Signal Orange accents,
 * and clean telemetry charts) and shares them via [FileProvider].
 */
object ReportPdfExporter {

    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val MARGIN = 32f
    private const val CONTENT_W = PAGE_W - MARGIN * 2

    private const val COLOR_BG = 0xFFF8F9FA.toInt()
    private const val COLOR_CARD = 0xFFFFFFFF.toInt()
    private const val COLOR_TILE = 0xFFF2F4F7.toInt()
    private const val COLOR_BORDER = 0xFFE4E8ED.toInt()
    private const val COLOR_INK = 0xFF111315.toInt()
    private const val COLOR_MUTED = 0xFF5C6470.toInt()
    private const val COLOR_ORANGE = 0xFFFF5722.toInt()
    private const val COLOR_RED = 0xFFD93025.toInt()
    private const val COLOR_RED_TINT = 0x22D93025
    private const val COLOR_TEAL = 0xFF00897B.toInt()
    private const val COLOR_BLUE = 0xFF1E88E5.toInt()
    private const val COLOR_PURPLE = 0xFF7E57C2.toInt()

    fun shareHealthSummaryPdf(context: Context, summary: DashboardSummary) {
        val doc = PdfDocument()
        try {
            val page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, 1).create())
            drawHealthSummaryPage(context, page.canvas, summary)
            doc.finishPage(page)

            val file = newExportFile(context, "cmf-health-summary-${Instant.now().epochSecond}.pdf")
            FileOutputStream(file).use { doc.writeTo(it) }
            sharePdfFile(
                context = context,
                file = file,
                chooserTitle = "Export Health Summary PDF",
                subject = "CMF Watch Health Summary",
                fallbackText = "CMF Watch Health Summary (${LocalDate.now()})"
            )
        } catch (e: Exception) {
            Toast.makeText(context, "Couldn't generate PDF: ${e.message}", Toast.LENGTH_SHORT).show()
        } finally {
            doc.close()
        }
    }

    private val exportScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val exportingWorkoutPdf = AtomicBoolean(false)

    fun shareWorkoutPdf(context: Context, workout: SavedWorkout, summary: DashboardSummary) {
        if (!exportingWorkoutPdf.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        val gpsTrack = WorkoutAnalytics.gpsForWorkout(workout, summary.gpsPointsAll)
        if (gpsTrack.size >= 2) {
            Toast.makeText(context, "Preparing workout PDF with street map…", Toast.LENGTH_SHORT).show()
        }
        exportScope.launch {
            val doc = PdfDocument()
            try {
                val mapBitmap = if (gpsTrack.size >= 2) {
                    StreetMapRenderer.renderStreetMapBitmap(
                        context = appContext,
                        points = gpsTrack,
                        widthPx = 1024,
                        heightPx = 680
                    ).bitmap
                } else {
                    null
                }
                drawWorkoutDocument(appContext, doc, workout, summary, gpsTrack, mapBitmap)

                val slug = workout.type.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "workout" }
                val file = newExportFile(appContext, "cmf-$slug-${workout.startTime.epochSecond}.pdf")
                FileOutputStream(file).use { doc.writeTo(it) }
                withContext(Dispatchers.Main) {
                    sharePdfFile(
                        context = context,
                        file = file,
                        chooserTitle = "Share Workout PDF",
                        subject = "${workout.type} — Workout Report",
                        fallbackText = "${workout.type} workout report from CMF Companion"
                    )
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, "Couldn't generate workout PDF: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            } finally {
                doc.close()
                exportingWorkoutPdf.set(false)
            }
        }
    }

    // ------------------------------------------------------------------------------------
    // Health Summary PDF Layout
    // ------------------------------------------------------------------------------------

    private fun drawHealthSummaryPage(context: Context, c: Canvas, summary: DashboardSummary) {
        val zone = ZoneId.systemDefault()
        val is24h = AppTimeFormat.is24Hour(context)
        val distMetric = AppUnits.isDistanceMetric(context)
        val generatedStr = Instant.now().atZone(zone)
            .format(DateTimeFormatter.ofPattern(if (is24h) "EEE, MMM d · HH:mm" else "EEE, MMM d · h:mm a"))

        drawPageBackground(c)
        var y = drawHeader(
            c = c,
            eyebrow = "CMF WATCH COMPANION · BIOMETRICS",
            title = "Health Summary",
            rightBadge = summary.deviceName ?: "CMF Watch",
            subtitle = generatedStr
        )

        // Row 1: 2x2 Vitals Grid
        val gap = 12f
        val colW = (CONTENT_W - gap) / 2f
        val tileH = 82f

        val hrSamples = summary.hrSamplesToday
        val floor = hrSamples.minByOrNull { it.bpm }
        val peak = hrSamples.maxByOrNull { it.bpm }
        val hrValue = summary.latestHeartRate?.let { "$it bpm" } ?: "--"
        val hrSub = buildString {
            append("Resting ${summary.restingHeartRate ?: "--"}")
            if (floor != null && peak != null) append(" · Range ${floor.bpm}–${peak.bpm}")
        }
        drawStatCard(c, MARGIN, y, colW, tileH, "HEART RATE", hrValue, hrSub, COLOR_RED)

        val spo2Samples = summary.spo2All.filter { !it.timestamp.isBefore(LocalDate.now(zone).atStartOfDay(zone).toInstant()) }
        val spo2Sub = if (spo2Samples.isNotEmpty()) {
            "Today ${spo2Samples.minOf { it.percentage }}–${spo2Samples.maxOf { it.percentage }}%"
        } else "Blood oxygen saturation"
        drawStatCard(c, MARGIN + colW + gap, y, colW, tileH, "BLOOD OXYGEN", summary.latestSpO2?.let { "$it%" } ?: "--", spo2Sub, COLOR_BLUE)
        y += tileH + gap

        val stressVal = summary.latestStressScore
        drawStatCard(c, MARGIN, y, colW, tileH, "STRESS INDEX", stressVal?.toString() ?: "--", stressVal?.let(::stressLevel) ?: "No reading today", COLOR_PURPLE)

        val latestSleep = SleepAnalytics.latestNight(summary.sleepSessionsAll)
        val sleepMin = latestSleep?.totalSleepMinutes ?: summary.lastSleepMinutes
        val sleepVal = sleepMin?.let { "${it / 60}h ${it % 60}m" } ?: "--"
        val sleepSub = latestSleep?.let { s ->
            val deepM = s.epochs.filter { it.stage.name == "DEEP" }.sumOf { it.durationMinutes }
            val remM = s.epochs.filter { it.stage.name == "REM" }.sumOf { it.durationMinutes }
            "Deep ${deepM}m · REM ${remM}m"
        } ?: "Wear watch overnight to track"
        drawStatCard(c, MARGIN + colW + gap, y, colW, tileH, "SLEEP", sleepVal, sleepSub, COLOR_TEAL)
        y += tileH + 16f

        // Section 2: Today's Heart Rate Trend Chart
        val chartCardH = 148f
        drawCardSurface(c, MARGIN, y, CONTENT_W, chartCardH)
        drawSectionEyebrow(c, "TODAY'S HEART RATE CURVE", MARGIN + 18f, y + 24f)
        if (hrSamples.size >= 2) {
            val rangeTxt = "${hrSamples.minOf { it.bpm }}–${hrSamples.maxOf { it.bpm }} bpm (${hrSamples.size} pts)"
            drawRightMuted(c, rangeTxt, MARGIN + CONTENT_W - 18f, y + 24f, COLOR_RED)
            drawHrCurve(c, hrSamples, RectF(MARGIN + 18f, y + 36f, MARGIN + CONTENT_W - 18f, y + chartCardH - 18f))
        } else {
            drawBodyText(c, "Not enough continuous heart rate samples today to render a curve.", MARGIN + 18f, y + 76f, COLOR_MUTED)
        }
        y += chartCardH + 16f

        // Section 3: Daily Activity Card
        val activityH = 104f
        drawCardSurface(c, MARGIN, y, CONTENT_W, activityH)
        drawSectionEyebrow(c, "TODAY'S ACTIVITY", MARGIN + 18f, y + 24f)
        val nf = NumberFormat.getIntegerInstance(Locale.US)
        val stepsTxt = summary.todaySteps?.let { nf.format(it) } ?: "--"
        val distTxt = summary.todayDistanceKm?.let { AppUnits.formatDistance(it, distMetric) } ?: "--"
        val kcalTxt = summary.todayCaloriesKcal?.let { "$it kcal" } ?: "--"
        val standTxt = if (summary.activeStandHours > 0) "${summary.activeStandHours} hrs" else "--"
        draw4ColStats(
            c = c,
            x = MARGIN + 18f,
            y = y + 40f,
            w = CONTENT_W - 36f,
            items = listOf("Steps" to stepsTxt, "Distance" to distTxt, "Active Kcal" to kcalTxt, "Stand" to standTxt)
        )
        y += activityH + 16f

        // Section 4: Recent Workouts
        val recent = summary.workoutsAll.sortedByDescending { it.startTime }.take(5)
        val workoutsH = (64f + (recent.size.coerceAtLeast(1) * 34f)).coerceAtMost(PAGE_H - y - 44f)
        drawCardSurface(c, MARGIN, y, CONTENT_W, workoutsH)
        drawSectionEyebrow(c, "RECENT WORKOUTS (${summary.workoutsAll.size} TOTAL)", MARGIN + 18f, y + 24f)
        if (recent.isEmpty()) {
            drawBodyText(c, "No workouts recorded yet.", MARGIN + 18f, y + 58f, COLOR_MUTED)
        } else {
            var ry = y + 46f
            val dateFmt = DateTimeFormatter.ofPattern(if (is24h) "MMM d · HH:mm" else "MMM d · h:mm a")
            recent.forEach { w ->
                if (ry + 28f <= y + workoutsH - 8f) {
                    val sport = if (w.sportCode >= 0) CmfSport.fromId(w.sportCode) else CmfSport.fromName(w.type)
                    val showDist = (sport == CmfSport.UNKNOWN || sport.tracksDistance) && w.distanceKm >= 0.05f
                    val durPair = formatDurationDisplay(w)
                    val dur = if (durPair.second.isNotBlank()) "${durPair.first}${durPair.second}" else durPair.first
                    val hr = WorkoutAnalytics.resolveHr(w, summary.hrSamplesAll)
                    val rightSummary = buildList {
                        add(dur)
                        if (showDist) add(AppUnits.formatDistance(w.distanceKm, distMetric))
                        add("${w.caloriesKcal} kcal")
                        hr.avgHr?.let { add("$it bpm") }
                    }.joinToString("  ·  ")

                    drawRowSurface(c, MARGIN + 16f, ry - 14f, CONTENT_W - 32f, 26f)
                    val titleShort = if (w.type.length > 18) "${w.type.take(17)}…" else w.type
                    drawBodyBold(c, titleShort, MARGIN + 26f, ry + 4f, COLOR_INK, 11f)
                    drawBodyText(c, w.startTime.atZone(zone).format(dateFmt), MARGIN + 158f, ry + 4f, COLOR_MUTED, 9.5f)
                    drawRightBold(c, rightSummary, MARGIN + CONTENT_W - 26f, ry + 4f, COLOR_INK, 10f)
                    ry += 32f
                }
            }
        }

        drawFooter(c)
    }

    // ------------------------------------------------------------------------------------
    // Workout Report PDF Layout
    // ------------------------------------------------------------------------------------

    private fun drawWorkoutDocument(
        context: Context,
        doc: PdfDocument,
        workout: SavedWorkout,
        summary: DashboardSummary,
        gpsTrack: List<com.cmfwatch.companion.domain.models.WorkoutGpsPoint>,
        mapBitmap: Bitmap?
    ) {
        val page1 = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, 1).create())
        var c = page1.canvas
        val zone = ZoneId.systemDefault()
        val is24h = AppTimeFormat.is24Hour(context)
        val distMetric = AppUnits.isDistanceMetric(context)
        val sport = if (workout.sportCode >= 0) CmfSport.fromId(workout.sportCode) else CmfSport.fromName(workout.type)
        val tracksDistance = if (sport != CmfSport.UNKNOWN) sport.tracksDistance else workout.distanceKm >= 0.05f
        val resolvedHr = WorkoutAnalytics.resolveHr(workout, summary.hrSamplesAll)
        val physiology = WorkoutAnalytics.analyzePhysiology(workout, summary.hrSamplesAll, summary.restingHeartRate)

        val durSec = if (workout.durationSeconds > 0) workout.durationSeconds.toLong() else workout.durationMinutes * 60L
        val timeFmt = DateTimeFormatter.ofPattern(if (is24h) "HH:mm" else "h:mm a", Locale.getDefault())
        val dateFmt = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault())
        val sZ = workout.startTime.atZone(zone)
        val eZ = workout.startTime.plusSeconds(durSec).atZone(zone)
        val whenStr = "${sZ.format(dateFmt)} · ${sZ.format(timeFmt)} – ${eZ.format(timeFmt)}"

        val durPair = formatDurationDisplay(workout)
        val durValue = if (durPair.second.isNotBlank()) "${durPair.first} ${durPair.second}" else durPair.first

        drawPageBackground(c)
        var y = drawHeader(
            c = c,
            eyebrow = if (sport != CmfSport.UNKNOWN) sport.category.displayName.uppercase(Locale.US) else "WORKOUT REPORT",
            title = workout.type.ifBlank { "Workout" },
            rightBadge = if (workout.hasGps) "GPS Tracked" else (summary.deviceName ?: "CMF Watch"),
            subtitle = whenStr
        )

        // Overview Metrics Card
        val hasSpeed = tracksDistance && (workout.watchAvgSpeedKmh != null || (workout.distanceKm > 0f && durSec > 0L))
        val rows = when {
            tracksDistance && hasSpeed -> 4
            tracksDistance -> 3
            else -> 2
        }
        val overviewH = 38f + rows * 62f
        drawCardSurface(c, MARGIN, y, CONTENT_W, overviewH)
        drawSectionEyebrow(c, "SESSION METRICS", MARGIN + 18f, y + 24f)

        val tileW = (CONTENT_W - 48f) / 2f
        var ty = y + 36f
        drawMetricTile(c, MARGIN + 18f, ty, tileW, 52f, "Duration", durValue, COLOR_INK)
        drawMetricTile(c, MARGIN + 30f + tileW, ty, tileW, 52f, "Calories", "${workout.caloriesKcal} kcal", COLOR_ORANGE)
        ty += 62f
        drawMetricTile(c, MARGIN + 18f, ty, tileW, 52f, "Avg Heart Rate", resolvedHr.avgHr?.let { "$it bpm" } ?: "--", COLOR_RED)
        drawMetricTile(c, MARGIN + 30f + tileW, ty, tileW, 52f, "Max Heart Rate", resolvedHr.maxHr?.let { "$it bpm" } ?: "--", COLOR_RED)
        if (tracksDistance) {
            ty += 62f
            val distVal = if (workout.distanceKm > 0f) AppUnits.formatDistance(workout.distanceKm, distMetric) else "--"
            val pace = formatPace(workout, distMetric)
            drawMetricTile(c, MARGIN + 18f, ty, tileW, 52f, "Distance", distVal, COLOR_INK)
            drawMetricTile(c, MARGIN + 30f + tileW, ty, tileW, 52f, "Avg Pace", if (pace != "--") "$pace ${AppUnits.paceUnitLabel(distMetric)}" else "--", COLOR_TEAL)
            if (hasSpeed) {
                ty += 62f
                val avgSpeed = workout.watchAvgSpeedKmh?.takeIf { it > 0f }?.toDouble()
                    ?: (workout.distanceKm * 3600.0 / durSec)
                val maxPaceSec = fastestGpsPaceSecPerKm(gpsTrack)
                val maxPaceStr = maxPaceSec?.let { AppUnits.formatPace(it, distMetric) } ?: "--"
                drawMetricTile(c, MARGIN + 18f, ty, tileW, 52f, "Avg Speed", AppUnits.formatSpeed(avgSpeed, distMetric), COLOR_BLUE)
                drawMetricTile(c, MARGIN + 30f + tileW, ty, tileW, 52f, "Max Pace", maxPaceStr, COLOR_TEAL)
            }
        }
        y += overviewH + 14f

        // Heart Rate Curve (if >=2 samples)
        if (physiology != null && physiology.samplesInWorkout.size >= 2) {
            val curveH = 126f
            if (y + curveH <= PAGE_H - 36f) {
                drawCardSurface(c, MARGIN, y, CONTENT_W, curveH)
                drawSectionEyebrow(c, "HEART RATE CURVE", MARGIN + 18f, y + 24f)
                val s = physiology.samplesInWorkout
                drawRightMuted(c, "${s.minOf { it.bpm }}–${s.maxOf { it.bpm }} bpm (${s.size} readings)", MARGIN + CONTENT_W - 18f, y + 24f, COLOR_RED)
                drawHrCurve(c, s, RectF(MARGIN + 18f, y + 36f, MARGIN + CONTENT_W - 18f, y + curveH - 18f))
                y += curveH + 14f
            }
        }

        // Heart Rate Zones Card
        val zonesH = 196f
        if (y + zonesH <= PAGE_H - 36f) {
            drawCardSurface(c, MARGIN, y, CONTENT_W, zonesH)
            drawSectionEyebrow(c, "HEART RATE ZONES", MARGIN + 18f, y + 24f)
            val totalZoneSec = physiology?.zoneSeconds?.values?.filterNotNull()?.sum()
                ?.coerceAtLeast(durSec.toInt().coerceAtLeast(1)) ?: durSec.toInt().coerceAtLeast(1)

            var zy = y + 44f
            HrZone.entries.forEach { z ->
                val sec = physiology?.zoneSeconds?.get(z)
                val frac = if (sec != null && totalZoneSec > 0) (sec.toFloat() / totalZoneSec.toFloat()).coerceIn(0f, 1f) else 0f
                val zColor = when (z) {
                    HrZone.LIMIT -> 0xFFD93025.toInt()
                    HrZone.ANAEROBIC -> 0xFFF57C00.toInt()
                    HrZone.AEROBIC -> 0xFFF9A825.toInt()
                    HrZone.FAT_BURNING -> 0xFF43A047.toInt()
                    HrZone.WARMUP -> 0xFF00897B.toInt()
                }
                val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = zColor }
                c.drawCircle(MARGIN + 22f, zy - 4f, 4f, dotPaint)
                drawBodyText(c, z.label, MARGIN + 34f, zy, COLOR_INK, 10.5f)
                val rightVal = sec?.let { WorkoutAnalytics.formatZoneDuration(it) } ?: "--:--"
                drawRightBold(c, rightVal, MARGIN + CONTENT_W - 18f, zy, if (sec != null && sec > 0) COLOR_INK else COLOR_MUTED, 10.5f)

                val trackRect = RectF(MARGIN + 18f, zy + 5f, MARGIN + CONTENT_W - 18f, zy + 10.5f)
                val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE9EDF2.toInt() }
                c.drawRoundRect(trackRect, 3f, 3f, trackPaint)
                if (frac > 0f) {
                    val fillW = (trackRect.width() * frac.coerceAtLeast(0.02f))
                    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = zColor }
                    c.drawRoundRect(RectF(trackRect.left, trackRect.top, trackRect.left + fillW, trackRect.bottom), 3f, 3f, fillPaint)
                }
                zy += 28f
            }
            val zoneNote = when {
                physiology == null -> "No continuous HR readings in workout window."
                physiology.zonesFromWatch ->
                    "Heart-rate zone durations read directly from Watch Pro 2 summary."
                physiology.warmupFromWatch && physiology.samplesInWorkout.isEmpty() ->
                    "Warmup read directly from Watch Pro 2 summary."
                physiology.warmupFromWatch ->
                    "Warmup from Watch Pro 2 summary; other zones computed from watch HR readings."
                else ->
                    "Computed from ${physiology.samplesInWorkout.size} watch HR readings."
            }
            drawBodyText(c, zoneNote, MARGIN + 18f, y + zonesH - 12f, COLOR_MUTED, 8.5f)
            y += zonesH + 14f
        }

        // Training Impact Card (rendered on Page 1 if it fits, else Page 2)
        val impactH = 92f
        var impactDrawnOnPage1 = false
        if (y + impactH <= PAGE_H - 36f) {
            drawTrainingImpactCard(c, y, impactH, physiology)
            y += impactH + 14f
            impactDrawnOnPage1 = true
        }

        if (gpsTrack.size >= 2) {
            val remainingH = PAGE_H - y - 34f
            if (remainingH >= 165f && impactDrawnOnPage1) {
                val routeH = remainingH.coerceAtMost(240f)
                drawStreetMapCard(c, y, routeH, gpsTrack, mapBitmap)
                drawFooter(c)
                doc.finishPage(page1)
            } else {
                drawFooter(c)
                doc.finishPage(page1)

                val page2 = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, 2).create())
                c = page2.canvas
                drawPageBackground(c)
                var y2 = drawHeader(
                    c = c,
                    eyebrow = "${workout.type.uppercase(Locale.US)} · STREET ROUTE",
                    title = "GPS Route Map",
                    rightBadge = "${gpsTrack.size} points",
                    subtitle = whenStr
                )
                if (!impactDrawnOnPage1) {
                    drawTrainingImpactCard(c, y2, impactH, physiology)
                    y2 += impactH + 14f
                }
                val mapCardH = (PAGE_H - y2 - 44f).coerceIn(260f, 380f)
                drawStreetMapCard(c, y2, mapCardH, gpsTrack, mapBitmap)
                drawFooter(c)
                doc.finishPage(page2)
            }
        } else {
            drawFooter(c)
            doc.finishPage(page1)
        }
    }

    private fun drawTrainingImpactCard(
        c: Canvas,
        y: Float,
        impactH: Float,
        physiology: com.cmfwatch.companion.domain.algorithms.WorkoutPhysiology?
    ) {
        drawCardSurface(c, MARGIN, y, CONTENT_W, impactH)
        drawSectionEyebrow(c, "TRAINING IMPACT", MARGIN + 18f, y + 24f)
        val col3W = (CONTENT_W - 56f) / 3f
        val loadStr = physiology?.trainingLoad?.toString() ?: "--"
        val recStr = physiology?.recoveryHours?.let { String.format(Locale.US, "%.1f hr", it) } ?: "--"
        val actStr = physiology?.activeScore?.let { "+$it" } ?: "--"
        drawMetricTile(c, MARGIN + 18f, y + 34f, col3W, 44f, "Training Load", loadStr, COLOR_INK)
        drawMetricTile(c, MARGIN + 28f + col3W, y + 34f, col3W, 44f, "Recovery Time", recStr, COLOR_INK)
        drawMetricTile(c, MARGIN + 38f + col3W * 2f, y + 34f, col3W, 44f, "Active Score", actStr, if ((physiology?.activeScore ?: 0) > 0) COLOR_ORANGE else COLOR_INK)
    }

    private fun drawStreetMapCard(
        c: Canvas,
        y: Float,
        cardH: Float,
        gpsTrack: List<com.cmfwatch.companion.domain.models.WorkoutGpsPoint>,
        mapBitmap: Bitmap?
    ) {
        drawCardSurface(c, MARGIN, y, CONTENT_W, cardH)
        drawSectionEyebrow(c, "STREET ROUTE MAP (${gpsTrack.size} POINTS)", MARGIN + 18f, y + 22f)
        val start = gpsTrack.first()
        val end = gpsTrack.last()
        drawRightMuted(
            c,
            "Start %.4f, %.4f → End %.4f, %.4f".format(Locale.US, start.latitude, start.longitude, end.latitude, end.longitude),
            MARGIN + CONTENT_W - 18f,
            y + 22f,
            COLOR_MUTED
        )
        val mapRect = RectF(MARGIN + 18f, y + 32f, MARGIN + CONTENT_W - 18f, y + cardH - 14f)
        if (mapBitmap != null) {
            val clipPath = Path().apply { addRoundRect(mapRect, 12f, 12f, Path.Direction.CW) }
            c.save()
            c.clipPath(clipPath)
            c.drawBitmap(
                mapBitmap,
                Rect(0, 0, mapBitmap.width, mapBitmap.height),
                mapRect,
                Paint(Paint.FILTER_BITMAP_FLAG)
            )
            c.restore()
            c.drawRoundRect(mapRect, 12f, 12f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = COLOR_BORDER
                style = Paint.Style.STROKE
                strokeWidth = 1f
            })
        } else {
            drawGpsRouteBox(c, gpsTrack, mapRect)
        }
    }

    private fun fastestGpsPaceSecPerKm(points: List<com.cmfwatch.companion.domain.models.WorkoutGpsPoint>): Double? {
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

    // ------------------------------------------------------------------------------------
    // Vector Drawing Primitives
    // ------------------------------------------------------------------------------------

    private fun drawPageBackground(c: Canvas) {
        c.drawColor(COLOR_BG)
    }

    private fun drawHeader(
        c: Canvas,
        eyebrow: String,
        title: String,
        rightBadge: String,
        subtitle: String
    ): Float {
        drawSectionEyebrow(c, eyebrow, MARGIN, 44f)
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        c.drawText(title, MARGIN, 70f, titlePaint)
        drawBodyText(c, subtitle, MARGIN, 87f, COLOR_MUTED, 10.5f)

        // Right pill badge
        val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK
            textSize = 9.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bw = badgeTextPaint.measureText(rightBadge) + 22f
        val pill = RectF(MARGIN + CONTENT_W - bw, 36f, MARGIN + CONTENT_W, 56f)
        c.drawRoundRect(pill, 10f, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_CARD })
        c.drawRoundRect(pill, 10f, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BORDER
            style = Paint.Style.STROKE
            strokeWidth = 1f
        })
        c.drawText(rightBadge, pill.left + 11f, 49.5f, badgeTextPaint)

        // Signal orange accent underline
        c.drawRoundRect(
            RectF(MARGIN, 97f, MARGIN + 48f, 100.5f),
            2f, 2f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_ORANGE }
        )
        return 116f
    }

    private fun drawCardSurface(c: Canvas, x: Float, y: Float, w: Float, h: Float) {
        val rect = RectF(x, y, x + w, y + h)
        c.drawRoundRect(rect, 18f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_CARD })
        c.drawRoundRect(rect, 18f, 18f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BORDER
            style = Paint.Style.STROKE
            strokeWidth = 1f
        })
    }

    private fun drawRowSurface(c: Canvas, x: Float, y: Float, w: Float, h: Float) {
        c.drawRoundRect(RectF(x, y, x + w, y + h), 10f, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_TILE })
    }

    private fun drawStatCard(
        c: Canvas,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        label: String,
        value: String,
        sub: String,
        accent: Int
    ) {
        drawCardSurface(c, x, y, w, h)
        c.drawCircle(x + 20f, y + 21f, 3.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent })
        drawSectionEyebrow(c, label, x + 29f, y + 24.5f)
        val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_INK
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        c.drawText(value, x + 16f, y + 51f, valPaint)
        drawBodyText(c, sub, x + 16f, y + 68f, COLOR_MUTED, 9.5f)
    }

    private fun drawMetricTile(c: Canvas, x: Float, y: Float, w: Float, h: Float, label: String, value: String, valueColor: Int) {
        c.drawRoundRect(RectF(x, y, x + w, y + h), 12f, 12f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_TILE })
        drawBodyText(c, label, x + 12f, y + 17f, COLOR_MUTED, 9.5f)
        drawBodyBold(c, value, x + 12f, y + 38f, valueColor, 15f)
    }

    private fun draw4ColStats(c: Canvas, x: Float, y: Float, w: Float, items: List<Pair<String, String>>) {
        val gap = 8f
        val cw = (w - gap * 3f) / 4f
        items.forEachIndexed { i, (label, value) ->
            drawMetricTile(c, x + i * (cw + gap), y, cw, 48f, label, value, COLOR_INK)
        }
    }

    private fun drawHrCurve(c: Canvas, samples: List<HeartRateSample>, box: RectF) {
        c.drawRoundRect(box, 12f, 12f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_TILE })
        val minBpm = (samples.minOf { it.bpm } - 5).coerceAtLeast(30)
        val maxBpm = (samples.maxOf { it.bpm } + 5).coerceAtLeast(minBpm + 15)
        val spanSec = Duration.between(samples.first().timestamp, samples.last().timestamp)
            .seconds.coerceAtLeast(1L).toFloat()
        val startEpoch = samples.first().timestamp.epochSecond.toFloat()
        val bpmSpan = (maxBpm - minBpm).toFloat().coerceAtLeast(1f)

        val padX = 10f
        val padY = 10f
        val innerW = box.width() - padX * 2
        val innerH = box.height() - padY * 2

        val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BORDER
            strokeWidth = 1f
            pathEffect = DashPathEffect(floatArrayOf(4f, 4f), 0f)
        }
        c.drawLine(box.left + padX, box.centerY(), box.right - padX, box.centerY(), guidePaint)

        val strokePath = Path()
        val fillPath = Path()
        samples.forEachIndexed { idx, s ->
            val px = box.left + padX + (((s.timestamp.epochSecond.toFloat() - startEpoch) / spanSec).coerceIn(0f, 1f) * innerW)
            val py = box.bottom - padY - (((s.bpm - minBpm) / bpmSpan).coerceIn(0f, 1f) * innerH)
            if (idx == 0) {
                strokePath.moveTo(px, py)
                fillPath.moveTo(px, box.bottom - padY)
                fillPath.lineTo(px, py)
            } else {
                strokePath.lineTo(px, py)
                fillPath.lineTo(px, py)
            }
            if (idx == samples.lastIndex) {
                fillPath.lineTo(px, box.bottom - padY)
                fillPath.close()
            }
        }
        c.drawPath(fillPath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_RED_TINT })
        c.drawPath(strokePath, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_RED
            style = Paint.Style.STROKE
            strokeWidth = 2f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        })
    }

    private fun drawGpsRouteBox(
        c: Canvas,
        points: List<com.cmfwatch.companion.domain.models.WorkoutGpsPoint>,
        box: RectF
    ) {
        c.drawRoundRect(box, 10f, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_TILE })
        val pad = 12f
        val w = box.width() - pad * 2f
        val h = box.height() - pad * 2f
        if (w <= 4f || h <= 4f) return
        val meanLatRad = Math.toRadians(points.map { it.latitude }.average())
        val lonScale = kotlin.math.cos(meanLatRad).coerceAtLeast(0.2)
        val xs = points.map { it.longitude * lonScale }
        val ys = points.map { it.latitude }
        val minX = xs.min()
        val maxX = xs.max()
        val minY = ys.min()
        val maxY = ys.max()
        val spanX = (maxX - minX).coerceAtLeast(1e-6)
        val spanY = (maxY - minY).coerceAtLeast(1e-6)
        val scale = minOf(w / spanX.toFloat(), h / spanY.toFloat())
        val ox = box.left + pad + (w - spanX.toFloat() * scale) / 2f
        val oy = box.bottom - pad - (h - spanY.toFloat() * scale) / 2f

        val path = Path()
        var firstX = 0f
        var firstY = 0f
        var lastX = 0f
        var lastY = 0f
        points.indices.forEach { idx ->
            val px = ox + (xs[idx] - minX).toFloat() * scale
            val py = oy - (ys[idx] - minY).toFloat() * scale
            if (idx == 0) {
                firstX = px
                firstY = py
                path.moveTo(px, py)
            } else {
                path.lineTo(px, py)
            }
            if (idx == points.lastIndex) {
                lastX = px
                lastY = py
            }
        }
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_ORANGE
            style = Paint.Style.STROKE
            strokeWidth = 2.4f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        })
        c.drawCircle(firstX, firstY, 3.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2E7D32.toInt() })
        c.drawCircle(lastX, lastY, 3.5f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = COLOR_RED })
    }

    private fun drawSectionEyebrow(c: Canvas, text: String, x: Float, y: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_MUTED
            textSize = 9.5f
            letterSpacing = 0.08f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        c.drawText(text, x, y, p)
    }

    private fun drawBodyText(c: Canvas, text: String, x: Float, y: Float, colorInt: Int, size: Float = 10.5f) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInt
            textSize = size
        }
        c.drawText(text, x, y, p)
    }

    private fun drawBodyBold(c: Canvas, text: String, x: Float, y: Float, colorInt: Int, size: Float = 11f) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInt
            textSize = size
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        c.drawText(text, x, y, p)
    }

    private fun drawRightBold(c: Canvas, text: String, rightX: Float, y: Float, colorInt: Int, size: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInt
            textSize = size
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        c.drawText(text, rightX, y, p)
    }

    private fun drawRightMuted(c: Canvas, text: String, rightX: Float, y: Float, colorInt: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = colorInt
            textSize = 9.5f
            textAlign = Paint.Align.RIGHT
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        c.drawText(text, rightX, y, p)
    }

    private fun drawFooter(c: Canvas) {
        drawBodyText(c, "Generated on-device by CMF Companion · Private local telemetry", MARGIN, PAGE_H - 16f, COLOR_MUTED, 8.5f)
    }

    // ------------------------------------------------------------------------------------
    // FileProvider + Share Sheet
    // ------------------------------------------------------------------------------------

    private fun newExportFile(context: Context, name: String): File {
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val staleCutoff = System.currentTimeMillis() - 10 * 60_000L
        dir.listFiles()?.filter { it.lastModified() < staleCutoff }?.forEach { it.delete() }
        return File(dir, name)
    }

    private fun sharePdfFile(
        context: Context,
        file: File,
        chooserTitle: String,
        subject: String,
        fallbackText: String
    ) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, fallbackText)
            clipData = ClipData.newRawUri(subject, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }
}

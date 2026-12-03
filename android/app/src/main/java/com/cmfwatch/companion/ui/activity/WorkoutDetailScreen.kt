package com.cmfwatch.companion.ui.activity

import android.text.format.DateFormat
import com.cmfwatch.companion.ui.export.ReportPdfExporter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.domain.algorithms.HrZone
import com.cmfwatch.companion.domain.algorithms.WorkoutAnalytics
import com.cmfwatch.companion.domain.algorithms.WorkoutPhysiology
import com.cmfwatch.companion.domain.models.CmfSport
import com.cmfwatch.companion.domain.models.DashboardSummary
import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.domain.models.WorkoutGpsPoint
import com.cmfwatch.companion.storage.SavedWorkout
import com.cmfwatch.companion.ui.components.CmfDetailScaffold
import com.cmfwatch.companion.ui.components.cmfCard
import com.cmfwatch.companion.ui.theme.CmfError
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfOutlineVariant
import com.cmfwatch.companion.ui.theme.CmfPrimary
import com.cmfwatch.companion.ui.theme.CmfPrimaryFixed
import com.cmfwatch.companion.ui.theme.CmfSurfaceContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceLow
import com.cmfwatch.companion.ui.theme.CmfTertiary
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily
import java.time.Duration
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DetailTileShape = RoundedCornerShape(16.dp)

@Composable
fun WorkoutDetailScreen(
    workout: SavedWorkout,
    summary: DashboardSummary,
    backLabel: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val is24h = DateFormat.is24HourFormat(context)
    val zone = remember { ZoneId.systemDefault() }

    val sport = remember(workout.sportCode, workout.type) {
        if (workout.sportCode >= 0) CmfSport.fromId(workout.sportCode)
        else CmfSport.fromName(workout.type)
    }
    val tracksDistance = if (sport != CmfSport.UNKNOWN) sport.tracksDistance else workout.distanceKm >= 0.05f
    val resolvedHr = remember(workout, summary.hrSamplesAll) {
        WorkoutAnalytics.resolveHr(workout, summary.hrSamplesAll)
    }
    val physiology = remember(workout, summary.hrSamplesAll, summary.restingHeartRate) {
        WorkoutAnalytics.analyzePhysiology(workout, summary.hrSamplesAll, summary.restingHeartRate)
    }
    val gpsTrack = remember(workout, summary.gpsPointsAll) {
        WorkoutAnalytics.gpsForWorkout(workout, summary.gpsPointsAll)
    }

    val durSec = remember(workout) {
        if (workout.durationSeconds > 0) workout.durationSeconds.toLong() else workout.durationMinutes * 60L
    }
    val endTime = remember(workout, durSec) { workout.startTime.plusSeconds(durSec) }
    val timeFmt = remember(is24h) {
        DateTimeFormatter.ofPattern(if (is24h) "HH:mm" else "h:mm a", Locale.getDefault())
    }
    val dateFmt = remember { DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()) }
    val startLocal = remember(workout, zone) { workout.startTime.atZone(zone) }
    val endLocal = remember(endTime, zone) { endTime.atZone(zone) }
    val dateTimeHeader = "${startLocal.format(dateFmt)} · ${startLocal.format(timeFmt)} – ${endLocal.format(timeFmt)}"

    val durationPair = remember(workout) { formatDurationDisplay(workout) }
    val durationValue = if (durationPair.second.isNotBlank()) "${durationPair.first} ${durationPair.second}" else durationPair.first

    CmfDetailScaffold(
        title = workout.type.ifBlank { "Workout" },
        eyebrow = if (sport != CmfSport.UNKNOWN) sport.category.displayName else "Workout Session",
        backLabel = backLabel,
        onBack = onBack,
        modifier = modifier,
        headerTrailing = {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(CmfSurfaceContainer)
                    .clickable {
                        ReportPdfExporter.shareWorkoutPdf(context, workout, summary)
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Share,
                    contentDescription = "Share workout",
                    tint = CmfOnSurface,
                    modifier = Modifier.size(18.dp)
                )
            }
        },
        titleTrailing = {
            Box(
                modifier = Modifier
                    .padding(bottom = 6.dp)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(CmfPrimaryFixed.copy(alpha = 0.4f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = sportIconFor(workout.type),
                    contentDescription = null,
                    tint = CmfPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    ) {
        // Overview metrics card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .cmfCard()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = dateTimeHeader,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        color = CmfOnSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (workout.hasGps) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(CmfTertiary.copy(alpha = 0.14f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "GPS",
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                color = CmfTertiary
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DetailMetricTile(
                        icon = Icons.Outlined.Schedule,
                        tint = CmfPrimary,
                        label = "Duration",
                        value = durationValue,
                        modifier = Modifier.weight(1f)
                    )
                    DetailMetricTile(
                        icon = Icons.Outlined.LocalFireDepartment,
                        tint = Color(0xFFFF6D00),
                        label = "Calories",
                        value = "${workout.caloriesKcal} kcal",
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DetailMetricTile(
                        icon = Icons.Filled.Favorite,
                        tint = CmfError,
                        label = "Avg Heart Rate",
                        value = resolvedHr.avgHr?.let { "$it bpm" } ?: "--",
                        modifier = Modifier.weight(1f)
                    )
                    DetailMetricTile(
                        icon = Icons.Filled.Favorite,
                        tint = CmfError.copy(alpha = 0.8f),
                        label = "Max Heart Rate",
                        value = resolvedHr.maxHr?.let { "$it bpm" } ?: "--",
                        modifier = Modifier.weight(1f)
                    )
                }

                if (tracksDistance) {
                    val pace = formatPace(workout)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DetailMetricTile(
                            icon = Icons.Outlined.Straighten,
                            tint = CmfPrimary,
                            label = "Distance",
                            value = if (workout.distanceKm > 0f) {
                                "${String.format(Locale.US, "%.2f", workout.distanceKm)} km"
                            } else "--",
                            modifier = Modifier.weight(1f)
                        )
                        DetailMetricTile(
                            icon = Icons.Outlined.Speed,
                            tint = CmfTertiary,
                            label = "Avg Pace",
                            value = if (pace != "--") "$pace /km" else "--",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // Heart rate zones + timeline chart
        item {
            HrZonesCard(
                durSec = durSec.toInt().coerceAtLeast(1),
                physiology = physiology,
                restingHr = summary.restingHeartRate
            )
        }

        // Training Load, Recovery Time, Active Score
        item {
            TrainingEffectCard(physiology = physiology)
        }

        // Watch GPS route path when 0xFFFF/0xA05A track coordinates exist (or note when GPS flagged)
        if (gpsTrack.size >= 2 || workout.hasGps) {
            item {
                GpsRouteCard(points = gpsTrack, hasGpsFlag = workout.hasGps)
            }
        }
    }
}

@Composable
private fun GpsRouteCard(
    points: List<WorkoutGpsPoint>,
    hasGpsFlag: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Outlined.LocationOn, contentDescription = null, tint = CmfPrimary, modifier = Modifier.size(16.dp))
                Text(
                    text = "GPS ROUTE",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    letterSpacing = 0.66.sp,
                    color = CmfOnSurfaceVariant
                )
            }
            if (points.size >= 2) {
                Text(
                    text = "${points.size} track points",
                    fontFamily = InterFontFamily,
                    fontSize = 11.sp,
                    color = CmfOnSurfaceVariant
                )
            }
        }

        if (points.size >= 2) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
                    .clip(DetailTileShape)
                    .background(CmfSurfaceLow)
                    .padding(16.dp)
            ) {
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
                val scale = minOf(size.width / spanX.toFloat(), size.height / spanY.toFloat())
                val offsetX = (size.width - spanX.toFloat() * scale) / 2f
                val offsetY = (size.height - spanY.toFloat() * scale) / 2f

                val coords = points.indices.map { idx ->
                    val px = offsetX + ((xs[idx] - minX).toFloat() * scale)
                    val py = size.height - (offsetY + ((ys[idx] - minY).toFloat() * scale))
                    Offset(px, py)
                }
                val path = Path().apply {
                    moveTo(coords.first().x, coords.first().y)
                    for (i in 1 until coords.size) lineTo(coords[i].x, coords[i].y)
                }
                drawPath(
                    path = path,
                    color = CmfPrimary,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                drawCircle(Color(0xFF2E7D32), radius = 5.dp.toPx(), center = coords.first())
                drawCircle(CmfError, radius = 5.dp.toPx(), center = coords.last())
            }
            val start = points.first()
            val end = points.last()
            Text(
                text = "Start %.4f, %.4f → End %.4f, %.4f".format(
                    Locale.US, start.latitude, start.longitude, end.latitude, end.longitude
                ),
                fontFamily = InterFontFamily,
                fontSize = 11.sp,
                color = CmfOnSurfaceVariant
            )
        } else if (hasGpsFlag) {
            Text(
                text = "GPS flagged by Watch Pro 2; route coordinates (0xFFFF/0xA05A) didn't arrive for this session.",
                fontFamily = InterFontFamily,
                fontSize = 12.sp,
                color = CmfOnSurfaceVariant,
                lineHeight = 16.sp
            )
        }
    }
}

@Composable
private fun DetailMetricTile(
    icon: ImageVector,
    tint: Color,
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(DetailTileShape)
            .background(CmfSurfaceLow)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(15.dp))
            Text(
                text = label,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                color = CmfOnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Text(
            text = value,
            fontFamily = HeadlineFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
            color = CmfOnSurface
        )
    }
}

@Composable
private fun HrZonesCard(
    durSec: Int,
    physiology: WorkoutPhysiology?,
    restingHr: Int?
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "HEART RATE ZONES",
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                letterSpacing = 0.66.sp,
                color = CmfOnSurfaceVariant
            )
            if (physiology != null && physiology.samplesInWorkout.isNotEmpty()) {
                Text(
                    text = "${physiology.samplesInWorkout.size} HR readings",
                    fontFamily = InterFontFamily,
                    fontSize = 11.sp,
                    color = CmfOnSurfaceVariant
                )
            }
        }

        if (physiology != null && physiology.samplesInWorkout.size >= 2) {
            WorkoutHrTraceChart(samples = physiology.samplesInWorkout)
        }

        val totalTracked = physiology?.zoneSeconds?.values?.filterNotNull()?.sum()?.coerceAtLeast(durSec) ?: durSec

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            HrZone.entries.forEach { zone ->
                val sec = physiology?.zoneSeconds?.get(zone)
                val fraction = if (sec != null && totalTracked > 0) {
                    (sec.toFloat() / totalTracked.toFloat()).coerceIn(0f, 1f)
                } else 0f
                val color = zoneColor(zone)

                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(color)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = zone.label,
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp,
                                color = CmfOnSurface
                            )
                        }
                        Text(
                            text = sec?.let { WorkoutAnalytics.formatZoneDuration(it) } ?: "--:--",
                            fontFamily = HeadlineFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = if (sec != null && sec > 0) CmfOnSurface else CmfOnSurfaceVariant
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50))
                            .background(CmfSurfaceContainer)
                    ) {
                        if (fraction > 0f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction.coerceAtLeast(0.02f))
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(50))
                                    .background(color)
                            )
                        }
                    }
                }
            }
        }

        val note = when {
            physiology == null ->
                "No continuous HR samples were recorded during this workout window, so HR zones cannot be computed."
            physiology.warmupFromWatch && physiology.samplesInWorkout.isEmpty() ->
                "Warmup read directly from Watch Pro 2 0x0057 summary; other zones require continuous workout HR readings."
            physiology.warmupFromWatch -> {
                val restLabel = restingHr?.let { " · Resting HR ${it} bpm" } ?: ""
                "Warmup from Watch Pro 2 summary; other zones computed from ${physiology.samplesInWorkout.size} HR readings$restLabel."
            }
            else -> {
                val restLabel = restingHr?.let { " · Resting HR ${it} bpm" } ?: ""
                "Computed on-device from ${physiology.samplesInWorkout.size} watch HR samples$restLabel."
            }
        }
        Text(
            text = note,
            fontFamily = InterFontFamily,
            fontSize = 11.sp,
            color = CmfOnSurfaceVariant,
            lineHeight = 15.sp
        )
    }
}

@Composable
private fun WorkoutHrTraceChart(samples: List<HeartRateSample>) {
    val minBpm = remember(samples) { (samples.minOf { it.bpm } - 5).coerceAtLeast(30) }
    val maxBpm = remember(samples) { (samples.maxOf { it.bpm } + 5).coerceAtLeast(minBpm + 15) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(DetailTileShape)
            .background(CmfSurfaceLow)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = "Heart Rate Curve",
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = CmfOnSurface
            )
            Text(
                text = "${samples.minOf { it.bpm }}–${samples.maxOf { it.bpm }} bpm",
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                color = CmfError
            )
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(86.dp)
        ) {
            val w = size.width
            val h = size.height
            val startEpoch = samples.first().timestamp.epochSecond.toFloat()
            val spanSec = Duration.between(samples.first().timestamp, samples.last().timestamp)
                .seconds.coerceAtLeast(1L).toFloat()
            val bpmSpan = (maxBpm - minBpm).toFloat().coerceAtLeast(1f)

            drawLine(
                color = CmfOutlineVariant.copy(alpha = 0.5f),
                start = Offset(0f, h * 0.5f),
                end = Offset(w, h * 0.5f),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
            )

            val points = samples.map { s ->
                val x = ((s.timestamp.epochSecond.toFloat() - startEpoch) / spanSec).coerceIn(0f, 1f) * w
                val y = h - ((s.bpm - minBpm) / bpmSpan).coerceIn(0f, 1f) * (h - 8.dp.toPx()) - 4.dp.toPx()
                Offset(x, y)
            }
            if (points.size >= 2) {
                val strokePath = Path().apply {
                    moveTo(points.first().x, points.first().y)
                    for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
                }
                val fillPath = Path().apply {
                    addPath(strokePath)
                    lineTo(points.last().x, h)
                    lineTo(points.first().x, h)
                    close()
                }
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        listOf(CmfError.copy(alpha = 0.24f), Color.Transparent)
                    )
                )
                drawPath(
                    path = strokePath,
                    color = CmfError,
                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }
    }
}

@Composable
private fun TrainingEffectCard(physiology: WorkoutPhysiology?) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Outlined.Bolt, contentDescription = null, tint = CmfPrimary, modifier = Modifier.size(16.dp))
            Text(
                text = "TRAINING IMPACT",
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                letterSpacing = 0.66.sp,
                color = CmfOnSurfaceVariant
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ImpactStatBox(
                label = "Training Load",
                value = physiology?.trainingLoad?.toString() ?: "--",
                modifier = Modifier.weight(1f)
            )
            ImpactStatBox(
                label = "Recovery Time",
                value = physiology?.recoveryHours?.let { String.format(Locale.US, "%.1f hr", it) } ?: "--",
                modifier = Modifier.weight(1f)
            )
            ImpactStatBox(
                label = "Active Score",
                value = physiology?.activeScore?.let { "+$it" } ?: "--",
                highlight = (physiology?.activeScore ?: 0) > 0,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ImpactStatBox(
    label: String,
    value: String,
    highlight: Boolean = false,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(DetailTileShape)
            .background(CmfSurfaceLow)
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            color = CmfOnSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            fontFamily = HeadlineFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
            color = if (highlight) CmfPrimary else CmfOnSurface
        )
    }
}

private fun zoneColor(zone: HrZone): Color = when (zone) {
    HrZone.LIMIT -> Color(0xFFD93025)
    HrZone.ANAEROBIC -> Color(0xFFF57C00)
    HrZone.AEROBIC -> Color(0xFFF9A825)
    HrZone.FAT_BURNING -> Color(0xFF43A047)
    HrZone.WARMUP -> Color(0xFF00897B)
}

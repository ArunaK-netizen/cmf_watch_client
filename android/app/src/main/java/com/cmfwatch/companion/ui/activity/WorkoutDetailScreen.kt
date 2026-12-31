package com.cmfwatch.companion.ui.activity

import android.text.format.DateFormat
import androidx.compose.runtime.collectAsState
import com.cmfwatch.companion.features.AppUnits
import com.cmfwatch.companion.features.WatchSettingsStore
import com.cmfwatch.companion.ui.export.WorkoutFileExporter
import com.cmfwatch.companion.ui.export.WorkoutShareImageRenderer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.cmfwatch.companion.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.cmfwatch.companion.domain.algorithms.WorkoutAnalytics
import com.cmfwatch.companion.domain.algorithms.HrZone
import com.cmfwatch.companion.domain.algorithms.WorkoutPhysiology
import com.cmfwatch.companion.domain.models.CmfSport
import com.cmfwatch.companion.domain.models.DashboardSummary
import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.domain.models.WorkoutGpsPoint
import com.cmfwatch.companion.features.AppTimeFormat
import com.cmfwatch.companion.storage.SavedWorkout
import com.cmfwatch.companion.ui.components.CmfDetailScaffold
import com.cmfwatch.companion.ui.components.CmfPillShape
import com.cmfwatch.companion.ui.components.cmfCard
import com.cmfwatch.companion.ui.theme.CmfError
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfOutlineVariant
import com.cmfwatch.companion.ui.theme.CmfPrimary
import com.cmfwatch.companion.ui.theme.CmfPrimaryFixed
import com.cmfwatch.companion.ui.theme.CmfSecondary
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
    val is24h = AppTimeFormat.is24Hour(context)
    val zone = remember { ZoneId.systemDefault() }

    val sport = remember(workout.sportCode, workout.type) {
        if (workout.sportCode >= 0) CmfSport.fromId(workout.sportCode)
        else CmfSport.fromName(workout.type)
    }
    val tracksDistance = if (sport != CmfSport.UNKNOWN) sport.tracksDistance else workout.distanceKm >= 0.05f
    val hrSamples = remember(workout, summary.hrSamplesAll) {
        WorkoutAnalytics.samplesForWorkout(workout, summary.hrSamplesAll)
    }
    val resolvedHr = remember(workout, summary.hrSamplesAll) {
        WorkoutAnalytics.resolveHr(workout, summary.hrSamplesAll)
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
    val averageSpeedKmh = remember(workout.watchAvgSpeedKmh, workout.distanceKm, durSec) {
        workout.watchAvgSpeedKmh?.takeIf { it > 0f }?.toDouble()
            ?: if (workout.distanceKm > 0f && durSec > 0L) workout.distanceKm * 3600.0 / durSec else null
    }
    val averagePaceSecPerKm = remember(workout.avgPaceSec, workout.watchAvgSpeedKmh, workout.distanceKm, durSec) {
        workout.avgPaceSec.takeIf { it > 0 }?.toDouble()
            ?: workout.watchAvgSpeedKmh?.takeIf { it > 0f }?.let { (3600.0 / it) }
            ?: if (workout.distanceKm > 0f && durSec > 0L) durSec.toDouble() / workout.distanceKm.toDouble() else null
    }
    val fastestGpsPaceSecPerKm = remember(gpsTrack) { fastestGpsPaceSecPerKm(gpsTrack) }
    val dailyActiveScore = remember(summary.watchVitalityDays, startLocal) {
        summary.watchVitalityDays.firstOrNull { it.date == startLocal.toLocalDate() }?.totalScore
    }
    val physiology = remember(workout, hrSamples) {
        WorkoutAnalytics.analyzePhysiology(workout, hrSamples)
    }
    val distMetric = WatchSettingsStore.getInstance(context).settings.collectAsState().value.effectiveDistanceMetric()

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
                        WorkoutShareImageRenderer.shareWorkoutImage(context, workout, summary)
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

                Text(
                    text = "DURATION",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    letterSpacing = 0.6.sp,
                    color = CmfOnSurfaceVariant
                )
                Text(
                    text = durationValue,
                    fontFamily = HeadlineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 38.sp,
                    color = CmfOnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DetailMetricTile(
                        icon = Icons.Outlined.LocalFireDepartment,
                        tint = Color(0xFFFF6D00),
                        label = stringResource(R.string.workout_calories),
                        value = workout.caloriesKcal.takeIf { it > 0 }?.let { "$it kcal" } ?: "--",
                        modifier = Modifier.weight(1f)
                    )
                    DetailMetricTile(
                        icon = Icons.Filled.Favorite,
                        tint = CmfError,
                        label = stringResource(R.string.workout_avg_hr),
                        value = resolvedHr.avgHr?.let { "$it bpm" } ?: "--",
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DetailMetricTile(
                        icon = Icons.Filled.Favorite,
                        tint = CmfError.copy(alpha = 0.8f),
                        label = stringResource(R.string.workout_max_hr),
                        value = resolvedHr.maxHr?.let { "$it bpm" } ?: "--",
                        modifier = if (tracksDistance) Modifier.weight(1f) else Modifier.fillMaxWidth()
                    )
                    if (tracksDistance) {
                        DetailMetricTile(
                            icon = Icons.Outlined.Straighten,
                            tint = CmfPrimary,
                            label = stringResource(R.string.workout_distance_label),
                            value = if (workout.distanceKm > 0f) {
                                AppUnits.formatDistance(workout.distanceKm, distMetric)
                            } else "--",
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Text(
                    "Heart-rate summary fields are watch-reported; missing values are calculated only from recorded watch readings.",
                    fontFamily = InterFontFamily,
                    fontSize = 11.sp,
                    color = CmfOnSurfaceVariant
                )
                if (tracksDistance) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DetailMetricTile(
                            icon = Icons.Outlined.Straighten,
                            tint = CmfPrimary,
                            label = stringResource(R.string.workout_avg_speed),
                            value = averageSpeedKmh?.let { AppUnits.formatSpeed(it, distMetric) } ?: "--",
                            modifier = Modifier.weight(1f)
                        )
                        DetailMetricTile(
                            icon = Icons.Outlined.Straighten,
                            tint = CmfPrimary,
                            label = stringResource(R.string.workout_avg_pace),
                            value = averagePaceSecPerKm?.let { AppUnits.formatPace(it, distMetric) } ?: "--",
                            modifier = Modifier.weight(1f)
                        )
                        if (sport.isGpsEnabled || fastestGpsPaceSecPerKm != null) {
                            DetailMetricTile(
                                icon = Icons.Outlined.Straighten,
                                tint = CmfPrimary,
                                label = stringResource(R.string.workout_max_pace),
                                value = fastestGpsPaceSecPerKm?.let { AppUnits.formatPace(it, distMetric) } ?: "--",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Text(
                        if (sport.isGpsEnabled || fastestGpsPaceSecPerKm != null) {
                            if (workout.watchAvgSpeedKmh != null || workout.avgPaceSec > 0) {
                                "Average speed and pace come from watch summary telemetry when present; max pace is calculated from recorded GPS points."
                            } else {
                                "Average pace and speed use watch-reported distance and duration; max pace is calculated from recorded GPS points."
                            }
                        } else {
                            "Average speed and pace come from watch summary telemetry or recorded distance and duration."
                        },
                        fontFamily = InterFontFamily,
                        fontSize = 11.sp,
                        color = CmfOnSurfaceVariant
                    )
                }
            }
        }

        item {
            WorkoutHeartRateCard(
                samples = hrSamples
            )
        }

        if (physiology != null) {
            item {
                WorkoutZoneCard(physiology = physiology)
            }
        }

        item {
            WatchWorkoutDataCard(workout = workout, dailyActiveScore = dailyActiveScore)
        }

        // Watch GPS route path when 0xFFFF/0xA05A track coordinates exist (or note when GPS flagged)
        if (gpsTrack.size >= 2 || workout.hasGps) {
            item {
                GpsRouteCard(points = gpsTrack, hasGpsFlag = workout.hasGps)
            }
        }

        item {
            WorkoutExportCard(
                hasGps = gpsTrack.size >= 2,
                onShareImage = { WorkoutShareImageRenderer.shareWorkoutImage(context, workout, summary) },
                onExportGpx = { WorkoutFileExporter.shareGpx(context, workout, summary) },
                onExportTcx = { WorkoutFileExporter.shareTcx(context, workout, summary) }
            )
        }
    }
}

@Composable
private fun WorkoutExportCard(
    hasGps: Boolean,
    onShareImage: () -> Unit,
    onExportGpx: () -> Unit,
    onExportTcx: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard()
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = stringResource(R.string.export_workout_card_title),
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            letterSpacing = 0.6.sp,
            color = CmfOnSurfaceVariant
        )
        Text(
            text = stringResource(R.string.export_workout_card_sub),
            fontFamily = InterFontFamily,
            fontSize = 12.sp,
            color = CmfOnSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ExportActionPill(
                label = stringResource(R.string.export_btn_gpx),
                enabled = hasGps,
                highlighted = hasGps,
                onClick = onExportGpx,
                modifier = Modifier.weight(1f)
            )
            ExportActionPill(
                label = stringResource(R.string.export_btn_tcx),
                enabled = true,
                highlighted = !hasGps,
                onClick = onExportTcx,
                modifier = Modifier.weight(1f)
            )
            ExportActionPill(
                label = stringResource(R.string.export_btn_card),
                enabled = true,
                highlighted = false,
                onClick = onShareImage,
                modifier = Modifier.weight(1f)
            )
        }
        if (!hasGps) {
            Text(
                text = stringResource(R.string.export_gpx_requires_gps_hint),
                fontFamily = InterFontFamily,
                fontSize = 11.sp,
                color = CmfOnSurfaceVariant
            )
        }
    }
}

@Composable
private fun ExportActionPill(
    label: String,
    enabled: Boolean,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(CmfPillShape)
            .background(
                when {
                    !enabled -> CmfSurfaceLow.copy(alpha = 0.6f)
                    highlighted -> CmfPrimary
                    else -> CmfSurfaceContainer
                }
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 11.dp, horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = when {
                !enabled -> CmfOnSurfaceVariant.copy(alpha = 0.45f)
                highlighted -> Color.White
                else -> CmfOnSurface
            }
        )
    }
}

private fun fastestGpsPaceSecPerKm(points: List<WorkoutGpsPoint>): Double? {
    return points.zipWithNext().mapNotNull { (start, end) ->
        val seconds = Duration.between(start.timestamp, end.timestamp).seconds
        if (seconds !in 2..120) return@mapNotNull null
        val distanceMeters = distanceBetweenMeters(
            start.latitude,
            start.longitude,
            end.latitude,
            end.longitude
        )
        if (distanceMeters < 3.0) return@mapNotNull null
        val speedMetersPerSecond = distanceMeters / seconds
        if (speedMetersPerSecond > 40.0) return@mapNotNull null
        1000.0 / speedMetersPerSecond
    }.minOrNull()
}

private fun distanceBetweenMeters(
    latitude1: Double,
    longitude1: Double,
    latitude2: Double,
    longitude2: Double
): Double {
    val earthRadiusMeters = 6_371_000.0
    val latDelta = Math.toRadians(latitude2 - latitude1)
    val lonDelta = Math.toRadians(longitude2 - longitude1)
    val a = kotlin.math.sin(latDelta / 2).let { it * it } +
        kotlin.math.cos(Math.toRadians(latitude1)) *
        kotlin.math.cos(Math.toRadians(latitude2)) *
        kotlin.math.sin(lonDelta / 2).let { it * it }
    return earthRadiusMeters * 2 * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt(1 - a))
}

@Composable
private fun GpsRouteCard(
    points: List<WorkoutGpsPoint>,
    hasGpsFlag: Boolean
) {
    val context = LocalContext.current
    var zoomDelta by remember(points) { mutableIntStateOf(0) }
    var expanded by remember { mutableStateOf(false) }

    var mapRender by remember(points, zoomDelta) { mutableStateOf<StreetMapRenderResult?>(null) }
    LaunchedEffect(points, zoomDelta) {
        if (points.size >= 2) {
            mapRender = withContext(Dispatchers.IO) {
                StreetMapRenderer.renderStreetMapBitmap(
                    context = context,
                    points = points,
                    widthPx = 960,
                    heightPx = 560,
                    zoomDelta = zoomDelta
                )
            }
        }
    }

    if (expanded && points.size >= 2) {
        var fullRender by remember(points, zoomDelta) { mutableStateOf(mapRender) }
        LaunchedEffect(points, zoomDelta) {
            fullRender = withContext(Dispatchers.IO) {
                StreetMapRenderer.renderStreetMapBitmap(
                    context = context,
                    points = points,
                    widthPx = 1280,
                    heightPx = 1280,
                    zoomDelta = zoomDelta
                )
            }
        }
        Dialog(
            onDismissRequest = { expanded = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.92f))
                    .padding(16.dp)
            ) {
                fullRender?.let { rendered ->
                    Image(
                        bitmap = rendered.bitmap.asImageBitmap(),
                        contentDescription = "Full street route map",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(20.dp))
                    )
                } ?: Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = CmfPrimary)
                }
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MapControlPill(Icons.Outlined.Remove, "Zoom out", enabled = zoomDelta > -3) { zoomDelta-- }
                    MapControlPill(Icons.Outlined.Add, "Zoom in", enabled = zoomDelta < 3) { zoomDelta++ }
                    MapControlPill(Icons.Outlined.Close, "Close") { expanded = false }
                }
            }
        }
    }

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
                    text = "STREET ROUTE MAP",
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
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(224.dp)
                    .clip(DetailTileShape)
                    .background(CmfSurfaceLow)
                    .clickable { expanded = true }
            ) {
                val rendered = mapRender
                if (rendered != null) {
                    Image(
                        bitmap = rendered.bitmap.asImageBitmap(),
                        contentDescription = "Workout street map route",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            color = CmfPrimary,
                            modifier = Modifier.size(28.dp),
                            strokeWidth = 2.5.dp
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MapControlPill(Icons.Outlined.Remove, "Zoom out", enabled = zoomDelta > -3) { zoomDelta-- }
                    MapControlPill(Icons.Outlined.Add, "Zoom in", enabled = zoomDelta < 3) { zoomDelta++ }
                    MapControlPill(Icons.Outlined.OpenInFull, "Expand street map") { expanded = true }
                }
            }
            val start = points.first()
            val end = points.last()
            Text(
                text = "Start %.4f, %.4f → End %.4f, %.4f  ·  Tap map to expand".format(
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
private fun MapControlPill(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = if (enabled) 0.9f else 0.45f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color(0xFF1F242B).copy(alpha = if (enabled) 1f else 0.4f),
            modifier = Modifier.size(16.dp)
        )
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
private fun WorkoutHeartRateCard(
    samples: List<HeartRateSample>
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
                text = "WATCH HEART-RATE READINGS",
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                letterSpacing = 0.66.sp,
                color = CmfOnSurfaceVariant
            )
            if (samples.isNotEmpty()) {
                Text(
                    text = "${samples.size} readings",
                    fontFamily = InterFontFamily,
                    fontSize = 11.sp,
                    color = CmfOnSurfaceVariant
                )
            }
        }

        if (samples.size >= 2) WorkoutHrTraceChart(samples = samples)
        if (samples.isEmpty()) {
            Text(
                text = "No continuous heart-rate readings were received from the watch for this session.",
                fontFamily = InterFontFamily,
                fontSize = 12.sp,
                color = CmfOnSurfaceVariant
            )
        }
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
                text = "Watch data",
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                color = CmfError
            )
        }
        val gridLineColor = CmfOutlineVariant.copy(alpha = 0.5f)
        val lineErrorColor = CmfError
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
                color = gridLineColor,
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
                        listOf(lineErrorColor.copy(alpha = 0.24f), Color.Transparent)
                    )
                )
                drawPath(
                    path = strokePath,
                    color = lineErrorColor,
                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }
    }
}

@Composable
private fun WorkoutZoneCard(physiology: WorkoutPhysiology) {
    Column(
        modifier = Modifier.fillMaxWidth().cmfCard().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            "HEART-RATE ZONES",
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            letterSpacing = 0.66.sp,
            color = CmfOnSurfaceVariant
        )
        Text(
            if (physiology.zonesFromWatch) {
                "Heart-rate zone durations reported directly by your watch."
            } else {
                "Zone times are calculated from recorded watch heart-rate readings; Warmup uses the watch summary when available."
            },
            fontFamily = InterFontFamily,
            fontSize = 11.sp,
            color = CmfOnSurfaceVariant
        )
        HrZone.entries.forEach { zone ->
            val seconds = physiology.zoneSeconds[zone] ?: return@forEach
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(zone.label, fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurface)
                Text(
                    WorkoutAnalytics.formatZoneDuration(seconds),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = CmfOnSurface
                )
            }
        }
    }
}

@Composable
private fun WatchWorkoutDataCard(workout: SavedWorkout, dailyActiveScore: Int?) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Outlined.FitnessCenter, contentDescription = null, tint = CmfPrimary, modifier = Modifier.size(16.dp))
            Text(
                text = "WATCH-REPORTED WORKOUT DATA",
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
            DetailMetricTile(
                icon = Icons.Outlined.FitnessCenter,
                tint = CmfPrimary,
                label = stringResource(R.string.workout_training_load),
                value = workout.watchTrainingLoad?.toString() ?: "--",
                modifier = Modifier.weight(1f)
            )
            DetailMetricTile(
                icon = Icons.Outlined.Watch,
                tint = CmfTertiary,
                label = stringResource(R.string.workout_warmup),
                value = workout.watchWarmupMinutes?.let { "$it min" } ?: "--",
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            DetailMetricTile(
                icon = Icons.Outlined.FitnessCenter,
                tint = CmfPrimary,
                label = stringResource(R.string.workout_daily_active_score),
                value = dailyActiveScore?.toString() ?: "--",
                modifier = Modifier.weight(1f)
            )
            DetailMetricTile(
                icon = Icons.Outlined.Watch,
                tint = CmfTertiary,
                label = stringResource(R.string.workout_recovery_time),
                value = workout.watchRecoveryMinutes?.let { String.format(Locale.US, "%.1f h", it / 60.0) }
                    ?: "Not reported",
                modifier = Modifier.weight(1f)
            )
        }
        if (workout.watchAerobicEffect != null || workout.watchAnaerobicEffect != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DetailMetricTile(
                    icon = Icons.Outlined.FitnessCenter,
                    tint = CmfPrimary,
                    label = stringResource(R.string.workout_aerobic_te),
                    value = workout.watchAerobicEffect?.let { String.format(Locale.US, "%.1f", it) } ?: "--",
                    modifier = Modifier.weight(1f)
                )
                DetailMetricTile(
                    icon = Icons.Outlined.FitnessCenter,
                    tint = CmfTertiary,
                    label = stringResource(R.string.workout_anaerobic_te),
                    value = workout.watchAnaerobicEffect?.let { String.format(Locale.US, "%.1f", it) } ?: "--",
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Text(
            "Active Score reflects the watch's daily Vitality reading for the workout date; Recovery time, Aerobic/Anaerobic TE, and Training Load come from the watch workout summary when present.",
            fontFamily = InterFontFamily,
            fontSize = 11.sp,
            color = CmfOnSurfaceVariant
        )
    }
}

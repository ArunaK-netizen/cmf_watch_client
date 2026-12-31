package com.cmfwatch.companion.ui.activity

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeDown
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.features.MediaBridge
import com.cmfwatch.companion.features.WatchNotificationListener
import com.cmfwatch.companion.ui.components.CmfDetailHeader
import com.cmfwatch.companion.ui.components.CmfStatusPill
import com.cmfwatch.companion.ui.components.cmfCard
import com.cmfwatch.companion.ui.theme.CmfBackground
import com.cmfwatch.companion.ui.theme.CmfError
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfPrimary
import com.cmfwatch.companion.ui.theme.CmfPrimaryContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceLow
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily
import java.time.Duration
import java.time.Instant

/**
 * Live view of a workout running on the watch, with phone-linked start/pause/resume/stop control.
 */
@Composable
fun ActiveWorkoutScreen(
    workoutType: String,
    bpm: Int?,
    durationSec: Int,
    workoutHr: List<HeartRateSample>,
    caloriesKcal: Int? = null,
    distanceMeters: Int? = null,
    steps: Int? = null,
    isPaused: Boolean = false,
    canControlWatch: Boolean = false,
    onPauseToggle: () -> Unit = {},
    onStopWorkout: () -> Unit = {},
    onMinimize: () -> Unit,
    modifier: Modifier = Modifier
) {
    val newest = workoutHr.maxByOrNull { it.timestamp }
    val ageSec = newest?.let { Duration.between(it.timestamp, Instant.now()).seconds }
    val avg = workoutHr.takeIf { it.isNotEmpty() }?.map { it.bpm }?.average()?.toInt()
    val max = workoutHr.maxOfOrNull { it.bpm }
    val shownBpm = bpm ?: newest?.bpm
    val (zone, zoneColor) = hrZone(shownBpm)

    Column(modifier.fillMaxSize().background(CmfBackground)) {
        CmfDetailHeader(
            backLabel = "Workouts",
            onBack = onMinimize,
            trailing = {
                CmfStatusPill(
                    text = if (isPaused) "PAUSED" else "LIVE",
                    container = if (isPaused) CmfSurfaceLow else CmfPrimaryContainer.copy(alpha = 0.16f),
                    content = if (isPaused) CmfOnSurfaceVariant else CmfPrimary
                )
            }
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("LIVE SESSION", fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = 0.66.sp, color = CmfOnSurfaceVariant)
                Text(workoutType, fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 26.sp, color = CmfOnSurface)
            }
        }

        Column(Modifier.fillMaxWidth().cmfCard().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (isPaused) "PAUSED" else "ELAPSED", fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = CmfOnSurfaceVariant)
            Text(
                text = if (durationSec >= 0) formatClock(durationSec) else "--:--",
                fontFamily = HeadlineFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 56.sp,
                color = CmfOnSurface
            )
            if (caloriesKcal != null || (distanceMeters ?: 0) > 0 || (steps ?: 0) > 0) {
                Spacer(Modifier.height(14.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    caloriesKcal?.let {
                        MiniStat(Modifier.weight(1f), "Calories", "$it kcal")
                    }
                    if ((distanceMeters ?: 0) > 0) {
                        val distMetric = com.cmfwatch.companion.features.WatchSettingsStore
                            .getInstance(androidx.compose.ui.platform.LocalContext.current)
                            .settings.collectAsState().value.effectiveDistanceMetric()
                        val (distVal, distUnit) = com.cmfwatch.companion.features.AppUnits
                            .formatShortDistanceMeters(distanceMeters!!, distMetric)
                        MiniStat(Modifier.weight(1f), "Distance", "$distVal $distUnit")
                    } else if ((steps ?: 0) > 0) {
                        MiniStat(Modifier.weight(1f), "Steps", steps.toString())
                    }
                }
            }
        }

        // Keep the controls close to the live timer so they stay easy to reach while exercising.
        if (canControlWatch) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(if (isPaused) CmfPrimaryContainer else CmfSurfaceLow)
                        .clickable(onClick = onPauseToggle)
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isPaused) "Resume" else "Pause",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = if (isPaused) Color.White else CmfOnSurface
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(CmfError.copy(alpha = 0.14f))
                        .clickable(onClick = onStopWorkout)
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Finish Workout",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = CmfError
                    )
                }
            }
        }

        Column(Modifier.fillMaxWidth().cmfCard().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Favorite, null, tint = CmfError, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("HEART RATE", fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = CmfOnSurfaceVariant)
                Spacer(Modifier.weight(1f))
                if (ageSec != null) {
                    Text(
                        text = if (ageSec < 60) "updated just now" else "updated ${ageSec / 60} min ago",
                        fontFamily = InterFontFamily,
                        fontSize = 11.sp,
                        color = CmfOnSurfaceVariant
                    )
                }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(shownBpm?.toString() ?: "--", fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 48.sp, color = CmfOnSurface)
                Spacer(Modifier.width(6.dp))
                Text("bpm", fontFamily = InterFontFamily, fontSize = 14.sp, color = CmfOnSurfaceVariant, modifier = Modifier.padding(bottom = 10.dp))
                Spacer(Modifier.weight(1f))
                Text(
                    zone,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = zoneColor,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(zoneColor.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
            HrSparkline(workoutHr)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniStat(Modifier.weight(1f), "Average", avg?.let { "$it bpm" } ?: "--")
                MiniStat(Modifier.weight(1f), "Max", max?.let { "$it bpm" } ?: "--")
            }
        }

        WorkoutMediaCard(compact = false)

        Row(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(CmfSurfaceLow).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.Watch, null, tint = CmfPrimaryContainer)
            Spacer(Modifier.width(12.dp))
            Text(
                if (canControlWatch) {
                    "Controls stay synced with your watch. Your workout is saved automatically here when finished."
                } else {
                    "Started on your watch — pause or end the session directly on the watch. Summary & GPS sync automatically afterwards."
                },
                fontFamily = InterFontFamily,
                fontSize = 13.sp,
                color = CmfOnSurfaceVariant
            )
        }
        }
    }
}

@Composable
internal fun WorkoutMediaCard(
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val media by MediaBridge.nowPlaying.collectAsState()

    DisposableEffect(owner) {
        MediaBridge.refreshUi(context)
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                MediaBridge.refreshUi(context)
                MediaBridge.pushCurrent(context)
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    val containerModifier = if (compact) {
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CmfSurfaceLow)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    } else {
        modifier
            .fillMaxWidth()
            .cmfCard()
            .padding(20.dp)
    }

    Column(containerModifier, verticalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Outlined.MusicNote,
                contentDescription = null,
                tint = if (media.isPlaying) CmfPrimaryContainer else CmfOnSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = when {
                    media.isPlaying -> "NOW PLAYING"
                    media.hasMedia -> "PAUSED MEDIA"
                    else -> "MEDIA CONTROLS"
                },
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                letterSpacing = 0.6.sp,
                color = if (media.isPlaying) CmfPrimary else CmfOnSurfaceVariant
            )
            Spacer(Modifier.weight(1f))
            if (!media.hasNotificationAccess) {
                Text(
                    text = "Enable access",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    color = CmfPrimary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(CmfPrimaryContainer.copy(alpha = 0.14f))
                        .clickable { openNotificationAccessSettings(context) }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            } else if (!compact && media.maxVolume > 0) {
                val pct = ((media.volume.toFloat() / media.maxVolume) * 100).toInt().coerceIn(0, 100)
                Text(
                    text = "Vol $pct%",
                    fontFamily = InterFontFamily,
                    fontSize = 11.sp,
                    color = CmfOnSurfaceVariant
                )
            }
        }

        if (!media.hasNotificationAccess) {
            Text(
                text = "Turn on Notification Access so playing music shows on your watch and here during workouts.",
                fontFamily = InterFontFamily,
                fontSize = 12.sp,
                color = CmfOnSurfaceVariant
            )
        } else {
            val title = media.track.ifBlank {
                if (media.isPlaying) "Playing audio" else "Nothing playing right now"
            }
            val subtitle = media.artist.ifBlank {
                if (media.track.isBlank()) "Start music on your phone to sync with the watch" else "Audio session active"
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontFamily = HeadlineFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (compact) 14.sp else 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = CmfOnSurface
                    )
                    Text(
                        text = subtitle,
                        fontFamily = InterFontFamily,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = CmfOnSurfaceVariant
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MediaIconButton(
                        icon = Icons.Outlined.SkipPrevious,
                        contentDescription = "Previous track",
                        onClick = { MediaBridge.skipPrevious(context) }
                    )
                    MediaIconButton(
                        icon = if (media.isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        contentDescription = if (media.isPlaying) "Pause" else "Play",
                        emphasized = true,
                        onClick = { MediaBridge.playPause(context) }
                    )
                    MediaIconButton(
                        icon = Icons.Outlined.SkipNext,
                        contentDescription = "Next track",
                        onClick = { MediaBridge.skipNext(context) }
                    )
                }
            }
            if (!compact) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MediaVolumeChip(
                        modifier = Modifier.weight(1f),
                        icon = Icons.AutoMirrored.Outlined.VolumeDown,
                        label = "Volume -",
                        onClick = { MediaBridge.adjustVolume(context, raise = false) }
                    )
                    MediaVolumeChip(
                        modifier = Modifier.weight(1f),
                        icon = Icons.AutoMirrored.Outlined.VolumeUp,
                        label = "Volume +",
                        onClick = { MediaBridge.adjustVolume(context, raise = true) }
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaIconButton(
    icon: ImageVector,
    contentDescription: String,
    emphasized: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(if (emphasized) 38.dp else 34.dp)
            .clip(CircleShape)
            .background(if (emphasized) CmfPrimaryContainer else CmfBackground)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (emphasized) Color.White else CmfOnSurface,
            modifier = Modifier.size(if (emphasized) 20.dp else 18.dp)
        )
    }
}

@Composable
private fun MediaVolumeChip(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(CmfSurfaceLow)
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = CmfOnSurface, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            color = CmfOnSurface
        )
    }
}

private fun openNotificationAccessSettings(context: android.content.Context) {
    val detailIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(
                Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                WatchNotificationListener.component(context).flattenToString()
            )
    } else {
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    }
    runCatching { context.startActivity(detailIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
}

@Composable
private fun HrSparkline(samples: List<HeartRateSample>) {
    val sorted = samples.sortedBy { it.timestamp }
    if (sorted.size < 2) {
        Text(
            "The chart fills in as your watch sends heart-rate readings.",
            fontFamily = InterFontFamily,
            fontSize = 12.sp,
            color = CmfOnSurfaceVariant
        )
        return
    }
    val start = sorted.first().timestamp.toEpochMilli()
    val span = (sorted.last().timestamp.toEpochMilli() - start).coerceAtLeast(1L).toFloat()
    val lo = sorted.minOf { it.bpm }
    val hi = sorted.maxOf { it.bpm }
    val range = (hi - lo).coerceAtLeast(10).toFloat()
    val lineColor = CmfError
    Canvas(Modifier.fillMaxWidth().height(90.dp)) {
        val path = Path()
        sorted.forEachIndexed { i, s ->
            val x = (s.timestamp.toEpochMilli() - start) / span * size.width
            val y = size.height - (s.bpm - lo) / range * size.height * 0.85f - size.height * 0.075f
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, lineColor, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
private fun MiniStat(modifier: Modifier, label: String, value: String) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(CmfSurfaceLow).padding(12.dp)) {
        Text(label.uppercase(), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.sp, color = CmfOnSurfaceVariant)
        Text(value, fontFamily = HeadlineFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = CmfOnSurface)
    }
}

private fun formatClock(totalSec: Int): String {
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

/** Generic zones based on a 190 bpm max; labelled as approximate since age isn't known. */
private fun hrZone(bpm: Int?): Pair<String, Color> = when {
    bpm == null -> "No reading" to Color(0xFF8E8E93)
    bpm < 114 -> "Easy" to Color(0xFF8E8E93)
    bpm < 133 -> "Fat burn" to Color(0xFF34C759)
    bpm < 152 -> "Aerobic" to Color(0xFFFF9500)
    bpm < 171 -> "Threshold" to Color(0xFFFF5722)
    else -> "Peak" to Color(0xFFFF3B30)
}

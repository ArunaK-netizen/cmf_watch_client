package com.cmfwatch.companion.ui.activity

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.ui.components.cmfCard
import com.cmfwatch.companion.ui.theme.CmfBackground
import com.cmfwatch.companion.ui.theme.CmfError
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(CmfBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(if (isPaused) CmfOnSurfaceVariant else CmfError))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (isPaused) "PAUSED ON WATCH" else "LIVE ON WATCH",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        letterSpacing = 0.66.sp,
                        color = CmfOnSurfaceVariant
                    )
                }
                Text(workoutType, fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 26.sp, color = CmfOnSurface)
            }
            IconButton(onClick = onMinimize) {
                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Minimize", tint = CmfOnSurface)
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
                        val distLabel = if (distanceMeters!! >= 1000) {
                            String.format(java.util.Locale.US, "%.2f km", distanceMeters / 1000f)
                        } else "$distanceMeters m"
                        MiniStat(Modifier.weight(1f), "Distance", distLabel)
                    } else if ((steps ?: 0) > 0) {
                        MiniStat(Modifier.weight(1f), "Steps", steps.toString())
                    }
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
    Canvas(Modifier.fillMaxWidth().height(90.dp)) {
        val path = Path()
        sorted.forEachIndexed { i, s ->
            val x = (s.timestamp.toEpochMilli() - start) / span * size.width
            val y = size.height - (s.bpm - lo) / range * size.height * 0.85f - size.height * 0.075f
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, CmfError, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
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

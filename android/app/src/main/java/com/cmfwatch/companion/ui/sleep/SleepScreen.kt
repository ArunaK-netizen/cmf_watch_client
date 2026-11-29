package com.cmfwatch.companion.ui.sleep

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.domain.algorithms.SleepAnalytics
import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.domain.models.SleepSession
import com.cmfwatch.companion.domain.models.SleepStage
import com.cmfwatch.companion.ui.components.CmfPillShape
import com.cmfwatch.companion.ui.components.cmfCard
import com.cmfwatch.companion.ui.theme.CmfBackground
import com.cmfwatch.companion.ui.theme.CmfError
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfOutlineVariant
import com.cmfwatch.companion.ui.theme.CmfSecondary
import com.cmfwatch.companion.ui.theme.CmfSecondaryContainer
import com.cmfwatch.companion.ui.theme.CmfSecondaryFixedDim
import com.cmfwatch.companion.ui.theme.CmfSurfaceHigh
import com.cmfwatch.companion.ui.theme.CmfSurfaceLow
import com.cmfwatch.companion.ui.theme.CmfSurfaceLowest
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// Same stage palette as the Vitals "Sleep Architecture" card so the two read as one system.
private val StageDeepColor = CmfSecondaryContainer
private val StageLightColor = CmfSecondary
private val StageRemColor = CmfSecondaryFixedDim
private val StageAwakeColor = CmfOutlineVariant

private fun SleepStage.color(): Color = when (this) {
    SleepStage.DEEP -> StageDeepColor
    SleepStage.LIGHT -> StageLightColor
    SleepStage.REM -> StageRemColor
    SleepStage.AWAKE -> StageAwakeColor
}

private fun SleepStage.label(): String = when (this) {
    SleepStage.DEEP -> "Deep"
    SleepStage.LIGHT -> "Core"
    SleepStage.REM -> "REM"
    SleepStage.AWAKE -> "Awake"
}

/** Hypnogram lanes, top to bottom. */
private val HypnogramLanes = listOf(SleepStage.AWAKE, SleepStage.REM, SleepStage.LIGHT, SleepStage.DEEP)

private fun formatMinutes(minutes: Int?): String = when {
    minutes == null -> "--"
    minutes >= 60 -> "${minutes / 60}h ${minutes % 60}m"
    else -> "${minutes}m"
}

private fun formatClock(instant: Instant, zone: ZoneId): String =
    instant.atZone(zone).format(DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()))

@Composable
fun SleepDetailScreen(
    sessions: List<SleepSession>,
    hrSamples: List<HeartRateSample>,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    backLabel: String = "Vitals"
) {
    val zone = remember { ZoneId.systemDefault() }
    val nights = remember(sessions) { SleepAnalytics.orderedNights(sessions) }
    var selectedIndex by remember { mutableIntStateOf(nights.lastIndex) }
    // A sync can append a newer night while the screen is open; follow it only if we were on the latest.
    LaunchedEffect(nights.size) {
        if (selectedIndex !in nights.indices || selectedIndex == nights.lastIndex - 1) {
            selectedIndex = nights.lastIndex
        }
    }

    val night = nights.getOrNull(selectedIndex)
    val summary = remember(night, hrSamples) { night?.let { SleepAnalytics.summarize(it, hrSamples) } }
    val trendWindow = remember(nights, selectedIndex) {
        if (selectedIndex < 0) emptyList() else nights.subList((selectedIndex - 6).coerceAtLeast(0), selectedIndex + 1)
    }
    val trend = remember(trendWindow) { SleepAnalytics.trend(trendWindow, zone) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(CmfBackground)
            .statusBarsPadding()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(CmfPillShape)
                    .clickable(onClick = onBackClick)
                    .padding(vertical = 4.dp, horizontal = 2.dp)
            ) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = CmfOnSurfaceVariant, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(backLabel, fontFamily = InterFontFamily, fontSize = 16.sp, color = CmfOnSurfaceVariant)
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Sleep",
                fontFamily = HeadlineFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 28.sp,
                letterSpacing = (-0.56).sp,
                color = CmfOnSurface
            )
        }

        if (night == null || summary == null) {
            item { EmptySleepCard() }
            return@LazyColumn
        }

        item {
            NightSelector(
                night = night,
                zone = zone,
                canGoBack = selectedIndex > 0,
                canGoForward = selectedIndex < nights.lastIndex,
                onBack = { selectedIndex-- },
                onForward = { selectedIndex++ }
            )
        }

        item { NightSummaryCard(summary) }
        item { HypnogramCard(night, zone) }
        item { StageBreakdownCard(summary.stages, summary.timeInBedMinutes) }
        item { SleepingHeartRateCard(night, summary, zone) }
        item { TrendCard(trendWindow, trend, selectedNight = night, zone = zone) }
    }
}

@Composable
private fun EmptySleepCard() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.Outlined.Bedtime, contentDescription = null, tint = CmfSecondary, modifier = Modifier.size(32.dp))
        Text("No sleep synced yet", fontFamily = HeadlineFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = CmfOnSurface)
        Text(
            text = "Wear your watch overnight, then sync. Your watch detects sleep and its stages; nights appear here after the next sync.",
            fontFamily = InterFontFamily,
            fontSize = 13.sp,
            color = CmfOnSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

@Composable
private fun NightSelector(
    night: SleepSession,
    zone: ZoneId,
    canGoBack: Boolean,
    canGoForward: Boolean,
    onBack: () -> Unit,
    onForward: () -> Unit
) {
    val dateText = night.endTime.atZone(zone)
        .format(DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.getDefault()))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard(radius = 24.dp)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack, enabled = canGoBack) {
            Icon(
                Icons.Default.ChevronLeft,
                contentDescription = "Previous night",
                tint = if (canGoBack) CmfOnSurface else CmfOutlineVariant
            )
        }
        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(dateText, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = CmfOnSurface)
            Text(
                "${formatClock(night.startTime, zone)} – ${formatClock(night.endTime, zone)}",
                fontFamily = InterFontFamily,
                fontSize = 12.sp,
                color = CmfOnSurfaceVariant
            )
        }
        IconButton(onClick = onForward, enabled = canGoForward) {
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = "Next night",
                tint = if (canGoForward) CmfOnSurface else CmfOutlineVariant
            )
        }
    }
}

@Composable
private fun CardEyebrow(text: String) {
    Text(
        text = text,
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        letterSpacing = 0.66.sp,
        color = CmfOnSurfaceVariant
    )
}

@Composable
private fun NightSummaryCard(summary: SleepAnalytics.NightSummary) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard()
            .padding(20.dp)
    ) {
        CardEyebrow("TIME ASLEEP")
        Text(
            text = formatMinutes(summary.asleepMinutes),
            fontFamily = HeadlineFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 40.sp,
            letterSpacing = (-0.8).sp,
            color = CmfOnSurface,
            modifier = Modifier.padding(top = 4.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile(label = "In bed", value = formatMinutes(summary.timeInBedMinutes))
            StatTile(label = "Efficiency", value = summary.efficiencyPercent?.let { "$it%" } ?: "--")
            StatTile(label = "Awake", value = formatMinutes(summary.stages?.awakeMinutes))
        }
    }
}

@Composable
private fun RowScope.StatTile(label: String, value: String) {
    Column(
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(16.dp))
            .background(CmfSurfaceLow)
            .padding(12.dp)
    ) {
        Text(label.uppercase(Locale.getDefault()), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.sp, color = CmfOnSurfaceVariant)
        Text(value, fontFamily = HeadlineFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = CmfOnSurface, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun HypnogramCard(night: SleepSession, zone: ZoneId) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CardEyebrow("STAGES THROUGH THE NIGHT")
        if (night.epochs.isEmpty()) {
            Text(
                text = "Your watch reported total sleep for this night without a stage breakdown.",
                fontFamily = InterFontFamily,
                fontSize = 13.sp,
                color = CmfOnSurfaceVariant
            )
            return@Column
        }

        val windowStart = night.startTime.toEpochMilli()
        val windowMs = (night.endTime.toEpochMilli() - windowStart).coerceAtLeast(1L).toFloat()

        Row {
            Column(
                modifier = Modifier.height(160.dp).padding(end = 8.dp),
                verticalArrangement = Arrangement.SpaceAround
            ) {
                HypnogramLanes.forEach { stage ->
                    Text(stage.label(), fontFamily = InterFontFamily, fontWeight = FontWeight.Medium, fontSize = 10.sp, color = CmfOnSurfaceVariant)
                }
            }
            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .height(160.dp)
            ) {
                val laneHeight = size.height / HypnogramLanes.size
                val barHeight = laneHeight * 0.62f
                // Lane guides
                HypnogramLanes.indices.forEach { lane ->
                    val y = lane * laneHeight + laneHeight / 2f
                    drawLine(CmfSurfaceHigh, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                }
                night.epochs.sortedBy { it.startTime }.forEach { epoch ->
                    val lane = HypnogramLanes.indexOf(epoch.stage)
                    val startX = ((epoch.startTime.toEpochMilli() - windowStart) / windowMs).coerceIn(0f, 1f) * size.width
                    val endX = (((epoch.startTime.toEpochMilli() + epoch.durationMinutes * 60_000L) - windowStart) / windowMs)
                        .coerceIn(0f, 1f) * size.width
                    val width = (endX - startX).coerceAtLeast(2.dp.toPx())
                    drawRoundRect(
                        color = epoch.stage.color(),
                        topLeft = Offset(startX, lane * laneHeight + (laneHeight - barHeight) / 2f),
                        size = Size(width, barHeight),
                        cornerRadius = CornerRadius(3.dp.toPx())
                    )
                }
            }
        }
        TimeAxis(night.startTime, night.endTime, zone)
    }
}

@Composable
private fun TimeAxis(start: Instant, end: Instant, zone: ZoneId, leadingInset: Boolean = true) {
    val mid = Instant.ofEpochMilli((start.toEpochMilli() + end.toEpochMilli()) / 2)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (leadingInset) 44.dp else 0.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        listOf(start, mid, end).forEach {
            Text(formatClock(it, zone), fontFamily = InterFontFamily, fontSize = 10.sp, color = CmfOnSurfaceVariant)
        }
    }
}

@Composable
private fun StageBreakdownCard(stages: SleepAnalytics.StageTotals?, timeInBedMinutes: Int) {
    if (stages == null) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        CardEyebrow("STAGE BREAKDOWN")
        listOf(SleepStage.DEEP, SleepStage.LIGHT, SleepStage.REM, SleepStage.AWAKE).forEach { stage ->
            val minutes = stages.minutesFor(stage)
            // Sleep stages are a share of sleep; awake is a share of time in bed.
            val share = stages.shareOfSleep(stage)
                ?: if (timeInBedMinutes > 0) minutes.toFloat() / timeInBedMinutes else null
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(stage.color()))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stage.label(), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = CmfOnSurface, modifier = Modifier.weight(1f))
                    Text(formatMinutes(minutes), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = CmfOnSurface)
                    Text(
                        text = share?.let { "  ${(it * 100).toInt()}%" } ?: "",
                        fontFamily = InterFontFamily,
                        fontSize = 12.sp,
                        color = CmfOnSurfaceVariant,
                        modifier = Modifier.width(44.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.End
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CmfPillShape)
                        .background(CmfSurfaceHigh)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth((share ?: 0f).coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .clip(CmfPillShape)
                            .background(stage.color())
                    )
                }
            }
        }
        Text(
            text = "Deep, Core and REM are shares of time asleep; Awake is a share of time in bed.",
            fontFamily = InterFontFamily,
            fontSize = 11.sp,
            color = CmfOnSurfaceVariant
        )
    }
}

@Composable
private fun SleepingHeartRateCard(night: SleepSession, summary: SleepAnalytics.NightSummary, zone: ZoneId) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Favorite, contentDescription = null, tint = CmfError, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            CardEyebrow("SLEEPING HEART RATE")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile(label = "Average", value = summary.avgSleepingHr?.let { "$it bpm" } ?: "--")
            StatTile(label = "Lowest", value = summary.lowestSleepingHr?.let { "$it bpm" } ?: "--")
        }
        val samples = summary.sleepingHrSamples
        if (samples.size < 2) {
            Text(
                text = "Not enough heart-rate readings were stored during this night to chart it.",
                fontFamily = InterFontFamily,
                fontSize = 12.sp,
                color = CmfOnSurfaceVariant
            )
            return@Column
        }
        val windowStart = night.startTime.toEpochMilli()
        val windowMs = (night.endTime.toEpochMilli() - windowStart).coerceAtLeast(1L).toFloat()
        val minBpm = samples.minOf { it.bpm }
        val maxBpm = samples.maxOf { it.bpm }
        val span = (maxBpm - minBpm).coerceAtLeast(10).toFloat()
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp)
        ) {
            val path = Path()
            samples.forEachIndexed { i, s ->
                val x = ((s.timestamp.toEpochMilli() - windowStart) / windowMs).coerceIn(0f, 1f) * size.width
                val y = size.height - ((s.bpm - minBpm) / span) * size.height * 0.85f - size.height * 0.075f
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, CmfError, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
        }
        TimeAxis(night.startTime, night.endTime, zone, leadingInset = false)
    }
}

@Composable
private fun TrendCard(
    window: List<SleepSession>,
    trend: SleepAnalytics.Trend,
    selectedNight: SleepSession,
    zone: ZoneId
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        CardEyebrow(if (trend.nights > 1) "LAST ${trend.nights} NIGHTS" else "TREND")
        if (trend.nights < 2) {
            Text(
                text = "Sync a few more nights to see your duration trend and schedule consistency.",
                fontFamily = InterFontFamily,
                fontSize = 13.sp,
                color = CmfOnSurfaceVariant
            )
            return@Column
        }

        val maxMinutes = window.maxOf { it.totalSleepMinutes }.coerceAtLeast(1)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            window.forEach { n ->
                val isSelected = n.startTime == selectedNight.startTime
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight((n.totalSleepMinutes.toFloat() / maxMinutes * 0.82f).coerceAtLeast(0.04f))
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) CmfSecondary else CmfSecondaryFixedDim)
                    )
                    Text(
                        text = n.endTime.atZone(zone).format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault())),
                        fontFamily = InterFontFamily,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        fontSize = 10.sp,
                        color = if (isSelected) CmfOnSurface else CmfOnSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile(label = "Average", value = formatMinutes(trend.avgAsleepMinutes))
            StatTile(label = "Bedtime ±", value = trend.bedtimeVariabilityMinutes?.let { formatMinutes(it) } ?: "--")
            StatTile(label = "Wake ±", value = trend.wakeVariabilityMinutes?.let { formatMinutes(it) } ?: "--")
        }
        if (trend.bedtimeVariabilityMinutes == null) {
            Text(
                text = "Schedule consistency appears after three synced nights.",
                fontFamily = InterFontFamily,
                fontSize = 11.sp,
                color = CmfOnSurfaceVariant
            )
        } else {
            Text(
                text = "± is the typical spread of your bed and wake times across these nights; lower means a steadier schedule.",
                fontFamily = InterFontFamily,
                fontSize = 11.sp,
                color = CmfOnSurfaceVariant
            )
        }
    }
}

package com.cmfwatch.companion.ui.sleep

import android.widget.Toast
import com.cmfwatch.companion.features.AppTimeFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.R
import com.cmfwatch.companion.domain.algorithms.SleepAnalytics
import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.domain.models.SleepSession
import com.cmfwatch.companion.domain.models.SleepStage
import com.cmfwatch.companion.features.WatchFeatureController
import com.cmfwatch.companion.storage.UserGoalStore
import com.cmfwatch.companion.ui.activity.formatSleepGoalLabel
import com.cmfwatch.companion.ui.components.CmfOptionPickerPopup
import com.cmfwatch.companion.ui.components.CmfPillShape
import com.cmfwatch.companion.ui.components.CmfDetailScaffold
import com.cmfwatch.companion.ui.components.CmfSegmented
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
import com.cmfwatch.companion.ui.theme.CmfTertiary
import com.cmfwatch.companion.ui.theme.CmfTertiaryContainer
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class SleepPeriod { DAY, WEEK, MONTH }

// Same stage palette as the Vitals "Sleep Architecture" card so the two read as one system.
private val StageDeepColor: Color @Composable get() = CmfSecondaryContainer
private val StageLightColor: Color @Composable get() = CmfSecondary
private val StageRemColor: Color @Composable get() = CmfSecondaryFixedDim
private val StageAwakeColor: Color @Composable get() = CmfOutlineVariant

@Composable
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

private fun formatClock(instant: Instant, zone: ZoneId, is24Hour: Boolean = false): String =
    AppTimeFormat.formatHm(is24Hour, instant, zone)

@Composable
fun SleepDetailScreen(
    sessions: List<SleepSession>,
    hrSamples: List<HeartRateSample>,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    backLabel: String = "Vitals"
) {
    val context = LocalContext.current
    val goalVersion by UserGoalStore.version.collectAsState()
    val goals = remember(context, goalVersion) { UserGoalStore(context).getGoals() }
    var editingSleepGoal by remember { mutableStateOf(false) }

    val zone = remember { ZoneId.systemDefault() }
    val today = LocalDate.now(zone)
    val nights = remember(sessions) { SleepAnalytics.orderedNights(sessions) }
    val allDays = remember(sessions, hrSamples, zone) { SleepAnalytics.daySummaries(sessions, hrSamples, zone) }

    var period by rememberSaveable { mutableStateOf(SleepPeriod.DAY) }
    var offset by rememberSaveable(period) { mutableIntStateOf(0) }

    val dayDate = today.plusDays(offset.toLong())
    val weekEnd = today.plusWeeks(offset.toLong())
    val weekStart = weekEnd.minusDays(6)
    val monthYm = YearMonth.from(today).plusMonths(offset.toLong())

    val windowDays = remember(allDays, period, dayDate, weekStart, weekEnd, monthYm) {
        when (period) {
            SleepPeriod.DAY -> listOfNotNull(allDays.firstOrNull { it.date == dayDate })
            SleepPeriod.WEEK -> allDays.filter { d -> !d.date.isBefore(weekStart) && !d.date.isAfter(weekEnd) }
            SleepPeriod.MONTH -> allDays.filter { d -> YearMonth.from(d.date) == monthYm }
        }
    }

    var focusedDate by remember(period, offset) { mutableStateOf<LocalDate?>(null) }
    LaunchedEffect(windowDays) {
        if (focusedDate == null || windowDays.none { it.date == focusedDate }) {
            focusedDate = windowDays.lastOrNull()?.date
        }
    }

    val daySummary = windowDays.firstOrNull { it.date == focusedDate } ?: windowDays.lastOrNull()
    val daySessions = daySummary?.sessions.orEmpty()
    var focusedStart by remember(period, offset, daySummary?.date) { mutableStateOf<Instant?>(null) }
    LaunchedEffect(daySessions) {
        if (focusedStart == null || daySessions.none { it.startTime == focusedStart }) {
            focusedStart = (daySummary?.mainSession ?: daySessions.lastOrNull())?.startTime
        }
    }

    val night = daySessions.firstOrNull { it.startTime == focusedStart }
        ?: daySummary?.mainSession
        ?: daySessions.lastOrNull()
    val sessionSummary = remember(night, hrSamples) { night?.let { SleepAnalytics.summarize(it, hrSamples) } }
    val trendDays = remember(period, allDays, daySummary, windowDays) {
        when (period) {
            SleepPeriod.DAY -> {
                val idx = daySummary?.let { sel -> allDays.indexOfFirst { it.date == sel.date } } ?: allDays.lastIndex
                if (idx < 0) emptyList() else allDays.subList((idx - 6).coerceAtLeast(0), idx + 1)
            }
            SleepPeriod.WEEK, SleepPeriod.MONTH -> windowDays
        }
    }
    val trend = remember(trendDays, zone) { SleepAnalytics.dailyTrend(trendDays, zone) }

    val todayStr = stringResource(R.string.common_today)
    val yesterdayStr = stringResource(R.string.common_yesterday)
    val thisWeekStr = stringResource(R.string.common_this_week)
    val windowTitle = remember(period, offset, dayDate, weekStart, weekEnd, monthYm, today, todayStr, yesterdayStr, thisWeekStr) {
        val shortFmt = DateTimeFormatter.ofPattern("MMM d", Locale.getDefault())
        val fullDayFmt = DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.getDefault())
        when (period) {
            SleepPeriod.DAY -> when (dayDate) {
                today -> "$todayStr · ${dayDate.format(shortFmt)}"
                today.minusDays(1) -> "$yesterdayStr · ${dayDate.format(shortFmt)}"
                else -> dayDate.format(fullDayFmt)
            }
            SleepPeriod.WEEK -> if (offset == 0) {
                "$thisWeekStr · ${weekStart.format(shortFmt)} – ${weekEnd.format(shortFmt)}"
            } else {
                "${weekStart.format(shortFmt)} – ${weekEnd.format(shortFmt)}"
            }
            SleepPeriod.MONTH -> monthYm.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()))
        }
    }

    CmfDetailScaffold(
        title = stringResource(R.string.sleep_title),
        eyebrow = backLabel,
        backLabel = backLabel,
        onBack = onBackClick,
        modifier = modifier
    ) {
        item {
            val dayLbl = stringResource(R.string.vitals_range_day)
            val weekLbl = stringResource(R.string.vitals_range_week)
            val monthLbl = stringResource(R.string.vitals_range_month)
            CmfSegmented(
                options = SleepPeriod.entries,
                selected = period,
                label = { when (it) { SleepPeriod.DAY -> dayLbl; SleepPeriod.WEEK -> weekLbl; SleepPeriod.MONTH -> monthLbl } },
                onSelect = { period = it }
            )
        }

        item {
            SleepWindowHeaderCard(
                title = windowTitle,
                night = night,
                napCount = daySummary?.naps?.size ?: 0,
                today = today,
                zone = zone,
                canGoLater = offset < 0,
                onEarlier = { offset-- },
                onLater = { if (offset < 0) offset++ }
            )
        }

        item {
            SleepGoalRowCard(
                sleepGoalMinutes = goals.sleepGoalMinutes,
                asleepMinutes = daySummary?.totalSleepMinutes,
                onClick = { editingSleepGoal = true }
            )
        }

        if (daySummary == null || night == null || sessionSummary == null) {
            item {
                val latestNight = nights.lastOrNull()
                val hint = when {
                    nights.isEmpty() -> "Wear your watch overnight, then sync. Nights appear here after syncing."
                    period == SleepPeriod.DAY && dayDate == today && latestNight != null ->
                        "No sleep recorded for today yet. Tap ◀ to check your latest synced night (${SleepAnalytics.shortNightLabel(latestNight, today, zone)})."
                    else -> "No sleep recorded in this period. Tap ◀ to browse earlier dates."
                }
                EmptySleepCard(
                    title = stringResource(if (nights.isEmpty()) R.string.sleep_none_synced else R.string.sleep_none_period),
                    subtitle = hint
                )
            }
            return@CmfDetailScaffold
        }

        item { NightSummaryCard(daySummary = daySummary, sleepGoalMinutes = goals.sleepGoalMinutes) }
        if (daySessions.size > 1 || daySummary.naps.isNotEmpty()) {
            item {
                DaySessionsCard(
                    daySummary = daySummary,
                    selectedSession = night,
                    zone = zone,
                    onSelectSession = { focusedStart = it.startTime }
                )
            }
        }
        item { HypnogramCard(night = night, isNap = daySummary.naps.any { it.startTime == night.startTime }, zone = zone) }
        item { StageBreakdownCard(daySummary.stages, daySummary.totalTimeInBedMinutes) }
        item { SleepingHeartRateCard(night, sessionSummary, zone) }
        item {
            TrendCard(
                window = trendDays,
                trend = trend,
                selectedDay = daySummary,
                zone = zone,
                onSelectDay = { clicked ->
                    if (period == SleepPeriod.DAY) {
                        offset = java.time.temporal.ChronoUnit.DAYS.between(today, clicked.date).toInt().coerceAtMost(0)
                    } else {
                        focusedDate = clicked.date
                    }
                }
            )
        }
    }

    if (editingSleepGoal) {
        val options = listOf(240, 300, 360, 390, 420, 450, 480, 510, 540, 570, 600, 660, 720)
        CmfOptionPickerPopup(
            title = stringResource(R.string.sleep_goal_title),
            subtitle = stringResource(R.string.sleep_goal_sub),
            icon = Icons.Outlined.Bedtime,
            iconTint = CmfSecondary,
            options = options,
            selected = goals.sleepGoalMinutes,
            label = ::formatSleepGoalLabel,
            onConfirm = { picked ->
                editingSleepGoal = false
                UserGoalStore(context).saveGoals(goals.copy(sleepGoalMinutes = picked))
                val controller = WatchFeatureController.getInstance(context)
                val syncEnabled = controller.store.settings.value.syncGoals
                controller.onSleepGoalChanged(picked) { sent ->
                    val msg = when {
                        sent && syncEnabled -> "Sleep goal saved and synced to watch."
                        syncEnabled -> "Sleep goal saved on phone; watch isn't connected."
                        else -> "Sleep goal saved."
                    }
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { editingSleepGoal = false }
        )
    }
}

@Composable
private fun SleepGoalRowCard(
    sleepGoalMinutes: Int,
    asleepMinutes: Int?,
    onClick: () -> Unit
) {
    val pct = asleepMinutes?.let { ((it.toFloat() / sleepGoalMinutes.coerceAtLeast(1)) * 100f).toInt().coerceAtLeast(0) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(CmfSecondary.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Outlined.Bedtime, contentDescription = null, tint = CmfSecondary, modifier = Modifier.size(18.dp))
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Sleep goal · ${formatSleepGoalLabel(sleepGoalMinutes)}",
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = CmfOnSurface
            )
            Text(
                text = pct?.let { "$it% of target reached" } ?: "Tap to set daily target",
                fontFamily = InterFontFamily,
                fontSize = 12.sp,
                color = CmfOnSurfaceVariant
            )
        }
        Text(
            text = "Edit",
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            color = CmfSecondary
        )
        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = CmfSecondary, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun SleepArrowButton(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(CmfSurfaceLow)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, description, tint = if (enabled) CmfOnSurface else CmfOutlineVariant, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun SleepWindowHeaderCard(
    title: String,
    night: SleepSession?,
    napCount: Int,
    today: LocalDate,
    zone: ZoneId,
    canGoLater: Boolean,
    onEarlier: () -> Unit,
    onLater: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SleepArrowButton(Icons.Filled.ChevronLeft, "Earlier", enabled = true, onClick = onEarlier)
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = title,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = CmfOnSurface,
                    textAlign = TextAlign.Center
                )
                if (night != null) {
                    val is24h = AppTimeFormat.is24Hour(LocalContext.current)
                    val nightDay = SleepAnalytics.shortNightLabel(night, today, zone)
                    val napSuffix = if (napCount > 0) " · $napCount ${stringResource(R.string.sleep_nap_label).lowercase(Locale.getDefault())}${if (napCount > 1) "s" else ""}" else ""
                    Text(
                        text = "$nightDay · ${formatClock(night.startTime, zone, is24h)} – ${formatClock(night.endTime, zone, is24h)}$napSuffix",
                        fontFamily = InterFontFamily,
                        fontSize = 12.sp,
                        color = CmfOnSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
            SleepArrowButton(Icons.Filled.ChevronRight, "Later", enabled = canGoLater, onClick = onLater)
        }
    }
}

@Composable
private fun EmptySleepCard(
    title: String = "No sleep synced yet",
    subtitle: String = "Wear your watch overnight, then sync. Your watch detects sleep and its stages; nights appear here after the next sync."
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.Outlined.Bedtime, contentDescription = null, tint = CmfSecondary, modifier = Modifier.size(32.dp))
        Text(title, fontFamily = HeadlineFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = CmfOnSurface)
        Text(
            text = subtitle,
            fontFamily = InterFontFamily,
            fontSize = 13.sp,
            color = CmfOnSurfaceVariant,
            textAlign = TextAlign.Center
        )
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
private fun NightSummaryCard(daySummary: SleepAnalytics.DaySleepSummary, sleepGoalMinutes: Int = 480) {
    val goalPct = ((daySummary.totalSleepMinutes.toFloat() / sleepGoalMinutes.coerceAtLeast(1)) * 100f).toInt().coerceIn(0, 999)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard()
            .padding(20.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CardEyebrow("TIME ASLEEP")
                if (daySummary.napMinutes > 0) {
                    Text(
                        text = stringResource(R.string.sleep_includes_nap, formatMinutes(daySummary.napMinutes)),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp,
                        color = CmfTertiary,
                        modifier = Modifier
                            .clip(CmfPillShape)
                            .background(CmfTertiaryContainer.copy(alpha = 0.12f))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            Text(
                text = "$goalPct% of ${formatSleepGoalLabel(sleepGoalMinutes)}",
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                color = CmfSecondary
            )
        }
        Text(
            text = formatMinutes(daySummary.totalSleepMinutes),
            fontFamily = HeadlineFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 40.sp,
            letterSpacing = (-0.8).sp,
            color = CmfOnSurface,
            modifier = Modifier.padding(top = 4.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile(label = stringResource(R.string.sleep_in_bed), value = formatMinutes(daySummary.totalTimeInBedMinutes))
            StatTile(label = stringResource(R.string.sleep_efficiency), value = daySummary.efficiencyPercent?.let { "$it%" } ?: "--")
            StatTile(label = stringResource(R.string.sleep_awake), value = formatMinutes(daySummary.stages?.awakeMinutes))
        }
    }
}

@Composable
private fun DaySessionsCard(
    daySummary: SleepAnalytics.DaySleepSummary,
    selectedSession: SleepSession,
    zone: ZoneId,
    onSelectSession: (SleepSession) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard()
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        CardEyebrow(stringResource(R.string.sleep_sessions_eyebrow))
        val is24h = AppTimeFormat.is24Hour(LocalContext.current)
        daySummary.sessions.forEach { session ->
            val isNap = daySummary.naps.any { it.startTime == session.startTime }
            val isSelected = session.startTime == selectedSession.startTime
            val label = stringResource(if (isNap) R.string.sleep_nap_label else R.string.sleep_night_label)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (isSelected) CmfSecondary.copy(alpha = 0.14f) else CmfSurfaceLow)
                    .clickable { onSelectSession(session) }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = label,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = if (isSelected) CmfSecondary else CmfOnSurface
                    )
                    Text(
                        text = "${formatClock(session.startTime, zone, is24h)} – ${formatClock(session.endTime, zone, is24h)}",
                        fontFamily = InterFontFamily,
                        fontSize = 11.sp,
                        color = CmfOnSurfaceVariant
                    )
                }
                Text(
                    text = formatMinutes(session.totalSleepMinutes),
                    fontFamily = HeadlineFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    color = if (isSelected) CmfSecondary else CmfOnSurface
                )
            }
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
private fun HypnogramCard(night: SleepSession, isNap: Boolean = false, zone: ZoneId) {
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
            CardEyebrow(if (isNap) stringResource(R.string.sleep_nap_label).uppercase(Locale.getDefault()) else "STAGES THROUGH THE NIGHT")
            Text(
                text = "${formatClock(night.startTime, zone, AppTimeFormat.is24Hour(LocalContext.current))} – ${formatClock(night.endTime, zone, AppTimeFormat.is24Hour(LocalContext.current))}",
                fontFamily = InterFontFamily,
                fontSize = 11.sp,
                color = CmfOnSurfaceVariant
            )
        }
        if (night.epochs.isEmpty()) {
            Text(
                text = "Your watch reported total sleep for this session without a stage breakdown.",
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
            val guideLineColor = CmfSurfaceHigh
            val stageColorMap = SleepStage.entries.associateWith { it.color() }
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
                    drawLine(guideLineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                }
                night.epochs.sortedBy { it.startTime }.forEach { epoch ->
                    val lane = HypnogramLanes.indexOf(epoch.stage)
                    val startX = ((epoch.startTime.toEpochMilli() - windowStart) / windowMs).coerceIn(0f, 1f) * size.width
                    val endX = (((epoch.startTime.toEpochMilli() + epoch.durationMinutes * 60_000L) - windowStart) / windowMs)
                        .coerceIn(0f, 1f) * size.width
                    val width = (endX - startX).coerceAtLeast(2.dp.toPx())
                    drawRoundRect(
                        color = stageColorMap[epoch.stage] ?: guideLineColor,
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
        val is24h = AppTimeFormat.is24Hour(LocalContext.current)
        listOf(start, mid, end).forEach {
            Text(formatClock(it, zone, is24h), fontFamily = InterFontFamily, fontSize = 10.sp, color = CmfOnSurfaceVariant)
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
            StatTile(label = stringResource(R.string.sleep_average), value = summary.avgSleepingHr?.let { "$it bpm" } ?: "--")
            StatTile(label = stringResource(R.string.sleep_lowest), value = summary.lowestSleepingHr?.let { "$it bpm" } ?: "--")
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
        val hrLineColor = CmfError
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
            drawPath(path, hrLineColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
        }
        TimeAxis(night.startTime, night.endTime, zone, leadingInset = false)
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun TrendCard(
    window: List<SleepAnalytics.DaySleepSummary>,
    trend: SleepAnalytics.Trend,
    selectedDay: SleepAnalytics.DaySleepSummary,
    zone: ZoneId,
    onSelectDay: (SleepAnalytics.DaySleepSummary) -> Unit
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
            CardEyebrow(if (trend.nights > 1) stringResource(R.string.sleep_last_n_days, trend.nights) else "TREND")
            if (trend.nights > 1) {
                Text(
                    text = stringResource(R.string.sleep_tap_day_hint),
                    fontFamily = InterFontFamily,
                    fontSize = 11.sp,
                    color = CmfOnSurfaceVariant
                )
            }
        }
        if (trend.nights < 2) {
            Text(
                text = "Sync a few more days to see your duration trend and schedule consistency.",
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
            window.forEach { d ->
                val isSelected = d.date == selectedDay.date
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(10.dp))
                        .combinedClickable(
                            onClick = { onSelectDay(d) },
                            onLongClick = { onSelectDay(d) }
                        )
                        .semantics {
                            contentDescription = "${d.date.format(DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.getDefault()))}, ${formatMinutes(d.totalSleepMinutes)} asleep"
                            role = Role.Button
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight((d.totalSleepMinutes.toFloat() / maxMinutes * 0.82f).coerceAtLeast(0.04f))
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (isSelected) CmfSecondary else CmfSecondaryFixedDim)
                    )
                    Text(
                        text = d.date.format(DateTimeFormatter.ofPattern("EEE", Locale.getDefault())),
                        fontFamily = InterFontFamily,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        fontSize = 10.sp,
                        color = if (isSelected) CmfOnSurface else CmfOnSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }

        val selectedNapNote = if (selectedDay.napMinutes > 0) " (${stringResource(R.string.sleep_includes_nap, formatMinutes(selectedDay.napMinutes))})" else ""
        Text(
            text = "${selectedDay.date.format(DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault()))} · ${formatMinutes(selectedDay.totalSleepMinutes)} asleep$selectedNapNote",
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = CmfOnSurfaceVariant,
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile(label = stringResource(R.string.sleep_average), value = formatMinutes(trend.avgAsleepMinutes))
            StatTile(label = stringResource(R.string.sleep_bedtime_var), value = trend.bedtimeVariabilityMinutes?.let { formatMinutes(it) } ?: "--")
            StatTile(label = stringResource(R.string.sleep_wake_var), value = trend.wakeVariabilityMinutes?.let { formatMinutes(it) } ?: "--")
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
                text = stringResource(R.string.sleep_daily_trend_hint),
                fontFamily = InterFontFamily,
                fontSize = 11.sp,
                color = CmfOnSurfaceVariant
            )
        }
    }
}

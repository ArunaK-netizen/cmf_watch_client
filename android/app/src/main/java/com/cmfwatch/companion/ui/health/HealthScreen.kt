package com.cmfwatch.companion.ui.health

import com.cmfwatch.companion.features.AppTimeFormat
import com.cmfwatch.companion.ui.export.ReportPdfExporter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.ShowChart
import androidx.compose.material.icons.outlined.TrendingDown
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.R
import com.cmfwatch.companion.domain.algorithms.DigestPeriod
import com.cmfwatch.companion.domain.algorithms.HeartAnomalyDetector
import com.cmfwatch.companion.domain.algorithms.HeartAnomalyReport
import com.cmfwatch.companion.domain.algorithms.HeartAnomalyStatus
import com.cmfwatch.companion.domain.algorithms.PeriodDigestReport
import com.cmfwatch.companion.domain.algorithms.SleepAnalytics
import com.cmfwatch.companion.domain.algorithms.SleepRegularityBand
import com.cmfwatch.companion.domain.algorithms.WeeklyDigestEngine
import com.cmfwatch.companion.domain.algorithms.WorkoutAnalytics
import com.cmfwatch.companion.domain.models.DashboardSummary
import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.features.WatchFeatureController
import com.cmfwatch.companion.storage.SavedWorkout
import com.cmfwatch.companion.storage.UserGoalStore
import com.cmfwatch.companion.ui.activity.GoalSettingsDialog
import com.cmfwatch.companion.ui.activity.formatSleepGoalLabel
import com.cmfwatch.companion.ui.activity.saveGoalsAndSync
import com.cmfwatch.companion.ui.activity.ActiveScoreAndLoadCard
import com.cmfwatch.companion.ui.components.CmfAppHeader
import com.cmfwatch.companion.ui.components.CmfPulseDot
import com.cmfwatch.companion.ui.components.CmfStatusPill
import com.cmfwatch.companion.ui.components.cmfCard
import com.cmfwatch.companion.ui.components.isCmfConnected
import com.cmfwatch.companion.ui.theme.CmfBackground
import com.cmfwatch.companion.ui.theme.CmfError
import com.cmfwatch.companion.ui.theme.CmfOnPrimary
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfOutlineVariant
import com.cmfwatch.companion.ui.theme.CmfPrimary
import com.cmfwatch.companion.ui.theme.CmfPrimaryContainer
import com.cmfwatch.companion.ui.theme.CmfPrimaryFixed
import com.cmfwatch.companion.ui.theme.CmfSecondary
import com.cmfwatch.companion.ui.theme.CmfSecondaryContainer
import com.cmfwatch.companion.ui.theme.CmfSecondaryFixed
import com.cmfwatch.companion.ui.theme.CmfSecondaryFixedDim
import com.cmfwatch.companion.ui.theme.CmfSurfaceContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceHigh
import com.cmfwatch.companion.ui.theme.CmfSurfaceLow
import com.cmfwatch.companion.ui.theme.CmfSurfaceLowest
import com.cmfwatch.companion.ui.theme.CmfTertiary
import com.cmfwatch.companion.ui.theme.CmfTertiaryContainer
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily
import java.text.NumberFormat
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val SoftCardShadow = Color(0x33111315)
private val InnerShape = RoundedCornerShape(16.dp)
private val PillShape = RoundedCornerShape(50)

enum class VitalsRange(val label: String, val labelRes: Int) {
    DAY("Day", R.string.vitals_range_day),
    WEEK("Week", R.string.vitals_range_week),
    MONTH("Month", R.string.vitals_range_month),
    YEAR("Year", R.string.vitals_range_year)
}

private data class HrBar(
    val label: String,
    val bpm: Int,
    val heightFrac: Float,
    val isPeak: Boolean,
    val isFloor: Boolean
)

@Composable
fun HealthScreen(
    summary: DashboardSummary,
    accountInitials: String? = null,
    onHeartRateClick: () -> Unit = {},
    onSpO2Click: () -> Unit = {},
    onStressClick: () -> Unit = {},
    onSleepClick: () -> Unit = {},
    onWomensHealthClick: () -> Unit = {},
    onAvatarClick: () -> Unit = {},
    onTrainingLoadClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var range by remember { mutableStateOf(VitalsRange.DAY) }
    var digestPeriod by remember { mutableStateOf(DigestPeriod.WEEK) }
    val goalVersion by UserGoalStore.version.collectAsState()
    val goals = remember(context, summary, goalVersion) { UserGoalStore(context).getGoals() }
    var showGoalDialog by remember { mutableStateOf(false) }

    val samples = if (range == VitalsRange.DAY) summary.hrSamplesToday else summary.hrSamplesAll
    val bars = remember(samples, range) { buildHrBars(samples, range) }
    val zone = remember { ZoneId.systemDefault() }
    val today = LocalDate.now(zone)
    val peak = samples.maxByOrNull { it.bpm }
    val floor = samples.minByOrNull { it.bpm }
    val delta = if (samples.size >= 2) samples.last().bpm - samples[samples.lastIndex - 1].bpm else null
    val daySleepSummary = remember(summary.sleepSessionsAll, range, today, zone) {
        val days = SleepAnalytics.daySummaries(summary.sleepSessionsAll, emptyList(), zone)
        when (range) {
            VitalsRange.DAY -> SleepAnalytics.summarizeDay(
                SleepAnalytics.sessionsForWakeDate(summary.sleepSessionsAll, today, zone),
                today,
                emptyList(),
                zone
            )
            VitalsRange.WEEK -> days.lastOrNull { !it.date.isBefore(today.minusDays(6)) }
            VitalsRange.MONTH -> days.lastOrNull { !it.date.isBefore(today.minusDays(29)) }
            VitalsRange.YEAR -> days.lastOrNull()
        }
    }
    val sleepSession = daySleepSummary?.mainSession ?: daySleepSummary?.sessions?.lastOrNull()
        ?: if (range == VitalsRange.DAY) summary.latestSleepSession else null
    val sleepMinutes = daySleepSummary?.totalSleepMinutes ?: if (range == VitalsRange.DAY) summary.lastSleepMinutes else null
    val sleepGoal = goals.sleepGoalMinutes.coerceAtLeast(1)
    val sleepScore = sleepMinutes?.let { ((it / sleepGoal.toFloat()) * 100f).roundToInt().coerceIn(0, 100) }
    val sleepDateTag = remember(daySleepSummary, sleepSession, today, zone) {
        val date = daySleepSummary?.date ?: sleepSession?.endTime?.atZone(zone)?.toLocalDate()
        date?.let { d ->
            when {
                d == today -> null
                d == today.minusDays(1) -> "Yesterday"
                else -> d.format(java.time.format.DateTimeFormatter.ofPattern("MMM d", Locale.getDefault()))
            }
        }
    }
    val spo2 = summary.latestSpO2
    val connected = summary.connectionState.isCmfConnected()
    val watchFitnessOverview = remember(summary.workoutsAll, summary.watchVitalityDays, today) {
        WorkoutAnalytics.buildWatchOnlyFitnessOverview(summary.workoutsAll, summary.watchVitalityDays, zone = zone)
    }
    val controller = remember { WatchFeatureController.getInstance(context) }
    val watchSettings by controller.store.settings.collectAsState()
    val heartAnomalyReport = remember(
        summary.hrSamplesAll,
        summary.stepIntervalsAll,
        summary.workoutsAll,
        summary.sleepSessionsAll,
        summary.restingHeartRate,
        watchSettings.heartAlerts,
        watchSettings.heartAnomalySensitivity,
        watchSettings.dismissedHeartAnomalyKeys,
        zone
    ) {
        HeartAnomalyDetector.analyze(
            hrSamples = summary.hrSamplesAll,
            stepIntervals = summary.stepIntervalsAll,
            workouts = summary.workoutsAll,
            sleepSessions = summary.sleepSessionsAll,
            reportedRestingBpm = summary.restingHeartRate,
            highThresholdBpm = watchSettings.heartAlerts?.highBpm,
            lowThresholdBpm = watchSettings.heartAlerts?.lowBpm,
            zone = zone,
            sensitivity = watchSettings.heartAnomalySensitivity,
            dismissedEventKeys = watchSettings.dismissedHeartAnomalyKeys
        )
    }
    val digestReport = remember(
        digestPeriod,
        summary.stepIntervalsAll,
        summary.sleepSessionsAll,
        summary.hrSamplesAll,
        summary.workoutsAll,
        sleepGoal,
        today,
        zone
    ) {
        WeeklyDigestEngine.compute(
            period = digestPeriod,
            stepIntervals = summary.stepIntervalsAll,
            sleepSessions = summary.sleepSessionsAll,
            hrSamples = summary.hrSamplesAll,
            workouts = summary.workoutsAll,
            sleepGoalMinutes = sleepGoal,
            today = today,
            zone = zone
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(CmfBackground)
    ) {
        CmfAppHeader(
            connected = connected,
            battery = summary.deviceBatteryLevel,
            deviceName = summary.deviceName,
            accountInitials = accountInitials,
            onAvatarClick = onAvatarClick
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 8.dp,
                bottom = 132.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.vitals_eyebrow),
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            letterSpacing = 0.66.sp,
                            color = CmfOnSurfaceVariant
                        )
                        Text(
                            text = stringResource(R.string.vitals_title),
                            fontFamily = HeadlineFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 28.sp,
                            letterSpacing = (-0.56).sp,
                            color = CmfOnSurface
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            modifier = Modifier
                                .clip(PillShape)
                                .background(CmfPrimaryContainer.copy(alpha = 0.16f))
                                .clickable { showGoalDialog = true }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.EmojiEvents,
                                contentDescription = "Edit goals",
                                tint = CmfPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.vitals_goals),
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = CmfPrimary
                            )
                        }
                        Row(
                            modifier = Modifier
                                .clip(PillShape)
                                .background(CmfSurfaceLow)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CmfPulseDot(color = CmfTertiaryContainer, size = 8.dp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = com.cmfwatch.companion.ui.device.formatLastSynced(summary.lastSyncedAt, context),
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp,
                                color = CmfOnSurface
                            )
                        }
                    }
                }
            }

            item {
                RangeSelector(selected = range, onSelected = { range = it })
            }

            item {
                HeartTelemetryCard(
                    bpm = summary.latestHeartRate,
                    delta = delta,
                    resting = summary.restingHeartRate,
                    restingPeriodLabel = when (range) {
                        VitalsRange.DAY -> stringResource(R.string.vitals_period_today)
                        VitalsRange.WEEK -> stringResource(R.string.vitals_period_week)
                        VitalsRange.MONTH -> stringResource(R.string.vitals_period_month)
                        VitalsRange.YEAR -> stringResource(R.string.vitals_period_year)
                    },
                    peak = peak,
                    floor = floor,
                    bars = bars,
                    workouts = summary.workoutsToday,
                    hasAttention = heartAnomalyReport.status == HeartAnomalyStatus.ATTENTION,
                    onClick = onHeartRateClick
                )
            }

            item {
                ActiveScoreAndLoadCard(
                    overview = watchFitnessOverview,
                    compact = true,
                    watchDataOnly = true,
                    onClick = onTrainingLoadClick
                )
            }

            item {
                SleepArchitectureCard(
                    session = sleepSession,
                    sleepMinutes = sleepMinutes,
                    napMinutes = daySleepSummary?.napMinutes ?: 0,
                    stageTotals = daySleepSummary?.stages,
                    sleepScore = sleepScore,
                    sleepGoalMinutes = sleepGoal,
                    dateTag = sleepDateTag,
                    emptyLabel = if (range == VitalsRange.DAY) stringResource(R.string.vitals_no_sleep_today) else stringResource(R.string.vitals_no_sleep_data),
                    onEditGoal = { showGoalDialog = true },
                    onClick = onSleepClick
                )
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Spo2Card(modifier = Modifier.weight(1f), spo2 = spo2, onClick = onSpO2Click)
                    StressVitalCard(modifier = Modifier.weight(1f), score = summary.latestStressScore, onClick = onStressClick)
                }
            }

            if (digestReport.hasAnyData) {
                item {
                    DigestConsistencyCard(
                        report = digestReport,
                        selectedPeriod = digestPeriod,
                        onSelectPeriod = { digestPeriod = it },
                        onSleepClick = onSleepClick
                    )
                }
            }

            item {
                WeeklyReportRow(
                    onExport = {
                        ReportPdfExporter.shareHealthSummaryPdf(context, summary)
                    }
                )
            }

            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .cmfCard()
                        .clickable(onClick = onWomensHealthClick)
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(Icons.Outlined.CalendarMonth, null, tint = CmfPrimary, modifier = Modifier.size(22.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.vitals_womens_health), fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = CmfOnSurface)
                        Text(stringResource(R.string.vitals_womens_health_sub), fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
                    }
                }
            }
        }
    }

    if (showGoalDialog) {
        GoalSettingsDialog(
            currentGoals = goals,
            onDismiss = { showGoalDialog = false },
            onSave = {
                saveGoalsAndSync(context, it)
                showGoalDialog = false
            }
        )
    }
}

@Composable
private fun RangeSelector(
    selected: VitalsRange,
    onSelected: (VitalsRange) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PillShape)
            .background(CmfSurfaceLow)
            .padding(4.dp)
    ) {
        VitalsRange.entries.forEach { option ->
            val isSelected = option == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(PillShape)
                    .then(
                        if (isSelected) {
                            Modifier
                                .shadow(2.dp, PillShape, ambientColor = SoftCardShadow, spotColor = SoftCardShadow)
                                .background(CmfSurfaceLowest)
                        } else {
                            Modifier
                        }
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onSelected(option) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(option.labelRes),
                    fontFamily = InterFontFamily,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    fontSize = 12.sp,
                    color = if (isSelected) CmfOnSurface else CmfOnSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun HeartTelemetryCard(
    bpm: Int?,
    delta: Int?,
    resting: Int?,
    restingPeriodLabel: String = "today",
    peak: HeartRateSample?,
    floor: HeartRateSample?,
    bars: List<HrBar>,
    workouts: List<SavedWorkout>,
    hasAttention: Boolean = false,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard()
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.MonitorHeart,
                        contentDescription = null,
                        tint = CmfPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.home_heart_rate),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        letterSpacing = 0.66.sp,
                        color = CmfOnSurfaceVariant
                    )
                    if (hasAttention) {
                        CmfStatusPill(
                            text = stringResource(R.string.vitals_hr_review_pill),
                            container = CmfError.copy(alpha = 0.14f),
                            content = CmfError
                        )
                    }
                }
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = bpm?.toString() ?: "--",
                        fontFamily = HeadlineFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 48.sp,
                        letterSpacing = (-1.4).sp,
                        color = CmfOnSurface
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "BPM",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 15.sp,
                        color = CmfOnSurfaceVariant,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                    if (delta != null && delta != 0) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Row(
                            modifier = Modifier
                                .padding(bottom = 10.dp)
                                .clip(PillShape)
                                .background(CmfTertiaryContainer.copy(alpha = 0.10f))
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (delta < 0) Icons.Outlined.TrendingDown else Icons.Outlined.TrendingUp,
                                contentDescription = null,
                                tint = CmfTertiary,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = "${if (delta > 0) "+" else ""}$delta BPM",
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp,
                                color = CmfTertiary
                            )
                        }
                    }
                }
                Row {
                    Text(
                        text = stringResource(R.string.vitals_resting_avg),
                        fontFamily = InterFontFamily,
                        fontSize = 13.sp,
                        color = CmfOnSurfaceVariant
                    )
                    Text(
                        text = if (resting != null) "$resting BPM" else "--",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        color = CmfOnSurface
                    )
                    Text(
                        text = " $restingPeriodLabel",
                        fontFamily = InterFontFamily,
                        fontSize = 13.sp,
                        color = CmfOnSurfaceVariant
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(CmfPrimaryFixed.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Favorite,
                    contentDescription = null,
                    tint = CmfPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = stringResource(R.string.vitals_dynamic_zones),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    letterSpacing = 0.66.sp,
                    color = CmfOnSurfaceVariant
                )
                Text(
                    text = peak?.let { stringResource(R.string.vitals_peak_bpm, it.bpm) } ?: stringResource(R.string.vitals_peak_empty),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    color = CmfPrimaryContainer
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(128.dp)
                    .clip(InnerShape)
                    .background(CmfSurfaceLow)
                    .padding(start = 4.dp, end = 4.dp, top = 16.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                bars.forEach { bar ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.BottomCenter
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight(bar.heightFrac.coerceIn(0.06f, 1f))
                                    .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                    .background(barColor(bar))
                            )
                        }
                        Text(
                            text = bar.label,
                            fontFamily = InterFontFamily,
                            fontWeight = if (bar.isPeak) FontWeight.Bold else FontWeight.SemiBold,
                            fontSize = 9.sp,
                            letterSpacing = 0.4.sp,
                            color = if (bar.isPeak) CmfPrimaryContainer else CmfOnSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            }
        }

        val is24h = AppTimeFormat.is24Hour(LocalContext.current)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ExtremaTile(
                modifier = Modifier.weight(1f),
                label = stringResource(R.string.vitals_daily_floor),
                value = floor?.bpm?.toString() ?: "--",
                caption = floor?.let { formatHrCaption(it, workouts, isFloor = true, is24Hour = is24h) } ?: stringResource(R.string.vitals_no_low_sample),
                icon = Icons.Outlined.Bedtime,
                iconBg = CmfSecondaryFixed,
                iconTint = CmfSecondary
            )
            ExtremaTile(
                modifier = Modifier.weight(1f),
                label = stringResource(R.string.vitals_cardio_peak),
                value = peak?.bpm?.toString() ?: "--",
                caption = peak?.let { formatHrCaption(it, workouts, isFloor = false, is24Hour = is24h) } ?: stringResource(R.string.vitals_no_peak_sample),
                icon = Icons.Outlined.Bolt,
                iconBg = CmfPrimaryFixed,
                iconTint = CmfPrimary
            )
        }
    }
}

@Composable
private fun RowScope.ExtremaTile(
    modifier: Modifier = Modifier,
    label: String,
    value: String,
    caption: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconBg: Color,
    iconTint: Color
) {
    Row(
        modifier = modifier
            .clip(InnerShape)
            .background(CmfSurfaceLow)
            .padding(12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(
                text = label.uppercase(Locale.getDefault()),
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                letterSpacing = 0.66.sp,
                color = CmfOnSurfaceVariant
            )
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = value,
                    fontFamily = HeadlineFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 18.sp,
                    color = CmfOnSurface
                )
                Text(
                    text = " BPM",
                    fontFamily = InterFontFamily,
                    fontSize = 13.sp,
                    color = CmfOnSurfaceVariant,
                    modifier = Modifier.padding(bottom = 1.dp)
                )
            }
            Text(
                text = caption,
                fontFamily = InterFontFamily,
                fontSize = 11.sp,
                color = CmfOnSurfaceVariant
            )
        }
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(iconBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun SleepArchitectureCard(
    session: com.cmfwatch.companion.domain.models.SleepSession?,
    sleepMinutes: Int?,
    napMinutes: Int = 0,
    stageTotals: SleepAnalytics.StageTotals? = null,
    sleepScore: Int?,
    sleepGoalMinutes: Int = 480,
    dateTag: String? = null,
    emptyLabel: String = "Total Duration",
    onEditGoal: () -> Unit = {},
    onClick: () -> Unit
) {
    val duration = sleepMinutes?.let { "${it / 60}h ${it % 60}m" } ?: "--"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard()
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.DarkMode,
                        contentDescription = null,
                        tint = CmfSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.vitals_sleep_arch),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        letterSpacing = 0.66.sp,
                        color = CmfOnSurfaceVariant
                    )
                    if (dateTag != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = dateTag,
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.sp,
                            color = CmfSecondary,
                            modifier = Modifier
                                .clip(PillShape)
                                .background(CmfSecondary.copy(alpha = 0.12f))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    if (napMinutes > 0) {
                        Spacer(modifier = Modifier.width(6.dp))
                        val napShort = if (napMinutes >= 60) "${napMinutes / 60}h ${napMinutes % 60}m" else "${napMinutes}m"
                        Text(
                            text = stringResource(R.string.sleep_includes_nap, napShort),
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.sp,
                            color = CmfTertiary,
                            modifier = Modifier
                                .clip(PillShape)
                                .background(CmfTertiaryContainer.copy(alpha = 0.12f))
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Text(
                        text = duration,
                        fontFamily = HeadlineFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 36.sp,
                        letterSpacing = (-0.7).sp,
                        color = CmfOnSurface
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (sleepMinutes == null && session == null) emptyLabel else stringResource(R.string.vitals_total_duration),
                        fontFamily = InterFontFamily,
                        fontSize = 13.sp,
                        color = CmfOnSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
            }
            Row(
                modifier = Modifier
                    .clip(PillShape)
                    .background(CmfTertiaryContainer.copy(alpha = 0.10f))
                    .clickable(onClick = onEditGoal)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = CmfTertiary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                val goalShort = formatSleepGoalLabel(sleepGoalMinutes)
                Text(
                    text = sleepScore?.let { stringResource(R.string.vitals_goal_pct, it, goalShort) }
                        ?: stringResource(R.string.vitals_goal_label, goalShort),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = CmfTertiary
                )
            }
        }

        val resolvedStages = stageTotals ?: session?.let { SleepAnalytics.stageTotals(it) }
        val hasEpochs = resolvedStages != null
        val totalSec = if (hasEpochs) ((sleepMinutes ?: session?.totalSleepMinutes ?: 1) * 60).toFloat().coerceAtLeast(1f) else 1f

        val deepSec = if (resolvedStages != null) resolvedStages.deepMinutes * 60 else 0
        val coreSec = if (resolvedStages != null) resolvedStages.lightMinutes * 60 else 0
        val remSec = if (resolvedStages != null) resolvedStages.remMinutes * 60 else 0
        val awakeSec = if (resolvedStages != null) resolvedStages.awakeMinutes * 60 else 0

        val deep = if (hasEpochs) (deepSec / totalSec).coerceIn(0.05f, 1f) else 0.25f
        val core = if (hasEpochs) (coreSec / totalSec).coerceIn(0.05f, 1f) else 0.25f
        val rem = if (hasEpochs) (remSec / totalSec).coerceIn(0.05f, 1f) else 0.25f
        val awake = if (hasEpochs) (awakeSec / totalSec).coerceIn(0.05f, 1f) else 0.25f

        val deepText = if (hasEpochs) formatMins(deepSec / 60) else "--"
        val coreText = if (hasEpochs) formatMins(coreSec / 60) else "--"
        val remText = if (hasEpochs) formatMins(remSec / 60) else "--"
        val awakeText = if (hasEpochs) formatMins(awakeSec / 60) else "--"

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (hasEpochs) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(16.dp)
                        .clip(PillShape)
                        .background(CmfSurfaceHigh)
                        .padding(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    StageSeg(deep, CmfSecondaryContainer)
                    StageSeg(core, CmfSecondary)
                    StageSeg(rem, CmfSecondaryFixedDim)
                    StageSeg(awake, CmfOutlineVariant)
                }
            }
            Row(modifier = Modifier.fillMaxWidth()) {
                StageLegend(stringResource(R.string.widget_sleep_deep), CmfSecondaryContainer, deepText)
                StageLegend(stringResource(R.string.widget_sleep_core), CmfSecondary, coreText)
                StageLegend(stringResource(R.string.widget_sleep_rem), CmfSecondaryFixedDim, remText)
                StageLegend(stringResource(R.string.widget_sleep_awake), CmfOutlineVariant, awakeText)
            }
            if (!hasEpochs && sleepMinutes != null && sleepMinutes > 0) {
                Text(
                    text = stringResource(R.string.vitals_sleep_stages_hint),
                    fontFamily = InterFontFamily,
                    fontSize = 11.sp,
                    color = CmfOnSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }

    }
}

@Composable
private fun RowScope.StageSeg(weight: Float, color: Color) {
    Box(
        modifier = Modifier
            .weight(weight.coerceAtLeast(0.04f))
            .fillMaxSize()
            .clip(RoundedCornerShape(50))
            .background(color)
    )
}

@Composable
private fun RowScope.StageLegend(label: String, color: Color, value: String) {
    Column(
        modifier = Modifier.weight(1f),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp,
                color = CmfOnSurfaceVariant
            )
        }
        Text(
            text = value,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = CmfOnSurface,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

@Composable
private fun SleepMiniStat(
    modifier: Modifier,
    label: String,
    value: String,
    unit: String,
    note: String,
    noteColor: Color = CmfOnSurfaceVariant
) {
    Column(
        modifier = modifier
            .clip(InnerShape)
            .background(CmfSurfaceLow)
            .padding(10.dp)
    ) {
        Text(
            text = label.uppercase(Locale.getDefault()),
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.sp,
            color = CmfOnSurfaceVariant
        )
        Text(
            text = value,
            fontFamily = HeadlineFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
            color = CmfOnSurface,
            modifier = Modifier.padding(top = 4.dp)
        )
        Text(
            text = unit,
            fontFamily = InterFontFamily,
            fontSize = 10.sp,
            color = CmfOnSurfaceVariant
        )
        Text(
            text = note,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 9.sp,
            color = noteColor,
        )
    }
}

@Composable
private fun Spo2Card(spo2: Int?, modifier: Modifier = Modifier, onClick: () -> Unit = {}) {
    Column(
        modifier = modifier
            .height(210.dp)
            .cmfCard()
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = stringResource(R.string.vitals_spo2_level),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    letterSpacing = 0.66.sp,
                    color = CmfOnSurfaceVariant
                )
                Icon(
                    imageVector = Icons.Outlined.WaterDrop,
                    contentDescription = null,
                    tint = CmfPrimaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = spo2?.let { "$it%" } ?: "--%",
                fontFamily = HeadlineFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 36.sp,
                letterSpacing = (-0.7).sp,
                color = CmfOnSurface,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(PillShape)
                .background(CmfSurfaceHigh)
        ) {
            if (spo2 != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth((spo2 / 100f).coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(PillShape)
                        .background(CmfPrimaryContainer)
                )
            }
        }
        Row(
            modifier = Modifier.padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.CheckCircle,
                contentDescription = null,
                tint = if (spo2 != null && spo2 >= 95) CmfTertiary else CmfOnSurfaceVariant,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = when {
                    spo2 == null -> stringResource(R.string.vitals_spo2_waiting)
                    spo2 >= 95 -> stringResource(R.string.vitals_spo2_normal_range)
                    else -> stringResource(R.string.vitals_spo2_below)
                },
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                color = if (spo2 != null && spo2 >= 95) CmfTertiary else CmfOnSurfaceVariant
            )
        }
    }
}

@Composable
private fun StressVitalCard(score: Int?, modifier: Modifier = Modifier, onClick: () -> Unit = {}) {
    Column(
        modifier = modifier
            .height(210.dp)
            .cmfCard()
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = stringResource(R.string.home_stress),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    letterSpacing = 0.66.sp,
                    color = CmfOnSurfaceVariant
                )
                Icon(
                    imageVector = Icons.Outlined.SelfImprovement,
                    contentDescription = null,
                    tint = CmfTertiaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = score?.toString() ?: "--",
                fontFamily = HeadlineFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 36.sp,
                letterSpacing = (-0.7).sp,
                color = CmfOnSurface,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(PillShape)
                .background(CmfSurfaceHigh)
        ) {
            if (score != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth((score / 100f).coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(PillShape)
                        .background(CmfTertiaryContainer)
                )
            }
        }
        val stressText = when {
            score == null -> stringResource(R.string.vitals_stress_waiting)
            score < 30 -> stringResource(R.string.vitals_stress_relaxed)
            score < 60 -> stringResource(R.string.vitals_stress_normal)
            score < 80 -> stringResource(R.string.vitals_stress_moderate)
            else -> stringResource(R.string.vitals_stress_high)
        }
        Text(
            text = stressText,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            color = CmfOnSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp)
        )
    }
}

@Composable
private fun WeeklyReportRow(onExport: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard()
            .padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(CmfSurfaceContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Description,
                    contentDescription = null,
                    tint = CmfOnSurface,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.vitals_health_summary),
                        fontFamily = HeadlineFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = CmfOnSurface
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Outlined.Verified,
                        contentDescription = null,
                        tint = CmfTertiaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.vitals_health_summary_sub),
                    fontFamily = InterFontFamily,
                    fontSize = 13.sp,
                    color = CmfOnSurfaceVariant
                )
            }
        }
        Row(
            modifier = Modifier
                .clip(PillShape)
                .background(CmfPrimaryContainer)
                .clickable(onClick = onExport)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.FileDownload,
                contentDescription = null,
                tint = CmfOnPrimary,
                modifier = Modifier.size(15.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "PDF",
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = CmfOnPrimary
            )
        }
    }
}

@Composable
private fun barColor(bar: HrBar): Color = when {
    bar.bpm <= 0 -> CmfPrimaryContainer.copy(alpha = 0.12f)
    bar.isPeak -> CmfPrimaryContainer
    bar.isFloor -> CmfSecondaryContainer.copy(alpha = 0.40f)
    else -> CmfPrimaryContainer.copy(alpha = (0.20f + bar.heightFrac * 0.35f).coerceAtMost(0.55f))
}

private fun buildHrBars(samples: List<HeartRateSample>, range: VitalsRange): List<HrBar> {
    val zone = ZoneId.systemDefault()
    val buckets: List<Pair<String, List<Int>>> = when (range) {
        VitalsRange.DAY -> {
            val labels = listOf("12A", "03A", "06A", "09A", "12P", "03P", "06P", "09P", "11P")
            val groups = List(9) { mutableListOf<Int>() }
            samples.forEach { sample ->
                val hour = sample.timestamp.atZone(zone).hour
                val idx = when (hour) {
                    in 0..2 -> 0
                    in 3..5 -> 1
                    in 6..8 -> 2
                    in 9..11 -> 3
                    in 12..14 -> 4
                    in 15..17 -> 5
                    in 18..20 -> 6
                    in 21..22 -> 7
                    else -> 8
                }
                groups[idx].add(sample.bpm)
            }
            labels.zip(groups)
        }
        VitalsRange.WEEK -> {
            val labels = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
            val groups = List(7) { mutableListOf<Int>() }
            samples.forEach { sample ->
                val idx = sample.timestamp.atZone(zone).dayOfWeek.value - 1
                groups[idx].add(sample.bpm)
            }
            labels.zip(groups)
        }
        VitalsRange.MONTH -> {
            val labels = listOf("W1", "W2", "W3", "W4")
            val groups = List(4) { mutableListOf<Int>() }
            samples.forEach { sample ->
                val week = ((sample.timestamp.atZone(zone).dayOfMonth - 1) / 7).coerceIn(0, 3)
                groups[week].add(sample.bpm)
            }
            labels.zip(groups)
        }
        VitalsRange.YEAR -> {
            val labels = (1..12).map {
                java.time.Month.of(it).getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(3)
            }
            val groups = List(12) { mutableListOf<Int>() }
            samples.forEach { sample ->
                groups[sample.timestamp.atZone(zone).monthValue - 1].add(sample.bpm)
            }
            labels.zip(groups)
        }
    }

    val averages = buckets.map { (_, values) -> values.maxOrNull() ?: 0 }
    val maxBpm = averages.maxOrNull()?.coerceAtLeast(1) ?: 1
    val peakIdx = averages.indices.maxByOrNull { averages[it] }
    val floorIdx = averages.indices.filter { averages[it] > 0 }.minByOrNull { averages[it] }

    return buckets.mapIndexed { i, (label, _) ->
        val bpm = averages[i]
        HrBar(
            label = label,
            bpm = bpm,
            heightFrac = if (bpm <= 0) 0.08f else (bpm / maxBpm.toFloat()).coerceIn(0.12f, 1f),
            isPeak = peakIdx == i && bpm > 0,
            isFloor = floorIdx == i && bpm > 0
        )
    }
}

internal fun formatHrCaption(
    sample: HeartRateSample,
    workouts: List<SavedWorkout>,
    isFloor: Boolean,
    zone: ZoneId = ZoneId.systemDefault(),
    is24Hour: Boolean = true
): String {
    val zoned = sample.timestamp.atZone(zone)
    val time = AppTimeFormat.formatHm(is24Hour, sample.timestamp, zone)
    val activeWorkout = if (!isFloor) {
        workouts.firstOrNull { w ->
            val durSec = if (w.durationSeconds > 0) w.durationSeconds.toLong() else w.durationMinutes * 60L
            val start = w.startTime.minusSeconds(120)
            val end = w.startTime.plusSeconds(durSec + 180)
            !sample.timestamp.isBefore(start) && !sample.timestamp.isAfter(end)
        }
    } else null
    val period = when (zoned.hour) {
        in 0..4 -> "Overnight"
        in 5..11 -> "Morning"
        in 12..16 -> "Afternoon"
        in 17..20 -> "Evening"
        else -> "Night"
    }
    val tag = activeWorkout?.type?.ifBlank { "Workout" } ?: period
    return "$time · $tag"
}

private fun formatMins(total: Int): String {
    val hours = total / 60
    val minutes = total % 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}

@Composable
private fun DigestConsistencyCard(
    report: PeriodDigestReport,
    selectedPeriod: DigestPeriod,
    onSelectPeriod: (DigestPeriod) -> Unit,
    onSleepClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard()
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = stringResource(R.string.digest_card_title),
                    fontFamily = HeadlineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = CmfOnSurface
                )
                Text(
                    text = stringResource(
                        if (selectedPeriod == DigestPeriod.WEEK) R.string.digest_sub_7d else R.string.digest_sub_30d
                    ),
                    fontFamily = InterFontFamily,
                    fontSize = 12.sp,
                    color = CmfOnSurfaceVariant
                )
            }
            Row(
                modifier = Modifier
                    .clip(PillShape)
                    .background(CmfSurfaceContainer)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                listOf(DigestPeriod.WEEK to R.string.digest_period_7d, DigestPeriod.MONTH to R.string.digest_period_30d).forEach { (p, labelRes) ->
                    val active = p == selectedPeriod
                    Box(
                        modifier = Modifier
                            .clip(PillShape)
                            .background(if (active) CmfSurfaceLowest else Color.Transparent)
                            .clickable { onSelectPeriod(p) }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = stringResource(labelRes),
                            fontFamily = InterFontFamily,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            fontSize = 11.sp,
                            color = if (active) CmfOnSurface else CmfOnSurfaceVariant
                        )
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DigestStatTile(
                label = stringResource(R.string.digest_avg_steps),
                value = report.avgDailySteps?.let { NumberFormat.getIntegerInstance().format(it) } ?: "--",
                delta = report.stepsDeltaPercent?.let { d -> "${if (d >= 0) "+" else ""}$d%" },
                positiveGood = true,
                deltaRaw = report.stepsDeltaPercent,
                modifier = Modifier.weight(1f)
            )
            DigestStatTile(
                label = stringResource(R.string.digest_avg_sleep),
                value = report.avgSleepMinutes?.let { formatMins(it) } ?: "--",
                delta = report.sleepDeltaMinutes?.let { d -> "${if (d >= 0) "+" else "-"}${abs(d)}m" },
                positiveGood = true,
                deltaRaw = report.sleepDeltaMinutes,
                modifier = Modifier.weight(1f).clickable(onClick = onSleepClick)
            )
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DigestStatTile(
                label = stringResource(R.string.digest_resting_hr),
                value = report.avgRestingBpm?.let { "$it bpm" } ?: "--",
                delta = report.restingBpmDelta?.let { d -> "${if (d >= 0) "+" else ""}$d bpm" },
                positiveGood = false,
                deltaRaw = report.restingBpmDelta,
                modifier = Modifier.weight(1f)
            )
            DigestStatTile(
                label = stringResource(R.string.digest_workouts_min),
                value = if (report.workoutCount > 0) "${report.totalWorkoutMinutes}m (${report.workoutCount})" else "0m",
                delta = report.workoutMinutesDelta?.let { d -> "${if (d >= 0) "+" else ""}${d}m" },
                positiveGood = true,
                deltaRaw = report.workoutMinutesDelta,
                modifier = Modifier.weight(1f)
            )
        }

        if (report.sleepDebtMinutes != null || report.bedtimeVariabilityMinutes != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(InnerShape)
                    .background(CmfSurfaceLow)
                    .clickable(onClick = onSleepClick)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.digest_sleep_consistency),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = CmfOnSurface
                    )
                    val debtLine = report.sleepDebtMinutes?.let { debt ->
                        if (debt > 15) stringResource(R.string.digest_sleep_debt_fmt, formatMins(debt))
                        else if (debt < -15) stringResource(R.string.digest_sleep_surplus_fmt, formatMins(abs(debt)))
                        else stringResource(R.string.digest_sleep_on_target)
                    } ?: ""
                    val regularityLine = report.bedtimeVariabilityMinutes?.let { sd ->
                        val bandText = when (report.regularityBand) {
                            SleepRegularityBand.STEADY -> stringResource(R.string.digest_reg_steady)
                            SleepRegularityBand.VARIABLE -> stringResource(R.string.digest_reg_variable)
                            SleepRegularityBand.IRREGULAR -> stringResource(R.string.digest_reg_irregular)
                            null -> ""
                        }
                        stringResource(R.string.digest_bedtime_sd_fmt, bandText, sd)
                    } ?: stringResource(R.string.digest_bedtime_need_more, report.sleepNightsTracked)
                    Text(
                        text = listOf(debtLine, regularityLine).filter { it.isNotEmpty() }.joinToString(" · "),
                        fontFamily = InterFontFamily,
                        fontSize = 11.sp,
                        color = CmfOnSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun DigestStatTile(
    label: String,
    value: String,
    delta: String?,
    positiveGood: Boolean,
    deltaRaw: Int?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(InnerShape)
            .background(CmfSurfaceLow)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(label, fontFamily = InterFontFamily, fontSize = 11.sp, color = CmfOnSurfaceVariant)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(value, fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = CmfOnSurface)
            if (delta != null && deltaRaw != null) {
                val good = if (positiveGood) deltaRaw >= 0 else deltaRaw <= 0
                val tint = if (deltaRaw == 0) CmfOnSurfaceVariant else if (good) CmfTertiaryContainer else CmfError
                Text(
                    text = delta,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    color = tint
                )
            }
        }
    }
}

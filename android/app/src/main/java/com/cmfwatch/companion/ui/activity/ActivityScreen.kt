package com.cmfwatch.companion.ui.activity

import android.widget.Toast
import com.cmfwatch.companion.features.AppTimeFormat
import com.cmfwatch.companion.features.AppUnits
import com.cmfwatch.companion.features.WatchSettingsStore
import com.cmfwatch.companion.ui.export.ReportPdfExporter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsBike
import androidx.compose.material.icons.automirrored.outlined.DirectionsRun
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Pool
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Timelapse
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.R
import com.cmfwatch.companion.domain.algorithms.FitnessLoadOverview
import com.cmfwatch.companion.domain.algorithms.PersonalRecordsEngine
import com.cmfwatch.companion.domain.algorithms.PersonalRecordsReport
import com.cmfwatch.companion.domain.algorithms.WorkoutAnalytics
import com.cmfwatch.companion.domain.models.CmfSport
import com.cmfwatch.companion.domain.models.DashboardSummary
import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.domain.models.SportCategory
import com.cmfwatch.companion.storage.SavedWorkout
import com.cmfwatch.companion.storage.UserGoalStore
import com.cmfwatch.companion.storage.UserGoals
import com.cmfwatch.companion.ui.components.CmfAppHeader
import com.cmfwatch.companion.ui.components.CmfDialogActions
import com.cmfwatch.companion.ui.components.CmfPageHeader
import com.cmfwatch.companion.ui.components.CmfPopupDialog
import com.cmfwatch.companion.ui.components.CmfPulseDot
import com.cmfwatch.companion.ui.components.CmfSectionLabel
import com.cmfwatch.companion.ui.components.cmfCard
import com.cmfwatch.companion.ui.components.isCmfConnected
import com.cmfwatch.companion.ui.theme.CmfBackground
import com.cmfwatch.companion.ui.theme.CmfError
import com.cmfwatch.companion.ui.theme.CmfErrorContainer
import com.cmfwatch.companion.ui.theme.CmfOnErrorContainer
import com.cmfwatch.companion.ui.theme.CmfOnPrimary
import com.cmfwatch.companion.ui.theme.CmfOnSecondaryFixedVariant
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfOnTertiaryFixed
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
import com.cmfwatch.companion.ui.theme.CmfTertiaryFixed
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val PillShape = RoundedCornerShape(50)
private val InnerShape = RoundedCornerShape(16.dp)
private val OrangeGlow = Color(0x59FF5722)

@Composable
fun ActivityScreen(
    summary: DashboardSummary,
    accountInitials: String? = null,
    onAvatarClick: () -> Unit = {},
    onOpenLiveWorkout: () -> Unit = {},
    onWorkoutClick: (SavedWorkout) -> Unit = {},
    onSyncNow: () -> Unit = {},
    onStartWorkout: (CmfSport, (Boolean) -> Unit) -> Unit = { _, cb -> cb(false) },
    onPauseToggle: () -> Unit = {},
    onStopWorkout: () -> Unit = {},
    onOpenSteps: () -> Unit = {},
    onOpenDistance: () -> Unit = {},
    onOpenFitness: () -> Unit = {},
    onOpenVolume: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val distMetric = WatchSettingsStore.getInstance(context).settings.collectAsState().value.effectiveDistanceMetric()
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val goalStore = remember { UserGoalStore(context) }
    val goalVersion by UserGoalStore.version.collectAsState()
    var goals by remember(goalVersion) { mutableStateOf(goalStore.getGoals()) }
    var showGoalDialog by remember { mutableStateOf(false) }
    var showSportPicker by remember { mutableStateOf(false) }
    var selectedSport by remember { mutableStateOf(CmfSport.OUTDOOR_WALK) }

    val workouts = summary.workoutsToday
    val allWorkouts = summary.workoutsAll
    // "Weekly" figures cover the last 7 days, not all history.
    val weekStart = remember { java.time.LocalDate.now().minusDays(6).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant() }
    val effectiveWorkouts = allWorkouts.filter { !it.startTime.isBefore(weekStart) }
    val weeklyKm = effectiveWorkouts.sumOf { it.distanceKm.toDouble() }.toFloat()
    val weeklyGoal = goals.weeklyDistanceGoalKm
    val goalPct = if (weeklyGoal > 0f) ((weeklyKm / weeklyGoal) * 100f).roundToInt().coerceAtMost(999) else 0
    val activeMinutes = effectiveWorkouts.sumOf { it.durationMinutes }
    val energy = effectiveWorkouts.sumOf { it.caloriesKcal }
    val latest = allWorkouts.maxByOrNull { it.startTime } ?: workouts.maxByOrNull { it.startTime }
    val watchFitnessOverview = remember(allWorkouts, summary.watchVitalityDays, today) {
        WorkoutAnalytics.buildWatchOnlyFitnessOverview(allWorkouts, summary.watchVitalityDays, zone = zone)
    }
    val personalRecords = remember(summary.stepIntervalsAll, allWorkouts, summary.sleepSessionsAll, goals.stepGoal, today) {
        PersonalRecordsEngine.compute(
            stepIntervals = summary.stepIntervalsAll,
            workouts = allWorkouts,
            sleepSessions = summary.sleepSessionsAll,
            stepGoal = goals.stepGoal,
            today = today,
            zone = zone
        )
    }
    val peakBarColor = CmfPrimaryContainer
    val todayBarColor = CmfSecondaryContainer.copy(alpha = 0.80f)
    val activeBarColor = CmfSurfaceHigh
    val emptyBarColor = CmfSurfaceContainer
    val dayBars = remember(effectiveWorkouts, peakBarColor, todayBarColor, activeBarColor, emptyBarColor) {
        weeklyBars(effectiveWorkouts, peakBarColor, todayBarColor, activeBarColor, emptyBarColor)
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(CmfBackground)
    ) {
        CmfAppHeader(
            connected = summary.connectionState.isCmfConnected(),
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
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CmfPageHeader(
                        title = stringResource(R.string.workouts_title),
                        eyebrow = stringResource(R.string.workouts_eyebrow),
                        badge = stringResource(R.string.badge_beta)
                    )

                    val connected = summary.connectionState.isCmfConnected()
                    if (summary.isWorkoutActive) {
                        LiveWorkoutCard(
                            workoutType = summary.activeWorkoutType,
                            bpm = summary.liveWorkoutBpm ?: summary.latestHeartRate,
                            durationSec = summary.liveWorkoutDurationSec,
                            caloriesKcal = summary.liveWorkoutCaloriesKcal,
                            distanceMeters = summary.liveWorkoutDistanceMeters,
                            steps = summary.liveWorkoutSteps,
                            isPaused = summary.isWorkoutPaused,
                            canControlWatch = connected && summary.isWorkoutLinked,
                            onPauseToggle = onPauseToggle,
                            onEndWorkout = onStopWorkout,
                            onOpenLive = onOpenLiveWorkout
                        )
                    } else {
                        StartWorkoutCard(
                            selectedSport = selectedSport,
                            connected = connected,
                            onSelectSport = { selectedSport = it },
                            onOpenAllSports = { showSportPicker = true },
                            onStart = {
                                onStartWorkout(selectedSport) { ok ->
                                    val msg = if (ok) "${selectedSport.displayName} started on the watch"
                                    else "The watch didn't confirm ${selectedSport.displayName}. Check the watch and connection."
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            },
                            onSyncNow = onSyncNow
                        )
                    }
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CmfSectionLabel(stringResource(R.string.workouts_todays_activity))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        DashboardMetricTile(
                            title = stringResource(R.string.workouts_steps),
                            value = summary.todaySteps?.let { NumberFormat.getIntegerInstance().format(it) } ?: "--",
                            subtitle = stringResource(R.string.workouts_day_goal_fmt, NumberFormat.getIntegerInstance().format(goals.stepGoal)),
                            goalProgress = summary.todaySteps?.toFloat()?.div(goals.stepGoal.coerceAtLeast(1).toFloat()),
                            modifier = Modifier.weight(1f),
                            onClick = onOpenSteps
                        )
                        DashboardMetricTile(
                            title = stringResource(R.string.workout_distance_label),
                            value = summary.todayDistanceKm?.let { AppUnits.formatDistance(it, distMetric, decimals = 1) } ?: "--",
                            subtitle = stringResource(R.string.workouts_day_goal_fmt, AppUnits.formatDistance(goals.distanceGoalKm, distMetric, decimals = 1)),
                            goalProgress = summary.todayDistanceKm?.div(goals.distanceGoalKm.coerceAtLeast(0.1f)),
                            modifier = Modifier.weight(1f),
                            onClick = onOpenDistance
                        )
                    }
                    ActiveScoreAndLoadCard(
                        overview = watchFitnessOverview,
                        compact = true,
                        watchDataOnly = true,
                        onClick = onOpenFitness
                    )
                }
            }

            item {
                WeeklyTrainingGlance(
                    weeklyKm = weeklyKm,
                    weeklyGoalKm = weeklyGoal,
                    goalPct = goalPct,
                    sessions = effectiveWorkouts.size,
                    activeMinutes = activeMinutes,
                    energy = energy,
                    bars = dayBars,
                    onClick = onOpenVolume
                )
            }

            item {
                LatestSessionCard(
                    workout = latest,
                    avgHr = latest?.avgHr?.takeIf { it > 0 },
                    maxHr = latest?.maxHr?.takeIf { it > 0 },
                    onOpenDetail = latest?.let { w -> { onWorkoutClick(w) } },
                    onShare = {
                        if (latest != null) {
                            com.cmfwatch.companion.ui.export.WorkoutShareImageRenderer.shareWorkoutImage(context, latest, summary)
                        } else {
                            Toast.makeText(context, "No workout recorded yet", Toast.LENGTH_SHORT).show()
                        }
                    }
                )
            }

            if (personalRecords.hasAnyRecord || personalRecords.stepGoalDaysTotal > 0) {
                item {
                    PersonalRecordsSection(
                        report = personalRecords,
                        zone = zone,
                        onOpenWorkout = onWorkoutClick
                    )
                }
            }

            item {
                HistoryLinkRow(count = allWorkouts.size, onClick = onOpenHistory)
            }

        }
    }

    if (showGoalDialog) {
        GoalSettingsDialog(
            currentGoals = goals,
            onDismiss = { showGoalDialog = false },
            onSave = {
                saveGoalsAndSync(context, it)
                goals = it
                showGoalDialog = false
            }
        )
    }

    if (showSportPicker) {
        SportPickerDialog(
            selected = selectedSport,
            onSelect = { sport ->
                selectedSport = sport
                showSportPicker = false
            },
            onDismiss = { showSportPicker = false }
        )
    }
}

@Composable
private fun DashboardMetricTile(
    title: String,
    value: String,
    subtitle: String,
    goalProgress: Float?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier.height(112.dp).cmfCard().clickable(onClick = onClick).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(title, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = CmfOnSurfaceVariant)
            CircularProgressIndicator(
                progress = { goalProgress?.coerceIn(0f, 1f) ?: 0f },
                modifier = Modifier.size(24.dp),
                color = CmfPrimaryContainer,
                trackColor = CmfSurfaceContainer,
                strokeWidth = 2.5.dp
            )
        }
        Column {
            Text(value, fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 23.sp, color = CmfOnSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, fontFamily = InterFontFamily, fontSize = 11.sp, color = CmfOnSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun MiniTrendBars(
    values: List<Float?>,
    labels: List<String>,
    color: Color
) {
    val maxValue = values.filterNotNull().maxOrNull()?.coerceAtLeast(1f) ?: 1f
    Row(
        Modifier.fillMaxWidth().height(33.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        values.takeLast(7).forEachIndexed { index, value ->
            val fraction = value?.takeIf { it > 0f }?.div(maxValue)?.coerceIn(0.06f, 1f) ?: 0f
            Box(Modifier.weight(1f).fillMaxHeight()) {
                if (fraction > 0f) {
                    Box(
                        Modifier.width(8.dp).fillMaxHeight(fraction).align(Alignment.BottomCenter)
                            .clip(PillShape)
                            .background(if (index == values.takeLast(7).lastIndex) color else color.copy(alpha = 0.55f))
                    )
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        labels.takeLast(7).forEachIndexed { index, label ->
            Text(
                label,
                modifier = Modifier.weight(1f),
                fontFamily = InterFontFamily,
                fontWeight = if (index == labels.takeLast(7).lastIndex) FontWeight.SemiBold else FontWeight.Normal,
                fontSize = 9.sp,
                color = if (index == labels.takeLast(7).lastIndex) CmfPrimary else CmfOnSurfaceVariant
            )
        }
    }
}

@Composable
private fun WeeklyTrainingGlance(
    weeklyKm: Float,
    weeklyGoalKm: Float,
    goalPct: Int,
    sessions: Int,
    activeMinutes: Int,
    energy: Int,
    bars: List<DayBar>,
    onClick: () -> Unit
) {
    val progress = if (weeklyGoalKm > 0f) (weeklyKm / weeklyGoalKm).coerceIn(0f, 1f) else 0f
    Column(
        modifier = Modifier.fillMaxWidth().cmfCard().clickable(onClick = onClick).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text(stringResource(R.string.workouts_this_week), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = .66.sp, color = CmfOnSurfaceVariant)
                Text(stringResource(R.string.workouts_training_volume), fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = CmfOnSurface)
            }
            Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = CmfOnSurfaceVariant)
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
            val distMetric = WatchSettingsStore.getInstance(LocalContext.current).settings.collectAsState().value.effectiveDistanceMetric()
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(stringResource(R.string.workouts_distance), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 10.sp, letterSpacing = .5.sp, color = CmfOnSurfaceVariant)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(AppUnits.formatDistanceNumber(weeklyKm, distMetric, decimals = 1), fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 34.sp, color = CmfOnSurface)
                    Spacer(Modifier.width(4.dp))
                    Text(AppUnits.distanceUnitLabel(distMetric), fontFamily = InterFontFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = CmfOnSurfaceVariant, modifier = Modifier.padding(bottom = 5.dp))
                }
                Text(stringResource(R.string.workouts_weekly_goal_fmt, AppUnits.formatDistance(weeklyGoalKm, distMetric, decimals = 0)), fontFamily = InterFontFamily, fontSize = 11.sp, color = CmfOnSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("$goalPct%", fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = CmfPrimary)
                Text(stringResource(R.string.workouts_of_goal), fontFamily = InterFontFamily, fontSize = 11.sp, color = CmfOnSurfaceVariant)
            }
        }
        Box(Modifier.fillMaxWidth().height(7.dp).clip(PillShape).background(CmfSurfaceContainer)) {
            if (progress > 0f) {
                Box(Modifier.fillMaxWidth(progress.coerceAtLeast(0.03f)).fillMaxHeight().clip(PillShape).background(CmfPrimaryContainer))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            GlanceValue(sessions.toString(), stringResource(R.string.workouts_sessions))
            GlanceValue("${activeMinutes}m", stringResource(R.string.workouts_active))
            GlanceValue("${energy} kcal", stringResource(R.string.workouts_energy))
        }
        MiniWeekBars(bars)
    }
}

@Composable
private fun GlanceValue(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontFamily = HeadlineFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = CmfOnSurface)
        Text(label, fontFamily = InterFontFamily, fontSize = 10.sp, color = CmfOnSurfaceVariant)
    }
}

@Composable
private fun MiniWeekBars(bars: List<DayBar>) {
    Row(Modifier.fillMaxWidth().height(54.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
        bars.forEach { bar ->
            Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                Box(
                    Modifier
                        .width(12.dp)
                        .height(34.dp * bar.heightFrac.coerceIn(.08f, 1f))
                        .clip(PillShape)
                        .background(bar.color)
                )
                Text(
                    bar.label,
                    fontFamily = InterFontFamily,
                    fontSize = 9.sp,
                    color = if (bar.isPeak) CmfPrimary else CmfOnSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun PersonalRecordsSection(
    report: PersonalRecordsReport,
    zone: ZoneId,
    onOpenWorkout: (SavedWorkout) -> Unit
) {
    val dateFmt = remember { java.time.format.DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CmfSectionLabel(stringResource(R.string.pr_section_title))
        Column(
            modifier = Modifier.fillMaxWidth().cmfCard().padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrStreakChip(
                    value = stringResource(R.string.pr_days_fmt, report.currentStepStreakDays),
                    label = stringResource(R.string.pr_current_streak),
                    highlighted = report.currentStepStreakDays > 0,
                    modifier = Modifier.weight(1f)
                )
                PrStreakChip(
                    value = stringResource(R.string.pr_days_fmt, report.bestStepStreakDays),
                    label = stringResource(R.string.pr_best_streak),
                    highlighted = false,
                    modifier = Modifier.weight(1f)
                )
                PrStreakChip(
                    value = "${report.totalWorkouts}",
                    label = stringResource(R.string.pr_total_sessions),
                    highlighted = false,
                    modifier = Modifier.weight(1f)
                )
            }

            val distMetric = WatchSettingsStore.getInstance(LocalContext.current).settings.collectAsState().value.effectiveDistanceMetric()
            val items = buildList<Triple<String, String, Pair<String, SavedWorkout?>>> {
                report.bestStepsDay?.let { r ->
                    add(
                        Triple(
                            stringResource(R.string.pr_best_steps),
                            NumberFormat.getIntegerInstance().format(r.steps),
                            r.date.format(dateFmt) to null
                        )
                    )
                }
                report.longestDistanceWorkout?.let { w ->
                    add(
                        Triple(
                            stringResource(R.string.pr_longest_distance),
                            AppUnits.formatDistance(w.distanceKm, distMetric),
                            "${w.type} · ${w.startTime.atZone(zone).format(dateFmt)}" to w
                        )
                    )
                }
                report.fastestPaceWorkout?.let { p ->
                    add(
                        Triple(
                            stringResource(R.string.pr_fastest_pace),
                            AppUnits.formatPace(p.paceSecPerKm.toDouble(), distMetric),
                            "${p.workout.type} · ${p.workout.startTime.atZone(zone).format(dateFmt)}" to p.workout
                        )
                    )
                }
                report.longestWorkout?.let { w ->
                    val totalMin = if (w.durationSeconds > 0) (w.durationSeconds / 60).coerceAtLeast(1) else w.durationMinutes
                    val hrs = totalMin / 60
                    val rem = totalMin % 60
                    val formatted = if (hrs > 0) "${hrs}h ${rem}m" else "${totalMin}m"
                    add(
                        Triple(
                            stringResource(R.string.pr_longest_session),
                            formatted,
                            "${w.type} · ${w.startTime.atZone(zone).format(dateFmt)}" to w
                        )
                    )
                }
                report.highestCalorieWorkout?.let { w ->
                    add(
                        Triple(
                            stringResource(R.string.pr_most_calories),
                            "${w.caloriesKcal} kcal",
                            "${w.type} · ${w.startTime.atZone(zone).format(dateFmt)}" to w
                        )
                    )
                }
                report.bestSleepDay?.let { s ->
                    add(
                        Triple(
                            stringResource(R.string.pr_best_sleep),
                            "${s.totalMinutes / 60}h ${s.totalMinutes % 60}m",
                            s.date.format(dateFmt) to null
                        )
                    )
                }
            }

            items.forEachIndexed { idx, (label, value, meta) ->
                if (idx > 0) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(CmfOutlineVariant.copy(alpha = 0.35f)))
                }
                val (sub, linkedWorkout) = meta
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (linkedWorkout != null) Modifier.clip(RoundedCornerShape(10.dp)).clickable { onOpenWorkout(linkedWorkout) }
                            else Modifier
                        )
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Outlined.EmojiEvents,
                        null,
                        tint = if (idx == 0) CmfPrimary else CmfOnSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(label, fontFamily = InterFontFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, color = CmfOnSurface)
                        Text(sub, fontFamily = InterFontFamily, fontSize = 11.sp, color = CmfOnSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(value, fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = CmfOnSurface)
                    if (linkedWorkout != null) {
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.Outlined.ChevronRight, null, tint = CmfOnSurfaceVariant, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun PrStreakChip(
    value: String,
    label: String,
    highlighted: Boolean,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (highlighted) CmfPrimaryContainer.copy(alpha = 0.12f) else CmfSurfaceContainer)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            fontFamily = HeadlineFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            color = if (highlighted) CmfPrimary else CmfOnSurface
        )
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontSize = 10.sp,
            color = CmfOnSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun HistoryLinkRow(count: Int, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().cmfCard().clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.History, null, tint = CmfPrimary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.workouts_history), fontFamily = HeadlineFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = CmfOnSurface)
            Text(stringResource(R.string.workouts_recorded_sessions, count), fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
        }
        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = CmfOnSurfaceVariant)
    }
}

@Composable
private fun SportPickerDialog(
    selected: CmfSport,
    onSelect: (CmfSport) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val sports = remember(query) {
        val q = query.trim().lowercase()
        CmfSport.selectable.filter {
            q.isEmpty() || it.displayName.lowercase().contains(q) || it.category.displayName.lowercase().contains(q)
        }
    }
    CmfPopupDialog(
        title = stringResource(R.string.workouts_choose),
        subtitle = stringResource(R.string.workouts_choose_sub),
        icon = Icons.AutoMirrored.Outlined.DirectionsRun,
        onDismissRequest = onDismiss,
        footer = {
            CmfDialogActions(
                confirmText = stringResource(R.string.common_done),
                onConfirm = onDismiss
            )
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.workouts_search_sports), fontSize = 13.sp) },
                leadingIcon = { Icon(Icons.Outlined.Search, null, tint = CmfOnSurfaceVariant) },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Outlined.Close, null, tint = CmfOnSurfaceVariant)
                        }
                    }
                } else null,
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(300.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(sports.size) { idx ->
                    val sport = sports[idx]
                    val isSel = sport == selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (isSel) CmfPrimaryContainer.copy(alpha = 0.14f) else CmfSurfaceLow)
                            .clickable { onSelect(sport) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = sport.displayName,
                                fontFamily = InterFontFamily,
                                fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                                fontSize = 13.sp,
                                color = CmfOnSurface
                            )
                            Text(
                                text = sport.category.displayName,
                                fontFamily = InterFontFamily,
                                fontSize = 11.sp,
                                color = CmfOnSurfaceVariant
                            )
                        }
                        if (sport.isGpsEnabled) {
                            Icon(
                                imageVector = Icons.Outlined.GpsFixed,
                                contentDescription = "GPS enabled",
                                tint = CmfPrimaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyStepsCard(
    steps: Int?,
    stepGoal: Int,
    distanceKm: Float?,
    caloriesKcal: Int?,
    onEditGoals: () -> Unit,
    onOpenDetail: (() -> Unit)? = null
) {
    val nf = remember { NumberFormat.getIntegerInstance() }
    val safeGoal = stepGoal.coerceAtLeast(1)
    val progress = ((steps ?: 0).toFloat() / safeGoal.toFloat()).coerceIn(0f, 1f)
    val pct = if (steps != null) ((steps.toFloat() / safeGoal.toFloat()) * 100f).roundToInt() else null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard()
            .then(if (onOpenDetail != null) Modifier.clickable(onClick = onOpenDetail) else Modifier)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(CmfPrimaryContainer)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "TODAY'S STEPS",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        letterSpacing = 0.66.sp,
                        color = CmfOnSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 4.dp)) {
                    Text(
                        text = steps?.let { nf.format(it) } ?: "--",
                        fontFamily = HeadlineFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 36.sp,
                        letterSpacing = (-0.8).sp,
                        color = CmfOnSurface
                    )
                    Text(
                        text = " / ${nf.format(stepGoal)}",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        color = CmfOnSurfaceVariant,
                        modifier = Modifier.padding(bottom = 5.dp)
                    )
                }
            }
            Row(
                modifier = Modifier
                    .clip(PillShape)
                    .background(CmfSurfaceLow)
                    .clickable(onClick = onEditGoals)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.Tune,
                    contentDescription = "Edit daily goals",
                    tint = CmfOnSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Goals",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = CmfOnSurface
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(PillShape)
                .background(CmfSurfaceContainer)
        ) {
            if (progress > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .height(8.dp)
                        .clip(PillShape)
                        .background(CmfPrimaryContainer)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val distMetric = WatchSettingsStore.getInstance(LocalContext.current).settings.collectAsState().value.effectiveDistanceMetric()
            Text(
                text = distanceKm?.let { "${AppUnits.formatDistance(it, distMetric)} walked" } ?: "Distance --",
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                color = CmfOnSurfaceVariant
            )
            Text(
                text = listOfNotNull(
                    caloriesKcal?.let { "$it kcal" },
                    pct?.let { "$it% of goal" }
                ).joinToString(" · ").ifEmpty { "Sync watch to update" },
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                color = CmfOnSurfaceVariant
            )
        }
    }
}

@Composable
private fun WeeklyVolumeCard(
    weeklyKm: Float,
    weeklyGoal: Float,
    goalPct: Int,
    bars: List<DayBar>,
    avgPace: String,
    activeMinutes: Int,
    sessions: Int,
    energy: Int
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val distMetric = WatchSettingsStore.getInstance(LocalContext.current).settings.collectAsState().value.effectiveDistanceMetric()
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(CmfPrimaryContainer)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "WEEKLY VOLUME",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        letterSpacing = 0.66.sp,
                        color = CmfOnSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = 4.dp)) {
                    Text(
                        text = if (weeklyKm > 0f) AppUnits.formatDistanceNumber(weeklyKm, distMetric, decimals = 1) else "--",
                        fontFamily = HeadlineFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 48.sp,
                        letterSpacing = (-1.4).sp,
                        color = CmfOnSurface
                    )
                    Text(
                        text = " ${AppUnits.distanceUnitLabel(distMetric)}",
                        fontFamily = HeadlineFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 18.sp,
                        color = CmfOnSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
            }
            Column(
                modifier = Modifier
                    .clip(PillShape)
                    .background(CmfSurfaceLow)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.End
            ) {
                Text(
                    text = "GOAL (${AppUnits.formatDistance(weeklyGoal, distMetric, decimals = 0)})",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    letterSpacing = 0.66.sp,
                    color = CmfOnSurfaceVariant
                )
                Text(
                    text = "$goalPct% on track",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    color = CmfPrimaryContainer
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(InnerShape)
                .background(CmfSurfaceLow.copy(alpha = 0.70f))
                .padding(16.dp)
                .height(80.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                            .width(18.dp)
                            .weight(1f),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        if (bar.peakLabel != null) {
                            Text(
                                text = bar.peakLabel,
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 9.sp,
                                color = CmfPrimaryContainer,
                                modifier = Modifier.align(Alignment.TopCenter)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(bar.heightFrac.coerceIn(0.08f, 1f))
                                .clip(PillShape)
                                .background(bar.color)
                        )
                    }
                    Text(
                        text = bar.label,
                        fontFamily = InterFontFamily,
                        fontWeight = if (bar.isPeak) FontWeight.Bold else FontWeight.SemiBold,
                        fontSize = 11.sp,
                        color = if (bar.isPeak) CmfPrimary else CmfOnSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatChip(modifier = Modifier.weight(1f), label = stringResource(R.string.workouts_avg_pace_short), value = avgPace, note = if (sessions > 0) stringResource(R.string.workouts_from_sessions, sessions) else stringResource(R.string.workouts_no_sessions), noteColor = CmfTertiary)
            StatChip(modifier = Modifier.weight(1f), label = stringResource(R.string.workouts_active_time), value = formatHours(activeMinutes), note = stringResource(R.string.workouts_recorded_sessions, sessions))
            StatChip(modifier = Modifier.weight(1f), label = stringResource(R.string.workouts_energy), value = if (energy > 0) String.format(Locale.US, "%,d", energy) else "--", note = stringResource(R.string.workouts_kcal_burned))
        }
    }
}

@Composable
private fun StatChip(
    modifier: Modifier,
    label: String,
    value: String,
    note: String,
    noteColor: Color = CmfOnSurfaceVariant
) {
    Column(
        modifier = modifier
            .clip(InnerShape)
            .background(CmfSurfaceLow.copy(alpha = 0.50f))
            .padding(10.dp)
    ) {
        Text(
            text = label.uppercase(Locale.getDefault()),
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.sp,
            letterSpacing = 0.4.sp,
            color = CmfOnSurfaceVariant
        )
        Text(
            text = value,
            fontFamily = HeadlineFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            color = CmfOnSurface,
            modifier = Modifier.padding(top = 2.dp)
        )
        Text(
            text = note,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 10.sp,
            color = noteColor,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

/**
 * Displays 7-day rolling Active Score (PAI / Vitality) and Training Load + Recovery summary.
 * Shared across the Workouts screen (full 7-day breakdown) and Today screen (compact glance).
 */
@Composable
fun ActiveScoreAndLoadCard(
    overview: FitnessLoadOverview?,
    compact: Boolean = false,
    onClick: (() -> Unit)? = null,
    watchDataOnly: Boolean = false
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "ACTIVE SCORE & TRAINING LOAD",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    letterSpacing = 0.66.sp,
                    color = CmfOnSurfaceVariant
                )
                Text(
                    text = if (watchDataOnly) "Watch-reported activity" else if (compact) "Readiness & Strain" else "7-Day Vitality & Load",
                    fontFamily = HeadlineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    color = CmfOnSurface,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            if (overview != null) {
                val (badgeBg, badgeFg) = when (overview.loadStatusLabel) {
                    "Optimal" -> CmfSecondaryFixed to CmfOnSecondaryFixedVariant
                    "High", "Peak" -> CmfErrorContainer to CmfOnErrorContainer
                    else -> CmfSurfaceLow to CmfOnSurfaceVariant
                }
                Box(
                    modifier = Modifier
                        .clip(PillShape)
                        .background(badgeBg)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = if (watchDataOnly) "WATCH DATA" else "${overview.loadStatusLabel} load",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        color = badgeFg
                    )
                }
            }
        }

        if (overview == null) {
            Text(
                text = if (watchDataOnly) {
                    "No watch-reported Active Score or Training Load is available. Sync your watch to see its recorded values."
                } else {
                    "Record a workout with heart rate or sync watch Vitality to track your 7-day Active Score, Training Load, and Recovery."
                },
                fontFamily = InterFontFamily,
                fontSize = 13.sp,
                color = CmfOnSurfaceVariant
            )
            return@Column
        }

        val hasActiveScore = !watchDataOnly || overview.hasWatchActiveScore
        val hasTrainingLoad = !watchDataOnly || overview.hasWatchTrainingLoad
        val scoreFraction = if (hasActiveScore) {
            (overview.sevenDayActiveScore / overview.activeScoreGoal.toFloat()).coerceIn(0f, 1f)
        } else 0f
        val recoveryLabel = when (val rec = overview.remainingRecoveryHours) {
            null -> "--"
            in 0.0..0.49 -> "Ready"
            else -> String.format(Locale.US, "%.1fh", rec)
        }

        if (compact && watchDataOnly) {
            val labels = overview.dailySeries.map { it.date.dayOfWeek.name.take(2) }
            val todayPoint = overview.dailySeries.lastOrNull()
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(
                    modifier = Modifier.weight(1f).clip(InnerShape)
                        .background(CmfSurfaceLow.copy(alpha = 0.55f)).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        "ACTIVE SCORE · 7D",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 9.sp,
                        letterSpacing = 0.35.sp,
                        color = CmfOnSurfaceVariant
                    )
                    Text(
                        if (hasActiveScore) overview.sevenDayActiveScore.toString() else "--",
                        fontFamily = HeadlineFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp,
                        color = CmfOnSurface
                    )
                    Text(
                        when {
                            todayPoint?.hasWatchActiveScore == true -> "+${overview.todayActiveScore} today"
                            hasActiveScore -> "No score today"
                            else -> "No watch score"
                        },
                        fontFamily = InterFontFamily,
                        fontSize = 10.sp,
                        color = CmfOnSurfaceVariant
                    )
                    MiniTrendBars(
                        values = overview.dailySeries.map { point ->
                            point.activeScore.takeIf { point.hasWatchActiveScore }?.toFloat()
                        },
                        labels = labels,
                        color = CmfPrimaryContainer
                    )
                }
                Column(
                    modifier = Modifier.weight(1f).clip(InnerShape)
                        .background(CmfSurfaceLow.copy(alpha = 0.55f)).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        "TRAINING LOAD · 7D",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 9.sp,
                        letterSpacing = 0.35.sp,
                        color = CmfOnSurfaceVariant
                    )
                    Text(
                        if (hasTrainingLoad) overview.sevenDayTrainingLoad.toString() else "--",
                        fontFamily = HeadlineFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp,
                        color = CmfOnSurface
                    )
                    Text(
                        when {
                            todayPoint?.hasWatchTrainingLoad == true -> stringResource(R.string.workouts_today_fmt, overview.todayTrainingLoad)
                            hasTrainingLoad -> stringResource(R.string.workouts_no_load_today)
                            else -> stringResource(R.string.workouts_no_watch_load)
                        },
                        fontFamily = InterFontFamily,
                        fontSize = 10.sp,
                        color = CmfOnSurfaceVariant
                    )
                    MiniTrendBars(
                        values = overview.dailySeries.map { point ->
                            point.trainingLoad.takeIf { point.hasWatchTrainingLoad }?.toFloat()
                        },
                        labels = labels,
                        color = CmfPrimaryContainer
                    )
                }
            }
            return
        }

        if (compact) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(InnerShape)
                        .background(CmfSurfaceLow.copy(alpha = 0.55f))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.workouts_active_score_7d),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp,
                        letterSpacing = 0.5.sp,
                        color = CmfOnSurfaceVariant
                    )
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = if (hasActiveScore) overview.sevenDayActiveScore.toString() else "--",
                            fontFamily = HeadlineFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 26.sp,
                            color = if (overview.sevenDayActiveScore >= overview.activeScoreGoal) CmfPrimary else CmfOnSurface
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (hasActiveScore) "/ ${overview.activeScoreGoal}" else "",
                            fontFamily = InterFontFamily,
                            fontSize = 12.sp,
                            color = CmfOnSurfaceVariant,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(PillShape)
                            .background(CmfSurfaceContainer)
                    ) {
                        if (scoreFraction > 0f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(scoreFraction.coerceAtLeast(0.04f))
                                    .height(6.dp)
                                    .clip(PillShape)
                                    .background(CmfPrimaryContainer)
                            )
                        }
                    }
                    Text(
                        text = if (hasActiveScore) stringResource(R.string.workouts_today_fmt, overview.todayActiveScore) else stringResource(R.string.workouts_no_watch_score),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                        color = CmfPrimary
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(InnerShape)
                        .background(CmfSurfaceLow.copy(alpha = 0.55f))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.workouts_training_load_7d),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp,
                        letterSpacing = 0.5.sp,
                        color = CmfOnSurfaceVariant
                    )
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = if (hasTrainingLoad) overview.sevenDayTrainingLoad.toString() else "--",
                            fontFamily = HeadlineFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 26.sp,
                            color = CmfOnSurface
                        )
                        Spacer(Modifier.width(6.dp))
                        if (!watchDataOnly || hasTrainingLoad) {
                            Text(
                                text = stringResource(R.string.workouts_today_fmt, overview.todayTrainingLoad),
                                fontFamily = InterFontFamily,
                                fontSize = 11.sp,
                                color = CmfSecondary,
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                        }
                    }
                    if (hasTrainingLoad) MiniLoadBars(series = overview.dailySeries, barHeightDp = 20)
                    if (!watchDataOnly) {
                        Text(
                            text = stringResource(R.string.workouts_recovery_fmt, recoveryLabel),
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.sp,
                            color = CmfOnSurfaceVariant
                        )
                    }
                }
            }
            return@Column
        }

        // Full Workouts screen layout: Active Score panel + Training Load 7-day chart & tiles
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(InnerShape)
                .background(CmfSurfaceLow.copy(alpha = 0.55f))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = overview.sevenDayActiveScore.toString(),
                        fontFamily = HeadlineFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 34.sp,
                        color = if (overview.sevenDayActiveScore >= overview.activeScoreGoal) CmfPrimary else CmfOnSurface
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "/ ${overview.activeScoreGoal} pts",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        color = CmfOnSurfaceVariant,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = stringResource(R.string.workouts_today_fmt, overview.todayActiveScore),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = CmfPrimary
                    )
                    Text(
                        text = if (overview.fromWatchVitality) "Watch Vitality + HR zones" else "Derived from HR zones",
                        fontFamily = InterFontFamily,
                        fontSize = 11.sp,
                        color = CmfOnSurfaceVariant
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(PillShape)
                    .background(CmfSurfaceContainer)
            ) {
                if (scoreFraction > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(scoreFraction.coerceAtLeast(0.03f))
                            .height(8.dp)
                            .clip(PillShape)
                            .background(CmfPrimaryContainer)
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatChip(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.workouts_zone_low),
                    value = "+${overview.lowPoints}",
                    note = "${overview.lowMinutes} min"
                )
                StatChip(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.workouts_zone_moderate),
                    value = "+${overview.moderatePoints}",
                    note = "${overview.moderateMinutes} min"
                )
                StatChip(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.workouts_zone_high),
                    value = "+${overview.highPoints}",
                    note = "${overview.highMinutes} min",
                    noteColor = if (overview.highPoints > 0) CmfPrimary else CmfOnSurfaceVariant
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatChip(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.workouts_7d_load),
                    value = overview.sevenDayTrainingLoad.toString(),
                    note = overview.weeklyBaselineLoad?.let { "Avg $it / wk" } ?: "Last 7 days"
                )
                StatChip(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.workouts_today_load),
                    value = overview.todayTrainingLoad.toString(),
                    note = "${overview.dailySeries.last().workoutCount} session${if (overview.dailySeries.last().workoutCount == 1) "" else "s"}"
                )
                StatChip(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.workouts_recovery),
                    value = recoveryLabel,
                    note = if (recoveryLabel == "Ready") "Recovered" else "Est. remaining",
                    noteColor = if (recoveryLabel == "Ready") CmfSecondary else CmfOnSurfaceVariant
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(InnerShape)
                    .background(CmfSurfaceLow.copy(alpha = 0.45f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(R.string.workouts_daily_load),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp,
                    letterSpacing = 0.5.sp,
                    color = CmfOnSurfaceVariant
                )
                MiniLoadBars(series = overview.dailySeries, barHeightDp = 44, showDayLabels = true)
            }
        }
    }
}

@Composable
private fun MiniLoadBars(
    series: List<com.cmfwatch.companion.domain.algorithms.DailyLoadPoint>,
    barHeightDp: Int,
    showDayLabels: Boolean = false
) {
    val maxLoad = (series.maxOfOrNull { it.trainingLoad } ?: 0).coerceAtLeast(1)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        series.forEachIndexed { idx, pt ->
            val isToday = idx == series.lastIndex
            val frac = if (pt.trainingLoad > 0) (pt.trainingLoad / maxLoad.toFloat()).coerceIn(0.14f, 1f) else 0.08f
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(barHeightDp.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.75f)
                            .fillMaxHeight(frac)
                            .clip(RoundedCornerShape(4.dp))
                            .background(
                                when {
                                    pt.trainingLoad == 0 -> CmfSurfaceContainer
                                    isToday -> CmfPrimaryContainer
                                    else -> CmfPrimaryContainer.copy(alpha = 0.50f)
                                }
                            )
                    )
                }
                if (showDayLabels) {
                    Text(
                        text = pt.date.dayOfWeek.name.take(1),
                        fontFamily = InterFontFamily,
                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 10.sp,
                        color = if (isToday) CmfPrimary else CmfOnSurfaceVariant
                    )
                }
            }
        }
    }
}



@Composable
private fun LatestSessionCard(
    workout: SavedWorkout?,
    avgHr: Int?,
    maxHr: Int?,
    onOpenDetail: (() -> Unit)? = null,
    onShare: () -> Unit
) {
    val sport = remember(workout?.sportCode, workout?.type) {
        workout?.let {
            if (it.sportCode >= 0) CmfSport.fromId(it.sportCode) else CmfSport.fromName(it.type)
        }
    }
    val tracksDistance = workout?.let {
        if (sport != null && sport != CmfSport.UNKNOWN) sport.tracksDistance else it.distanceKm >= 0.05f
    } ?: false
    val duration = workout?.let { formatDurationDisplay(it) }?.let { (value, unit) ->
        if (unit.isBlank()) value else "$value $unit"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard()
            .then(if (workout != null && onOpenDetail != null) Modifier.clickable(onClick = onOpenDetail) else Modifier)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.History, null, tint = CmfPrimary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "LATEST WORKOUT",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        letterSpacing = 0.66.sp,
                        color = CmfOnSurfaceVariant
                    )
                }
                Text(
                    text = workout?.type?.ifBlank { "Workout" } ?: "No session yet",
                    fontFamily = HeadlineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = CmfOnSurface,
                    modifier = Modifier.padding(top = 2.dp)
                )
                val is24h = AppTimeFormat.is24Hour(LocalContext.current)
                Text(
                    text = workout?.let { formatSessionWhen(it, is24h) } ?: "Start a workout on your CMF Watch",
                    fontFamily = InterFontFamily,
                    fontSize = 13.sp,
                    color = CmfOnSurfaceVariant
                )
            }
            if (workout != null) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(CmfSurfaceContainer)
                        .clickable(onClick = onShare),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Share, contentDescription = "Share workout", tint = CmfOnSurface, modifier = Modifier.size(18.dp))
                }
            }
        }

        if (workout == null) {
            Row(
                modifier = Modifier.fillMaxWidth().clip(InnerShape).background(CmfSurfaceLow).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.Outlined.FitnessCenter, null, tint = CmfPrimary, modifier = Modifier.size(22.dp))
                Text(
                    "Your completed workouts will appear here.",
                    fontFamily = InterFontFamily,
                    fontSize = 13.sp,
                    color = CmfOnSurfaceVariant
                )
            }
        } else {
            val distMetric = WatchSettingsStore.getInstance(LocalContext.current).settings.collectAsState().value.effectiveDistanceMetric()
            val distanceText = if (tracksDistance) {
                workout.distanceKm.takeIf { it > 0f }?.let { AppUnits.formatDistance(it, distMetric) } ?: "--"
            } else workout.caloriesKcal.takeIf { it > 0 }?.let { "$it kcal" } ?: "--"
            val heartRateText = avgHr?.let { "$it bpm" } ?: "--"
            val heartRateDetail = maxHr?.let { "Max $it bpm" }.orEmpty()

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SessionMetric("DURATION", duration ?: "--", Modifier.weight(1f))
                SessionMetric(if (tracksDistance) "DISTANCE" else "CALORIES", distanceText, Modifier.weight(1f))
                SessionMetric("AVG HEART RATE", heartRateText, Modifier.weight(1f), heartRateDetail, CmfError)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.workouts_view_workout), fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = CmfPrimary)
                Icon(Icons.Outlined.ChevronRight, null, tint = CmfPrimary, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun SessionMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    detail: String = "",
    valueColor: Color = CmfOnSurface
) {
    Column(
        modifier = modifier.clip(InnerShape).background(CmfSurfaceLow).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(label, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 9.sp, color = CmfOnSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = valueColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (detail.isNotBlank()) {
            Text(detail, fontFamily = InterFontFamily, fontSize = 9.sp, color = CmfOnSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun MetricCell(
    modifier: Modifier,
    label: String,
    value: String,
    unit: String,
    valueColor: Color = CmfOnSurface,
    badge: String? = null
) {
    val fontSize = when {
        value.length > 7 -> 19.sp
        value.length > 5 -> 23.sp
        value.length > 3 -> 27.sp
        else -> 32.sp
    }
    Column(
        modifier = modifier
            .clip(InnerShape)
            .background(CmfSurfaceLow.copy(alpha = 0.60f))
            .padding(10.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = label.uppercase(Locale.getDefault()),
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 10.sp,
                letterSpacing = 0.5.sp,
                color = CmfOnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (badge != null) {
                Text(
                    text = badge,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 9.sp,
                    color = CmfOnErrorContainer,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(CmfErrorContainer)
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                fontFamily = HeadlineFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = fontSize,
                letterSpacing = (-0.5).sp,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (unit.isNotBlank()) {
                Text(
                    text = " $unit",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = CmfOnSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                    maxLines = 1
                )
            }
        }
    }
}


/** Saves [goals] locally, pushes to watch if goal sync is enabled, and queues backup. */
fun saveGoalsAndSync(context: android.content.Context, goals: UserGoals) {
    UserGoalStore(context).saveGoals(goals)
    val controller = com.cmfwatch.companion.features.WatchFeatureController.getInstance(context)
    val syncEnabled = controller.store.settings.value.syncGoals
    controller.onGoalsChanged { sent ->
        val message = when {
            sent -> "Goals saved and synced to watch."
            syncEnabled -> "Goals saved on phone; watch isn't connected right now."
            else -> "Goals saved on phone."
        }
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }
    com.cmfwatch.companion.backup.GoogleDriveBackupManager.getInstance(context)
        .scheduleAutoBackup(minIntervalMs = 30_000L)
}

fun formatSleepGoalLabel(minutes: Int): String {
    val h = minutes / 60
    val m = minutes % 60
    return if (m == 0) "${h}h" else "${h}h ${m}m"
}

@Composable
fun GoalSettingsDialog(
    currentGoals: UserGoals,
    onDismiss: () -> Unit,
    onSave: (UserGoals) -> Unit
) {
    val distMetric = WatchSettingsStore.getInstance(LocalContext.current).settings.collectAsState().value.effectiveDistanceMetric()
    val unitLabel = AppUnits.distanceUnitLabel(distMetric)
    var stepInput by remember { mutableStateOf(currentGoals.stepGoal.toString()) }
    var calInput by remember { mutableStateOf(currentGoals.caloriesGoal.toString()) }
    var exerciseInput by remember { mutableStateOf(currentGoals.exerciseMinutesGoal.toString()) }
    var standInput by remember { mutableStateOf(currentGoals.standHoursGoal.toString()) }
    var distInput by remember(distMetric) {
        mutableStateOf(AppUnits.formatDistanceNumber(currentGoals.distanceGoalKm, distMetric, decimals = 1))
    }
    var weeklyInput by remember(distMetric) {
        mutableStateOf(AppUnits.formatDistanceNumber(currentGoals.weeklyDistanceGoalKm, distMetric, decimals = 1))
    }
    var sleepHoursInput by remember {
        val h = currentGoals.sleepGoalMinutes / 60f
        mutableStateOf(if (currentGoals.sleepGoalMinutes % 60 == 0) h.toInt().toString() else String.format(Locale.US, "%.1f", h))
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = CmfPrimaryContainer,
        unfocusedBorderColor = CmfOutlineVariant.copy(alpha = 0.55f),
        focusedLabelColor = CmfPrimary,
        cursorColor = CmfPrimaryContainer
    )

    CmfPopupDialog(
        title = stringResource(R.string.goals_dialog_title),
        subtitle = stringResource(R.string.goals_dialog_sub),
        icon = Icons.Outlined.EmojiEvents,
        onDismissRequest = onDismiss,
        footer = {
            CmfDialogActions(
                confirmText = stringResource(R.string.common_save),
                onConfirm = {
                    val sleepMin = sleepHoursInput.toFloatOrNull()
                        ?.let { kotlin.math.round(it * 60f).toInt().coerceIn(240, 1440) }
                        ?: currentGoals.sleepGoalMinutes
                    val dailyKm = distInput.toFloatOrNull()?.let {
                        if (distMetric) it else AppUnits.milesToKm(it)
                    } ?: currentGoals.distanceGoalKm
                    val weeklyKm = weeklyInput.toFloatOrNull()?.let {
                        if (distMetric) it else AppUnits.milesToKm(it)
                    } ?: currentGoals.weeklyDistanceGoalKm
                    onSave(
                        currentGoals.copy(
                            stepGoal = (stepInput.toIntOrNull() ?: currentGoals.stepGoal).coerceAtLeast(500),
                            caloriesGoal = (calInput.toIntOrNull() ?: currentGoals.caloriesGoal).coerceAtLeast(50),
                            exerciseMinutesGoal = (exerciseInput.toIntOrNull() ?: currentGoals.exerciseMinutesGoal).coerceIn(5, 360),
                            standHoursGoal = (standInput.toIntOrNull() ?: currentGoals.standHoursGoal).coerceIn(1, 24),
                            distanceGoalKm = dailyKm.coerceAtLeast(0.5f),
                            weeklyDistanceGoalKm = weeklyKm.coerceAtLeast(1f),
                            sleepGoalMinutes = sleepMin
                        )
                    )
                },
                dismissText = stringResource(R.string.common_cancel),
                onDismiss = onDismiss
            )
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = stepInput,
                    onValueChange = { stepInput = it },
                    label = { Text(stringResource(R.string.goals_daily_steps), fontSize = 12.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = calInput,
                    onValueChange = { calInput = it },
                    label = { Text(stringResource(R.string.goals_calories_kcal), fontSize = 12.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = exerciseInput,
                    onValueChange = { exerciseInput = it },
                    label = { Text(stringResource(R.string.goals_exercise_min), fontSize = 12.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = standInput,
                    onValueChange = { standInput = it },
                    label = { Text(stringResource(R.string.goals_stand_hrs), fontSize = 12.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = distInput,
                    onValueChange = { distInput = it },
                    label = { Text(stringResource(R.string.goals_daily_km, unitLabel), fontSize = 12.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = weeklyInput,
                    onValueChange = { weeklyInput = it },
                    label = { Text(stringResource(R.string.goals_weekly_km, unitLabel), fontSize = 12.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors,
                    modifier = Modifier.weight(1f)
                )
            }
            OutlinedTextField(
                value = sleepHoursInput,
                onValueChange = { sleepHoursInput = it },
                label = { Text(stringResource(R.string.goals_sleep_hours), fontSize = 12.sp) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private data class DayBar(
    val label: String,
    val heightFrac: Float,
    val color: Color,
    val isPeak: Boolean,
    val peakLabel: String?
)

private fun weeklyBars(
    workouts: List<SavedWorkout>,
    peakColor: Color,
    todayColor: Color,
    activeColor: Color,
    emptyColor: Color
): List<DayBar> {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val dates = (6 downTo 0).map { today.minusDays(it.toLong()) }
    val km = dates.map { date ->
        workouts.filter { it.startTime.atZone(zone).toLocalDate() == date }.sumOf { it.distanceKm.toDouble() }.toFloat()
    }
    val max = km.maxOrNull()?.coerceAtLeast(0.1f) ?: 0.1f
    val peakIdx = km.indices.maxByOrNull { km[it] }
    return dates.mapIndexed { i, date ->
        val value = km[i]
        val isPeak = peakIdx == i && value > 0f
        DayBar(
            label = date.dayOfWeek.name.take(1),
            heightFrac = if (value <= 0f) 0.08f else (value / max).coerceIn(0.12f, 1f),
            color = when {
                isPeak -> peakColor
                i == dates.lastIndex && value > 0f -> todayColor
                value > 0f -> activeColor
                else -> emptyColor
            },
            isPeak = isPeak,
            peakLabel = if (isPeak) String.format(Locale.US, "%.1fk", value) else null
        )
    }
}

private fun averagePace(workouts: List<SavedWorkout>): String {
    val dist = workouts.sumOf { it.distanceKm.toDouble() }
    val totalSec = workouts.sumOf { if (it.durationSeconds > 0) it.durationSeconds else it.durationMinutes * 60 }
    if (dist < 0.1 || totalSec <= 0) return "--"
    val paceMin = (totalSec / 60.0) / dist
    if (paceMin > 1440.0 || paceMin.isInfinite() || paceMin.isNaN()) return "--"
    val m = paceMin.toInt()
    val s = ((paceMin - m) * 60).roundToInt().coerceIn(0, 59)
    return "${m}'${s.toString().padStart(2, '0')}\""
}

internal fun formatPace(workout: SavedWorkout, distanceMetric: Boolean = true): String {
    if (workout.distanceKm < 0.01f) return "--"
    val durationSec = if (workout.durationSeconds > 0) workout.durationSeconds.toDouble() else workout.durationMinutes * 60.0
    if (durationSec <= 0.0) return "--"
    val secPerKm = durationSec / workout.distanceKm
    if ((secPerKm / 60.0) > 1440.0 || secPerKm.isInfinite() || secPerKm.isNaN()) return "--"
    val secs = AppUnits.paceSeconds(secPerKm, distanceMetric)
    val m = secs / 60
    val s = secs % 60
    return "${m}'${s.toString().padStart(2, '0')}\""
}

internal fun formatDurationDisplay(workout: SavedWorkout): Pair<String, String> {
    val sec = if (workout.durationSeconds > 0) workout.durationSeconds else workout.durationMinutes * 60
    return when {
        sec <= 0 -> Pair("--", "")
        sec < 60 -> Pair("${sec}", "s")
        sec < 3600 -> {
            val mins = sec / 60
            val remSec = sec % 60
            if (remSec > 0) Pair("${mins}m ${remSec}s", "") else Pair("$mins", "min")
        }
        else -> {
            val hrs = sec / 3600
            val mins = (sec % 3600) / 60
            Pair("${hrs}h ${mins}m", "")
        }
    }
}

@Composable
private fun WorkoutHistorySection(
    workouts: List<SavedWorkout>,
    hrSamples: List<HeartRateSample>,
    onWorkoutClick: (SavedWorkout) -> Unit,
    visibleCount: Int,
    onShowMore: () -> Unit,
    modifier: Modifier = Modifier
) {
    val visibleWorkouts = workouts.take(visibleCount)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .cmfCard()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.History,
                    contentDescription = null,
                    tint = CmfPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                text = "WORKOUT HISTORY (${workouts.size})",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    letterSpacing = 0.66.sp,
                    color = CmfOnSurfaceVariant
                )
            }
            if (workouts.isNotEmpty()) {
                Text(
                    text = "${workouts.size} sessions",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 12.sp,
                    color = CmfPrimary
                )
            }
        }

        if (workouts.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(InnerShape)
                    .background(CmfSurfaceLow)
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.FitnessCenter,
                    contentDescription = null,
                    tint = CmfOnSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    text = "No recorded sessions",
                    fontFamily = InterFontFamily,
                    fontSize = 13.sp,
                    color = CmfOnSurfaceVariant
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                visibleWorkouts.forEach { session ->
                    WorkoutHistoryRow(session, hrSamples, onClick = { onWorkoutClick(session) })
                }
            }
            if (workouts.size > visibleWorkouts.size) {
                Text(
                    text = "Show more (${workouts.size - visibleWorkouts.size})",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = CmfPrimary,
                    modifier = Modifier.fillMaxWidth().clip(PillShape).clickable(onClick = onShowMore).padding(vertical = 10.dp)
                )
            } else if (workouts.size > 5) {
                Text(
                    text = "Show fewer",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = CmfPrimary,
                    modifier = Modifier.fillMaxWidth().clip(PillShape).clickable(onClick = onShowMore).padding(vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun WorkoutHistoryRow(
    session: SavedWorkout,
    hrSamples: List<HeartRateSample>,
    onClick: () -> Unit
) {
    val sport = remember(session.sportCode, session.type) {
        if (session.sportCode >= 0) CmfSport.fromId(session.sportCode)
        else CmfSport.fromName(session.type)
    }
    val hr = remember(session, hrSamples) { WorkoutAnalytics.resolveHr(session, hrSamples) }
    val durationText = formatDurationDisplay(session)
    val durationStr = if (durationText.second.isNotBlank()) "${durationText.first} ${durationText.second}" else durationText.first
    val pace = formatPace(session)
    val hasDistance = (sport == CmfSport.UNKNOWN || sport.tracksDistance) && session.distanceKm >= 0.1f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(InnerShape)
            .background(CmfSurfaceLow.copy(alpha = 0.65f))
            .clickable(onClick = onClick)
            .padding(14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(CmfPrimaryFixed.copy(alpha = 0.35f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = sportIconFor(session.type),
                    contentDescription = null,
                    tint = CmfPrimary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = session.type.ifBlank { "Workout" },
                    fontFamily = HeadlineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = CmfOnSurface
                )
                Text(
                    text = formatSessionWhen(session, AppTimeFormat.is24Hour(LocalContext.current)),
                    fontFamily = InterFontFamily,
                    fontSize = 11.sp,
                    color = CmfOnSurfaceVariant
                )
            }
        }

        Column(horizontalAlignment = Alignment.End) {
            val distMetric = WatchSettingsStore.getInstance(LocalContext.current).settings.collectAsState().value.effectiveDistanceMetric()
            val paceUnit = AppUnits.paceUnitLabel(distMetric)
            val pace = formatPace(session, distMetric)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = durationStr,
                    fontFamily = HeadlineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = CmfOnSurface
                )
                if (hasDistance) {
                    Text(
                        text = " · ${AppUnits.formatDistance(session.distanceKm, distMetric)}",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = CmfPrimary
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 2.dp)
            ) {
                Text(
                    text = "${session.caloriesKcal} kcal",
                    fontFamily = InterFontFamily,
                    fontSize = 11.sp,
                    color = CmfOnSurfaceVariant
                )
                if (hr.avgHr != null) {
                    val hrLabel = if (hr.maxHr != null) "${hr.avgHr}/${hr.maxHr} bpm" else "${hr.avgHr} bpm"
                    Text(
                        text = "· $hrLabel",
                        fontFamily = InterFontFamily,
                        fontSize = 11.sp,
                        color = CmfError
                    )
                }
                if (hasDistance && pace != "--") {
                    Text(
                        text = "· $pace$paceUnit",
                        fontFamily = InterFontFamily,
                        fontSize = 11.sp,
                        color = CmfTertiary
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(6.dp))
        Icon(
            imageVector = Icons.Outlined.ChevronRight,
            contentDescription = "Open workout details",
            tint = CmfOnSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(18.dp)
        )
    }
}

internal fun sportIconFor(type: String): ImageVector {
    val lower = type.lowercase()
    return when {
        "run" in lower -> Icons.AutoMirrored.Outlined.DirectionsRun
        "bike" in lower || "cycl" in lower -> Icons.AutoMirrored.Outlined.DirectionsBike
        "swim" in lower -> Icons.Outlined.Pool
        else -> Icons.Outlined.FitnessCenter
    }
}

private fun formatHours(minutes: Int): String {
    if (minutes <= 0) return "--"
    return "${minutes / 60}h ${minutes % 60}m"
}

private fun formatSessionWhen(workout: SavedWorkout, is24Hour: Boolean = true): String {
    val zone = ZoneId.systemDefault()
    val date = workout.startTime.atZone(zone).toLocalDate()
    val time = AppTimeFormat.formatHm(is24Hour, workout.startTime, zone)
    val day = when (date) {
        LocalDate.now() -> "Today"
        LocalDate.now().minusDays(1) -> "Yesterday"
        else -> date.format(DateTimeFormatter.ofPattern("EEE, MMM d"))
    }
    return "$day, $time"
}

private fun hrZone(bpm: Int): String = when {
    bpm < 120 -> "Z2"
    bpm < 140 -> "Z3"
    bpm < 160 -> "Z4"
    else -> "Z5"
}


@Composable
private fun LiveWorkoutCard(
    workoutType: String,
    bpm: Int?,
    durationSec: Int,
    caloriesKcal: Int? = null,
    distanceMeters: Int? = null,
    steps: Int? = null,
    isPaused: Boolean = false,
    canControlWatch: Boolean = false,
    onPauseToggle: () -> Unit = {},
    onEndWorkout: () -> Unit = {},
    onOpenLive: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hrs = durationSec / 3600
    val mins = (durationSec % 3600) / 60
    val secs = durationSec % 60
    val timeFormatted = if (hrs > 0) {
        "%02d:%02d:%02d".format(hrs, mins, secs)
    } else {
        "%02d:%02d".format(mins, secs)
    }

    val (zoneName, zoneColor) = when {
        bpm == null || bpm < 115 -> "Zone 1 • Warm Up" to Color(0xFF8E8E93)
        bpm in 115..135 -> "Zone 2 • Fat Burn" to Color(0xFF34C759)
        bpm in 136..155 -> "Zone 3 • Aerobic" to Color(0xFFFF9500)
        bpm in 156..175 -> "Zone 4 • Anaerobic" to Color(0xFFFF5722)
        else -> "Zone 5 • Peak" to Color(0xFFFF3B30)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .cmfCard()
            .background(CmfSurfaceLowest)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CmfPulseDot(color = if (isPaused) CmfOnSurfaceVariant else CmfPrimaryContainer, size = 10.dp)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isPaused) "PAUSED • $workoutType".uppercase() else "LIVE $workoutType".uppercase(),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    letterSpacing = 0.8.sp,
                    color = if (isPaused) CmfOnSurfaceVariant else CmfPrimaryContainer
                )
            }
            Row(
                modifier = Modifier
                    .clip(PillShape)
                    .background(CmfSurfaceLow)
                    .clickable(onClick = onOpenLive)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "View live",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = CmfOnSurface
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Column {
                Text(
                    text = "CURRENT HEART RATE",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    letterSpacing = 0.6.sp,
                    color = CmfOnSurfaceVariant
                )
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = bpm?.toString() ?: "--",
                        fontFamily = HeadlineFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 44.sp,
                        letterSpacing = (-1.0).sp,
                        color = CmfOnSurface
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "BPM",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        color = CmfOnSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                Row(
                    modifier = Modifier
                        .clip(PillShape)
                        .background(zoneColor.copy(alpha = 0.15f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(zoneColor)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = zoneName,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        color = zoneColor
                    )
                }
            }

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "ELAPSED TIME",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    letterSpacing = 0.6.sp,
                    color = CmfOnSurfaceVariant
                )
                Text(
                    text = timeFormatted,
                    fontFamily = HeadlineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 32.sp,
                    color = CmfOnSurface
                )
            }
        }

        if (caloriesKcal != null || (distanceMeters ?: 0) > 0 || (steps ?: 0) > 0) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                caloriesKcal?.let { kcal ->
                    MetricCell(
                        modifier = Modifier.weight(1f),
                        label = stringResource(R.string.workouts_burned),
                        value = kcal.toString(),
                        unit = "kcal",
                        valueColor = CmfPrimary
                    )
                }
                if ((distanceMeters ?: 0) > 0) {
                    val distMetric = WatchSettingsStore.getInstance(LocalContext.current).settings.collectAsState().value.effectiveDistanceMetric()
                    val (distVal, distUnit) = AppUnits.formatShortDistanceMeters(distanceMeters!!, distMetric)
                    MetricCell(
                        modifier = Modifier.weight(1f),
                        label = stringResource(R.string.workout_distance_label),
                        value = distVal,
                        unit = distUnit
                    )
                } else if ((steps ?: 0) > 0) {
                    MetricCell(
                        modifier = Modifier.weight(1f),
                        label = stringResource(R.string.workouts_steps),
                        value = steps.toString(),
                        unit = ""
                    )
                }
            }
        }

        WorkoutMediaCard(compact = true)

        if (canControlWatch) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(PillShape)
                        .background(if (isPaused) CmfPrimaryContainer else CmfSurfaceLow)
                        .clickable(onClick = onPauseToggle)
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isPaused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                        contentDescription = null,
                        tint = if (isPaused) CmfOnPrimary else CmfOnSurface,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isPaused) "Resume" else "Pause",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = if (isPaused) CmfOnPrimary else CmfOnSurface
                    )
                }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(PillShape)
                        .background(CmfError.copy(alpha = 0.12f))
                        .clickable(onClick = onEndWorkout)
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Stop,
                        contentDescription = null,
                        tint = CmfError,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Finish",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = CmfError
                    )
                }
            }
        }

        Text(
            text = if (canControlWatch) {
                "Controls stay synced with your watch. Workout & GPS data save here automatically when finished."
            } else {
                "Started on your watch — pause or end the session directly on the watch. Metrics sync when finished."
            },
            fontFamily = InterFontFamily,
            fontSize = 11.sp,
            color = CmfOnSurfaceVariant
        )
    }
}

private val QuickStartSports = listOf(
    CmfSport.OUTDOOR_WALK,
    CmfSport.OUTDOOR_RUN,
    CmfSport.OUTDOOR_CYCLE,
    CmfSport.INDOOR_RUN,
    CmfSport.STRENGTH_TRAINING,
    CmfSport.YOGA
)

@Composable
private fun StartWorkoutCard(
    selectedSport: CmfSport,
    connected: Boolean,
    onSelectSport: (CmfSport) -> Unit,
    onOpenAllSports: () -> Unit,
    onStart: () -> Unit,
    onSyncNow: () -> Unit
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
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.Watch,
                contentDescription = null,
                tint = CmfPrimaryContainer,
                modifier = Modifier.size(26.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Start Workout",
                    fontFamily = HeadlineFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp,
                    color = CmfOnSurface
                )
                Text(
                    text = if (selectedSport.isGpsEnabled) {
                        "Triggers ${selectedSport.displayName} on watch with phone GPS"
                    } else {
                        "Triggers ${selectedSport.displayName} directly on your watch"
                    },
                    fontFamily = InterFontFamily,
                    fontSize = 12.sp,
                    color = CmfOnSurfaceVariant
                )
            }
            Text(
                text = "Sync",
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = CmfPrimary,
                modifier = Modifier
                    .clip(PillShape)
                    .clickable(onClick = onSyncNow)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }

        val quickList = remember(selectedSport) {
            if (selectedSport in QuickStartSports) QuickStartSports else listOf(selectedSport) + QuickStartSports.dropLast(1)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            quickList.forEach { sport ->
                val isSelected = sport == selectedSport
                Row(
                    modifier = Modifier
                        .clip(PillShape)
                        .background(if (isSelected) CmfOnSurface else CmfSurfaceLow)
                        .clickable { onSelectSport(sport) }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (sport.isGpsEnabled) {
                        Icon(
                            imageVector = Icons.Outlined.GpsFixed,
                            contentDescription = null,
                            tint = if (isSelected) CmfPrimaryContainer else CmfOnSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        text = sport.displayName,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = if (isSelected) CmfSurfaceLowest else CmfOnSurface
                    )
                }
            }
            Row(
                modifier = Modifier
                    .clip(PillShape)
                    .background(CmfSurfaceLow)
                    .clickable(onClick = onOpenAllSports)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "More...",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = CmfPrimary
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(PillShape)
                .background(if (connected) CmfPrimaryContainer else CmfSurfaceLow)
                .clickable(enabled = connected, onClick = onStart)
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.PlayCircle,
                contentDescription = null,
                tint = if (connected) CmfOnPrimary else CmfOnSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (connected) "Start ${selectedSport.displayName}" else "Watch not connected",
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = if (connected) CmfOnPrimary else CmfOnSurfaceVariant
            )
        }
    }
}

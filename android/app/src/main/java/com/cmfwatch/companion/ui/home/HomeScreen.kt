package com.cmfwatch.companion.ui.home

import androidx.compose.foundation.Canvas
import com.cmfwatch.companion.features.AppTimeFormat
import com.cmfwatch.companion.features.AppUnits
import com.cmfwatch.companion.features.WatchSettingsStore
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.Air
import androidx.compose.material.icons.outlined.Adjust
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DirectionsRun
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.SelfImprovement
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.R
import com.cmfwatch.companion.domain.algorithms.WorkoutAnalytics
import com.cmfwatch.companion.domain.models.CmfSport
import com.cmfwatch.companion.domain.models.DashboardSummary
import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.storage.SavedWorkout
import com.cmfwatch.companion.storage.UserGoalStore
import com.cmfwatch.companion.ui.components.CmfAppHeader
import com.cmfwatch.companion.ui.components.CmfDialogActions
import com.cmfwatch.companion.ui.components.CmfPillShape
import com.cmfwatch.companion.ui.components.CmfPopupDialog
import com.cmfwatch.companion.ui.components.CmfPulseDot
import com.cmfwatch.companion.ui.components.CmfStatusPill
import com.cmfwatch.companion.ui.components.cmfCard
import com.cmfwatch.companion.ui.components.isCmfConnected
import com.cmfwatch.companion.ui.theme.CmfBackground
import com.cmfwatch.companion.ui.theme.CmfError
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfOutlineVariant
import com.cmfwatch.companion.ui.theme.CmfPrimary
import com.cmfwatch.companion.ui.theme.CmfPrimaryContainer
import com.cmfwatch.companion.ui.theme.CmfSecondaryContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceLow
import com.cmfwatch.companion.ui.theme.CmfSurfaceLowest
import com.cmfwatch.companion.ui.theme.CmfTertiary
import com.cmfwatch.companion.ui.theme.CmfTertiaryContainer
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily
import java.text.NumberFormat
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

private val CardShape = RoundedCornerShape(32.dp)
private val PillShape = RoundedCornerShape(50)
private val CardShadow = Color(0x3D000000)

@Composable
fun HomeScreen(
    summary: DashboardSummary,
    accountInitials: String? = null,
    onActivityClick: () -> Unit = {},
    onWorkoutClick: (SavedWorkout) -> Unit = {},
    onHeartRateClick: () -> Unit = {},
    onSpO2Click: () -> Unit = {},
    onStressClick: () -> Unit = {},
    onSleepClick: () -> Unit = {},
    onWatchCardClick: () -> Unit = {},
    onSyncNow: () -> Unit = {},
    onSetStandHours: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val goalVersion by UserGoalStore.version.collectAsState()
    val goals = remember(context, summary, goalVersion) { UserGoalStore(context).getGoals() }
    var showGoalDialog by remember { mutableStateOf(false) }

    val moveVal = summary.todayCaloriesKcal ?: 0
    val moveGoal = goals.caloriesGoal
    val moveProgress = (moveVal.toFloat() / moveGoal.toFloat()).coerceIn(0f, 1.2f)

    val exerciseVal = remember(summary.workoutsToday) {
        // Exercise minutes ONLY come from actual recorded workouts — no fake estimation
        summary.workoutsToday.sumOf { it.durationMinutes }
    }
    val exerciseGoal = goals.exerciseMinutesGoal
    val exerciseProgress = (exerciseVal.toFloat() / exerciseGoal.toFloat()).coerceIn(0f, 1.2f)

    val standVal = summary.activeStandHours
    val standGoal = goals.standHoursGoal
    val standProgress = (standVal.toFloat() / standGoal.toFloat()).coerceIn(0f, 1.2f)

    val completedPct = (((moveProgress.coerceAtMost(1f) +
        exerciseProgress.coerceAtMost(1f) +
        standProgress.coerceAtMost(1f)) / 3f) * 100f).roundToInt()
    val goalPct = completedPct.coerceAtLeast(
        ((moveProgress.coerceAtMost(1f) * 100f)).roundToInt()
    )

    val sleepMinutes = summary.lastSleepMinutes
    val sleepGoal = goals.sleepGoalMinutes.coerceAtLeast(1)
    val sleepScore = sleepMinutes?.let { ((it / sleepGoal.toFloat()) * 100f).roundToInt().coerceIn(0, 100) }
    val hrMin = summary.hrSamplesToday.minOfOrNull { it.bpm }
    val hrMax = summary.hrSamplesToday.maxOfOrNull { it.bpm }
    val hrPoints = remember(summary.hrSamplesToday) {
        summary.hrSamplesToday.takeLast(24).map { it.bpm.toFloat() }
    }

    val latestWorkout = remember(summary.workoutsAll, summary.workoutsToday) {
        summary.workoutsToday.maxByOrNull { it.startTime }
            ?: summary.workoutsAll.maxByOrNull { it.startTime }
    }
    val watchOnlyFitnessOverview = remember(summary.workoutsAll, summary.watchVitalityDays) {
        WorkoutAnalytics.buildWatchOnlyFitnessOverview(
            workouts = summary.workoutsAll,
            vitalityDays = summary.watchVitalityDays
        )
    }
    val remainingKcal = max(0, moveGoal - moveVal)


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
            onAvatarClick = onWatchCardClick
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = 8.dp,
                bottom = 132.dp
            ),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            item {
                DateGreetingRow(lastSyncedAt = summary.lastSyncedAt, onSyncNow = onSyncNow)
            }

            if (summary.isWorkoutActive) {
                item {
                    ActiveWorkoutBanner(
                        sportType = summary.activeWorkoutType,
                        bpm = summary.liveWorkoutBpm ?: summary.latestHeartRate,
                        durationSec = summary.liveWorkoutDurationSec,
                        onClick = onActivityClick
                    )
                }
            }

            item {
                ActivityRingsCard(
                    completedPct = completedPct,
                    goalPct = goalPct,
                    moveVal = moveVal,
                    moveGoal = moveGoal,
                    exerciseVal = exerciseVal,
                    exerciseGoal = exerciseGoal,
                    standVal = standVal,
                    standGoal = standGoal,
                    moveProgress = moveProgress.coerceAtMost(1f),
                    exerciseProgress = exerciseProgress.coerceAtMost(1f),
                    standProgress = standProgress.coerceAtMost(1f),
                    todaySteps = summary.todaySteps,
                    stepGoal = goals.stepGoal,
                    todayDistanceKm = summary.todayDistanceKm,
                    onClick = onActivityClick,
                    onEditGoals = { showGoalDialog = true }
                )
            }

            item {
                VitalsGlanceSection(
                    bpm = summary.latestHeartRate,
                    hrMin = hrMin,
                    hrMax = hrMax,
                    hrPoints = hrPoints,
                    sleepScore = sleepScore,
                    sleepMinutes = sleepMinutes,
                    sleepGoalMinutes = sleepGoal,
                    spo2 = summary.latestSpO2,
                    stress = summary.latestStressScore,
                    lastSyncedAt = summary.lastSyncedAt,
                    onHeartRateClick = onHeartRateClick,
                    onSpO2Click = onSpO2Click,
                    onStressClick = onStressClick,
                    onSleepClick = onSleepClick
                )
            }

            if (watchOnlyFitnessOverview != null || summary.workoutsAll.isNotEmpty()) {
                item {
                    com.cmfwatch.companion.ui.activity.ActiveScoreAndLoadCard(
                        overview = watchOnlyFitnessOverview,
                        compact = true,
                        onClick = onActivityClick,
                        watchDataOnly = true
                    )
                }
            }

            item {
                LatestWorkoutSection(
                    workout = latestWorkout,
                    hrSamples = summary.hrSamplesAll,
                    onViewAll = onActivityClick,
                    onWorkoutClick = onWorkoutClick
                )
            }

            item {
                DailyMilestoneBanner(remainingKcal = remainingKcal)
            }

            item { Spacer(modifier = Modifier.height(8.dp)) }
        }
    }

    if (showGoalDialog) {
        com.cmfwatch.companion.ui.activity.GoalSettingsDialog(
            currentGoals = goals,
            onDismiss = { showGoalDialog = false },
            onSave = {
                com.cmfwatch.companion.ui.activity.saveGoalsAndSync(context, it)
                showGoalDialog = false
            }
        )
    }
}

@Composable
private fun DateGreetingRow(lastSyncedAt: Instant?, onSyncNow: () -> Unit) {
    val context = LocalContext.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom
    ) {
        Column {
            Text(
                text = LocalDate.now()
                    .format(DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.getDefault()))
                    .uppercase(Locale.getDefault()),
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                letterSpacing = 0.8.sp,
                color = CmfOnSurfaceVariant
            )
            Text(
                text = stringResource(R.string.common_today),
                fontFamily = HeadlineFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 28.sp,
                letterSpacing = (-0.5).sp,
                color = CmfOnSurface
            )
        }
        Row(
            modifier = Modifier
                .shadow(4.dp, PillShape, ambientColor = Color(0x22000000), spotColor = CardShadow)
                .clip(PillShape)
                .background(CmfSurfaceLowest)
                .clickable(onClick = onSyncNow)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CmfPulseDot(color = CmfTertiaryContainer, size = 8.dp)
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = formatSynced(lastSyncedAt, context),
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                color = CmfOnSurfaceVariant
            )
        }
    }
}

@Composable
private fun ActivityRingsCard(
    completedPct: Int,
    goalPct: Int,
    moveVal: Int,
    moveGoal: Int,
    exerciseVal: Int,
    exerciseGoal: Int,
    standVal: Int,
    standGoal: Int,
    moveProgress: Float,
    exerciseProgress: Float,
    standProgress: Float,
    todaySteps: Int?,
    stepGoal: Int,
    todayDistanceKm: Float?,
    onClick: () -> Unit,
    onStandClick: () -> Unit = {},
    onEditGoals: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard()
            .clickable(onClick = onClick)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Outlined.Adjust,
                    contentDescription = null,
                    tint = CmfPrimaryContainer,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.home_activity_rings),
                    fontFamily = HeadlineFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 18.sp,
                    color = CmfOnSurface
                )
            }
            Box(
                modifier = Modifier
                    .clip(PillShape)
                    .background(CmfSurfaceLow)
                    .clickable(onClick = onEditGoals)
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = "GOAL $goalPct% · EDIT",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    letterSpacing = 0.6.sp,
                    color = CmfOnSurfaceVariant
                )
            }
        }

        Box(
            modifier = Modifier
                .padding(vertical = 12.dp)
                .size(252.dp),
            contentAlignment = Alignment.Center
        ) {
            ConcentricActivityRings(
                move = moveProgress,
                exercise = exerciseProgress,
                stand = standProgress,
                modifier = Modifier.fillMaxSize()
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = "$completedPct",
                        fontFamily = HeadlineFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 34.sp,
                        letterSpacing = (-0.7).sp,
                        color = CmfOnSurface
                    )
                    Text(
                        text = "%",
                        fontFamily = HeadlineFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        color = CmfOnSurface,
                        modifier = Modifier.padding(bottom = 4.dp, start = 1.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.home_completed),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp,
                    letterSpacing = 0.8.sp,
                    color = CmfOnSurfaceVariant
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            RingMetricChip(
                modifier = Modifier.weight(1f),
                label = stringResource(R.string.home_move),
                value = "$moveVal",
                subtitle = stringResource(R.string.home_unit_kcal_fmt, moveGoal),
                dot = CmfPrimaryContainer
            )
            RingMetricChip(
                modifier = Modifier.weight(1f),
                label = stringResource(R.string.home_exercise),
                value = "$exerciseVal",
                subtitle = stringResource(R.string.home_unit_min_fmt, exerciseGoal),
                dot = CmfTertiaryContainer
            )
            RingMetricChip(
                modifier = Modifier.weight(1f),
                label = stringResource(R.string.home_stand),
                value = "$standVal",
                subtitle = stringResource(R.string.home_unit_hrs_fmt, standGoal),
                dot = CmfSecondaryContainer
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        DailyStepsStrip(
            steps = todaySteps,
            stepGoal = stepGoal,
            distanceKm = todayDistanceKm
        )
    }
}

@Composable
private fun DailyStepsStrip(
    steps: Int?,
    stepGoal: Int,
    distanceKm: Float?
) {
    val nf = remember { NumberFormat.getIntegerInstance() }
    val safeGoal = stepGoal.coerceAtLeast(1)
    val progress = ((steps ?: 0).toFloat() / safeGoal.toFloat()).coerceIn(0f, 1f)
    val pct = if (steps != null) ((steps.toFloat() / safeGoal.toFloat()) * 100f).roundToInt() else null

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(CmfSurfaceLow)
            .padding(horizontal = 14.dp, vertical = 12.dp)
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
                        text = stringResource(R.string.home_steps_today),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                        letterSpacing = 0.5.sp,
                        color = CmfOnSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = steps?.let { nf.format(it) } ?: "--",
                        fontFamily = HeadlineFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                        color = CmfOnSurface
                    )
                    Text(
                        text = " / ${nf.format(stepGoal)}",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = CmfOnSurfaceVariant,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                val distMetric = WatchSettingsStore.getInstance(LocalContext.current).settings.collectAsState().value.effectiveDistanceMetric()
                Text(
                    text = pct?.let { "$it%" } ?: "--",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = CmfOnSurface
                )
                Text(
                    text = distanceKm?.let { AppUnits.formatDistance(it, distMetric) } ?: stringResource(R.string.home_distance_empty),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = CmfOnSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(PillShape)
                .background(CmfSurfaceContainer)
        ) {
            if (progress > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress)
                        .height(6.dp)
                        .clip(PillShape)
                        .background(CmfPrimaryContainer)
                )
            }
        }
    }
}

@Composable
private fun ConcentricActivityRings(
    move: Float,
    exercise: Float,
    stand: Float,
    modifier: Modifier = Modifier
) {
    val track = CmfSurfaceContainer
    val moveColor = CmfPrimaryContainer
    val exerciseColor = CmfTertiaryContainer
    val standColor = CmfSecondaryContainer
    Canvas(modifier = modifier) {
        val stroke = 11.dp.toPx()
        val gap = 10.dp.toPx()
        val cx = size.width / 2f
        val cy = size.height / 2f
        val outer = size.minDimension / 2f - stroke / 2f - 6.dp.toPx()
        val mid = outer - stroke - gap
        val inner = mid - stroke - gap

        fun ring(radius: Float, progress: Float, color: Color) {
            val topLeft = Offset(cx - radius, cy - radius)
            val arcSize = Size(radius * 2, radius * 2)
            drawArc(
                color = track,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            if (progress > 0f) {
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = 360f * progress.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round)
                )
            }
        }

        ring(outer, move, moveColor)
        ring(mid, exercise, exerciseColor)
        ring(inner, stand, standColor)
    }
}

@Composable
private fun RingMetricChip(
    label: String,
    value: String,
    subtitle: String,
    dot: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(CmfSurfaceLow)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dot)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                letterSpacing = 0.5.sp,
                color = CmfOnSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            fontFamily = HeadlineFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            color = CmfOnSurface
        )
        Text(
            text = subtitle,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            color = CmfOnSurfaceVariant
        )
    }
}

@Composable
private fun VitalsGlanceSection(
    bpm: Int?,
    hrMin: Int?,
    hrMax: Int?,
    hrPoints: List<Float>,
    sleepScore: Int?,
    sleepMinutes: Int?,
    sleepGoalMinutes: Int = 480,
    spo2: Int?,
    stress: Int?,
    lastSyncedAt: Instant?,
    onHeartRateClick: () -> Unit,
    onSpO2Click: () -> Unit,
    onStressClick: () -> Unit,
    onSleepClick: () -> Unit
) {
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.home_vitals_glance),
                fontFamily = HeadlineFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = CmfOnSurface
            )
            Text(
                text = com.cmfwatch.companion.ui.device.formatLastSynced(lastSyncedAt, context),
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = CmfPrimary
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HeartRateCard(
                modifier = Modifier.weight(1f),
                bpm = bpm,
                min = hrMin,
                max = hrMax,
                points = hrPoints,
                onClick = onHeartRateClick
            )
            SleepCard(
                modifier = Modifier.weight(1f),
                score = sleepScore,
                minutes = sleepMinutes,
                sleepGoalMinutes = sleepGoalMinutes,
                onClick = onSleepClick
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BloodOxygenCard(modifier = Modifier.weight(1f), spo2 = spo2, onClick = onSpO2Click)
            StressCard(modifier = Modifier.weight(1f), score = stress, onClick = onStressClick)
        }
    }
}

@Composable
private fun VitalCardScaffold(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .height(176.dp)
            .cmfCard()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
        content = content
    )
}

@Composable
private fun HeartRateCard(
    bpm: Int?,
    min: Int?,
    max: Int?,
    points: List<Float>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    VitalCardScaffold(modifier = modifier, onClick = onClick) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = stringResource(R.string.home_heart_rate),
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                letterSpacing = 0.6.sp,
                color = CmfOnSurfaceVariant
            )
            Icon(
                imageVector = Icons.Filled.Favorite,
                contentDescription = null,
                tint = CmfError,
                modifier = Modifier.size(18.dp)
            )
        }
        Column {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = bpm?.toString() ?: "--",
                    fontFamily = HeadlineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 36.sp,
                    letterSpacing = (-0.7).sp,
                    color = CmfOnSurface
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "BPM",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = CmfOnSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            Text(
                text = if (min != null && max != null) stringResource(R.string.home_hr_range, min, max) else stringResource(R.string.home_hr_waiting),
                fontFamily = InterFontFamily,
                fontSize = 13.sp,
                color = CmfOnSurfaceVariant
            )
        }
        Sparkline(points = points, color = CmfError, modifier = Modifier.fillMaxWidth().height(32.dp))
    }
}

@Composable
private fun SleepCard(
    score: Int?,
    minutes: Int?,
    sleepGoalMinutes: Int = 480,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val duration = minutes?.let { "${it / 60}h ${it % 60}m" } ?: "--"
    val delta = minutes?.let { it - sleepGoalMinutes }
    VitalCardScaffold(modifier = modifier, onClick = onClick) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = stringResource(R.string.home_sleep),
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                letterSpacing = 0.6.sp,
                color = CmfOnSurfaceVariant
            )
            Icon(
                imageVector = Icons.Outlined.Bedtime,
                contentDescription = null,
                tint = CmfSecondaryContainer,
                modifier = Modifier.size(18.dp)
            )
        }
        Column {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = score?.toString() ?: "--",
                    fontFamily = HeadlineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 36.sp,
                    letterSpacing = (-0.7).sp,
                    color = CmfOnSurface
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "/ 100",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = CmfOnSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            Text(
                text = when {
                    score == null -> stringResource(R.string.home_sleep_no_data)
                    score >= 80 -> stringResource(R.string.home_sleep_optimal)
                    score >= 60 -> stringResource(R.string.home_sleep_fair)
                    else -> stringResource(R.string.home_sleep_needs_rest)
                },
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                color = CmfTertiary
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(PillShape)
                .background(CmfSurfaceLow)
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = duration,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
                color = CmfOnSurface
            )
            Text(
                text = when {
                    delta == null -> ""
                    delta >= 0 -> "+${delta}m"
                    else -> "${delta}m"
                },
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                color = CmfTertiary
            )
        }
    }
}

@Composable
private fun BloodOxygenCard(spo2: Int?, modifier: Modifier = Modifier, onClick: () -> Unit = {}) {
    VitalCardScaffold(modifier = modifier, onClick = onClick) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = stringResource(R.string.home_blood_oxygen),
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                letterSpacing = 0.6.sp,
                color = CmfOnSurfaceVariant
            )
            Icon(
                imageVector = Icons.Outlined.Air,
                contentDescription = null,
                tint = CmfSecondaryContainer,
                modifier = Modifier.size(18.dp)
            )
        }
        Column {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = spo2?.toString() ?: "--",
                    fontFamily = HeadlineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 36.sp,
                    letterSpacing = (-0.7).sp,
                    color = CmfOnSurface
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "%",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = CmfOnSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            Text(
                text = when {
                    spo2 == null -> stringResource(R.string.home_no_reading_yet)
                    spo2 >= 95 -> stringResource(R.string.home_spo2_normal)
                    else -> stringResource(R.string.home_spo2_low)
                },
                fontFamily = InterFontFamily,
                fontSize = 13.sp,
                color = CmfOnSurfaceVariant
            )
        }
        ThinProgress(progress = (spo2 ?: 0) / 100f, color = CmfSecondaryContainer)
    }
}

@Composable
private fun StressCard(score: Int?, modifier: Modifier = Modifier, onClick: () -> Unit = {}) {
    VitalCardScaffold(modifier = modifier, onClick = onClick) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = stringResource(R.string.home_stress),
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                letterSpacing = 0.6.sp,
                color = CmfOnSurfaceVariant
            )
            Icon(
                imageVector = Icons.Outlined.SelfImprovement,
                contentDescription = null,
                tint = CmfTertiary,
                modifier = Modifier.size(18.dp)
            )
        }
        Column {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = score?.toString() ?: "--",
                    fontFamily = HeadlineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 36.sp,
                    letterSpacing = (-0.7).sp,
                    color = CmfOnSurface
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "/ 100",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = CmfOnSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp)
                )
            }
            Text(
                text = when {
                    score == null -> stringResource(R.string.home_no_reading_yet)
                    score <= 30 -> stringResource(R.string.home_stress_relaxed)
                    score <= 60 -> stringResource(R.string.home_stress_moderate)
                    else -> stringResource(R.string.home_stress_high)
                },
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                color = CmfTertiary
            )
        }
        ThinProgress(progress = (score ?: 0) / 100f, color = CmfTertiaryContainer)
    }
}

@Composable
private fun ThinProgress(progress: Float, color: Color) {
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
                    .fillMaxWidth(progress.coerceIn(0.02f, 1f))
                    .height(8.dp)
                    .clip(PillShape)
                    .background(color)
            )
        }
    }
}

@Composable
private fun Sparkline(points: List<Float>, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        if (points.size < 2) {
            // No data: show a flat dashed center line instead of fake bezier
            val dashEffect = androidx.compose.ui.graphics.PathEffect
                .dashPathEffect(floatArrayOf(8f, 6f), 0f)
            drawLine(
                color = color.copy(alpha = 0.25f),
                start = Offset(0f, size.height * 0.5f),
                end = Offset(size.width, size.height * 0.5f),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = dashEffect
            )
            return@Canvas
        }
        val min = points.min()
        val max = points.max().coerceAtLeast(min + 1f)
        val line = Path()
        val fill = Path()
        points.forEachIndexed { i, v ->
            val x = size.width * (i / (points.lastIndex.toFloat()))
            val y = size.height * (1f - ((v - min) / (max - min)))
            if (i == 0) {
                line.moveTo(x, y)
                fill.moveTo(x, size.height)
                fill.lineTo(x, y)
            } else {
                line.lineTo(x, y)
                fill.lineTo(x, y)
            }
        }
        fill.lineTo(size.width, size.height)
        fill.close()
        drawPath(fill, color.copy(alpha = 0.12f))
        drawPath(line, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
private fun LatestWorkoutSection(
    workout: SavedWorkout?,
    hrSamples: List<HeartRateSample>,
    onViewAll: () -> Unit,
    onWorkoutClick: (SavedWorkout) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.home_latest_workout),
                    fontFamily = HeadlineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = CmfOnSurface
                )
                CmfStatusPill(
                    text = stringResource(R.string.badge_beta),
                    container = CmfPrimaryContainer.copy(alpha = 0.14f),
                    content = CmfPrimary
                )
            }
            Row(
                modifier = Modifier.clickable(onClick = onViewAll),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.home_view_all),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = CmfPrimary
                )
                Icon(
                    imageVector = Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = CmfPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        val context = LocalContext.current
        val is24h = AppTimeFormat.is24Hour(context)
        val zone = remember { ZoneId.systemDefault() }
        val today = LocalDate.now(zone)
        val title = workout?.type?.ifBlank { "Workout" } ?: stringResource(R.string.home_no_workout_yet)
        val timeLabel = workout?.startTime?.atZone(zone)?.let { z ->
            val timeStr = AppTimeFormat.formatHm(is24h, z.toInstant(), zone)
                .uppercase(Locale.getDefault())
            when (z.toLocalDate()) {
                today -> timeStr
                today.minusDays(1) -> "Yesterday · $timeStr"
                else -> "${z.format(DateTimeFormatter.ofPattern("MMM d", Locale.getDefault()))} · $timeStr"
            }
        } ?: "--"
        val dist = workout?.distanceKm
        val sport = workout?.let {
            if (it.sportCode >= 0) CmfSport.fromId(it.sportCode) else CmfSport.fromName(it.type)
        }
        val tracksDistance = sport == null || sport == CmfSport.UNKNOWN || sport.tracksDistance
        val duration = workout?.let {
            val sec = if (it.durationSeconds > 0) it.durationSeconds else it.durationMinutes * 60
            if (sec < 3600) "%d:%02d".format(sec / 60, sec % 60) else formatDuration(it.durationMinutes)
        } ?: "--"
        val kcal = workout?.caloriesKcal
        val resolvedHr = remember(workout, hrSamples) { workout?.let { WorkoutAnalytics.resolveHr(it, hrSamples) } }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .cmfCard()
                .clickable { workout?.let(onWorkoutClick) ?: onViewAll() }
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(CmfSurfaceContainer),
                contentAlignment = Alignment.Center
            ) {
                RouteThumb()
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(CmfPrimary.copy(alpha = 0.10f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.DirectionsRun,
                        contentDescription = null,
                        tint = CmfPrimaryContainer,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = CmfOnSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Box(
                        modifier = Modifier
                            .clip(PillShape)
                            .background(CmfSurfaceLow)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = timeLabel,
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.sp,
                            letterSpacing = 0.4.sp,
                            color = CmfOnSurfaceVariant
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                val validDist = dist?.takeIf { tracksDistance && it >= 0.05f }
                val avgHr = resolvedHr?.avgHr
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (validDist != null) {
                        val distMetric = WatchSettingsStore.getInstance(LocalContext.current).settings.collectAsState().value.effectiveDistanceMetric()
                        Text(
                            text = AppUnits.formatDistanceNumber(validDist, distMetric, decimals = 1),
                            fontFamily = HeadlineFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = CmfOnSurface
                        )
                        Text(
                            text = " ${AppUnits.distanceUnitLabel(distMetric)}",
                            fontFamily = InterFontFamily,
                            fontSize = 12.sp,
                            color = CmfOnSurfaceVariant
                        )
                        Dot()
                    }
                    Text(
                        text = duration,
                        fontFamily = HeadlineFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 18.sp,
                        color = CmfOnSurface
                    )
                    Dot()
                    Text(
                        text = kcal?.toString() ?: "--",
                        fontFamily = HeadlineFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 18.sp,
                        color = CmfPrimary
                    )
                    Text(
                        text = " kcal",
                        fontFamily = InterFontFamily,
                        fontSize = 12.sp,
                        color = CmfOnSurfaceVariant
                    )
                    if (validDist == null && avgHr != null) {
                        Dot()
                        Text(
                            text = "$avgHr bpm",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = CmfError
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RouteThumb() {
    // No GPS route data available — show a clean placeholder icon overlay
    // instead of a fake generated map
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(CmfSurfaceLow)
        )
        Icon(
            imageVector = Icons.Outlined.DirectionsRun,
            contentDescription = null,
            tint = CmfPrimaryContainer.copy(alpha = 0.35f),
            modifier = Modifier.size(28.dp)
        )
    }
}

@Composable
private fun Dot() {
    Box(
        modifier = Modifier
            .padding(horizontal = 8.dp)
            .size(4.dp)
            .clip(CircleShape)
            .background(CmfOutlineVariant)
    )
}

@Composable
private fun DailyMilestoneBanner(remainingKcal: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(CmfSurfaceLow)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(CmfPrimaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.EmojiEvents,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column {
            Text(
                text = stringResource(R.string.home_milestone),
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                letterSpacing = 0.6.sp,
                color = CmfOnSurfaceVariant
            )
            Text(
                text = if (remainingKcal > 0) {
                    stringResource(R.string.home_milestone_left, remainingKcal)
                } else {
                    stringResource(R.string.home_milestone_done)
                },
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                color = CmfOnSurface
            )
        }
    }
}

private fun formatSynced(instant: Instant?, context: android.content.Context? = null): String {
    if (instant == null) return context?.getString(R.string.sync_short_none) ?: "Not synced"
    val mins = Duration.between(instant, Instant.now()).toMinutes()
    return when {
        mins < 1 -> context?.getString(R.string.sync_short_now) ?: "Synced just now"
        mins < 60 -> {
            val m = mins.toInt()
            context?.getString(R.string.sync_short_mins, m) ?: "Synced ${m}m ago"
        }
        else -> {
            val h = (mins / 60).toInt()
            context?.getString(R.string.sync_short_hours, h) ?: "Synced ${h}h ago"
        }
    }
}

private fun formatDuration(totalMinutes: Int): String {
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:00", hours, minutes)
    } else {
        String.format(Locale.US, "%d:%02d", totalMinutes, 0)
    }
}


@Composable
private fun ActiveWorkoutBanner(
    sportType: String,
    bpm: Int?,
    durationSec: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hrs = durationSec / 3600
    val mins = (durationSec % 3600) / 60
    val secs = durationSec % 60
    val timeFormatted = if (hrs > 0) "%02d:%02d:%02d".format(hrs, mins, secs) else "%02d:%02d".format(mins, secs)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .shadow(8.dp, RoundedCornerShape(24.dp), ambientColor = Color(0x33FF5722), spotColor = Color(0x33FF5722))
            .clip(RoundedCornerShape(24.dp))
            .background(CmfPrimaryContainer)
            .clickable(onClick = onClick)
            .padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CmfPulseDot(color = Color.White, size = 8.dp)
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.home_workout_in_progress),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.sp,
                    letterSpacing = 0.8.sp,
                    color = Color.White.copy(alpha = 0.9f)
                )
            }
            Text(
                text = sportType,
                fontFamily = HeadlineFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                color = Color.White
            )
            Text(
                text = stringResource(R.string.home_workout_tap_live),
                fontFamily = InterFontFamily,
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.8f)
            )
        }

        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = bpm?.toString() ?: "--",
                    fontFamily = HeadlineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 28.sp,
                    color = Color.White
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = "BPM",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
            Text(
                text = timeFormatted,
                fontFamily = HeadlineFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = Color.White
            )
        }
    }
}

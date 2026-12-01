package com.cmfwatch.companion.ui.home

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.domain.models.DashboardSummary
import com.cmfwatch.companion.storage.SavedWorkout
import com.cmfwatch.companion.storage.UserGoalStore
import com.cmfwatch.companion.ui.components.CmfAppHeader
import com.cmfwatch.companion.ui.components.CmfDialogActions
import com.cmfwatch.companion.ui.components.CmfPillShape
import com.cmfwatch.companion.ui.components.CmfPopupDialog
import com.cmfwatch.companion.ui.components.CmfPulseDot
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
private val CardShadow = Color(0x14000000)

@Composable
fun HomeScreen(
    summary: DashboardSummary,
    accountInitials: String? = null,
    onActivityClick: () -> Unit = {},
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
    val goals = remember(context) { UserGoalStore(context).getGoals() }
    var showStandCalibrateDialog by remember { mutableStateOf(false) }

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
    val sleepScore = sleepMinutes?.let { ((it / 480f) * 100f).roundToInt().coerceIn(0, 100) }
    val hrMin = summary.hrSamplesToday.minOfOrNull { it.bpm }
    val hrMax = summary.hrSamplesToday.maxOfOrNull { it.bpm }
    val hrPoints = remember(summary.hrSamplesToday) {
        summary.hrSamplesToday.takeLast(24).map { it.bpm.toFloat() }
    }

    val latestWorkout = summary.workoutsToday.maxByOrNull { it.startTime }
    val remainingKcal = max(0, moveGoal - moveVal)


    Column(
        modifier = modifier
            .fillMaxSize()
            .background(CmfBackground)
    ) {
        CmfAppHeader(
            connected = summary.connectionState.isCmfConnected(),
            battery = summary.deviceBatteryLevel,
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
                    onStandClick = { showStandCalibrateDialog = true }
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
                    spo2 = summary.latestSpO2,
                    stress = summary.latestStressScore,
                    lastSyncedAt = summary.lastSyncedAt,
                    onHeartRateClick = onHeartRateClick,
                    onSpO2Click = onSpO2Click,
                    onStressClick = onStressClick,
                    onSleepClick = onSleepClick
                )
            }

            item {
                LatestWorkoutSection(
                    workout = latestWorkout,
                    fallbackDistanceKm = summary.todayDistanceKm,
                    fallbackKcal = summary.todayCaloriesKcal,
                    onViewAll = onActivityClick
                )
            }

            item {
                DailyMilestoneBanner(remainingKcal = remainingKcal)
            }

            item { Spacer(modifier = Modifier.height(8.dp)) }
        }

        if (showStandCalibrateDialog) {
            var tempStand by remember { mutableStateOf(standVal) }
            CmfPopupDialog(
                title = "Calibrate Stand Hours",
                subtitle = "Match what your CMF Watch currently shows for today",
                icon = Icons.Outlined.AccessibilityNew,
                onDismissRequest = { showStandCalibrateDialog = false },
                footer = {
                    CmfDialogActions(
                        confirmText = "Save & Match Watch",
                        onConfirm = {
                            onSetStandHours(tempStand)
                            showStandCalibrateDialog = false
                        },
                        dismissText = "Cancel",
                        onDismiss = { showStandCalibrateDialog = false }
                    )
                }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(CmfSurfaceLow)
                        .padding(vertical = 18.dp, horizontal = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        IconButton(
                            onClick = { if (tempStand > 0) tempStand-- },
                            modifier = Modifier.size(44.dp).clip(CircleShape).background(CmfSurfaceLowest)
                        ) {
                            Text("−", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = CmfOnSurface)
                        }
                        Spacer(modifier = Modifier.width(24.dp))
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "$tempStand",
                                fontFamily = HeadlineFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 36.sp,
                                color = CmfOnSurface
                            )
                            Text(
                                text = "of $standGoal hrs goal",
                                fontFamily = InterFontFamily,
                                fontSize = 12.sp,
                                color = CmfOnSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(24.dp))
                        IconButton(
                            onClick = { if (tempStand < 24) tempStand++ },
                            modifier = Modifier.size(44.dp).clip(CircleShape).background(CmfSurfaceLowest)
                        ) {
                            Text("+", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = CmfOnSurface)
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(4, 8, 10, 12).forEach { preset ->
                            val selected = tempStand == preset
                            Box(
                                modifier = Modifier
                                    .clip(CmfPillShape)
                                    .background(if (selected) CmfPrimaryContainer else CmfSurfaceLowest)
                                    .clickable { tempStand = preset }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = "${preset}h",
                                    fontFamily = InterFontFamily,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = if (selected) Color.White else CmfOnSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DateGreetingRow(lastSyncedAt: Instant?, onSyncNow: () -> Unit) {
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
                text = "Today",
                fontFamily = HeadlineFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 28.sp,
                letterSpacing = (-0.5).sp,
                color = CmfOnSurface
            )
        }
        Row(
            modifier = Modifier
                .shadow(1.dp, PillShape)
                .clip(PillShape)
                .background(CmfSurfaceLowest)
                .clickable(onClick = onSyncNow)
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            CmfPulseDot(color = CmfTertiaryContainer, size = 8.dp)
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = formatSynced(lastSyncedAt),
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
    onStandClick: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(1.dp, CardShape, ambientColor = CardShadow, spotColor = CardShadow)
            .clip(CardShape)
            .background(CmfSurfaceLowest)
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
                    text = "Activity Rings",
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
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Text(
                    text = "GOAL $goalPct%",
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
                    text = "COMPLETED",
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
                label = "MOVE",
                value = "$moveVal",
                subtitle = "/ $moveGoal kcal",
                dot = CmfPrimaryContainer
            )
            RingMetricChip(
                modifier = Modifier.weight(1f),
                label = "EXERCISE",
                value = "$exerciseVal",
                subtitle = "/ $exerciseGoal min",
                dot = CmfTertiaryContainer
            )
            RingMetricChip(
                modifier = Modifier.weight(1f),
                label = "STAND",
                value = "$standVal",
                subtitle = "/ $standGoal hrs",
                dot = CmfSecondaryContainer,
                onClick = onStandClick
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
                        text = "STEPS TODAY",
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
                Text(
                    text = pct?.let { "$it%" } ?: "--",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = CmfOnSurface
                )
                Text(
                    text = distanceKm?.let { String.format(Locale.US, "%.2f km", it) } ?: "Distance --",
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
    Canvas(modifier = modifier) {
        val stroke = 11.dp.toPx()
        val gap = 10.dp.toPx()
        val cx = size.width / 2f
        val cy = size.height / 2f
        val outer = size.minDimension / 2f - stroke / 2f - 6.dp.toPx()
        val mid = outer - stroke - gap
        val inner = mid - stroke - gap
        val track = CmfSurfaceContainer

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

        ring(outer, move, CmfPrimaryContainer)
        ring(mid, exercise, CmfTertiaryContainer)
        ring(inner, stand, CmfSecondaryContainer)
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
    spo2: Int?,
    stress: Int?,
    lastSyncedAt: Instant?,
    onHeartRateClick: () -> Unit,
    onSpO2Click: () -> Unit,
    onStressClick: () -> Unit,
    onSleepClick: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Vitals Glance",
                fontFamily = HeadlineFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = CmfOnSurface
            )
            Text(
                text = com.cmfwatch.companion.ui.device.formatLastSynced(lastSyncedAt),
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
            .shadow(1.dp, CardShape, ambientColor = CardShadow, spotColor = CardShadow)
            .clip(CardShape)
            .background(CmfSurfaceLowest)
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
                text = "HEART RATE",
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
                text = if (min != null && max != null) "$min - $max range" else "Waiting for samples",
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
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val duration = minutes?.let { "${it / 60}h ${it % 60}m" } ?: "--"
    val delta = minutes?.let { it - 438 }
    VitalCardScaffold(modifier = modifier, onClick = onClick) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                text = "SLEEP",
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
                    score == null -> "No sleep data"
                    score >= 80 -> "Optimal rest"
                    score >= 60 -> "Fair recovery"
                    else -> "Needs rest"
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
                text = "BLOOD OXYGEN",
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
                    spo2 == null -> "No reading yet"
                    spo2 >= 95 -> "Baseline normal"
                    else -> "Below baseline"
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
                text = "STRESS",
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
                    score == null -> "No reading yet"
                    score <= 30 -> "Relaxed state"
                    score <= 60 -> "Moderate load"
                    else -> "High strain"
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
    fallbackDistanceKm: Float?,
    fallbackKcal: Int?,
    onViewAll: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Latest Workout",
                fontFamily = HeadlineFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = CmfOnSurface
            )
            Row(
                modifier = Modifier.clickable(onClick = onViewAll),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "View all",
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

        val title = workout?.type?.ifBlank { null } ?: if (fallbackDistanceKm != null) "Today's Activity" else "No workout yet"
        val timeLabel = workout?.startTime?.atZone(ZoneId.systemDefault())
            ?.format(DateTimeFormatter.ofPattern("hh:mm a", Locale.getDefault()))
            ?.uppercase(Locale.getDefault())
            ?: "--"
        val dist = workout?.distanceKm ?: fallbackDistanceKm
        val duration = workout?.let { formatDuration(it.durationMinutes) } ?: "--"
        val kcal = workout?.caloriesKcal ?: fallbackKcal

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(1.dp, CardShape, ambientColor = CardShadow, spotColor = CardShadow)
                .clip(CardShape)
                .background(CmfSurfaceLowest)
                .clickable(onClick = onViewAll)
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = dist?.let { String.format(Locale.US, "%.1f", it) } ?: "--",
                        fontFamily = HeadlineFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = CmfOnSurface
                    )
                    Text(
                        text = " km",
                        fontFamily = InterFontFamily,
                        fontSize = 12.sp,
                        color = CmfOnSurfaceVariant
                    )
                    Dot()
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
                .background(Color(0xFFF3F3F6))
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
                text = "DAILY MILESTONE",
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp,
                letterSpacing = 0.6.sp,
                color = CmfOnSurfaceVariant
            )
            Text(
                text = if (remainingKcal > 0) {
                    "Only $remainingKcal kcal left to close all three rings today!"
                } else {
                    "All three rings are closed. Outstanding work today!"
                },
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                color = CmfOnSurface
            )
        }
    }
}

private fun formatSynced(instant: Instant?): String {
    if (instant == null) return "Not synced"
    val mins = Duration.between(instant, Instant.now()).toMinutes()
    return when {
        mins < 1 -> "Synced just now"
        mins < 60 -> "Synced ${mins}m ago"
        else -> "Synced ${mins / 60}h ago"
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
                    text = "WORKOUT IN PROGRESS",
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
                text = "Tap to view live session details",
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

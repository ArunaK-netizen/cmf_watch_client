package com.cmfwatch.companion.ui.activity

import android.widget.Toast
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
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DirectionsBike
import androidx.compose.material.icons.outlined.DirectionsRun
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.domain.algorithms.FitnessLoadOverview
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
import com.cmfwatch.companion.ui.components.CmfPopupDialog
import com.cmfwatch.companion.ui.components.CmfPulseDot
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
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val goalStore = remember { UserGoalStore(context) }
    val goalVersion by UserGoalStore.version.collectAsState()
    var goals by remember(goalVersion) { mutableStateOf(goalStore.getGoals()) }
    var showGoalDialog by remember { mutableStateOf(false) }
    var showSportPicker by remember { mutableStateOf(false) }
    var selectedSport by remember { mutableStateOf(CmfSport.OUTDOOR_WALK) }
    val scope = rememberCoroutineScope()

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
    val avgPace = averagePace(effectiveWorkouts)
    val latest = allWorkouts.maxByOrNull { it.startTime } ?: workouts.maxByOrNull { it.startTime }
    val dayBars = remember(effectiveWorkouts) { weeklyBars(effectiveWorkouts) }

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
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column {
                            Text(
                                text = "FITNESS & TRAINING",
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                letterSpacing = 0.66.sp,
                                color = CmfOnSurfaceVariant
                            )
                            Text(
                                text = "Workouts",
                                fontFamily = HeadlineFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 28.sp,
                                letterSpacing = (-0.56).sp,
                                color = CmfOnSurface
                            )
                        }
                    }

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
                                    val msg = if (ok) "Started ${selectedSport.displayName} on watch"
                                    else "Connect your watch to start ${selectedSport.displayName}"
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            },
                            onSyncNow = onSyncNow
                        )
                    }
                }
            }

            item {
                DailyStepsCard(
                    steps = summary.todaySteps,
                    stepGoal = goals.stepGoal,
                    distanceKm = summary.todayDistanceKm,
                    caloriesKcal = summary.todayCaloriesKcal,
                    onEditGoals = { showGoalDialog = true }
                )
            }

            item {
                ActiveScoreAndLoadCard(
                    overview = summary.fitnessOverview,
                    compact = false
                )
            }

            item {
                WeeklyVolumeCard(
                    weeklyKm = weeklyKm,
                    weeklyGoal = weeklyGoal,
                    goalPct = goalPct,
                    bars = dayBars,
                    avgPace = avgPace,
                    activeMinutes = activeMinutes,
                    sessions = effectiveWorkouts.size,
                    energy = energy
                )
            }

            item {
                val latestHr = remember(latest, summary.hrSamplesAll) {
                    latest?.let { WorkoutAnalytics.resolveHr(it, summary.hrSamplesAll) }
                }
                LatestSessionCard(
                    workout = latest,
                    avgHr = latestHr?.avgHr,
                    maxHr = latestHr?.maxHr,
                    onOpenDetail = latest?.let { w -> { onWorkoutClick(w) } },
                    onShare = {
                        if (latest != null) {
                            ReportPdfExporter.shareWorkoutPdf(context, latest, summary)
                        } else {
                            Toast.makeText(context, "No workout recorded yet", Toast.LENGTH_SHORT).show()
                        }
                    }
                )
            }

            item {
                WorkoutHistorySection(
                    workouts = summary.workoutsAll.sortedByDescending { it.startTime },
                    hrSamples = summary.hrSamplesAll,
                    onWorkoutClick = onWorkoutClick
                )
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
        title = "Choose workout",
        subtitle = "GPS sports use your phone location automatically",
        icon = Icons.Outlined.DirectionsRun,
        onDismissRequest = onDismiss,
        footer = {
            CmfDialogActions(
                confirmText = "Done",
                onConfirm = onDismiss
            )
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search sports", fontSize = 13.sp) },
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
    onEditGoals: () -> Unit
) {
    val nf = remember { NumberFormat.getIntegerInstance() }
    val safeGoal = stepGoal.coerceAtLeast(1)
    val progress = ((steps ?: 0).toFloat() / safeGoal.toFloat()).coerceIn(0f, 1f)
    val pct = if (steps != null) ((steps.toFloat() / safeGoal.toFloat()) * 100f).roundToInt() else null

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
            Text(
                text = distanceKm?.let { "${String.format(Locale.US, "%.2f", it)} km walked" } ?: "Distance --",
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
                        text = if (weeklyKm > 0f) String.format(Locale.US, "%.1f", weeklyKm) else "--",
                        fontFamily = HeadlineFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 48.sp,
                        letterSpacing = (-1.4).sp,
                        color = CmfOnSurface
                    )
                    Text(
                        text = " km",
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
                    text = "GOAL (${weeklyGoal.roundToInt()} km)",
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
            StatChip(modifier = Modifier.weight(1f), label = "Avg Pace", value = avgPace, note = if (sessions > 0) "from $sessions sessions" else "No sessions", noteColor = CmfTertiary)
            StatChip(modifier = Modifier.weight(1f), label = "Active Time", value = formatHours(activeMinutes), note = "$sessions sessions")
            StatChip(modifier = Modifier.weight(1f), label = "Energy", value = if (energy > 0) String.format(Locale.US, "%,d", energy) else "--", note = "kcal burned")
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
    onClick: (() -> Unit)? = null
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
                    text = if (compact) "Readiness & Strain" else "7-Day Vitality & Load",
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
                        text = "${overview.loadStatusLabel} load",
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
                text = "Record a workout with heart rate or sync watch Vitality to track your 7-day Active Score, Training Load, and Recovery.",
                fontFamily = InterFontFamily,
                fontSize = 13.sp,
                color = CmfOnSurfaceVariant
            )
            return@Column
        }

        val scoreFraction = (overview.sevenDayActiveScore / overview.activeScoreGoal.toFloat()).coerceIn(0f, 1f)
        val recoveryLabel = when (val rec = overview.remainingRecoveryHours) {
            null -> "--"
            in 0.0..0.49 -> "Ready"
            else -> String.format(Locale.US, "%.1fh", rec)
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
                        text = "ACTIVE SCORE (7D)",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp,
                        letterSpacing = 0.5.sp,
                        color = CmfOnSurfaceVariant
                    )
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = overview.sevenDayActiveScore.toString(),
                            fontFamily = HeadlineFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 26.sp,
                            color = if (overview.sevenDayActiveScore >= overview.activeScoreGoal) CmfPrimary else CmfOnSurface
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "/ ${overview.activeScoreGoal}",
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
                        text = "+${overview.todayActiveScore} today",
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
                        text = "TRAINING LOAD (7D)",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp,
                        letterSpacing = 0.5.sp,
                        color = CmfOnSurfaceVariant
                    )
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = overview.sevenDayTrainingLoad.toString(),
                            fontFamily = HeadlineFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 26.sp,
                            color = CmfOnSurface
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "+${overview.todayTrainingLoad} today",
                            fontFamily = InterFontFamily,
                            fontSize = 11.sp,
                            color = CmfSecondary,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                    MiniLoadBars(series = overview.dailySeries, barHeightDp = 20)
                    Text(
                        text = "Recovery: $recoveryLabel",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                        color = CmfOnSurfaceVariant
                    )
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
                        text = "+${overview.todayActiveScore} today",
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
                    label = "Low",
                    value = "+${overview.lowPoints}",
                    note = "${overview.lowMinutes} min"
                )
                StatChip(
                    modifier = Modifier.weight(1f),
                    label = "Moderate",
                    value = "+${overview.moderatePoints}",
                    note = "${overview.moderateMinutes} min"
                )
                StatChip(
                    modifier = Modifier.weight(1f),
                    label = "High",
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
                    label = "7-Day Load",
                    value = overview.sevenDayTrainingLoad.toString(),
                    note = overview.weeklyBaselineLoad?.let { "Avg $it / wk" } ?: "Last 7 days"
                )
                StatChip(
                    modifier = Modifier.weight(1f),
                    label = "Today Load",
                    value = overview.todayTrainingLoad.toString(),
                    note = "${overview.dailySeries.last().workoutCount} session${if (overview.dailySeries.last().workoutCount == 1) "" else "s"}"
                )
                StatChip(
                    modifier = Modifier.weight(1f),
                    label = "Recovery",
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
                    text = "DAILY TRAINING LOAD",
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cmfCard()
            .then(if (workout != null && onOpenDetail != null) Modifier.clickable(onClick = onOpenDetail) else Modifier)
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.History, null, tint = CmfPrimary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "LATEST SESSION",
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
                Text(
                    text = workout?.let { formatSessionWhen(it) } ?: "Start a workout on your CMF Watch",
                    fontFamily = InterFontFamily,
                    fontSize = 13.sp,
                    color = CmfOnSurfaceVariant
                )
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(CmfSurfaceContainer)
                    .clickable(onClick = onShare),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.Share, contentDescription = "Share", tint = CmfOnSurface, modifier = Modifier.size(20.dp))
            }
        }

        if (workout == null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(InnerShape)
                    .background(CmfSurfaceLow)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.FitnessCenter,
                    contentDescription = null,
                    tint = CmfPrimary.copy(alpha = 0.5f),
                    modifier = Modifier.size(36.dp)
                )
                Text(
                    text = "No Workouts Recorded",
                    fontFamily = HeadlineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = CmfOnSurface
                )
                Text(
                    text = "Start a workout on your CMF Watch (Running, Cycling, Walk, HIIT) to view pace, heart rate, and training load analytics.",
                    fontFamily = InterFontFamily,
                    fontSize = 12.sp,
                    color = CmfOnSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        } else {
            val sport = remember(workout.sportCode, workout.type) {
                if (workout.sportCode >= 0) CmfSport.fromId(workout.sportCode)
                else CmfSport.fromName(workout.type)
            }
            val showDistance = if (sport != CmfSport.UNKNOWN) sport.tracksDistance else workout.distanceKm >= 0.05f
            val km = String.format(Locale.US, "%.2f", workout.distanceKm)
            val pace = formatPace(workout)
            val zone = avgHr?.let { hrZone(it) }
            val durationText = formatDurationDisplay(workout)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(InnerShape)
                    .background(CmfSurfaceLow)
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.CheckCircle, null, tint = CmfTertiary, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (showDistance) "$km KM VERIFIED SESSION" else "${workout.type.uppercase(Locale.getDefault())} SESSION",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        letterSpacing = 0.4.sp,
                        color = CmfOnSurface
                    )
                }
                Text(
                    text = "${workout.caloriesKcal} kcal",
                    fontFamily = HeadlineFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = CmfPrimary
                )
            }

            if (showDistance) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricCell(modifier = Modifier.weight(1f), label = "Total Distance", value = km, unit = "km")
                    MetricCell(modifier = Modifier.weight(1f), label = "Avg Pace", value = pace, unit = if (pace != "--") "/km" else "")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricCell(
                        modifier = Modifier.weight(1f),
                        label = "Avg Heart Rate",
                        value = avgHr?.toString() ?: "--",
                        unit = "bpm",
                        valueColor = CmfError,
                        badge = zone
                    )
                    MetricCell(
                        modifier = Modifier.weight(1f),
                        label = "Duration",
                        value = durationText.first,
                        unit = durationText.second
                    )
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricCell(
                        modifier = Modifier.weight(1f),
                        label = "Duration",
                        value = durationText.first,
                        unit = durationText.second
                    )
                    MetricCell(
                        modifier = Modifier.weight(1f),
                        label = "Calories",
                        value = workout.caloriesKcal.toString(),
                        unit = "kcal",
                        valueColor = CmfPrimary
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricCell(
                        modifier = Modifier.weight(1f),
                        label = "Avg Heart Rate",
                        value = avgHr?.toString() ?: "--",
                        unit = "bpm",
                        valueColor = CmfError,
                        badge = zone
                    )
                    MetricCell(
                        modifier = Modifier.weight(1f),
                        label = "Max Heart Rate",
                        value = maxHr?.toString() ?: "--",
                        unit = "bpm",
                        valueColor = CmfError
                    )
                }
            }

            if (showDistance && workout.distanceKm >= 1.0f && pace != "--") {
                val kmCount = workout.distanceKm.toInt().coerceIn(1, 6)
                val even = formatPaceClock(workout)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(
                            text = "ESTIMATED PACE SPLITS",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            letterSpacing = 0.66.sp,
                            color = CmfOnSurfaceVariant
                        )
                        Text(
                            text = "Avg Pace $even/km",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            color = CmfPrimary
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeat(kmCount) { i ->
                            val highlight = i == (kmCount / 2).coerceAtLeast(0)
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (highlight) CmfPrimaryFixed.copy(alpha = 0.40f) else CmfSurfaceLow.copy(alpha = 0.50f))
                                    .padding(vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "km ${i + 1}",
                                    fontFamily = InterFontFamily,
                                    fontSize = 10.sp,
                                    color = if (highlight) CmfPrimary else CmfOnSurfaceVariant
                                )
                                Text(
                                    text = even,
                                    fontFamily = InterFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = if (highlight) CmfPrimary else CmfOnSurface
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
    var stepInput by remember { mutableStateOf(currentGoals.stepGoal.toString()) }
    var calInput by remember { mutableStateOf(currentGoals.caloriesGoal.toString()) }
    var exerciseInput by remember { mutableStateOf(currentGoals.exerciseMinutesGoal.toString()) }
    var standInput by remember { mutableStateOf(currentGoals.standHoursGoal.toString()) }
    var distInput by remember { mutableStateOf(currentGoals.distanceGoalKm.toString()) }
    var weeklyInput by remember { mutableStateOf(currentGoals.weeklyDistanceGoalKm.toString()) }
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
        title = "Training goals",
        subtitle = "Daily targets shown in your Activity Rings & watch",
        icon = Icons.Outlined.EmojiEvents,
        onDismissRequest = onDismiss,
        footer = {
            CmfDialogActions(
                confirmText = "Save goals",
                onConfirm = {
                    val sleepMin = sleepHoursInput.toFloatOrNull()
                        ?.let { kotlin.math.round(it * 60f).toInt().coerceIn(240, 1440) }
                        ?: currentGoals.sleepGoalMinutes
                    onSave(
                        currentGoals.copy(
                            stepGoal = (stepInput.toIntOrNull() ?: currentGoals.stepGoal).coerceAtLeast(500),
                            caloriesGoal = (calInput.toIntOrNull() ?: currentGoals.caloriesGoal).coerceAtLeast(50),
                            exerciseMinutesGoal = (exerciseInput.toIntOrNull() ?: currentGoals.exerciseMinutesGoal).coerceIn(5, 360),
                            standHoursGoal = (standInput.toIntOrNull() ?: currentGoals.standHoursGoal).coerceIn(1, 24),
                            distanceGoalKm = (distInput.toFloatOrNull() ?: currentGoals.distanceGoalKm).coerceAtLeast(0.5f),
                            weeklyDistanceGoalKm = (weeklyInput.toFloatOrNull() ?: currentGoals.weeklyDistanceGoalKm).coerceAtLeast(1f),
                            sleepGoalMinutes = sleepMin
                        )
                    )
                },
                dismissText = "Cancel",
                onDismiss = onDismiss
            )
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = stepInput,
                    onValueChange = { stepInput = it },
                    label = { Text("Daily steps", fontSize = 12.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = calInput,
                    onValueChange = { calInput = it },
                    label = { Text("Calories (kcal)", fontSize = 12.sp) },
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
                    label = { Text("Exercise (min)", fontSize = 12.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = standInput,
                    onValueChange = { standInput = it },
                    label = { Text("Stand (hrs)", fontSize = 12.sp) },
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
                    label = { Text("Daily (km)", fontSize = 12.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = fieldColors,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = weeklyInput,
                    onValueChange = { weeklyInput = it },
                    label = { Text("Weekly (km)", fontSize = 12.sp) },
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
                label = { Text("Sleep goal (hours)", fontSize = 12.sp) },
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

private fun weeklyBars(workouts: List<SavedWorkout>): List<DayBar> {
    val zone = ZoneId.systemDefault()
    val km = FloatArray(7)
    workouts.forEach {
        val idx = it.startTime.atZone(zone).dayOfWeek.value - 1
        km[idx] += it.distanceKm
    }
    var max = 0.1f
    km.forEach { if (it > max) max = it }
    val today = LocalDate.now().dayOfWeek.value - 1
    val peakIdx = km.indices.maxByOrNull { km[it] }
    val labels = listOf("M", "T", "W", "T", "F", "S", "S")
    return labels.mapIndexed { i, label ->
        val value = km[i]
        val isPeak = peakIdx == i && value > 0f
        DayBar(
            label = label,
            heightFrac = if (value <= 0f) 0.08f else (value / max).coerceIn(0.12f, 1f),
            color = when {
                isPeak -> CmfPrimaryContainer
                i == today && value > 0f -> CmfSecondaryContainer.copy(alpha = 0.80f)
                value > 0f -> CmfSurfaceHigh
                else -> CmfSurfaceContainer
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
    if (paceMin > 30.0 || paceMin.isInfinite() || paceMin.isNaN()) return "--"
    val m = paceMin.toInt()
    val s = ((paceMin - m) * 60).roundToInt().coerceIn(0, 59)
    return "${m}'${s.toString().padStart(2, '0')}\""
}

internal fun formatPace(workout: SavedWorkout): String {
    if (workout.distanceKm < 0.1f) return "--"
    val durationMin = if (workout.durationSeconds > 0) workout.durationSeconds / 60.0f else workout.durationMinutes.toFloat()
    if (durationMin <= 0f) return "--"
    val paceMin = durationMin / workout.distanceKm
    if (paceMin > 30.0f || paceMin.isInfinite() || paceMin.isNaN()) return "--"
    val m = paceMin.toInt()
    val s = ((paceMin - m) * 60).roundToInt().coerceIn(0, 59)
    return "${m}'${s.toString().padStart(2, '0')}\""
}

private fun formatPaceClock(workout: SavedWorkout): String {
    if (workout.distanceKm < 0.1f) return "--"
    val durationMin = if (workout.durationSeconds > 0) workout.durationSeconds / 60.0f else workout.durationMinutes.toFloat()
    if (durationMin <= 0f) return "--"
    val paceMin = durationMin / workout.distanceKm
    if (paceMin > 30.0f || paceMin.isInfinite() || paceMin.isNaN()) return "--"
    val m = paceMin.toInt()
    val s = ((paceMin - m) * 60).roundToInt().coerceIn(0, 59)
    return "%d:%02d".format(m, s)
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
    modifier: Modifier = Modifier
) {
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
                workouts.forEach { session ->
                    WorkoutHistoryRow(session, hrSamples, onClick = { onWorkoutClick(session) })
                }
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
                    text = formatSessionWhen(session),
                    fontFamily = InterFontFamily,
                    fontSize = 11.sp,
                    color = CmfOnSurfaceVariant
                )
            }
        }

        Column(horizontalAlignment = Alignment.End) {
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
                        text = " · ${String.format(Locale.US, "%.2f", session.distanceKm)} km",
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
                        text = "· $pace/km",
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
        "run" in lower -> Icons.Outlined.DirectionsRun
        "bike" in lower || "cycl" in lower -> Icons.Outlined.DirectionsBike
        "swim" in lower -> Icons.Outlined.Pool
        else -> Icons.Outlined.FitnessCenter
    }
}

private fun formatHours(minutes: Int): String {
    if (minutes <= 0) return "--"
    return "${minutes / 60}h ${minutes % 60}m"
}

private fun formatSessionWhen(workout: SavedWorkout): String {
    val zone = ZoneId.systemDefault()
    val date = workout.startTime.atZone(zone).toLocalDate()
    val time = workout.startTime.atZone(zone).format(DateTimeFormatter.ofPattern("HH:mm"))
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
                        label = "Burned",
                        value = kcal.toString(),
                        unit = "kcal",
                        valueColor = CmfPrimary
                    )
                }
                if ((distanceMeters ?: 0) > 0) {
                    val distVal = if (distanceMeters!! >= 1000) {
                        String.format(Locale.US, "%.2f", distanceMeters / 1000f)
                    } else distanceMeters.toString()
                    val distUnit = if (distanceMeters >= 1000) "km" else "m"
                    MetricCell(
                        modifier = Modifier.weight(1f),
                        label = "Distance",
                        value = distVal,
                        unit = distUnit
                    )
                } else if ((steps ?: 0) > 0) {
                    MetricCell(
                        modifier = Modifier.weight(1f),
                        label = "Steps",
                        value = steps.toString(),
                        unit = ""
                    )
                }
            }
        }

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
                        color = if (isSelected) Color.White else CmfOnSurface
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

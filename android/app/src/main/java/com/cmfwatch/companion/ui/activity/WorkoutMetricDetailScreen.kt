package com.cmfwatch.companion.ui.activity

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsWalk
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Straighten
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import com.cmfwatch.companion.features.AppUnits
import com.cmfwatch.companion.features.WatchSettingsStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.domain.models.DashboardSummary
import com.cmfwatch.companion.domain.models.StepInterval
import com.cmfwatch.companion.features.AppTimeFormat
import com.cmfwatch.companion.storage.SavedWorkout
import com.cmfwatch.companion.storage.UserGoalStore
import com.cmfwatch.companion.ui.components.CmfDetailScaffold
import com.cmfwatch.companion.ui.components.CmfSegmented
import com.cmfwatch.companion.ui.components.cmfCard
import com.cmfwatch.companion.ui.vitals.RangeBars
import com.cmfwatch.companion.ui.theme.CmfBackground
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfOutlineVariant
import com.cmfwatch.companion.ui.theme.CmfPrimary
import com.cmfwatch.companion.ui.theme.CmfPrimaryContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceContainer
import com.cmfwatch.companion.ui.theme.CmfSurfaceLow
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.max

enum class WorkoutMetricPage(val title: String) {
    ACTIVITY("Steps"), DISTANCE("Distance"), FITNESS("Active Score & Training Load"), VOLUME("Training Volume"), HISTORY("Workout History")
}

private enum class TrendPeriod { DAY, WEEK, MONTH }
private data class TrendWindow(val start: LocalDate, val end: LocalDate, val title: String, val offset: Int)

@Composable
fun WorkoutMetricDetailScreen(
    page: WorkoutMetricPage,
    summary: DashboardSummary,
    backLabel: String,
    onBack: () -> Unit,
    onWorkoutClick: (SavedWorkout) -> Unit
) {
    val zone = remember { ZoneId.systemDefault() }
    val today = LocalDate.now(zone)
    val context = LocalContext.current
    val is24h = remember(context) { AppTimeFormat.is24Hour(context) }
    val distMetric = WatchSettingsStore.getInstance(context).settings.collectAsState().value.effectiveDistanceMetric()
    val goals = remember(context) { UserGoalStore(context).getGoals() }
    var period by rememberSaveable(page) { mutableStateOf(TrendPeriod.DAY) }
    var offset by rememberSaveable(page, period) { mutableIntStateOf(0) }
    var selectedBucket by remember(period, offset) { mutableStateOf<Int?>(null) }
    val window = remember(period, offset, today) { trendWindow(period, offset, today) }
    val windowStart = remember(window, zone) { window.start.atStartOfDay(zone).toInstant() }
    val windowEnd = remember(window, zone) { window.end.atStartOfDay(zone).toInstant() }
    val workouts = remember(summary.workoutsAll, windowStart, windowEnd) {
        summary.workoutsAll.filter { !it.startTime.isBefore(windowStart) && it.startTime.isBefore(windowEnd) }.sortedByDescending { it.startTime }
    }
    val steps = remember(summary.stepIntervalsAll, windowStart, windowEnd) {
        summary.stepIntervalsAll.filter { !it.timestamp.isBefore(windowStart) && it.timestamp.isBefore(windowEnd) }
    }
    val workoutDistances = remember(workouts) { workouts.associateWith { it.distanceKm } }
    val rangeDates = remember(period, window) { rangeDates(period, window) }
    val watchVitalityByDate = remember(summary.watchVitalityDays, window) {
        summary.watchVitalityDays
            .filter { !it.date.isBefore(window.start) && it.date.isBefore(window.end) }
            .associateBy { it.date }
    }
    val watchLoadsByDate = remember(workouts) {
        workouts.filter { it.watchTrainingLoad != null }
            .groupBy { it.startTime.atZone(zone).toLocalDate() }
    }

    CmfDetailScaffold(title = page.title, eyebrow = backLabel, backLabel = backLabel, onBack = onBack) {
        item {
            CmfSegmented(
                options = TrendPeriod.entries,
                selected = period,
                label = { when (it) { TrendPeriod.DAY -> "Day"; TrendPeriod.WEEK -> "Week"; TrendPeriod.MONTH -> "Month" } },
                onSelect = { period = it; offset = 0 }
            )
        }
        when (page) {
            WorkoutMetricPage.ACTIVITY -> {
                val bins = stepBins(steps, period, window, zone)
                val focusedSteps = selectedBucket?.let { selected ->
                    steps.filter { stepBucketIndex(it, period, window, zone) == selected }
                } ?: steps
                val totalSteps = when {
                    focusedSteps.isNotEmpty() -> focusedSteps.sumOf { it.steps }
                    selectedBucket != null -> null
                    period == TrendPeriod.DAY && offset == 0 -> summary.todaySteps
                    else -> null
                }
                val distanceKm = when {
                    focusedSteps.isNotEmpty() -> focusedSteps.sumOf { it.distanceMeters.toDouble() } / 1000.0
                    selectedBucket != null -> null
                    period == TrendPeriod.DAY && offset == 0 -> summary.todayDistanceKm?.toDouble()
                    else -> null
                }
                val calories = when {
                    focusedSteps.isNotEmpty() -> focusedSteps.sumOf { it.caloriesKcal.toDouble() }.toInt()
                    selectedBucket != null -> null
                    period == TrendPeriod.DAY && offset == 0 -> summary.todayCaloriesKcal
                    else -> null
                }
                item {
                    Column(Modifier.fillMaxWidth().cmfCard().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        WorkoutPeriodNavigation(window.title, offset, onEarlier = { offset-- }, onLater = { offset++ })
                        SectionLabel("STEPS", Icons.AutoMirrored.Outlined.DirectionsWalk)
                        Text(totalSteps?.chunkedByThousands() ?: "--", fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 34.sp, color = CmfOnSurface)
                        Text(
                            when {
                                selectedBucket != null -> "${focusedSteps.size} watch interval${if (focusedSteps.size == 1) "" else "s"} · selected"
                                period == TrendPeriod.DAY && totalSteps != null -> "${(totalSteps * 100 / goals.stepGoal.coerceAtLeast(1)).coerceAtMost(999)}% of daily goal"
                                totalSteps != null -> "Watch-reported steps in this period"
                                else -> "No watch step readings in this period"
                            },
                            fontFamily = InterFontFamily,
                            fontSize = 12.sp,
                            color = CmfOnSurfaceVariant
                        )
                        WorkoutRangeChart(
                            values = bins,
                            labels = chartLabels(period, window, is24h, hourly = true),
                            color = CmfPrimaryContainer,
                            selected = selectedBucket,
                            onSelect = { i -> selectedBucket = if (selectedBucket == i || bins.getOrNull(i) == null) null else i }
                        )
                    }
                }
                item {
                    StatSummaryCard(if (period == TrendPeriod.DAY) "Daily movement" else "Period totals", listOf(
                        "Distance" to (distanceKm?.let { AppUnits.formatDistance(it.toFloat(), distMetric) } ?: "--"),
                        "Calories" to (calories?.let { "$it kcal" } ?: "--")
                    ))
                }
            }
            WorkoutMetricPage.DISTANCE -> {
                val bins = distanceBins(steps, period, window, zone)
                val focusedSteps = selectedBucket?.let { selected ->
                    steps.filter { stepBucketIndex(it, period, window, zone) == selected }
                } ?: steps
                val distanceMeters = when {
                    focusedSteps.isNotEmpty() -> focusedSteps.sumOf { it.distanceMeters.toDouble() }
                    selectedBucket != null -> null
                    period == TrendPeriod.DAY && offset == 0 -> summary.todayDistanceKm?.times(1000.0)
                    else -> null
                }
                val stepsCount = if (selectedBucket == null) {
                    focusedSteps.takeIf { it.isNotEmpty() }?.sumOf { it.steps }
                        ?: if (period == TrendPeriod.DAY && offset == 0) summary.todaySteps else null
                } else {
                    focusedSteps.takeIf { it.isNotEmpty() }?.sumOf { it.steps }
                }
                val calories = focusedSteps.takeIf { it.isNotEmpty() }?.sumOf { it.caloriesKcal.toDouble() }?.toInt()
                    ?: if (selectedBucket == null && period == TrendPeriod.DAY && offset == 0) summary.todayCaloriesKcal else null
                item {
                    Column(Modifier.fillMaxWidth().cmfCard().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        WorkoutPeriodNavigation(window.title, offset, onEarlier = { offset-- }, onLater = { offset++ })
                        SectionLabel("DISTANCE · WATCH INTERVALS", Icons.Outlined.GpsFixed)
                        Text(
                            distanceMeters?.takeIf { it > 0.0 }?.let { AppUnits.formatDistance((it / 1000.0).toFloat(), distMetric) } ?: "--",
                            fontFamily = HeadlineFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 34.sp,
                            color = CmfOnSurface
                        )
                        Text(
                            if (selectedBucket != null) "Selected interval · distance recorded by watch"
                            else "Distance recorded in watch activity intervals",
                            fontFamily = InterFontFamily,
                            fontSize = 12.sp,
                            color = CmfOnSurfaceVariant
                        )
                        WorkoutRangeChart(
                            values = bins,
                            labels = chartLabels(period, window, is24h, hourly = true),
                            color = CmfPrimaryContainer,
                            selected = selectedBucket,
                            onSelect = { i -> selectedBucket = if (selectedBucket == i || bins.getOrNull(i) == null) null else i }
                        )
                        Text("Chart values are metres.", fontFamily = InterFontFamily, fontSize = 11.sp, color = CmfOnSurfaceVariant)
                    }
                }
                item {
                    StatSummaryCard(if (period == TrendPeriod.DAY) "Daily movement" else "Period totals", listOf(
                        "Steps" to (stepsCount?.chunkedByThousands() ?: "--"),
                        "Calories" to (calories?.let { "$it kcal" } ?: "--")
                    ))
                }
            }
            WorkoutMetricPage.FITNESS -> {
                val scores = rangeDates.map { watchVitalityByDate[it]?.totalScore }
                val loads = rangeDates.map { date ->
                    watchLoadsByDate[date]?.takeIf { it.isNotEmpty() }?.sumOf { it.watchTrainingLoad ?: 0 }
                }
                val selectedScore = selectedBucket?.let { scores.getOrNull(it) }
                val selectedLoad = selectedBucket?.let { loads.getOrNull(it) }
                val activeScore = if (selectedBucket != null) selectedScore else scores.filterNotNull().takeIf { it.isNotEmpty() }?.sum()
                val trainingLoad = if (selectedBucket != null) selectedLoad else loads.filterNotNull().takeIf { it.isNotEmpty() }?.sum()
                item {
                    Column(Modifier.fillMaxWidth().cmfCard().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        WorkoutPeriodNavigation(window.title, offset, onEarlier = { offset-- }, onLater = { offset++ })
                        SectionLabel("ACTIVE SCORE", Icons.Outlined.FitnessCenter)
                        Text(activeScore?.toString() ?: "--", fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 30.sp, color = CmfOnSurface)
                        Text("Directly reported by watch Vitality", fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
                        WorkoutRangeChart(
                            values = scores,
                            labels = chartLabels(period, window, is24h),
                            color = CmfPrimaryContainer,
                            selected = selectedBucket,
                            onSelect = { i -> selectedBucket = if (selectedBucket == i || scores.getOrNull(i) == null) null else i }
                        )
                    }
                }
                item {
                    Column(Modifier.fillMaxWidth().cmfCard().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        SectionLabel("TRAINING LOAD", Icons.Outlined.FitnessCenter)
                        Text(trainingLoad?.toString() ?: "--", fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 30.sp, color = CmfOnSurface)
                        Text("Directly reported by workout summaries", fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
                        WorkoutRangeChart(
                            values = loads,
                            labels = chartLabels(period, window, is24h),
                            color = CmfPrimaryContainer,
                            selected = selectedBucket,
                            onSelect = { i -> selectedBucket = if (selectedBucket == i || loads.getOrNull(i) == null) null else i }
                        )
                    }
                }
                if (period == TrendPeriod.MONTH) item {
                    Text("Only values present in watch Vitality and workout summaries are shown.", fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
                }
            }
            WorkoutMetricPage.VOLUME -> {
                val distance = workoutDistances.values.filter { it > 0f }.sumOf { it.toDouble() }
                val duration = workouts.sumOf { (if (it.durationSeconds > 0) it.durationSeconds else it.durationMinutes * 60).toLong() }
                val values = volumeBins(workouts, workoutDistances, period, window, zone)
                item {
                    Column(Modifier.fillMaxWidth().cmfCard().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        WorkoutPeriodNavigation(window.title, offset, onEarlier = { offset-- }, onLater = { offset++ })
                        SectionLabel("DISTANCE", Icons.Outlined.Straighten)
                        Text(if (distance > 0.0) AppUnits.formatDistance(distance.toFloat(), distMetric) else "--", fontFamily = HeadlineFontFamily, fontWeight = FontWeight.Bold, fontSize = 34.sp, color = CmfOnSurface)
                        Text("${workouts.size} workouts  ·  ${duration / 60} active min", fontFamily = InterFontFamily, fontSize = 12.sp, color = CmfOnSurfaceVariant)
                        WorkoutRangeChart(
                            values = values,
                            labels = chartLabels(period, window, is24h),
                            color = CmfPrimaryContainer,
                            selected = selectedBucket,
                            onSelect = { i -> selectedBucket = if (selectedBucket == i || values.getOrNull(i) == null) null else i }
                        )
                        Text("Daily distance in metres.", fontFamily = InterFontFamily, fontSize = 11.sp, color = CmfOnSurfaceVariant)
                    }
                }
            }
            WorkoutMetricPage.HISTORY -> {
                val sessionCounts = sessionBins(workouts, period, window, zone)
                val distance = workoutDistances.values.filter { it > 0f }.sumOf { it.toDouble() }
                val durationMinutes = workouts.sumOf { (if (it.durationSeconds > 0) it.durationSeconds else it.durationMinutes * 60) } / 60
                item {
                    Column(Modifier.fillMaxWidth().cmfCard().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        WorkoutPeriodNavigation(window.title, offset, onEarlier = { offset-- }, onLater = { offset++ })
                        SectionLabel("WORKOUT HISTORY", Icons.Outlined.History)
                        Text(
                            "${workouts.size}",
                            fontFamily = HeadlineFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 40.sp,
                            color = CmfOnSurface
                        )
                        Text(
                            "session${if (workouts.size == 1) "" else "s"} in this period",
                            fontFamily = InterFontFamily,
                            fontSize = 12.sp,
                            color = CmfOnSurfaceVariant
                        )
                        WorkoutRangeChart(
                            values = sessionCounts,
                            labels = chartLabels(period, window, is24h),
                            color = CmfPrimaryContainer,
                            selected = selectedBucket,
                            onSelect = { i -> selectedBucket = if (selectedBucket == i || sessionCounts.getOrNull(i) == null) null else i }
                        )
                    }
                }
                item {
                    StatSummaryCard("Period totals", listOf(
                        "Active time" to "$durationMinutes min",
                        "Distance" to if (distance > 0.0) AppUnits.formatDistance(distance.toFloat(), distMetric) else "--",
                        "Calories" to (workouts.sumOf { it.caloriesKcal }.takeIf { it > 0 }?.let { "$it kcal" } ?: "--"),
                        "Peak heart rate" to (workouts.mapNotNull { it.maxHr.takeIf { hr -> hr > 0 } }.maxOrNull()?.let { "$it bpm" } ?: "--"),
                        "Watch training load" to (workouts.mapNotNull { it.watchTrainingLoad }.takeIf { it.isNotEmpty() }?.sum()?.toString() ?: "--")
                    ))
                }
                val grouped = workouts.groupBy { it.startTime.atZone(zone).toLocalDate() }.toSortedMap(compareByDescending { it })
                grouped.forEach { (date, sessions) ->
                    item(key = "date-$date") {
                        Column(Modifier.fillMaxWidth().cmfCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault())), fontFamily = HeadlineFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = CmfOnSurface)
                            sessions.forEach { workout ->
                                WorkoutHistoryRow(workout = workout, onClick = { onWorkoutClick(workout) })
                            }
                        }
                    }
                }
                if (workouts.isEmpty()) item {
                    Text("No workouts recorded in this period.", fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurfaceVariant, modifier = Modifier.fillMaxWidth().cmfCard().padding(20.dp))
                }
            }
        }
    }
}

@Composable
private fun WorkoutPeriodNavigation(
    title: String,
    offset: Int,
    onEarlier: () -> Unit,
    onLater: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onEarlier, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Outlined.ChevronLeft, contentDescription = "Earlier", tint = CmfOnSurface)
        }
        Text(
            title,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            color = CmfOnSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f)
        )
        IconButton(
            onClick = onLater,
            enabled = offset < 0,
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                Icons.Outlined.ChevronRight,
                contentDescription = "Later",
                tint = if (offset < 0) CmfOnSurface else CmfOutlineVariant
            )
        }
    }
}

private fun trendWindow(period: TrendPeriod, offset: Int, today: LocalDate): TrendWindow = when (period) {
    TrendPeriod.DAY -> {
        val d = today.plusDays(offset.toLong())
        TrendWindow(d, d.plusDays(1), if (offset == 0) "Today" else d.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy")), offset)
    }
    TrendPeriod.WEEK -> {
        val start = today.minusDays(6).plusWeeks(offset.toLong())
        val end = start.plusDays(7)
        TrendWindow(start, end, if (offset == 0) "Last 7 days" else "${start.format(DateTimeFormatter.ofPattern("d MMM"))} – ${end.minusDays(1).format(DateTimeFormatter.ofPattern("d MMM yyyy"))}", offset)
    }
    TrendPeriod.MONTH -> {
        val month = YearMonth.from(today).plusMonths(offset.toLong())
        TrendWindow(month.atDay(1), month.plusMonths(1).atDay(1), month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), offset)
    }
}

@Composable
private fun SectionLabel(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Icon(icon, null, tint = CmfPrimary, modifier = Modifier.size(16.dp))
        Text(text, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = .6.sp, color = CmfOnSurfaceVariant)
    }
}

@Composable
private fun StatSummaryCard(title: String, values: List<Pair<String, String>>) {
    Column(Modifier.fillMaxWidth().cmfCard().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, fontFamily = HeadlineFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = CmfOnSurface)
        values.forEachIndexed { i, pair ->
            if (i > 0) androidx.compose.material3.HorizontalDivider(color = CmfOutlineVariant)
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(pair.first, fontFamily = InterFontFamily, fontSize = 13.sp, color = CmfOnSurfaceVariant)
                Text(pair.second, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = CmfOnSurface)
            }
        }
    }
}

@Composable
private fun WorkoutHistoryRow(workout: SavedWorkout, onClick: () -> Unit) {
    val distMetric = WatchSettingsStore.getInstance(LocalContext.current).settings.collectAsState().value.effectiveDistanceMetric()
    val duration = formatDurationDisplay(workout).let { (value, unit) -> if (unit.isBlank()) value else "$value $unit" }
    val distance = workout.distanceKm.takeIf { it > 0f }?.let { AppUnits.formatDistance(it, distMetric) } ?: "--"
    val directMetrics = buildList {
        add(duration)
        add(distance)
        workout.caloriesKcal.takeIf { it > 0 }?.let { add("$it kcal") }
        workout.avgHr.takeIf { it > 0 }?.let { add("Avg $it bpm") }
        workout.maxHr.takeIf { it > 0 }?.let { add("Max $it bpm") }
        workout.watchTrainingLoad?.let { add("Load $it") }
        workout.watchWarmupMinutes?.let { add("Warmup $it min") }
        if (workout.hasGps) add("GPS")
    }.joinToString("  ·  ")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(CmfSurfaceLow)
            .clickable(onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(workout.type, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = CmfOnSurface)
            Text(AppTimeFormat.formatHm(LocalContext.current, workout.startTime), fontFamily = InterFontFamily, fontSize = 11.sp, color = CmfOnSurfaceVariant)
            Text(directMetrics, fontFamily = InterFontFamily, fontSize = 11.sp, color = CmfOnSurfaceVariant)
        }
        Icon(Icons.Outlined.ChevronRight, contentDescription = "View workout", tint = CmfOnSurfaceVariant, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun chartLabels(
    period: TrendPeriod,
    window: TrendWindow,
    is24h: Boolean,
    hourly: Boolean = false
): List<String?> = when (period) {
    TrendPeriod.DAY -> if (hourly) (0..23).map { hour ->
        if (hour % 6 != 0) null
        else if (is24h) "%02d".format(hour) else when (hour) { 0 -> "12a"; 12 -> "12p"; else -> "${hour % 12}${if (hour < 12) "a" else "p"}" }
    } else listOf("D")
    TrendPeriod.WEEK -> (0..6).map {
        window.start.plusDays(it.toLong()).dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, Locale.getDefault()).take(2)
    }
    TrendPeriod.MONTH -> (1..window.start.lengthOfMonth()).map { if (it == 1 || it % 5 == 0) it.toString() else null }
}

@Composable
private fun WorkoutRangeChart(
    values: List<Int?>,
    labels: List<String?>,
    color: Color,
    selected: Int?,
    onSelect: (Int) -> Unit
) {
    RangeBars(
        buckets = values.map { value -> value?.toFloat()?.let { 0f to it } },
        labels = labels,
        color = color,
        selected = selected,
        floorValue = 0f,
        ceilValue = null,
        onSelect = onSelect
    )
}

private fun rangeDates(period: TrendPeriod, window: TrendWindow): List<LocalDate> = when (period) {
    TrendPeriod.DAY -> listOf(window.start)
    TrendPeriod.WEEK -> (0..6).map { window.start.plusDays(it.toLong()) }
    TrendPeriod.MONTH -> (1..window.start.lengthOfMonth()).map { window.start.withDayOfMonth(it) }
}

private fun stepBucketIndex(step: StepInterval, period: TrendPeriod, window: TrendWindow, zone: ZoneId): Int {
    val dateTime = step.timestamp.atZone(zone)
    val date = dateTime.toLocalDate()
    return when (period) {
        TrendPeriod.DAY -> if (date == window.start) dateTime.hour else -1
        TrendPeriod.WEEK -> java.time.temporal.ChronoUnit.DAYS.between(window.start, date).toInt().takeIf { it in 0..6 } ?: -1
        TrendPeriod.MONTH -> if (date.year == window.start.year && date.month == window.start.month) date.dayOfMonth - 1 else -1
    }
}

private fun stepBins(steps: List<StepInterval>, period: TrendPeriod, window: TrendWindow, zone: ZoneId): List<Int?> {
    val bucketCount = if (period == TrendPeriod.DAY) 24 else rangeDates(period, window).size
    return (0 until bucketCount).map { index ->
        val readings = steps.filter { stepBucketIndex(it, period, window, zone) == index }
        readings.takeIf { it.isNotEmpty() }?.sumOf { it.steps }
    }
}

private fun distanceBins(steps: List<StepInterval>, period: TrendPeriod, window: TrendWindow, zone: ZoneId): List<Int?> {
    val bucketCount = if (period == TrendPeriod.DAY) 24 else rangeDates(period, window).size
    return (0 until bucketCount).map { index ->
        val readings = steps.filter { stepBucketIndex(it, period, window, zone) == index }
        readings.takeIf { list -> list.any { it.distanceMeters > 0f } }
            ?.sumOf { it.distanceMeters.toDouble() }
            ?.toInt()
    }
}

private fun volumeBins(
    workouts: List<SavedWorkout>,
    distances: Map<SavedWorkout, Float>,
    period: TrendPeriod,
    window: TrendWindow,
    zone: ZoneId
): List<Int?> {
    val byDate = workouts.groupBy { it.startTime.atZone(zone).toLocalDate() }
    return rangeDates(period, window).map { date ->
        val dayWorkouts = byDate[date].orEmpty()
        val distanceKm = dayWorkouts.sumOf { distances[it]?.coerceAtLeast(0f)?.toDouble() ?: 0.0 }
        if (dayWorkouts.any { it.distanceKm > 0f }) (distanceKm * 1000).toInt() else null
    }
}

private fun sessionBins(workouts: List<SavedWorkout>, period: TrendPeriod, window: TrendWindow, zone: ZoneId): List<Int?> {
    val byDate = workouts.groupBy { it.startTime.atZone(zone).toLocalDate() }
    return rangeDates(period, window).map { date -> byDate[date]?.size?.takeIf { it > 0 } }
}

private fun Int.chunkedByThousands(): String = String.format(Locale.getDefault(), "%,d", this)


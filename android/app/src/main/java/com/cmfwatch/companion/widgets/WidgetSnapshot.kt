package com.cmfwatch.companion.widgets

import android.content.Context
import android.os.Bundle
import com.cmfwatch.companion.ble.CmfBleManager
import com.cmfwatch.companion.domain.algorithms.SleepAnalytics
import com.cmfwatch.companion.domain.algorithms.StepAggregation
import com.cmfwatch.companion.domain.models.DeviceConnectionState
import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.domain.models.SleepSession
import com.cmfwatch.companion.domain.models.isConnecting
import com.cmfwatch.companion.domain.models.isReady
import com.cmfwatch.companion.storage.HealthSnapshotStore
import com.cmfwatch.companion.storage.LocalTelemetryStore
import com.cmfwatch.companion.storage.UserGoalStore
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.roundToInt

enum class WidgetLayoutMode {
    COMPACT_2X1,
    SQUARE_2X2,
    WIDE_4X2
}

data class SleepStageBreakdown(
    val deepMinutes: Int,
    val coreMinutes: Int,
    val remMinutes: Int,
    val awakeMinutes: Int
) {
    val totalMinutes: Int get() = deepMinutes + coreMinutes + remMinutes + awakeMinutes
}

data class HrBarBucket(
    val avgBpm: Int,
    val normalizedHeight: Float,
    val isHighlighted: Boolean
)

data class WidgetSnapshotData(
    val steps: Int?,
    val stepGoal: Int,
    val batteryLevel: Int?,
    val isCharging: Boolean,
    val connectionState: DeviceConnectionState,
    val isReconnecting: Boolean,
    val latestHeartRate: Int?,
    val minHeartRate: Int?,
    val maxHeartRate: Int?,
    val hrSplineValues: List<Float>,
    val hrBars: List<HrBarBucket>,
    val sleepTotalMinutes: Int?,
    val sleepScore: Int?,
    val sleepStages: SleepStageBreakdown?,
    val latestSpo2: Int?,
    val isWorkoutActive: Boolean,
    val activeWorkoutType: String
)

object WidgetFormatter {

    fun formatSteps(steps: Int?): String =
        NumberFormat.getIntegerInstance(Locale.US).format((steps ?: 0).coerceAtLeast(0))

    fun formatStepGoal(goal: Int): String =
        "/ ${NumberFormat.getIntegerInstance(Locale.US).format(goal.coerceAtLeast(1000))} STEPS"

    /**
     * Maps 0..100% battery into 0..10 rounded capsule pills (matching 21% -> 2 lit pills).
     */
    fun batteryLitSegments(level: Int?): Int {
        if (level == null || level <= 0) return 0
        return (level / 10).coerceIn(1, 10)
    }

    fun connectionLabel(state: DeviceConnectionState, isReconnecting: Boolean): String = when {
        state == DeviceConnectionState.SYNCING -> "SYNCING"
        state.isReady() -> "CONNECTED"
        isReconnecting || state.isConnecting() -> "CONNECTING"
        else -> "OFFLINE"
    }

    fun computeSleepScore(totalMinutes: Int?, goalMinutes: Int): Int? {
        if (totalMinutes == null || totalMinutes <= 0) return null
        val goal = goalMinutes.coerceAtLeast(60)
        return ((totalMinutes / goal.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
    }

    fun formatSleepDuration(totalMinutes: Int?): String {
        if (totalMinutes == null || totalMinutes < 0) return "--h --m"
        val h = totalMinutes / 60
        val m = totalMinutes % 60
        return "${h}h ${m}m"
    }

    fun spo2StatusLabel(spo2: Int?): String = when {
        spo2 == null -> "--"
        spo2 >= 95 -> "NORMAL"
        else -> "LOW"
    }

    fun resolveSizeMode(
        widthDp: Int,
        heightDp: Int,
        supportsWide: Boolean = false,
        supportsCompact: Boolean = false,
        defaultMode: WidgetLayoutMode = WidgetLayoutMode.SQUARE_2X2
    ): WidgetLayoutMode {
        if (widthDp <= 0 || heightDp <= 0) return defaultMode
        val ratio = widthDp.toFloat() / heightDp.toFloat()
        if (supportsCompact && heightDp < 102) {
            return WidgetLayoutMode.COMPACT_2X1
        }
        if (supportsWide && (ratio >= 1.48f || widthDp >= 240)) {
            return WidgetLayoutMode.WIDE_4X2
        }
        if (supportsCompact && ratio >= 1.55f) {
            return WidgetLayoutMode.COMPACT_2X1
        }
        return WidgetLayoutMode.SQUARE_2X2
    }

    fun buildHrSpline(samples: List<HeartRateSample>): List<Float> {
        if (samples.size < 2) {
            return listOf(0.45f, 0.50f, 0.48f, 0.52f, 0.49f, 0.53f, 0.50f)
        }
        val recent = samples.sortedBy { it.timestamp }.takeLast(14).map { it.bpm.toFloat() }
        val min = recent.minOrNull() ?: 60f
        val max = (recent.maxOrNull() ?: 100f).coerceAtLeast(min + 8f)
        return recent.map { ((it - min) / (max - min)).coerceIn(0.12f, 0.96f) }
    }

    fun buildHrBars7(samples: List<HeartRateSample>, zone: ZoneId = ZoneId.systemDefault()): List<HrBarBucket> {
        if (samples.isEmpty()) {
            return listOf(0.28f, 0.42f, 0.72f, 0.90f, 0.52f, 0.80f, 0.34f).mapIndexed { idx, h ->
                HrBarBucket(avgBpm = 0, normalizedHeight = h, isHighlighted = false)
            }
        }
        val buckets = List(7) { mutableListOf<Int>() }
        samples.forEach { sample ->
            val hour = sample.timestamp.atZone(zone).hour
            val idx = when {
                hour < 5 -> 0
                hour < 9 -> 1
                hour < 12 -> 2
                hour < 15 -> 3
                hour < 18 -> 4
                hour < 21 -> 5
                else -> 6
            }
            buckets[idx].add(sample.bpm)
        }
        val avgs = buckets.map { list -> if (list.isEmpty()) 0 else list.average().roundToInt() }
        val nonZero = avgs.filter { it > 0 }
        val floor = nonZero.minOrNull() ?: 50
        val ceil = (nonZero.maxOrNull() ?: 100).coerceAtLeast(floor + 10)
        val sortedNonZero = nonZero.sorted()
        val median = sortedNonZero.getOrNull(sortedNonZero.size / 2) ?: 0

        return avgs.map { avg ->
            if (avg <= 0) {
                HrBarBucket(avgBpm = 0, normalizedHeight = 0.24f, isHighlighted = false)
            } else {
                val frac = (0.34f + 0.66f * ((avg - floor).toFloat() / (ceil - floor).toFloat())).coerceIn(0.30f, 1f)
                HrBarBucket(avgBpm = avg, normalizedHeight = frac, isHighlighted = avg >= median)
            }
        }
    }
}

object WidgetDataLoader {

    fun load(context: Context): WidgetSnapshotData {
        val appCtx = context.applicationContext
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)

        val goals = UserGoalStore(appCtx).getGoals()
        val snapshot = HealthSnapshotStore(appCtx).load()
        val store = LocalTelemetryStore.getInstance(appCtx)
        val ble = CmfBleManager.getInstance(appCtx)

        val stepsDeltas = runCatching { StepAggregation.toDeltas(store.getStepIntervals(), zone) }.getOrDefault(emptyList())
        val stepsTodayList = stepsDeltas.filter { it.timestamp.atZone(zone).toLocalDate() == today }
        val stepsTotal = if (stepsTodayList.isNotEmpty()) stepsTodayList.sumOf { it.steps } else snapshot.todaySteps

        val allHr = runCatching { store.getHeartRateSamples() }.getOrDefault(emptyList())
        val hrToday = allHr.filter { it.timestamp.atZone(zone).toLocalDate() == today }.sortedBy { it.timestamp }
        val latestHr = hrToday.lastOrNull()?.bpm ?: snapshot.latestHeartRate
        val minHr = hrToday.minOfOrNull { it.bpm }
        val maxHr = hrToday.maxOfOrNull { it.bpm }

        val sleepSessions = runCatching { store.getSleepSessions() }.getOrDefault(emptyList())
        val todaySessions = SleepAnalytics.sessionsForWakeDate(sleepSessions, today, zone)
        val sleepMins = SleepAnalytics.totalSleepMinutesForWakeDate(sleepSessions, today, zone) ?: snapshot.lastSleepMinutes
        val sleepScore = WidgetFormatter.computeSleepScore(sleepMins, goals.sleepGoalMinutes)
        val stageTotals = SleepAnalytics.combinedStageTotals(todaySessions)?.let { totals ->
            SleepStageBreakdown(
                deepMinutes = totals.deepMinutes,
                coreMinutes = totals.lightMinutes,
                remMinutes = totals.remMinutes,
                awakeMinutes = totals.awakeMinutes
            )
        }

        val allSpo2 = runCatching { store.getSpO2Samples() }.getOrDefault(emptyList())
        val todaySpo2 = allSpo2.filter { it.timestamp.atZone(zone).toLocalDate() == today }.maxByOrNull { it.timestamp }?.percentage
            ?: allSpo2.maxByOrNull { it.timestamp }?.percentage
            ?: snapshot.latestSpO2

        val liveBattery = ble.batteryState.value
        val batteryLevel = liveBattery?.level ?: snapshot.deviceBatteryLevel
        val isCharging = liveBattery?.isCharging ?: false
        val connState = ble.connectionState.value
        val isReconnecting = ble.isReconnecting.value

        val workouts = runCatching { store.getSavedWorkouts() }.getOrDefault(emptyList())
        val workoutActive = ble.isWorkoutActive.value
        val latestSportName = ble.activeWorkoutType.value.takeIf { workoutActive && it.isNotBlank() }
            ?: workouts.lastOrNull()?.type
            ?: "Workout"

        return WidgetSnapshotData(
            steps = stepsTotal,
            stepGoal = goals.stepGoal,
            batteryLevel = batteryLevel,
            isCharging = isCharging,
            connectionState = connState,
            isReconnecting = isReconnecting,
            latestHeartRate = latestHr,
            minHeartRate = minHr,
            maxHeartRate = maxHr,
            hrSplineValues = WidgetFormatter.buildHrSpline(hrToday),
            hrBars = WidgetFormatter.buildHrBars7(hrToday, zone),
            sleepTotalMinutes = sleepMins,
            sleepScore = sleepScore,
            sleepStages = stageTotals,
            latestSpo2 = todaySpo2,
            isWorkoutActive = workoutActive,
            activeWorkoutType = latestSportName
        )
    }

    fun extractSizeDp(options: Bundle?, defaultW: Int, defaultH: Int): Pair<Int, Int> {
        if (options == null) return defaultW to defaultH
        val minW = options.getInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
        val minH = options.getInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
        val w = if (minW > 0) minW else defaultW
        val h = if (minH > 0) minH else defaultH
        return w to h
    }
}

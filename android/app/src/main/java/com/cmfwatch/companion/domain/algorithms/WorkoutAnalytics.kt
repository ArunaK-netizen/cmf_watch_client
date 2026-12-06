package com.cmfwatch.companion.domain.algorithms

import com.cmfwatch.companion.ble.TelemetryDecoders
import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.domain.models.WorkoutGpsPoint
import com.cmfwatch.companion.storage.SavedWorkout
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt

enum class HrZone(val label: String) {
    LIMIT("Limit"),
    ANAEROBIC("Anaerobic Endurance"),
    AEROBIC("Aerobic Endurance"),
    FAT_BURNING("Fat Burning"),
    WARMUP("Warmup")
}

data class WorkoutPhysiology(
    val samplesInWorkout: List<HeartRateSample>,
    val zoneSeconds: Map<HrZone, Int?>,
    val trainingLoad: Int?,
    val recoveryHours: Double?,
    val activeScore: Int?,
    val warmupFromWatch: Boolean = false,
    val trainingLoadFromWatch: Boolean = false,
    val zonesFromWatch: Boolean = false,
    val recoveryFromWatch: Boolean = false,
    val aerobicEffect: Float? = null,
    val anaerobicEffect: Float? = null
)

data class DailyLoadPoint(
    val date: LocalDate,
    val trainingLoad: Int,
    val activeScore: Int,
    val workoutCount: Int,
    val hasWatchActiveScore: Boolean = false,
    val hasWatchTrainingLoad: Boolean = false
)

data class FitnessLoadOverview(
    val todayActiveScore: Int,
    val sevenDayActiveScore: Int,
    val activeScoreGoal: Int = 100,
    val lowPoints: Int,
    val moderatePoints: Int,
    val highPoints: Int,
    val lowMinutes: Int,
    val moderateMinutes: Int,
    val highMinutes: Int,
    val todayTrainingLoad: Int,
    val sevenDayTrainingLoad: Int,
    val weeklyBaselineLoad: Int?,
    val loadStatusLabel: String,
    val remainingRecoveryHours: Double?,
    val dailySeries: List<DailyLoadPoint>,
    val fromWatchVitality: Boolean,
    val hasWatchActiveScore: Boolean = false,
    val hasWatchTrainingLoad: Boolean = false
)

/**
 * Pure analytics for recorded workouts:
 * - Resolves average and max HR from watch summary fields plus in-window HR samples.
 * - Prefers verified Watch Pro 2 54-byte 0x0057 fields (`watchTrainingLoad`, `watchWarmupMinutes`)
 *   when present, and computes remaining HR zone durations, Banister TRIMP Training Load,
 *   Recovery Hours, and Active Score strictly from recorded workout HR samples (returns `null`
 *   when neither watch fields nor HR samples exist — never fabricates telemetry).
 */
object WorkoutAnalytics {

    data class ResolvedHr(val avgHr: Int?, val maxHr: Int?)

    private const val DEFAULT_MAX_HR_BPM = 200
    private const val DEFAULT_RESTING_HR_BPM = 68
    private const val MAX_SAMPLE_SPAN_SEC = 60L

    fun buildWatchOnlyFitnessOverview(
        workouts: List<SavedWorkout>,
        vitalityDays: List<TelemetryDecoders.WatchVitalityReading>,
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault()
    ): FitnessLoadOverview? {
        val today = now.atZone(zone).toLocalDate()
        val weekStart = today.minusDays(6)
        val vitalityByDay = vitalityDays
            .filter { !it.date.isBefore(weekStart) && !it.date.isAfter(today) }
            .associateBy { it.date }
        val watchLoadsByDay = workouts
            .filter {
                val date = it.startTime.atZone(zone).toLocalDate()
                it.watchTrainingLoad != null && !date.isBefore(weekStart) && !date.isAfter(today)
            }
            .groupBy { it.startTime.atZone(zone).toLocalDate() }
        val hasActiveScore = vitalityByDay.isNotEmpty()
        val hasTrainingLoad = watchLoadsByDay.values.any { sessions -> sessions.any { it.watchTrainingLoad != null } }
        if (!hasActiveScore && !hasTrainingLoad) return null

        var lowPoints = 0
        var moderatePoints = 0
        var highPoints = 0
        var lowMinutes = 0
        var moderateMinutes = 0
        var highMinutes = 0

        val dailySeries = (0L..6L).map { offset ->
            val date = weekStart.plusDays(offset)
            val vitality = vitalityByDay[date]
            lowPoints += vitality?.lowScore ?: 0
            moderatePoints += vitality?.moderateScore ?: 0
            highPoints += vitality?.highScore ?: 0
            lowMinutes += vitality?.lowMinutes ?: 0
            moderateMinutes += vitality?.moderateMinutes ?: 0
            highMinutes += vitality?.highMinutes ?: 0
            val dayWorkouts = watchLoadsByDay[date].orEmpty()
            DailyLoadPoint(
                date = date,
                trainingLoad = dayWorkouts.sumOf { it.watchTrainingLoad ?: 0 },
                activeScore = vitality?.totalScore ?: 0,
                workoutCount = dayWorkouts.size,
                hasWatchActiveScore = vitality != null,
                hasWatchTrainingLoad = dayWorkouts.any { it.watchTrainingLoad != null }
            )
        }

        val latestWatchRecovery = workouts
            .mapNotNull { w -> w.watchRecoveryMinutes?.let { w to (it / 60.0) } }
            .maxByOrNull { (w, _) -> w.startTime.plusSeconds(effectiveDurationSec(w)) }
        val remainingRecovery = latestWatchRecovery?.let { (w, hours) ->
            val endAt = w.startTime.plusSeconds(effectiveDurationSec(w))
            val elapsedHours = Duration.between(endAt, now).toMinutes().coerceAtLeast(0L) / 60.0
            val rem = (hours - elapsedHours).coerceAtLeast(0.0)
            ((rem * 10.0).roundToInt() / 10.0)
        }

        return FitnessLoadOverview(
            todayActiveScore = dailySeries.last().activeScore,
            sevenDayActiveScore = dailySeries.sumOf { it.activeScore },
            lowPoints = lowPoints,
            moderatePoints = moderatePoints,
            highPoints = highPoints,
            lowMinutes = lowMinutes,
            moderateMinutes = moderateMinutes,
            highMinutes = highMinutes,
            todayTrainingLoad = dailySeries.last().trainingLoad,
            sevenDayTrainingLoad = dailySeries.sumOf { it.trainingLoad },
            weeklyBaselineLoad = null,
            loadStatusLabel = "Watch reported",
            remainingRecoveryHours = remainingRecovery,
            dailySeries = dailySeries,
            fromWatchVitality = hasActiveScore,
            hasWatchActiveScore = hasActiveScore,
            hasWatchTrainingLoad = hasTrainingLoad
        )
    }

    fun resolveHr(workout: SavedWorkout, hrSamples: List<HeartRateSample>): ResolvedHr {
        val inWindow = samplesForWorkout(workout, hrSamples)
        val avg = workout.avgHr.takeIf { it > 0 }
            ?: inWindow.takeIf { it.isNotEmpty() }?.map { it.bpm }?.average()?.roundToInt()
        val max = workout.maxHr.takeIf { it > 0 }
            ?: inWindow.maxOfOrNull { it.bpm }
        return ResolvedHr(avgHr = avg, maxHr = max)
    }

    fun samplesForWorkout(
        workout: SavedWorkout,
        hrSamples: List<HeartRateSample>
    ): List<HeartRateSample> {
        val durSec = effectiveDurationSec(workout)
        val windowStart = workout.startTime.minusSeconds(10)
        val windowEnd = workout.startTime.plusSeconds(durSec + 10)
        return hrSamples
            .filter { !it.timestamp.isBefore(windowStart) && !it.timestamp.isAfter(windowEnd) }
            .distinctBy { it.timestamp }
            .sortedBy { it.timestamp }
    }

    fun gpsForWorkout(
        workout: SavedWorkout,
        gpsPoints: List<WorkoutGpsPoint>
    ): List<WorkoutGpsPoint> {
        val durSec = effectiveDurationSec(workout)
        val windowStart = workout.startTime.minusSeconds(15)
        val windowEnd = workout.startTime.plusSeconds(durSec + 15)
        return gpsPoints
            .filter { !it.timestamp.isBefore(windowStart) && !it.timestamp.isAfter(windowEnd) }
            .distinctBy { it.timestamp }
            .sortedBy { it.timestamp }
    }

    /**
     * Combines watch-reported 54-byte 0x0057 metrics (`watchWarmupMinutes`, `watchTrainingLoad`)
     * with HR zone distribution, Banister TRIMP Training Load, Recovery Time, and Active Score
     * derived from recorded HR readings during [workout]. Returns `null` when neither watch
     * metrics nor HR readings exist.
     */
    fun analyzePhysiology(
        workout: SavedWorkout,
        hrSamples: List<HeartRateSample>,
        restingHeartRate: Int? = null
    ): WorkoutPhysiology? {
        val inWindow = samplesForWorkout(workout, hrSamples)
        val hasWatchZones = workout.watchHrZoneMinutes.size == 5
        val hasWatchWarmup = workout.watchWarmupMinutes != null || hasWatchZones
        val hasWatchLoad = workout.watchTrainingLoad != null
        val hasWatchRecovery = workout.watchRecoveryMinutes != null
        val hasWatchEffect = workout.watchAerobicEffect != null || workout.watchAnaerobicEffect != null
        if (inWindow.isEmpty() && !hasWatchWarmup && !hasWatchLoad && !hasWatchRecovery && !hasWatchEffect) return null

        val durSec = effectiveDurationSec(workout).coerceAtLeast(1L)
        var computedZones: Map<HrZone, Int>? = null
        var computedLoad: Int? = null
        var computedRecovery: Double? = null
        var computedActive: Int? = null

        if (inWindow.isNotEmpty()) {
            val maxSampleHr = max(workout.maxHr, inWindow.maxOf { it.bpm })
            val maxHrRef = max(DEFAULT_MAX_HR_BPM, maxSampleHr)
            val restHrRef = (restingHeartRate?.takeIf { it in 35..110 } ?: DEFAULT_RESTING_HR_BPM)
                .coerceAtMost(maxHrRef - 30)

            val zoneAcc = LinkedHashMap<HrZone, Long>(5).apply {
                HrZone.entries.forEach { put(it, 0L) }
            }

            var trimpSum = 0.0
            val workoutEnd = workout.startTime.plusSeconds(durSec)

            for (i in inWindow.indices) {
                val curr = inWindow[i]
                val prevMid = if (i == 0) {
                    curr.timestamp.minusSeconds(
                        Duration.between(workout.startTime, curr.timestamp).seconds.coerceIn(0L, 15L)
                    )
                } else {
                    val halfGap = (Duration.between(inWindow[i - 1].timestamp, curr.timestamp).seconds / 2L)
                        .coerceIn(0L, MAX_SAMPLE_SPAN_SEC / 2L)
                    curr.timestamp.minusSeconds(halfGap)
                }
                val nextMid = if (i == inWindow.lastIndex) {
                    val tail = Duration.between(curr.timestamp, workoutEnd).seconds.coerceIn(0L, 15L)
                    curr.timestamp.plusSeconds(if (inWindow.size == 1) durSec.coerceAtMost(MAX_SAMPLE_SPAN_SEC) else tail.coerceAtLeast(1L))
                } else {
                    val halfGap = (Duration.between(curr.timestamp, inWindow[i + 1].timestamp).seconds / 2L)
                        .coerceIn(1L, MAX_SAMPLE_SPAN_SEC / 2L)
                    curr.timestamp.plusSeconds(halfGap)
                }

                val stepSec = Duration.between(prevMid, nextMid).seconds.coerceIn(1L, MAX_SAMPLE_SPAN_SEC)

                classifyZone(curr.bpm, maxHrRef)?.let { zone ->
                    zoneAcc[zone] = (zoneAcc[zone] ?: 0L) + stepSec
                }

                val hrr = ((curr.bpm - restHrRef).toDouble() / (maxHrRef - restHrRef).toDouble())
                    .coerceIn(0.0, 1.0)
                if (hrr > 0.0) {
                    val stepMin = stepSec / 60.0
                    trimpSum += stepMin * hrr * 0.64 * exp(1.92 * hrr)
                }
            }

            val rawTotalZoneSec = zoneAcc.values.sum()
            val scale = if (rawTotalZoneSec > durSec && rawTotalZoneSec > 0L) {
                durSec.toDouble() / rawTotalZoneSec.toDouble()
            } else {
                1.0
            }

            val hrZoneMap = LinkedHashMap<HrZone, Int>(5)
            HrZone.entries.forEach { zone ->
                hrZoneMap[zone] = ((zoneAcc[zone] ?: 0L) * scale).roundToInt().coerceAtLeast(0)
            }
            computedZones = hrZoneMap

            val load = if (trimpSum < 1.0) 0 else trimpSum.roundToInt()
            computedLoad = load
            computedRecovery = if (load == 0) {
                0.0
            } else {
                ((trimpSum * 0.35 * 10.0).roundToInt() / 10.0).coerceIn(0.5, 96.0)
            }

            val weightedZoneMin =
                (hrZoneMap[HrZone.WARMUP] ?: 0) / 60.0 * 0.5 +
                    (hrZoneMap[HrZone.FAT_BURNING] ?: 0) / 60.0 * 1.0 +
                    (hrZoneMap[HrZone.AEROBIC] ?: 0) / 60.0 * 2.0 +
                    (hrZoneMap[HrZone.ANAEROBIC] ?: 0) / 60.0 * 3.0 +
                    (hrZoneMap[HrZone.LIMIT] ?: 0) / 60.0 * 4.0
            computedActive = weightedZoneMin.toInt().coerceAtLeast(0)
        }

        val mergedZones = LinkedHashMap<HrZone, Int?>(5)
        if (hasWatchZones) {
            mergedZones[HrZone.LIMIT] = workout.watchHrZoneMinutes[4] * 60
            mergedZones[HrZone.ANAEROBIC] = workout.watchHrZoneMinutes[3] * 60
            mergedZones[HrZone.AEROBIC] = workout.watchHrZoneMinutes[2] * 60
            mergedZones[HrZone.FAT_BURNING] = workout.watchHrZoneMinutes[1] * 60
            mergedZones[HrZone.WARMUP] = workout.watchHrZoneMinutes[0] * 60
        } else {
            HrZone.entries.forEach { zone ->
                mergedZones[zone] = when {
                    zone == HrZone.WARMUP && workout.watchWarmupMinutes != null ->
                        workout.watchWarmupMinutes * 60
                    computedZones != null -> computedZones[zone]
                    else -> null
                }
            }
        }

        val resolvedRecovery = workout.watchRecoveryMinutes
            ?.let { ((it / 60.0) * 10.0).roundToInt() / 10.0 }
            ?: computedRecovery

        return WorkoutPhysiology(
            samplesInWorkout = inWindow,
            zoneSeconds = mergedZones,
            trainingLoad = workout.watchTrainingLoad ?: computedLoad,
            recoveryHours = resolvedRecovery,
            activeScore = computedActive,
            warmupFromWatch = hasWatchWarmup,
            trainingLoadFromWatch = hasWatchLoad,
            zonesFromWatch = hasWatchZones,
            recoveryFromWatch = hasWatchRecovery,
            aerobicEffect = workout.watchAerobicEffect,
            anaerobicEffect = workout.watchAnaerobicEffect
        )
    }

    fun classifyZone(bpm: Int, maxHrRef: Int = DEFAULT_MAX_HR_BPM): HrZone? {
        val warmupFloor = (maxHrRef * 0.50).roundToInt() + 1 // strictly > 50% (e.g. 101+ bpm at 200 max)
        val fatFloor = (maxHrRef * 0.60).roundToInt() + 1
        val aerobicFloor = (maxHrRef * 0.70).roundToInt() + 1
        val anaerobicFloor = (maxHrRef * 0.80).roundToInt() + 1
        val limitFloor = (maxHrRef * 0.90).roundToInt() + 1
        return when {
            bpm >= limitFloor -> HrZone.LIMIT
            bpm >= anaerobicFloor -> HrZone.ANAEROBIC
            bpm >= aerobicFloor -> HrZone.AEROBIC
            bpm >= fatFloor -> HrZone.FAT_BURNING
            bpm >= warmupFloor -> HrZone.WARMUP
            else -> null
        }
    }

    fun formatZoneDuration(seconds: Int): String {
        val clamped = seconds.coerceAtLeast(0)
        val mins = clamped / 60
        val secs = clamped % 60
        return "%02d:%02d".format(mins, secs)
    }

    /**
     * Aggregates 7-day rolling Active Score (combining watch 0xA079 Vitality snapshots when synced
     * with recorded workout HR-zone scores) and 7-day / 28-day Training Load & Recovery status.
     * Returns `null` when neither workouts with HR/load nor watch Vitality readings exist.
     */
    fun buildFitnessOverview(
        workouts: List<SavedWorkout>,
        hrSamples: List<HeartRateSample>,
        restingHeartRate: Int? = null,
        vitalityDays: List<TelemetryDecoders.WatchVitalityReading> = emptyList(),
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault()
    ): FitnessLoadOverview? {
        val today = now.atZone(zone).toLocalDate()
        val weekStart = today.minusDays(6)
        val chronicStart = today.minusDays(27)

        val chronicWorkouts = workouts.filter { w ->
            val d = w.startTime.atZone(zone).toLocalDate()
            !d.isBefore(chronicStart) && !d.isAfter(today)
        }
        val physByWorkout = chronicWorkouts.associateWith { analyzePhysiology(it, hrSamples, restingHeartRate) }
        val weekVitality = vitalityDays
            .filter { !it.date.isBefore(weekStart) && !it.date.isAfter(today) }
            .associateBy { it.date }

        val hasLoadTelemetry = physByWorkout.values.any { it?.trainingLoad != null || it?.activeScore != null }
        val hasVitality = weekVitality.isNotEmpty()
        if (!hasLoadTelemetry && !hasVitality) return null

        val workoutsByDay = chronicWorkouts.groupBy { it.startTime.atZone(zone).toLocalDate() }

        var lowPts = 0
        var modPts = 0
        var highPts = 0
        var lowMin = 0
        var modMin = 0
        var highMin = 0
        var usedWatchVitality = false

        val dailySeries = (0L..6L).map { offset ->
            val day = weekStart.plusDays(offset)
            val dayWorkouts = workoutsByDay[day].orEmpty()
            val dayLoad = dayWorkouts.sumOf { w -> physByWorkout[w]?.trainingLoad ?: 0 }
            val dayWorkoutActive = dayWorkouts.sumOf { w -> physByWorkout[w]?.activeScore ?: 0 }
            val v = weekVitality[day]
            val dayActive = if (v != null && (v.totalScore > 0 || dayWorkoutActive == 0)) {
                usedWatchVitality = true
                v.totalScore
            } else {
                dayWorkoutActive
            }
            if (v != null && (v.lowScore + v.moderateScore + v.highScore > 0 || v.lowMinutes + v.moderateMinutes + v.highMinutes > 0)) {
                lowPts += v.lowScore
                modPts += v.moderateScore
                highPts += v.highScore
                lowMin += v.lowMinutes
                modMin += v.moderateMinutes
                highMin += v.highMinutes
            } else {
                dayWorkouts.forEach { w ->
                    val z = physByWorkout[w]?.zoneSeconds ?: return@forEach
                    val lSec = (z[HrZone.WARMUP] ?: 0) + (z[HrZone.FAT_BURNING] ?: 0)
                    val mSec = z[HrZone.AEROBIC] ?: 0
                    val hSec = (z[HrZone.ANAEROBIC] ?: 0) + (z[HrZone.LIMIT] ?: 0)
                    lowMin += lSec / 60
                    modMin += mSec / 60
                    highMin += hSec / 60
                    lowPts += ((z[HrZone.WARMUP] ?: 0) / 60.0 * 0.5 + (z[HrZone.FAT_BURNING] ?: 0) / 60.0 * 1.0).roundToInt()
                    modPts += ((mSec / 60.0) * 2.0).roundToInt()
                    highPts += ((z[HrZone.ANAEROBIC] ?: 0) / 60.0 * 3.0 + (z[HrZone.LIMIT] ?: 0) / 60.0 * 4.0).roundToInt()
                }
            }
            DailyLoadPoint(
                date = day,
                trainingLoad = dayLoad,
                activeScore = dayActive,
                workoutCount = dayWorkouts.size,
                hasWatchActiveScore = v != null,
                hasWatchTrainingLoad = dayWorkouts.any { it.watchTrainingLoad != null }
            )
        }

        val todayPoint = dailySeries.last()
        val sevenDayActive = dailySeries.sumOf { it.activeScore }
        val sevenDayLoad = dailySeries.sumOf { it.trainingLoad }

        val earliestDay = chronicWorkouts.minOfOrNull { it.startTime.atZone(zone).toLocalDate() }
        val totalChronicLoad = chronicWorkouts.sumOf { w -> physByWorkout[w]?.trainingLoad ?: 0 }
        val weeklyBaselineLoad = if (earliestDay != null && !earliestDay.isAfter(today.minusDays(7)) && totalChronicLoad > 0) {
            val daysSpan = (Duration.between(earliestDay.atStartOfDay(zone).toInstant(), today.plusDays(1).atStartOfDay(zone).toInstant()).toDays())
                .coerceIn(7L, 28L)
            (totalChronicLoad * 7.0 / daysSpan.toDouble()).roundToInt().coerceAtLeast(1)
        } else {
            null
        }

        val status = when {
            sevenDayLoad == 0 && sevenDayActive == 0 -> "Idle"
            weeklyBaselineLoad != null && weeklyBaselineLoad > 0 -> {
                val ratio = sevenDayLoad.toDouble() / weeklyBaselineLoad.toDouble()
                when {
                    ratio < 0.7 -> "Light"
                    ratio <= 1.3 -> "Optimal"
                    ratio <= 1.6 -> "High"
                    else -> "Peak"
                }
            }
            sevenDayLoad < 60 -> "Light"
            sevenDayLoad < 200 -> "Optimal"
            sevenDayLoad < 350 -> "High"
            else -> "Peak"
        }

        val latestWithRecovery = chronicWorkouts
            .mapNotNull { w -> physByWorkout[w]?.recoveryHours?.takeIf { it > 0.0 }?.let { w to it } }
            .maxByOrNull { (w, _) -> w.startTime.plusSeconds(effectiveDurationSec(w)) }
        val remainingRecovery = latestWithRecovery?.let { (w, hours) ->
            val endAt = w.startTime.plusSeconds(effectiveDurationSec(w))
            val elapsedHours = Duration.between(endAt, now).toMinutes().coerceAtLeast(0L) / 60.0
            val rem = (hours - elapsedHours).coerceAtLeast(0.0)
            ((rem * 10.0).roundToInt() / 10.0)
        }

        return FitnessLoadOverview(
            todayActiveScore = todayPoint.activeScore,
            sevenDayActiveScore = sevenDayActive,
            lowPoints = lowPts,
            moderatePoints = modPts,
            highPoints = highPts,
            lowMinutes = lowMin,
            moderateMinutes = modMin,
            highMinutes = highMin,
            todayTrainingLoad = todayPoint.trainingLoad,
            sevenDayTrainingLoad = sevenDayLoad,
            weeklyBaselineLoad = weeklyBaselineLoad,
            loadStatusLabel = status,
            remainingRecoveryHours = remainingRecovery,
            dailySeries = dailySeries,
            fromWatchVitality = usedWatchVitality,
            hasWatchActiveScore = weekVitality.isNotEmpty(),
            hasWatchTrainingLoad = chronicWorkouts.any {
                it.watchTrainingLoad != null && !it.startTime.atZone(zone).toLocalDate().isBefore(weekStart)
            }
        )
    }

    private fun effectiveDurationSec(workout: SavedWorkout): Long =
        if (workout.durationSeconds > 0) workout.durationSeconds.toLong() else workout.durationMinutes * 60L
}

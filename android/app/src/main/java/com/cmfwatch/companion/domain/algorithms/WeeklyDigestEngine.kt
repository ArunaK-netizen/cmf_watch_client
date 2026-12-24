package com.cmfwatch.companion.domain.algorithms

import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.domain.models.SleepSession
import com.cmfwatch.companion.domain.models.StepInterval
import com.cmfwatch.companion.storage.SavedWorkout
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt

enum class DigestPeriod(val days: Int) {
    WEEK(7),
    MONTH(30)
}

enum class SleepRegularityBand {
    STEADY,
    VARIABLE,
    IRREGULAR
}

data class PeriodDigestReport(
    val period: DigestPeriod,
    val avgDailySteps: Int?,
    val stepsDeltaPercent: Int?,
    val stepActiveDays: Int,
    val avgSleepMinutes: Int?,
    val sleepDeltaMinutes: Int?,
    val sleepDebtMinutes: Int?,
    val sleepNightsTracked: Int,
    val bedtimeVariabilityMinutes: Int?,
    val regularityBand: SleepRegularityBand?,
    val avgRestingBpm: Int?,
    val restingBpmDelta: Int?,
    val workoutCount: Int,
    val totalWorkoutMinutes: Int,
    val workoutMinutesDelta: Int?,
    val totalCaloriesKcal: Int
) {
    val hasAnyData: Boolean
        get() = avgDailySteps != null ||
            avgSleepMinutes != null ||
            avgRestingBpm != null ||
            workoutCount > 0
}

/**
 * Computes period-over-period health & sleep consistency digests over local telemetry.
 * Returns `null` for metrics without real underlying observations rather than fabricating values.
 */
object WeeklyDigestEngine {

    fun compute(
        period: DigestPeriod,
        stepIntervals: List<StepInterval>,
        sleepSessions: List<SleepSession>,
        hrSamples: List<HeartRateSample>,
        workouts: List<SavedWorkout>,
        sleepGoalMinutes: Int,
        today: LocalDate? = null,
        zone: ZoneId = ZoneId.systemDefault()
    ): PeriodDigestReport {
        val refToday = today ?: Instant.now().atZone(zone).toLocalDate()
        val curStart = refToday.minusDays((period.days - 1).toLong())
        val prevEnd = curStart.minusDays(1)
        val prevStart = prevEnd.minusDays((period.days - 1).toLong())

        // 1. Steps per calendar day using StepAggregation
        val stepsByDay = stepIntervals
            .groupBy { it.timestamp.atZone(zone).toLocalDate() }
            .mapValues { (_, list) -> StepAggregation.summarizeDay(list, zone).steps }
            .filterValues { it > 0 }

        val curSteps = stepsByDay.filterKeys { !it.isBefore(curStart) && !it.isAfter(refToday) }.values.toList()
        val prevSteps = stepsByDay.filterKeys { !it.isBefore(prevStart) && !it.isAfter(prevEnd) }.values.toList()

        val avgDailySteps = curSteps.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
        val prevAvgSteps = prevSteps.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
        val stepsDeltaPct = if (avgDailySteps != null && prevAvgSteps != null && prevAvgSteps >= 100) {
            (((avgDailySteps - prevAvgSteps) / prevAvgSteps.toDouble()) * 100.0).roundToInt()
        } else null

        // 2. Sleep, sleep debt & bedtime consistency
        val safeSleepGoal = sleepGoalMinutes.coerceIn(180, 720)
        val allSleepDays = SleepAnalytics.daySummaries(sleepSessions, hrSamples, zone)
        val curSleepDays = allSleepDays.filter { !it.date.isBefore(curStart) && !it.date.isAfter(refToday) }
        val prevSleepDays = allSleepDays.filter { !it.date.isBefore(prevStart) && !it.date.isAfter(prevEnd) }

        val avgSleepMin = curSleepDays.takeIf { it.isNotEmpty() }
            ?.map { it.totalSleepMinutes }?.average()?.roundToInt()
        val prevAvgSleepMin = prevSleepDays.takeIf { it.isNotEmpty() }
            ?.map { it.totalSleepMinutes }?.average()?.roundToInt()
        val sleepDeltaMin = if (avgSleepMin != null && prevAvgSleepMin != null) {
            avgSleepMin - prevAvgSleepMin
        } else null

        // Sleep debt = cumulative deficit below goal across tracked sleep nights (positive = debt, negative = surplus)
        val sleepDebtMin = if (curSleepDays.isNotEmpty()) {
            curSleepDays.sumOf { safeSleepGoal - it.totalSleepMinutes }
        } else null

        val trend = SleepAnalytics.dailyTrend(curSleepDays, zone)
        val bedtimeSd = trend.bedtimeVariabilityMinutes
        val regularity = bedtimeSd?.let { sd ->
            when {
                sd <= 25 -> SleepRegularityBand.STEADY
                sd <= 50 -> SleepRegularityBand.VARIABLE
                else -> SleepRegularityBand.IRREGULAR
            }
        }

        // 3. Quiet/awake resting BPM estimate across windows
        val curHr = windowRestingMedian(hrSamples, stepIntervals, workouts, sleepSessions, curStart, refToday, zone)
        val prevHr = windowRestingMedian(hrSamples, stepIntervals, workouts, sleepSessions, prevStart, prevEnd, zone)
        val hrDelta = if (curHr != null && prevHr != null) curHr - prevHr else null

        // 4. Workouts
        val curWorkouts = workouts.filter {
            val d = it.startTime.atZone(zone).toLocalDate()
            !d.isBefore(curStart) && !d.isAfter(refToday)
        }
        val prevWorkouts = workouts.filter {
            val d = it.startTime.atZone(zone).toLocalDate()
            !d.isBefore(prevStart) && !d.isAfter(prevEnd)
        }
        val totalWorkoutMinutes = curWorkouts.sumOf { workoutMinutes(it) }
        val prevWorkoutMinutes = prevWorkouts.sumOf { workoutMinutes(it) }
        val workoutMinutesDelta = if (prevWorkouts.isNotEmpty() || curWorkouts.isNotEmpty()) {
            if (prevWorkouts.isEmpty()) null else totalWorkoutMinutes - prevWorkoutMinutes
        } else null

        return PeriodDigestReport(
            period = period,
            avgDailySteps = avgDailySteps,
            stepsDeltaPercent = stepsDeltaPct,
            stepActiveDays = curSteps.size,
            avgSleepMinutes = avgSleepMin,
            sleepDeltaMinutes = sleepDeltaMin,
            sleepDebtMinutes = sleepDebtMin,
            sleepNightsTracked = curSleepDays.size,
            bedtimeVariabilityMinutes = bedtimeSd,
            regularityBand = regularity,
            avgRestingBpm = curHr,
            restingBpmDelta = hrDelta,
            workoutCount = curWorkouts.size,
            totalWorkoutMinutes = totalWorkoutMinutes,
            workoutMinutesDelta = workoutMinutesDelta,
            totalCaloriesKcal = curWorkouts.sumOf { it.caloriesKcal.coerceAtLeast(0) }
        )
    }

    private fun workoutMinutes(w: SavedWorkout): Int =
        if (w.durationSeconds > 0) (w.durationSeconds / 60).coerceAtLeast(1) else w.durationMinutes.coerceAtLeast(0)

    private fun windowRestingMedian(
        hrSamples: List<HeartRateSample>,
        stepIntervals: List<StepInterval>,
        workouts: List<SavedWorkout>,
        sleepSessions: List<SleepSession>,
        startDay: LocalDate,
        endDay: LocalDate,
        zone: ZoneId
    ): Int? {
        val windowSamples = hrSamples
            .asSequence()
            .filter { it.bpm in 35..140 && it.opcode != "0x00E0" }
            .filter {
                val d = it.timestamp.atZone(zone).toLocalDate()
                !d.isBefore(startDay) && !d.isAfter(endDay)
            }
            .filter { sample ->
                val sleeping = sleepSessions.any { !sample.timestamp.isBefore(it.startTime) && !sample.timestamp.isAfter(it.endTime) }
                val inWorkout = workouts.any { w ->
                    val dur = (if (w.durationSeconds > 0) w.durationSeconds.toLong() else w.durationMinutes * 60L).coerceAtLeast(60L)
                    !sample.timestamp.isBefore(w.startTime.minusSeconds(300)) &&
                        !sample.timestamp.isAfter(w.startTime.plusSeconds(dur + 900))
                }
                val activeSteps = stepIntervals.any { s ->
                    abs(s.timestamp.epochSecond - sample.timestamp.epochSecond) <= 600 && s.steps > 50
                }
                !sleeping && !inWorkout && !activeSteps
            }
            .map { it.bpm }
            .sorted()
            .toList()
        if (windowSamples.size < 3) return null
        return windowSamples[windowSamples.size / 2]
    }
}

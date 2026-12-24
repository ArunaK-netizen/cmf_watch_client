package com.cmfwatch.companion.domain.algorithms

import com.cmfwatch.companion.domain.models.StepInterval
import java.time.LocalDate
import java.time.ZoneId

/**
 * Converts daily cumulative activity sync snapshots (`0x0056 0x0001`) into non-overlapping
 * incremental step/distance/calorie deltas.
 *
 * The Watch Pro 2 reports the current daily cumulative totals at each sync timestamp (so
 * repeated syncs while stationary emit identical totals with new timestamps, and a mid-day
 * reboot resets the watch counter to 0). Grouping per local day and taking positive differences
 * across monotonic runs prevents syncs from multiplying daily totals while preserving progress
 * recorded before a mid-day reboot.
 */
object StepAggregation {

    data class DailyTotals(
        val steps: Int,
        val distanceMeters: Float,
        val caloriesKcal: Float
    )

    private const val MIDNIGHT_CARRYOVER_MINUTES = 30
    private const val MAX_PLAUSIBLE_STEPS_PER_MIN = 250.0
    private const val MAX_PLAUSIBLE_KCAL_PER_MIN = 30.0

    fun toDeltas(
        intervals: List<StepInterval>,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<StepInterval> {
        if (intervals.isEmpty()) return emptyList()
        val sorted = intervals.sortedBy { it.timestamp }
        val result = ArrayList<StepInterval>(sorted.size)

        var prevDay: LocalDate? = null
        var prevDayLastSteps = 0
        var prevDayLastCal = 0f

        var i = 0
        while (i < sorted.size) {
            val day = sorted[i].timestamp.atZone(zone).toLocalDate()
            var dayEnd = i + 1
            while (dayEnd < sorted.size && sorted[dayEnd].timestamp.atZone(zone).toLocalDate() == day) {
                dayEnd++
            }
            val daySamples = sorted.subList(i, dayEnd)
            val isConsecutiveDay = prevDay != null && prevDay == day.minusDays(1)
            val startIdx = findCarryoverResetIndex(
                daySamples = daySamples,
                zone = zone,
                hasPrevDay = isConsecutiveDay,
                prevDayLastSteps = prevDayLastSteps,
                prevDayLastCal = prevDayLastCal
            )

            for (k in 0 until startIdx) {
                val s = daySamples[k]
                result += StepInterval(s.timestamp, 0, 0f, 0f, s.standHours)
            }

            var prevSteps = 0
            var prevDist = 0f
            var prevCal = 0f
            for (k in startIdx until daySamples.size) {
                val s = daySamples[k]
                if (k == startIdx) {
                    val safeSteps = s.steps.coerceAtLeast(0)
                    val safeDist = s.distanceMeters.coerceAtLeast(0f)
                    val safeCal = s.caloriesKcal.coerceAtLeast(0f)
                    result += StepInterval(s.timestamp, safeSteps, safeDist, safeCal, s.standHours)
                    prevSteps = safeSteps
                    prevDist = safeDist
                    prevCal = safeCal
                } else if (s.steps < prevSteps) {
                    if (isGenuineCounterReset(daySamples, k, prevSteps, prevCal)) {
                        val safeSteps = s.steps.coerceAtLeast(0)
                        val safeDist = s.distanceMeters.coerceAtLeast(0f)
                        val safeCal = s.caloriesKcal.coerceAtLeast(0f)
                        result += StepInterval(s.timestamp, safeSteps, safeDist, safeCal, s.standHours)
                        prevSteps = safeSteps
                        prevDist = safeDist
                        prevCal = safeCal
                    } else {
                        result += StepInterval(s.timestamp, 0, 0f, 0f, s.standHours)
                    }
                } else {
                    val dSteps = s.steps - prevSteps
                    val dDist = (s.distanceMeters - prevDist).coerceAtLeast(0f)
                    val dCal = (s.caloriesKcal - prevCal).coerceAtLeast(0f)
                    result += StepInterval(s.timestamp, dSteps, dDist, dCal, s.standHours)
                    prevSteps = s.steps
                    prevDist = maxOf(prevDist, s.distanceMeters)
                    prevCal = maxOf(prevCal, s.caloriesKcal)
                }
            }

            prevDay = day
            prevDayLastSteps = prevSteps
            prevDayLastCal = prevCal
            i = dayEnd
        }
        return result
    }

    /**
     * Detects yesterday's cumulative totals leaking into the first ~30 minutes after midnight
     * before the watch resets its daily counters, returning the index of the post-reset sample.
     */
    private fun findCarryoverResetIndex(
        daySamples: List<StepInterval>,
        zone: ZoneId,
        hasPrevDay: Boolean,
        prevDayLastSteps: Int,
        prevDayLastCal: Float
    ): Int {
        if (daySamples.size < 2) return 0
        val first = daySamples[0]
        val firstTime = first.timestamp.atZone(zone).toLocalTime()
        if (firstTime.hour * 60 + firstTime.minute >= MIDNIGHT_CARRYOVER_MINUTES) return 0

        val minsSinceMidnight = (firstTime.toSecondOfDay() / 60.0).coerceAtLeast(1.0)
        val matchesPrevDay = hasPrevDay && (
            (prevDayLastSteps >= 100 && first.steps >= (prevDayLastSteps * 0.8).toInt()) ||
                (prevDayLastCal >= 20f && first.caloriesKcal >= prevDayLastCal * 0.8f)
            )
        val exceedsPhysicalRate =
            (first.steps >= 200 && first.steps > minsSinceMidnight * MAX_PLAUSIBLE_STEPS_PER_MIN) ||
                (first.caloriesKcal >= 25f && first.caloriesKcal > minsSinceMidnight * MAX_PLAUSIBLE_KCAL_PER_MIN)
        if (!matchesPrevDay && !exceedsPhysicalRate) return 0

        var carryPeakSteps = first.steps.coerceAtLeast(0)
        var carryPeakCal = first.caloriesKcal.coerceAtLeast(0f)
        for (k in 1 until daySamples.size) {
            val s = daySamples[k]
            val t = s.timestamp.atZone(zone).toLocalTime()
            val inEarlyWindow = t.hour * 60 + t.minute < MIDNIGHT_CARRYOVER_MINUTES
            val droppedClearly =
                s.steps <= (carryPeakSteps * 0.8).toInt() &&
                    (carryPeakCal < 10f || s.caloriesKcal <= carryPeakCal * 0.85f)
            val isResetToNearZero =
                (s.steps <= 20 || (carryPeakSteps >= 100 && s.steps <= (carryPeakSteps * 0.15).toInt())) &&
                    (carryPeakCal < 10f || s.caloriesKcal <= carryPeakCal * 0.15f)
            if (isResetToNearZero || (!inEarlyWindow && droppedClearly)) {
                return k
            }
            if (!inEarlyWindow) return 0
            carryPeakSteps = maxOf(carryPeakSteps, s.steps.coerceAtLeast(0))
            carryPeakCal = maxOf(carryPeakCal, s.caloriesKcal.coerceAtLeast(0f))
        }
        return 0
    }

    private fun isGenuineCounterReset(
        daySamples: List<StepInterval>,
        index: Int,
        prevSteps: Int,
        prevCal: Float
    ): Boolean {
        val s = daySamples[index]
        if (s.steps > 0 && prevSteps >= 100 && s.steps >= prevSteps / 2) return false
        if (prevCal >= 10f && s.caloriesKcal >= prevCal * 0.8f) return false

        for (k in (index + 1) until daySamples.size) {
            val next = daySamples[k]
            if (next.steps == 0 && next.caloriesKcal <= 1f) continue
            return next.steps < prevSteps
        }
        return s.steps > 0 || s.caloriesKcal > 1f
    }

    /**
     * Extracts watch-reported daily Stand hours (`0x0056` offset `16..19`) across cumulative
     * sync snapshots, preserving prior progress if a mid-day watch reset occurs. Returns null
     * only when no interval in the day carries a watch-reported stand count.
     */
    fun summarizeStandHours(
        intervals: List<StepInterval>,
        zone: ZoneId = ZoneId.systemDefault()
    ): Int? {
        val withStand = intervals.filter { it.standHours != null }.sortedBy { it.timestamp }
        if (withStand.isEmpty()) return null

        var total = 0
        var prevDay: LocalDate? = null
        var prevDayLastSteps = 0
        var prevDayLastCal = 0f

        var i = 0
        while (i < withStand.size) {
            val day = withStand[i].timestamp.atZone(zone).toLocalDate()
            var dayEnd = i + 1
            while (dayEnd < withStand.size && withStand[dayEnd].timestamp.atZone(zone).toLocalDate() == day) {
                dayEnd++
            }
            val daySamples = withStand.subList(i, dayEnd)
            val isConsecutiveDay = prevDay != null && prevDay == day.minusDays(1)
            val startIdx = findCarryoverResetIndex(
                daySamples = daySamples,
                zone = zone,
                hasPrevDay = isConsecutiveDay,
                prevDayLastSteps = prevDayLastSteps,
                prevDayLastCal = prevDayLastCal
            )

            var runMax = 0
            var prevSteps = -1
            var prevCal = 0f
            for (k in startIdx until daySamples.size) {
                val s = daySamples[k]
                val stand = s.standHours ?: 0
                if (k == startIdx) {
                    runMax = stand
                    prevSteps = s.steps.coerceAtLeast(0)
                    prevCal = s.caloriesKcal.coerceAtLeast(0f)
                } else if (s.steps < prevSteps) {
                    if (isGenuineCounterReset(daySamples, k, prevSteps, prevCal)) {
                        total += runMax
                        runMax = stand
                        prevSteps = s.steps.coerceAtLeast(0)
                        prevCal = s.caloriesKcal.coerceAtLeast(0f)
                    }
                } else {
                    runMax = maxOf(runMax, stand)
                    prevSteps = s.steps
                    prevCal = maxOf(prevCal, s.caloriesKcal)
                }
            }
            total += runMax

            prevDay = day
            prevDayLastSteps = prevSteps.coerceAtLeast(0)
            prevDayLastCal = prevCal
            i = dayEnd
        }
        return total
    }

    fun summarizeDay(
        intervals: List<StepInterval>,
        zone: ZoneId = ZoneId.systemDefault()
    ): DailyTotals {
        val deltas = toDeltas(intervals, zone)
        return DailyTotals(
            steps = deltas.sumOf { it.steps },
            distanceMeters = deltas.sumOf { it.distanceMeters.toDouble() }.toFloat(),
            caloriesKcal = deltas.sumOf { it.caloriesKcal.toDouble() }.toFloat()
        )
    }
}

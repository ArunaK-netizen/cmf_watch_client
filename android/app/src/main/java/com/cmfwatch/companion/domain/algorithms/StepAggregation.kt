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

    fun toDeltas(
        intervals: List<StepInterval>,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<StepInterval> {
        if (intervals.isEmpty()) return emptyList()
        val sorted = intervals.sortedBy { it.timestamp }
        val result = ArrayList<StepInterval>(sorted.size)

        var currentDay: LocalDate? = null
        var prevSteps = 0
        var prevDist = 0f
        var prevCal = 0f

        for (s in sorted) {
            val day = s.timestamp.atZone(zone).toLocalDate()
            if (day != currentDay || s.steps < prevSteps) {
                // First sample of a calendar day or after a mid-day watch counter reset.
                currentDay = day
                val safeSteps = s.steps.coerceAtLeast(0)
                val safeDist = s.distanceMeters.coerceAtLeast(0f)
                val safeCal = s.caloriesKcal.coerceAtLeast(0f)
                result += StepInterval(s.timestamp, safeSteps, safeDist, safeCal)
                prevSteps = safeSteps
                prevDist = safeDist
                prevCal = safeCal
            } else {
                val dSteps = s.steps - prevSteps
                val dDist = (s.distanceMeters - prevDist).coerceAtLeast(0f)
                val dCal = (s.caloriesKcal - prevCal).coerceAtLeast(0f)
                result += StepInterval(s.timestamp, dSteps, dDist, dCal)
                prevSteps = s.steps
                prevDist = maxOf(prevDist, s.distanceMeters)
                prevCal = maxOf(prevCal, s.caloriesKcal)
            }
        }
        return result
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

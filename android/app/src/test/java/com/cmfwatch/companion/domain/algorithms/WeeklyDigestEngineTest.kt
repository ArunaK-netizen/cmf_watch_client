package com.cmfwatch.companion.domain.algorithms

import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.domain.models.SleepSession
import com.cmfwatch.companion.domain.models.StepInterval
import com.cmfwatch.companion.storage.SavedWorkout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class WeeklyDigestEngineTest {

    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 12, 21)

    @Test
    fun computesWeekOverWeekDeltasSleepDebtAndBedtimeRegularity() {
        fun steps(daysAgo: Long, count: Int) = StepInterval(
            today.minusDays(daysAgo).atTime(18, 0).toInstant(zone),
            steps = count,
            distanceMeters = count * 0.7f,
            caloriesKcal = count * 0.04f
        )

        // Previous week avg steps = 6000; current week avg steps = 9000 (+50%)
        val stepList = listOf(
            steps(10, 6000),
            steps(9, 6000),
            steps(2, 8000),
            steps(1, 10000)
        )

        // 4 steady bedtimes around 23:00 (±10m) with 420m sleep vs 480m goal -> +240m debt
        val sleepList = listOf(0L, 1L, 2L, 3L).map { dAgo ->
            val wake = today.minusDays(dAgo).atTime(6, 0).toInstant(zone)
            val bed = wake.minusSeconds(7 * 3600L + (dAgo % 2) * 600L)
            SleepSession(startTime = bed, endTime = wake, totalSleepMinutes = 420, epochs = emptyList())
        }

        val curHr = (1..4).map { i ->
            HeartRateSample(today.minusDays(1).atTime(10 + i, 0).toInstant(zone), 62, "0x0053")
        }
        val prevHr = (1..4).map { i ->
            HeartRateSample(today.minusDays(9).atTime(10 + i, 0).toInstant(zone), 66, "0x0053")
        }

        val workouts = listOf(
            SavedWorkout("Outdoor Run", today.minusDays(1).atTime(7, 0).toInstant(zone), 40, 6f, 350, durationSeconds = 2400),
            SavedWorkout("Outdoor Walk", today.minusDays(9).atTime(7, 0).toInstant(zone), 25, 2f, 120, durationSeconds = 1500)
        )

        val report = WeeklyDigestEngine.compute(
            period = DigestPeriod.WEEK,
            stepIntervals = stepList,
            sleepSessions = sleepList,
            hrSamples = curHr + prevHr,
            workouts = workouts,
            sleepGoalMinutes = 480,
            today = today,
            zone = zone
        )

        assertEquals(9000, report.avgDailySteps)
        assertEquals(50, report.stepsDeltaPercent)
        assertEquals(420, report.avgSleepMinutes)
        assertEquals(240, report.sleepDebtMinutes) // (480 - 420) * 4 nights
        assertNotNull(report.bedtimeVariabilityMinutes)
        assertEquals(SleepRegularityBand.STEADY, report.regularityBand)
        assertEquals(62, report.avgRestingBpm)
        assertEquals(-4, report.restingBpmDelta)
        assertEquals(1, report.workoutCount)
        assertEquals(40, report.totalWorkoutMinutes)
        assertEquals(15, report.workoutMinutesDelta)
    }

    @Test
    fun returnsNullDeltasWhenPreviousWindowIsEmpty() {
        val stepList = listOf(
            StepInterval(today.atTime(12, 0).toInstant(zone), 5000, 3500f, 200f)
        )
        val report = WeeklyDigestEngine.compute(
            period = DigestPeriod.MONTH,
            stepIntervals = stepList,
            sleepSessions = emptyList(),
            hrSamples = emptyList(),
            workouts = emptyList(),
            sleepGoalMinutes = 480,
            today = today,
            zone = zone
        )

        assertEquals(5000, report.avgDailySteps)
        assertNull(report.stepsDeltaPercent)
        assertNull(report.avgSleepMinutes)
        assertNull(report.sleepDebtMinutes)
        assertNull(report.avgRestingBpm)
    }
}

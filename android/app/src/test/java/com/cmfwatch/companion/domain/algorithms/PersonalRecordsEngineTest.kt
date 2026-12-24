package com.cmfwatch.companion.domain.algorithms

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

class PersonalRecordsEngineTest {

    private val zone = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 12, 21)

    @Test
    fun computesStreaksAcrossYesterdayGraceAndHistoricalBest() {
        fun daySteps(daysAgo: Long, steps: Int): StepInterval {
            val ts = today.minusDays(daysAgo).atTime(18, 0).toInstant(zone)
            return StepInterval(ts, steps = steps, distanceMeters = steps * 0.75f, caloriesKcal = steps * 0.04f)
        }

        val intervals = listOf(
            // Historical 4-day streak (days 13..10 ago)
            daySteps(13, 8200),
            daySteps(12, 9100),
            daySteps(11, 10400),
            daySteps(10, 8000),
            // Gap on day 9
            daySteps(9, 3200),
            // Current 2-day streak ending yesterday (today still in progress with 4k)
            daySteps(2, 8500),
            daySteps(1, 9300),
            daySteps(0, 4100)
        )

        val report = PersonalRecordsEngine.compute(
            stepIntervals = intervals,
            workouts = emptyList(),
            sleepSessions = emptyList(),
            stepGoal = 8000,
            today = today,
            zone = zone
        )

        assertEquals(2, report.currentStepStreakDays)
        assertEquals(4, report.bestStepStreakDays)
        assertEquals(6, report.stepGoalDaysTotal)
        assertEquals(10400, report.bestStepsDay?.steps)
        assertEquals(today.minusDays(11), report.bestStepsDay?.date)
    }

    @Test
    fun excludesTreadmillAndStrengthFromDistanceAndPaceRecords() {
        val t0 = Instant.parse("2026-12-18T07:00:00Z")
        val treadmillWithNoisyDist = SavedWorkout(
            type = "Treadmill",
            sportCode = 0x26,
            startTime = t0,
            durationMinutes = 35,
            durationSeconds = 2100,
            distanceKm = 8.0f,
            caloriesKcal = 380
        )
        val outdoorRun = SavedWorkout(
            type = "Outdoor Run",
            sportCode = 0x02,
            startTime = t0.plusSeconds(86_400),
            durationMinutes = 25,
            durationSeconds = 1500,
            distanceKm = 5.0f,
            caloriesKcal = 340
        )
        val strength = SavedWorkout(
            type = "Strength Training",
            sportCode = 0x13,
            startTime = t0.plusSeconds(172_800),
            durationMinutes = 50,
            durationSeconds = 3000,
            distanceKm = 0f,
            caloriesKcal = 420
        )

        val report = PersonalRecordsEngine.compute(
            stepIntervals = emptyList(),
            workouts = listOf(treadmillWithNoisyDist, outdoorRun, strength),
            sleepSessions = emptyList(),
            stepGoal = 8000,
            today = today,
            zone = zone
        )

        assertEquals(strength, report.longestWorkout)
        assertEquals(strength, report.highestCalorieWorkout)
        assertEquals(outdoorRun, report.longestDistanceWorkout)
        assertNotNull(report.fastestPaceWorkout)
        assertEquals(outdoorRun, report.fastestPaceWorkout?.workout)
        assertEquals(300, report.fastestPaceWorkout?.paceSecPerKm) // 1500s / 5km = 300 s/km (5:00/km)
        assertEquals(5.0f, report.totalTrackedDistanceKm, 0.01f)
    }

    @Test
    fun picksBestSleepNightIncludingCombinedNaps() {
        val d1Night = SleepSession(
            startTime = Instant.parse("2026-12-19T23:00:00Z"),
            endTime = Instant.parse("2026-12-20T06:30:00Z"),
            totalSleepMinutes = 430,
            epochs = emptyList()
        )
        val d1Nap = SleepSession(
            startTime = Instant.parse("2026-12-20T14:00:00Z"),
            endTime = Instant.parse("2026-12-20T14:45:00Z"),
            totalSleepMinutes = 45,
            epochs = emptyList()
        )
        val d2Night = SleepSession(
            startTime = Instant.parse("2026-12-20T23:00:00Z"),
            endTime = Instant.parse("2026-12-21T06:40:00Z"),
            totalSleepMinutes = 450,
            epochs = emptyList()
        )

        val report = PersonalRecordsEngine.compute(
            stepIntervals = emptyList(),
            workouts = emptyList(),
            sleepSessions = listOf(d1Night, d1Nap, d2Night),
            stepGoal = 8000,
            today = today,
            zone = zone
        )

        assertEquals(475, report.bestSleepDay?.totalMinutes)
        assertEquals(LocalDate.of(2026, 12, 20), report.bestSleepDay?.date)
        assertNull(report.fastestPaceWorkout)
    }
}

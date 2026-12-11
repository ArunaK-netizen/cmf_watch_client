package com.cmfwatch.companion.domain.algorithms

import com.cmfwatch.companion.domain.models.DeviceConnectionState
import com.cmfwatch.companion.domain.models.DashboardSummary
import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.domain.models.SleepSession
import com.cmfwatch.companion.storage.SavedWorkout
import com.cmfwatch.companion.storage.UserGoals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class HealthCoachEngineTest {

    private val zone = ZoneOffset.UTC
    private val now = Instant.parse("2026-12-11T09:00:00Z")

    private fun emptySummary() = DashboardSummary(
        latestHeartRate = null,
        restingHeartRate = null,
        latestSpO2 = null,
        todaySteps = null,
        todayDistanceKm = null,
        todayCaloriesKcal = null,
        lastSleepMinutes = null,
        latestStressScore = null,
        deviceBatteryLevel = null,
        connectionState = DeviceConnectionState.DISCONNECTED,
        lastSyncedAt = null
    )

    @Test
    fun handlesEmptyTelemetryWithoutInventingScores() {
        val report = HealthCoachEngine.analyze(
            summary = emptySummary(),
            goals = UserGoals(),
            coachGoal = CoachGoal.GENERAL_FITNESS,
            daysPerWeek = 4,
            now = now,
            zone = zone
        )
        assertNull(report.score)
        assertTrue(report.insights.any { it.type == CoachInsightType.NO_RECENT_TELEMETRY })
        assertEquals(7, report.offlinePlan.size)
        assertEquals(4, report.offlinePlan.count { !it.isRestDay })
    }

    @Test
    fun computesReadinessAndAnonymizedContextWithZeroPii() {
        val sleep = SleepSession(
            startTime = Instant.parse("2026-12-10T23:00:00Z"),
            endTime = Instant.parse("2026-12-11T07:00:00Z"),
            totalSleepMinutes = 465,
            epochs = emptyList()
        )
        val workout = SavedWorkout(
            startTime = Instant.parse("2026-12-10T17:00:00Z"),
            durationMinutes = 42,
            durationSeconds = 2520,
            type = "Outdoor Run",
            distanceKm = 6.2f,
            caloriesKcal = 410,
            avgHr = 148,
            maxHr = 171,
            watchTrainingLoad = 84
        )
        val hrs = (1..10).map { i ->
            HeartRateSample(now.minusSeconds(i * 3600L), 60 + (i % 4), "0x001B")
        }
        val summary = emptySummary().copy(
            restingHeartRate = 61,
            latestHeartRate = 62,
            todaySteps = 5400,
            todayDistanceKm = 4.1f,
            todayCaloriesKcal = 320,
            lastSleepMinutes = 465,
            latestSleepSession = sleep,
            sleepSessionsAll = listOf(sleep),
            workoutsAll = listOf(workout),
            hrSamplesAll = hrs,
            deviceName = "CMF Watch Pro 2"
        )

        val report = HealthCoachEngine.analyze(
            summary = summary,
            goals = UserGoals(sleepGoalMinutes = 480),
            coachGoal = CoachGoal.ENDURANCE_5K,
            daysPerWeek = 5,
            now = now,
            zone = zone
        )
        assertNotNull(report.score)
        assertTrue(report.score!! in 60..100)
        assertEquals(5, report.offlinePlan.count { !it.isRestDay })

        val batch = HealthCoachEngine.offlinePlanAsCalendarBatch(
            plan = report.offlinePlan,
            today = now.atZone(zone).toLocalDate()
        )
        val events = com.cmfwatch.companion.coach.CoachCalendarReducer.applyBatch(emptyList(), batch)
        assertEquals(7, events.size)

        val json = HealthCoachEngine.buildAnonymizedContextJson(
            summary = summary,
            goals = UserGoals(),
            report = report,
            coachGoal = CoachGoal.ENDURANCE_5K,
            daysPerWeek = 5,
            languageTag = "fr",
            calendarEvents = events,
            now = now,
            zone = zone
        )
        assertTrue(json.contains("\"response_language\": \"fr\""))
        assertTrue(json.contains("\"Outdoor Run\""))
        assertTrue(json.contains("\"calendar_events\""))
        assertTrue(json.contains("2026-12-11"))
        assertFalse(json.contains("latitude"))
        assertFalse(json.contains("longitude"))
    }
}

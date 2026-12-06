package com.cmfwatch.companion.domain.algorithms

import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.domain.models.StepInterval
import com.cmfwatch.companion.storage.SavedWorkout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class HeartAnomalyDetectorTest {

    private val now: Instant = Instant.parse("2026-12-06T15:00:00Z")

    @Test
    fun ignoresWorkoutAndActiveStepHighHeartRate() {
        val baseline = (1..8).map { idx ->
            HeartRateSample(now.minusSeconds((idx + 20) * 3600L), 64, "0x0053")
        }
        val workoutHr = HeartRateSample(now.minusSeconds(2 * 3600L), 168, "0x00E0")
        val walkingHighHr = HeartRateSample(now.minusSeconds(5 * 3600L), 132, "0x0053")
        val workout = SavedWorkout(
            startTime = now.minusSeconds(2 * 3600L + 300),
            durationMinutes = 30,
            durationSeconds = 1800,
            caloriesKcal = 250,
            distanceKm = 5f,
            type = "Outdoor Running",
            sportCode = 1
        )
        val steps = listOf(
            StepInterval(timestamp = now.minusSeconds(5 * 3600L), steps = 420, distanceMeters = 320f, caloriesKcal = 18f)
        )

        val report = HeartAnomalyDetector.analyze(
            hrSamples = baseline + workoutHr + walkingHighHr,
            stepIntervals = steps,
            workouts = listOf(workout),
            now = now,
            zone = ZoneOffset.UTC
        )

        assertEquals(HeartAnomalyStatus.NORMAL, report.status)
        assertTrue(report.recentEvents.isEmpty())
    }

    @Test
    fun flagsSustainedHighRestingHeartRateWhenInactive() {
        val baseline = (1..10).map { idx ->
            HeartRateSample(now.minusSeconds((idx + 12) * 3600L), 65, "0x0053")
        }
        val idleSpike1 = HeartRateSample(now.minusSeconds(1800L), 118, "0x0053")
        val idleSpike2 = HeartRateSample(now.minusSeconds(1200L), 124, "0x0053")

        val report = HeartAnomalyDetector.analyze(
            hrSamples = baseline + idleSpike1 + idleSpike2,
            stepIntervals = emptyList(),
            workouts = emptyList(),
            now = now,
            zone = ZoneOffset.UTC
        )

        assertEquals(HeartAnomalyStatus.ATTENTION, report.status)
        assertEquals(1, report.recentEvents.size)
        assertEquals(HeartAnomalyKind.HIGH_AT_REST, report.recentEvents.first().kind)
        assertEquals(124, report.recentEvents.first().bpm)
    }

    @Test
    fun reportsCollectingBaselineWhenTooFewQuietChecks() {
        val few = listOf(
            HeartRateSample(now.minusSeconds(3600L), 68, "0x0053"),
            HeartRateSample(now.minusSeconds(7200L), 70, "0x0053")
        )

        val report = HeartAnomalyDetector.analyze(
            hrSamples = few,
            stepIntervals = emptyList(),
            workouts = emptyList(),
            now = now,
            zone = ZoneOffset.UTC
        )

        assertEquals(HeartAnomalyStatus.COLLECTING_BASELINE, report.status)
    }
}

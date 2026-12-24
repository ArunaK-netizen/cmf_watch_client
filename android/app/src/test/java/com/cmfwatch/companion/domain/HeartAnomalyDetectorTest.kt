package com.cmfwatch.companion.domain.algorithms

import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.domain.models.SleepSession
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

    @Test
    fun separatesAwakeAndSleepBaselinesAndExcludesPostWorkoutRecovery() {
        val sleepStart = now.minusSeconds(12 * 3600L)
        val sleepEnd = now.minusSeconds(4 * 3600L)
        val sleep = SleepSession(startTime = sleepStart, endTime = sleepEnd, totalSleepMinutes = 480, epochs = emptyList())

        // 8 sleeping readings around 48 bpm + 6 awake quiet readings around 72 bpm
        val sleepSamples = (1..8).map { i ->
            HeartRateSample(sleepStart.plusSeconds(i * 1800L), 48, "0x0053")
        }
        val awakeSamples = (1..6).map { i ->
            HeartRateSample(now.minusSeconds((24 + i) * 3600L), 72, "0x0053")
        }

        // Hard 30m workout ending 18 min ago -> 114 bpm recovery sample 18 min after end must be excluded
        val workoutStart = now.minusSeconds(48 * 60L)
        val workout = SavedWorkout(
            startTime = workoutStart,
            durationMinutes = 30,
            durationSeconds = 1800,
            caloriesKcal = 320,
            distanceKm = 5.2f,
            type = "Outdoor Run",
            sportCode = 0x02,
            avgHr = 158,
            maxHr = 176
        )
        val recoverySample = HeartRateSample(now.minusSeconds(10 * 60L), 118, "0x0053")
        val recoverySample2 = HeartRateSample(now.minusSeconds(6 * 60L), 112, "0x0053")

        val report = HeartAnomalyDetector.analyze(
            hrSamples = sleepSamples + awakeSamples + recoverySample + recoverySample2,
            stepIntervals = emptyList(),
            workouts = listOf(workout),
            sleepSessions = listOf(sleep),
            now = now,
            zone = ZoneOffset.UTC
        )

        assertEquals(72, report.awakeBaselineBpm)
        assertEquals(48, report.sleepBaselineBpm)
        assertEquals(HeartAnomalyStatus.NORMAL, report.status)
        assertTrue(report.recentEvents.isEmpty())
    }

    @Test
    fun sensitivityControlsSpikeThresholdAndDismissalClearsAttentionStatus() {
        val baseline = (1..8).map { i ->
            HeartRateSample(now.minusSeconds((i + 10) * 3600L), 68, "0x0053")
        }
        val mild1 = HeartRateSample(now.minusSeconds(1800L), 101, "0x0053")
        val mild2 = HeartRateSample(now.minusSeconds(1500L), 102, "0x0053")

        val balanced = HeartAnomalyDetector.analyze(
            hrSamples = baseline + mild1 + mild2,
            stepIntervals = emptyList(),
            workouts = emptyList(),
            now = now,
            zone = ZoneOffset.UTC,
            sensitivity = HeartAnomalySensitivity.BALANCED
        )
        assertEquals(HeartAnomalyStatus.NORMAL, balanced.status)

        val sensitive = HeartAnomalyDetector.analyze(
            hrSamples = baseline + mild1 + mild2,
            stepIntervals = emptyList(),
            workouts = emptyList(),
            now = now,
            zone = ZoneOffset.UTC,
            sensitivity = HeartAnomalySensitivity.SENSITIVE
        )
        assertEquals(HeartAnomalyStatus.ATTENTION, sensitive.status)
        assertEquals(1, sensitive.recentEvents.size)

        val eventKey = sensitive.recentEvents.first().key
        val dismissed = HeartAnomalyDetector.analyze(
            hrSamples = baseline + mild1 + mild2,
            stepIntervals = emptyList(),
            workouts = emptyList(),
            now = now,
            zone = ZoneOffset.UTC,
            sensitivity = HeartAnomalySensitivity.SENSITIVE,
            dismissedEventKeys = setOf(eventKey)
        )
        assertEquals(HeartAnomalyStatus.NORMAL, dismissed.status)
        assertTrue(dismissed.recentEvents.isEmpty())
        assertEquals(1, dismissed.dismissedEvents.size)
    }
}

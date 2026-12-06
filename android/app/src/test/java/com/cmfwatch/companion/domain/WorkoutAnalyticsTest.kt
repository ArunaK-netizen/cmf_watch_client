package com.cmfwatch.companion.domain

import com.cmfwatch.companion.domain.algorithms.HrZone
import com.cmfwatch.companion.domain.algorithms.WorkoutAnalytics
import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.ble.TelemetryDecoders
import com.cmfwatch.companion.storage.SavedWorkout
import com.cmfwatch.companion.storage.repairLegacyWorkout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class WorkoutAnalyticsTest {

    @Test
    fun `watch only overview aggregates only watch reported values`() {
        val zone = ZoneId.of("UTC")
        val today = LocalDate.parse("2026-03-10")
        val now = today.atTime(12, 0).atZone(zone).toInstant()
        val workout = SavedWorkout(
            type = "Outdoor Cycling",
            startTime = today.minusDays(1).atTime(18, 0).atZone(zone).toInstant(),
            durationMinutes = 30,
            distanceKm = 8f,
            caloriesKcal = 200,
            watchTrainingLoad = 23
        )
        val vitality = TelemetryDecoders.WatchVitalityReading(
            date = today,
            totalScore = 17,
            lowScore = 5,
            moderateScore = 7,
            highScore = 5,
            lowMinutes = 10,
            moderateMinutes = 20,
            highMinutes = 5
        )

        val overview = WorkoutAnalytics.buildWatchOnlyFitnessOverview(
            workouts = listOf(workout),
            vitalityDays = listOf(vitality),
            now = now,
            zone = zone
        )!!

        assertEquals(17, overview.todayActiveScore)
        assertEquals(17, overview.sevenDayActiveScore)
        assertEquals(23, overview.sevenDayTrainingLoad)
        assertEquals(0, overview.todayTrainingLoad)
        assertEquals("Watch reported", overview.loadStatusLabel)
        assertNull(overview.remainingRecoveryHours)
        assertTrue(overview.hasWatchActiveScore)
        assertTrue(overview.hasWatchTrainingLoad)
        assertTrue(overview.dailySeries.last().hasWatchActiveScore)
        assertTrue(overview.dailySeries[overview.dailySeries.lastIndex - 1].hasWatchTrainingLoad)
        assertFalse(overview.dailySeries.last().hasWatchTrainingLoad)
        assertFalse(overview.dailySeries[overview.dailySeries.lastIndex - 1].hasWatchActiveScore)
    }

    @Test
    fun `watch only overview is absent without watch sourced metrics`() {
        val overview = WorkoutAnalytics.buildWatchOnlyFitnessOverview(
            workouts = listOf(
                SavedWorkout(
                    type = "Outdoor Cycling",
                    startTime = Instant.parse("2026-03-09T18:00:00Z"),
                    durationMinutes = 30,
                    distanceKm = 8f,
                    caloriesKcal = 200
                )
            ),
            vitalityDays = emptyList(),
            now = Instant.parse("2026-03-10T12:00:00Z"),
            zone = ZoneId.of("UTC")
        )

        assertNull(overview)
    }

    @Test
    fun `analyzePhysiology returns null when workout window has no HR samples`() {
        val start = Instant.parse("2026-12-03T12:11:00Z")
        val workout = SavedWorkout(
            type = "Free Training",
            startTime = start,
            durationMinutes = 1,
            distanceKm = 0f,
            caloriesKcal = 5,
            avgHr = 89,
            maxHr = 0,
            durationSeconds = 95,
            sportCode = 95
        )
        val unrelatedHr = listOf(HeartRateSample(start.minusSeconds(120), 82, "0x0053"))

        assertNull(WorkoutAnalytics.analyzePhysiology(workout, unrelatedHr))
    }

    @Test
    fun `free training low HR session registers zero across all five zones and zero load`() {
        val start = Instant.parse("2026-12-03T12:11:00Z")
        val workout = SavedWorkout(
            type = "Free Training",
            startTime = start,
            durationMinutes = 1,
            distanceKm = 0f,
            caloriesKcal = 5,
            avgHr = 89,
            maxHr = 100,
            durationSeconds = 95,
            sportCode = 95
        )
        val samples = (0..90 step 10).map { offset ->
            HeartRateSample(start.plusSeconds(offset.toLong()), if (offset >= 70) 100 else 87, "0x00E0")
        }

        val result = WorkoutAnalytics.analyzePhysiology(workout, samples, restingHeartRate = 68)
        assertNotNull(result)
        result!!
        HrZone.entries.forEach { zone ->
            assertEquals("Expected 0 sec for $zone", 0, result.zoneSeconds[zone])
        }
        assertEquals(0, result.trainingLoad)
        assertEquals(0.0, result.recoveryHours!!, 0.01)
        assertEquals(0, result.activeScore)
    }

    @Test
    fun `watch reported training load and warmup override estimation even without HR samples`() {
        val start = Instant.parse("2026-12-03T16:03:00Z")
        val soccer = SavedWorkout(
            type = "Soccer",
            startTime = start,
            durationMinutes = 12,
            distanceKm = 0f,
            caloriesKcal = 51,
            avgHr = 95,
            durationSeconds = 749,
            sportCode = 7,
            watchTrainingLoad = 1,
            watchWarmupMinutes = 4
        )
        val result = WorkoutAnalytics.analyzePhysiology(soccer, emptyList())!!
        assertEquals(240, result.zoneSeconds[HrZone.WARMUP])
        assertNull(result.zoneSeconds[HrZone.FAT_BURNING])
        assertEquals(1, result.trainingLoad)
        assertNull(result.recoveryHours)
        assertNull(result.activeScore)
        assertTrue(result.warmupFromWatch)
        assertTrue(result.trainingLoadFromWatch)
    }

    @Test
    fun `cricket brief warmup session registers warmup zone and zero training load`() {
        val start = Instant.parse("2026-12-03T11:45:00Z")
        val workout = SavedWorkout(
            type = "Cricket",
            startTime = start,
            durationMinutes = 2,
            distanceKm = 0f,
            caloriesKcal = 10,
            avgHr = 101,
            maxHr = 114,
            durationSeconds = 132,
            sportCode = 110
        )
        // First ~70s below 101 bpm, final ~60s between 106..114 bpm -> ~1m warmup.
        val samples = (0..120 step 10).map { offset ->
            val bpm = if (offset < 70) 93 else 110
            HeartRateSample(start.plusSeconds(offset.toLong()), bpm, "0x00E0")
        }

        val result = WorkoutAnalytics.analyzePhysiology(workout, samples, restingHeartRate = 68)
        assertNotNull(result)
        result!!
        assertTrue((result.zoneSeconds[HrZone.WARMUP] ?: 0) in 45..75)
        assertEquals(0, result.zoneSeconds[HrZone.FAT_BURNING])
        assertEquals(0, result.zoneSeconds[HrZone.AEROBIC])
        assertEquals(0, result.trainingLoad)
        assertEquals(0.0, result.recoveryHours!!, 0.01)
        assertEquals(0, result.activeScore)
    }

    @Test
    fun `sustained aerobic and anaerobic run produces load, recovery hours, and active score`() {
        val start = Instant.parse("2026-12-03T07:00:00Z")
        val workout = SavedWorkout(
            type = "Outdoor Run",
            startTime = start,
            durationMinutes = 30,
            distanceKm = 5.0f,
            caloriesKcal = 320,
            durationSeconds = 1800,
            sportCode = 1
        )
        // 10m Fat Burning (132 bpm), 15m Aerobic (152 bpm), 5m Anaerobic (168 bpm)
        val samples = (0 until 1800 step 30).map { offset ->
            val bpm = when {
                offset < 600 -> 132
                offset < 1500 -> 152
                else -> 168
            }
            HeartRateSample(start.plusSeconds(offset.toLong()), bpm, "0x00E0")
        }

        val result = WorkoutAnalytics.analyzePhysiology(workout, samples, restingHeartRate = 62)
        assertNotNull(result)
        result!!
        assertTrue((result.zoneSeconds[HrZone.FAT_BURNING] ?: 0) > 400)
        assertTrue((result.zoneSeconds[HrZone.AEROBIC] ?: 0) > 700)
        assertTrue((result.zoneSeconds[HrZone.ANAEROBIC] ?: 0) > 200)
        assertTrue((result.trainingLoad ?: 0) >= 30)
        assertTrue((result.recoveryHours ?: 0.0) >= 5.0)
        assertTrue((result.activeScore ?: 0) >= 40)
    }

    @Test
    fun `repairLegacyWorkout recovers calories from legacy distanceKm on non-distance sports`() {
        val freeTraining = SavedWorkout(
            type = "Free Training",
            startTime = Instant.parse("2026-12-03T12:11:00Z"),
            durationMinutes = 1,
            distanceKm = 0.005f,
            caloriesKcal = 0,
            durationSeconds = 95,
            sportCode = 95
        )
        val repairedFree = repairLegacyWorkout(freeTraining)
        assertEquals(5, repairedFree.caloriesKcal)
        assertEquals(0f, repairedFree.distanceKm, 0.0001f)
        assertEquals(0, repairedFree.avgPaceSec)

        val cricket = SavedWorkout(
            type = "Cricket",
            startTime = Instant.parse("2026-12-03T11:21:00Z"),
            durationMinutes = 2,
            distanceKm = 0.003f,
            caloriesKcal = 0,
            durationSeconds = 144,
            sportCode = -1
        )
        val repairedCricket = repairLegacyWorkout(cricket)
        assertEquals(3, repairedCricket.caloriesKcal)
        assertEquals(0f, repairedCricket.distanceKm, 0.0001f)

        val run = SavedWorkout(
            type = "Outdoor Run",
            startTime = Instant.parse("2026-12-03T07:00:00Z"),
            durationMinutes = 30,
            distanceKm = 5.12f,
            caloriesKcal = 310,
            avgPaceSec = 351,
            durationSeconds = 1800,
            sportCode = 1
        )
        assertEquals(run, repairLegacyWorkout(run))
    }

    @Test
    fun `formatHrCaption reflects actual time of day rather than hardcoding Overnight`() {
        val zone = java.time.ZoneId.of("UTC")
        val afternoonFloor = HeartRateSample(Instant.parse("2026-12-03T14:22:00Z"), 58, "0x0053")
        assertEquals(
            "14:22 · Afternoon",
            com.cmfwatch.companion.ui.health.formatHrCaption(afternoonFloor, emptyList(), isFloor = true, zone = zone)
        )

        val nightFloor = HeartRateSample(Instant.parse("2026-12-03T03:15:00Z"), 54, "0x0053")
        assertEquals(
            "03:15 · Overnight",
            com.cmfwatch.companion.ui.health.formatHrCaption(nightFloor, emptyList(), isFloor = true, zone = zone)
        )

        val peakWorkout = SavedWorkout(
            type = "Football",
            startTime = Instant.parse("2026-12-03T16:03:00Z"),
            durationMinutes = 12,
            distanceKm = 0f,
            caloriesKcal = 51,
            durationSeconds = 749,
            sportCode = 7
        )
        val peakSample = HeartRateSample(Instant.parse("2026-12-03T16:11:00Z"), 138, "0x00E0")
        assertEquals(
            "16:11 · Football",
            com.cmfwatch.companion.ui.health.formatHrCaption(peakSample, listOf(peakWorkout), isFloor = false, zone = zone)
        )
    }

    @Test
    fun `gpsForWorkout returns only track coordinates inside the workout window`() {
        val start = Instant.parse("2026-12-03T07:00:00Z")
        val run = SavedWorkout(
            type = "Outdoor Run",
            startTime = start,
            durationMinutes = 10,
            distanceKm = 2.0f,
            caloriesKcal = 120,
            durationSeconds = 600,
            sportCode = 2,
            hasGps = true
        )
        val pts = listOf(
            com.cmfwatch.companion.domain.models.WorkoutGpsPoint(start.minusSeconds(120), 12.9, 77.5),
            com.cmfwatch.companion.domain.models.WorkoutGpsPoint(start.plusSeconds(10), 12.9716, 77.5946),
            com.cmfwatch.companion.domain.models.WorkoutGpsPoint(start.plusSeconds(590), 12.9750, 77.5980),
            com.cmfwatch.companion.domain.models.WorkoutGpsPoint(start.plusSeconds(900), 12.98, 77.6)
        )
        val matched = WorkoutAnalytics.gpsForWorkout(run, pts)
        assertEquals(2, matched.size)
        assertEquals(12.9716, matched.first().latitude, 1e-5)
        assertEquals(12.9750, matched.last().latitude, 1e-5)
    }

    @Test
    fun `buildFitnessOverview combines workouts and watch vitality without fabricating missing days`() {
        val zone = java.time.ZoneOffset.UTC
        val now = Instant.parse("2026-12-05T10:00:00Z")
        assertNull(WorkoutAnalytics.buildFitnessOverview(emptyList(), emptyList(), null, emptyList(), now, zone))

        val start = Instant.parse("2026-12-05T07:00:00Z")
        val workout = SavedWorkout(
            type = "Outdoor Run",
            startTime = start,
            durationMinutes = 25,
            distanceKm = 4.2f,
            caloriesKcal = 260,
            durationSeconds = 1500,
            sportCode = 2,
            watchTrainingLoad = 48
        )
        val yesterdayVitality = com.cmfwatch.companion.ble.TelemetryDecoders.WatchVitalityReading(
            date = java.time.LocalDate.of(2026, 12, 4),
            totalScore = 24,
            lowScore = 6,
            moderateScore = 10,
            highScore = 8,
            lowMinutes = 12,
            moderateMinutes = 10,
            highMinutes = 5
        )
        val samples = (0 until 1500 step 30).map { HeartRateSample(start.plusSeconds(it.toLong()), 155, "0x00E0") }

        val overview = WorkoutAnalytics.buildFitnessOverview(
            workouts = listOf(workout),
            hrSamples = samples,
            restingHeartRate = 60,
            vitalityDays = listOf(yesterdayVitality),
            now = now,
            zone = zone
        )
        assertNotNull(overview)
        overview!!
        assertEquals(7, overview.dailySeries.size)
        assertEquals(48, overview.todayTrainingLoad)
        assertEquals(48, overview.sevenDayTrainingLoad)
        assertTrue(overview.sevenDayActiveScore >= 24 + overview.todayActiveScore)
        assertTrue(overview.fromWatchVitality)
        assertNotNull(overview.remainingRecoveryHours)
    }

    @Test
    fun `analyzePhysiology maps all five watch HR zones and recovery minutes directly`() {
        val workout = SavedWorkout(
            type = "Outdoor Cycling",
            startTime = Instant.parse("2026-12-05T14:04:00Z"),
            durationMinutes = 50,
            distanceKm = 23.88f,
            caloriesKcal = 138,
            avgHr = 86,
            durationSeconds = 3005,
            sportCode = 5,
            watchTrainingLoad = 0,
            watchWarmupMinutes = 0,
            watchAvgSpeedKmh = 37.51f,
            watchAerobicEffect = 0f,
            watchAnaerobicEffect = 0f,
            watchRecoveryMinutes = 0,
            watchHrZoneMinutes = listOf(0, 0, 0, 0, 0)
        )
        val result = WorkoutAnalytics.analyzePhysiology(workout, emptyList())!!
        assertTrue(result.zonesFromWatch)
        assertTrue(result.recoveryFromWatch)
        assertTrue(result.trainingLoadFromWatch)
        assertEquals(0, result.trainingLoad)
        assertEquals(0.0, result.recoveryHours!!, 0.01)
        HrZone.entries.forEach { zone ->
            assertEquals(0, result.zoneSeconds[zone])
        }
    }
}

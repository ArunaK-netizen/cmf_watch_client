package com.cmfwatch.companion.health

import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import com.cmfwatch.companion.domain.models.CmfSport
import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.domain.models.SleepEpoch
import com.cmfwatch.companion.domain.models.SleepSession
import com.cmfwatch.companion.domain.models.SleepStage
import com.cmfwatch.companion.domain.models.SpO2Sample
import com.cmfwatch.companion.domain.models.StepInterval
import com.cmfwatch.companion.storage.SavedWorkout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class HealthConnectMapperTest {

    private val zone = ZoneOffset.UTC

    @Test
    fun mapsSportsAndRespectsTracksDistanceForWorkouts() {
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_RUNNING, HealthConnectMapper.mapSportToExerciseType(CmfSport.OUTDOOR_RUN))
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL, HealthConnectMapper.mapSportToExerciseType(CmfSport.TREADMILL))
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_CRICKET, HealthConnectMapper.mapSportToExerciseType(CmfSport.CRICKET))
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_YOGA, HealthConnectMapper.mapSportToExerciseType(CmfSport.YOGA))

        val base = Instant.parse("2026-12-10T08:00:00Z")
        val run = SavedWorkout("Outdoor Run", base, 30, 5.2f, 340, sportCode = CmfSport.OUTDOOR_RUN.id)
        val treadmill = SavedWorkout("Treadmill", base.plusSeconds(7200), 25, 3.1f, 260, sportCode = CmfSport.TREADMILL.id)

        assertTrue(HealthConnectMapper.shouldIncludeWorkoutDistance(run))
        assertFalse(HealthConnectMapper.shouldIncludeWorkoutDistance(treadmill))

        val runRecords = HealthConnectMapper.buildWorkoutRecords(listOf(run), "Watch Pro 2", zone)
        assertTrue(runRecords.any { it is ExerciseSessionRecord && it.exerciseType == ExerciseSessionRecord.EXERCISE_TYPE_RUNNING })
        assertTrue(runRecords.any { it is TotalCaloriesBurnedRecord && it.energy.inKilocalories == 340.0 })
        assertTrue(runRecords.any { it is DistanceRecord && kotlin.math.abs(it.distance.inMeters - 5200.0) < 0.1 })

        val treadmillRecords = HealthConnectMapper.buildWorkoutRecords(listOf(treadmill), "Watch Pro 2", zone)
        assertTrue(treadmillRecords.any { it is ExerciseSessionRecord && it.exerciseType == ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL })
        assertFalse(treadmillRecords.any { it is DistanceRecord })
    }

    @Test
    fun aggregatesCumulativeDailyStepsWithoutDoubleCounting() {
        val t1 = Instant.parse("2026-12-10T09:00:00Z")
        val t2 = Instant.parse("2026-12-10T12:00:00Z")
        val t3 = Instant.parse("2026-12-10T18:00:00Z")
        // Cumulative snapshots for the same day
        val intervals = listOf(
            StepInterval(t1, 1500, 1100f, 60f),
            StepInterval(t2, 4200, 3100f, 175f),
            StepInterval(t3, 6800, 5000f, 290f)
        )
        val records = HealthConnectMapper.buildDailyStepAndCalorieRecords(intervals, "Watch Pro 2", zone)
        val stepRecord = records.filterIsInstance<StepsRecord>().single()
        val calRecord = records.filterIsInstance<TotalCaloriesBurnedRecord>().single()

        assertEquals(6800L, stepRecord.count)
        assertEquals(290.0, calRecord.energy.inKilocalories, 0.5)
        assertEquals("cmf-steps-2026-12-10", stepRecord.metadata.clientRecordId)
    }

    @Test
    fun mapsSleepSessionsIncludingNapsAndSpo2AndHr() {
        val napStart = Instant.parse("2026-12-10T14:00:00Z")
        val nap = SleepSession(
            startTime = napStart,
            endTime = napStart.plusSeconds(45 * 60L),
            totalSleepMinutes = 40,
            epochs = listOf(
                SleepEpoch(SleepStage.LIGHT, napStart, 25),
                SleepEpoch(SleepStage.DEEP, napStart.plusSeconds(25 * 60L), 15),
                SleepEpoch(SleepStage.AWAKE, napStart.plusSeconds(40 * 60L), 5)
            )
        )
        val sleepRec = HealthConnectMapper.buildSleepRecords(listOf(nap), "Watch Pro 2", zone).single()
        assertEquals("CMF Nap", sleepRec.title)
        assertEquals(3, sleepRec.stages.size)
        assertEquals(SleepSessionRecord.STAGE_TYPE_DEEP, sleepRec.stages[1].stage)
        assertEquals("cmf-sleep-${napStart.epochSecond}", sleepRec.metadata.clientRecordId)

        val hr = HealthConnectMapper.buildHeartRateRecords(
            listOf(
                HeartRateSample(napStart, 62, "0x0058"),
                HeartRateSample(napStart, 62, "0x0058"), // duplicate timestamp
                HeartRateSample(napStart.plusSeconds(60), 250, "0x0058") // invalid out-of-range
            ),
            "Watch Pro 2",
            zone
        )
        assertEquals(1, hr.single().samples.size)

        val spo2 = HealthConnectMapper.buildSpO2Records(
            listOf(SpO2Sample(napStart, 98), SpO2Sample(napStart.plusSeconds(60), 50)),
            "Watch Pro 2",
            zone
        )
        assertEquals(1, spo2.size)
        assertEquals(98.0, spo2.single().percentage.value, 0.01)
    }
}

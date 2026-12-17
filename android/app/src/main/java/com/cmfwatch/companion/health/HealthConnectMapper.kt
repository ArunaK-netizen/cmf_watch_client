package com.cmfwatch.companion.health

import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Length
import androidx.health.connect.client.units.Percentage
import com.cmfwatch.companion.domain.algorithms.StepAggregation
import com.cmfwatch.companion.domain.models.CmfSport
import com.cmfwatch.companion.domain.models.HeartRateSample
import com.cmfwatch.companion.domain.models.SleepSession
import com.cmfwatch.companion.domain.models.SleepStage
import com.cmfwatch.companion.domain.models.SpO2Sample
import com.cmfwatch.companion.domain.models.StepInterval
import com.cmfwatch.companion.storage.SavedWorkout
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToLong

/**
 * Pure mappers transforming CMF Watch telemetry into deterministic Android Health Connect records
 * with stable `clientRecordId` keys so repeated syncs upsert rather than duplicate history.
 */
object HealthConnectMapper {

    private fun watchDevice(modelName: String?): Device = Device(
        manufacturer = "CMF by Nothing",
        model = modelName?.takeIf { it.isNotBlank() } ?: "CMF Watch Pro 2",
        type = Device.TYPE_WATCH
    )

    private fun meta(modelName: String?, clientId: String, version: Long = 1L): Metadata =
        Metadata.autoRecorded(
            device = watchDevice(modelName),
            clientRecordId = clientId,
            clientRecordVersion = version
        )

    fun resolveSport(workout: SavedWorkout): CmfSport =
        if (workout.sportCode >= 0) CmfSport.fromId(workout.sportCode) else CmfSport.fromName(workout.type)

    fun shouldIncludeWorkoutDistance(workout: SavedWorkout): Boolean =
        resolveSport(workout).tracksDistance && workout.distanceKm > 0f

    fun mapSportToExerciseType(sport: CmfSport): Int = when (sport) {
        CmfSport.OUTDOOR_RUN, CmfSport.CROSS_COUNTRY_RUNNING, CmfSport.TRACK_AND_FIELD ->
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING
        CmfSport.INDOOR_RUN, CmfSport.TREADMILL ->
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL
        CmfSport.OUTDOOR_WALK, CmfSport.INDOOR_WALK ->
            ExerciseSessionRecord.EXERCISE_TYPE_WALKING
        CmfSport.MOUNTAIN_HIKE, CmfSport.HIKING ->
            ExerciseSessionRecord.EXERCISE_TYPE_HIKING
        CmfSport.OUTDOOR_CYCLE, CmfSport.HAND_CYCLING ->
            ExerciseSessionRecord.EXERCISE_TYPE_BIKING
        CmfSport.INDOOR_CYCLE, CmfSport.DYNAMIC_CYCLE ->
            ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY
        CmfSport.STRENGTH_TRAINING, CmfSport.DUMBBELL, CmfSport.SMITH_MACHINE,
        CmfSport.CORE_TRAINING, CmfSport.FREE_TRAINING, CmfSport.CROSSFIT,
        CmfSport.FUNCTIONAL_TRAINING, CmfSport.PHYSICAL_TRAINING ->
            ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING
        CmfSport.HIIT, CmfSport.CROSS_TRAINER, CmfSport.BATTLE_ROPE ->
            ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING
        CmfSport.YOGA, CmfSport.MIND_AND_BODY ->
            ExerciseSessionRecord.EXERCISE_TYPE_YOGA
        CmfSport.PILATES ->
            ExerciseSessionRecord.EXERCISE_TYPE_PILATES
        CmfSport.ROWER ->
            ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE
        CmfSport.STAIR_STEPPER, CmfSport.STAIRS ->
            ExerciseSessionRecord.EXERCISE_TYPE_STAIR_CLIMBING_MACHINE
        CmfSport.BOXING, CmfSport.KICKBOXING ->
            ExerciseSessionRecord.EXERCISE_TYPE_BOXING
        CmfSport.MARTIAL_ARTS, CmfSport.TAEKWONDO, CmfSport.KARATE,
        CmfSport.TAI_CHI, CmfSport.WRESTLING, CmfSport.KENDO ->
            ExerciseSessionRecord.EXERCISE_TYPE_MARTIAL_ARTS
        CmfSport.BADMINTON -> ExerciseSessionRecord.EXERCISE_TYPE_BADMINTON
        CmfSport.TENNIS -> ExerciseSessionRecord.EXERCISE_TYPE_TENNIS
        CmfSport.TABLE_TENNIS -> ExerciseSessionRecord.EXERCISE_TYPE_TABLE_TENNIS
        CmfSport.CRICKET -> ExerciseSessionRecord.EXERCISE_TYPE_CRICKET
        CmfSport.FOOTBALL, CmfSport.BEACH_SOCCER -> ExerciseSessionRecord.EXERCISE_TYPE_SOCCER
        CmfSport.BASKETBALL -> ExerciseSessionRecord.EXERCISE_TYPE_BASKETBALL
        CmfSport.VOLLEYBALL, CmfSport.BEACH_VOLLEYBALL -> ExerciseSessionRecord.EXERCISE_TYPE_VOLLEYBALL
        CmfSport.BASEBALL -> ExerciseSessionRecord.EXERCISE_TYPE_BASEBALL
        CmfSport.SOFTBALL -> ExerciseSessionRecord.EXERCISE_TYPE_SOFTBALL
        CmfSport.GOLF -> ExerciseSessionRecord.EXERCISE_TYPE_GOLF
        CmfSport.RUGBY -> ExerciseSessionRecord.EXERCISE_TYPE_RUGBY
        CmfSport.SQUASH -> ExerciseSessionRecord.EXERCISE_TYPE_SQUASH
        CmfSport.BELLY_DANCE, CmfSport.JAZZ_DANCE, CmfSport.LATIN_DANCE,
        CmfSport.BALLET, CmfSport.STREET_DANCE, CmfSport.ZUMBA, CmfSport.OTHER_DANCE ->
            ExerciseSessionRecord.EXERCISE_TYPE_DANCING
        CmfSport.SKIING, CmfSport.CROSS_COUNTRY_SKIING -> ExerciseSessionRecord.EXERCISE_TYPE_SKIING
        CmfSport.SNOWBOARDING -> ExerciseSessionRecord.EXERCISE_TYPE_SNOWBOARDING
        CmfSport.SKATING, CmfSport.ROLLER_SKATING, CmfSport.ICE_HOCKEY -> ExerciseSessionRecord.EXERCISE_TYPE_SKATING
        CmfSport.ROCK_CLIMBING -> ExerciseSessionRecord.EXERCISE_TYPE_ROCK_CLIMBING
        CmfSport.SURFING -> ExerciseSessionRecord.EXERCISE_TYPE_SURFING
        CmfSport.SAILING -> ExerciseSessionRecord.EXERCISE_TYPE_SAILING
        CmfSport.GYMNASTICS -> ExerciseSessionRecord.EXERCISE_TYPE_GYMNASTICS
        CmfSport.JUMP_ROPE, CmfSport.COOLDOWN, CmfSport.FLEXIBILITY -> ExerciseSessionRecord.EXERCISE_TYPE_CALISTHENICS
        else -> ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT
    }

    fun mapSleepStage(stage: SleepStage): Int = when (stage) {
        SleepStage.DEEP -> SleepSessionRecord.STAGE_TYPE_DEEP
        SleepStage.LIGHT -> SleepSessionRecord.STAGE_TYPE_LIGHT
        SleepStage.REM -> SleepSessionRecord.STAGE_TYPE_REM
        SleepStage.AWAKE -> SleepSessionRecord.STAGE_TYPE_AWAKE
    }

    fun buildDailyStepAndCalorieRecords(
        intervals: List<StepInterval>,
        modelName: String?,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<Record> {
        if (intervals.isEmpty()) return emptyList()
        val deltas = StepAggregation.toDeltas(intervals, zone)
        val byDay = deltas.groupBy { it.timestamp.atZone(zone).toLocalDate() }
        val records = ArrayList<Record>(byDay.size * 2)
        for ((day, items) in byDay) {
            val totalSteps = items.sumOf { it.steps.toLong() }
            val totalCalories = items.sumOf { it.caloriesKcal.toDouble() }
            val start = day.atStartOfDay(zone).toInstant()
            val lastTs = items.maxOf { it.timestamp }
            val end = if (lastTs.isAfter(start)) lastTs else start.plusSeconds(60L)
            val offset = zone.rules.getOffset(start)

            if (totalSteps > 0L) {
                records += StepsRecord(
                    startTime = start,
                    startZoneOffset = offset,
                    endTime = end,
                    endZoneOffset = zone.rules.getOffset(end),
                    count = totalSteps,
                    metadata = meta(modelName, "cmf-steps-$day", version = totalSteps)
                )
            }
            if (totalCalories >= 1.0) {
                val kcalRounded = totalCalories.roundToLong().coerceAtLeast(1L)
                records += TotalCaloriesBurnedRecord(
                    startTime = start,
                    startZoneOffset = offset,
                    endTime = end,
                    endZoneOffset = zone.rules.getOffset(end),
                    energy = Energy.kilocalories(totalCalories),
                    metadata = meta(modelName, "cmf-day-cal-$day", version = kcalRounded)
                )
            }
        }
        return records
    }

    fun buildHeartRateRecords(
        samples: List<HeartRateSample>,
        modelName: String?,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<HeartRateRecord> {
        val valid = samples.filter { it.bpm in 30..240 }
        if (valid.isEmpty()) return emptyList()
        val byDay = valid.groupBy { it.timestamp.atZone(zone).toLocalDate() }
        return byDay.mapNotNull { (day, daySamples) ->
            val unique = daySamples
                .sortedBy { it.timestamp }
                .distinctBy { it.timestamp }
                .map { HeartRateRecord.Sample(time = it.timestamp, beatsPerMinute = it.bpm.toLong()) }
            if (unique.isEmpty()) return@mapNotNull null
            val start = unique.first().time
            val rawEnd = unique.last().time
            val end = if (rawEnd.isAfter(start)) rawEnd else start.plusSeconds(1)
            HeartRateRecord(
                startTime = start,
                startZoneOffset = zone.rules.getOffset(start),
                endTime = end,
                endZoneOffset = zone.rules.getOffset(end),
                samples = unique,
                metadata = meta(modelName, "cmf-hr-$day", version = unique.size.toLong())
            )
        }
    }

    fun buildSpO2Records(
        samples: List<SpO2Sample>,
        modelName: String?,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<OxygenSaturationRecord> =
        samples.filter { it.percentage in 70..100 }.map { s ->
            OxygenSaturationRecord(
                time = s.timestamp,
                zoneOffset = zone.rules.getOffset(s.timestamp),
                percentage = Percentage(s.percentage.toDouble()),
                metadata = meta(modelName, "cmf-spo2-${s.timestamp.epochSecond}", version = s.percentage.toLong())
            )
        }

    fun buildSleepRecords(
        sessions: List<SleepSession>,
        modelName: String?,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<SleepSessionRecord> = sessions.mapNotNull { session ->
        val start = session.startTime
        val end = if (session.endTime.isAfter(start)) session.endTime else return@mapNotNull null
        val stages = session.epochs.mapNotNull { epoch ->
            val stageStart = if (epoch.startTime.isBefore(start)) start else epoch.startTime
            val stageEnd = stageStart.plusSeconds(maxOf(1, epoch.durationMinutes) * 60L).let {
                if (it.isAfter(end)) end else it
            }
            if (!stageEnd.isAfter(stageStart)) return@mapNotNull null
            SleepSessionRecord.Stage(
                startTime = stageStart,
                endTime = stageEnd,
                stage = mapSleepStage(epoch.stage)
            )
        }
        val durationMin = java.time.Duration.between(start, end).toMinutes()
        SleepSessionRecord(
            startTime = start,
            startZoneOffset = zone.rules.getOffset(start),
            endTime = end,
            endZoneOffset = zone.rules.getOffset(end),
            title = if (durationMin < 180) "CMF Nap" else "CMF Sleep",
            stages = stages,
            metadata = meta(modelName, "cmf-sleep-${start.epochSecond}", version = session.totalSleepMinutes.toLong().coerceAtLeast(1L))
        )
    }

    fun buildWorkoutRecords(
        workouts: List<SavedWorkout>,
        modelName: String?,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<Record> {
        val records = ArrayList<Record>(workouts.size * 3)
        for (w in workouts) {
            val sec = maxOf(w.durationSeconds, w.durationMinutes * 60)
            if (sec <= 0) continue
            val start = w.startTime
            val end = start.plusSeconds(sec.toLong())
            val startOff = zone.rules.getOffset(start)
            val endOff = zone.rules.getOffset(end)
            val sport = resolveSport(w)

            records += ExerciseSessionRecord(
                startTime = start,
                startZoneOffset = startOff,
                endTime = end,
                endZoneOffset = endOff,
                exerciseType = mapSportToExerciseType(sport),
                title = w.type.ifBlank { sport.displayName },
                metadata = meta(modelName, "cmf-workout-${start.epochSecond}", version = sec.toLong())
            )
            if (w.caloriesKcal > 0) {
                records += TotalCaloriesBurnedRecord(
                    startTime = start,
                    startZoneOffset = startOff,
                    endTime = end,
                    endZoneOffset = endOff,
                    energy = Energy.kilocalories(w.caloriesKcal.toDouble()),
                    metadata = meta(modelName, "cmf-workout-cal-${start.epochSecond}", version = w.caloriesKcal.toLong())
                )
            }
            if (shouldIncludeWorkoutDistance(w)) {
                val meters = (w.distanceKm * 1000.0).coerceAtLeast(1.0)
                records += DistanceRecord(
                    startTime = start,
                    startZoneOffset = startOff,
                    endTime = end,
                    endZoneOffset = endOff,
                    distance = Length.meters(meters),
                    metadata = meta(modelName, "cmf-workout-dist-${start.epochSecond}", version = meters.roundToLong())
                )
            }
        }
        return records
    }

    fun buildAllRecords(
        stepIntervals: List<StepInterval>,
        hrSamples: List<HeartRateSample>,
        spo2Samples: List<SpO2Sample>,
        sleepSessions: List<SleepSession>,
        workouts: List<SavedWorkout>,
        modelName: String?,
        cutoff: Instant = Instant.now().minusSeconds(30L * 86_400L),
        zone: ZoneId = ZoneId.systemDefault()
    ): List<Record> {
        val recentSteps = stepIntervals.filter { it.timestamp.isAfter(cutoff) }
        val recentHr = hrSamples.filter { it.timestamp.isAfter(cutoff) }
        val recentSpo2 = spo2Samples.filter { it.timestamp.isAfter(cutoff) }
        val recentSleep = sleepSessions.filter { it.endTime.isAfter(cutoff) }
        val recentWorkouts = workouts.filter { it.startTime.isAfter(cutoff) }
        return buildDailyStepAndCalorieRecords(recentSteps, modelName, zone) +
            buildHeartRateRecords(recentHr, modelName, zone) +
            buildSpO2Records(recentSpo2, modelName, zone) +
            buildSleepRecords(recentSleep, modelName, zone) +
            buildWorkoutRecords(recentWorkouts, modelName, zone)
    }
}

package com.cmfwatch.companion.domain.algorithms

import com.cmfwatch.companion.domain.models.CmfSport
import com.cmfwatch.companion.domain.models.SleepSession
import com.cmfwatch.companion.domain.models.SportCategory
import com.cmfwatch.companion.domain.models.StepInterval
import com.cmfwatch.companion.storage.SavedWorkout
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

data class StepDayRecord(
    val date: LocalDate,
    val steps: Int,
    val distanceKm: Float
)

data class SleepDayRecord(
    val date: LocalDate,
    val totalMinutes: Int
)

data class WorkoutPaceRecord(
    val workout: SavedWorkout,
    val paceSecPerKm: Int
)

data class PersonalRecordsReport(
    val currentStepStreakDays: Int,
    val bestStepStreakDays: Int,
    val stepGoalDaysTotal: Int,
    val bestStepsDay: StepDayRecord?,
    val longestWorkout: SavedWorkout?,
    val longestDistanceWorkout: SavedWorkout?,
    val fastestPaceWorkout: WorkoutPaceRecord?,
    val highestCalorieWorkout: SavedWorkout?,
    val bestSleepDay: SleepDayRecord?,
    val totalWorkouts: Int,
    val totalWorkoutMinutes: Int,
    val totalTrackedDistanceKm: Float
) {
    val hasAnyRecord: Boolean
        get() = bestStepsDay != null ||
            longestWorkout != null ||
            longestDistanceWorkout != null ||
            fastestPaceWorkout != null ||
            highestCalorieWorkout != null ||
            bestSleepDay != null
}

/**
 * Pure personal-record & activity streak computation over all locally stored telemetry.
 * Strictly honors [CmfSport.tracksDistance] so non-distance indoor workouts never generate
 * fabricated distance or pace PRs.
 */
object PersonalRecordsEngine {

    fun compute(
        stepIntervals: List<StepInterval>,
        workouts: List<SavedWorkout>,
        sleepSessions: List<SleepSession>,
        stepGoal: Int,
        today: LocalDate? = null,
        zone: ZoneId = ZoneId.systemDefault()
    ): PersonalRecordsReport {
        val refToday = today ?: Instant.now().atZone(zone).toLocalDate()
        val safeGoal = stepGoal.coerceAtLeast(100)

        // Daily step totals via StepAggregation (handles watch counter resets cleanly)
        val dailySteps = stepIntervals
            .groupBy { it.timestamp.atZone(zone).toLocalDate() }
            .mapValues { (_, list) -> StepAggregation.summarizeDay(list, zone) }

        val bestStepsEntry = dailySteps.entries
            .filter { it.value.steps > 0 }
            .maxByOrNull { it.value.steps }
        val bestStepsDay = bestStepsEntry?.let { (d, tot) ->
            StepDayRecord(date = d, steps = tot.steps, distanceKm = tot.distanceMeters / 1000f)
        }

        val goalDays = dailySteps.entries
            .filter { !it.key.isAfter(refToday) && it.value.steps >= safeGoal }
            .map { it.key }
            .sorted()

        val bestStreak = computeBestStreak(goalDays)
        val currentStreak = computeCurrentStreak(goalDays.toSet(), refToday)

        val longestWorkout = workouts
            .filter { effectiveDurationSec(it) > 0L }
            .maxByOrNull { effectiveDurationSec(it) }

        val distanceWorkouts = workouts.filter { w ->
            val sport = resolveSport(w)
            val tracks = if (sport != CmfSport.UNKNOWN) sport.tracksDistance else w.distanceKm >= 0.1f
            tracks && w.distanceKm >= 0.1f
        }
        val longestDistanceWorkout = distanceWorkouts.maxByOrNull { it.distanceKm }

        val fastestPaceWorkout = distanceWorkouts
            .mapNotNull { w ->
                val sport = resolveSport(w)
                if (sport.category == SportCategory.CYCLING) return@mapNotNull null
                val durSec = effectiveDurationSec(w)
                if (w.distanceKm < 0.5f || durSec < 60L) return@mapNotNull null
                val rawPace = (durSec / w.distanceKm.toDouble()).roundToInt()
                // Reject obvious corrupt/teleport spikes (< 90 s/km or > 1800 s/km)
                if (rawPace !in 90..1800) return@mapNotNull null
                WorkoutPaceRecord(workout = w, paceSecPerKm = rawPace)
            }
            .minByOrNull { it.paceSecPerKm }

        val highestCalorieWorkout = workouts
            .filter { it.caloriesKcal > 0 }
            .maxByOrNull { it.caloriesKcal }

        val totalTrackedDistKm = distanceWorkouts.sumOf { it.distanceKm.toDouble() }.toFloat()
        val totalWorkoutMinutes = workouts.sumOf {
            if (it.durationSeconds > 0) (it.durationSeconds / 60) else it.durationMinutes.coerceAtLeast(0)
        }

        val sleepDates = SleepAnalytics.orderedNights(sleepSessions)
            .map { it.endTime.atZone(zone).toLocalDate() }
            .distinct()
        val bestSleepDay = sleepDates
            .mapNotNull { d ->
                val mins = SleepAnalytics.totalSleepMinutesForWakeDate(sleepSessions, d, zone) ?: return@mapNotNull null
                if (mins <= 0) null else SleepDayRecord(date = d, totalMinutes = mins)
            }
            .maxByOrNull { it.totalMinutes }

        return PersonalRecordsReport(
            currentStepStreakDays = currentStreak,
            bestStepStreakDays = bestStreak,
            stepGoalDaysTotal = goalDays.size,
            bestStepsDay = bestStepsDay,
            longestWorkout = longestWorkout,
            longestDistanceWorkout = longestDistanceWorkout,
            fastestPaceWorkout = fastestPaceWorkout,
            highestCalorieWorkout = highestCalorieWorkout,
            bestSleepDay = bestSleepDay,
            totalWorkouts = workouts.size,
            totalWorkoutMinutes = totalWorkoutMinutes,
            totalTrackedDistanceKm = totalTrackedDistKm
        )
    }

    private fun resolveSport(w: SavedWorkout): CmfSport =
        if (w.sportCode >= 0) CmfSport.fromId(w.sportCode) else CmfSport.fromName(w.type)

    private fun effectiveDurationSec(w: SavedWorkout): Long =
        if (w.durationSeconds > 0) w.durationSeconds.toLong() else w.durationMinutes.coerceAtLeast(0) * 60L

    private fun computeBestStreak(sortedGoalDays: List<LocalDate>): Int {
        if (sortedGoalDays.isEmpty()) return 0
        var best = 1
        var run = 1
        for (i in 1 until sortedGoalDays.size) {
            if (sortedGoalDays[i - 1].plusDays(1) == sortedGoalDays[i]) {
                run++
                if (run > best) best = run
            } else if (sortedGoalDays[i] != sortedGoalDays[i - 1]) {
                run = 1
            }
        }
        return best
    }

    private fun computeCurrentStreak(goalDays: Set<LocalDate>, today: LocalDate): Int {
        if (goalDays.isEmpty()) return 0
        // Streak stays active if today is hit OR today isn't finished yet and yesterday was hit.
        var cursor = when {
            today in goalDays -> today
            today.minusDays(1) in goalDays -> today.minusDays(1)
            else -> return 0
        }
        var streak = 0
        while (cursor in goalDays) {
            streak++
            cursor = cursor.minusDays(1)
        }
        return streak
    }
}

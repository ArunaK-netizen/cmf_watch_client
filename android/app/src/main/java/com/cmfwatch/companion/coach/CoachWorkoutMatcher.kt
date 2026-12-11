package com.cmfwatch.companion.coach

import com.cmfwatch.companion.domain.models.CmfSport
import com.cmfwatch.companion.domain.models.SportCategory
import com.cmfwatch.companion.storage.SavedWorkout
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class CalendarEventStatus {
    COMPLETED_VERIFIED,
    MANUAL_DONE,
    PARTIAL,
    DUE_NOW,
    UPCOMING,
    MISSED
}

data class CalendarEventEvaluation(
    val event: CoachCalendarEvent,
    val linkedSport: CmfSport?,
    val status: CalendarEventStatus,
    val matchedWorkout: SavedWorkout? = null,
    val matchedTimeHhMm: String? = null,
    val matchedDurationMin: Int = 0,
    val timingDeltaMinutes: Long? = null,
    val onTime: Boolean = false
) {
    val isStruckOff: Boolean
        get() = status == CalendarEventStatus.COMPLETED_VERIFIED || status == CalendarEventStatus.MANUAL_DONE
}

/**
 * Ties planned CoachCalendarEvents to actual [CmfSport] watch workout modes and evaluates synced
 * [SavedWorkout] records by date, sport compatibility, start time proximity, and duration.
 */
object CoachWorkoutMatcher {

    const val NONE_SPORT_SENTINEL = "NONE"

    val selectableWorkoutSports: List<CmfSport> = listOf(
        CmfSport.OUTDOOR_RUN,
        CmfSport.INDOOR_RUN,
        CmfSport.TREADMILL,
        CmfSport.OUTDOOR_WALK,
        CmfSport.INDOOR_WALK,
        CmfSport.OUTDOOR_CYCLE,
        CmfSport.INDOOR_CYCLE,
        CmfSport.STRENGTH_TRAINING,
        CmfSport.FREE_TRAINING,
        CmfSport.HIIT,
        CmfSport.CORE_TRAINING,
        CmfSport.YOGA,
        CmfSport.PILATES,
        CmfSport.FLEXIBILITY,
        CmfSport.HIKING,
        CmfSport.ROWER,
        CmfSport.JUMP_ROPE,
        CmfSport.BOXING,
        CmfSport.BADMINTON,
        CmfSport.TENNIS,
        CmfSport.FOOTBALL,
        CmfSport.BASKETBALL,
        CmfSport.CRICKET
    )

    fun resolveSport(event: CoachCalendarEvent): CmfSport? {
        val explicit = event.workoutTypeName?.trim()
        if (!explicit.isNullOrBlank()) {
            if (explicit.equals(NONE_SPORT_SENTINEL, ignoreCase = true) || explicit.equals("REST", ignoreCase = true)) {
                return null
            }
            val parsed = CmfSport.fromName(explicit)
            if (parsed != CmfSport.UNKNOWN) return parsed
        }
        if (event.category == CalendarCategory.REST || event.category == CalendarCategory.SLEEP) {
            return null
        }
        val text = "${event.title} ${event.notes}".lowercase(Locale.ROOT)
        return when {
            text.contains("treadmill") -> CmfSport.TREADMILL
            text.contains("indoor run") -> CmfSport.INDOOR_RUN
            text.contains("cross country") || text.contains("trail run") -> CmfSport.CROSS_COUNTRY_RUNNING
            text.contains("run") || text.contains("jog") || text.contains("tempo") ||
                text.contains("interval") || text.contains("stride") || text.contains("5k") || text.contains("10k") ->
                CmfSport.OUTDOOR_RUN
            text.contains("indoor cycl") || text.contains("spin") || text.contains("stationary") -> CmfSport.INDOOR_CYCLE
            text.contains("cycl") || text.contains("bike") || text.contains("ride") -> CmfSport.OUTDOOR_CYCLE
            text.contains("mountain hike") -> CmfSport.MOUNTAIN_HIKE
            text.contains("hike") || text.contains("hiking") || text.contains("trek") -> CmfSport.HIKING
            text.contains("indoor walk") -> CmfSport.INDOOR_WALK
            text.contains("walk") || text.contains("step") -> CmfSport.OUTDOOR_WALK
            text.contains("yoga") -> CmfSport.YOGA
            text.contains("pilates") -> CmfSport.PILATES
            text.contains("hiit") || text.contains("circuit") || text.contains("tabata") -> CmfSport.HIIT
            text.contains("crossfit") -> CmfSport.CROSSFIT
            text.contains("core") || text.contains("plank") || text.contains("abs") -> CmfSport.CORE_TRAINING
            text.contains("mobility") || text.contains("stretch") || text.contains("flex") -> CmfSport.FLEXIBILITY
            text.contains("row") -> CmfSport.ROWER
            text.contains("jump rope") || text.contains("skipping") -> CmfSport.JUMP_ROPE
            text.contains("box") -> CmfSport.BOXING
            text.contains("badminton") -> CmfSport.BADMINTON
            text.contains("tennis") -> CmfSport.TENNIS
            text.contains("football") || text.contains("soccer") -> CmfSport.FOOTBALL
            text.contains("basketball") -> CmfSport.BASKETBALL
            text.contains("cricket") -> CmfSport.CRICKET
            text.contains("strength") || text.contains("upper") || text.contains("lower") ||
                text.contains("hypertrophy") || text.contains("weight") || text.contains("dumbbell") ||
                text.contains("lift") || text.contains("full-body") -> CmfSport.STRENGTH_TRAINING
            event.category == CalendarCategory.CARDIO -> CmfSport.OUTDOOR_RUN
            event.category == CalendarCategory.STRENGTH -> CmfSport.STRENGTH_TRAINING
            event.category == CalendarCategory.RECOVERY -> CmfSport.OUTDOOR_WALK
            else -> null
        }
    }

    fun evaluateEvents(
        events: List<CoachCalendarEvent>,
        workouts: List<SavedWorkout>,
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault()
    ): Map<String, CalendarEventEvaluation> {
        val nowLocal = now.atZone(zone).toLocalDateTime()
        val today = nowLocal.toLocalDate()
        val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

        val workoutsByDate = workouts
            .filter { actualDurationMinutes(it) >= 3 }
            .groupBy { it.startTime.atZone(zone).toLocalDate().toString() }

        val sportsByEventId = events.associate { it.id to resolveSport(it) }
        val matchedWorkoutByEventId = mutableMapOf<String, SavedWorkout>()

        // Greedy 1-to-1 matching per day ranked by sport compatibility first, then timing proximity.
        events.groupBy { it.date }.forEach { (dateStr, dayEvents) ->
            val dayWorkouts = workoutsByDate[dateStr].orEmpty()
            val workoutEvents = dayEvents.filter { sportsByEventId[it.id] != null }
            if (dayWorkouts.isEmpty() || workoutEvents.isEmpty()) return@forEach

            val eventDate = parseDate(dateStr) ?: return@forEach
            data class Candidate(
                val eventId: String,
                val workoutIdx: Int,
                val compat: Int,
                val timingDeltaAbsMin: Long
            )

            val candidates = mutableListOf<Candidate>()
            workoutEvents.forEach { ev ->
                val targetSport = sportsByEventId[ev.id] ?: return@forEach
                val plannedStart = LocalDateTime.of(eventDate, parseTime(ev.startTime))
                dayWorkouts.forEachIndexed { wIdx, w ->
                    val wSport = resolveWorkoutSport(w)
                    val compat = sportCompatibility(targetSport, ev.category, wSport)
                    val wStart = w.startTime.atZone(zone).toLocalDateTime()
                    val deltaAbs = abs(ChronoUnit.MINUTES.between(plannedStart, wStart))
                    candidates += Candidate(ev.id, wIdx, compat, deltaAbs)
                }
            }

            val sorted = candidates.sortedWith(
                compareByDescending<Candidate> { it.compat }.thenBy { it.timingDeltaAbsMin }
            )
            val usedEvents = mutableSetOf<String>()
            val usedWorkouts = mutableSetOf<Int>()
            for (c in sorted) {
                if (c.eventId !in usedEvents && c.workoutIdx !in usedWorkouts) {
                    matchedWorkoutByEventId[c.eventId] = dayWorkouts[c.workoutIdx]
                    usedEvents += c.eventId
                    usedWorkouts += c.workoutIdx
                }
            }
        }

        return events.associate { ev ->
            val linkedSport = sportsByEventId[ev.id]
            val eventDate = parseDate(ev.date)
            val matched = matchedWorkoutByEventId[ev.id]

            val evaluation = if (linkedSport == null || eventDate == null) {
                CalendarEventEvaluation(
                    event = ev,
                    linkedSport = linkedSport,
                    status = if (ev.completed) CalendarEventStatus.MANUAL_DONE else CalendarEventStatus.UPCOMING
                )
            } else if (matched != null) {
                val plannedStart = LocalDateTime.of(eventDate, parseTime(ev.startTime))
                val actualStart = matched.startTime.atZone(zone).toLocalDateTime()
                val deltaMin = ChronoUnit.MINUTES.between(plannedStart, actualStart)
                val actualMin = actualDurationMinutes(matched)
                val plannedMin = ev.durationMinutes.coerceAtLeast(1)
                val ratio = actualMin.toFloat() / plannedMin.toFloat()
                val meetsDuration = ratio >= 0.70f || (actualMin >= 10 && (plannedMin - actualMin) <= 10)
                val status = when {
                    meetsDuration -> CalendarEventStatus.COMPLETED_VERIFIED
                    ev.completed -> CalendarEventStatus.MANUAL_DONE
                    else -> CalendarEventStatus.PARTIAL
                }
                CalendarEventEvaluation(
                    event = ev,
                    linkedSport = linkedSport,
                    status = status,
                    matchedWorkout = matched,
                    matchedTimeHhMm = actualStart.format(timeFmt),
                    matchedDurationMin = actualMin,
                    timingDeltaMinutes = deltaMin,
                    onTime = abs(deltaMin) <= 120L
                )
            } else {
                val status = when {
                    ev.completed -> CalendarEventStatus.MANUAL_DONE
                    eventDate.isBefore(today) -> CalendarEventStatus.MISSED
                    eventDate == today -> {
                        val plannedStart = LocalDateTime.of(eventDate, parseTime(ev.startTime))
                        val dueStart = plannedStart.minusMinutes(90)
                        val missedCutoff = plannedStart.plusMinutes(ev.durationMinutes.toLong() + 180L)
                        when {
                            nowLocal.isAfter(missedCutoff) -> CalendarEventStatus.MISSED
                            !nowLocal.isBefore(dueStart) -> CalendarEventStatus.DUE_NOW
                            else -> CalendarEventStatus.UPCOMING
                        }
                    }
                    else -> CalendarEventStatus.UPCOMING
                }
                CalendarEventEvaluation(
                    event = ev,
                    linkedSport = linkedSport,
                    status = status
                )
            }
            ev.id to evaluation
        }
    }

    private fun resolveWorkoutSport(w: SavedWorkout): CmfSport =
        if (w.sportCode >= 0) CmfSport.fromId(w.sportCode) else CmfSport.fromName(w.type)

    private fun actualDurationMinutes(w: SavedWorkout): Int =
        if (w.durationSeconds > 0) (w.durationSeconds / 60.0).roundToInt().coerceAtLeast(1) else w.durationMinutes

    private fun sportCompatibility(
        planned: CmfSport,
        category: CalendarCategory,
        actual: CmfSport
    ): Int = when {
        actual == planned -> 100
        actual != CmfSport.UNKNOWN && actual.category == planned.category -> 75
        category == CalendarCategory.RECOVERY && (
            actual == CmfSport.OUTDOOR_WALK || actual == CmfSport.INDOOR_WALK ||
                actual == CmfSport.YOGA || actual == CmfSport.FLEXIBILITY || actual == CmfSport.PILATES
            ) -> 70
        category == CalendarCategory.CARDIO && (
            actual.category == SportCategory.RUNNING_WALKING ||
                actual.category == SportCategory.CYCLING ||
                actual == CmfSport.HIIT || actual == CmfSport.ROWER
            ) -> 60
        category == CalendarCategory.STRENGTH && actual.category == SportCategory.FITNESS_GYM -> 65
        else -> 25
    }

    private fun parseDate(raw: String): LocalDate? = runCatching { LocalDate.parse(raw.trim()) }.getOrNull()

    private fun parseTime(raw: String): LocalTime = runCatching {
        val parts = raw.trim().split(":")
        val h = parts.getOrNull(0)?.toIntOrNull()?.coerceIn(0, 23) ?: 7
        val m = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(0, 59) ?: 30
        LocalTime.of(h, m)
    }.getOrDefault(LocalTime.of(7, 30))
}

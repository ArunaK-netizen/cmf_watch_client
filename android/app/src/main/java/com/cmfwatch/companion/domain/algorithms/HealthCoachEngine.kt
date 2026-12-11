package com.cmfwatch.companion.domain.algorithms

import com.cmfwatch.companion.coach.SimpleJson
import com.cmfwatch.companion.domain.models.DashboardSummary
import com.cmfwatch.companion.storage.UserGoals
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

enum class CoachGoal(val id: String) {
    GENERAL_FITNESS("general_fitness"),
    ENDURANCE_5K("endurance"),
    FAT_LOSS("fat_loss"),
    STRENGTH_MUSCLE("strength"),
    RECOVERY_SLEEP("recovery_sleep");

    companion object {
        fun fromId(id: String?): CoachGoal = entries.firstOrNull { it.id == id } ?: GENERAL_FITNESS
    }
}

enum class CoachReadinessBand { PEAK, GOOD, MODERATE, RECOVER }

enum class CoachInsightType {
    SLEEP_DEFICIT,
    SLEEP_GOOD,
    SLEEP_IRREGULAR,
    HIGH_TRAINING_LOAD,
    RECOVERY_NEEDED,
    READY_FOR_EFFORT,
    RESTING_HR_ELEVATED,
    LOW_DAILY_STEPS,
    NO_RECENT_TELEMETRY
}

data class CoachInsightItem(
    val type: CoachInsightType,
    val primaryVal: Int? = null,
    val secondaryVal: Int? = null
)

data class PlannedWorkoutDay(
    val dayIndex: Int, // 0..6 starting from today
    val dayLabel: String,
    val workoutTitle: String,
    val durationMinutes: Int,
    val intensity: String,
    val targetZone: String,
    val notes: String,
    val isRestDay: Boolean = false
)

data class CoachReadinessReport(
    val score: Int?,
    val band: CoachReadinessBand,
    val sleepFactorPct: Int?,
    val recoveryFactorPct: Int?,
    val heartFactorPct: Int?,
    val restingBaselineBpm: Int?,
    val restingDeltaBpm: Int?,
    val lastSleepMinutes: Int?,
    val avgSleepMinutes7d: Int?,
    val sevenDayLoad: Int?,
    val remainingRecoveryHours: Double?,
    val insights: List<CoachInsightItem>,
    val offlinePlan: List<PlannedWorkoutDay>
)

/**
 * Deterministic on-device Health & Readiness Coach engine built strictly from watch telemetry.
 * Computes a Readiness score, localized insight keys, a 7-day offline adaptive workout plan,
 * and a PII-free JSON telemetry snapshot that any user-selected BYOK AI provider can analyze.
 */
object HealthCoachEngine {

    fun analyze(
        summary: DashboardSummary,
        goals: UserGoals,
        coachGoal: CoachGoal = CoachGoal.GENERAL_FITNESS,
        daysPerWeek: Int = 4,
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault()
    ): CoachReadinessReport {
        val today = now.atZone(zone).toLocalDate()
        val weekAgo = today.minusDays(6)

        val recentSleep = SleepAnalytics.orderedNights(summary.sleepSessionsAll)
            .filter { !it.endTime.atZone(zone).toLocalDate().isBefore(weekAgo) }
        val sleepTrend = SleepAnalytics.trend(recentSleep, zone)
        val latestSleepMin = summary.latestSleepSession?.totalSleepMinutes ?: summary.lastSleepMinutes

        val fitness = WorkoutAnalytics.buildFitnessOverview(
            workouts = summary.workoutsAll,
            hrSamples = summary.hrSamplesAll,
            restingHeartRate = summary.restingHeartRate,
            vitalityDays = summary.watchVitalityDays,
            now = now,
            zone = zone
        )

        val anomaly = HeartAnomalyDetector.analyze(
            hrSamples = summary.hrSamplesAll,
            stepIntervals = summary.stepIntervalsAll,
            workouts = summary.workoutsAll,
            sleepSessions = summary.sleepSessionsAll,
            reportedRestingBpm = summary.restingHeartRate,
            now = now,
            zone = zone
        )

        val restingToday = summary.restingHeartRate
        val baselineBpm = anomaly.baselineBpm ?: restingToday
        val restingDelta = if (restingToday != null && baselineBpm != null) restingToday - baselineBpm else null

        val sleepScore = latestSleepMin?.let { min ->
            val goalRatio = (min.toFloat() / goals.sleepGoalMinutes.coerceAtLeast(240))
            val base = (goalRatio * 90f).coerceIn(15f, 95f)
            val effBonus = summary.latestSleepSession?.let {
                SleepAnalytics.summarize(it, summary.hrSamplesAll).efficiencyPercent?.let { eff ->
                    if (eff >= 85) 5f else if (eff < 70) -10f else 0f
                }
            } ?: 0f
            (base + effBonus).roundToInt().coerceIn(0, 100)
        }

        val recoveryScore = fitness?.let { f ->
            val remH = (f.remainingRecoveryHours ?: 0.0).toFloat()
            val loadPen = if (f.weeklyBaselineLoad != null && f.weeklyBaselineLoad > 0) {
                val ratio = f.sevenDayTrainingLoad.toFloat() / f.weeklyBaselineLoad.toFloat()
                when {
                    ratio > 1.45f -> 22f
                    ratio > 1.25f -> 10f
                    else -> 0f
                }
            } else 0f
            (100f - remH * 2.4f - loadPen).roundToInt().coerceIn(15, 100)
        }

        val heartScore = when {
            restingDelta != null -> when {
                restingDelta >= 12 -> 42
                restingDelta >= 6 -> 68
                restingDelta <= 2 -> 92
                else -> 82
            }
            summary.latestStressScore != null -> (100 - summary.latestStressScore * 0.7f).roundToInt().coerceIn(30, 95)
            else -> null
        }

        val weighted = mutableListOf<Pair<Int, Float>>()
        sleepScore?.let { weighted += it to 0.40f }
        recoveryScore?.let { weighted += it to 0.35f }
        heartScore?.let { weighted += it to 0.25f }

        val overall = if (weighted.isEmpty()) null else {
            val weightSum = weighted.sumOf { it.second.toDouble() }.toFloat().coerceAtLeast(0.01f)
            (weighted.sumOf { (it.first * it.second).toDouble() } / weightSum).roundToInt().coerceIn(0, 100)
        }

        val band = when {
            overall == null -> CoachReadinessBand.MODERATE
            overall >= 82 -> CoachReadinessBand.PEAK
            overall >= 65 -> CoachReadinessBand.GOOD
            overall >= 45 -> CoachReadinessBand.MODERATE
            else -> CoachReadinessBand.RECOVER
        }

        val insights = buildInsights(
            overall = overall,
            latestSleepMin = latestSleepMin,
            sleepGoalMin = goals.sleepGoalMinutes,
            bedtimeVarMin = sleepTrend.bedtimeVariabilityMinutes,
            restingDelta = restingDelta,
            fitness = fitness,
            todaySteps = summary.todaySteps,
            stepGoal = goals.stepGoal
        )

        val clampedDays = daysPerWeek.coerceIn(2, 6)
        val offlinePlan = buildOfflineWeekPlan(
            today = today,
            coachGoal = coachGoal,
            daysPerWeek = clampedDays,
            readinessBand = band,
            remainingRecoveryHours = fitness?.remainingRecoveryHours ?: 0.0
        )

        return CoachReadinessReport(
            score = overall,
            band = band,
            sleepFactorPct = sleepScore,
            recoveryFactorPct = recoveryScore,
            heartFactorPct = heartScore,
            restingBaselineBpm = baselineBpm,
            restingDeltaBpm = restingDelta,
            lastSleepMinutes = latestSleepMin,
            avgSleepMinutes7d = sleepTrend.avgAsleepMinutes,
            sevenDayLoad = fitness?.sevenDayTrainingLoad,
            remainingRecoveryHours = fitness?.remainingRecoveryHours,
            insights = insights,
            offlinePlan = offlinePlan
        )
    }

    private fun buildInsights(
        overall: Int?,
        latestSleepMin: Int?,
        sleepGoalMin: Int,
        bedtimeVarMin: Int?,
        restingDelta: Int?,
        fitness: FitnessLoadOverview?,
        todaySteps: Int?,
        stepGoal: Int
    ): List<CoachInsightItem> {
        if (overall == null && todaySteps == null && fitness == null) {
            return listOf(CoachInsightItem(CoachInsightType.NO_RECENT_TELEMETRY))
        }
        val list = mutableListOf<CoachInsightItem>()
        if (latestSleepMin != null) {
            if (latestSleepMin < sleepGoalMin - 60) {
                list += CoachInsightItem(CoachInsightType.SLEEP_DEFICIT, latestSleepMin, sleepGoalMin)
            } else if (latestSleepMin >= sleepGoalMin) {
                list += CoachInsightItem(CoachInsightType.SLEEP_GOOD, latestSleepMin, sleepGoalMin)
            }
        }
        if (bedtimeVarMin != null && bedtimeVarMin >= 45) {
            list += CoachInsightItem(CoachInsightType.SLEEP_IRREGULAR, bedtimeVarMin)
        }
        if (restingDelta != null && restingDelta >= 7) {
            list += CoachInsightItem(CoachInsightType.RESTING_HR_ELEVATED, restingDelta)
        }
        if (fitness != null) {
            val rem = (fitness.remainingRecoveryHours ?: 0.0).roundToInt()
            val baseline = fitness.weeklyBaselineLoad
            when {
                rem >= 18 -> list += CoachInsightItem(CoachInsightType.RECOVERY_NEEDED, rem)
                baseline != null && baseline > 0 && fitness.sevenDayTrainingLoad > baseline * 1.35f ->
                    list += CoachInsightItem(CoachInsightType.HIGH_TRAINING_LOAD, fitness.sevenDayTrainingLoad, baseline)
                overall != null && overall >= 75 ->
                    list += CoachInsightItem(CoachInsightType.READY_FOR_EFFORT, overall)
            }
        }
        if (todaySteps != null && stepGoal > 0 && todaySteps < stepGoal / 3) {
            list += CoachInsightItem(CoachInsightType.LOW_DAILY_STEPS, todaySteps, stepGoal)
        }
        if (list.isEmpty()) {
            list += CoachInsightItem(CoachInsightType.READY_FOR_EFFORT, overall ?: 70)
        }
        return list.take(4)
    }

    private fun buildOfflineWeekPlan(
        today: LocalDate,
        coachGoal: CoachGoal,
        daysPerWeek: Int,
        readinessBand: CoachReadinessBand,
        remainingRecoveryHours: Double
    ): List<PlannedWorkoutDay> {
        val activeIndices = when (daysPerWeek) {
            2 -> setOf(1, 4)
            3 -> setOf(0, 2, 5)
            4 -> setOf(0, 1, 3, 5)
            5 -> setOf(0, 1, 2, 4, 5)
            else -> setOf(0, 1, 2, 3, 4, 5)
        }.let { set ->
            if ((readinessBand == CoachReadinessBand.RECOVER || remainingRecoveryHours >= 18.0) && 0 in set) {
                (set - 0) + 6
            } else set
        }

        val sessionTemplates = when (coachGoal) {
            CoachGoal.ENDURANCE_5K -> listOf(
                Triple("Easy Aerobic Run", 35, "Zone 2 (Conversational)" to "Steady aerobic pace, nasal breathing"),
                Triple("Tempo Intervals", 40, "Zone 3-4 (Threshold)" to "10m warmup, 4x4m brisk with 2m walk/jog, 8m cooldown"),
                Triple("Recovery Walk / Spin", 30, "Zone 1-2" to "Low-impact blood flow and cadence focus"),
                Triple("Progressive Endurance Run", 50, "Zone 2-3" to "First 70% easy, final 30% controlled steady effort"),
                Triple("Hill / Cadence Strides", 35, "Zone 3" to "Short 20s quick strides with full walking recovery"),
                Triple("Long Aerobic Session", 60, "Zone 2" to "Build aerobic engine while keeping HR controlled")
            )
            CoachGoal.FAT_LOSS -> listOf(
                Triple("Brisk Incline Walk", 40, "Zone 2 (Fat Burn)" to "Keep consistent pace and upright posture"),
                Triple("Full-Body Circuit", 35, "Zone 3" to "Alternating upper/lower bodyweight blocks, 45s work / 20s rest"),
                Triple("Cycling / Cardio Intervals", 35, "Zone 2-4" to "3m easy, 6x1m fast + 2m easy spin"),
                Triple("Long Outdoor Walk", 50, "Zone 2" to "High step count with low joint strain"),
                Triple("Tempo Cardio Mix", 40, "Zone 3" to "Sustained moderate cardio (jog, row, or elliptical)"),
                Triple("Active Weekend Hike / Ride", 55, "Zone 2" to "Low-stress steady calorie expenditure")
            )
            CoachGoal.STRENGTH_MUSCLE -> listOf(
                Triple("Upper Body Strength", 45, "Zone 2" to "Push/pull compounds, 3x8-12 reps with 90s rest"),
                Triple("Lower Body Strength", 45, "Zone 2-3" to "Squat/hinge patterns, controlled eccentric"),
                Triple("Zone 2 Conditioning", 30, "Zone 2" to "Protect aerobic base without impairing leg recovery"),
                Triple("Full-Body Power & Core", 45, "Zone 2-3" to "Explosive lifts + anti-rotation core stability"),
                Triple("Hypertrophy Accessories", 40, "Zone 2" to "Back, shoulders, calves & mobility cooldown"),
                Triple("Light Outdoor Walk", 35, "Zone 1-2" to "Active recovery and step goal boost")
            )
            CoachGoal.RECOVERY_SLEEP -> listOf(
                Triple("Morning Sunlight Walk", 30, "Zone 1-2" to "Easy outdoor walk to anchor circadian rhythm"),
                Triple("Mobility & Yoga Flow", 25, "Zone 1" to "Hip openers, thoracic rotation, nasal breathing"),
                Triple("Easy Aerobic Spin / Walk", 30, "Zone 2" to "Stop feeling refreshed, avoid evening strain"),
                Triple("Light Strength & Posture", 30, "Zone 2" to "Moderate resistance, finish 4+ hours before bed"),
                Triple("Breathwork & Stretching", 20, "Zone 1" to "Down-regulate nervous system for deeper sleep"),
                Triple("Nature Walk", 45, "Zone 1-2" to "Relaxed outdoor movement")
            )
            CoachGoal.GENERAL_FITNESS -> listOf(
                Triple("Zone 2 Cardio Base", 35, "Zone 2" to "Walk, jog, or cycle at an easy conversational heart rate"),
                Triple("Full-Body Strength", 40, "Zone 2-3" to "Balanced squats, push-ups/press, rows, and core"),
                Triple("Cardio Interval Boost", 30, "Zone 3-4" to "Warmup 8m, 5x2m brisk effort with 2m easy recovery"),
                Triple("Mobility & Core", 25, "Zone 1-2" to "Joint health, planks, glute bridges, stretching"),
                Triple("Steady Endurance Mix", 45, "Zone 2-3" to "Your favorite outdoor sport at moderate intensity"),
                Triple("Active Recovery Walk", 40, "Zone 1-2" to "Keep moving without spiking fatigue")
            )
        }

        var workoutCursor = 0
        return (0..6).map { offset ->
            val date = today.plusDays(offset.toLong())
            val dayLabel = date.dayOfWeek.name.lowercase(Locale.US)
                .replaceFirstChar { it.uppercase(Locale.US) }
                .take(3) + " (${date.monthValue}/${date.dayOfMonth})"
            if (offset !in activeIndices) {
                PlannedWorkoutDay(
                    dayIndex = offset,
                    dayLabel = dayLabel,
                    workoutTitle = "Rest & Recovery",
                    durationMinutes = 15,
                    intensity = "Light",
                    targetZone = "Zone 1",
                    notes = "Focus on sleep, hydration, and light walking steps",
                    isRestDay = true
                )
            } else {
                val tmpl = sessionTemplates[workoutCursor % sessionTemplates.size]
                workoutCursor++
                PlannedWorkoutDay(
                    dayIndex = offset,
                    dayLabel = dayLabel,
                    workoutTitle = tmpl.first,
                    durationMinutes = tmpl.second,
                    intensity = if (tmpl.third.first.contains("3") || tmpl.third.first.contains("4")) "Moderate-High" else "Moderate",
                    targetZone = tmpl.third.first,
                    notes = tmpl.third.second,
                    isRestDay = false
                )
            }
        }
    }

    fun offlinePlanAsCalendarBatch(
        plan: List<PlannedWorkoutDay>,
        today: LocalDate = LocalDate.now(),
        summaryLabel: String = "Planned 7 days from readiness & telemetry"
    ): com.cmfwatch.companion.coach.CalendarOpBatch {
        val endDate = today.plusDays(6).toString()
        val ops = mutableListOf<com.cmfwatch.companion.coach.CalendarOp>(
            com.cmfwatch.companion.coach.CalendarOp.ClearRange(today.toString(), endDate)
        )
        plan.forEachIndexed { idx, day ->
            val date = today.plusDays(day.dayIndex.toLong().coerceAtLeast(idx.toLong())).toString()
            val cat = when {
                day.isRestDay -> com.cmfwatch.companion.coach.CalendarCategory.REST
                day.workoutTitle.contains("Strength", true) || day.workoutTitle.contains("Upper", true) || day.workoutTitle.contains("Lower", true) ->
                    com.cmfwatch.companion.coach.CalendarCategory.STRENGTH
                day.workoutTitle.contains("Sleep", true) || day.workoutTitle.contains("Breath", true) ->
                    com.cmfwatch.companion.coach.CalendarCategory.SLEEP
                day.workoutTitle.contains("Recovery", true) || day.workoutTitle.contains("Mobility", true) ->
                    com.cmfwatch.companion.coach.CalendarCategory.RECOVERY
                else -> com.cmfwatch.companion.coach.CalendarCategory.CARDIO
            }
            val inferredSport = com.cmfwatch.companion.coach.CoachWorkoutMatcher.resolveSport(
                com.cmfwatch.companion.coach.CoachCalendarEvent(
                    date = date,
                    title = day.workoutTitle,
                    category = cat,
                    notes = day.notes
                )
            )
            ops += com.cmfwatch.companion.coach.CalendarOp.Upsert(
                date = date,
                startTime = if (day.isRestDay) "09:00" else "07:30",
                durationMinutes = day.durationMinutes,
                title = day.workoutTitle,
                category = cat,
                targetZone = day.targetZone,
                notes = day.notes,
                workoutTypeName = inferredSport?.name ?: com.cmfwatch.companion.coach.CoachWorkoutMatcher.NONE_SPORT_SENTINEL
            )
        }
        return com.cmfwatch.companion.coach.CalendarOpBatch(summaryLabel, ops)
    }

    /**
     * Builds a strictly anonymized telemetry payload with zero PII (no wearer name, no contacts,
     * no phone numbers, no MAC address, and no GPS coordinates).
     */
    fun buildAnonymizedContextJson(
        summary: DashboardSummary,
        goals: UserGoals,
        report: CoachReadinessReport,
        coachGoal: CoachGoal,
        daysPerWeek: Int,
        languageTag: String = "en",
        calendarEvents: List<com.cmfwatch.companion.coach.CoachCalendarEvent> = emptyList(),
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault()
    ): String {
        val today = now.atZone(zone).toLocalDate()
        val recentWorkouts = summary.workoutsAll
            .sortedByDescending { it.startTime }
            .take(10)

        val root = linkedMapOf<String, Any?>(
            "date" to today.toString(),
            "day_of_week" to today.dayOfWeek.name.lowercase(Locale.US),
            "response_language" to if (languageTag.startsWith("fr", ignoreCase = true)) "fr" else "en",
            "coach_goal" to coachGoal.id,
            "target_workouts_per_week" to daysPerWeek.coerceIn(2, 6)
        )

        root["readiness"] = linkedMapOf<String, Any?>().apply {
            report.score?.let { put("score_0_100", it) }
            put("band", report.band.name.lowercase(Locale.US))
            report.sleepFactorPct?.let { put("sleep_factor_pct", it) }
            report.recoveryFactorPct?.let { put("recovery_factor_pct", it) }
            report.heartFactorPct?.let { put("heart_factor_pct", it) }
            report.restingBaselineBpm?.let { put("resting_hr_baseline_bpm", it) }
            report.restingDeltaBpm?.let { put("resting_hr_delta_bpm", it) }
            report.remainingRecoveryHours?.let { put("remaining_recovery_hours", ((it * 10.0).roundToInt() / 10.0)) }
        }

        root["goals"] = linkedMapOf<String, Any?>(
            "steps_daily" to goals.stepGoal,
            "calories_kcal_daily" to goals.caloriesGoal,
            "distance_km_daily" to goals.distanceGoalKm,
            "distance_km_weekly" to goals.weeklyDistanceGoalKm,
            "sleep_minutes_daily" to goals.sleepGoalMinutes
        )

        root["today_activity"] = linkedMapOf<String, Any?>().apply {
            summary.todaySteps?.let { put("steps", it) }
            summary.todayDistanceKm?.let { put("distance_km", ((it * 100f).roundToInt() / 100f)) }
            summary.todayCaloriesKcal?.let { put("calories_kcal", it) }
            put("stand_hours", summary.activeStandHours)
        }

        root["vitals"] = linkedMapOf<String, Any?>().apply {
            summary.latestHeartRate?.let { put("latest_hr_bpm", it) }
            summary.restingHeartRate?.let { put("resting_hr_bpm", it) }
            summary.latestSpO2?.let { put("latest_spo2_pct", it) }
            summary.latestStressScore?.let { put("latest_stress_0_100", it) }
            report.avgSleepMinutes7d?.let { put("avg_sleep_minutes_7d", it) }
            report.lastSleepMinutes?.let { put("last_sleep_minutes", it) }
            report.sevenDayLoad?.let { put("seven_day_training_load", it) }
        }

        root["recent_workouts"] = recentWorkouts.map { w ->
            val wDate = w.startTime.atZone(zone).toLocalDate()
            val daysAgo = ChronoUnit.DAYS.between(wDate, today).coerceAtLeast(0)
            linkedMapOf<String, Any?>().apply {
                put("days_ago", daysAgo)
                put("sport", w.type.ifBlank { "Workout" })
                put("duration_min", w.durationMinutes)
                if (w.distanceKm > 0f) put("distance_km", ((w.distanceKm * 100f).roundToInt() / 100f))
                if (w.caloriesKcal > 0) put("calories_kcal", w.caloriesKcal)
                if (w.avgHr > 0) put("avg_hr_bpm", w.avgHr)
                if (w.maxHr > 0) put("max_hr_bpm", w.maxHr)
                w.watchTrainingLoad?.let { put("training_load", it) }
            }
        }
        root["calendar_events"] = calendarEvents.take(20).map { ev ->
            val sport = com.cmfwatch.companion.coach.CoachWorkoutMatcher.resolveSport(ev)
            linkedMapOf<String, Any?>(
                "date" to ev.date,
                "start_time" to ev.startTime,
                "duration_min" to ev.durationMinutes,
                "title" to ev.title,
                "category" to ev.category.id,
                "workout_type" to (sport?.name ?: "NONE"),
                "target_zone" to ev.targetZone,
                "completed" to ev.completed
            )
        }
        return SimpleJson.stringify(root, pretty = true)
    }
}

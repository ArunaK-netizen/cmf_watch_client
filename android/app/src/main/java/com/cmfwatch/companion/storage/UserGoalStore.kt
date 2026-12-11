package com.cmfwatch.companion.storage

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class UserGoals(
    val stepGoal: Int = 10000,
    val caloriesGoal: Int = 650,
    val distanceGoalKm: Float = 8.0f,
    val exerciseMinutesGoal: Int = 45,
    val standHoursGoal: Int = 12,
    val weeklyDistanceGoalKm: Float = 30.0f,
    val sleepGoalMinutes: Int = 480,
    val stressGoalMax: Int = 59
)

class UserGoalStore(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences("cmf_user_goals", Context.MODE_PRIVATE)

    fun getGoals(): UserGoals {
        return UserGoals(
            stepGoal = preferences.getInt(KEY_STEP_GOAL, 10000),
            caloriesGoal = preferences.getInt(KEY_CALORIES_GOAL, 650),
            distanceGoalKm = preferences.getFloat(KEY_DISTANCE_GOAL, 8.0f),
            exerciseMinutesGoal = preferences.getInt(KEY_EXERCISE_GOAL, 45),
            standHoursGoal = preferences.getInt(KEY_STAND_GOAL, 12),
            weeklyDistanceGoalKm = preferences.getFloat(KEY_WEEKLY_DISTANCE, 30.0f),
            sleepGoalMinutes = preferences.getInt(KEY_SLEEP_GOAL_MINUTES, 480).coerceIn(240, 1440),
            stressGoalMax = preferences.getInt(KEY_STRESS_GOAL_MAX, 59).coerceIn(20, 99)
        )
    }

    fun saveGoals(goals: UserGoals) {
        preferences.edit()
            .putInt(KEY_STEP_GOAL, goals.stepGoal)
            .putInt(KEY_CALORIES_GOAL, goals.caloriesGoal)
            .putFloat(KEY_DISTANCE_GOAL, goals.distanceGoalKm)
            .putInt(KEY_EXERCISE_GOAL, goals.exerciseMinutesGoal)
            .putInt(KEY_STAND_GOAL, goals.standHoursGoal)
            .putFloat(KEY_WEEKLY_DISTANCE, goals.weeklyDistanceGoalKm)
            .putInt(KEY_SLEEP_GOAL_MINUTES, goals.sleepGoalMinutes.coerceIn(240, 1440))
            .putInt(KEY_STRESS_GOAL_MAX, goals.stressGoalMax.coerceIn(20, 99))
            .apply()
        _version.value = _version.value + 1L
        com.cmfwatch.companion.widgets.CmfWidgetsUpdater.scheduleRefresh(appContext)
    }

    companion object {
        private val _version = MutableStateFlow(0L)
        /** Bumped whenever any screen saves goals so observers refresh immediately. */
        val version: StateFlow<Long> = _version.asStateFlow()

        private const val KEY_STEP_GOAL = "step_goal"
        private const val KEY_CALORIES_GOAL = "calories_goal"
        private const val KEY_DISTANCE_GOAL = "distance_goal"
        private const val KEY_EXERCISE_GOAL = "exercise_minutes_goal"
        private const val KEY_STAND_GOAL = "stand_hours_goal"
        private const val KEY_WEEKLY_DISTANCE = "weekly_distance_goal"
        private const val KEY_SLEEP_GOAL_MINUTES = "sleep_goal_minutes"
        private const val KEY_STRESS_GOAL_MAX = "stress_goal_max"
    }
}

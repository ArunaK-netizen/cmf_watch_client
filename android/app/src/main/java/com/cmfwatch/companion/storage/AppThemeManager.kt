package com.cmfwatch.companion.storage

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AppThemeMode(val storageKey: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromKey(key: String?): AppThemeMode = when (key?.trim()?.lowercase()) {
            LIGHT.storageKey -> LIGHT
            DARK.storageKey -> DARK
            else -> SYSTEM
        }
    }
}

object AppThemeManager {

    private const val PREFS_NAME = "cmf_app_theme"
    private const val KEY_MODE = "theme_mode"

    private val _mode = MutableStateFlow(AppThemeMode.SYSTEM)
    val mode: StateFlow<AppThemeMode> = _mode.asStateFlow()

    @Volatile
    private var loaded = false

    fun currentMode(context: Context): AppThemeMode {
        if (!loaded) {
            val saved = context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_MODE, AppThemeMode.SYSTEM.storageKey)
            _mode.value = AppThemeMode.fromKey(saved)
            loaded = true
        }
        return _mode.value
    }

    fun setMode(context: Context, themeMode: AppThemeMode) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MODE, themeMode.storageKey)
            .apply()
        loaded = true
        _mode.value = themeMode
        com.cmfwatch.companion.widgets.CmfWidgetsUpdater.scheduleRefresh(context, delayMs = 0L)
    }
}

package com.cmfwatch.companion.features

import android.content.Context

object GitHubStarPromptStore {

    const val REPO_URL = "https://github.com/ArunaK-netizen/cmf_watch_client"
    const val REMIND_LATER_INTERVAL_MS = 3L * 24L * 60L * 60L * 1000L

    private const val PREFS_NAME = "cmf_github_star_prompt"
    private const val KEY_DISMISSED_FOREVER = "dismissed_forever"
    private const val KEY_NEXT_PROMPT_AT_MS = "next_prompt_at_ms"

    internal fun shouldShow(
        dismissedForever: Boolean,
        nextPromptAtMs: Long,
        nowMs: Long
    ): Boolean = !dismissedForever && nowMs >= nextPromptAtMs

    internal fun nextSnoozeTimestamp(nowMs: Long): Long = nowMs + REMIND_LATER_INTERVAL_MS

    fun shouldShow(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean {
        val prefs = prefs(context)
        return shouldShow(
            dismissedForever = prefs.getBoolean(KEY_DISMISSED_FOREVER, false),
            nextPromptAtMs = prefs.getLong(KEY_NEXT_PROMPT_AT_MS, 0L),
            nowMs = nowMs
        )
    }

    fun markStarred(context: Context) {
        prefs(context).edit()
            .putBoolean(KEY_DISMISSED_FOREVER, true)
            .apply()
    }

    fun remindLater(context: Context, nowMs: Long = System.currentTimeMillis()) {
        prefs(context).edit()
            .putBoolean(KEY_DISMISSED_FOREVER, false)
            .putLong(KEY_NEXT_PROMPT_AT_MS, nextSnoozeTimestamp(nowMs))
            .apply()
    }

    fun neverAskAgain(context: Context) {
        prefs(context).edit()
            .putBoolean(KEY_DISMISSED_FOREVER, true)
            .apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}

package com.cmfwatch.companion.features

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubStarPromptTest {

    @Test
    fun shouldShowInitiallyAndRespectSnoozeAndNever() {
        val t0 = 1_700_000_000_000L

        assertTrue(GitHubStarPromptStore.shouldShow(dismissedForever = false, nextPromptAtMs = 0L, nowMs = t0))

        val snoozeUntil = GitHubStarPromptStore.nextSnoozeTimestamp(t0)
        assertEquals(t0 + GitHubStarPromptStore.REMIND_LATER_INTERVAL_MS, snoozeUntil)

        assertFalse(GitHubStarPromptStore.shouldShow(dismissedForever = false, nextPromptAtMs = snoozeUntil, nowMs = t0 + 60_000L))
        assertFalse(GitHubStarPromptStore.shouldShow(dismissedForever = false, nextPromptAtMs = snoozeUntil, nowMs = snoozeUntil - 1L))
        assertTrue(GitHubStarPromptStore.shouldShow(dismissedForever = false, nextPromptAtMs = snoozeUntil, nowMs = snoozeUntil))

        assertFalse(GitHubStarPromptStore.shouldShow(dismissedForever = true, nextPromptAtMs = 0L, nowMs = t0 + 999_999_999L))
    }
}

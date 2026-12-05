package com.cmfwatch.companion.features

import android.media.AudioManager
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationFilterTest {

    @Test
    fun `outgoing dialing and ongoing calls never trigger watch incoming call alerts`() {
        assertFalse(
            WatchNotificationListener.shouldForwardCallNotification(
                callType = 2, // Notification.CallStyle.CALL_TYPE_ONGOING
                usesChronometer = false,
                hasFullScreenIntent = false,
                isOngoing = true,
                audioMode = AudioManager.MODE_IN_COMMUNICATION,
                text = "Calling Mom",
                actionTitles = listOf("Hang up", "Speaker")
            )
        )
        assertFalse(
            WatchNotificationListener.shouldForwardCallNotification(
                callType = -1,
                usesChronometer = false,
                hasFullScreenIntent = false,
                isOngoing = true,
                audioMode = AudioManager.MODE_NORMAL,
                text = "Dialing…",
                actionTitles = listOf("Hang up")
            )
        )
        assertFalse(
            WatchNotificationListener.shouldForwardCallNotification(
                callType = -1,
                usesChronometer = true,
                hasFullScreenIntent = false,
                isOngoing = true,
                audioMode = AudioManager.MODE_IN_CALL,
                text = "Ongoing call",
                actionTitles = emptyList()
            )
        )
    }

    @Test
    fun `genuine incoming calls still forward to the watch`() {
        assertTrue(
            WatchNotificationListener.shouldForwardCallNotification(
                callType = 1, // Notification.CallStyle.CALL_TYPE_INCOMING
                usesChronometer = false,
                hasFullScreenIntent = true,
                isOngoing = true,
                audioMode = AudioManager.MODE_RINGTONE,
                text = "Incoming call",
                actionTitles = listOf("Answer", "Decline")
            )
        )
        assertTrue(
            WatchNotificationListener.shouldForwardCallNotification(
                callType = -1,
                usesChronometer = false,
                hasFullScreenIntent = true,
                isOngoing = true,
                audioMode = AudioManager.MODE_RINGTONE,
                text = "WhatsApp voice call",
                actionTitles = listOf("Answer", "Decline")
            )
        )
    }
}

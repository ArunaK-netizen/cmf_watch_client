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

    @Test
    fun `smart filter suppresses muted keywords, silent items, and burst repeats`() {
        val basePrefs = NotificationPrefs(
            enabled = true,
            calls = true,
            skipSilent = true,
            burstCooldownSec = 30,
            mutedKeywords = setOf("OTP", "reacted to")
        )

        // Keyword match blocks message
        assertFalse(
            NotificationFilterPolicy.shouldForward(
                prefs = basePrefs,
                packageName = "com.whatsapp",
                title = "Bank Alert",
                body = "Your OTP is 482910",
                isCall = false,
                isSilentOrLowImportance = false,
                phoneInUse = false,
                lastForwardedMs = null,
                nowMs = 100_000L
            )
        )

        // Silent / low-importance suppressed when skipSilent = true
        assertFalse(
            NotificationFilterPolicy.shouldForward(
                prefs = basePrefs,
                packageName = "com.app.news",
                title = "Digest",
                body = "Weather update",
                isCall = false,
                isSilentOrLowImportance = true,
                phoneInUse = false,
                lastForwardedMs = null,
                nowMs = 100_000L
            )
        )

        // Burst cooldown blocks rapid repeat within 30s, allows once expired
        assertFalse(
            NotificationFilterPolicy.shouldForward(
                prefs = basePrefs,
                packageName = "com.whatsapp",
                title = "Family Group",
                body = "Message 2",
                isCall = false,
                isSilentOrLowImportance = false,
                phoneInUse = false,
                lastForwardedMs = 80_000L,
                nowMs = 100_000L
            )
        )
        assertTrue(
            NotificationFilterPolicy.shouldForward(
                prefs = basePrefs,
                packageName = "com.whatsapp",
                title = "Family Group",
                body = "Message 3",
                isCall = false,
                isSilentOrLowImportance = false,
                phoneInUse = false,
                lastForwardedMs = 60_000L,
                nowMs = 100_000L
            )
        )
    }

    @Test
    fun `android 15+ maps remote view navigation lines parse cleanly without standard extras`() {
        val step = NavigationAlertForwarder.parseNotification(
            packageName = "com.google.android.apps.maps",
            title = "",
            text = "",
            subText = "",
            isNavigationCategory = true,
            remoteViewLines = listOf("250 m", "Turn right onto MG Road", "12 min · 4.2 km", "Exit navigation", "Mute")
        )
        org.junit.Assert.assertNotNull(step)
        org.junit.Assert.assertEquals("Nav · 250 m", step!!.title)
        org.junit.Assert.assertEquals("Turn right onto MG Road · 12 min · 4.2 km", step.body)
        org.junit.Assert.assertEquals(250, step.distanceMeters)
    }

    @Test
    fun `incoming calls remain enabled even when dialer package is in mutedPackages`() {
        val mutedAllPrefs = NotificationPrefs(
            enabled = true,
            calls = true,
            mutedPackages = setOf("com.google.android.dialer")
        )
        assertTrue(
            NotificationFilterPolicy.shouldForward(
                prefs = mutedAllPrefs,
                packageName = "com.google.android.dialer",
                title = "Mom",
                body = "Incoming call",
                isCall = true,
                isSilentOrLowImportance = false,
                phoneInUse = true,
                lastForwardedMs = null,
                nowMs = 100_000L
            )
        )
        assertFalse(
            NotificationFilterPolicy.shouldForward(
                prefs = mutedAllPrefs,
                packageName = "com.google.android.dialer",
                title = "Missed call",
                body = "Mom",
                isCall = false,
                isSilentOrLowImportance = false,
                phoneInUse = false,
                lastForwardedMs = null,
                nowMs = 100_000L
            )
        )
    }

    @Test
    fun `incoming calls toggle and phone dialer app stay synced in both directions`() {
        val dialers = setOf("com.google.android.dialer", "com.android.dialer")
        val known = setOf("com.google.android.dialer", "com.whatsapp")
        val initial = NotificationPrefs(enabled = true, calls = true)

        // Turning Incoming calls OFF mutes dialers too
        val callsOff = NotificationFilterPolicy.setIncomingCalls(initial, false, dialers)
        assertFalse(callsOff.calls)
        assertTrue("com.google.android.dialer" in callsOff.mutedPackages)

        // Enabling Phone app turns Incoming calls back ON
        val phoneOn = NotificationFilterPolicy.setPackageAllowed(
            callsOff, "com.google.android.dialer", allowed = true, dialerPackages = dialers, knownPackages = known
        )
        assertTrue(phoneOn.calls)
        assertFalse("com.google.android.dialer" in phoneOn.mutedPackages)

        // Disabling Phone app turns Incoming calls OFF
        val phoneOff = NotificationFilterPolicy.setPackageAllowed(
            phoneOn, "com.google.android.dialer", allowed = false, dialerPackages = dialers, knownPackages = known
        )
        assertFalse(phoneOff.calls)
        assertTrue("com.google.android.dialer" in phoneOff.mutedPackages)
    }

    @Test
    fun `navigation alerts toggle and maps or nav apps stay synced in both directions`() {
        val navPkgs = NavigationAlertForwarder.SUPPORTED_PACKAGES
        val dialers = setOf("com.google.android.dialer")
        val known = setOf("com.google.android.apps.maps", "com.waze", "com.whatsapp")
        val initial = NotificationPrefs(enabled = true, navigationForwarding = false)

        val navOn = NotificationFilterPolicy.setNavigationForwarding(initial, true, navPkgs)
        assertTrue(navOn.navigationForwarding)
        assertFalse("com.google.android.apps.maps" in navOn.mutedPackages)

        // Disabling Maps while Waze stays allowed keeps navigationForwarding ON
        val mapsOff = NotificationFilterPolicy.setPackageAllowed(
            navOn, "com.google.android.apps.maps", allowed = false, dialerPackages = dialers, navPackages = navPkgs, knownPackages = known
        )
        assertTrue(mapsOff.navigationForwarding)

        // Disabling Waze too flips navigationForwarding OFF
        val allNavOff = NotificationFilterPolicy.setPackageAllowed(
            mapsOff, "com.waze", allowed = false, dialerPackages = dialers, navPackages = navPkgs, knownPackages = known
        )
        assertFalse(allNavOff.navigationForwarding)

        // Re-enabling Maps flips navigationForwarding back ON
        val mapsBackOn = NotificationFilterPolicy.setPackageAllowed(
            allNavOff, "com.google.android.apps.maps", allowed = true, dialerPackages = dialers, navPackages = navPkgs, knownPackages = known
        )
        assertTrue(mapsBackOn.navigationForwarding)
        assertFalse("com.google.android.apps.maps" in mapsBackOn.mutedPackages)
    }

    @Test
    fun `dnd exception contacts match by normalized digits or contact name only`() {
        val exceptions = listOf(
            WatchContact("Mom", "+91 98765 43210"),
            WatchContact("Dr. Patel", "555-0199")
        )
        assertTrue(
            NotificationFilterPolicy.matchesDndBypassContact(
                title = "Mom",
                body = "Incoming call",
                extraHints = emptyList(),
                contacts = exceptions
            )
        )
        assertTrue(
            NotificationFilterPolicy.matchesDndBypassContact(
                title = "09876543210",
                body = "Incoming call",
                extraHints = listOf("tel:%2B919876543210"),
                contacts = exceptions
            )
        )
        assertTrue(
            NotificationFilterPolicy.matchesDndBypassContact(
                title = "\u2068Mom\u2069",
                body = "\u202A+91 98765 43210\u202C",
                extraHints = emptyList(),
                contacts = exceptions
            )
        )
        assertFalse(
            NotificationFilterPolicy.matchesDndBypassContact(
                title = "Unknown Caller",
                body = "Incoming call",
                extraHints = listOf("+91 99999 00000"),
                contacts = exceptions
            )
        )
        assertFalse(
            NotificationFilterPolicy.matchesDndBypassContact(
                title = "Momentum App",
                body = "Reminder",
                extraHints = emptyList(),
                contacts = exceptions
            )
        )
    }

    @Test
    fun `call detection and callPerson fallback handle CallStyle without EXTRA_TITLE or category`() {
        assertTrue(
            WatchNotificationListener.isCallNotification(
                category = null,
                template = "android.app.Notification\$CallStyle",
                callType = -1
            )
        )
        assertTrue(
            WatchNotificationListener.isCallNotification(
                category = null,
                template = null,
                callType = 1
            )
        )
        assertFalse(
            WatchNotificationListener.isCallNotification(
                category = "msg",
                template = "android.app.Notification\$MessagingStyle",
                callType = -1
            )
        )
        org.junit.Assert.assertEquals(
            "Mom",
            WatchNotificationListener.resolveCallTitle(
                extraTitle = "",
                callPersonName = "Mom",
                callPersonUri = "tel:%2B919876543210",
                fallbackLabel = "Phone"
            )
        )
        org.junit.Assert.assertEquals(
            "+919876543210",
            WatchNotificationListener.resolveCallTitle(
                extraTitle = "   ",
                callPersonName = null,
                callPersonUri = "tel:%2B919876543210",
                fallbackLabel = "Phone"
            )
        )
        org.junit.Assert.assertEquals(
            com.cmfwatch.companion.ble.WatchCommands.Icon.PHONE,
            com.cmfwatch.companion.ble.WatchCommands.iconFor("com.samsung.android.incallui")
        )
    }
}

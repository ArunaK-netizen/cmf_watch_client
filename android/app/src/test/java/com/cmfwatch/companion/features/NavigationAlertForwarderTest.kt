package com.cmfwatch.companion.features

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationAlertForwarderTest {

    @Test
    fun parsesGoogleMapsAndOsmAndAndIgnoresOfflineMapDownloads() {
        val mapsStep = NavigationAlertForwarder.parseNotification(
            packageName = "com.google.android.apps.maps",
            title = "200 m",
            text = "Turn right onto MG Road",
            subText = "12 min · 3.4 km · 18:55 ETA"
        )
        assertNotNull(mapsStep)
        assertEquals("Nav · 200 m", mapsStep!!.title)
        assertEquals(200, mapsStep.distanceMeters)
        assertTrue(mapsStep.body.contains("Turn right onto MG Road"))

        val osmStep = NavigationAlertForwarder.parseNotification(
            packageName = "net.osmand.plus",
            title = "1.2 km · Keep left",
            text = "Ring Road"
        )
        assertNotNull(osmStep)
        assertEquals("Nav · 1.2 km", osmStep!!.title)
        assertEquals(1200, osmStep.distanceMeters)

        val offlineDownload = NavigationAlertForwarder.parseNotification(
            packageName = "com.google.android.apps.maps",
            title = "Downloading offline map",
            text = "42% complete"
        )
        assertNull(offlineDownload)
    }

    @Test
    fun forwardsNewManeuverImmediatelyAndThrottlesIntermediateDistanceTicks() {
        var gate = NavGateState()

        // Step 1 at 550 m -> forwarded (bucket 2)
        val s550 = NavigationAlertForwarder.parseNotification(
            "com.google.android.apps.maps", "550 m", "Turn right onto Oak St"
        )!!
        val d1 = NavigationAlertForwarder.evaluateMilestoneGate(s550, gate, nowMs = 10_000L)
        assertTrue(d1.shouldForward)
        gate = d1.nextState

        // Same maneuver counting down to 480 m / 320 m -> stays in bucket 2, suppressed
        val s480 = NavigationAlertForwarder.parseNotification(
            "com.google.android.apps.maps", "480 m", "Turn right onto Oak St"
        )!!
        val d2 = NavigationAlertForwarder.evaluateMilestoneGate(s480, gate, nowMs = 25_000L)
        assertFalse(d2.shouldForward)

        // Crosses into <= 250 m milestone (200 m) after cooldown -> forwarded (bucket 1)
        val s200 = NavigationAlertForwarder.parseNotification(
            "com.google.android.apps.maps", "200 m", "Turn right onto Oak St"
        )!!
        val d3 = NavigationAlertForwarder.evaluateMilestoneGate(s200, gate, nowMs = 28_000L)
        assertTrue(d3.shouldForward)
        gate = d3.nextState

        // Crosses into <= 80 m (50 m) within 5 seconds of previous alert -> cooldown suppresses duplicate buzz
        val s50Fast = NavigationAlertForwarder.parseNotification(
            "com.google.android.apps.maps", "50 m", "Turn right onto Oak St"
        )!!
        val d4 = NavigationAlertForwarder.evaluateMilestoneGate(s50Fast, gate, nowMs = 33_000L)
        assertFalse(d4.shouldForward)

        // Brand-new maneuver (different road) -> forwarded immediately once past 2s bounce guard
        val nextTurn = NavigationAlertForwarder.parseNotification(
            "com.google.android.apps.maps", "400 m", "Merge onto Highway 44"
        )!!
        val d5 = NavigationAlertForwarder.evaluateMilestoneGate(nextTurn, gate, nowMs = 35_000L)
        assertTrue(d5.shouldForward)
    }
}

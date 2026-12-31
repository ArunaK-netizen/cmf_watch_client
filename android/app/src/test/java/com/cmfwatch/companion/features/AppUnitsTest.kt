package com.cmfwatch.companion.features

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUnitsTest {

    @Test
    fun `mixed distance and temperature formatting supports imperial miles feet with celsius`() {
        val mixed = WatchSettings(distanceMetric = false, temperatureMetric = true)
        assertFalse(mixed.effectiveDistanceMetric())
        assertTrue(mixed.effectiveTemperatureMetric())

        assertEquals("6.21 mi", AppUnits.formatDistance(10.0f, mixed.effectiveDistanceMetric()))
        assertEquals("6.2 mi", AppUnits.formatDistance(10.0f, mixed.effectiveDistanceMetric(), decimals = 1))
        assertEquals("6.21 mph", AppUnits.formatSpeed(10.0, mixed.effectiveDistanceMetric()))
        assertEquals("8:03 /mi", AppUnits.formatPace(300.0, mixed.effectiveDistanceMetric()))
        assertEquals("8'03\"/mi", AppUnits.formatPaceCompact(300.0, mixed.effectiveDistanceMetric()))
        assertEquals("20°C", AppUnits.formatTemp(20, mixed.effectiveTemperatureMetric()))
        assertEquals("20°", AppUnits.formatTemp(20, mixed.effectiveTemperatureMetric(), includeUnit = false))
    }

    @Test
    fun `short distance formatting converts meters cleanly to feet or miles when imperial`() {
        assertEquals("450" to "m", AppUnits.formatShortDistanceMeters(450, distanceMetric = true))
        assertEquals("1.50" to "km", AppUnits.formatShortDistanceMeters(1500, distanceMetric = true))
        assertEquals("328" to "ft", AppUnits.formatShortDistanceMeters(100, distanceMetric = false))
        assertEquals("0.93" to "mi", AppUnits.formatShortDistanceMeters(1500, distanceMetric = false))
    }

    @Test
    fun `metric formatting and legacy WatchSettings fallback preserve defaults`() {
        assertEquals("5.00 km", AppUnits.formatDistance(5.0f, distanceMetric = true))
        assertEquals("5:00 /km", AppUnits.formatPace(300.0, distanceMetric = true))
        assertEquals("68°F", AppUnits.formatTemp(20, tempMetric = false))
        assertEquals(10.0f, AppUnits.milesToKm(AppUnits.kmToMiles(10.0f)), 0.001f)

        val unset = WatchSettings()
        assertNull(unset.effectiveDistanceMetricSetting())
        assertNull(unset.effectiveTemperatureMetricSetting())
        assertTrue(unset.effectiveDistanceMetric())
        assertTrue(unset.effectiveTemperatureMetric())

        val legacyImperial = WatchSettings(metricUnits = false)
        assertEquals(false, legacyImperial.effectiveDistanceMetricSetting())
        assertEquals(false, legacyImperial.effectiveTemperatureMetricSetting())
    }
}

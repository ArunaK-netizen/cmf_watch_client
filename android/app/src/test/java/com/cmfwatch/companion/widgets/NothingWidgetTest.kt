package com.cmfwatch.companion.widgets

import com.cmfwatch.companion.domain.models.HeartRateSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class NothingWidgetTest {

    @Test
    fun formatsStepsAndGoalToMatchMockup() {
        assertEquals("5,240", WidgetFormatter.formatSteps(5240))
        assertEquals("/ 6,000 STEPS", WidgetFormatter.formatStepGoal(6000))
    }

    @Test
    fun calculatesBatterySegmentsInTenPercentBuckets() {
        assertEquals(0, WidgetFormatter.batteryLitSegments(null))
        assertEquals(0, WidgetFormatter.batteryLitSegments(0))
        assertEquals(1, WidgetFormatter.batteryLitSegments(5))
        assertEquals(2, WidgetFormatter.batteryLitSegments(21))
        assertEquals(10, WidgetFormatter.batteryLitSegments(100))
    }

    @Test
    fun calculatesSleepScoreAndDuration() {
        assertEquals(11, WidgetFormatter.computeSleepScore(51, 480))
        assertEquals("0h 51m", WidgetFormatter.formatSleepDuration(51))
        assertEquals("7h 30m", WidgetFormatter.formatSleepDuration(450))
        assertNull(WidgetFormatter.computeSleepScore(null, 480))
    }

    @Test
    fun resolvesResponsiveWidgetLayoutModes() {
        assertEquals(
            WidgetLayoutMode.SQUARE_2X2,
            WidgetFormatter.resolveSizeMode(156, 156, supportsWide = true)
        )
        assertEquals(
            WidgetLayoutMode.WIDE_4X2,
            WidgetFormatter.resolveSizeMode(320, 156, supportsWide = true)
        )
        assertEquals(
            WidgetLayoutMode.COMPACT_2X1,
            WidgetFormatter.resolveSizeMode(156, 68, supportsCompact = true)
        )
        assertEquals(
            WidgetLayoutMode.SQUARE_2X2,
            WidgetFormatter.resolveSizeMode(156, 156, supportsCompact = true)
        )
    }

    @Test
    fun buildsSevenHeartRateBarsWithHighlights() {
        val base = Instant.parse("2026-12-11T00:00:00Z")
        val samples = listOf(
            HeartRateSample(base.plusSeconds(2 * 3600), 60, "0x0053"),
            HeartRateSample(base.plusSeconds(7 * 3600), 72, "0x0053"),
            HeartRateSample(base.plusSeconds(10 * 3600), 95, "0x0053"),
            HeartRateSample(base.plusSeconds(13 * 3600), 104, "0x0053"),
            HeartRateSample(base.plusSeconds(16 * 3600), 78, "0x0053"),
            HeartRateSample(base.plusSeconds(19 * 3600), 96, "0x0053"),
            HeartRateSample(base.plusSeconds(22 * 3600), 64, "0x0053")
        )
        val bars = WidgetFormatter.buildHrBars7(samples, ZoneOffset.UTC)
        assertEquals(7, bars.size)
        assertTrue(bars[3].isHighlighted)
        assertEquals("NORMAL", WidgetFormatter.spo2StatusLabel(97))
        assertEquals("LOW", WidgetFormatter.spo2StatusLabel(91))
    }

    @Test
    fun resolvesDarkAndLightWidgetPalettes() {
        assertTrue(NothingWidgetRenderer.resolveIsDark(com.cmfwatch.companion.storage.AppThemeMode.DARK, systemNight = false))
        assertTrue(!NothingWidgetRenderer.resolveIsDark(com.cmfwatch.companion.storage.AppThemeMode.LIGHT, systemNight = true))
        assertTrue(NothingWidgetRenderer.resolveIsDark(com.cmfwatch.companion.storage.AppThemeMode.SYSTEM, systemNight = true))
        assertTrue(!NothingWidgetRenderer.resolveIsDark(com.cmfwatch.companion.storage.AppThemeMode.SYSTEM, systemNight = false))

        val dark = NothingWidgetRenderer.paletteFor(dark = true)
        val light = NothingWidgetRenderer.paletteFor(dark = false)
        assertTrue(dark.dark && !light.dark)
        assertTrue(dark.cardBg != light.cardBg)
        assertTrue(dark.textPrimary != light.textPrimary)
    }
}

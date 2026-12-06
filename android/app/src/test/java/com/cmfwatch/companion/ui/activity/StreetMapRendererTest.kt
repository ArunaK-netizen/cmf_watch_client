package com.cmfwatch.companion.ui.activity

import com.cmfwatch.companion.domain.models.WorkoutGpsPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class StreetMapRendererTest {

    @Test
    fun `computeViewport fits track inside reserved clear band above bottom overlay`() {
        val t0 = Instant.parse("2026-12-05T14:04:00Z")
        val points = listOf(
            WorkoutGpsPoint(t0, 12.9716, 77.5946),
            WorkoutGpsPoint(t0.plusSeconds(60), 12.9760, 77.6010),
            WorkoutGpsPoint(t0.plusSeconds(120), 12.9810, 77.6080)
        )
        val vp = StreetMapRenderer.computeViewport(
            points = points,
            widthPx = 1080,
            heightPx = 1350,
            topReserveFraction = 0.16,
            bottomReserveFraction = 0.36
        )
        assertTrue(vp.zoom in 11..18)
        val projectedY = points.map { vp.project(it.latitude, it.longitude).second }
        // Track stays inside the clear map window (~216px..864px) rather than sitting behind bottom stats
        assertTrue("Expected minY > 180, got ${projectedY.min()}", projectedY.min() > 180f)
        assertTrue("Expected maxY < 900, got ${projectedY.max()}", projectedY.max() < 900f)
        assertEquals(0.5, StreetMapRenderer.mercatorWorldX(0.0), 1e-6)
        assertEquals(0.5, StreetMapRenderer.mercatorWorldY(0.0), 1e-6)
    }
}

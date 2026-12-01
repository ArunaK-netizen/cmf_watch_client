package com.cmfwatch.companion.features

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class WorldClockCatalogTest {

    @Test
    fun all125CitiesValidAndUnique() {
        assertEquals(125, WorldClockCatalog.ALL.size)
        assertEquals((1..125).toSet(), WorldClockCatalog.ALL.map { it.id }.toSet())
        for (city in WorldClockCatalog.ALL) {
            assertNotNull("Missing ZoneId for ${city.name}", ZoneId.of(city.zoneId))
        }
        assertEquals("New Delhi", WorldClockCatalog.byId(110)?.name)
        assertEquals("London", WorldClockCatalog.byId(67)?.name)
    }

    @Test
    fun computeDstSpecComputesValidOffsets() {
        val london = WorldClockCatalog.byId(67)!!
        // July 2026: London is on BST (UTC+1, so +3600s over standardOffsetSec=0)
        val summer = Instant.parse("2026-07-01T12:00:00Z")
        val spec = WorldClockCatalog.computeDstSpec(london, summer)
        assertEquals(67, spec.cityId)
        assertEquals(3600, spec.dstOffsetSeconds)
        assertTrue(spec.dstStartEpochSec <= summer.epochSecond)
        assertTrue(spec.dstEndEpochSec > summer.epochSecond)

        val tokyo = WorldClockCatalog.byId(30)!!
        val tokyoSpec = WorldClockCatalog.computeDstSpec(tokyo, summer)
        assertEquals(0, tokyoSpec.dstOffsetSeconds)
    }
}

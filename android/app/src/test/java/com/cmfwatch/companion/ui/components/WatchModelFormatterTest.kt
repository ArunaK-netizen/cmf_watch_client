package com.cmfwatch.companion.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchModelFormatterTest {

    @Test
    fun formatsCommonCmfModelsWithoutDuplicatingBrand() {
        assertEquals("Watch Pro 2", WatchModelFormatter.formatBadge("CMF Watch Pro 2"))
        assertEquals("Watch Pro 2", WatchModelFormatter.formatBadge("CMF by Nothing Watch Pro 2"))
        assertEquals("Watch 3 Pro", WatchModelFormatter.formatBadge("CMF Watch 3 Pro"))
        assertEquals("Watch Pro", WatchModelFormatter.formatBadge("CMF Watch Pro"))
        assertEquals("WATCH", WatchModelFormatter.formatBadge(null))
    }

    @Test
    fun stripsTrailingBleIdsAndCompactsLongNamesIntelligently() {
        assertEquals("Watch Pro 2", WatchModelFormatter.formatBadge("CMF Watch Pro 2 (A1B2)"))
        val shortened = WatchModelFormatter.formatBadge("CMF Nothing SuperChrono Limited Edition 3")
        assertTrue(shortened.length <= 15)
        assertTrue(shortened.contains("3") || shortened.endsWith("…"))
    }
}

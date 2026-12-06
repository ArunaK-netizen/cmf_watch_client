package com.cmfwatch.companion.ui.settings

import com.cmfwatch.companion.features.WatchWidgetCatalog
import com.cmfwatch.companion.features.WatchWidgetItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WatchWidgetLayoutTest {

    @Test
    fun `packs wide and compact widgets into two-slot watch rows`() {
        // Wide(25) + Compact(46) + Compact(35) -> Row 0: full-width(25), Row 1: (46, 35)
        val rows = layoutWatchWidgetRows(
            listOf(WatchWidgetItem(25), WatchWidgetItem(46), WatchWidgetItem(35))
        )
        assertEquals(2, rows.size)
        assertTrue(rows[0].isFullWidth)
        assertEquals(25, rows[0].left?.widgetId)
        assertFalse(rows[1].isFullWidth)
        assertEquals(46, rows[1].left?.widgetId)
        assertEquals(35, rows[1].right?.widgetId)
    }

    @Test
    fun `leaves empty slots when card has fewer than 4 slots`() {
        val rows = layoutWatchWidgetRows(listOf(WatchWidgetItem(3)))
        assertEquals(2, rows.size)
        assertFalse(rows[0].isFullWidth)
        assertEquals(3, rows[0].left?.widgetId)
        assertNull(rows[0].right)
        assertNull(rows[1].left)
        assertNull(rows[1].right)
    }

    @Test
    fun `every valid watch widget id maps to a bundled official png asset`() {
        val assetsDir = listOf(
            File("app/src/main/assets/watch_widgets"),
            File("src/main/assets/watch_widgets"),
            File("android/app/src/main/assets/watch_widgets")
        ).firstOrNull { it.isDirectory }
        assertNotNull("watch_widgets assets dir missing", assetsDir)

        for (id in WatchWidgetCatalog.VALID_WIDGET_IDS) {
            val fileName = WatchWidgetCatalog.widgetAssetFile(id)
            assertNotNull("Missing asset mapping for widgetId=$id", fileName)
            assertTrue("Missing PNG file $fileName for widgetId=$id", File(assetsDir, fileName!!).isFile)
        }
    }
}

package com.cmfwatch.companion.ui.device

import org.junit.Assert.assertEquals
import org.junit.Test

class WatchFormFactorTest {

    @Test
    fun mapsAdvertisedNamesToCorrectWatchChassis() {
        assertEquals(WatchFormFactor.WATCH_PRO_2, WatchFormFactor.fromDeviceName("CMF Watch Pro 2-BA70"))
        assertEquals(WatchFormFactor.WATCH_PRO_2, WatchFormFactor.fromDeviceName("CMF Watch Pro 2"))
        assertEquals(WatchFormFactor.WATCH_PRO, WatchFormFactor.fromDeviceName("CMF Watch Pro-1234"))
        assertEquals(WatchFormFactor.WATCH_PRO, WatchFormFactor.fromDeviceName("Watch Pro"))
        assertEquals(WatchFormFactor.WATCH_3_PRO, WatchFormFactor.fromDeviceName("CMF Watch 3 Pro-99AA"))
        assertEquals(WatchFormFactor.WATCH_PRO_2, WatchFormFactor.fromDeviceName(null))
    }
}

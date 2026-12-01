package com.cmfwatch.companion.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseVersionTest {

    @Test
    fun parsesReleaseTagsWithAndWithoutBuildNumbers() {
        val ci = ReleaseVersion.parse("v1.1.0-build.7")
        assertNotNull(ci)
        assertEquals(ReleaseVersion.Parsed(1, 1, 0, 7), ci)

        val plain = ReleaseVersion.parse("v1.2.3")
        assertNotNull(plain)
        assertEquals(ReleaseVersion.Parsed(1, 2, 3, 0), plain)
    }

    @Test
    fun detectsSemverAndCiBuildUpdatesWithoutLooping() {
        assertTrue(ReleaseVersion.isUpdateAvailable("v1.2.0-build.1", "1.1.0", currentCiBuild = 5))
        assertTrue(ReleaseVersion.isUpdateAvailable("v1.1.0-build.6", "1.1.0", currentCiBuild = 5))
        assertFalse(ReleaseVersion.isUpdateAvailable("v1.1.0-build.5", "1.1.0", currentCiBuild = 5))
        assertFalse(ReleaseVersion.isUpdateAvailable("v1.1.0-build.4", "1.1.0", currentCiBuild = 5))
        assertFalse(ReleaseVersion.isUpdateAvailable("v1.1.0-build.5", "1.1.0", currentCiBuild = 0, includeLocalToCi = false))
        assertTrue(ReleaseVersion.isUpdateAvailable("v1.1.0-build.5", "1.1.0", currentCiBuild = 0, includeLocalToCi = true))
    }
}

package com.cmfwatch.companion.ui.device

import com.cmfwatch.companion.features.FmcFace
import org.junit.Assert.assertEquals
import org.junit.Test

class WatchFaceGallerySortTest {

    private val faces = listOf(
        face("a", "Amber", downloads = 10, likes = 3, created = "2024-02-01T00:00:00Z"),
        face("b", "Blue", downloads = 50, likes = 1, created = "2024-03-01 00:00:00.000Z"),
        face("c", "Cyan", downloads = 50, likes = 8, created = "2024-01-01T00:00:00Z"),
        face("d", "Delta", downloads = 0, likes = 9, created = "")
    )

    @Test
    fun `sorts by downloads and likes with deterministic ties`() {
        assertEquals(listOf("b", "c", "a", "d"), ids(FaceSortOrder.MOST_DOWNLOADED))
        assertEquals(listOf("d", "a", "b", "c"), ids(FaceSortOrder.LEAST_DOWNLOADED))
        assertEquals(listOf("d", "c", "a", "b"), ids(FaceSortOrder.MOST_LIKED))
    }

    @Test
    fun `sorts created dates in both directions and keeps missing dates last`() {
        assertEquals(listOf("b", "a", "c", "d"), ids(FaceSortOrder.NEWEST))
        assertEquals(listOf("c", "a", "b", "d"), ids(FaceSortOrder.OLDEST))
    }

    @Test
    fun `sorts names alphabetically`() {
        assertEquals(listOf("a", "b", "c", "d"), ids(FaceSortOrder.NAME_AZ))
    }

    @Test
    fun `categorizes faces by name and description keywords`() {
        assertEquals(WatchFaceCategory.DIGITAL, categorizeWatchFace(face("1", "CMF Stack", 0, 0, "", desc = "Pixel dot matrix dial")))
        assertEquals(WatchFaceCategory.ANALOG, categorizeWatchFace(face("2", "Classic Chronograph", 0, 0, "")))
        assertEquals(WatchFaceCategory.FITNESS, categorizeWatchFace(face("3", "Runner HUD", 0, 0, "", desc = "Steps and heart rate")))
        assertEquals(WatchFaceCategory.MINIMAL, categorizeWatchFace(face("4", "Pure Minimal", 0, 0, "")))
        assertEquals(WatchFaceCategory.GRAPHIC, categorizeWatchFace(face("5", "SpaceCat", 0, 0, "", desc = "Cute cat in space")))
        assertEquals(WatchFaceCategory.OTHER, categorizeWatchFace(face("6", "Horizon", 0, 0, "", desc = "Inspired by Nothing")))
    }

    @Test
    fun `filters by category query and favorites`() {
        val sample = listOf(
            face("1", "Retro Digital", 10, 1, ""),
            face("2", "Diver Analog", 20, 2, "", desc = "Classic watch hands"),
            face("3", "Clean Slate", 30, 3, "", desc = "Minimal dark theme")
        )
        val analogOnly = filterWatchFaces(sample, WatchFaceCategory.ANALOG, emptySet(), false, "")
        assertEquals(listOf("2"), analogOnly.map { it.id })

        val favMinimal = filterWatchFaces(sample, WatchFaceCategory.MINIMAL, setOf("3"), true, "dark")
        assertEquals(listOf("3"), favMinimal.map { it.id })
    }

    private fun ids(order: FaceSortOrder) = sortWatchFaces(faces, order).map { it.id }

    private fun face(
        id: String,
        name: String,
        downloads: Int,
        likes: Int,
        created: String,
        desc: String = ""
    ) = FmcFace(
        id = id,
        name = name,
        description = desc,
        creator = "",
        device = "watch_pro_2",
        downloads = downloads,
        likes = likes,
        created = created,
        previewUrl = null,
        binUrl = null
    )
}

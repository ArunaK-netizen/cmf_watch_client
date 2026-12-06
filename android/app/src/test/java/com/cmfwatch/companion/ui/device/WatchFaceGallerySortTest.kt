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

    private fun ids(order: FaceSortOrder) = sortWatchFaces(faces, order).map { it.id }

    private fun face(
        id: String,
        name: String,
        downloads: Int,
        likes: Int,
        created: String
    ) = FmcFace(
        id = id,
        name = name,
        description = "",
        creator = "",
        device = "watch_pro_2",
        downloads = downloads,
        likes = likes,
        created = created,
        previewUrl = null,
        binUrl = null
    )
}

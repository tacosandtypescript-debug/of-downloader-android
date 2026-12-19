package com.tacosandtypescript.ofdownloader.gallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GallerySortTest {

    private data class Item(val name: String, val creator: String, val published: Long, val downloaded: Long)

    private val items = listOf(
        Item("b.jpg", "Zeta", published = 100, downloaded = 5),
        Item("a.jpg", "Alfa", published = 300, downloaded = 1),
        Item("c.jpg", "alfa", published = 200, downloaded = 9),
    )

    private fun keys(item: Item) = SortKeys(item.name, item.creator, item.published, item.downloaded)

    @Test
    fun newestFirstByPublicationDate() {
        val sorted = GallerySort.sortItems(items, SortOrder.NEWEST, ::keys)
        assertEquals(listOf(300L, 200L, 100L), sorted.map { it.published })
    }

    @Test
    fun oldestFirstByPublicationDate() {
        val sorted = GallerySort.sortItems(items, SortOrder.OLDEST, ::keys)
        assertEquals(listOf(100L, 200L, 300L), sorted.map { it.published })
    }

    @Test
    fun byCreatorIgnoresCase() {
        val sorted = GallerySort.sortItems(items, SortOrder.NAME, ::keys)
        assertEquals(listOf("Alfa", "alfa", "Zeta"), sorted.map { it.creator })
    }

    @Test
    fun byDownloadDateNewestFirst() {
        val sorted = GallerySort.sortItems(items, SortOrder.DOWNLOADED, ::keys)
        assertEquals(listOf(9L, 5L, 1L), sorted.map { it.downloaded })
    }

    @Test
    fun searchIsCaseInsensitiveAndEmptyMatchesAll() {
        assertTrue(GallerySort.matchesQuery("ALF", "modelo alfa"))
        assertTrue(GallerySort.matchesQuery("  ", "cualquiera"))
        assertFalse(GallerySort.matchesQuery("zzz", "modelo", "archivo.jpg"))
    }
}

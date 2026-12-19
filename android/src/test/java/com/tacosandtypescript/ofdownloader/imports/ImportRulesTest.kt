package com.tacosandtypescript.ofdownloader.imports

import org.junit.Assert.*
import org.junit.Test

class ImportRulesTest {
    private val ext = mapOf("mp4" to "video/mp4", "jpg" to "image/jpeg")

    @Test fun kindFromMime() {
        assertEquals("IMAGE", ImportRules.kindOf("image/png", "a.png"))
        assertEquals("VIDEO", ImportRules.kindOf("video/mp4", "a.mp4"))
        assertNull(ImportRules.kindOf("application/pdf", "a.pdf"))
    }
    @Test fun genericMimeFallsBackToExtension() {
        assertEquals("VIDEO", ImportRules.kindOf("application/octet-stream", "clip.MP4") { ext[it] })
        assertEquals("IMAGE", ImportRules.kindOf(null, "foto.jpg") { ext[it] })
        assertNull(ImportRules.kindOf(null, "nota.txt") { ext[it] })
    }
    @Test fun albumIdsNeverCollideWithCreatorsOrFavorites() {
        assertEquals(-1001L, ImportRules.nextAlbumId(emptyList()))
        assertEquals(-1003L, ImportRules.nextAlbumId(listOf(-1000L, -1001L, -1002L, 55L, -1L)))
        assertTrue(ImportRules.isAlbum(-1000L)); assertFalse(ImportRules.isAlbum(-1L)); assertFalse(ImportRules.isAlbum(123L))
    }
    @Test fun albumNameCleaning() {
        assertEquals("Mis viajes", ImportRules.cleanAlbumName("  Mis   viajes "))
        assertNull(ImportRules.cleanAlbumName("   "))
        assertEquals(60, ImportRules.cleanAlbumName("x".repeat(100))!!.length)
    }
    @Test fun fileNames() {
        assertEquals("a_b.jpg", ImportRules.fileName("a/b.jpg", 1, "IMAGE"))
        assertEquals("importado_7.mp4", ImportRules.fileName("", 7, "VIDEO"))
    }
}

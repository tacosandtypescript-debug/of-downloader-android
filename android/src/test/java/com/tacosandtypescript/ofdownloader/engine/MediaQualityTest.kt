package com.tacosandtypescript.ofdownloader.engine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaQualityTest {
    private fun classify(json: String) = MediaExtraction.classify(JSONObject(json))

    @Test fun originalBeatsFullAndNeverUsesThumb() {
        val c = classify("""{"id":1,"type":"photo","source":{"source":"https://cdn.onlyfans.com/orig.jpg","width":4000,"height":3000},
            "files":{"full":{"url":"https://cdn.onlyfans.com/full.jpg","width":1920,"height":1440},"thumb":{"url":"https://cdn.onlyfans.com/t.jpg"},"preview":{"url":"https://cdn.onlyfans.com/p.jpg"}}}""")
        assertEquals(MediaStatus.DIRECT, c.status)
        assertEquals("https://cdn.onlyfans.com/orig.jpg", c.url)
        assertEquals(MediaQuality.ORIGINAL, c.quality?.tier)
        assertFalse(c.fallback)
    }

    @Test fun highestVideoResolutionWins() {
        val c = classify("""{"id":2,"type":"video","videoSources":{"240":"https://cdn.onlyfans.com/240.mp4","720":"https://cdn.onlyfans.com/720.mp4","1080":"https://cdn.onlyfans.com/1080.mp4"},
            "files":{"preview":{"url":"https://cdn.onlyfans.com/prev.mp4"}}}""")
        assertEquals("https://cdn.onlyfans.com/1080.mp4", c.url)
    }

    @Test fun fullSourcesPickLargestPixels() {
        val c = classify("""{"id":3,"type":"video","files":{"full":{"url":"https://cdn.onlyfans.com/a.mp4","sources":[
            {"url":"https://cdn.onlyfans.com/s.mp4","width":640,"height":360},{"url":"https://cdn.onlyfans.com/b.mp4","width":3840,"height":2160}]}}}""")
        assertEquals("https://cdn.onlyfans.com/b.mp4", c.url)
    }

    @Test fun previewOnlyIsNotSavedAsTheMedia() {
        val c = classify("""{"id":4,"type":"photo","files":{"thumb":{"url":"https://cdn.onlyfans.com/t.jpg"},"preview":{"url":"https://cdn.onlyfans.com/p.jpg"}}}""")
        assertEquals(MediaStatus.PREVIEW_ONLY, c.status)
        assertNull(c.url)
    }

    @Test fun thumbnailUrlIsNeverChosenEvenIfListedAsDirect() {
        val c = classify("""{"id":5,"type":"photo","url":"https://cdn.onlyfans.com/t.jpg","files":{"thumb":{"url":"https://cdn.onlyfans.com/t.jpg"}}}""")
        assertEquals(MediaStatus.PREVIEW_ONLY, c.status)
    }

    @Test fun playlistOriginalFallsBackToDirectFileAndIsReported() {
        val c = classify("""{"id":6,"type":"video","source":{"source":"https://cdn.onlyfans.com/x/index.m3u8"},"files":{"full":{"url":"https://cdn.onlyfans.com/v.mp4"}}}""")
        assertEquals(MediaStatus.DIRECT, c.status)
        assertEquals("https://cdn.onlyfans.com/v.mp4", c.url)
        assertTrue(c.fallback)
    }

    @Test fun lockedStaysLockedEvenWithUrls() {
        val c = classify("""{"id":7,"type":"photo","canView":false,"source":{"source":"https://cdn.onlyfans.com/o.jpg"}}""")
        assertEquals(MediaStatus.LOCKED, c.status)
        assertNull(c.url)
    }

    @Test fun nonHttpsSourcesAreIgnored() {
        val c = classify("""{"id":8,"type":"photo","source":{"source":"http://cdn.onlyfans.com/o.jpg"},"files":{"full":{"url":"https://cdn.onlyfans.com/f.jpg"}}}""")
        assertEquals("https://cdn.onlyfans.com/f.jpg", c.url)
    }

    @Test fun integrityChecks() {
        assertTrue(MediaIntegrity.looksLikeTextError("<!DOCTYPE html>".toByteArray()))
        assertTrue(MediaIntegrity.looksLikeTextError("{\"error\":1}".toByteArray()))
        assertFalse(MediaIntegrity.looksLikeTextError(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())))
        assertTrue(MediaIntegrity.wrongContentType("text/html; charset=utf-8"))
        assertFalse(MediaIntegrity.wrongContentType("image/jpeg"))
        assertFalse(MediaIntegrity.wrongContentType("video/mp4"))
        assertFalse(MediaIntegrity.wrongContentType(null))
        assertEquals(1000L, MediaIntegrity.expectedTotal(200, 0, 1000, null))
        assertEquals(5000L, MediaIntegrity.expectedTotal(206, 1000, 4000, "bytes 1000-4999/5000"))
        assertEquals(5000L, MediaIntegrity.expectedTotal(206, 1000, 4000, null))
        assertNull(MediaIntegrity.expectedTotal(200, 0, -1, null))
    }
}

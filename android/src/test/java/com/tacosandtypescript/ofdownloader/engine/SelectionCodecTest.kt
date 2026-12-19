package com.tacosandtypescript.ofdownloader.engine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SelectionCodecTest {
    @Test
    fun roundTripsWholePostsAndSingleMedia() {
        val raw = SelectionCodec.encode(mapOf(10L to null, 20L to setOf(7L, 5L)))
        assertEquals("10,20:5:7", raw)
        assertEquals(listOf(10L to null, 20L to setOf(5L, 7L)), SelectionCodec.decode(raw))
    }

    @Test
    fun readsOldJobsWithOnlyPostIds() {
        assertEquals(listOf(1L to null, 2L to null), SelectionCodec.decode("1,2"))
        assertEquals(emptyList<Pair<Long, Set<Long>?>>(), SelectionCodec.decode(""))
    }

    @Test
    fun thumbnailIsSeparateFromDownloadUrl() {
        val media = JSONObject(
            """{"id":1,"type":"photo","files":{"full":{"url":"https://cdn.example/full.jpg"},"thumb":{"url":"https://cdn.example/t.jpg"}}}""",
        )
        assertEquals("https://cdn.example/t.jpg", MediaExtraction.thumbOf(media))
        assertEquals("https://cdn.example/full.jpg", MediaExtraction.classify(media).url)
        assertNull(MediaExtraction.thumbOf(JSONObject("""{"id":2}""")))
    }
}

package com.tacosandtypescript.ofdownloader.engine

import com.tacosandtypescript.ofdownloader.gallery.MediaNaming
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TargetsTest {

    @Test
    fun profileUsernameAcceptsNameHandleAndOwnProfileLinks() {
        assertEquals("modelo.1", Targets.profileUsername("modelo.1"))
        assertEquals("modelo", Targets.profileUsername("@modelo"))
        assertEquals("modelo", Targets.profileUsername("https://onlyfans.com/modelo/media"))
    }

    @Test
    fun profileUsernameRejectsOtherSitesAndBadNames() {
        assertNull(Targets.profileUsername("https://evil.com/modelo"))
        assertNull(Targets.profileUsername("modelo!"))
        assertNull(Targets.profileUsername(""))
    }

    @Test
    fun postIdAcceptsNumbersAndPostLinks() {
        assertEquals(123L, Targets.postId("123"))
        assertEquals(456L, Targets.postId("https://onlyfans.com/post/456"))
        assertNull(Targets.postId("0"))
        assertNull(Targets.postId("https://evil.com/post/456"))
    }
}

class MediaExtractionTest {

    @Test
    fun photoWithHttpsFullUrlIsDownloadableImage() {
        val media = JSONObject(
            """{"id":1,"type":"photo","files":{"full":{"url":"https://cdn.onlyfans.com/a/b/pic.jpg"}}}""",
        )
        val candidate = MediaExtraction.classify(media)
        assertEquals(MediaStatus.DIRECT, candidate.status)
        assertEquals(MediaKind.IMAGE, candidate.kind)
        assertEquals(".jpg", candidate.extension)
    }

    @Test
    fun videoUsesItsExtension() {
        val media = JSONObject("""{"id":2,"type":"video","files":{"full":{"url":"https://cdn.onlyfans.com/clip.MP4"}}}""")
        val candidate = MediaExtraction.classify(media)
        assertEquals(MediaStatus.DIRECT, candidate.status)
        assertEquals(MediaKind.VIDEO, candidate.kind)
        assertEquals(".mp4", candidate.extension)
    }

    @Test
    fun lockedAndDrmItemsAreNotDownloaded() {
        assertEquals(MediaStatus.LOCKED, MediaExtraction.classify(JSONObject("""{"id":3,"type":"photo","canView":false}""")).status)
        assertEquals(MediaStatus.DRM, MediaExtraction.classify(JSONObject("""{"id":4,"type":"video","isDrm":true}""")).status)
    }

    @Test
    fun streamingPlaylistsAreUnsupported() {
        val media = JSONObject("""{"id":5,"type":"video","files":{"full":{"url":"https://cdn.onlyfans.com/x/index.m3u8"}}}""")
        assertEquals(MediaStatus.UNSUPPORTED, MediaExtraction.classify(media).status)
    }

    @Test
    fun missingUrlIsMissing() {
        assertEquals(MediaStatus.MISSING, MediaExtraction.classify(JSONObject("""{"id":6,"type":"photo"}""")).status)
    }

    @Test
    fun publishTimeAcceptsNumbersAndStrings() {
        assertEquals(1_700_000_000_500L, MediaExtraction.publishedAtMs(JSONObject("""{"postedAtPrecise":"1700000000.5"}""")))
        assertEquals(1_700_000_000_000L, MediaExtraction.publishedAtMs(JSONObject("""{"createdAt":1700000000}""")))
        assertNull(MediaExtraction.publishedAtMs(JSONObject("""{}""")))
    }
}

class MediaNamingTest {

    @Test
    fun safeNameStripsUnsafeCharactersAndFallsBack() {
        assertEquals("a_b_c", MediaNaming.safeName("a/b c", "x"))
        assertEquals("fb", MediaNaming.safeName("..", "fb"))
        assertEquals("fb", MediaNaming.safeName(null, "fb"))
    }

    @Test
    fun fileNameIsUtcDateThenIds() {
        assertEquals("19700101_1_2.jpg", MediaNaming.fileName(0L, 1L, 2L, ".jpg"))
        assertEquals("imagenes", MediaNaming.folderFor(MediaKind.IMAGE))
        assertEquals("videos", MediaNaming.folderFor(MediaKind.VIDEO))
    }
}

class OfApiClientPagingTest {

    @Test
    fun arrayResponseHasNoMoreFlag() {
        val (items, more) = OfApiClient.itemsAndMore(org.json.JSONArray("""[{"id":1},{"id":2}]"""))
        assertEquals(2, items.size)
        assertNull(more)
    }

    @Test
    fun objectResponseUsesHasMoreWhenPresent() {
        val (_, more) = OfApiClient.itemsAndMore(JSONObject("""{"list":[{"id":1}],"hasMore":true}"""))
        assertEquals(true, more)
        val (_, done) = OfApiClient.itemsAndMore(JSONObject("""{"list":[{"id":1}],"hasMore":false}"""))
        assertEquals(false, done)
    }

    @Test
    fun nestedDataIsUnwrapped() {
        val (items, _) = OfApiClient.itemsAndMore(JSONObject("""{"data":{"list":[{"id":1},{"id":2}]}}"""))
        assertEquals(2, items.size)
    }
}

package com.tacosandtypescript.ofdownloader.quick

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickLinksTest {
    private val xUrl = "https://x.com/ant0ninh0__/status/2134143159756283926/video/1?a=J5O6iEI3C1915dRQ2hA&s=46"

    @Test
    fun firstUrlInFindsLinkInsideText() {
        assertEquals("https://x.com/a/status/12345", QuickLinks.firstUrlIn("mira esto https://x.com/a/status/12345."))
        assertNull(QuickLinks.firstUrlIn("sin enlace"))
        assertNull(QuickLinks.firstUrlIn(null))
    }

    @Test
    fun parseAcceptsHttpsLinkAndDropsTrackingButKeepsOtherParams() {
        val parsed = QuickLinks.parse(xUrl) as LinkInput.Valid
        assertEquals("https://x.com/ant0ninh0__/status/2134143159756283926/video/1?a=J5O6iEI3C1915dRQ2hA", parsed.url)
    }

    @Test
    fun parseRejectsUnsafeOrMalformedInput() {
        assertInvalid("")
        assertInvalid("   ")
        assertInvalid("hola, esto no es un enlace")
        assertInvalid("http://x.com/a/status/12345")
        assertInvalid("https://usuario:clave@x.com/a")
        assertInvalid("https://localhost/video.mp4")
        assertInvalid("https://192.168.0.10/video.mp4")
        assertInvalid("https://servidor/video.mp4")
        assertInvalid("https://ejemplo.com:8443/video.mp4")
    }

    @Test
    fun redactKeepsOnlySchemeHostAndPath() {
        assertEquals("https://x.com/ant0ninh0__/status/2134143159756283926/video/1", QuickLinks.redact(xUrl))
    }

    @Test
    fun withoutTrackingRemovesKnownTrackingKeys() {
        assertNull(QuickLinks.withoutTracking("utm_source=a&fbclid=b&s=46"))
        assertEquals("v=1", QuickLinks.withoutTracking("utm_campaign=x&v=1&t=10"))
        assertNull(QuickLinks.withoutTracking(null))
    }

    @Test
    fun mediaIdIsStablePositiveAndDependsOnTheLink() {
        val a = QuickLinks.mediaIdFor("https://x.com/a/status/1")
        assertEquals(a, QuickLinks.mediaIdFor("https://x.com/a/status/1"))
        assertTrue(a > 0)
        assertNotEquals(a, QuickLinks.mediaIdFor("https://x.com/a/status/2"))
    }

    @Test
    fun fileNameComesFromPathWithoutQuery() {
        assertEquals("Big Buck.mp4", QuickLinks.fileNameOf("https://h.example/v/Big%20Buck.mp4?token=abc"))
        assertEquals("vídeo", QuickLinks.fileNameOf("https://h.example/"))
    }

    private fun assertInvalid(raw: String) {
        assertTrue("debería rechazarse: '$raw'", QuickLinks.parse(raw) is LinkInput.Invalid)
    }
}

class XLinkProviderTest {
    private val provider = XLinkProvider()

    @Test
    fun parsesUserStatusLinkOfXAndTwitterHosts() {
        val ref = XLinkProvider.parse("https://x.com/ant0ninh0__/status/2134143159756283926/video/1?a=1")
        assertEquals("ant0ninh0__", ref?.user)
        assertEquals("2134143159756283926", ref?.statusId)
        assertEquals("ant0ninh0__", XLinkProvider.parse("https://mobile.twitter.com/ant0ninh0__/status/2134143159756283926")?.user)
    }

    @Test
    fun parsesWebStatusLinkWithoutUser() {
        val ref = XLinkProvider.parse("https://x.com/i/web/status/2134143159756283926")
        assertNull(ref?.user)
        assertEquals("2134143159756283926", ref?.statusId)
    }

    @Test
    fun rejectsOtherHostsSchemesAndPaths() {
        assertNull(XLinkProvider.parse("https://example.com/a/status/2134143159756283926"))
        assertNull(XLinkProvider.parse("http://x.com/a/status/2134143159756283926"))
        assertNull(XLinkProvider.parse("https://x.com/a/likes"))
        assertNull(XLinkProvider.parse("https://x.com/a/status/12"))
    }

    @Test
    fun canonicalDropsQueryAndIsUsedAsQueueKey() {
        val url = "https://x.com/ant0ninh0__/status/2134143159756283926/video/1?a=secreto&s=46"
        assertEquals("https://x.com/ant0ninh0__/status/2134143159756283926", provider.canonical(url))
        assertFalse(provider.canonical(url).contains("secreto"))
    }

    @Test
    fun resolveReportsHonestlyThatXIsNotIntegrated() = kotlinx.coroutines.runBlocking {
        val result = provider.resolve("https://x.com/a/status/2134143159756283926")
        assertTrue(result is Resolution.Unsupported)
    }
}

class DirectVideoProviderTest {
    @Test
    fun matchesOnlyHttpsVideoFilesOutsideOnlyFans() {
        val p = DirectVideoProvider()
        assertTrue(p.matches("https://cdn.example.com/media/clip.mp4?sig=abc"))
        assertTrue(p.matches("https://cdn.example.com/media/CLIP.WEBM"))
        assertFalse(p.matches("http://cdn.example.com/clip.mp4"))
        assertFalse(p.matches("https://cdn.example.com/pagina.html"))
        assertFalse(p.matches("https://cdn.example.com/"))
    }

    @Test
    fun totalBytesUsesContentRangeForPartialResponses() {
        assertEquals(991017L, DirectVideoProvider.totalBytes(206, "bytes 0-0/991017", 1L))
        assertEquals(500L, DirectVideoProvider.totalBytes(200, null, 500L))
        assertEquals(-1L, DirectVideoProvider.totalBytes(200, null, -1L))
    }

    @Test
    fun bestOptionPrefersHeightThenBitrate() {
        val options = listOf(
            VideoOption("360", "u1", 360, 800_000, 10),
            VideoOption("720 bajo", "u2", 720, 1_000_000, 20),
            VideoOption("720 alto", "u3", 720, 2_500_000, 30),
        )
        assertEquals("720 alto", options.best()?.label)
        assertNull(emptyList<VideoOption>().best())
    }
}

class QuickPrecheckTest {
    @Test
    fun precheckAcceptsSupportedLinksAndExplainsTheRest() {
        assertNull(QuickDownloadManager.precheck("https://x.com/a/status/2134143159756283926"))
        assertNull(QuickDownloadManager.precheck("https://cdn.example.com/clip.mp4"))
        assertTrue(QuickDownloadManager.precheck("https://ejemplo.com/pagina")!!.contains("no es compatible"))
        assertTrue(QuickDownloadManager.precheck("no es un enlace")!!.isNotEmpty())
    }

    @Test
    fun precheckSendsOnlyFansLinksToTheCreatorFlow() {
        assertEquals(QuickDownloadManager.ONLYFANS, QuickDownloadManager.precheck("https://onlyfans.com/alguien/post/1"))
    }
}

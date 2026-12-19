package com.tacosandtypescript.ofdownloader.subscriptions

import com.tacosandtypescript.ofdownloader.engine.*
import kotlinx.coroutines.test.runTest
import org.json.*
import org.junit.Assert.*
import org.junit.Test

/** Datos ficticios únicamente para contratos y paginación; nunca acreditan la prueba de cuenta real. */
class SubscriptionsReaderTest {
    @Test fun readsEveryPageAndDeduplicatesOverlappingEntries() = runTest {
        val urls = mutableListOf<String>()
        val reader = SubscriptionsReader { url ->
            urls.add(url)
            if (urls.size == 1) JSONObject("""{"list":[{"id":1},{"id":2}],"hasMore":true}""")
            else JSONObject("""{"list":[{"id":2},{"id":3}],"hasMore":false}""")
        }
        assertEquals(listOf(1L, 2L, 3L), reader.read().map { it.getLong("id") })
        assertTrue(urls[1].contains("offset=2"))
        assertTrue(urls.all { "type=active" in it })
    }
    @Test fun fullArrayWithoutFlagRequestsFollowingPage() = runTest {
        var calls = 0
        val reader = SubscriptionsReader {
            calls++
            if (calls == 1) JSONArray((1..10).map { JSONObject().put("id", it) }) else JSONArray()
        }
        assertEquals(10, reader.read().size)
        assertEquals(2, calls)
    }
    @Test fun emptySuccessIsEmptyRatherThanAnError() = runTest {
        assertTrue(SubscriptionsReader { JSONObject("""{"list":[],"hasMore":false}""") }.read().isEmpty())
    }
    @Test fun remoteFailureNeverBecomesEmptySuccess() = runTest {
        try {
            SubscriptionsReader { throw ApiException("OnlyFans rechazó la consulta (HTTP 400).", 400) }.read()
            fail("Debe propagar el rechazo")
        } catch (expected: ApiException) { assertEquals(400, expected.status) }
    }
    @Test fun malformedResponsesAreRejected() = runTest {
        for (data in listOf(JSONObject(), JSONObject("""{"error":{"code":1}}"""), JSONArray("[null]"),
            JSONObject("""{"list":[],"hasMore":true}"""), JSONObject("""{"list":[{}],"hasMore":false}"""))) {
            try { SubscriptionsReader { data }.read(); fail("No debe aceptar una respuesta incorrecta") }
            catch (_: ApiException) { }
        }
    }
    @Test fun repeatedPagesFailInsteadOfLoopingOrClaimingCompleteResults() = runTest {
        var calls = 0
        try {
            SubscriptionsReader { calls++; JSONObject("""{"list":[{"id":1}],"hasMore":true}""") }.read()
            fail("Debe detectar repetición")
        } catch (_: ApiException) { assertEquals(2, calls) }
    }
    @Test fun profileRecognizesExistingAvatarFieldsAndRejectsBadUsername() {
        val profile = SubscriptionCreator.from(JSONObject("""{"id":1,"username":"fixture","name":"Ejemplo ficticio","avatar":{"url":"https://cdn.onlyfans.com/example.jpg"}}"""))
        assertEquals("https://cdn.onlyfans.com/example.jpg", profile.avatar)
        assertEquals("Ejemplo ficticio", profile.name)
        assertThrows(ApiException::class.java) { SubscriptionCreator.from(JSONObject("""{"id":1,"username":"bad/user"}""")) }
        assertNull(httpsUrl("http://example.org/a.jpg"))
        assertNull(httpsUrl("https://user:pass@example.org/a.jpg"))
    }
    @Test fun parsesNumericAndIsoPublicationDates() {
        val iso = MediaExtraction.publishedAtMs(JSONObject("""{"postedAt":"2026-01-01T00:00:00Z"}"""))
        assertEquals(1767225600000L, iso)
        assertEquals(iso, MediaExtraction.publishedAtMs(JSONObject("""{"postedAtPrecise":1767225600}""")))
        assertNull(MediaExtraction.publishedAtMs(JSONObject("""{"postedAt":"invalid"}""")))
    }
    @Test fun errorsNeverEchoUnknownRemoteMessagesOrCredentials() {
        val secret = "FICTIONAL-SECRET-SESS"
        val body = JSONObject().put("error", JSONObject().put("message", secret)).toString().toByteArray()
        assertFalse(ApiRejection.message(400, body).contains(secret))
        assertTrue(ApiRejection.message(400, """{"error":{"message":"Invalid request"}}""".toByteArray()).contains("solicitud no es válida"))
    }
    @Test fun crossHostRequestsDropAllAuthenticationHeaders() {
        val headers = mapOf("Cookie" to "secret", "X-BC" to "secret", "user-id" to "123", "sign" to "secret",
            "app-token" to "secret", "time" to "123", "Authorization" to "secret", "Accept" to "application/json")
        assertEquals(mapOf("Accept" to "application/json"), Http.withoutSessionHeaders(headers))
    }
}

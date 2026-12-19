package com.tacosandtypescript.ofdownloader.auth

import com.tacosandtypescript.ofdownloader.engine.ApiException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.io.IOException
import java.net.UnknownHostException

class SessionClassifierTest {
    private fun status(e: Throwable, before: Boolean = false) = SessionClassifier.classify(e, before).first

    @Test
    fun rejectedWithoutPriorSuccessIsInvalidButAfterSuccessIsExpired() {
        assertEquals(SessionStatus.INVALID, status(ApiException("x", 401), before = false))
        assertEquals(SessionStatus.EXPIRED, status(ApiException("x", 401), before = true))
        assertEquals(SessionStatus.INVALID, status(ApiException("x", 403)))
        assertEquals(SessionStatus.INVALID, status(ApiException("x", ApiException.ACCOUNT_MISMATCH)))
    }

    @Test
    fun networkAndServerProblemsNeverInvalidateTheSession() {
        listOf<Throwable>(
            UnknownHostException(), IOException("timeout"), ApiException("x", 0), ApiException("x", 500),
            ApiException("x", 503), ApiException("x", 429), ApiException("x", 400), RuntimeException("boom"),
        ).forEach { error ->
            assertEquals(error.toString(), SessionStatus.NETWORK_ERROR, status(error, before = true))
        }
    }

    @Test
    fun messagesNeverEchoSecrets() {
        val (_, message) = SessionClassifier.classify(ApiException("sess=SECRET", 401), true)
        assertFalse(message.contains("SECRET"))
    }
}

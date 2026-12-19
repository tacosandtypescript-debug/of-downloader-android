package com.tacosandtypescript.ofdownloader.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionValidatorTest {

    private val complete = mapOf(
        "sess" to "SECRET-SESS",
        "auth_id" to "123456",
        "x-bc" to "BC-VALUE",
        "user_agent" to "Mozilla/5.0 test",
    )

    @Test
    fun parseCookieHeaderKeepsTheFirstValueOfEachName() {
        val parsed = SessionValidator.parseCookieHeader("sess=abc; auth_id=\"42\"; sess=dup; ; =bad")
        assertEquals("abc", parsed["sess"])
        assertEquals("42", parsed["auth_id"])
        assertEquals(2, parsed.size)
    }

    @Test
    fun normalizeUnifiesAliasNames() {
        val normalized = SessionValidator.normalize(
            mapOf("userId" to "99", "x_bc" to "bc-alias", "sess" to "s"),
        )
        assertEquals("99", normalized["auth_id"])
        assertEquals("bc-alias", normalized["x-bc"])
        assertEquals("s", normalized["sess"])
    }

    @Test
    fun validateReturnsCredentialsAndRedactsSecretsInToString() {
        val credentials = SessionValidator.validate(complete)
        assertEquals("123456", credentials.authId)
        assertFalse(credentials.toString().contains("SECRET-SESS"))
        assertFalse(credentials.toString().contains("BC-VALUE"))
    }

    @Test
    fun validateErrorsNameTheFieldWithoutEchoingValues() {
        val error = assertThrows(IllegalArgumentException::class.java) {
            SessionValidator.validate(complete - "sess")
        }
        assertTrue(error.message!!.contains("sess"))
        assertFalse(error.message!!.contains("123456"))
    }

    @Test
    fun validateRejectsNonNumericAuthId() {
        assertThrows(IllegalArgumentException::class.java) {
            SessionValidator.validate(complete + ("auth_id" to "12ab"))
        }
    }

    @Test
    fun fallbackXBcIsDeterministicSha1Hex() {
        val first = SessionValidator.fallbackXBc("1", "ua", "s")
        assertEquals(first, SessionValidator.fallbackXBc("1", "ua", "s"))
        assertEquals(40, first.length)
        assertTrue(first.all { it in '0'..'9' || it in 'a'..'f' })
    }
}

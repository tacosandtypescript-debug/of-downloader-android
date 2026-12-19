package com.tacosandtypescript.ofdownloader.engine

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SigningRulesTest {

    private val rules = SigningRules(
        staticParam = "static_test",
        format = "{}:{:x}",
        checksumIndexes = listOf(0, 5, 39),
        checksumConstant = 7,
        appToken = SigningRules.DEFAULT_APP_TOKEN,
    )

    @Test
    fun signatureMatchesPythonReferenceImplementation() {
        // Vector generado con ios/of_ios/api.py::signed_headers (now_ms=1700000000000).
        val signature = rules.signature(
            url = "https://onlyfans.com/api2/v2/users/me?x=1",
            authId = "123",
            timestamp = "1700000000000",
        )
        assertEquals("a9fa6c0ab27d037e580142dbaf4bedb305e7bc31:fc", signature)
    }

    @Test
    fun applyFormatFollowsPythonStrFormat() {
        assertEquals("{x}-abc-ff", SigningRules.applyFormat("{{x}}-{}-{:x}", "abc", 255))
    }

    @Test
    fun parseReadsRulesAndRejectsEmptyFields() {
        val parsed = SigningRules.parse(
            JSONObject(
                """{"static_param":"s","format":"{}:{:x}","checksum_indexes":[0,1],"checksum_constant":3}""",
            ),
        )
        assertEquals(listOf(0, 1), parsed.checksumIndexes)
        assertEquals(SigningRules.DEFAULT_APP_TOKEN, parsed.appToken)

        assertThrows(IllegalArgumentException::class.java) {
            SigningRules.parse(
                JSONObject("""{"static_param":"","format":"{}","checksum_indexes":[0],"checksum_constant":0}"""),
            )
        }
    }

    @Test
    fun parseRejectsOutOfRangeChecksumIndexes() {
        assertThrows(IllegalArgumentException::class.java) {
            SigningRules.parse(
                JSONObject("""{"static_param":"s","format":"{}","checksum_indexes":[40],"checksum_constant":0}"""),
            )
        }
    }
}

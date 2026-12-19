package com.tacosandtypescript.ofdownloader.auth.importer

import com.google.gson.JsonParser
import com.tacosandtypescript.ofdownloader.auth.SessionCredentials
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream

class SessionFileImporterTest {
    private fun fixture(name: String = "valid-extension-v1.json") =
        javaClass.getResource("/session-import/$name")!!.readText()

    private fun changed(change: (com.google.gson.JsonObject) -> Unit): String =
        JsonParser.parseString(fixture()).asJsonObject.apply(change).toString()

    @Test fun convertsRealExtensionEnvelopeToAndroidFieldsWithoutSavingBeforeConfirmation() {
        var saved: SessionCredentials? = null
        val importer = SessionFileImporter { saved = it }
        val result = importer.prepare(fixture().byteInputStream())
        assertNull(saved)
        assertEquals("FICTIONAL-SESSION-NOT-A-CREDENTIAL", result.sess)
        assertEquals("123456", result.authId)
        assertEquals("FICTIONAL-XBC", result.xBc)
        assertEquals("Mozilla/5.0 Fictional Test Browser", result.userAgent)
        importer.confirm(result)
        assertEquals(result, saved)
    }

    @Test fun invalidFixturesNeverSaveOrExposeValues() {
        for (name in listOf("missing-x-bc.json", "unsupported-version.json", "wrong-field-type.json", "invalid-json.json")) {
            val importer = SessionFileImporter { fail("No debe guardar datos inválidos") }
            val error = assertThrows(IllegalArgumentException::class.java) { importer.prepare(fixture(name).byteInputStream()) }
            assertFalse(error.message.orEmpty().contains("FICTIONAL"))
            assertFalse(error.message.orEmpty().contains("123456"))
        }
    }

    @Test fun requiresEveryExactFieldWithoutInventingDefaultsOrAliases() {
        for (key in listOf("sess", "auth_id", "x-bc", "user_agent")) {
            val error = assertThrows(IllegalArgumentException::class.java) {
                SessionFileValidator.validate(changed { it.getAsJsonObject("auth").remove(key) })
            }
            assertTrue(error.message.orEmpty().contains(key))
        }
        assertThrows(IllegalArgumentException::class.java) {
            SessionFileValidator.validate(changed {
                val auth = it.getAsJsonObject("auth")
                auth.add("x_bc", auth.remove("x-bc"))
            })
        }
    }

    @Test fun rejectsMalformedJsonDuplicateKeysAndTrailingContent() {
        val invalid = listOf("[]", "null", "{format:'ofbackup-auth'}", fixture() + " {}",
            fixture().replace("\"version\": 1", "\"version\": 1, \"version\": 1"),
            fixture().replace("\"sess\":", "\"sess\":\"OTHER\",\"sess\":"),
            fixture().replace("\"version\": 1", "\"version\": 1 // comment"))
        invalid.forEach { text ->
            assertThrows(IllegalArgumentException::class.java) { SessionFileValidator.validate(text) }
        }
    }

    @Test fun rejectsWrongEnvelopeDatesTypesControlsAndLongFields() {
        val invalid = listOf(
            changed { it.addProperty("format", "unknown") },
            changed { it.addProperty("version", "1") },
            changed { it.remove("created_at") },
            changed { it.addProperty("created_at", "not-a-date") },
            changed { it.addProperty("auth", "invalid") },
            changed { it.getAsJsonObject("auth").addProperty("sess", " ") },
            changed { it.getAsJsonObject("auth").addProperty("auth_id", "abc") },
            changed { it.getAsJsonObject("auth").addProperty("user_agent", "secret\r\nInjected: value") },
            changed { it.getAsJsonObject("auth").addProperty("sess", "x".repeat(4097)) },
        )
        invalid.forEach { text -> assertThrows(IllegalArgumentException::class.java) { SessionFileValidator.validate(text) } }
    }

    @Test fun handlesBomAndRejectsEmptyOversizedAndInvalidUtf8() {
        assertEquals(fixture(), SessionFileReader.read(("\uFEFF" + fixture()).byteInputStream()))
        for (bytes in listOf(byteArrayOf(), ByteArray(SessionFileReader.MAX_BYTES + 1), byteArrayOf(0xc3.toByte(), 0x28))) {
            assertThrows(IllegalArgumentException::class.java) { SessionFileReader.read(ByteArrayInputStream(bytes)) }
        }
        assertEquals(SessionFileReader.MAX_BYTES, SessionFileReader.read(" ".repeat(SessionFileReader.MAX_BYTES).byteInputStream()).length)
    }

    @Test fun readIsBoundedEvenWhenStreamHasNoKnownLength() {
        var read = 0
        val endless = object : java.io.InputStream() { override fun read(): Int { read++; return 32 } }
        assertThrows(IllegalArgumentException::class.java) { SessionFileReader.read(endless) }
        assertEquals(SessionFileReader.MAX_BYTES + 1, read)
    }

    @Test fun debugRepresentationRedactsAllCredentialFields() {
        val credentials = SessionFileValidator.validate(fixture())
        for (value in listOf(credentials.sess, credentials.authId, credentials.xBc, credentials.userAgent)) {
            assertFalse(credentials.toString().contains(value))
        }
    }
}

package com.tacosandtypescript.ofdownloader.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** La derivación rápida debe dar exactamente los mismos bytes que la del proveedor estándar: misma seguridad. */
class Pbkdf2EquivalenceTest {
    private fun reference(pw: CharArray, salt: ByteArray, iter: Int, bits: Int): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pw, salt, iter, bits)).encoded

    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test fun rfcVectorPasswdSalt() {
        val expected = hex("55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc49ca9cccf179b645991664b39d77ef317c71b845b1e30bd509112041d3a19783")
        assertArrayEquals(expected, PasswordHasher.pbkdf2("passwd".toCharArray(), "salt".toByteArray(), 1, 64))
    }

    @Test fun matchesStandardProviderForPinsAndManyIterations() {
        val salt = ByteArray(16) { (it * 7 + 3).toByte() }
        for (pin in listOf("123456", "000000", "987654")) for (iter in listOf(1, 2, 1000, 20_000)) {
            assertArrayEquals("$iter", reference(pin.toCharArray(), salt, iter, 256), PasswordHasher.pbkdf2(pin.toCharArray(), salt, iter, 32))
        }
    }

    @Test fun fullIterationHashStillVerifies() {
        val pin = "246813".toCharArray()
        val stored = PasswordHasher.hash(pin)
        assertTrue(PasswordHasher.verify(pin, stored))
        assertTrue(!PasswordHasher.verify("246814".toCharArray(), stored))
        // Un hash guardado con la derivación estándar (como los existentes en el teléfono) se verifica igual.
        val salt = ByteArray(16) { it.toByte() }
        val ref = reference(pin, salt, PasswordHasher.DEFAULT_ITERATIONS, 256)
        assertArrayEquals(ref, PasswordHasher.pbkdf2(pin, salt, PasswordHasher.DEFAULT_ITERATIONS, 32))
    }
}

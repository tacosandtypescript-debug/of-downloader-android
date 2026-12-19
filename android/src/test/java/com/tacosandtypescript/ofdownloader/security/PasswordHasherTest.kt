package com.tacosandtypescript.ofdownloader.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PasswordHasherTest {

    // Pocas iteraciones solo para que la prueba sea rápida; la app usa DEFAULT_ITERATIONS.
    private val fast = 1_000

    @Test
    fun verifiesTheSamePassword() {
        val stored = PasswordHasher.hash("contraseña-segura".toCharArray(), fast)
        assertTrue(PasswordHasher.verify("contraseña-segura".toCharArray(), stored))
    }

    @Test
    fun rejectsAWrongPassword() {
        val stored = PasswordHasher.hash("contraseña-segura".toCharArray(), fast)
        assertFalse(PasswordHasher.verify("contraseña-incorrecta".toCharArray(), stored))
    }

    @Test
    fun storesIterationsAndUsesAFreshSaltEachTime() {
        val first = PasswordHasher.hash("mismo-texto".toCharArray(), fast)
        val second = PasswordHasher.hash("mismo-texto".toCharArray(), fast)
        assertTrue(first.startsWith("pbkdf2_sha256\$1000\$"))
        assertNotEquals(first, second)
    }

    @Test
    fun rejectsMalformedRecords() {
        assertFalse(PasswordHasher.verify("x".toCharArray(), "garbage"))
        assertFalse(PasswordHasher.verify("x".toCharArray(), "pbkdf2_sha256\$0\$AAAA\$AAAA"))
        assertFalse(PasswordHasher.verify("x".toCharArray(), "otro_formato\$1\$AAAA\$AAAA"))
    }
}

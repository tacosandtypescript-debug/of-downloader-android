package com.tacosandtypescript.ofdownloader.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinRulesTest {
    @Test
    fun pinMustBeExactlySixDigits() {
        assertTrue(AccessManager.isValidPin("123456".toCharArray()))
        listOf("12345", "1234567", "12345a", "12 456", "", "１２３４５６").forEach {
            assertFalse(it, AccessManager.isValidPin(it.toCharArray()))
        }
    }

    @Test
    fun recoveryAnswerIgnoresCaseAccentsAndSpaces() {
        val a = AccessManager.normalizeAnswer("  Mi  PERRO Fido  ".toCharArray())
        val b = AccessManager.normalizeAnswer("mi perro fído".toCharArray())
        assertArrayEquals(a, b)
    }

    @Test
    fun pinHashIsSaltedAndNeverPlain() {
        val first = PasswordHasher.hash("123456".toCharArray())
        val second = PasswordHasher.hash("123456".toCharArray())
        assertFalse(first.contains("123456"))
        assertTrue("la sal debe hacer distintos los hashes", first != second)
        assertTrue(PasswordHasher.verify("123456".toCharArray(), first))
        assertFalse(PasswordHasher.verify("123457".toCharArray(), first))
    }
}

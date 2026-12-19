package com.tacosandtypescript.ofdownloader.security

import org.junit.Assert.assertEquals
import org.junit.Test

class LockoutPolicyTest {

    @Test
    fun noDelayWithinTheFreeAttempts() {
        for (failures in 0 until LockoutPolicy.FREE_ATTEMPTS) {
            assertEquals(0L, LockoutPolicy.delayAfterFailures(failures))
        }
    }

    @Test
    fun delayDoublesAfterEachFailureUntilTheCap() {
        assertEquals(30_000L, LockoutPolicy.delayAfterFailures(5))
        assertEquals(60_000L, LockoutPolicy.delayAfterFailures(6))
        assertEquals(120_000L, LockoutPolicy.delayAfterFailures(7))
        assertEquals(LockoutPolicy.MAX_DELAY_MS, LockoutPolicy.delayAfterFailures(100))
    }
}

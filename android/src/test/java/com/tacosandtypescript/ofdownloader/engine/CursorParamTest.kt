package com.tacosandtypescript.ofdownloader.engine

import org.junit.Assert.assertEquals
import org.junit.Test

class CursorParamTest {
    @Test
    fun cursorAlwaysHasDecimals() {
        // OnlyFans responde «Unsupported param format» (HTTP 400) si el cursor no lleva parte decimal.
        assertEquals("1797513455.000000", OfApiClient.cursorParam(1797513455.0))
        assertEquals("1716876903.123457", OfApiClient.cursorParam(1716876903.1234567))
    }
}

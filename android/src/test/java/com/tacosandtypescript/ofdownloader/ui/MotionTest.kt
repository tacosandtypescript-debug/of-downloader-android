package com.tacosandtypescript.ofdownloader.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionTest {
    @Test fun `reducir animaciones cuando la escala del sistema es cero`() {
        assertTrue(Motion.isReduced(0f))
        assertFalse(Motion.isReduced(1f))
        assertFalse(Motion.isReduced(0.5f))
    }

    @Test fun `el escalonado tiene tope para no ralentizar listas largas`() {
        assertEquals(0, Motion.staggerDelayMs(0))
        assertEquals(45, Motion.staggerDelayMs(1))
        assertEquals(Motion.MAX_STAGGER * Motion.STAGGER_STEP_MS, Motion.staggerDelayMs(500))
        assertEquals(0, Motion.staggerDelayMs(-3))
    }
}

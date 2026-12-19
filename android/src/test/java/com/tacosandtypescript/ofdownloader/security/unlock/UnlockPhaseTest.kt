package com.tacosandtypescript.ofdownloader.security.unlock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UnlockPhaseTest {
    @Test fun `bóveda recorre las fases reales en orden`() {
        assertEquals(UnlockPhase.VERIFYING, UnlockPhase.from(UnlockStage.VERIFYING, 0, vault = true))
        assertEquals(UnlockPhase.KEYS, UnlockPhase.from(UnlockStage.PREPARING, 0, vault = true))
        assertEquals(UnlockPhase.DECRYPTING, UnlockPhase.from(UnlockStage.PREPARING, 1, vault = true))
        assertEquals(UnlockPhase.PREPARING, UnlockPhase.from(UnlockStage.PREPARING, 2, vault = true))
        assertEquals(UnlockPhase.PREPARING, UnlockPhase.from(UnlockStage.PREPARING, 3, vault = true))
        assertEquals(UnlockPhase.GRANTED, UnlockPhase.from(UnlockStage.GRANTED, 3, vault = true))
    }

    @Test fun `desencriptar no se muestra antes de que empiece el paso de claves`() {
        // Mientras solo se verifica el PIN no puede aparecer ninguna fase posterior.
        assertEquals(UnlockPhase.VERIFYING, UnlockPhase.from(UnlockStage.VERIFYING, 2, vault = true))
        assertEquals(UnlockPhase.VERIFYING, UnlockPhase.from(UnlockStage.IDLE, 0, vault = true))
    }

    @Test fun `el PIN de inicio nunca muestra fases de bóveda`() {
        for (done in 0..3) assertEquals(UnlockPhase.VERIFYING, UnlockPhase.from(UnlockStage.PREPARING, done, vault = false))
        assertEquals(UnlockPhase.GRANTED, UnlockPhase.from(UnlockStage.GRANTED, 0, vault = false))
    }

    @Test fun `error se refleja tal cual`() {
        assertEquals(UnlockPhase.ERROR, UnlockPhase.from(UnlockStage.ERROR, 1, vault = true))
    }

    @Test fun `la apertura del candado crece con las fases y no es un porcentaje`() {
        val values = UnlockPhase.VAULT_STEPS.map { it.openness }
        assertEquals(values.sorted(), values)
        assertEquals(0f, UnlockPhase.VERIFYING.openness, 0f)
        assertEquals(1f, UnlockPhase.GRANTED.openness, 0f)
    }

    @Test fun `textos de las cinco etapas`() {
        assertEquals(
            listOf("Verificando contraseña…", "Validando las claves de seguridad…", "Desencriptando la bóveda privada…", "Preparando imágenes y vídeos…", "¡Acceso concedido!"),
            UnlockPhase.VAULT_STEPS.map { it.label },
        )
        assertTrue(UnlockPhase.ERROR.label.isEmpty())
    }
}

package com.tacosandtypescript.ofdownloader.security.unlock

/**
 * Fase visible del desbloqueo, derivada solo del estado real de [UnlockController]. Nunca avanza por tiempo:
 * cada fase empieza cuando la operación que describe empieza de verdad.
 *
 * Bóveda (PIN de la bóveda):
 * - VERIFYING  → comprobación del PIN (PBKDF2).
 * - KEYS       → recuperación de la clave de nombres (Keystore), paso 1 de la preparación.
 * - DECRYPTING → apertura de la cadena de claves del Keystore (envolver/desenvolver una clave de prueba), paso 2.
 * - PREPARING  → apertura del índice de imágenes y vídeos (base de datos), paso 3.
 * - GRANTED    → todo listo.
 * Los archivos multimedia siguen cifrados en disco y se descifran bajo demanda al abrirlos.
 *
 * PIN de inicio (no es de bóveda): solo VERIFYING → GRANTED; no recupera claves ni descifra.
 */
enum class UnlockPhase(val label: String) {
    VERIFYING("Verificando contraseña…"),
    KEYS("Validando las claves de seguridad…"),
    DECRYPTING("Desencriptando la bóveda privada…"),
    PREPARING("Preparando imágenes y vídeos…"),
    GRANTED("¡Acceso concedido!"),
    ERROR("");

    /** Apertura visual del candado (0 cerrado … 1 abierto). Es decoración ligada a la fase, no un porcentaje de progreso. */
    val openness: Float
        get() = when (this) { VERIFYING -> 0f; KEYS -> 0.25f; DECRYPTING -> 0.55f; PREPARING -> 0.85f; GRANTED -> 1f; ERROR -> 0f }

    companion object {
        fun from(stage: UnlockStage, done: Int, vault: Boolean): UnlockPhase = when (stage) {
            UnlockStage.IDLE, UnlockStage.VERIFYING -> VERIFYING
            UnlockStage.PREPARING -> if (!vault) VERIFYING else when {
                done <= 0 -> KEYS
                done == 1 -> DECRYPTING
                else -> PREPARING
            }
            UnlockStage.GRANTED -> GRANTED
            UnlockStage.ERROR -> ERROR
        }

        /** Fases que se muestran en el indicador de etapas, en orden. */
        val VAULT_STEPS = listOf(VERIFYING, KEYS, DECRYPTING, PREPARING, GRANTED)
    }
}

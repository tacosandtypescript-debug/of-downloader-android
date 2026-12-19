package com.tacosandtypescript.ofdownloader.security

/**
 * Espera tras contraseñas incorrectas.
 *
 * Las primeras [FREE_ATTEMPTS] fallos no bloquean. A partir de ahí la espera se
 * duplica en cada fallo (30 s, 1 min, 2 min…) hasta [MAX_DELAY_MS].
 */
object LockoutPolicy {
    const val FREE_ATTEMPTS = 5
    const val BASE_DELAY_MS = 30_000L
    const val MAX_DELAY_MS = 15 * 60_000L

    fun delayAfterFailures(failures: Int): Long {
        if (failures < FREE_ATTEMPTS) return 0L
        val exponent = (failures - FREE_ATTEMPTS).coerceAtMost(20)
        return (BASE_DELAY_MS shl exponent).coerceAtMost(MAX_DELAY_MS)
    }
}

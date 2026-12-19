package com.tacosandtypescript.ofdownloader.security

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Hash de contraseñas con PBKDF2-HMAC-SHA256.
 *
 * Formato almacenado: `pbkdf2_sha256$<iteraciones>$<sal>$<hash>` (Base64 estándar).
 * La comparación es en tiempo constante.
 */
object PasswordHasher {
    const val DEFAULT_ITERATIONS = 600_000

    private const val ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val PREFIX = "pbkdf2_sha256"
    private const val KEY_BITS = 256
    private const val SALT_BYTES = 16
    private val random = SecureRandom()

    fun hash(password: CharArray, iterations: Int = DEFAULT_ITERATIONS): String {
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val digest = derive(password, salt, iterations)
        return listOf(PREFIX, iterations.toString(), encode(salt), encode(digest)).joinToString("$")
    }

    fun verify(password: CharArray, stored: String): Boolean {
        val parts = stored.split("$")
        if (parts.size != 4 || parts[0] != PREFIX) return false
        val iterations = parts[1].toIntOrNull() ?: return false
        if (iterations < 1) return false
        val salt = decode(parts[2]) ?: return false
        val expected = decode(parts[3]) ?: return false
        val actual = derive(password, salt, iterations)
        return try { MessageDigest.isEqual(expected, actual) }
        finally { salt.fill(0); expected.fill(0); actual.fill(0) }
    }

    /**
     * PBKDF2-HMAC-SHA256 con el mismo resultado exacto que `SecretKeyFactory("PBKDF2WithHmacSHA256")`, pero con
     * el HMAC nativo del proveedor del sistema en lugar de la implementación Java del proveedor por defecto.
     * Mismo algoritmo, mismas iteraciones y mismo hash guardado: no cambia la seguridad.
     */
    internal fun derive(password: CharArray, salt: ByteArray, iterations: Int): ByteArray = pbkdf2(password, salt, iterations, KEY_BITS / 8)

    internal fun pbkdf2(password: CharArray, salt: ByteArray, iterations: Int, length: Int): ByteArray {
        val pw = String(password).toByteArray(Charsets.UTF_8)
        val mac = javax.crypto.Mac.getInstance("HmacSHA256")
        try {
            mac.init(javax.crypto.spec.SecretKeySpec((if (pw.isEmpty()) ByteArray(1) else pw), "HmacSHA256"))
            val hLen = mac.macLength
            val blocks = (length + hLen - 1) / hLen
            val out = ByteArray(length)
            val u = ByteArray(hLen)
            val acc = ByteArray(hLen)
            for (block in 1..blocks) {
                mac.update(salt)
                mac.update(byteArrayOf((block ushr 24).toByte(), (block ushr 16).toByte(), (block ushr 8).toByte(), block.toByte()))
                mac.doFinal(u, 0)
                System.arraycopy(u, 0, acc, 0, hLen)
                for (i in 1 until iterations) {
                    mac.update(u)
                    mac.doFinal(u, 0)
                    for (j in 0 until hLen) acc[j] = (acc[j].toInt() xor u[j].toInt()).toByte()
                }
                System.arraycopy(acc, 0, out, (block - 1) * hLen, minOf(hLen, length - (block - 1) * hLen))
            }
            u.fill(0); acc.fill(0)
            return out
        } finally { pw.fill(0) }
    }

    private fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    private fun decode(text: String): ByteArray? =
        try {
            Base64.getDecoder().decode(text)
        } catch (_: IllegalArgumentException) {
            null
        }
}

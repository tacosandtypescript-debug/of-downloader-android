package com.tacosandtypescript.ofdownloader.security

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Base64 estándar para guardar bytes cifrados en SharedPreferences. */
object Codec {
    fun encode(bytes: ByteArray): String = java.util.Base64.getEncoder().encodeToString(bytes)

    fun decode(text: String): ByteArray? =
        try {
            java.util.Base64.getDecoder().decode(text)
        } catch (_: IllegalArgumentException) {
            null
        }
}

/**
 * Cifrado AES-256-GCM con claves no exportables del Android Keystore.
 *
 * - Secretos generales (sesión): cifrados con una clave sin requisitos de autenticación.
 * - Claves biométricas: exigen una autenticación biométrica fuerte para cada uso; el
 *   llamador debe usar el `Cipher` a través de `BiometricPrompt.CryptoObject`.
 */
class SecureVault(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val keyStore: KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    fun ensureKey(alias: String, requireUserAuth: Boolean) {
        if (keyStore.containsAlias(alias)) return
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val builder = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
        if (requireUserAuth) {
            builder.setUserAuthenticationRequired(true)
            builder.setInvalidatedByBiometricEnrollment(true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
            } else {
                @Suppress("DEPRECATION")
                builder.setUserAuthenticationValidityDurationSeconds(-1)
            }
        }
        generator.init(builder.build())
        generator.generateKey()
    }

    fun deleteKey(alias: String) {
        if (keyStore.containsAlias(alias)) keyStore.deleteEntry(alias)
    }

    fun encryptCipher(alias: String): Cipher =
        Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, secretKey(alias))
        }

    fun decryptCipher(alias: String, iv: ByteArray): Cipher =
        Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, secretKey(alias), GCMParameterSpec(TAG_BITS, iv))
        }

    /** Guarda un secreto cifrado con la clave general. */
    fun putSecret(name: String, plain: ByteArray) {
        ensureKey(MAIN_ALIAS, requireUserAuth = false)
        val cipher = encryptCipher(MAIN_ALIAS)
        val ciphertext = cipher.doFinal(plain)
        prefs.edit().putString(SECRET_PREFIX + name, Codec.encode(cipher.iv + ciphertext)).apply()
    }

    /** Ausencia y corrupción son estados distintos: nunca sustituir un secreto ilegible. */
    fun readSecretStrict(name: String): ByteArray? {
        val encoded = prefs.getString(SECRET_PREFIX + name, null) ?: return null
        val blob = Codec.decode(encoded) ?: throw GeneralSecurityException("No se pudo recuperar el secreto local.")
        try {
            if (blob.size <= IV_BYTES) throw GeneralSecurityException("No se pudo recuperar el secreto local.")
            return decryptCipher(MAIN_ALIAS, blob.copyOfRange(0, IV_BYTES))
                .doFinal(blob.copyOfRange(IV_BYTES, blob.size))
        } finally { blob.fill(0) }
    }

    /** Compatibilidad con los consumidores que tratan un secreto ilegible como no disponible. */
    fun getSecret(name: String): ByteArray? = try { readSecretStrict(name) }
        catch (_: GeneralSecurityException) { null }

    fun removeSecret(name: String) {
        prefs.edit().remove(SECRET_PREFIX + name).apply()
    }

    private fun secretKey(alias: String): SecretKey {
        val key = keyStore.getKey(alias, null)
        return key as? SecretKey ?: throw GeneralSecurityException("Clave no disponible: $alias")
    }

    companion object {
        const val IV_BYTES = 12
        const val TAG_BITS = 128
        const val MAIN_ALIAS = "of_downloader_main"
        private const val PREFS = "secure_vault"
        private const val SECRET_PREFIX = "secret."
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

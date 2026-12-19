package com.tacosandtypescript.ofdownloader.security

import android.content.Context
import com.tacosandtypescript.ofdownloader.settings.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.security.SecureRandom
import javax.crypto.Cipher

/** Los dos niveles de protección: entrar en la app y abrir la galería privada. */
enum class AccessScope(
    val hashKey: String,
    val failKey: String,
    val lockKey: String,
    val bioFlagKey: String,
    val bioBlobKey: String,
    val keyAlias: String,
) {
    APP("app.hash", "app.fails", "app.lockUntil", "app.bio", "app.bioBlob", "of_bio_app"),
    GALLERY("gallery.hash", "gallery.fails", "gallery.lockUntil", "gallery.bio", "gallery.bioBlob", "of_bio_gallery"),
}

sealed interface AccessCheck {
    data object Granted : AccessCheck
    data object NotSetUp : AccessCheck
    data object TooShort : AccessCheck
    data class Denied(val attemptsLeft: Int, val lockedForMs: Long) : AccessCheck
    data class LockedOut(val remainingMs: Long) : AccessCheck
}

/**
 * Estado de acceso: contraseñas, bloqueo por intentos, biometría y bloqueos por inactividad.
 *
 * La galería tiene su propio desbloqueo que caduca por inactividad y al salir de la app,
 * así que no se abre aunque la app ya esté desbloqueada.
 */
class AccessManager(
    context: Context,
    private val vault: SecureVault,
    private val settings: SettingsStore,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val random = SecureRandom()

    // Sin contraseña de acceso creada, la app abre directamente. La contraseña se crea en Ajustes.
    private val _appUnlocked = MutableStateFlow(!(prefs.contains(AccessScope.APP.hashKey) && prefs.getBoolean(APP_PIN_FLAG, false)))
    val appUnlocked: StateFlow<Boolean> = _appUnlocked.asStateFlow()

    @Volatile private var galleryUnlockedUntil = 0L
    @Volatile private var shareGraceUntil = 0L
    @Volatile private var lastActivity = clock()
    @Volatile private var backgroundedAt: Long? = null

    private fun pinFlag(scope: AccessScope) = if (scope == AccessScope.APP) APP_PIN_FLAG else GALLERY_PIN_FLAG

    /** Ambos ámbitos usan un PIN numérico de 6 dígitos: una contraseña antigua no cuenta como configurada. */
    fun isSetUp(scope: AccessScope): Boolean = prefs.contains(scope.hashKey) && prefs.getBoolean(pinFlag(scope), false)

    /** Comprueba si una contraseña coincide con la guardada, sin contar intentos fallidos. */
    suspend fun matchesStored(scope: AccessScope, password: CharArray): Boolean = withContext(Dispatchers.Default) {
        val stored = prefs.getString(scope.hashKey, null) ?: return@withContext false
        PasswordHasher.verify(password, stored)
    }

    /**
     * Crea o reemplaza la contraseña de un ámbito. Al crear la de acceso desde Ajustes,
     * la sesión actual queda desbloqueada.
     */
    suspend fun setUp(scope: AccessScope, password: CharArray): AccessCheck = withContext(Dispatchers.Default) {
        if (!isValidPin(password)) return@withContext AccessCheck.TooShort
        prefs.edit()
            .putBoolean(pinFlag(scope), true)
            .putString(scope.hashKey, PasswordHasher.hash(password))
            .putInt(scope.failKey, 0)
            .remove(scope.lockKey)
            .apply()
        if (scope == AccessScope.APP) _appUnlocked.value = true
        AccessCheck.Granted
    }

    suspend fun verify(scope: AccessScope, password: CharArray): AccessCheck = withContext(Dispatchers.Default) {
        val now = clock()
        val until = prefs.getLong(scope.lockKey, 0L)
        if (now < until) return@withContext AccessCheck.LockedOut(until - now)
        val stored = prefs.getString(scope.hashKey, null) ?: return@withContext AccessCheck.NotSetUp

        if (PasswordHasher.verify(password, stored)) {
            prefs.edit().putInt(scope.failKey, 0).remove(scope.lockKey).apply()
            AccessCheck.Granted
        } else {
            val failures = prefs.getInt(scope.failKey, 0) + 1
            val delay = LockoutPolicy.delayAfterFailures(failures)
            prefs.edit()
                .putInt(scope.failKey, failures)
                .putLong(scope.lockKey, if (delay > 0) now + delay else 0L)
                .apply()
            AccessCheck.Denied(
                attemptsLeft = (LockoutPolicy.FREE_ATTEMPTS - failures).coerceAtLeast(0),
                lockedForMs = delay,
            )
        }
    }

    suspend fun changePassword(scope: AccessScope, current: CharArray, replacement: CharArray): AccessCheck {
        val check = verify(scope, current)
        if (check !is AccessCheck.Granted) return check
        return setUp(scope, replacement)
    }

    fun biometricEnabled(scope: AccessScope): Boolean = prefs.getBoolean(scope.bioFlagKey, false)

    /** Cifrador para registrar la biometría: el usuario debe confirmarlo con BiometricPrompt. */
    fun prepareBiometricEnable(scope: AccessScope): Cipher {
        vault.deleteKey(scope.keyAlias)
        vault.ensureKey(scope.keyAlias, requireUserAuth = true)
        return vault.encryptCipher(scope.keyAlias)
    }

    /** Guarda un token aleatorio cifrado con la clave biométrica. Solo se descifra con biometría. */
    fun completeBiometricEnable(scope: AccessScope, cipher: Cipher) {
        val token = ByteArray(TOKEN_BYTES).also { random.nextBytes(it) }
        val blob = cipher.iv + cipher.doFinal(token)
        prefs.edit()
            .putString(scope.bioBlobKey, Codec.encode(blob))
            .putBoolean(scope.bioFlagKey, true)
            .apply()
    }

    /** Cifrador de descifrado para el desbloqueo biométrico, o `null` si no está activo o se invalidó. */
    fun prepareBiometricUnlock(scope: AccessScope): Cipher? {
        if (!biometricEnabled(scope)) return null
        val blob = prefs.getString(scope.bioBlobKey, null)?.let { Codec.decode(it) } ?: return null
        if (blob.size <= SecureVault.IV_BYTES) return null
        return try {
            vault.decryptCipher(scope.keyAlias, blob.copyOfRange(0, SecureVault.IV_BYTES))
        } catch (_: java.security.GeneralSecurityException) {
            // La clave se invalidó (p. ej. se añadió una huella nueva): se desactiva sin error.
            disableBiometric(scope)
            null
        }
    }

    /** Confirma el desbloqueo biométrico descifrando el token con el cifrador autenticado. */
    fun completeBiometricUnlock(scope: AccessScope, cipher: Cipher): Boolean {
        val blob = prefs.getString(scope.bioBlobKey, null)?.let { Codec.decode(it) } ?: return false
        if (blob.size <= SecureVault.IV_BYTES) return false
        return try {
            cipher.doFinal(blob.copyOfRange(SecureVault.IV_BYTES, blob.size))
            true
        } catch (_: java.security.GeneralSecurityException) {
            false
        }
    }

    fun disableBiometric(scope: AccessScope) {
        prefs.edit()
            .remove(scope.bioBlobKey)
            .putBoolean(scope.bioFlagKey, false)
            .apply()
        vault.deleteKey(scope.keyAlias)
    }

    /** Desactiva la protección por PIN de la app (el llamador ya verificó el PIN actual). No borra archivos. */
    fun removeAppPinAuthorized() {
        disableBiometric(AccessScope.APP)
        prefs.edit()
            .remove(AccessScope.APP.hashKey)
            .remove(APP_PIN_FLAG)
            .putInt(AccessScope.APP.failKey, 0)
            .remove(AccessScope.APP.lockKey)
            .apply()
        _appUnlocked.value = true
    }

    fun unlockApp() {
        touch()
        _appUnlocked.value = true
    }

    fun lockApp() {
        lockGallery()
        // Sin contraseña de acceso no hay pantalla de bloqueo: la app se queda abierta.
        if (isSetUp(AccessScope.APP)) _appUnlocked.value = false
    }

    /** Tiempo de inactividad tras el que se vuelve a pedir el PIN. «Al salir» usa un máximo de seguridad de 5 min dentro de la galería. */
    private fun galleryIdleMs(): Long {
        val minutes = settings.galleryLockMinutes
        return if (minutes <= 0) GALLERY_IDLE_MS else minutes * MINUTE_MS
    }

    // ---- Recuperación del PIN: pregunta y respuesta definidas por el usuario (la respuesta se guarda con sal y derivación) ----

    fun hasRecovery(): Boolean = prefs.contains(REC_HASH)

    fun recoveryQuestion(): String? = prefs.getString(REC_QUESTION, null)

    suspend fun setRecovery(question: String, answer: CharArray): Boolean = withContext(Dispatchers.Default) {
        val normalized = normalizeAnswer(answer)
        if (question.trim().length < 4 || normalized.size < 3) return@withContext false
        prefs.edit()
            .putString(REC_QUESTION, question.trim())
            .putString(REC_HASH, PasswordHasher.hash(normalized))
            .putInt(REC_FAILS, 0)
            .remove(REC_LOCK)
            .apply()
        true
    }

    fun clearRecovery() {
        prefs.edit().remove(REC_QUESTION).remove(REC_HASH).putInt(REC_FAILS, 0).remove(REC_LOCK).apply()
    }

    /** Comprueba la respuesta de recuperación con el mismo límite de intentos que el PIN. */
    suspend fun verifyRecovery(answer: CharArray): AccessCheck = withContext(Dispatchers.Default) {
        val now = clock()
        val until = prefs.getLong(REC_LOCK, 0L)
        if (now < until) return@withContext AccessCheck.LockedOut(until - now)
        val stored = prefs.getString(REC_HASH, null) ?: return@withContext AccessCheck.NotSetUp
        if (PasswordHasher.verify(normalizeAnswer(answer), stored)) {
            prefs.edit().putInt(REC_FAILS, 0).remove(REC_LOCK).apply()
            AccessCheck.Granted
        } else {
            val failures = prefs.getInt(REC_FAILS, 0) + 1
            val delay = LockoutPolicy.delayAfterFailures(failures)
            prefs.edit().putInt(REC_FAILS, failures).putLong(REC_LOCK, if (delay > 0) now + delay else 0L).apply()
            AccessCheck.Denied((LockoutPolicy.FREE_ATTEMPTS - failures).coerceAtLeast(0), delay)
        }
    }

    /** Quita el PIN de la galería (exige el PIN actual). No borra ningún archivo. */
    suspend fun removeGalleryPin(pin: CharArray): AccessCheck {
        val check = verify(AccessScope.GALLERY, pin)
        if (check !is AccessCheck.Granted) return check
        removeGalleryPinAuthorized()
        return AccessCheck.Granted
    }

    /** Solo debe llamarse justo después de verificar el PIN actual (la UI ya lo comprobó). */
    fun removeGalleryPinAuthorized() {
        disableBiometric(AccessScope.GALLERY)
        clearRecovery()
        prefs.edit()
            .remove(AccessScope.GALLERY.hashKey)
            .remove(GALLERY_PIN_FLAG)
            .putInt(AccessScope.GALLERY.failKey, 0)
            .remove(AccessScope.GALLERY.lockKey)
            .apply()
        lockGallery()
    }

    fun unlockGallery() {
        galleryUnlockedUntil = clock() + galleryIdleMs()
    }

    /** Margen de [SHARE_GRACE_MS] para que el selector de compartir no bloquee la galería. */
    fun beginShare() {
        shareGraceUntil = clock() + SHARE_GRACE_MS
        galleryUnlockedUntil = maxOf(galleryUnlockedUntil, clock() + SHARE_GRACE_MS)
    }

    fun lockGallery() {
        shareGraceUntil = 0L
        galleryUnlockedUntil = 0L
    }

    fun isGalleryUnlocked(): Boolean = clock() < galleryUnlockedUntil

    /** Cada interacción dentro de la galería reinicia su temporizador de inactividad. */
    fun touchGallery() {
        if (isGalleryUnlocked()) galleryUnlockedUntil = clock() + galleryIdleMs()
    }

    /** Registra actividad en la app para el bloqueo por inactividad. */
    fun touch() {
        lastActivity = clock()
    }

    /** Llamado al pasar la app a segundo plano. */
    fun onBackgrounded() {
        backgroundedAt = clock()
        // Mientras el selector de compartir está abierto la app pasa a segundo plano: se concede un margen corto
        // para no pedir la contraseña dos veces, solo tras autenticar justo antes de compartir.
        if (clock() >= shareGraceUntil) lockGallery()
        if (settings.autoLockMinutes == 0) lockApp()
    }

    /** Pantalla apagada o teléfono bloqueado: cuenta como salir de la app. */
    fun onScreenOff() = onBackgrounded()

    /** Llamado al volver a primer plano: bloquea si pasó el tiempo configurado. */
    fun onForegrounded() {
        val since = backgroundedAt ?: return
        backgroundedAt = null
        val minutes = settings.autoLockMinutes
        if (minutes < 0) return
        if (clock() - since >= minutes * MINUTE_MS) lockApp()
        else touch()
    }

    /** Bloquea si no hubo actividad durante el tiempo configurado (llamado periódicamente). */
    fun checkIdle() {
        if (!_appUnlocked.value) return
        val minutes = settings.autoLockMinutes
        if (minutes <= 0) return
        if (clock() - lastActivity >= minutes * MINUTE_MS) lockApp()
    }

    companion object {
        const val MIN_PASSWORD_LENGTH = 8
        const val PIN_LENGTH = 6
        private const val GALLERY_PIN_FLAG = "gallery.isPin"
        private const val APP_PIN_FLAG = "app.isPin"
        private const val REC_QUESTION = "gallery.recQ"
        private const val REC_HASH = "gallery.recHash"
        private const val REC_FAILS = "gallery.recFails"
        private const val REC_LOCK = "gallery.recLock"

        fun isValidPin(pin: CharArray): Boolean = pin.size == PIN_LENGTH && pin.all { it in '0'..'9' }

        /** Ignora mayúsculas, acentos y espacios sobrantes para que la respuesta sea fácil de repetir. */
        internal fun normalizeAnswer(answer: CharArray): CharArray {
            val text = java.text.Normalizer.normalize(String(answer).trim().lowercase(), java.text.Normalizer.Form.NFD)
                .replace(Regex("\\p{Mn}+"), "")
                .replace(Regex("\\s+"), " ")
            return text.toCharArray()
        }
        const val GALLERY_IDLE_MS = 5 * 60_000L
        const val SHARE_GRACE_MS = 2 * 60_000L
        private const val MINUTE_MS = 60_000L
        private const val TOKEN_BYTES = 32
        private const val PREFS = "of_access"
    }
}

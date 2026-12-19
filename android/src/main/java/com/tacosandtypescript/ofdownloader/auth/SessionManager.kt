package com.tacosandtypescript.ofdownloader.auth

import android.content.Context
import com.tacosandtypescript.ofdownloader.engine.ApiException
import com.tacosandtypescript.ofdownloader.engine.OfApiClient
import com.tacosandtypescript.ofdownloader.engine.SigningRulesStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.IOException

enum class SessionStatus { NONE, PENDING, VALID, EXPIRED, INVALID, INCOMPLETE, NETWORK_ERROR }

/** Estado público de la sesión. Nunca contiene cookies, tokens ni cabeceras. */
data class SessionInfo(
    val status: SessionStatus,
    val lastVerifiedAt: Long = 0L,
    val lastCheckedAt: Long = 0L,
    val message: String = "",
)

/** Decide qué significa un fallo al consultar `/users/me`. Un fallo de red nunca invalida la sesión. */
object SessionClassifier {
    fun classify(error: Throwable, verifiedBefore: Boolean): Pair<SessionStatus, String> = when {
        error is ApiException && error.status == 401 ->
            if (verifiedBefore) {
                SessionStatus.EXPIRED to "OnlyFans ya no acepta esta sesión: probablemente caducó. Importa una sesión nueva."
            } else {
                SessionStatus.INVALID to "OnlyFans rechazó la autenticación (HTTP 401). Comprueba que el archivo es reciente y de esta cuenta."
            }
        error is ApiException && error.status == 403 ->
            SessionStatus.INVALID to "OnlyFans denegó el acceso (HTTP 403). La sesión no tiene permiso."
        error is ApiException && error.status == ApiException.ACCOUNT_MISMATCH ->
            SessionStatus.INVALID to "OnlyFans respondió con otra cuenta distinta a la del archivo. Importa la sesión correcta."
        error is ApiException && error.status == 400 ->
            SessionStatus.NETWORK_ERROR to "No se pudo comprobar: OnlyFans rechazó la firma de la petición. No indica que tu sesión sea inválida; vuelve a intentarlo más tarde."
        error is ApiException && error.status == 429 ->
            SessionStatus.NETWORK_ERROR to "OnlyFans limitó las consultas (HTTP 429). Espera unos minutos y vuelve a verificar."
        error is ApiException && error.status >= 500 ->
            SessionStatus.NETWORK_ERROR to "El servidor de OnlyFans no responde bien (HTTP ${error.status}). Tu sesión no se ha tocado."
        error is IOException || error is ApiException ->
            SessionStatus.NETWORK_ERROR to "No se pudo conectar con OnlyFans. Revisa tu Internet; tu sesión no se ha tocado."
        else -> SessionStatus.NETWORK_ERROR to "No se pudo completar la comprobación. Tu sesión no se ha tocado."
    }
}

sealed interface VerifyResult {
    data class Valid(val profile: JSONObject) : VerifyResult
    data class Failed(val info: SessionInfo) : VerifyResult
}

/**
 * Sesión de OnlyFans: guardado cifrado, estado de verificación y comprobación contra la API.
 * Es independiente de los archivos descargados: ninguna operación de esta clase toca la galería.
 */
class SessionManager(
    context: Context,
    private val store: SessionStore,
    private val rules: SigningRulesStore,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val prefs = context.getSharedPreferences("of_session_state", Context.MODE_PRIVATE)
    private val _info = MutableStateFlow(read())
    val info: StateFlow<SessionInfo> = _info.asStateFlow()

    fun credentials(): SessionCredentials? = store.load()

    fun load(): SessionCredentials? = store.load()

    fun hasSession(): Boolean = store.exists()

    /** Guarda (o reemplaza) la sesión cifrada. Queda pendiente de verificar. */
    fun save(credentials: SessionCredentials) {
        store.save(credentials)
        write(SessionInfo(SessionStatus.PENDING, 0L, 0L, "Sesión guardada. Falta verificarla con OnlyFans."))
    }

    /** Elimina solo la sesión. No toca descargas, álbumes, favoritos ni metadatos. */
    fun remove() {
        store.clear()
        prefs.edit().clear().apply()
        _info.value = read()
    }

    suspend fun verify(): VerifyResult {
        val now = clock()
        val previous = _info.value
        if (!store.exists()) {
            val info = SessionInfo(SessionStatus.NONE, 0L, now, "No hay ninguna sesión importada.")
            write(info)
            return VerifyResult.Failed(info)
        }
        val credentials = store.load()
        if (credentials == null) {
            val info = SessionInfo(SessionStatus.INCOMPLETE, previous.lastVerifiedAt, now, "La sesión guardada está dañada o le faltan campos. Impórtala de nuevo.")
            write(info)
            return VerifyResult.Failed(info)
        }
        return try {
            val me = OfApiClient(credentials, rules).me()
            write(SessionInfo(SessionStatus.VALID, now, now, "OnlyFans confirmó la autenticación."))
            VerifyResult.Valid(me)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            val (status, message) = SessionClassifier.classify(error, previous.lastVerifiedAt > 0L)
            // Un error de red conserva la última verificación buena y no cambia un VALID previo a inválido.
            val info = SessionInfo(status, previous.lastVerifiedAt, now, message)
            write(info)
            VerifyResult.Failed(info)
        }
    }

    private fun write(info: SessionInfo) {
        prefs.edit()
            .putString("status", info.status.name)
            .putLong("verified", info.lastVerifiedAt)
            .putLong("checked", info.lastCheckedAt)
            .putString("message", info.message)
            .apply()
        _info.value = info
    }

    private fun read(): SessionInfo {
        if (!store.exists()) return SessionInfo(SessionStatus.NONE, message = "No hay ninguna sesión importada.")
        val status = SessionStatus.entries.firstOrNull { it.name == prefs.getString("status", null) } ?: SessionStatus.PENDING
        return SessionInfo(
            status = if (status == SessionStatus.NONE) SessionStatus.PENDING else status,
            lastVerifiedAt = prefs.getLong("verified", 0L),
            lastCheckedAt = prefs.getLong("checked", 0L),
            message = prefs.getString("message", null) ?: "Falta verificar la sesión con OnlyFans.",
        )
    }
}

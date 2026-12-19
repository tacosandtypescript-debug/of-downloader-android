package com.tacosandtypescript.ofdownloader.security

import android.content.Context
import com.tacosandtypescript.ofdownloader.storage.DekWrapper
import com.tacosandtypescript.ofdownloader.storage.VaultWriter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.security.SecureRandom

/** Opciones de la detección de intrusos (las implementa [SettingsStore]). */
interface IntrusionConfig {
    val intrusionEnabled: Boolean
    val intrusionLimit: Int
    val intrusionPhoto: Boolean
}

/** Racha de fallos en curso; persistente para que sobreviva a un reinicio de la app. */
interface StreakStore {
    var streak: Int
    var openId: String?
}

class PrefsStreakStore(context: Context) : StreakStore {
    private val prefs = context.getSharedPreferences("of_intrusion", Context.MODE_PRIVATE)
    override var streak: Int
        get() = prefs.getInt("streak", 0)
        set(v) { prefs.edit().putInt("streak", v).apply() }
    override var openId: String?
        get() = prefs.getString("open", null)
        set(v) { prefs.edit().apply { if (v == null) remove("open") else putString("open", v) }.apply() }
}

/**
 * Detección de intrusos en la pantalla de bloqueo.
 *
 * - Cada PIN incorrecto se registra (fecha y hora, contador) si la detección está activada.
 * - Al llegar al límite de fallos seguidos (1, 2 o 3) el incidente pasa a «pendiente» y, si el
 *   usuario lo habilitó y concedió el permiso, se hace una foto frontal con la cámara de forma visible
 *   para el sistema (indicador de cámara de Android). Si no es posible, el intento se registra igual.
 * - El propietario solo ve los incidentes tras desbloquear con el PIN correcto.
 * - No se guarda el PIN ni datos del dispositivo; no se envía nada fuera de él.
 */
class IntrusionManager(
    private val settings: IntrusionConfig,
    private val streaks: StreakStore,
    val log: IntrusionLog,
    private val camera: PhotoCapturer,
    private val wrapper: DekWrapper,
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    private val random = SecureRandom()

    private val _pendingCount = MutableStateFlow(log.pending().size)
    /** Incidentes pendientes de mostrar al propietario. Solo se consulta tras desbloquear. */
    val pendingCount: StateFlow<Int> = _pendingCount.asStateFlow()

    private val _changes = MutableStateFlow(0)
    /** Se incrementa con cada cambio en el historial, para refrescar pantallas. */
    val changes: StateFlow<Int> = _changes.asStateFlow()

    /** Fallos seguidos en curso (persistente: sobrevive a un reinicio de la app). */
    fun currentStreak(): Int = streaks.streak

    /** Llamar tras cada PIN incorrecto de la pantalla de bloqueo. Devuelve el incidente si se generó un evento. */
    suspend fun onFailedAttempt(): Incident? {
        if (!settings.intrusionEnabled) return null
        val now = clock()
        val streak = streaks.streak + 1
        val openId = streaks.openId
        val previous = openId?.let { log.get(it) }
        val triggered = streak >= settings.intrusionLimit
        var incident = Incident(
            id = previous?.id ?: newId(),
            firstAt = previous?.firstAt ?: now,
            lastAt = now,
            attempts = streak,
            triggered = triggered,
            status = if (triggered) IncidentStatus.PENDING else IncidentStatus.LOGGED,
            photoState = PhotoState.NONE,
            photo = null,
        )
        // Se guarda primero: el intento queda registrado aunque la cámara falle o tarde.
        log.upsert(incident)
        if (triggered) {
            // El incidente se cierra: el siguiente fallo empieza uno nuevo.
            streaks.streak = 0; streaks.openId = null
            incident = capturePhoto(incident)
        } else {
            streaks.streak = streak; streaks.openId = incident.id
        }
        refresh()
        return incident
    }

    /** PIN correcto: termina la racha de fallos. Los incidentes quedan en el historial. */
    fun onUnlocked() {
        streaks.streak = 0; streaks.openId = null
    }

    private suspend fun capturePhoto(incident: Incident): Incident {
        if (!settings.intrusionPhoto) return save(incident.copy(photoState = PhotoState.NOT_REQUESTED))
        return when (val result = camera.capture()) {
            is CaptureResult.Jpeg -> {
                val name = newId() + ".ofm"
                try {
                    VaultWriter.create(log.photoFile(name), wrapper).use { it.write(result.bytes, 0, result.bytes.size); it.finish() }
                    save(incident.copy(photoState = PhotoState.CAPTURED, photo = name))
                } catch (_: Exception) {
                    log.photoFile(name).delete()
                    save(incident.copy(photoState = PhotoState.UNAVAILABLE))
                }
            }
            CaptureResult.NoPermission -> save(incident.copy(photoState = PhotoState.NO_PERMISSION))
            CaptureResult.Unavailable -> save(incident.copy(photoState = PhotoState.UNAVAILABLE))
        }
    }

    private fun save(incident: Incident): Incident {
        // Si el propietario lo borró mientras tanto, no se resucita.
        if (log.get(incident.id) != null) log.upsert(incident) else incident.photo?.let { log.photoFile(it).delete() }
        return incident
    }

    fun markSeen(ids: Collection<String>, status: IncidentStatus = IncidentStatus.SEEN) {
        log.setStatus(ids, status)
        refresh()
    }

    fun delete(ids: Collection<String>) { log.delete(ids); refresh() }
    fun deleteAll() { log.deleteAll(); refresh() }

    fun refresh() {
        _pendingCount.value = log.pending().size
        _changes.value = _changes.value + 1
    }

    private fun newId(): String = ByteArray(8).also { random.nextBytes(it) }.joinToString("") { "%02x".format(it) }
}

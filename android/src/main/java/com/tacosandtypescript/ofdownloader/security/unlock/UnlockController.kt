package com.tacosandtypescript.ofdownloader.security.unlock

import com.tacosandtypescript.ofdownloader.security.AccessCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex

/**
 * Etapas reales del desbloqueo:
 * - VERIFYING: comprobación del PIN (PBKDF2). No hay progreso medible dentro de la operación.
 * - PREPARING: recuperación de claves y apertura del índice, en pasos contados ([UnlockState.done] de [UnlockState.total]).
 * - GRANTED: todo listo; la pantalla principal se muestra tras una transición corta.
 * - ERROR: algo falló al preparar. Nada se borra ni se modifica.
 */
enum class UnlockStage { IDLE, VERIFYING, PREPARING, GRANTED, ERROR }

data class UnlockState(
    val stage: UnlockStage = UnlockStage.IDLE,
    val verifyMs: Long = 0,
    val prepareMs: Long = 0,
    val done: Int = 0,
    val total: Int = 0,
) {
    /** Tiempo real de las operaciones (verificación + preparación). */
    val operationsMs: Long get() = verifyMs + prepareMs
    val busy: Boolean get() = stage == UnlockStage.VERIFYING || stage == UnlockStage.PREPARING || stage == UnlockStage.GRANTED
    /** Progreso medible de la preparación (0..1); 0 si aún no empezó o no es medible. */
    val prepareFraction: Float get() = if (total <= 0) 0f else (done.toFloat() / total).coerceIn(0f, 1f)
}

sealed interface UnlockResult {
    data object Granted : UnlockResult
    /** Ya hay un desbloqueo en curso: la segunda petición se ignora. */
    data object InProgress : UnlockResult
    data class Rejected(val check: AccessCheck) : UnlockResult
    data object Failed : UnlockResult
}

/**
 * Orquesta el desbloqueo con exclusión mutua: solo un proceso a la vez.
 * No guarda PIN, claves, nombres de archivo ni rutas en el estado ni en los errores.
 */
class UnlockController(private val nanoTime: () -> Long = System::nanoTime) {
    private val gate = Mutex()
    private val mutable = MutableStateFlow(UnlockState())
    val state = mutable.asStateFlow()

    /**
     * @param verify comprueba el PIN; solo si es [AccessCheck.Granted] se continúa.
     * @param prepare recupera claves y abre el índice. Llama a `onStep(hechos, total)` en cada paso real.
     * @param grant se ejecuta cuando todo está listo (p. ej. mostrar la app tras la transición).
     */
    suspend fun run(
        verify: suspend () -> AccessCheck,
        prepare: suspend (onStep: (done: Int, total: Int) -> Unit) -> Unit,
        grant: suspend (UnlockState) -> Unit,
    ): UnlockResult {
        if (!gate.tryLock()) return UnlockResult.InProgress
        try {
            mutable.value = UnlockState(UnlockStage.VERIFYING)
            val checkStart = nanoTime()
            val check = verify()
            val checkMs = elapsed(checkStart)
            currentCoroutineContext().ensureActive()
            if (check != AccessCheck.Granted) {
                mutable.value = UnlockState(verifyMs = checkMs)
                return UnlockResult.Rejected(check)
            }
            mutable.value = UnlockState(UnlockStage.PREPARING, verifyMs = checkMs)
            val prepareStart = nanoTime()
            prepare { done, total -> mutable.value = mutable.value.copy(done = done, total = total) }
            currentCoroutineContext().ensureActive()
            val ready = mutable.value.copy(stage = UnlockStage.GRANTED, prepareMs = elapsed(prepareStart))
            mutable.value = ready
            grant(ready)
            return UnlockResult.Granted
        } catch (cancelled: CancellationException) {
            mutable.value = UnlockState()
            throw cancelled
        } catch (_: Exception) {
            mutable.value = mutable.value.copy(stage = UnlockStage.ERROR)
            return UnlockResult.Failed
        } finally {
            gate.unlock()
        }
    }

    /** Vuelve al teclado tras un error (sin tocar archivos). */
    fun clearError() {
        if (mutable.value.stage == UnlockStage.ERROR) mutable.value = UnlockState()
    }

    private fun elapsed(start: Long) = ((nanoTime() - start) / 1_000_000).coerceAtLeast(0)

    companion object {
        /** La transición aparece de inmediato al sexto dígito (la verificación real nunca es instantánea). */
        const val SHOW_AFTER_MS = 0L
        /** Tiempo que se muestra la confirmación antes de entrar en la app. */
        const val SUCCESS_TRANSITION_MS = 250L
        const val ERROR_MESSAGE = "No se pudo abrir la bóveda de forma segura. Tus archivos no se han borrado ni modificado. Inténtalo de nuevo."
    }
}

package com.tacosandtypescript.ofdownloader.qrtransfer

import android.content.Context

/** Almacén de clave/valor para el registro de transferencias. Solo guarda identificadores y contadores, nunca datos de sesión. */
interface QrRegistryStore {
    fun read(): Map<String, String>
    fun write(values: Map<String, String>)
}

class SharedPrefsQrRegistry(context: Context) : QrRegistryStore {
    private val prefs = context.applicationContext.getSharedPreferences("qr_transfer_registry", Context.MODE_PRIVATE)

    @Suppress("UNCHECKED_CAST")
    override fun read(): Map<String, String> = prefs.all.filterValues { it is String } as Map<String, String>

    override fun write(values: Map<String, String>) {
        prefs.edit().clear().apply { values.forEach { (k, v) -> putString(k, v) } }.apply()
    }
}

class InMemoryQrRegistry : QrRegistryStore {
    private var data: Map<String, String> = emptyMap()
    override fun read() = data
    override fun write(values: Map<String, String>) { data = values.toMap() }
}

/**
 * Límite de intentos y un solo uso por transferencia. Persiste: reiniciar la app no devuelve los intentos
 * ni permite reutilizar un QR ya importado.
 */
class QrTransferGuard(
    private val store: QrRegistryStore,
    private val nowSeconds: () -> Long = { System.currentTimeMillis() / 1000 },
) {
    sealed interface Status {
        data class Open(val attemptsLeft: Int) : Status
        data object Used : Status
        data object Burned : Status
    }

    @Synchronized
    fun status(id: String): Status {
        val entry = prune(store.read())[id] ?: return Status.Open(MAX_ATTEMPTS)
        return when {
            entry.startsWith("U|") -> Status.Used
            entry.startsWith("B|") -> Status.Burned
            else -> Status.Open((MAX_ATTEMPTS - (entry.substringBefore('|').toIntOrNull() ?: 0)).coerceAtLeast(0))
        }
    }

    /** Registra un código incorrecto y devuelve los intentos que quedan (0 = transferencia anulada). */
    @Synchronized
    fun recordWrongCode(id: String): Int {
        val all = prune(store.read()).toMutableMap()
        val used = (all[id]?.takeIf { it[0].isDigit() }?.substringBefore('|')?.toIntOrNull() ?: 0) + 1
        all[id] = if (used >= MAX_ATTEMPTS) "B|${nowSeconds()}" else "$used|${nowSeconds()}"
        store.write(all)
        return (MAX_ATTEMPTS - used).coerceAtLeast(0)
    }

    @Synchronized
    fun markUsed(id: String) {
        val all = prune(store.read()).toMutableMap()
        all[id] = "U|${nowSeconds()}"
        store.write(all)
    }

    private fun prune(all: Map<String, String>): Map<String, String> {
        val limit = nowSeconds() - KEEP_SECONDS
        val kept = all.filter { (it.value.substringAfter('|').toLongOrNull() ?: 0L) >= limit }
        return if (kept.size > MAX_ENTRIES) kept.entries.sortedByDescending { it.value.substringAfter('|').toLongOrNull() ?: 0L }.take(MAX_ENTRIES).associate { it.toPair() } else kept
    }

    companion object {
        const val MAX_ATTEMPTS = 5
        private const val KEEP_SECONDS = 7L * 24 * 3600
        private const val MAX_ENTRIES = 200
    }
}

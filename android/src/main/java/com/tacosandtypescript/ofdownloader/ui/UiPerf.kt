package com.tacosandtypescript.ofdownloader.ui

import android.os.SystemClock
import android.util.Log
import com.tacosandtypescript.ofdownloader.BuildConfig
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Medición de rendimiento SOLO en compilaciones de depuración (etiqueta `OFPerf`): contadores y tiempos.
 * No registra nombres, rutas, claves ni contenido.
 */
object UiPerf {
    private val counters = ConcurrentHashMap<String, AtomicInteger>()
    private val starts = ConcurrentHashMap<String, Long>()

    /** Cuenta una operación costosa (consulta a la API, consulta a Room, descifrado). */
    fun count(name: String) {
        if (!BuildConfig.DEBUG) return
        val n = counters.getOrPut(name) { AtomicInteger() }.incrementAndGet()
        Log.i("OFPerf", "count $name=$n")
    }

    fun start(screen: String) { if (BuildConfig.DEBUG) starts[screen] = SystemClock.elapsedRealtime() }

    /** Tiempo desde [start] hasta este hito (p. ej. primera lista no vacía, primera miniatura dibujada). */
    fun milestone(screen: String, what: String, extra: String = "") {
        if (!BuildConfig.DEBUG) return
        val t = starts[screen] ?: return
        Log.i("OFPerf", "screen=$screen $what +${SystemClock.elapsedRealtime() - t}ms $extra".trim())
    }
}

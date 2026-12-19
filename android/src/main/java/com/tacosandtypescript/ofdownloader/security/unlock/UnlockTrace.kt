package com.tacosandtypescript.ofdownloader.security.unlock

import android.os.SystemClock
import android.util.Log
import com.tacosandtypescript.ofdownloader.BuildConfig

/**
 * Trazas de rendimiento solo en compilaciones de depuración: tiempos, nunca PIN, claves ni nombres de archivo.
 * Etiqueta `OFTrace`.
 */
object UnlockTrace {
    @Volatile var touchDownUptime = 0L
    @Volatile private var sixthNanos = 0L

    fun touch(uptimeMillis: Long) { touchDownUptime = uptimeMillis }

    /** Del toque (marca de tiempo del sistema) hasta el cuadro dibujado con el círculo ya relleno. */
    fun dotDrawn(count: Int) {
        if (!BuildConfig.DEBUG || count == 0 || touchDownUptime == 0L) return
        Log.i("OFTrace", "touch_to_dot_ms=${SystemClock.uptimeMillis() - touchDownUptime} digit=$count")
    }

    fun sixthDigit() { sixthNanos = System.nanoTime(); mark("sixth_digit") }

    fun mark(event: String) {
        if (!BuildConfig.DEBUG || sixthNanos == 0L) return
        Log.i("OFTrace", "$event t=${(System.nanoTime() - sixthNanos) / 1_000_000}ms")
    }
}

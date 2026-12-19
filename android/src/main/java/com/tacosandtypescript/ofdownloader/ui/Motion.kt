package com.tacosandtypescript.ofdownloader.ui

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** Duraciones y curvas comunes: movimientos con aceleración y desaceleración suaves, sin exagerar. */
object Motion {
    const val FAST = 160
    const val STD = 280
    const val SLOW = 420
    val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    val Standard = FastOutSlowInEasing

    /** Retraso escalonado de la aparición: tope de 8 elementos para que nunca ralentice la pantalla. */
    fun staggerDelayMs(index: Int): Int = index.coerceIn(0, MAX_STAGGER) * STAGGER_STEP_MS
    const val MAX_STAGGER = 8
    const val STAGGER_STEP_MS = 45

    /** «Reducir animaciones» de Android: la escala de animación a 0 desactiva el movimiento decorativo. */
    fun isReduced(animatorScale: Float): Boolean = animatorScale <= 0f
}

/** Verdadero si el usuario desactivó las animaciones del sistema (Opciones de desarrollador / Accesibilidad). */
@Composable
fun rememberReduceMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember { Motion.isReduced(Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)) }
}

/** Aparición progresiva: fundido + leve subida, escalonada por posición. Solo se anima la primera vez. */
@Composable
fun Modifier.appear(index: Int = 0, enabled: Boolean = true, rise: Int = 14): Modifier {
    if (!enabled || rememberReduceMotion()) return this
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(Motion.STD + 60, delayMillis = Motion.staggerDelayMs(index), easing = Motion.Emphasized))
    }
    return graphicsLayer {
        val p = progress.value
        alpha = p
        translationY = (1f - p) * rise.dp.toPx()
    }
}

/**
 * Fase de reloj 0..1 para efectos ambientales. Se actualiza a [fps] cuadros por segundo (no a la frecuencia de la
 * pantalla), solo mientras la app está visible y, si [maxRunMs] > 0, se detiene pasado ese tiempo (el fondo se «asienta»):
 * una pantalla quieta no debe gastar batería. Con [maxRunMs] = 0 sigue mientras la pantalla esté visible
 * (actividad real en curso, desbloqueo). Se lee en la fase de dibujo (sin recomposición). Con movimiento reducido queda fija.
 */
@Composable
fun rememberAmbientPhase(durationMs: Int = 12_000, running: Boolean = true, fps: Int = 30, maxRunMs: Long = 0L): State<Float> {
    val reduce = rememberReduceMotion()
    val phase = remember { mutableFloatStateOf(0.35f) }
    if (reduce || !running) return phase
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(durationMs, fps, maxRunMs) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val step = (1000 / fps).toLong().coerceAtLeast(8L)
            val start = SystemClock.uptimeMillis()
            while (maxRunMs <= 0L || SystemClock.uptimeMillis() - start < maxRunMs) {
                phase.floatValue = (SystemClock.uptimeMillis() % durationMs).toFloat() / durationMs
                delay(step)
            }
        }
    }
    return phase
}

/** Latido suave 0..1 (ida y vuelta) para indicadores de actividad. */
@Composable
fun rememberPulse(durationMs: Int = 1100, running: Boolean = true): State<Float> {
    val reduce = rememberReduceMotion()
    if (reduce || !running) return remember { mutableFloatStateOf(if (running) 1f else 0f) }
    val transition = rememberInfiniteTransition(label = "pulse")
    return transition.animateFloat(0f, 1f, infiniteRepeatable(tween(durationMs, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "pulse")
}

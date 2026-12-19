package com.tacosandtypescript.ofdownloader.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tacosandtypescript.ofdownloader.security.unlock.UnlockController
import com.tacosandtypescript.ofdownloader.security.unlock.UnlockStage
import com.tacosandtypescript.ofdownloader.ui.theme.Palette
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.tacosandtypescript.ofdownloader.security.unlock.UnlockPhase
import com.tacosandtypescript.ofdownloader.ui.rememberAmbientPhase
import com.tacosandtypescript.ofdownloader.ui.rememberReduceMotion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val OverlayBackground = Color(0xFF060608)
private val OverlayText = Color(0xFFE6E6EC)
private val OverlayMuted = Color(0xFF8B8B97)

/**
 * Capa de desbloqueo premium. Cada fase se deriva del estado real ([UnlockPhase]): el candado se abre por etapas
 * conforme terminan operaciones reales; no hay porcentajes inventados ni esperas artificiales.
 * No muestra nombres de archivo, miniaturas ni datos privados. Ante un error, solo texto genérico.
 */
@Composable
@Suppress("UNUSED_PARAMETER")
fun UnlockOverlay(stage: UnlockStage, fraction: Float, onBack: () -> Unit, vault: Boolean = false, step: Int = 0) {
    val phase = UnlockPhase.from(stage, step, vault)
    if (com.tacosandtypescript.ofdownloader.BuildConfig.DEBUG) LaunchedEffect(phase) { android.util.Log.i("OFUnlock", "phase=$phase vault=$vault t=${android.os.SystemClock.elapsedRealtime() % 100000}") }
    Box(
        Modifier
            .fillMaxSize()
            .background(OverlayBackground)
            // Consume los toques para que no lleguen al teclado de debajo mientras se desbloquea.
            .pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center,
    ) {
        if (phase == UnlockPhase.ERROR) { ErrorStage(onBack); return@Box }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            VaultEmblem(phase)
            AnimatedContent(
                targetState = phase,
                transitionSpec = { (fadeIn(tween(220, delayMillis = 60)) + slideInVertically(tween(260)) { it / 3 }) togetherWith (fadeOut(tween(120)) + slideOutVertically(tween(160)) { -it / 4 }) },
                label = "unlock-label",
            ) { p ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(p.label, color = OverlayText, fontSize = 20.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp))
                    if (p == UnlockPhase.GRANTED && vault) Text("Tu bóveda privada está lista", color = OverlayMuted, fontSize = 14.sp, textAlign = TextAlign.Center)
                }
            }
            if (vault) PhaseStepper(phase)
        }
    }
}

/** Cinco segmentos: se llenan según avanzan las operaciones reales; el activo late. */
@Composable
private fun PhaseStepper(phase: UnlockPhase) {
    val steps = UnlockPhase.VAULT_STEPS
    val reduce = rememberReduceMotion()
    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        steps.forEachIndexed { i, s ->
            val reached = phase.ordinal >= s.ordinal
            val color by animateColorAsState(if (reached) Palette.Accent else Color(0x22FFFFFF), if (reduce) snap() else tween(300), label = "seg")
            val w by animateFloatAsState(if (phase == s && phase != UnlockPhase.GRANTED) 30f else 18f, if (reduce) snap() else spring(dampingRatio = 0.7f, stiffness = 400f), label = "segw")
            Box(Modifier.width(w.dp).height(4.dp).background(color, RoundedCornerShape(50)))
        }
    }
}

/**
 * Emblema de la bóveda: escudo luminoso, candado que se abre por fases, líneas de energía y partículas.
 * Con «reducir animaciones» queda estático (solo cambia la apertura del candado, sin movimiento continuo).
 */
@Composable
private fun VaultEmblem(phase: UnlockPhase) {
    val reduce = rememberReduceMotion()
    val clock by rememberAmbientPhase(durationMs = 6_000, fps = 60)
    val open by animateFloatAsState(phase.openness, if (reduce) snap() else spring(dampingRatio = 0.62f, stiffness = 140f), label = "open")
    val energy by animateFloatAsState(
        when (phase) { UnlockPhase.VERIFYING -> 0.25f; UnlockPhase.KEYS -> 0.55f; UnlockPhase.DECRYPTING -> 1f; UnlockPhase.PREPARING -> 0.7f; else -> 0f },
        if (reduce) snap() else tween(350), label = "energy",
    )
    val burst = remember { Animatable(0f) }
    LaunchedEffect(phase == UnlockPhase.GRANTED) {
        if (phase == UnlockPhase.GRANTED && !reduce) { burst.snapTo(0f); burst.animateTo(1f, tween(650, easing = FastOutSlowInEasing)) }
    }
    val granted = phase == UnlockPhase.GRANTED
    val checkScale by animateFloatAsState(if (granted) 1f else 0f, if (reduce) snap() else spring(dampingRatio = 0.55f, stiffness = 300f), label = "check")
    val tau = (2 * PI).toFloat()

    Box(Modifier.size(220.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val c = center
            val r = size.minDimension / 2f
            val t = clock
            // Luz violeta de fondo (respira con la energía de la fase).
            val glowR = r * (0.85f + 0.15f * open)
            drawCircle(Brush.radialGradient(listOf(Palette.Accent.copy(alpha = 0.16f + 0.26f * energy + 0.2f * open), Color.Transparent), center = c, radius = glowR), radius = glowR, center = c)
            // Anillo de escudo.
            drawCircle(Color(0x22FFFFFF), radius = r * 0.74f, center = c, style = Stroke(1.5.dp.toPx()))
            drawArc(Palette.Accent.copy(alpha = 0.9f), startAngle = (t * 360f) % 360f, sweepAngle = 70f + 110f * open, useCenter = false,
                topLeft = Offset(c.x - r * 0.74f, c.y - r * 0.74f), size = Size(r * 1.48f, r * 1.48f), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
            // Líneas de energía que convergen hacia el candado mientras se trabaja con las claves.
            if (energy > 0.01f) for (i in 0 until 12) {
                val a = (i / 12f + t * 0.15f) * tau
                val inner = r * (0.30f + 0.06f * sin((t * 3f + i * 0.4f) * tau))
                val outer = r * (0.62f + 0.10f * energy)
                drawLine(Palette.Accent.copy(alpha = 0.10f + 0.30f * energy), Offset(c.x + cos(a) * outer, c.y + sin(a) * outer), Offset(c.x + cos(a) * inner, c.y + sin(a) * inner), strokeWidth = 1.5.dp.toPx(), cap = StrokeCap.Round)
            }
            // Partículas en órbita.
            if (energy > 0.01f) for (i in 0 until 16) {
                val a = (i / 16f + t * (0.2f + 0.5f * energy) * (if (i % 2 == 0) 1f else -1f)) * tau
                val rad = r * (0.80f + 0.07f * (i % 3))
                drawCircle(Palette.Accent.copy(alpha = 0.18f + 0.4f * energy), radius = (1.2f + (i % 3)).dp.toPx(), center = Offset(c.x + cos(a) * rad, c.y + sin(a) * rad))
            }
            // Onda de apertura al conceder el acceso.
            val b = burst.value
            if (b > 0f && b < 1f) {
                drawCircle(Palette.Accent.copy(alpha = (1f - b) * 0.55f), radius = r * (0.4f + 0.75f * b), center = c, style = Stroke((6f * (1f - b) + 1f).dp.toPx()))
                drawCircle(Color.White.copy(alpha = (1f - b) * 0.25f), radius = r * (0.3f + 0.5f * b), center = c)
            }
            drawLock(c, open, granted)
        }
        Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(34.dp).graphicsLayer { scaleX = checkScale; scaleY = checkScale; translationY = 14.dp.toPx(); alpha = checkScale.coerceIn(0f, 1f) })
    }
}

/** Candado: el arco se eleva y gira sobre su pata derecha según [open]. */
private fun DrawScope.drawLock(c: Offset, open: Float, granted: Boolean) {
    val bodyW = 84.dp.toPx(); val bodyH = 64.dp.toPx()
    val bodyTop = c.y - 4.dp.toPx()
    val left = c.x - bodyW / 2f
    val legX = 22.dp.toPx(); val legH = 14.dp.toPx(); val arcR = legX
    val lift = open * 12.dp.toPx()
    val pivot = Offset(c.x + legX, bodyTop - lift)
    rotate(-open * 32f, pivot = pivot) {
        val path = Path().apply {
            moveTo(c.x - legX, bodyTop - lift)
            lineTo(c.x - legX, bodyTop - lift - legH)
            arcTo(androidx.compose.ui.geometry.Rect(c.x - arcR, bodyTop - lift - legH - arcR, c.x + arcR, bodyTop - lift - legH + arcR), 180f, 180f, false)
            lineTo(c.x + legX, bodyTop - lift)
        }
        drawPath(path, Brush.linearGradient(listOf(Color(0xFFD8CCFF), Palette.Accent)), style = Stroke(8.dp.toPx(), cap = StrokeCap.Round))
    }
    drawRoundRect(
        Brush.linearGradient(listOf(Color(0xFFC4B5FD), Palette.Accent, Palette.AccentDeep), start = Offset(left, bodyTop), end = Offset(left + bodyW, bodyTop + bodyH)),
        topLeft = Offset(left, bodyTop), size = Size(bodyW, bodyH), cornerRadius = CornerRadius(14.dp.toPx()),
    )
    if (!granted) {
        // Ojo de la cerradura: se ilumina conforme la bóveda se abre.
        val k = Offset(c.x, bodyTop + bodyH * 0.42f)
        drawCircle(Color(0xFF0D0E12).copy(alpha = 0.85f - 0.35f * open), radius = 7.dp.toPx(), center = k)
        drawRoundRect(Color(0xFF0D0E12).copy(alpha = 0.85f - 0.35f * open), topLeft = Offset(k.x - 2.5.dp.toPx(), k.y), size = Size(5.dp.toPx(), 15.dp.toPx()), cornerRadius = CornerRadius(2.dp.toPx()))
    }
}

@Composable
private fun ErrorStage(onBack: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.padding(horizontal = 32.dp).fillMaxWidth(),
    ) {
        Icon(Icons.Default.Warning, contentDescription = null, tint = Palette.Danger, modifier = Modifier.size(44.dp))
        Text(UnlockController.ERROR_MESSAGE, color = OverlayText, fontSize = 15.sp, textAlign = TextAlign.Center)
        OutlinedButton(onClick = onBack, shape = RoundedCornerShape(50)) { Text("Volver", color = Palette.Accent) }
    }
}

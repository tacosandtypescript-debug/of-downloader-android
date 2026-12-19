package com.tacosandtypescript.ofdownloader.ui

import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.SecureFlagPolicy
import com.tacosandtypescript.ofdownloader.ui.theme.Palette
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Cada pantalla principal tiene su propio fondo animado, con la misma identidad oscura y violeta. */
enum class HeaderStyle { GLOW, PULSE, BARS, SHIELD, ORBIT }

private fun frac(x: Float) = x - kotlin.math.floor(x)

/** Fondo ambiental: degradado oscuro, luz violeta que deriva despacio y un elemento propio por estilo. */
@Composable
fun AmbientBackdrop(style: HeaderStyle, active: Boolean, modifier: Modifier = Modifier) {
    // 15 cuadros/s y se detiene a los 12 s si no hay actividad real: una pantalla quieta no consume CPU.
    val phase by rememberAmbientPhase(if (style == HeaderStyle.BARS) 1800 else 14_000, fps = if (active) 24 else 15, maxRunMs = if (active) 0L else 12_000L)
    val tau = (2 * PI).toFloat()
    Box(
        // Capa propia y brochas en caché: cada cuadro solo traslada formas ya preparadas.
        modifier.graphicsLayer { }.drawWithCache {
            val base = Brush.linearGradient(listOf(Color(0xFF211A3E), Color(0xFF14111F), Color(0xFF0F0F15)), start = Offset.Zero, end = Offset(size.width, size.height))
            val orbR = size.height * 1.15f
            val orbBrush = Brush.radialGradient(listOf(Palette.Accent.copy(alpha = 0.30f), Color.Transparent), center = Offset.Zero, radius = orbR)
            val sweep = Brush.linearGradient(listOf(Color.Transparent, Palette.Accent.copy(alpha = 0.18f), Color.Transparent))
            onDrawBehind {
                val t = phase
                drawRect(base)
                translate(size.width * (0.80f + 0.07f * sin(t * tau)), size.height * (0.20f + 0.14f * cos(t * tau))) {
                    drawCircle(orbBrush, radius = orbR, center = Offset.Zero)
                }
                when (style) {
                    HeaderStyle.GLOW -> for (i in 0 until 10) {
                        val x = frac(i * 0.618f) * size.width
                        val y = (frac(i * 0.381f + 0.13f) - t * (0.25f + 0.1f * (i % 3))).let { frac(it + 1f) } * size.height
                        drawCircle(Palette.Accent.copy(alpha = 0.10f + 0.04f * (i % 4)), radius = (1.2f + (i % 3) * 0.7f).dp.toPx(), center = Offset(x, y))
                    }
                    HeaderStyle.PULSE -> {
                        val c = Offset(size.width * 0.14f, size.height * 0.5f)
                        for (k in 0 until 3) {
                            val r = frac(t * (if (active) 7f else 3f) + k / 3f)
                            drawCircle(Palette.Accent.copy(alpha = (1f - r) * (if (active) 0.34f else 0.16f)), radius = r * size.width * 0.38f, center = c, style = Stroke(1.5.dp.toPx()))
                        }
                    }
                    HeaderStyle.BARS -> {
                        val n = 24
                        val gap = size.width / n
                        for (i in 0 until n) {
                            val amp = if (active) 0.55f else 0.07f
                            val h = size.height * (0.05f + amp * abs(sin((t * 2f + i * 0.21f) * tau)))
                            drawRoundRect(
                                Palette.Accent.copy(alpha = if (active) 0.32f else 0.14f),
                                topLeft = Offset(i * gap + gap * 0.25f, size.height - h), size = Size(gap * 0.5f, h),
                                cornerRadius = CornerRadius(gap * 0.25f),
                            )
                        }
                    }
                    HeaderStyle.SHIELD -> {
                        val x = (t * 1.6f - 0.3f) * size.width
                        drawLine(sweep, Offset(x, 0f), Offset(x - size.height * 0.5f, size.height), strokeWidth = 46.dp.toPx())
                        for (k in 1..3) drawCircle(Palette.Accent.copy(alpha = 0.07f), radius = k * size.height * 0.42f, center = Offset(size.width * 0.9f, size.height * 0.5f), style = Stroke(1.dp.toPx()))
                    }
                    HeaderStyle.ORBIT -> {
                        val c = Offset(size.width * 0.88f, size.height * 0.5f)
                        val r = size.height * 0.62f
                        rotate(t * 360f, pivot = c) {
                            drawCircle(Palette.Accent.copy(alpha = 0.22f), radius = r, center = c, style = Stroke(1.2.dp.toPx(), cap = StrokeCap.Round, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(10f, 16f))))
                            drawCircle(Palette.Accent.copy(alpha = 0.55f), radius = 3.dp.toPx(), center = Offset(c.x + r, c.y))
                        }
                        rotate(-t * 220f, pivot = c) {
                            drawRect(Palette.Accent.copy(alpha = 0.10f), topLeft = Offset(c.x - r * 0.5f, c.y - r * 0.5f), size = Size(r, r), style = Stroke(1.dp.toPx()))
                        }
                    }
                }
            }
        },
    )
}

/**
 * Encabezado de pantalla con profundidad: tarjeta de cristal oscuro con borde luminoso, fondo ambiental propio
 * y un indicador real de actividad (sincronización, descargas…). [busy] solo debe ser verdadero si hay una operación en curso.
 */
@Composable
fun HeroHeader(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    style: HeaderStyle,
    modifier: Modifier = Modifier,
    status: String? = null,
    busy: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val shape = RoundedCornerShape(26.dp)
    Box(
        modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 2.dp)
            .appear()
            .clip(shape)
            .border(1.dp, Brush.linearGradient(listOf(Palette.Accent.copy(alpha = 0.50f), Palette.Outline.copy(alpha = 0.35f), Palette.Accent.copy(alpha = 0.15f))), shape),
    ) {
        AmbientBackdrop(style, active = busy, modifier = Modifier.matchParentSize())
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            HeaderBadge(icon, busy)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) {
                    AnimatedContent(subtitle, transitionSpec = { fadeIn(tween(Motion.STD)) togetherWith fadeOut(tween(Motion.FAST)) }, label = "hero-sub") { s ->
                        Text(s, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                    }
                }
                if (status != null) ActivityChip(status, busy)
            }
            actions()
        }
    }
}

@Composable
private fun HeaderBadge(icon: ImageVector, busy: Boolean) {
    val pulse by rememberPulse(1000, running = busy)
    Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
        if (busy) Canvas(Modifier.fillMaxSize()) {
            val grow = pulse
            drawCircle(Palette.Accent.copy(alpha = 0.35f * (1f - grow)), radius = size.minDimension / 2f * (0.78f + 0.22f * grow), style = Stroke(1.5.dp.toPx()))
        }
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Palette.Accent.copy(alpha = 0.30f), Palette.AccentDeep.copy(alpha = 0.18f))))
                .border(1.dp, Palette.Accent.copy(alpha = 0.45f), CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, contentDescription = null, tint = Palette.Accent, modifier = Modifier.size(22.dp)) }
    }
}

/** Indicador de actividad: punto que late solo mientras hay trabajo real en curso. */
@Composable
fun ActivityChip(text: String, busy: Boolean, modifier: Modifier = Modifier) {
    val pulse by rememberPulse(900, running = busy)
    Row(
        modifier.padding(top = 4.dp).clip(RoundedCornerShape(50)).background(Color(0x22A78BFA)).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.size(7.dp).graphicsLayer { val s = if (busy) 0.7f + 0.5f * pulse else 1f; scaleX = s; scaleY = s }.clip(CircleShape).background(if (busy) Palette.Accent else Palette.Success))
        Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
    }
}

enum class DialogTone { NEUTRAL, DANGER }

/**
 * Ventana emergente premium: cristal oscuro, borde luminoso, fondo desenfocado (Android 12+), entrada con fundido,
 * escala y subida. Protegida con FLAG_SECURE como el resto de la app (no sale en capturas ni en «recientes»).
 */
@Composable
fun AppAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    tone: DialogTone = DialogTone.NEUTRAL,
) {
    Dialog(onDismissRequest = onDismissRequest, properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)) {
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { w ->
                w.setDimAmount(0.60f)
                if (Build.VERSION.SDK_INT >= 31) {
                    w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    w.attributes = w.attributes.also { it.blurBehindRadius = 24 }
                }
            }
        }
        val reduce = rememberReduceMotion()
        val p = remember { Animatable(if (reduce) 1f else 0f) }
        LaunchedEffect(Unit) { if (!reduce) p.animateTo(1f, tween(Motion.STD, easing = Motion.Emphasized)) }
        val accent = if (tone == DialogTone.DANGER) Palette.Danger else Palette.Accent
        val shape = RoundedCornerShape(28.dp)
        // Ancho acotado y alto según la pantalla real: en horizontal (≈393 dp de alto) el diálogo no puede salirse.
        val maxTextHeight = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.42f).coerceAtMost(380f).dp
        Surface(
            modifier = modifier.widthIn(max = 520.dp).graphicsLayer {
                val v = p.value
                alpha = v; scaleX = 0.94f + 0.06f * v; scaleY = 0.94f + 0.06f * v; translationY = (1f - v) * 28.dp.toPx()
            },
            shape = shape, color = Color(0xF2161320),
            border = BorderStroke(1.dp, Brush.linearGradient(listOf(accent.copy(alpha = 0.55f), Palette.Outline.copy(alpha = 0.3f), accent.copy(alpha = 0.18f)))),
            shadowElevation = 24.dp,
        ) {
            Column(Modifier.padding(start = 24.dp, end = 20.dp, top = 22.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(38.dp).clip(CircleShape).background(accent.copy(alpha = 0.16f)).border(1.dp, accent.copy(alpha = 0.4f), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(if (tone == DialogTone.DANGER) Icons.Default.Warning else Icons.Default.Shield, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
                    }
                    if (title != null) Box(Modifier.weight(1f)) {
                        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalTextStyle provides MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp, fontWeight = FontWeight.SemiBold)) { title() }
                    }
                }
                if (text != null) Box(Modifier.heightIn(max = maxTextHeight).verticalScroll(rememberScrollState())) {
                    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalTextStyle provides MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)) { text() }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    dismissButton?.invoke()
                    confirmButton()
                }
            }
        }
    }
}

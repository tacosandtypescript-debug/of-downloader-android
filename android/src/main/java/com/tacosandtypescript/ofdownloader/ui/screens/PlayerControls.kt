package com.tacosandtypescript.ofdownloader.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import com.tacosandtypescript.ofdownloader.ui.formatDuration
import com.tacosandtypescript.ofdownloader.ui.pressScale
import com.tacosandtypescript.ofdownloader.ui.theme.Palette

/** Botón circular del reproductor: cristal translúcido o acento violeta, con respuesta táctil. */
@Composable
fun PlayerButton(
    onClick: () -> Unit,
    contentDescription: String,
    size: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    ghost: Boolean = false,
    content: @Composable () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val base = modifier
        .size(size)
        .pressScale(source, pressed = 0.88f)
        .then(
            when {
                accent -> Modifier
                    .shadow(18.dp, CircleShape, ambientColor = Palette.AccentDeep, spotColor = Palette.AccentDeep)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(Palette.Accent, Palette.AccentDeep)))
                ghost -> Modifier.clip(CircleShape)
                else -> Modifier
                    .clip(CircleShape)
                    .background(Color(0x80000000))
                    .border(BorderStroke(1.dp, Color(0x33FFFFFF)), CircleShape)
            }
        )
        .clickable(interactionSource = source, indication = null, onClick = onClick)
    Box(base, contentAlignment = Alignment.Center) { content() }
}

@Composable
fun PlayerIcon(icon: ImageVector, description: String?, size: androidx.compose.ui.unit.Dp = 24.dp) {
    Icon(icon, contentDescription = description, tint = Color.White, modifier = Modifier.size(size))
}

/** Barra fina con indicador que crece al arrastrar. Sirve para el progreso y para el volumen. */
@Composable
fun SleekSeekBar(
    value: Float,
    max: Float,
    onStart: () -> Unit,
    onChange: (Float) -> Unit,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    description: String = "Progreso",
) {
    var width by remember { mutableStateOf(1) }
    var active by remember { mutableStateOf(false) }
    val trackH by animateDpAsState(if (active) 5.dp else 3.dp, tween(150), label = "trackH")
    val thumbR by animateDpAsState(if (active) 8.dp else 5.dp, tween(150), label = "thumbR")
    fun fraction(x: Float) = (x / width).coerceIn(0f, 1f) * max
    Box(
        modifier
            .height(32.dp)
            .onSizeChanged { width = it.width.coerceAtLeast(1) }
            .pointerInput(max) {
                detectTapGestures(onTap = { o -> onStart(); onChange(fraction(o.x)); onFinished() })
            }
            .pointerInput(max) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> active = true; onStart(); onChange(fraction(o.x)) },
                    onDragEnd = { active = false; onFinished() },
                    onDragCancel = { active = false; onFinished() },
                ) { change, _ -> change.consume(); onChange(fraction(change.position.x)) }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val cy = size.height / 2f
            val th = trackH.toPx()
            val progress = if (max <= 0f) 0f else (value / max).coerceIn(0f, 1f)
            val x = size.width * progress
            drawLine(Color(0x40FFFFFF), Offset(0f, cy), Offset(size.width, cy), th, StrokeCap.Round)
            if (x > 0f) drawLine(
                Brush.horizontalGradient(listOf(Palette.AccentDeep, Palette.Accent), 0f, size.width).let { it }, Offset(0f, cy), Offset(x, cy), th, StrokeCap.Round,
            )
            val r = thumbR.toPx()
            drawCircle(Palette.Accent.copy(alpha = if (active) 0.35f else 0.22f), r * 1.7f, Offset(x.coerceIn(r, size.width - r), cy))
            drawCircle(Color.White, r, Offset(x.coerceIn(r, size.width - r), cy))
        }
    }
}

/** Capa completa de controles: degradados sutiles, botón central, barra de progreso y fila inferior. */
@Composable
fun PlayerControlsOverlay(
    visible: Boolean,
    playing: Boolean,
    buffering: Boolean,
    fullscreen: Boolean,
    position: Long,
    duration: Long,
    volume: Float,
    onPlayPause: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onScrubStart: () -> Unit,
    onScrub: (Float) -> Unit,
    onScrubEnd: () -> Unit,
    onVolume: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onFullscreen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize()) {
        // Degradado superior solo en pantalla completa (si no, lo pone la barra del visor).
        AnimatedVisibility(visible && fullscreen, enter = fadeIn(tween(220)), exit = fadeOut(tween(220)), modifier = Modifier.align(Alignment.TopCenter)) {
            Box(Modifier.fillMaxWidth().height(96.dp).background(Brush.verticalGradient(listOf(Color(0xB3000000), Color.Transparent))))
        }
        AnimatedVisibility(visible && fullscreen, enter = fadeIn(tween(220)), exit = fadeOut(tween(220)), modifier = Modifier.align(Alignment.TopStart)) {
            PlayerButton(onClick = onFullscreen, contentDescription = "Salir de pantalla completa", size = 42.dp, modifier = Modifier.padding(16.dp)) {
                PlayerIcon(Icons.AutoMirrored.Rounded.ArrowBack, "Salir de pantalla completa", 22.dp)
            }
        }
        AnimatedVisibility(visible, enter = fadeIn(tween(220)), exit = fadeOut(tween(220)), modifier = Modifier.align(Alignment.BottomCenter)) {
            Box(Modifier.fillMaxWidth().height(170.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))))
        }

        AnimatedVisibility(
            visible,
            enter = fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.92f),
            exit = fadeOut(tween(180)) + scaleOut(tween(180), targetScale = 0.96f),
            modifier = Modifier.align(Alignment.Center),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(26.dp), verticalAlignment = Alignment.CenterVertically) {
                PlayerButton(onClick = { onSeekBy(-10_000) }, contentDescription = "Retroceder 10 segundos", size = 46.dp) {
                    PlayerIcon(Icons.Rounded.Replay10, "Retroceder 10 segundos", 24.dp)
                }
                PlayerButton(onClick = onPlayPause, contentDescription = if (playing) "Pausar" else "Reproducir", size = 62.dp, accent = true) {
                    if (buffering) CircularProgressIndicator(Modifier.size(30.dp), color = Color.White, strokeWidth = 2.5.dp)
                    else Crossfade(playing, animationSpec = tween(160), label = "playpause") { isPlaying ->
                        PlayerIcon(if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (isPlaying) "Pausar" else "Reproducir", 32.dp)
                    }
                }
                PlayerButton(onClick = { onSeekBy(10_000) }, contentDescription = "Avanzar 10 segundos", size = 46.dp) {
                    PlayerIcon(Icons.Rounded.Forward10, "Avanzar 10 segundos", 24.dp)
                }
            }
        }

        AnimatedVisibility(
            visible,
            enter = fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 3 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { it / 3 },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 6.dp)) {
                SleekSeekBar(
                    value = position.toFloat(), max = duration.toFloat().coerceAtLeast(1f),
                    onStart = onScrubStart, onChange = onScrub, onFinished = onScrubEnd,
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(formatDuration(position), color = Color.White, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"))
                    Text("  /  " + formatDuration(duration), color = Color(0x99FFFFFF), style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"))
                    Spacer(Modifier.weight(1f))
                    PlayerButton(onClick = onToggleMute, contentDescription = "Silenciar o activar sonido", size = 38.dp, ghost = true) {
                        PlayerIcon(
                            when {
                                volume <= 0.01f -> Icons.Rounded.VolumeOff
                                volume < 0.5f -> Icons.Rounded.VolumeDown
                                else -> Icons.Rounded.VolumeUp
                            },
                            "Volumen", 21.dp,
                        )
                    }
                    SleekSeekBar(
                        value = volume, max = 1f, modifier = Modifier.width(78.dp),
                        onStart = {}, onChange = onVolume, onFinished = {}, description = "Volumen",
                    )
                    Spacer(Modifier.width(8.dp))
                    PlayerButton(onClick = onFullscreen, contentDescription = "Pantalla completa", size = 38.dp, ghost = true) {
                        PlayerIcon(if (fullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, if (fullscreen) "Salir de pantalla completa" else "Pantalla completa", 23.dp)
                    }
                }
            }
        }
    }
}

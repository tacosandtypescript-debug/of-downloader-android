@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.tacosandtypescript.ofdownloader.ui.screens

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.tacosandtypescript.ofdownloader.storage.MediaVault
import com.tacosandtypescript.ofdownloader.storage.VaultDataSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.tacosandtypescript.ofdownloader.ui.formatDuration
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.abs

/** Recuerda por archivo hasta dónde se vio cada vídeo. Solo guarda posiciones, nunca rutas en claro. */
class PlaybackPositions(context: Context) {
    private val prefs = context.getSharedPreferences("of_playback", Context.MODE_PRIVATE)

    private fun key(path: String): String = Integer.toHexString(path.hashCode()) + "_" + path.length

    fun get(path: String): Long = prefs.getLong(key(path), 0L)

    fun put(path: String, positionMs: Long, durationMs: Long) {
        // Si está al final (o casi al principio) no tiene sentido reanudar.
        if (durationMs > 0 && positionMs >= durationMs - 3_000) prefs.edit().remove(key(path)).apply()
        else if (positionMs < 2_000) prefs.edit().remove(key(path)).apply()
        else prefs.edit().putLong(key(path), positionMs).apply()
    }
}

/**
 * Reproductor integrado (Media3 ExoPlayer) para archivos locales sin conexión.
 * Controles propios, gestos y recuerdo de posición. No necesita red ni la sesión de OnlyFans.
 */
@Composable
fun GalleryVideoPlayer(
    path: String,
    active: Boolean,
    onFullscreenChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onControlsChange: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val positions = remember { PlaybackPositions(context.applicationContext) }
    val audio = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    var error by remember(path) { mutableStateOf<String?>(null) }
    var playing by remember(path) { mutableStateOf(false) }
    var buffering by remember(path) { mutableStateOf(true) }
    var position by remember(path) { mutableLongStateOf(0L) }
    var duration by remember(path) { mutableLongStateOf(0L) }
    var controls by remember(path) { mutableStateOf(true) }
    var fullscreen by remember { mutableStateOf(false) }
    var everFullscreen by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var scrub by remember { mutableFloatStateOf(0f) }
    var volume by remember { mutableFloatStateOf(audio.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)) }
    var brightness by remember { mutableFloatStateOf(0.5f) }
    var lastVolume by remember { mutableFloatStateOf(0.5f) }
    var hud by remember { mutableStateOf<String?>(null) }
    var hudTick by remember { mutableLongStateOf(0L) }
    var resumed by remember(path) { mutableStateOf<Long?>(null) }

    val player = remember(path) {
        // Si el decodificador por hardware no arranca (p. ej. está ocupado), se prueba con el siguiente disponible.
        val renderers = DefaultRenderersFactory(context).setEnableDecoderFallback(true)
        ExoPlayer.Builder(context, renderers).build().apply {
            // El vídeo está cifrado: se descifra en memoria al leer (no hay copia en claro en disco).
            val vault = requireNotNull(MediaVault.current)
            setMediaSource(
                ProgressiveMediaSource.Factory(VaultDataSource.Factory(vault)).createMediaSource(MediaItem.fromUri(Uri.fromFile(File(path)))),
            )
            prepare()
        }
    }
    fun showHud(text: String) { hud = text; hudTick = System.nanoTime() }
    fun seekBy(deltaMs: Long) {
        val target = (player.currentPosition + deltaMs).coerceIn(0L, player.duration.coerceAtLeast(0L))
        player.seekTo(target)
        position = target
        showHud(if (deltaMs > 0) "+${deltaMs / 1000} s" else "−${-deltaMs / 1000} s")
    }
    fun setVolume(fraction: Float) {
        volume = fraction.coerceIn(0f, 1f)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (volume * max).toInt(), 0)
    }
    fun setBrightness(fraction: Float) {
        brightness = fraction.coerceIn(0.05f, 1f)
        activity?.window?.let { window ->
            val params = window.attributes
            params.screenBrightness = brightness
            window.attributes = params
        }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_READY) duration = player.duration.coerceAtLeast(0L)
                if (state == Player.STATE_ENDED) controls = true
            }
            override fun onPlayerError(failure: PlaybackException) {
                error = when (failure.errorCode) {
                    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                    PlaybackException.ERROR_CODE_DECODING_FAILED,
                    PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                    -> "Este vídeo usa un formato o códec que el teléfono no puede reproducir."
                    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "No se encontró el archivo. Es posible que se haya movido o borrado."
                    PlaybackException.ERROR_CODE_IO_UNSPECIFIED -> "El archivo cifrado no supera la verificación de integridad o no se pudo abrir."
                    else -> "No se pudo reproducir este vídeo. El archivo podría estar dañado o incompleto."
                }
            }
        }
        player.addListener(listener)
        onDispose {
            positions.put(path, player.currentPosition, player.duration)
            player.removeListener(listener)
            player.release()
        }
    }

    // Reanuda donde se quedó la última vez.
    LaunchedEffect(player) {
        val saved = positions.get(path)
        if (saved > 0) {
            player.seekTo(saved)
            resumed = saved
            delay(2_500)
            resumed = null
        }
    }
    LaunchedEffect(active, error) { player.playWhenReady = active && error == null }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        positions.put(path, player.currentPosition, player.duration)
        player.pause()
    }
    // Progreso y guardado periódico.
    LaunchedEffect(player, playing) {
        var ticks = 0
        while (true) {
            if (!dragging) position = player.currentPosition.coerceAtLeast(0L)
            if (player.duration > 0) duration = player.duration
            if (playing && ++ticks % 16 == 0) positions.put(path, player.currentPosition, player.duration)
            delay(250)
        }
    }
    // Los controles se ocultan solos mientras se reproduce.
    LaunchedEffect(controls, playing, dragging) {
        if (controls && playing && !dragging) {
            delay(3_500)
            controls = false
        }
    }
    LaunchedEffect(hudTick) {
        if (hud != null) { delay(900); hud = null }
    }
    // Pantalla completa: horizontal y sin barras.
    LaunchedEffect(fullscreen) {
        // Al salir se fuerza vertical: con la rotación bloqueada algunos teléfonos (MIUI) se quedaban en horizontal.
        if (fullscreen) everFullscreen = true
        activity?.requestedOrientation = when {
            fullscreen -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            everFullscreen -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        onFullscreenChange(fullscreen)
    }
    DisposableEffect(Unit) {
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            activity?.window?.let { window ->
                val params = window.attributes
                params.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = params
            }
            onFullscreenChange(false)
        }
    }
    LaunchedEffect(controls, error) { onControlsChange(controls || error != null) }
    BackHandler(enabled = fullscreen) { fullscreen = false }

    Box(
        modifier = modifier
            .background(Color.Black)
            .pointerInput(player, fullscreen) {
                detectTapGestures(
                    onTap = { controls = !controls },
                    onDoubleTap = { point ->
                        when {
                            point.x < size.width / 3f -> seekBy(-10_000)
                            point.x > size.width * 2f / 3f -> seekBy(10_000)
                            else -> { if (player.isPlaying) player.pause() else player.play(); controls = true }
                        }
                    },
                )
            }
            .pointerInput(player, fullscreen) {
                // Gesto propio: un arrastre horizontal (fuera de pantalla completa) NO se consume, así el visor
                // lo usa para pasar al archivo anterior/siguiente. Vertical = volumen/brillo.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var mode = 0 // 0 sin decidir, -2 horizontal para el visor, 1 volumen, 2 brillo, 3 búsqueda
                    var total = Offset.Zero
                    val slop = viewConfiguration.touchSlop
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        val delta = change.positionChange()
                        if (mode == 0) {
                            total += delta
                            if (total.getDistance() > slop) {
                                mode = when {
                                    abs(total.x) > abs(total.y) -> if (fullscreen) 3 else -2
                                    down.position.x > size.width / 2f -> 1
                                    else -> 2
                                }
                                if (mode == 3) { dragging = true; scrub = player.currentPosition.toFloat() }
                            }
                        }
                        when (mode) {
                            -2 -> break
                            1 -> { change.consume(); setVolume(volume - delta.y / size.height * 1.4f); showHud("Volumen ${(volume * 100).toInt()}%") }
                            2 -> { change.consume(); setBrightness(brightness - delta.y / size.height * 1.4f); showHud("Brillo ${(brightness * 100).toInt()}%") }
                            3 -> {
                                change.consume()
                                scrub = (scrub + delta.x / size.width * 90_000f).coerceIn(0f, duration.toFloat().coerceAtLeast(1f))
                                position = scrub.toLong()
                                showHud(formatDuration(scrub.toLong()))
                            }
                        }
                    }
                    if (mode == 3) { player.seekTo(scrub.toLong()); position = scrub.toLong() }
                    dragging = false
                }
            },
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { viewContext ->
                PlayerView(viewContext).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
            },
            update = { view ->
                view.player = player
                view.keepScreenOn = playing
            },
        )

        if (buffering && error == null && !controls) {
            CircularProgressIndicator(Modifier.align(Alignment.Center).size(40.dp), color = Color.White)
        }

        hud?.let {
            Text(
                it, color = Color.White, style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.align(Alignment.Center).clip(RoundedCornerShape(14.dp)).background(Color(0x99000000)).padding(horizontal = 18.dp, vertical = 10.dp),
            )
        }
        resumed?.let {
            Text(
                "Reanudado en ${formatDuration(it)}", color = Color.White, style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 72.dp).clip(RoundedCornerShape(50)).background(Color(0x99000000)).padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }

        error?.let { message ->
            Column(
                Modifier.align(Alignment.Center).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(44.dp))
                Text("No se puede reproducir", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Text(message, color = Color(0xFFCBD0DC), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            }
        }

        PlayerControlsOverlay(
            visible = controls && error == null,
            playing = playing,
            buffering = buffering,
            fullscreen = fullscreen,
            position = position,
            duration = duration,
            volume = volume,
            onPlayPause = {
                if (player.isPlaying) player.pause() else { if (player.playbackState == Player.STATE_ENDED) player.seekTo(0); player.play() }
                controls = true
            },
            onSeekBy = { seekBy(it); controls = true },
            onScrubStart = { dragging = true; controls = true; scrub = position.toFloat() },
            onScrub = { scrub = it; position = it.toLong() },
            onScrubEnd = { player.seekTo(scrub.toLong()); dragging = false },
            onVolume = { setVolume(it); controls = true },
            onToggleMute = {
                if (volume > 0.01f) { lastVolume = volume; setVolume(0f) } else setVolume(lastVolume.coerceAtLeast(0.3f))
                controls = true
            },
            onFullscreen = { fullscreen = !fullscreen; controls = true },
        )
    }
}

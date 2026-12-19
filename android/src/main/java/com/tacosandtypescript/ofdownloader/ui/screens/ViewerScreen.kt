package com.tacosandtypescript.ofdownloader.ui.screens

import androidx.compose.animation.AnimatedVisibility
import com.tacosandtypescript.ofdownloader.ui.AppAlertDialog
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.ui.graphics.Brush
import android.app.Activity
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.tacosandtypescript.ofdownloader.AppContainer
import com.tacosandtypescript.ofdownloader.data.MediaFileEntity
import com.tacosandtypescript.ofdownloader.gallery.GallerySort
import com.tacosandtypescript.ofdownloader.gallery.SortOrder
import com.tacosandtypescript.ofdownloader.ui.formatDate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File

/** Visor a pantalla completa: imágenes con zoom y vídeos con reproductor, con navegación entre archivos. */
@Composable
fun ViewerScreen(
    container: AppContainer,
    creatorId: Long,
    kind: String,
    sort: SortOrder,
    fileId: Long,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val activity = androidx.activity.compose.LocalActivity.current
    // Mientras Room no emite por primera vez la lista es null: no se debe confundir con «sin archivos».
    val mediaFlow = remember(creatorId) {
        container.gallery.observeCreatorMedia(creatorId).map<List<MediaFileEntity>, List<MediaFileEntity>?> { it }
    }
    val loadedAll by mediaFlow.collectAsState(initial = null)
    val loaded = loadedAll != null
    val all = loadedAll.orEmpty()
    val list = remember(all, kind, sort) {
        GallerySort.sortItems(all.filter { kind == "ALL" || it.kind == kind }, sort) { it.sortKeys() }
    }
    val startIndex = remember(fileId, loaded) { list.indexOfFirst { it.id == fileId }.coerceAtLeast(0) }
    val latestList by rememberUpdatedState(list)
    // El estado del pager nace cuando la lista ya está cargada, para abrir justo en el archivo pulsado.
    val pagerState = remember(loaded) { PagerState(currentPage = startIndex) { latestList.size } }
    var immersive by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var videoFullscreen by remember { mutableStateOf(false) }
    var videoControls by remember { mutableStateOf(true) }
    var imageControls by remember { mutableStateOf(true) }
    var shareItem by remember { mutableStateOf<MediaFileEntity?>(null) }

    LaunchedEffect(Unit) { container.access.touchGallery() }
    LaunchedEffect(Unit) {
        while (true) {
            delay(5_000)
            if (!container.access.isGalleryUnlocked()) {
                onBack()
                break
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose { setSystemBars(activity, hidden = false) }
    }
    LaunchedEffect(list.size, loaded) {
        if (loaded && list.isEmpty()) onBack()
    }

    val current = list.getOrNull(pagerState.currentPage)
    LaunchedEffect(pagerState.currentPage) { videoControls = true }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (loaded) HorizontalPager(
            state = pagerState, userScrollEnabled = !videoFullscreen, modifier = Modifier.fillMaxSize(),
            // Precarga solo el anterior y el siguiente; el resto no está en memoria.
            beyondViewportPageCount = 1, key = { list.getOrNull(it)?.id ?: it },
        ) { page ->
            val item = list.getOrNull(page)
            if (item != null) {
                if (item.kind == "VIDEO" && pagerState.currentPage != page) {
                    // Los vídeos vecinos solo muestran su miniatura cifrada: un único reproductor vivo a la vez.
                    VaultImage(path = item.filePath, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                } else if (item.kind == "VIDEO") {
                    GalleryVideoPlayer(
                        path = item.filePath,
                        active = pagerState.currentPage == page,
                        onFullscreenChange = { on ->
                            videoFullscreen = on
                            setSystemBars(activity, hidden = on)
                        },
                        modifier = Modifier.fillMaxSize(),
                        onControlsChange = { if (pagerState.currentPage == page) videoControls = it },
                    )
                } else {
                    ZoomableImage(path = item.filePath, active = pagerState.currentPage == page, onTap = { imageControls = !imageControls })
                }
            }
        }

        AnimatedVisibility(
            visible = !videoFullscreen && (if (current?.kind == "VIDEO") videoControls else imageControls),
            enter = fadeIn(tween(220)) + slideInVertically(tween(220)) { -it / 3 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { -it / 3 },
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent)))
                    .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PlayerButton(onClick = onBack, contentDescription = "Volver", size = 38.dp) {
                    PlayerIcon(Icons.AutoMirrored.Rounded.ArrowBack, "Volver", 20.dp)
                }
                Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(
                        text = current?.let { formatDate(it.publishedAt) } ?: "",
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                    )
                    Text(
                        text = if (list.isEmpty()) "" else "${pagerState.currentPage + 1} de ${list.size}",
                        color = Color(0xB3FFFFFF),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
                if (current?.kind != "VIDEO") {
                    PlayerButton(onClick = {
                        immersive = !immersive
                        setSystemBars(activity, hidden = immersive)
                    }, contentDescription = "Pantalla completa", size = 38.dp) {
                        PlayerIcon(if (immersive) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, "Pantalla completa", 22.dp)
                    }
                }
                val fav = current?.favorite == true
                PlayerButton(onClick = {
                    val target = current
                    if (target != null) scope.launch { container.gallery.setFavorite(listOf(target.id), !target.favorite) }
                }, contentDescription = "Favorito", size = 38.dp) {
                    Icon(
                        if (fav) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                        contentDescription = "Favorito", tint = if (fav) Color(0xFFF87171) else Color.White, modifier = Modifier.size(22.dp),
                    )
                }
                PlayerButton(onClick = { current?.let { shareItem = it } }, contentDescription = "Compartir", size = 38.dp) {
                    Icon(Icons.Default.Share, contentDescription = "Compartir", tint = Color.White, modifier = Modifier.size(20.dp))
                }
                PlayerButton(onClick = { confirmDelete = true }, contentDescription = "Eliminar", size = 38.dp) {
                    PlayerIcon(Icons.Rounded.DeleteOutline, "Eliminar", 20.dp)
                }
            }
        }
    }

    shareItem?.let { ShareItemFlow(container, it, onFinished = { shareItem = null }) }

    if (confirmDelete) {
        AppAlertDialog(
        tone = com.tacosandtypescript.ofdownloader.ui.DialogTone.DANGER,
            onDismissRequest = { confirmDelete = false },
            title = { Text("Eliminar archivo") },
            text = { Text("Se borrará del dispositivo. No se puede deshacer.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    val target = current
                    if (target != null) scope.launch { container.gallery.deleteFile(target) }
                }) {
                    Text("Eliminar", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") }
            },
        )
    }
}

@Composable
private fun ZoomableImage(path: String, active: Boolean, onTap: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(active) { if (!active) { scale = 1f; offset = Offset.Zero } }
    VaultImage(
        path = path,
        full = true,
        contentScale = ContentScale.Fit,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { onTap() },
                    onDoubleTap = { if (scale > 1f) { scale = 1f; offset = Offset.Zero } else scale = 2.5f },
                )
            }
            .pointerInput(Unit) {
                // Solo se consume con zoom o dos dedos: con la imagen a tamaño normal el arrastre
                // horizontal le llega al pager y cambia de archivo.
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.size > 1 || scale > 1f) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            scale = (scale * zoom).coerceIn(1f, 5f)
                            offset = if (scale > 1f) offset + pan else Offset.Zero
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
    )
}

private fun setSystemBars(activity: Activity?, hidden: Boolean) {
    val window = activity?.window ?: return
    val controller = WindowInsetsControllerCompat(window, window.decorView)
    if (hidden) {
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    } else {
        controller.show(WindowInsetsCompat.Type.systemBars())
    }
}

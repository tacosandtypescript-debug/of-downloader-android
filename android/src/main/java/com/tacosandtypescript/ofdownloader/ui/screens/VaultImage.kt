package com.tacosandtypescript.ofdownloader.ui.screens

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.tacosandtypescript.ofdownloader.storage.MediaVault

/**
 * Muestra un medio del almacén cifrado. Se descifra solo en memoria (sin archivos en claro, sin caché
 * de disco de Coil). [full] = imagen a resolución de pantalla; si no, miniatura cifrada.
 */
@Composable
internal fun VaultImage(path: String, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop, full: Boolean = false) {
    // Si ya está en la caché de memoria se dibuja en el primer cuadro, sin parpadeo ni hilo intermedio.
    val warm = remember(path, full) { MediaVault.current?.let { v -> (if (full) v.peekImage(path) else null) ?: v.peekThumbnail(path) }?.asImageBitmap() }
    val bitmap by produceState<ImageBitmap?>(initialValue = warm, key1 = path, key2 = full) {
        val vault = MediaVault.current ?: return@produceState
        if (!full && value != null) return@produceState
        if (full && vault.peekImage(path) != null) { value = vault.peekImage(path)!!.asImageBitmap(); return@produceState }
        if (full) {
            // Marcador inmediato: la miniatura cifrada (ya en caché casi siempre) evita páginas negras mientras se decodifica.
            vault.thumbnail(path)?.let { value = it.asImageBitmap() }
            vault.image(path)?.let { value = it.asImageBitmap() }
        } else {
            value = vault.thumbnail(path)?.asImageBitmap()
        }
    }
    Box(modifier = modifier) {
        bitmap?.let { androidx.compose.runtime.SideEffect { com.tacosandtypescript.ofdownloader.ui.UiPerf.milestone("creator_gallery", "thumb_drawn") } }
        // Miniatura en frío: aparece con un fundido breve; si ya estaba en memoria se dibuja de inmediato.
        val fade = androidx.compose.runtime.remember(path, full) { androidx.compose.animation.core.Animatable(if (warm != null) 1f else 0f) }
        androidx.compose.runtime.LaunchedEffect(bitmap != null) { if (bitmap != null && fade.value < 1f) fade.animateTo(1f, androidx.compose.animation.core.tween(180)) }
        bitmap?.let { Image(bitmap = it, contentDescription = null, contentScale = contentScale, modifier = Modifier.fillMaxSize().graphicsLayer { alpha = fade.value }) }
    }
}

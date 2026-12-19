package com.tacosandtypescript.ofdownloader.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import com.tacosandtypescript.ofdownloader.ui.AppAlertDialog
import androidx.compose.foundation.background
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Size
import com.tacosandtypescript.ofdownloader.AppContainer
import com.tacosandtypescript.ofdownloader.cache.CreatorCache
import com.tacosandtypescript.ofdownloader.cache.MediaState
import com.tacosandtypescript.ofdownloader.cache.MediaStates
import com.tacosandtypescript.ofdownloader.data.CachedCreatorEntity
import com.tacosandtypescript.ofdownloader.data.CachedMediaEntity
import com.tacosandtypescript.ofdownloader.data.DownloadJobEntity
import com.tacosandtypescript.ofdownloader.data.JobStatus
import com.tacosandtypescript.ofdownloader.engine.CreatorTarget
import com.tacosandtypescript.ofdownloader.engine.OfApiClient
import com.tacosandtypescript.ofdownloader.settings.MediaFilter
import com.tacosandtypescript.ofdownloader.ui.formatDate
import com.tacosandtypescript.ofdownloader.ui.formatDuration
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private enum class StateFilter(val label: String) {
    ALL("Todo"),
    DOWNLOADED("Descargado"),
    NEW("Nuevo"),
    PENDING("Pendiente"),
    FAILED("Fallidas"),
}

private val NEW_BLUE = Color(0xFF3B82F6)
private val OK_GREEN = Color(0xFF4ADE80)

private enum class BulkChoice(val label: String) {
    IMAGES("Todas las imágenes"),
    VIDEOS("Todos los vídeos"),
    BOTH("Imágenes y vídeos"),
}

/**
 * Perfil de un creador: cabecera, mosaico de imágenes y mosaico de vídeos.
 * Muestra primero lo guardado en caché y actualiza en segundo plano; deslizar hacia abajo fuerza la actualización.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun CreatorScreen(container: AppContainer, username: String, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val credentials = remember { container.session.load() }

    val creator by remember(username) { container.cache.observeCreator(username) }.collectAsState(initial = null)
    val creatorId = creator?.id
    val media by remember(creatorId) {
        if (creatorId == null) flowOf(emptyList()) else container.cache.observeMedia(creatorId)
    }.collectAsState(initial = emptyList())
    val downloaded by remember(creatorId) {
        if (creatorId == null) flowOf(emptySet())
        else container.database.media().observeByCreator(creatorId).map { files -> files.map { it.mediaId }.toSet() }
    }.collectAsState(initial = emptySet())
    val jobs by container.downloads.observeJobs().collectAsState(initial = emptyList())
    val creatorJobs = remember(jobs, creatorId) {
        jobs.filter { it.creatorId == creatorId && it.status != JobStatus.CANCELLED && it.status != JobStatus.DONE }
    }
    val downloading = creatorJobs.any { it.status == JobStatus.RUNNING || it.status == JobStatus.QUEUED }

    var refreshing by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0) }
    var notice by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var detail by remember { mutableStateOf<CachedMediaEntity?>(null) }
    var bulkOpen by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<String?>(null) }

    fun refresh(force: Boolean, loadOlder: Boolean = false) {
        val current = credentials
        if (current == null) {
            notice = "No hay sesión de OnlyFans. Conecta tu cuenta."
            return
        }
        scope.launch {
            refreshing = true
            progress = 0
            val result = container.cache.refresh(
                client = OfApiClient(current, container.rules),
                username = username,
                force = force,
                loadOlder = loadOlder,
                onProgress = { progress = it },
            )
            notice = (result as? CreatorCache.Result.Offline)?.let {
                "No se pudo actualizar: ${it.message} Se muestra lo guardado."
            }
            refreshing = false
        }
    }

    LaunchedEffect(username) { refresh(force = false) }

    val activeJobs = remember(creatorJobs) {
        creatorJobs.filter { it.status == JobStatus.QUEUED || it.status == JobStatus.RUNNING || it.status == JobStatus.PAUSED }
    }
    val pending = remember(activeJobs, media, downloaded) { MediaStates.pendingIds(activeJobs, media, downloaded) }
    val states = remember(media, downloaded, pending) { media.associate { it.mediaId to MediaStates.stateOf(it, downloaded, pending) } }
    fun stateOf(item: CachedMediaEntity): MediaState = states[item.mediaId] ?: MediaState.NONE

    var tab by remember { mutableIntStateOf(0) }
    var filter by remember { mutableStateOf(StateFilter.ALL) }
    val kind = if (tab == 0) "IMAGE" else "VIDEO"
    val images = remember(media) { media.filter { it.kind == "IMAGE" && it.available } }
    val videos = remember(media) { media.filter { it.kind == "VIDEO" && it.available } }
    val blocked = media.count { !it.available }
    val tabItems = if (tab == 0) images else videos
    fun matches(item: CachedMediaEntity, f: StateFilter): Boolean = when (f) {
        StateFilter.ALL -> true
        StateFilter.DOWNLOADED -> stateOf(item) == MediaState.DOWNLOADED
        StateFilter.NEW -> stateOf(item) == MediaState.NEW
        StateFilter.PENDING -> stateOf(item) == MediaState.PENDING
        StateFilter.FAILED -> stateOf(item) == MediaState.FAILED
    }
    val visible = remember(tabItems, filter, states) { tabItems.filter { matches(it, filter) } }
    val newItems = remember(media, states) { media.filter { states[it.mediaId] == MediaState.NEW } }

    fun target(): CreatorTarget? = creator?.let {
        CreatorTarget(id = it.id, username = it.username, name = it.name, estimatedItems = media.size)
    }

    fun startDownload(items: List<CachedMediaEntity>) {
        val current = target() ?: return
        val selection = items.groupBy({ it.postId }, { it.mediaId }).mapValues { it.value.toSet() }
        if (selection.isEmpty()) return
        scope.launch {
            container.downloads.startSelection(current, selection, container.settings.mediaFilter)
            info = "${items.size} archivos en cola. Sigue el progreso aquí o en Descargas."
            selected = emptySet()
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            CreatorHeader(creator = creator, username = username, mediaCount = media.size, onBack = onBack)
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("IMÁGENES (${images.size})", fontWeight = FontWeight.SemiBold) })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("VÍDEOS (${videos.size})", fontWeight = FontWeight.SemiBold) })
            }
            PullToRefreshBox(isRefreshing = refreshing, onRefresh = { refresh(force = true) }, modifier = Modifier.weight(1f).fillMaxWidth()) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 104.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 10.dp, bottom = if (selected.isEmpty()) 16.dp else 96.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { startDownload(newItems) },
                                enabled = newItems.isNotEmpty(),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text(
                                    if (newItems.isNotEmpty()) "  DESCARGAR SOLO CONTENIDO NUEVO (${newItems.size})"
                                    else "  SIN CONTENIDO NUEVO",
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = { bulkOpen = true },
                                    enabled = creator != null && media.any { it.available },
                                    modifier = Modifier.weight(1f),
                                ) { Text("Descargar todo") }
                                OutlinedButton(onClick = { refresh(force = true) }, enabled = !refreshing, modifier = Modifier.weight(1f)) {
                                    Text("Actualizar")
                                }
                            }
                            if (refreshing) {
                                Text(
                                    text = if (progress > 0) "Actualizando… $progress publicaciones revisadas" else "Actualizando…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            notice?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                            info?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary) }
                        }
                    }
                    items(creatorJobs, key = { "job-${it.id}" }, span = { GridItemSpan(maxLineSpan) }) { job ->
                        JobCard(
                            job = job,
                            onPause = { scope.launch { container.downloads.pause(job.id) } },
                            onResume = { scope.launch { container.downloads.resume(job.id) } },
                            onCancel = { scope.launch { container.downloads.cancel(job.id) } },
                            onRetry = { scope.launch { container.downloads.retry(job) } },
                        )
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            ) {
                                StateFilter.entries.forEach { option ->
                                    val count = tabItems.count { matches(it, option) }
                                    FilterChip(
                                        selected = filter == option,
                                        onClick = { filter = option },
                                        label = { Text("${option.label} ($count)") },
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    text = if (selected.isEmpty()) "Toca para ver el detalle. Mantén pulsado para elegir varios."
                                    else "${selected.size} elegidos",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                val ids = visible.map { it.mediaId }.toSet()
                                val allSelected = ids.isNotEmpty() && selected.containsAll(ids)
                                TextButton(
                                    enabled = ids.isNotEmpty(),
                                    onClick = { selected = if (allSelected) selected - ids else selected + ids },
                                ) { Text(if (allSelected) "Quitar selección" else "Seleccionar todo (${ids.size})") }
                            }
                        }
                    }

                    if (visible.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                text = when {
                                    refreshing && media.isEmpty() -> "Cargando publicaciones…"
                                    media.isEmpty() -> "Todavía no hay contenido guardado de este creador."
                                    filter != StateFilter.ALL -> "No hay ${if (tab == 0) "imágenes" else "vídeos"} con este filtro."
                                    else -> "No hay ${if (tab == 0) "imágenes" else "vídeos"} disponibles."
                                },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(vertical = 24.dp),
                            )
                        }
                    }
                    items(visible, key = { "$kind-${it.mediaId}" }) { item ->
                        MediaTile(
                            item = item,
                            state = stateOf(item),
                            selected = item.mediaId in selected,
                            onClick = { if (selected.isNotEmpty()) selected = toggle(selected, item.mediaId) else detail = item },
                            onLongClick = { selected = toggle(selected, item.mediaId) },
                        )
                    }
                    if (creator != null && creator?.oldestPostMs != -1L) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 10.dp)) {
                                creator?.oldestPostMs?.takeIf { it > 0 }?.let {
                                    Text("Cargado hasta el ${formatDate(it)}.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                OutlinedButton(onClick = { refresh(force = true, loadOlder = true) }, enabled = !refreshing, modifier = Modifier.fillMaxWidth()) {
                                    Text("Cargar publicaciones más antiguas")
                                }
                            }
                        }
                    }
                    if (blocked > 0) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                text = "$blocked archivos no están disponibles para tu cuenta (de pago o bloqueados) y no se muestran.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                }
            }
        }

        if (selected.isNotEmpty()) {
            Surface(
                tonalElevation = 6.dp,
                shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Text("${selected.size} elegidos", modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = { selected = emptySet() }) { Text("Cancelar") }
                    Button(onClick = { startDownload(media.filter { it.mediaId in selected && it.available && it.mediaId !in downloaded }) }) {
                        Text("Descargar")
                    }
                }
            }
        }
    }

    detail?.let { item ->
        DetailDialog(
            item = item,
            state = stateOf(item),
            onDownload = { startDownload(listOf(item)); detail = null },
            onDismiss = { detail = null },
        )
    }

    if (bulkOpen) {
        BulkDialog(
            images = images,
            videos = videos,
            downloaded = downloaded,
            stillLoading = refreshing,
            partial = creator?.oldestPostMs != -1L,
            onDismiss = { bulkOpen = false },
            onConfirm = { items -> bulkOpen = false; startDownload(items) },
            onConfirmWholeProfile = { filter ->
                bulkOpen = false
                val current = target()
                if (current != null) scope.launch {
                    container.downloads.startCreator(current, filter)
                    info = "Descarga de todo el perfil en cola. Recorre todas las publicaciones."
                }
            },
        )
    }
}

private fun toggle(set: Set<Long>, id: Long): Set<Long> = if (id in set) set - id else set + id

@Composable
private fun CreatorHeader(creator: CachedCreatorEntity?, username: String, mediaCount: Int, onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = onBack) { Text("‹") }
            Box(Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
                if (!creator?.avatarUrl.isNullOrEmpty()) Thumb(creator?.avatarUrl, Modifier.fillMaxSize(), size = 160)
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(creator?.name ?: "@$username", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("@${creator?.username ?: username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                if (creator != null) {
                    val counts = buildList {
                        if (creator.postsCount > 0) add("${creator.postsCount} publicaciones")
                        add("$mediaCount en caché")
                    }
                    Text(counts.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (!creator?.about.isNullOrBlank()) {
            Text(
                creator?.about.orEmpty(), maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 12.dp, top = 4.dp),
            )
        }
    }
}

@Composable
private fun Thumb(url: String?, modifier: Modifier, size: Int = 320) {
    val context = LocalPlatformContext.current
    val request = remember(url) {
        ImageRequest.Builder(context).data(url).size(Size(size, size)).crossfade(true).build()
    }
    AsyncImage(model = request, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaTile(
    item: CachedMediaEntity,
    state: MediaState,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
    ) {
        if (item.thumbUrl != null) Thumb(item.thumbUrl, Modifier.fillMaxSize())
        if (item.kind == "VIDEO") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.align(Alignment.BottomStart).padding(4.dp)
                    .background(Color(0xB3000000), RoundedCornerShape(6.dp)).padding(horizontal = 4.dp, vertical = 2.dp),
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = "Vídeo", tint = Color.White, modifier = Modifier.size(14.dp))
                if (item.durationMs > 0) Text(formatDuration(item.durationMs), style = MaterialTheme.typography.labelSmall, color = Color.White)
            }
        }
        val badge = Modifier.align(Alignment.TopEnd).padding(4.dp).size(20.dp).background(Color(0x99000000), CircleShape)
        when (state) {
            MediaState.DOWNLOADED -> Icon(Icons.Default.CheckCircle, contentDescription = "Descargado", tint = OK_GREEN, modifier = badge)
            MediaState.PENDING -> Icon(Icons.Default.Schedule, contentDescription = "Pendiente", tint = Color.White, modifier = badge.padding(2.dp))
            MediaState.FAILED -> Icon(Icons.Default.Error, contentDescription = "Error de descarga", tint = Color(0xFFF87171), modifier = badge)
            MediaState.NEW -> Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.align(Alignment.TopStart).padding(4.dp)
                    .background(Color(0xB3000000), RoundedCornerShape(6.dp)).padding(horizontal = 5.dp, vertical = 2.dp),
            ) {
                Box(Modifier.size(8.dp).background(NEW_BLUE, CircleShape))
                Text(" NUEVO", style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold)
            }
            MediaState.NONE -> Unit
        }
        if (selected) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)))
        }
    }
}

@Composable
private fun DetailDialog(item: CachedMediaEntity, state: MediaState, onDownload: () -> Unit, onDismiss: () -> Unit) {
    val downloaded = state == MediaState.DOWNLOADED
    AppAlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            if (!downloaded && state != MediaState.PENDING) TextButton(onClick = onDownload) { Text(if (state == MediaState.FAILED) "Reintentar" else "Descargar") } else TextButton(onClick = onDismiss) { Text("Cerrar") }
        },
        dismissButton = { if (!downloaded && state != MediaState.PENDING) TextButton(onClick = onDismiss) { Text("Cerrar") } },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (item.thumbUrl != null) {
                    val context = LocalPlatformContext.current
                    val request = remember(item.thumbUrl) { ImageRequest.Builder(context).data(item.thumbUrl).crossfade(true).build() }
                    AsyncImage(
                        model = request, contentDescription = null, contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)),
                    )
                }
                Text(if (item.kind == "VIDEO") "Vídeo" else "Imagen", fontWeight = FontWeight.SemiBold)
                if (item.publishedAt > 0) Text("Publicado el ${formatDate(item.publishedAt)}", style = MaterialTheme.typography.bodySmall)
                if (item.durationMs > 0) Text("Duración ${formatDuration(item.durationMs)}", style = MaterialTheme.typography.bodySmall)
                if (item.postText.isNotBlank()) Text(item.postText, maxLines = 4, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                Text(
                    when (state) {
                        MediaState.DOWNLOADED -> "Descargado: ya está en tu galería privada."
                        MediaState.NEW -> "Nuevo: aún no descargado."
                        MediaState.PENDING -> "Pendiente: en la cola de descargas."
                        MediaState.FAILED -> "La última descarga falló. Puedes volver a intentarlo."
                        MediaState.NONE -> "Aún no descargado."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (downloaded) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (item.kind == "VIDEO") {
                    Text("Los vídeos se reproducen en la galería tras descargarlos.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
    )
}

@Composable
private fun BulkDialog(
    images: List<CachedMediaEntity>,
    videos: List<CachedMediaEntity>,
    downloaded: Set<Long>,
    stillLoading: Boolean,
    partial: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (List<CachedMediaEntity>) -> Unit,
    onConfirmWholeProfile: (MediaFilter) -> Unit,
) {
    var choice by remember { mutableStateOf(BulkChoice.BOTH) }
    var wholeProfile by remember { mutableStateOf(false) }
    var onlyNew by remember { mutableStateOf(true) }
    val pool = when (choice) {
        BulkChoice.IMAGES -> images
        BulkChoice.VIDEOS -> videos
        BulkChoice.BOTH -> images + videos
    }
    val toDownload = if (onlyNew) pool.filter { it.mediaId !in downloaded } else pool
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Descargar todo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                BulkChoice.entries.forEach { option ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        RadioButton(selected = choice == option, onClick = { choice = option })
                        Text(option.label)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    Text("Solo contenido nuevo (no descargado)", modifier = Modifier.weight(1f))
                    Switch(checked = onlyNew, onCheckedChange = { onlyNew = it })
                }
                if (partial) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Incluir publicaciones aún no cargadas (recorre todo el perfil)", modifier = Modifier.weight(1f))
                        Switch(checked = wholeProfile, onCheckedChange = { wholeProfile = it })
                    }
                }
                Text(
                    text = if (wholeProfile) {
                        "Se recorrerán todas las publicaciones del perfil y se omitirá lo ya descargado. " +
                            "El número de archivos no se conoce de antemano."
                    } else {
                        "Se descargarán ${toDownload.size} archivos. Tamaño estimado: no disponible " +
                            "(OnlyFans no lo informa antes de descargar)."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 8.dp),
                )
                if (stillLoading) {
                    Text("Aún se están cargando publicaciones; la cuenta puede crecer.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("Solo se descarga lo que tu cuenta puede ver. Puedes pausar o cancelar desde esta pantalla.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(
                enabled = wholeProfile || toDownload.isNotEmpty(),
                onClick = {
                    if (wholeProfile) {
                        onConfirmWholeProfile(when (choice) {
                            BulkChoice.IMAGES -> MediaFilter.IMAGES
                            BulkChoice.VIDEOS -> MediaFilter.VIDEOS
                            BulkChoice.BOTH -> MediaFilter.ALL
                        })
                    } else {
                        onConfirm(toDownload)
                    }
                },
            ) { Text(if (wholeProfile) "Descargar todo el perfil" else "Descargar ${toDownload.size}") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

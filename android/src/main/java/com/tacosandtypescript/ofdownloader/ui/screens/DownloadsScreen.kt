package com.tacosandtypescript.ofdownloader.ui.screens

import com.tacosandtypescript.ofdownloader.ui.appear
import com.tacosandtypescript.ofdownloader.ui.HeaderStyle
import com.tacosandtypescript.ofdownloader.ui.HeroHeader
import androidx.compose.foundation.ExperimentalFoundationApi
import com.tacosandtypescript.ofdownloader.ui.AppAlertDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.tacosandtypescript.ofdownloader.engine.MediaCandidate
import com.tacosandtypescript.ofdownloader.engine.MediaKind
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import com.tacosandtypescript.ofdownloader.ui.isWideLayout
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.tacosandtypescript.ofdownloader.AppContainer
import com.tacosandtypescript.ofdownloader.auth.SessionCredentials
import com.tacosandtypescript.ofdownloader.data.DownloadJobEntity
import com.tacosandtypescript.ofdownloader.data.JobStatus
import com.tacosandtypescript.ofdownloader.engine.CreatorTarget
import com.tacosandtypescript.ofdownloader.engine.MediaExtraction
import com.tacosandtypescript.ofdownloader.engine.MediaStatus
import com.tacosandtypescript.ofdownloader.engine.OfApiClient
import com.tacosandtypescript.ofdownloader.engine.PostCategory
import com.tacosandtypescript.ofdownloader.engine.Targets
import com.tacosandtypescript.ofdownloader.settings.MediaFilter
import com.tacosandtypescript.ofdownloader.ui.EmptyState
import com.tacosandtypescript.ofdownloader.ui.ProgressBar
import com.tacosandtypescript.ofdownloader.ui.SectionCard
import com.tacosandtypescript.ofdownloader.ui.SectionTitle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import com.tacosandtypescript.ofdownloader.ui.AppButton
import com.tacosandtypescript.ofdownloader.ui.AppOutlinedButton
import com.tacosandtypescript.ofdownloader.ui.EmptyStateView
import com.tacosandtypescript.ofdownloader.ui.ErrorCard
import com.tacosandtypescript.ofdownloader.ui.PremiumCard
import com.tacosandtypescript.ofdownloader.ui.ScreenHeader
import com.tacosandtypescript.ofdownloader.ui.StatCard
import com.tacosandtypescript.ofdownloader.ui.StatusPill
import com.tacosandtypescript.ofdownloader.ui.relativeTime
import com.tacosandtypescript.ofdownloader.ui.theme.Palette
import com.tacosandtypescript.ofdownloader.ui.formatBytes
import com.tacosandtypescript.ofdownloader.ui.formatDate
import com.tacosandtypescript.ofdownloader.ui.formatSpeed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Ficha de un creador obtenida de la API. */
data class CreatorCard(
    val target: CreatorTarget,
    val photos: Int,
    val videos: Int,
    val posts: Int,
)

/** Pantalla de descargas: búsqueda, suscripciones, publicaciones sueltas y cola de trabajos. */
@Composable
fun DownloadsScreen(
    container: AppContainer,
    onOpenCreator: (String) -> Unit,
    onConnect: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val jobsLoaded by container.downloads.jobsState.collectAsState()
    val jobs = jobsLoaded ?: emptyList()
    val session = remember { container.session.load() }
    var filter by remember { mutableStateOf(container.settings.mediaFilter) }
    var query by remember { mutableStateOf("") }
    var postInput by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf<CreatorCard?>(null) }
    var subscriptions by remember { mutableStateOf<List<CreatorTarget>?>(null) }
    var confirmAll by remember { mutableStateOf(false) }

    fun report(error: Exception) {
        message = if (error is CancellationException) null else error.message ?: "Ha ocurrido un error."
    }

    fun search() {
        val session = session ?: return
        val username = Targets.profileUsername(query)
        if (username == null) {
            message = "Escribe un usuario o un enlace de onlyfans.com válido."
            return
        }
        scope.launch {
            busy = true
            try {
                found = fetchCreator(container, session, username)
                message = null
            } catch (exception: Exception) {
                report(exception)
            } finally {
                busy = false
            }
        }
    }

    fun loadSubscriptions() {
        val session = session ?: return
        scope.launch {
            busy = true
            try {
                subscriptions = OfApiClient(session, container.rules).subscriptions()
                    .map { creatorTargetFrom(it) }
                message = null
            } catch (exception: Exception) {
                report(exception)
            } finally {
                busy = false
            }
        }
    }

    if (confirmAll) {
        val list = subscriptions.orEmpty()
        AppAlertDialog(
            onDismissRequest = { confirmAll = false },
            title = { Text("¿Descargar todo en máxima calidad?") },
            text = { Text("Se creará una descarga por cada uno de los ${list.size} creadores (${filter.label.lowercase()}). Los archivos ya guardados se omiten y puedes pausar, reanudar o cancelar cada una en esta pantalla.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmAll = false
                    scope.launch {
                        val n = container.downloads.startAll(list, filter)
                        message = "$n descargas en cola (las que ya estaban en curso no se duplican)."
                    }
                }) { Text("Descargar") }
            },
            dismissButton = { TextButton(onClick = { confirmAll = false }) { Text("Cancelar") } },
        )
    }

    fun downloadCreator(target: CreatorTarget) {
        scope.launch {
            container.downloads.startCreator(target, filter)
            message = "Descarga de ${target.username} en cola."
        }
    }

    fun downloadPost() {
        val session = session ?: return
        val postId = Targets.postId(postInput)
        if (postId == null) {
            message = "Escribe un ID o un enlace de publicación válido."
            return
        }
        scope.launch {
            busy = true
            try {
                val post = OfApiClient(session, container.rules).post(postId)
                val author = post.optJSONObject("author") ?: post.optJSONObject("user")
                    ?: throw IllegalStateException("No se pudo identificar al autor de la publicación.")
                val target = creatorTargetFrom(author)
                container.downloads.startPosts(target, listOf(postId), filter)
                postInput = ""
                message = "Publicación $postId en cola."
            } catch (exception: Exception) {
                report(exception)
            } finally {
                busy = false
            }
        }
    }

    var tab by remember { mutableIntStateOf(0) }
    var newOpen by remember { mutableStateOf(false) }
    val activeJobs = jobs.filter { it.status == JobStatus.RUNNING || it.status == JobStatus.QUEUED || it.status == JobStatus.PAUSED }
    val doneJobs = jobs.filter { it.status == JobStatus.DONE }
    val failedJobs = jobs.filter { it.status == JobStatus.FAILED || (it.status == JobStatus.DONE && false) }
    val shown = when (tab) { 0 -> activeJobs; 1 -> doneJobs; else -> failedJobs }
    val totalBytes = jobs.sumOf { it.bytesDone }
    val totalSaved = jobs.sumOf { it.doneItems }

    // Horizontal: resumen, nueva descarga y búsqueda a la izquierda; cola e historial a la derecha.
    // Vertical: una sola columna, igual que antes. El contenido es el mismo en ambos casos.
    val leadingItems: LazyListScope.() -> Unit = {
        item {
            val running = jobs.count { it.status == JobStatus.RUNNING }
            HeroHeader(
                "Descargas", "Cola, historial y nuevas descargas", Icons.Default.Download, HeaderStyle.BARS,
                status = if (running > 0) "$running en curso" else if (activeJobs.isNotEmpty()) "${activeJobs.size} en cola" else null, busy = running > 0,
            )
        }

        if (session == null) {
            item {
                PremiumCard {
                    EmptyStateView(
                        Icons.Default.Link, "Conecta tu cuenta",
                        "Necesitas una cuenta conectada para buscar creadores y descargar contenido.",
                        actionLabel = "Conectar cuenta", onAction = onConnect,
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                StatCard(Icons.Default.Download, "Activas", activeJobs.size.toString(), Palette.Info, Modifier.weight(1f))
                StatCard(Icons.Default.CheckCircle, "Guardados", totalSaved.toString(), Palette.Success, Modifier.weight(1f))
                StatCard(Icons.Default.Storage, "Descargado", formatBytes(totalBytes), Palette.Accent, Modifier.weight(1f))
            }
        }

        item {
            PremiumCard(onClick = { newOpen = !newOpen }) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Default.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f)) {
                        Text("Nueva descarga", style = MaterialTheme.typography.titleMedium)
                        Text("Buscar un creador, una publicación o tus suscripciones", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(if (newOpen) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = if (newOpen) "Contraer" else "Expandir")
                }
            }
        }

        item {
            AnimatedVisibility(visible = newOpen, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionCard {
                        SectionTitle("Tipo de contenido")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                            MediaFilter.entries.forEach { option ->
                                FilterChip(
                                    selected = filter == option,
                                    onClick = { filter = option; container.settings.mediaFilter = option },
                                    label = { Text(option.label) },
                                )
                            }
                        }
                    }
                    SectionCard {
                        SectionTitle("Buscar creador")
                        OutlinedTextField(
                            value = query, onValueChange = { query = it },
                            label = { Text("Usuario o enlace de onlyfans.com") }, singleLine = true,
                            shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth(),
                        )
                        AppButton("Buscar", { search() }, Modifier.fillMaxWidth(), icon = Icons.Default.Search, enabled = session != null && !busy && query.isNotBlank())
                        found?.let { card ->
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(card.target.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "@${card.target.username} · ${card.photos} fotos · ${card.videos} vídeos · ${card.posts} publicaciones",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AppOutlinedButton("Elegir", { onOpenCreator(card.target.username) }, Modifier.weight(1f))
                                    AppButton("Descargar todo", { downloadCreator(card.target) }, Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    SectionCard {
                        SectionTitle("Publicación concreta")
                        OutlinedTextField(
                            value = postInput, onValueChange = { postInput = it },
                            label = { Text("Enlace o ID de la publicación") }, singleLine = true,
                            shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth(),
                        )
                        AppButton("Descargar publicación", { downloadPost() }, Modifier.fillMaxWidth(), enabled = session != null && !busy && postInput.isNotBlank())
                    }
                    SectionCard {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Box(Modifier.weight(1f)) { SectionTitle("Suscripciones") }
                            AppOutlinedButton("Cargar", { loadSubscriptions() }, enabled = session != null && !busy)
                        }
                        when (val list = subscriptions) {
                            null -> Text("Carga tus suscripciones activas para elegir creador.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                            else -> if (list.isEmpty()) {
                                Text("No hay suscripciones activas.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                AppButton(
                                    "Descargar todos en máxima calidad (${list.size})",
                                    { confirmAll = true },
                                    Modifier.fillMaxWidth(), enabled = !busy,
                                )
                                Text(
                                    "Solo contenido disponible y autorizado para tu cuenta. Sin duplicados: lo ya guardado se omite.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                                )
                                list.forEach { target ->
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(target.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("@${target.username}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                                        }
                                        TextButton(onClick = { onOpenCreator(target.username) }) { Text("Elegir") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    val trailingItems: LazyListScope.() -> Unit = {
        message?.let { text ->
            item {
                val isError = text.contains("error", true) || text.contains("rechaz", true) || text.contains("válido", true) || text.contains("No se")
                if (isError) ErrorCard(text) else Text(text, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
            }
        }

        item {
            TabRow(selectedTabIndex = tab, containerColor = Color.Transparent) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("ACTIVAS (${activeJobs.size})", maxLines = 1) })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("LISTAS (${doneJobs.size})", maxLines = 1) })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("FALLIDAS (${failedJobs.size})", maxLines = 1) })
            }
        }
        if (shown.isEmpty()) {
            item {
                PremiumCard {
                    when (tab) {
                        0 -> EmptyStateView(Icons.Outlined.CloudDownload, "No hay descargas activas", "Cuando inicies una descarga aparecerá aquí con su progreso.")
                        1 -> EmptyStateView(Icons.Outlined.TaskAlt, "Sin descargas completadas", "Las descargas terminadas se guardan aquí como historial.")
                        else -> EmptyStateView(Icons.Outlined.TaskAlt, "Ninguna descarga fallida", "Si algo falla, podrás reintentarlo desde esta pestaña.")
                    }
                }
            }
        }
        items(shown, key = { it.id }) { job ->
 Box(Modifier.animateItem().appear(shown.indexOf(job).coerceAtLeast(0))) {
            JobCard(
                job = job,
                onPause = { scope.launch { container.downloads.pause(job.id) } },
                onResume = { scope.launch { container.downloads.resume(job.id) } },
                onCancel = { scope.launch { container.downloads.cancel(job.id) } },
                onRetry = { scope.launch { container.downloads.retry(job) } },
            )
        
 }
}
        if (jobs.any { it.status == JobStatus.DONE || it.status == JobStatus.FAILED || it.status == JobStatus.CANCELLED }) {
            item {
                TextButton(onClick = { scope.launch { container.downloads.clearFinished() } }) { Text("Quitar terminadas del historial") }
            }
        }
    }
    if (isWideLayout()) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            LazyColumn(
                Modifier.weight(0.42f).fillMaxHeight(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = leadingItems,
            )
            LazyColumn(
                Modifier.weight(0.58f).fillMaxHeight(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = trailingItems,
            )
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            leadingItems()
            trailingItems()
        }
    }
}

/** Tarjeta de una descarga con progreso, velocidad y controles. */
@Composable
fun JobCard(
    job: DownloadJobEntity,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onRetry: (() -> Unit)? = null,
) {
    val processed = job.doneItems + job.skippedItems + job.failedItems
    val fraction = if (job.totalItems > 0) processed.toFloat() / job.totalItems else null
    val running = job.status == JobStatus.RUNNING || job.status == JobStatus.QUEUED
    val color = statusColor(job.status)

    PremiumCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(color.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                    Icon(statusIcon(job.status), contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(job.creatorName.ifBlank { job.creatorUsername }, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("@${job.creatorUsername} · ${relativeTime(job.updatedAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (fraction != null && job.status != JobStatus.DONE) {
                    Text("${(fraction.coerceIn(0f, 1f) * 100).toInt()}%", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                } else {
                    StatusPill(statusLabel(job.status), color)
                }
            }
            if (job.status != JobStatus.DONE) ProgressBar(fraction)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                StatusPill("${job.doneItems} guardados", Palette.Success)
                if (job.skippedItems > 0) StatusPill("${job.skippedItems} omitidos", Palette.Warning)
                if (job.failedItems > 0) StatusPill("${job.failedItems} fallidos", Palette.Danger)
            }
            Text(
                "${formatBytes(job.bytesDone)}" + if (running) " · ${formatSpeed(job.bytesPerSecond)}" else "",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (job.message.isNotBlank()) {
                Text(job.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            val showRetry = onRetry != null && job.failedItems > 0 && !running && job.status != JobStatus.PAUSED
            val showResume = job.status == JobStatus.PAUSED || job.status == JobStatus.FAILED
            val showCancel = job.status != JobStatus.DONE && job.status != JobStatus.CANCELLED
            if (running || showRetry || showResume || showCancel) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    if (running) AppOutlinedButton("Pausar", onPause, Modifier.weight(1f), icon = Icons.Default.Pause)
                    else if (showResume) AppButton("Reanudar", onResume, Modifier.weight(1f), icon = Icons.Default.PlayArrow)
                    if (showRetry) AppButton("Reintentar", onRetry!!, Modifier.weight(1f))
                    if (showCancel) AppOutlinedButton("Cancelar", onCancel, Modifier.weight(1f))
                }
            }
        }
    }
}

/** Consulta la ficha de un creador por usuario. */
private suspend fun fetchCreator(container: AppContainer, session: SessionCredentials, username: String): CreatorCard {
    val json = OfApiClient(session, container.rules).profile(username)
    val target = creatorTargetFrom(json)
    require(target.id > 0) { "OnlyFans no devolvió ese perfil." }
    return CreatorCard(
        target = target,
        photos = json.optInt("photosCount", 0),
        videos = json.optInt("videosCount", 0),
        posts = json.optInt("postsCount", 0),
    )
}

/** Convierte un objeto de la API en un creador descargable. */
internal fun creatorTargetFrom(json: JSONObject): CreatorTarget {
    val username = json.optString("username")
    val media = json.optInt("mediasCount", 0).takeIf { it > 0 }
        ?: (json.optInt("photosCount", 0) + json.optInt("videosCount", 0))
    return CreatorTarget(
        id = json.optLong("id"),
        username = username,
        name = json.optString("name").ifBlank { username },
        estimatedItems = media,
    )
}

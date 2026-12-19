package com.tacosandtypescript.ofdownloader.ui.screens

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import com.tacosandtypescript.ofdownloader.ui.appear
import com.tacosandtypescript.ofdownloader.ui.HeaderStyle
import com.tacosandtypescript.ofdownloader.ui.AmbientBackdrop
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import com.tacosandtypescript.ofdownloader.ui.TwoPane
import com.tacosandtypescript.ofdownloader.ui.isWideLayout
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.tacosandtypescript.ofdownloader.AppContainer
import com.tacosandtypescript.ofdownloader.data.DownloadJobEntity
import com.tacosandtypescript.ofdownloader.data.JobStatus
import com.tacosandtypescript.ofdownloader.engine.ApiException
import com.tacosandtypescript.ofdownloader.engine.OfApiClient
import com.tacosandtypescript.ofdownloader.ui.AppButton
import com.tacosandtypescript.ofdownloader.ui.EmptyStateView
import com.tacosandtypescript.ofdownloader.ui.ErrorCard
import com.tacosandtypescript.ofdownloader.ui.PremiumCard
import com.tacosandtypescript.ofdownloader.ui.ProgressBar
import com.tacosandtypescript.ofdownloader.ui.Skeleton
import com.tacosandtypescript.ofdownloader.ui.StatCard
import com.tacosandtypescript.ofdownloader.ui.StatusPill
import com.tacosandtypescript.ofdownloader.ui.formatBytes
import com.tacosandtypescript.ofdownloader.ui.relativeTime
import com.tacosandtypescript.ofdownloader.ui.theme.Palette
import org.json.JSONObject

/** Inicio: estado de la cuenta, estadísticas reales, descargas activas, accesos rápidos y actividad reciente. */
@Composable
fun HomeScreen(
    container: AppContainer,
    onConnect: () -> Unit,
    onDownloads: () -> Unit,
    onGallery: () -> Unit,
    onSubscriptions: () -> Unit,
) {
    val jobsLoaded by container.downloads.jobsState.collectAsState()
    val jobs = jobsLoaded ?: emptyList()
    val creatorsLoaded by container.gallery.creatorsState().collectAsState()
    val creators = creatorsLoaded ?: emptyList()
    val sessionInfo by container.session.info.collectAsState()
    val credentials = remember(sessionInfo.status != com.tacosandtypescript.ofdownloader.auth.SessionStatus.NONE) { container.session.load() }
    val connected = credentials != null
    val ui = container.uiCache
    val cachedProfile = ui.profile(credentials?.authId)
    var profile by remember { mutableStateOf<Result<JSONObject>?>(cachedProfile?.let { Result.success(it.value) }) }
    LaunchedEffect(credentials) {
        if (credentials == null) { profile = null; return@LaunchedEffect }
        // La cuenta se verifica una vez cada 5 min; al volver a Inicio se reutiliza el resultado.
        if (ui.isFresh(ui.profile(credentials.authId), com.tacosandtypescript.ofdownloader.ui.UiCache.PROFILE_TTL_MS)) {
            profile = Result.success(ui.profile(credentials.authId)!!.value); return@LaunchedEffect
        }
        when (val result = container.session.verify()) {
            is com.tacosandtypescript.ofdownloader.auth.VerifyResult.Valid -> {
                ui.putProfile(credentials.authId, result.profile); profile = Result.success(result.profile)
            }
            is com.tacosandtypescript.ofdownloader.auth.VerifyResult.Failed -> profile = Result.failure(Exception(result.info.message))
        }
    }
    var storageBytes by remember { mutableLongStateOf(maxOf(ui.storageBytes, 0L)) }
    var freeBytes by remember { mutableLongStateOf(maxOf(ui.freeBytes, 0L)) }
    LaunchedEffect(jobs.size, creators.size) {
        storageBytes = container.gallery.storageUsedBytes().also { ui.storageBytes = it }
        freeBytes = container.gallery.freeBytes().also { ui.freeBytes = it }
    }

    val active = jobs.filter { it.status == JobStatus.RUNNING || it.status == JobStatus.QUEUED || it.status == JobStatus.PAUSED }
    val completed = jobs.count { it.status == JobStatus.DONE }
    // Inicio no muestra nada privado mientras la bóveda esté bloqueada (nombres de creadores, cifras, actividad).
    var vaultOpen by remember { mutableStateOf(container.access.isGalleryUnlocked()) }
    LaunchedEffect(Unit) { while (true) { vaultOpen = container.access.isGalleryUnlocked(); kotlinx.coroutines.delay(2_000) } }
    val mask = "•••"
    val files = creators.sumOf { it.imageCount + it.videoCount }
    val recent = jobs.sortedByDescending { it.updatedAt }.take(5)

    // Horizontal: cabecera, cuenta y resúmenes a la izquierda; descargas, accesos y actividad a la derecha.
    val leftPane: @Composable ColumnScope.() -> Unit = {
        AccountHeader(profile, connected, sessionInfo, onConnect)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            StatCard(Icons.Default.PhotoLibrary, "Archivos guardados", if (vaultOpen) files.toString() else mask, Palette.Accent, Modifier.weight(1f))
            StatCard(Icons.Default.People, "Creadores en galería", if (vaultOpen) creators.size.toString() else mask, Palette.Teal, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            StatCard(Icons.Default.Storage, "Espacio usado", if (vaultOpen) formatBytes(storageBytes) else mask, Palette.Info, Modifier.weight(1f))
            StatCard(Icons.Default.CheckCircle, "Descargas completadas", if (vaultOpen) completed.toString() else mask, Palette.Success, Modifier.weight(1f))
        }
    }
    val rightPane: @Composable ColumnScope.() -> Unit = {
        SectionHeading("Descargas activas", if (active.isNotEmpty()) "Ver todas" else null, onDownloads)
        if (!vaultOpen) {
            PremiumCard {
                EmptyStateView(
                    Icons.Outlined.CloudDownload, if (active.isEmpty()) "Bóveda bloqueada" else "${active.size} descargas en curso",
                    "Introduce el PIN de la bóveda en Descargas o Galería para ver los detalles.", compact = true,
                )
            }
        } else if (active.isEmpty()) {
            PremiumCard {
                EmptyStateView(
                    Icons.Outlined.CloudDownload, "Nada descargándose",
                    "Abre un creador y elige qué descargar. El progreso aparecerá aquí.",
                    actionLabel = "Ver creadores", onAction = onSubscriptions, compact = true,
                )
            }
        } else {
            active.take(3).forEach { job -> ActiveJobRow(job, onDownloads) }
        }

        SectionHeading("Accesos rápidos")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            QuickAction(Icons.Default.People, "Creadores", Modifier.weight(1f), onSubscriptions)
            QuickAction(Icons.Default.PhotoLibrary, "Galería", Modifier.weight(1f), onGallery)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            QuickAction(Icons.Default.Download, "Descargas", Modifier.weight(1f), onDownloads)
            QuickAction(Icons.Default.Link, if (connected) "Revisar conexión" else "Conectar cuenta", Modifier.weight(1f), onConnect)
        }

        SectionHeading("Actividad reciente")
        if (!vaultOpen) {
            PremiumCard {
                EmptyStateView(Icons.Outlined.History, "Actividad protegida", "Desbloquea la bóveda para ver tu actividad reciente.", compact = true)
            }
        } else if (recent.isEmpty()) {
            PremiumCard {
                EmptyStateView(Icons.Outlined.History, "Sin actividad todavía", "Cuando descargues contenido, verás aquí el historial.", compact = true)
            }
        } else {
            PremiumCard {
                recent.forEachIndexed { index, job ->
                    ActivityRow(job)
                    if (index != recent.lastIndex) {
                        Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(1.dp).background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)))
                    }
                }
            }
        }
    }
    if (isWideLayout()) {
        TwoPane(Modifier.fillMaxSize(), leftWeight = 0.42f, left = leftPane, right = rightPane)
    } else {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            leftPane()
            rightPane()
        }
    }
}

@Composable
private fun SectionHeading(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (action != null) {
            Text(
                action, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clip(MaterialTheme.shapes.small).clickableNoRipple(onAction).padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

private fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier = this.then(Modifier.clickable(onClick = onClick))

@Composable
private fun AccountHeader(profile: Result<JSONObject>?, connected: Boolean, info: com.tacosandtypescript.ofdownloader.auth.SessionInfo, onConnect: () -> Unit) {
    val me = profile?.getOrNull()
    val headerShape = RoundedCornerShape(26.dp)
    Box(
        Modifier.fillMaxWidth().appear().clip(headerShape)
            .border(1.dp, androidx.compose.ui.graphics.Brush.linearGradient(listOf(Palette.Accent.copy(alpha = 0.5f), Palette.Outline.copy(alpha = 0.35f), Palette.Accent.copy(alpha = 0.15f))), headerShape),
    ) {
    AmbientBackdrop(HeaderStyle.GLOW, active = connected && profile == null, modifier = Modifier.matchParentSize())
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth().padding(16.dp)) {
        // Avatar propio de OF Downloader: ya no se carga la imagen de perfil que sirve la plataforma.
        Box(
            Modifier.size(56.dp).clip(CircleShape)
                .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Palette.Accent, Palette.AccentDeep))),
            contentAlignment = Alignment.Center,
        ) {
            if (connected && profile == null) Skeleton(Modifier.fillMaxSize(), CircleShape)
            else Icon(Icons.Default.Lock, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Tu centro multimedia privado", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            when {
                me != null -> {
                    Text(me.optString("name").ifBlank { me.optString("username") }, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("@${me.optString("username")}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                }
                connected && profile == null -> {
                    Skeleton(Modifier.fillMaxWidth(0.5f).height(20.dp))
                    Skeleton(Modifier.fillMaxWidth(0.3f).height(12.dp))
                }
                else -> Text("OF Downloader", style = MaterialTheme.typography.titleLarge)
            }
        }
        StatusPill(
            when {
                !connected -> "SIN SESIÓN"
                profile == null -> "COMPROBANDO"
                else -> info.status.label()
            },
            when {
                !connected -> Color(0xFF9CA3AF)
                profile == null -> Palette.Info
                else -> info.status.color()
            },
        )
    }
    }
    val failure = profile?.exceptionOrNull()
    if (!connected) {
        PremiumCard {
            EmptyStateView(
                Icons.Default.Link, "Conecta tu cuenta de OnlyFans",
                "Importa tu sesión para ver tus suscripciones y descargar tu contenido.",
                actionLabel = "Conectar cuenta", onAction = onConnect,
            )
        }
    } else if (failure != null) {
        ErrorCard(
            message = info.status.label().lowercase().replaceFirstChar { it.uppercase() },
            detail = failure.message,
            onRetry = onConnect,
        )
    }
}

@Composable
private fun QuickAction(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    PremiumCard(modifier = modifier, onClick = onClick, container = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ActiveJobRow(job: DownloadJobEntity, onClick: () -> Unit) {
    PremiumCard(onClick = onClick) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(job.creatorName.ifBlank { job.creatorUsername }, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                StatusPill(statusLabel(job.status), statusColor(job.status))
            }
            val fraction = if (job.totalItems > 0) (job.doneItems + job.skippedItems + job.failedItems).toFloat() / job.totalItems else null
            ProgressBar(fraction)
            Text(job.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ActivityRow(job: DownloadJobEntity) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val color = statusColor(job.status)
        Box(Modifier.size(36.dp).clip(CircleShape).background(color.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
            Icon(statusIcon(job.status), contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(job.creatorName.ifBlank { job.creatorUsername }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${statusLabel(job.status)} · ${job.doneItems} guardados" + if (job.failedItems > 0) " · ${job.failedItems} con error" else "",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Text(relativeTime(job.updatedAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

internal fun statusLabel(status: String): String = when (status) {
    JobStatus.RUNNING -> "En curso"
    JobStatus.QUEUED -> "En cola"
    JobStatus.PAUSED -> "En pausa"
    JobStatus.DONE -> "Completada"
    JobStatus.FAILED -> "Con error"
    JobStatus.CANCELLED -> "Cancelada"
    else -> status
}

internal fun statusColor(status: String): Color = when (status) {
    JobStatus.RUNNING -> Palette.Info
    JobStatus.QUEUED -> Palette.Info
    JobStatus.PAUSED -> Palette.Warning
    JobStatus.DONE -> Palette.Success
    JobStatus.FAILED -> Palette.Danger
    else -> Color(0xFF9CA3AF)
}

internal fun statusIcon(status: String): ImageVector = when (status) {
    JobStatus.RUNNING -> Icons.Default.Download
    JobStatus.QUEUED -> Icons.Default.Schedule
    JobStatus.PAUSED -> Icons.Default.Pause
    JobStatus.DONE -> Icons.Default.CheckCircle
    JobStatus.FAILED -> Icons.Default.Error
    else -> Icons.Default.Cancel
}

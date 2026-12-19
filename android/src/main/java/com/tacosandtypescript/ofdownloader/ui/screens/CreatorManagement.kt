package com.tacosandtypescript.ofdownloader.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import com.tacosandtypescript.ofdownloader.ui.AppAlertDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.tacosandtypescript.ofdownloader.AppContainer
import com.tacosandtypescript.ofdownloader.data.CreatorSummary
import com.tacosandtypescript.ofdownloader.data.MediaFileEntity
import com.tacosandtypescript.ofdownloader.gallery.GalleryRepository
import com.tacosandtypescript.ofdownloader.share.ShareHelper
import com.tacosandtypescript.ofdownloader.ui.AppButton
import com.tacosandtypescript.ofdownloader.ui.AppOutlinedButton
import com.tacosandtypescript.ofdownloader.ui.PremiumCard
import com.tacosandtypescript.ofdownloader.ui.formatBytes
import com.tacosandtypescript.ofdownloader.ui.formatDate
import com.tacosandtypescript.ofdownloader.ui.theme.Palette
import kotlinx.coroutines.launch

internal fun CreatorSummary.displayName(): String = name.ifBlank { username }
internal fun CreatorSummary.total(): Long = imageCount + videoCount

/** Tarjeta de creador: foto de perfil, nombre, conteos, última descarga, casilla de selección y menú de tres puntos. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CreatorCard(
    creator: CreatorSummary,
    selecting: Boolean,
    selected: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
    onLongPress: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(20.dp)
    PremiumCard(
        modifier = Modifier
            .then(if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
            .combinedClickable(onClick = { if (selecting) onToggle() else onOpen() }, onLongClick = onLongPress),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (selecting) {
                Icon(
                    if (selected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                    contentDescription = if (selected) "Seleccionado" else "No seleccionado",
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(26.dp),
                )
            }
            Avatar(creator)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(creator.displayName(), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("@${creator.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${creator.imageCount} imágenes · ${creator.videoCount} vídeos · ${creator.total()} archivos",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "Última descarga: ${formatDate(creator.lastDownloadedAt)}",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "Más acciones de ${creator.displayName()}") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Abrir galería del creador") }, onClick = { menu = false; onOpen() })
                    DropdownMenuItem(text = { Text("Compartir todo su contenido") }, onClick = { menu = false; onShare() })
                    DropdownMenuItem(text = { Text("Seleccionar creador") }, onClick = { menu = false; onLongPress() })
                    DropdownMenuItem(
                        text = { Text("Eliminar todo su contenido", color = Palette.Danger) },
                        onClick = { menu = false; onDelete() },
                    )
                }
            }
        }
    }
}

@Composable
private fun Avatar(creator: CreatorSummary) {
    Box(
        Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        Text(creator.displayName().take(1).uppercase(), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        val url = creator.avatarUrl
        if (!url.isNullOrBlank()) {
            AsyncImage(model = url, contentDescription = "Foto de ${creator.displayName()}", contentScale = ContentScale.Crop, modifier = Modifier.size(56.dp))
        }
    }
}

/** Barra de acciones del modo selección. */
@Composable
internal fun SelectionActionBar(count: Int, onShare: () -> Unit, onDelete: () -> Unit) {
    PremiumCard(container = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (count == 1) "1 creador" else "$count creadores",
                style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f).padding(start = 4.dp),
            )
            AppOutlinedButton("COMPARTIR", onShare, icon = Icons.Default.Share, enabled = count > 0)
            AppOutlinedButton("ELIMINAR", onDelete, icon = Icons.Default.Delete, enabled = count > 0, danger = true)
        }
    }
}

/** Confirmación, progreso y resultado verificado de una eliminación de contenido por creador. */
@Composable
internal fun DeleteCreatorsFlow(
    container: AppContainer,
    creators: List<CreatorSummary>,
    onFinished: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<GalleryRepository.DeletePreview?>(null) }
    var running by remember { mutableStateOf(false) }
    var done by remember { mutableIntStateOf(0) }
    var total by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<GalleryRepository.DeleteResult?>(null) }
    val ids = creators.map { it.creatorId }

    LaunchedEffect(ids) { preview = container.gallery.previewDelete(ids) }

    val finished = result
    if (finished != null) {
        AppAlertDialog(
            onDismissRequest = { onFinished() },
            title = { Text("Contenido eliminado") },
            text = {
                Text(
                    "Se eliminaron ${finished.files} archivos y se liberaron ${formatBytes(finished.bytesFreed)} de la bóveda privada." +
                        if (finished.leftovers > 0) " Atención: ${finished.leftovers} no se pudieron borrar del todo." else " Verificado: no queda nada de ellos en la bóveda." +
                        "\nTus cuentas, sesión, creadores, suscripciones y ajustes no se han tocado.",
                )
            },
            confirmButton = { TextButton(onClick = onFinished) { Text("Aceptar") } },
        )
        return
    }
    if (running) {
        AppAlertDialog(
            onDismissRequest = {},
            title = { Text("Eliminando…") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LinearProgressIndicator(progress = { if (total == 0) 0f else done.toFloat() / total }, modifier = Modifier.fillMaxWidth())
                    Text("$done de $total archivos")
                }
            },
            confirmButton = {},
        )
        return
    }
    val p = preview ?: return
    val names = creators.joinToString(", ") { it.displayName() }
    AppAlertDialog(
        tone = com.tacosandtypescript.ofdownloader.ui.DialogTone.DANGER,
        onDismissRequest = onFinished,
        title = { Text(if (creators.size == 1) "¿Eliminar todo el contenido de ${creators[0].displayName()}?" else "¿Eliminar todo el contenido de los creadores seleccionados?") },
        text = {
            Text(
                "Se eliminarán ${p.files} archivos de ${creators.size} ${if (creators.size == 1) "creador" else "creadores"} ($names). " +
                    "Se liberarán ${formatBytes(p.bytes)}. Esta acción no eliminará tus cuentas ni sesiones.",
            )
        },
        confirmButton = {
            TextButton(onClick = {
                running = true; total = p.files
                scope.launch {
                    result = container.gallery.deleteCreators(ids) { d, t -> done = d; total = t }
                    running = false
                }
            }) { Text("Eliminar contenido", color = Palette.Danger) }
        },
        dismissButton = { TextButton(onClick = onFinished) { Text("Cancelar") } },
    )
}

/**
 * Compartir todo el contenido de uno o varios creadores por lotes con el menú nativo de Android.
 * No crea enlaces ni sube nada: cada lote se descifra a una copia temporal privada y se entrega con permiso temporal.
 */
@Composable
internal fun ShareCreatorsFlow(container: AppContainer, creators: List<CreatorSummary>, onFinished: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var authorized by remember { mutableStateOf(false) }
    var files by remember { mutableStateOf<List<MediaFileEntity>>(emptyList()) }
    var batchIndex by remember { mutableIntStateOf(0) }
    var preparing by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val ids = creators.map { it.creatorId }
    val batches = remember(files) { ShareHelper.batches(files) }

    LaunchedEffect(ids) { files = container.gallery.filesOfCreators(ids) }

    if (!authorized) {
        ShareAuthDialog(container, count = creators.sumOf { it.total() }.toInt(), onAuthorized = { authorized = true }, onDismiss = onFinished)
        return
    }
    if (batches.isEmpty()) return

    fun launchBatch() {
        preparing = true; note = null
        scope.launch {
            when (val prepared = ShareHelper.prepare(context, container.mediaVault, batches[batchIndex], "Compartir contenido")) {
                is ShareHelper.Prepared.Ready -> { context.startActivity(prepared.chooser); batchIndex++ }
                ShareHelper.Prepared.Nothing -> { note = "No se pudo preparar este lote."; batchIndex++ }
            }
            preparing = false
        }
    }

    val last = batchIndex >= batches.size
    AppAlertDialog(
        onDismissRequest = { if (!preparing) { ShareHelper.cleanup(context, 0L); onFinished() } },
        title = { Text("Compartir ${creators.joinToString(", ") { it.displayName() }}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${files.size} archivos en ${batches.size} ${if (batches.size == 1) "lote" else "lotes"} de hasta ${ShareHelper.SUGGESTED_MAX}.")
                LinearProgressIndicator(progress = { batchIndex.toFloat() / batches.size }, modifier = Modifier.fillMaxWidth())
                Text(if (last) "Todos los lotes enviados al menú de compartir." else "Lote ${batchIndex + 1} de ${batches.size}", style = MaterialTheme.typography.bodySmall)
                if (preparing) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Text("Preparando lote…")
                }
                note?.let { Text(it, color = Palette.Warning) }
                Text(
                    "Las copias salen del espacio privado al compartirlas; no se crean enlaces ni se sube nada. Las temporales se borran al terminar.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            if (last) TextButton(onClick = { ShareHelper.cleanup(context, 0L); onFinished() }) { Text("Terminar") }
            else TextButton(enabled = !preparing, onClick = { launchBatch() }) { Text(if (batchIndex == 0) "Compartir lote 1" else "Siguiente lote") }
        },
        dismissButton = { if (!last) TextButton(enabled = !preparing, onClick = { ShareHelper.cleanup(context, 0L); onFinished() }) { Text("Cancelar") } },
    )
}

/** Compartir un solo archivo desde el visor: PIN, copia temporal descifrada y selector nativo. */
@Composable
internal fun ShareItemFlow(container: AppContainer, item: MediaFileEntity, onFinished: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var authorized by remember { mutableStateOf(false) }
    if (!authorized) {
        ShareAuthDialog(container, count = 1, onAuthorized = { authorized = true }, onDismiss = onFinished)
        return
    }
    LaunchedEffect(Unit) {
        container.access.beginShare()
        val prepared = ShareHelper.prepare(context, container.mediaVault, listOf(item), "Compartir")
        if (prepared is ShareHelper.Prepared.Ready) context.startActivity(prepared.chooser)
        onFinished()
    }
}

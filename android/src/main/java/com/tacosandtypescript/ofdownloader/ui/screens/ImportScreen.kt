package com.tacosandtypescript.ofdownloader.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import com.tacosandtypescript.ofdownloader.AppContainer
import com.tacosandtypescript.ofdownloader.data.AlbumRow
import com.tacosandtypescript.ofdownloader.imports.ImportResult
import com.tacosandtypescript.ofdownloader.imports.ImportRules
import com.tacosandtypescript.ofdownloader.imports.SharedItem
import com.tacosandtypescript.ofdownloader.ui.formatBytes
import com.tacosandtypescript.ofdownloader.ui.theme.Palette
import kotlinx.coroutines.launch

private enum class Dest { PERSONAL, EXISTING, NEW }

/**
 * Pantalla que aparece cuando otra app (p. ej. la galería de Android) comparte fotos o vídeos con esta app.
 * Muestra lo recibido y solo importa cuando el usuario pulsa «Guardar en bóveda privada».
 */
@Composable
fun ImportScreen(container: AppContainer, uris: List<Uri>, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var items by remember(uris) { mutableStateOf<List<SharedItem>?>(null) }
    var albums by remember { mutableStateOf<List<AlbumRow>>(emptyList()) }
    var dest by remember { mutableStateOf(Dest.PERSONAL) }
    var chosen by remember { mutableStateOf<AlbumRow?>(null) }
    var newName by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(0) }
    var result by remember { mutableStateOf<ImportResult?>(null) }
    var busyElsewhere by remember { mutableStateOf(false) }

    LaunchedEffect(uris) {
        items = container.importer.describe(uris)
        albums = container.importer.albums()
        if (albums.isNotEmpty()) chosen = albums.first()
    }
    BackHandler(enabled = !running) { onClose() }

    val list = items
    val valid = list?.filter { it.supported }.orEmpty()
    val newClean = ImportRules.cleanAlbumName(newName)
    val canSave = !running && result == null && valid.isNotEmpty() && when (dest) {
        Dest.PERSONAL -> true
        Dest.EXISTING -> chosen != null
        Dest.NEW -> newClean != null
    }

    Surface(modifier = Modifier.fillMaxSize(), color = Palette.Carbon) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp)) {
            Text(
                if (result != null) "¡Importación completada!" else "Importar a la bóveda privada",
                style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
            )
            if (list == null) {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else if (result != null) {
                ResultView(result!!, Modifier.weight(1f))
                Button(onClick = onClose, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) { Text("Listo") }
            } else {
                val images = list.count { it.kind == "IMAGE" }
                val videos = list.count { it.kind == "VIDEO" }
                val bytes = list.filter { it.size > 0 }.sumOf { it.size }
                Text(
                    "${list.size} seleccionados · $images imágenes · $videos vídeos" + if (bytes > 0) " · ${formatBytes(bytes)}" else "",
                    style = MaterialTheme.typography.bodyMedium, color = Palette.Accent,
                )
                if (list.size != valid.size) {
                    Text("${list.size - valid.size} no son imágenes ni vídeos y se omitirán.", color = Palette.Warning, style = MaterialTheme.typography.bodySmall)
                }
                LazyColumn(Modifier.weight(1f).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(list, key = { it.uri.toString() }) { ItemRow(container, it) }
                    item {
                        Text("Guardar en", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp))
                        DestOption("Álbum personal", dest == Dest.PERSONAL, !running) { dest = Dest.PERSONAL }
                        if (albums.isNotEmpty()) {
                            DestOption("Álbum existente", dest == Dest.EXISTING, !running) { dest = Dest.EXISTING }
                            if (dest == Dest.EXISTING) {
                                Row(Modifier.padding(start = 40.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    albums.take(4).forEach { a ->
                                        FilterChip(selected = chosen?.id == a.id, onClick = { chosen = a }, label = { Text(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis) })
                                    }
                                }
                            }
                        }
                        DestOption("Nuevo álbum", dest == Dest.NEW, !running) { dest = Dest.NEW }
                        if (dest == Dest.NEW) {
                            OutlinedTextField(
                                value = newName, onValueChange = { newName = it.take(60) }, singleLine = true, enabled = !running,
                                label = { Text("Nombre del álbum") }, modifier = Modifier.fillMaxWidth().padding(start = 40.dp, top = 4.dp),
                            )
                        }
                        Text(
                            "Se copian cifrados (AES-256-GCM) a la bóveda privada. El original no se toca ni se borra.",
                            style = MaterialTheme.typography.bodySmall, color = Palette.Accent.copy(alpha = 0.7f), modifier = Modifier.padding(top = 12.dp),
                        )
                        if (busyElsewhere) Text("Ya hay una importación en curso.", color = Palette.Warning)
                    }
                }
                if (running) {
                    LinearProgressIndicator(progress = { if (valid.isEmpty()) 0f else done / valid.size.toFloat() }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    Text("Cifrando y verificando… $done de ${valid.size}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 4.dp))
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = onClose, enabled = !running, modifier = Modifier.weight(1f)) { Text("Cancelar") }
                    Button(
                        enabled = canSave, modifier = Modifier.weight(2f),
                        onClick = {
                            val (id, name) = when (dest) {
                                Dest.PERSONAL -> ImportRules.PERSONAL_ID to ImportRules.PERSONAL_NAME
                                Dest.EXISTING -> chosen!!.let { it.id to it.name }
                                Dest.NEW -> {
                                    val existing = albums.firstOrNull { it.name.equals(newClean, true) }
                                    if (existing != null) existing.id to existing.name
                                    else ImportRules.nextAlbumId(albums.map { it.id }) to newClean!!
                                }
                            }
                            running = true
                            scope.launch {
                                val r = container.importer.import(valid, id, name) { d, _ -> done = d }
                                if (r == null) { busyElsewhere = true; running = false } else result = r.copy(failures = r.failures + list.filter { !it.supported }.map { com.tacosandtypescript.ofdownloader.imports.ImportFailure(it.name, "Tipo de archivo no admitido.") })
                                running = false
                            }
                        },
                    ) { Text("Guardar en bóveda privada") }
                }
            }
        }
    }
}

@Composable
private fun DestOption(label: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick, enabled = enabled)
        Text(label)
    }
}

@Composable
private fun ItemRow(container: AppContainer, item: SharedItem) {
    val thumb by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, item.uri) { value = container.importer.preview(item)?.asImageBitmap() }
    Surface(shape = RoundedCornerShape(14.dp), color = Palette.Surface2, border = BorderStroke(1.dp, Palette.Outline)) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)).background(Palette.Surface4), contentAlignment = Alignment.Center) {
                thumb?.let { Image(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
                if (item.kind == "VIDEO") Icon(Icons.Default.PlayArrow, null, tint = Palette.Accent, modifier = Modifier.size(28.dp).background(Palette.Carbon.copy(alpha = 0.6f), CircleShape))
            }
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    item.mime + if (item.size >= 0) " · ${formatBytes(item.size)}" else "",
                    style = MaterialTheme.typography.bodySmall, color = if (item.supported) Palette.Accent.copy(alpha = 0.8f) else Palette.Warning,
                )
            }
        }
    }
}

@Composable
private fun ResultView(r: ImportResult, modifier: Modifier) {
    LazyColumn(modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (r.failures.isEmpty()) Icons.Default.CheckCircle else Icons.Default.Warning, null, tint = if (r.failures.isEmpty()) Palette.Success else Palette.Warning, modifier = Modifier.size(36.dp))
                Column(Modifier.padding(start = 12.dp)) {
                    Text("Guardados correctamente: ${r.images} imágenes y ${r.videos} vídeos", style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (r.failures.isEmpty()) "Sin errores." else "${r.failures.size} con errores:",
                        color = if (r.failures.isEmpty()) Palette.Success else Palette.Warning,
                    )
                }
            }
        }
        items(r.failures) { f -> Text("• ${f.name}: ${f.reason}", style = MaterialTheme.typography.bodySmall, color = Palette.Warning) }
        item { Text("Los originales siguen en tu galería de Android, sin cambios.", style = MaterialTheme.typography.bodySmall) }
    }
}

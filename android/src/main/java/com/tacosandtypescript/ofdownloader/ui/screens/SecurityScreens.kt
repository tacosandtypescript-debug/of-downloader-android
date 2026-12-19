package com.tacosandtypescript.ofdownloader.ui.screens

import androidx.compose.animation.core.Animatable
import com.tacosandtypescript.ofdownloader.ui.AppAlertDialog
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.NoPhotography
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.tacosandtypescript.ofdownloader.AppContainer
import com.tacosandtypescript.ofdownloader.security.Incident
import com.tacosandtypescript.ofdownloader.security.IncidentStatus
import com.tacosandtypescript.ofdownloader.security.PhotoState
import com.tacosandtypescript.ofdownloader.ui.theme.Palette
import java.text.DateFormat
import java.util.Date
import java.util.Locale

private fun stamp(ms: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.MEDIUM, Locale.getDefault()).format(Date(ms))

/** Foto cifrada de un incidente: se descifra solo en memoria. */
@Composable
private fun IncidentPhoto(container: AppContainer, incident: Incident, modifier: Modifier, maxSide: Int = 1280) {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, incident.id, incident.photo) {
        val name = incident.photo
        value = if (name == null) null else container.mediaVault.image(container.intrusion.log.photoFile(name).absolutePath, maxSide)?.asImageBitmap()
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        val b = bitmap
        if (b != null) Image(b, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Icon(Icons.Default.NoPhotography, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(40.dp))
    }
}

/**
 * Aviso al propietario tras desbloquear con el PIN correcto. Nunca se compone antes del desbloqueo.
 * Muestra los incidentes pendientes de uno en uno.
 */
@Composable
fun IntrusionAlertHost(container: AppContainer, onDetails: () -> Unit) {
    val changes by container.intrusion.changes.collectAsState()
    val pending = remember(changes) { container.intrusion.log.pending() }
    val current = pending.firstOrNull() ?: return
    IntrusionAlertDialog(
        container = container,
        incident = current,
        position = 1,
        total = pending.size,
        onDetails = { container.intrusion.markSeen(listOf(current.id)); onDetails() },
        onDismiss = { container.intrusion.markSeen(listOf(current.id), IncidentStatus.DISMISSED) },
        onDelete = { container.intrusion.delete(listOf(current.id)); container.mediaVault.clearMemoryCaches() },
    )
}

@Composable
fun IntrusionAlertDialog(
    container: AppContainer, incident: Incident, position: Int, total: Int,
    onDetails: () -> Unit, onDismiss: () -> Unit, onDelete: () -> Unit,
) {
    val enter = remember(incident.id) { Animatable(0f) }
    LaunchedEffect(incident.id) { enter.snapTo(0f); enter.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) }
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(0.35f, 1f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "p")

    Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false, securePolicy = androidx.compose.ui.window.SecureFlagPolicy.SecureOn)) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Color(0xFFEDEDF2)) {
        Box(Modifier.fillMaxSize().background(Color(0xCC000000)).padding(20.dp), contentAlignment = Alignment.Center) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .scale(0.92f + 0.08f * enter.value).alpha(enter.value)
                    .clip(RoundedCornerShape(28.dp))
                    .background(Color(0xFF101015))
                    .border(1.dp, Palette.Danger.copy(alpha = 0.25f + 0.35f * pulse), RoundedCornerShape(28.dp))
                    .padding(bottom = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.fillMaxWidth().aspectRatio(0.95f)) {
                    IncidentPhoto(container, incident, Modifier.fillMaxSize())
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color(0xFF101015))))
                    Row(
                        Modifier.align(Alignment.TopStart).padding(14.dp).clip(RoundedCornerShape(50)).background(Color(0xAA000000)).padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.Warning, null, tint = Palette.Danger.copy(alpha = 0.6f + 0.4f * pulse), modifier = Modifier.size(16.dp))
                        Spacer(Modifier.size(6.dp))
                        Text(if (total > 1) "$position de $total" else "Alerta", fontSize = 12.sp, color = Color.White)
                    }
                    if (incident.photo == null) {
                        Text(
                            incident.photoState.label, color = Color(0xFFB4B4C0), fontSize = 12.sp,
                            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
                        )
                    }
                }
                Column(Modifier.padding(horizontal = 22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Intento de acceso detectado", fontSize = 21.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Text(
                        "Se detectó un intento de acceso a tu contenido privado.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, fontSize = 14.sp,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(stamp(incident.lastAt), fontWeight = FontWeight.SemiBold)
                    Text(
                        "Intentos fallidos: ${incident.attempts}",
                        color = Palette.Danger, fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(10.dp))
                    com.tacosandtypescript.ofdownloader.ui.AppButton("VER DETALLES", onDetails, Modifier.fillMaxWidth())
                    com.tacosandtypescript.ofdownloader.ui.AppOutlinedButton("DESCARTAR", onDismiss, Modifier.fillMaxWidth())
                    com.tacosandtypescript.ofdownloader.ui.AppOutlinedButton("ELIMINAR REGISTRO", onDelete, Modifier.fillMaxWidth(), danger = true)
                }
            }
        }
        }
    }
}

/** Historial de incidentes. Solo existe dentro de la app desbloqueada. */
@Composable
fun SecurityHistoryScreen(container: AppContainer, onBack: () -> Unit) {
    val changes by container.intrusion.changes.collectAsState()
    val incidents = remember(changes) { container.intrusion.log.all() }
    var expanded by remember { mutableStateOf<String?>(null) }
    var confirmAll by remember { mutableStateOf(false) }
    var confirmOne by remember { mutableStateOf<Incident?>(null) }

    // Abrir el historial equivale a revisar lo pendiente.
    LaunchedEffect(Unit) {
        val ids = container.intrusion.log.pending().map { it.id }
        if (ids.isNotEmpty()) container.intrusion.markSeen(ids)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        com.tacosandtypescript.ofdownloader.ui.ScreenHeader(
            "Historial de intentos", "${incidents.size} ${if (incidents.size == 1) "registro" else "registros"} · cifrados en este teléfono",
            actions = {
                if (incidents.isNotEmpty()) IconButton(onClick = { confirmAll = true }) { Icon(Icons.Default.Delete, "Eliminar todo", tint = Palette.Danger) }
            },
        )
        TextButton(onClick = onBack, modifier = Modifier) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, null, Modifier.size(18.dp)); Spacer(Modifier.size(6.dp)); Text("Volver")
        }
        if (incidents.isEmpty()) {
            com.tacosandtypescript.ofdownloader.ui.EmptyStateView(Icons.Default.Security, "Sin intentos registrados", "Aquí aparecerán los PIN incorrectos de la pantalla de bloqueo.")
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(incidents, key = { it.id }) { incident ->
                    val open = expanded == incident.id
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
                            .clickable { expanded = if (open) null else incident.id }.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            IncidentPhoto(container, incident, Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)), maxSide = 256)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(stamp(incident.lastAt), fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${incident.attempts} ${if (incident.attempts == 1) "intento fallido" else "intentos fallidos"}",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
                                )
                                val color = when (incident.status) {
                                    IncidentStatus.PENDING -> Palette.Danger
                                    IncidentStatus.SEEN -> Palette.Warning
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                Text("${incident.status.label} · ${incident.photoState.label}", color = color, fontSize = 12.sp)
                            }
                            IconButton(onClick = { confirmOne = incident }) { Icon(Icons.Default.Delete, "Eliminar registro", tint = Palette.Danger) }
                        }
                        if (open) {
                            if (incident.photo != null) {
                                IncidentPhoto(container, incident, Modifier.fillMaxWidth().aspectRatio(0.85f).clip(RoundedCornerShape(16.dp)))
                            }
                            Text(
                                "Primer fallo: ${stamp(incident.firstAt)}\nÚltimo fallo: ${stamp(incident.lastAt)}\n" +
                                    if (incident.triggered) "Se alcanzó el límite de intentos configurado." else "Por debajo del límite de alerta: solo registrado.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
                            )
                        }
                    }
                }
            }
        }
    }

    confirmOne?.let { target ->
        AppAlertDialog(
        tone = com.tacosandtypescript.ofdownloader.ui.DialogTone.DANGER,
            onDismissRequest = { confirmOne = null },
            title = { Text("Eliminar registro") },
            text = { Text("Se borrará este incidente y su foto. No se puede deshacer.") },
            confirmButton = { TextButton(onClick = { container.intrusion.delete(listOf(target.id)); container.mediaVault.clearMemoryCaches(); confirmOne = null }) { Text("Eliminar") } },
            dismissButton = { TextButton(onClick = { confirmOne = null }) { Text("Cancelar") } },
        )
    }
    if (confirmAll) {
        AppAlertDialog(
        tone = com.tacosandtypescript.ofdownloader.ui.DialogTone.DANGER,
            onDismissRequest = { confirmAll = false },
            title = { Text("Eliminar todo el historial") },
            text = { Text("Se borrarán todos los incidentes y sus fotos. No se puede deshacer.") },
            confirmButton = { TextButton(onClick = { container.intrusion.deleteAll(); container.mediaVault.clearMemoryCaches(); confirmAll = false }) { Text("Eliminar todo") } },
            dismissButton = { TextButton(onClick = { confirmAll = false }) { Text("Cancelar") } },
        )
    }
}

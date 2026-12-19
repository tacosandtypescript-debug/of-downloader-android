package com.tacosandtypescript.ofdownloader.ui.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tacosandtypescript.ofdownloader.AppContainer
import com.tacosandtypescript.ofdownloader.quick.ProviderId
import com.tacosandtypescript.ofdownloader.quick.QuickDownloadManager
import com.tacosandtypescript.ofdownloader.quick.QuickLinkEntity
import com.tacosandtypescript.ofdownloader.quick.QuickLinks
import com.tacosandtypescript.ofdownloader.quick.QuickStatus
import com.tacosandtypescript.ofdownloader.ui.AppButton
import com.tacosandtypescript.ofdownloader.ui.AppOutlinedButton
import com.tacosandtypescript.ofdownloader.ui.ProgressBar
import com.tacosandtypescript.ofdownloader.ui.StatusPill
import com.tacosandtypescript.ofdownloader.ui.relativeTime
import com.tacosandtypescript.ofdownloader.ui.rememberReduceMotion
import com.tacosandtypescript.ofdownloader.ui.theme.Palette
import kotlinx.coroutines.launch

/** Filas visibles en la bandeja de Inicio. El resto del historial queda guardado y se ve en la base del descargador. */
private const val TRAY_SIZE = 5

/** Sustituye los títulos mientras la bóveda está bloqueada. */
private const val MASK = "•••"

/**
 * Descargador rápido de Inicio: pegar un enlace compatible, analizarlo y guardarlo cifrado en la bóveda.
 *
 * No descarga nada hasta que el usuario pulsa «Descargar». El portapapeles solo se lee al pulsar «Pegar enlace».
 * Con la bóveda cerrada se ocultan los títulos de la bandeja.
 */
@Composable
fun QuickDownloaderCard(container: AppContainer, vaultOpen: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val clipboard = remember(context) { context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager }
    val scope = rememberCoroutineScope()
    val items by container.quick.items.collectAsState(initial = emptyList())
    val reduceMotion = rememberReduceMotion()
    var input by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var messageIsError by remember { mutableStateOf(false) }

    fun say(text: String, error: Boolean) {
        message = text
        messageIsError = error
    }

    fun paste() {
        // Única lectura del portapapeles: solo cuando el usuario pulsa «Pegar enlace».
        val text = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
        val url = QuickLinks.firstUrlIn(text)
        when {
            text.isNullOrBlank() -> say("El portapapeles está vacío.", true)
            url == null -> say("El portapapeles no contiene ningún enlace.", true)
            else -> {
                val reason = QuickDownloadManager.precheck(url)
                if (reason == null) {
                    input = url
                    say("Enlace listo. Pulsa Descargar.", false)
                } else {
                    say(reason, true)
                }
            }
        }
    }

    fun submit() {
        QuickDownloadManager.precheck(input)?.let { say(it, true); return }
        val raw = input
        scope.launch {
            when (val result = container.quick.submit(raw)) {
                is QuickDownloadManager.Submit.Accepted -> {
                    input = ""
                    say("En cola. Se analizará y se guardará cifrado en tu bóveda.", false)
                }
                is QuickDownloadManager.Submit.Rejected -> say(result.reason, true)
            }
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, Palette.Accent.copy(alpha = 0.55f)),
    ) {
        Column(
            Modifier
                .background(Brush.verticalGradient(listOf(Palette.AccentDeep.copy(alpha = 0.22f), Color.Transparent)))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(Palette.Accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.Link, contentDescription = null, tint = Palette.Accent)
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        "DESCARGADOR RÁPIDO",
                        style = MaterialTheme.typography.titleSmall,
                        color = Palette.Accent,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        letterSpacing = 1.sp,
                    )
                    Text(
                        "Pega el enlace de un vídeo y se guarda cifrado en tu bóveda.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            OutlinedTextField(
                value = input,
                onValueChange = { input = it; message = null },
                placeholder = { Text("Pega aquí el enlace del vídeo") },
                leadingIcon = { Icon(Icons.Default.Link, contentDescription = null, tint = Palette.Accent) },
                singleLine = true,
                isError = messageIsError && message != null,
                shape = MaterialTheme.shapes.medium,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Palette.Accent,
                    unfocusedBorderColor = Palette.Accent.copy(alpha = 0.4f),
                    cursorColor = Palette.Accent,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                AppOutlinedButton(
                    "Pegar enlace", { paste() }, Modifier.weight(1f), icon = Icons.Default.ContentPaste,
                )
                AppOutlinedButton(
                    "Limpiar", { input = ""; message = null }, Modifier.weight(1f), icon = Icons.Default.Clear,
                    enabled = input.isNotEmpty() || message != null,
                )
            }
            AppButton("Descargar", { submit() }, Modifier.fillMaxWidth(), icon = Icons.Default.Download, enabled = input.isNotBlank())

            message?.let { text ->
                Text(
                    text,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (messageIsError) Palette.Danger else Palette.Success,
                )
            }

            Text(
                "Bandeja",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (items.isEmpty()) {
                Text(
                    "Aquí aparecerán tus enlaces: en cola, analizándose, descargando o terminados.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                items.take(TRAY_SIZE).forEach { item ->
                    QuickLinkRow(
                        item = item,
                        vaultOpen = vaultOpen,
                        reduceMotion = reduceMotion,
                        onCancel = { scope.launch { container.quick.cancel(item.id) } },
                        onRetry = { scope.launch { container.quick.retry(item.id) } },
                        onRemove = { scope.launch { container.quick.remove(item.id) } },
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickLinkRow(
    item: QuickLinkEntity,
    vaultOpen: Boolean,
    reduceMotion: Boolean,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onRemove: () -> Unit,
) {
    val tint = quickStatusColor(item.status)
    // Pulso solo mientras el enlace se analiza de verdad, y nunca si el sistema pide reducir animaciones.
    val transition = rememberInfiniteTransition(label = "analisis")
    val pulse = transition.animateFloat(0.3f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulso").value
    val alpha = if (item.status == QuickStatus.ANALYZING && !reduceMotion) pulse else 1f
    val platform = ProviderId.entries.firstOrNull { it.name == item.provider }?.label ?: item.provider

    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Default.Movie, contentDescription = null, tint = tint, modifier = Modifier.padding(top = 2.dp).size(22.dp).alpha(alpha))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                if (vaultOpen) item.title.ifBlank { "Enlace sin título" } else MASK,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(platform, item.quality.takeIf { it.isNotBlank() }, relativeTime(item.updatedAt)).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                item.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.status == QuickStatus.ANALYZING || item.status == QuickStatus.DOWNLOADING) {
                // Progreso determinado solo si se conoce el total; si no, indeterminado (sin porcentajes inventados).
                val fraction = if (item.status == QuickStatus.DOWNLOADING && item.bytesTotal > 0) {
                    (item.bytesDone.toFloat() / item.bytesTotal).coerceIn(0f, 1f)
                } else {
                    null
                }
                ProgressBar(fraction)
            }
            Row {
                when (item.status) {
                    in QuickStatus.IN_FLIGHT -> TextButton(onClick = onCancel) { Text("Cancelar") }
                    QuickStatus.ERROR -> {
                        TextButton(onClick = onRetry) { Text("Reintentar") }
                        TextButton(onClick = onRemove) { Text("Quitar") }
                    }
                    else -> TextButton(onClick = onRemove) { Text("Quitar") }
                }
            }
        }
        StatusPill(quickStatusLabel(item.status), tint)
    }
}

private fun quickStatusLabel(status: String): String = when (status) {
    QuickStatus.WAITING -> "En espera"
    QuickStatus.ANALYZING -> "Analizando enlace"
    QuickStatus.DOWNLOADING -> "Descargando"
    QuickStatus.DONE -> "Completado"
    QuickStatus.ERROR -> "Error"
    QuickStatus.CANCELLED -> "Cancelado"
    else -> status
}

private fun quickStatusColor(status: String): Color = when (status) {
    QuickStatus.ANALYZING -> Palette.Info
    QuickStatus.DOWNLOADING -> Palette.Accent
    QuickStatus.DONE -> Palette.Success
    QuickStatus.ERROR -> Palette.Danger
    QuickStatus.CANCELLED -> Palette.Warning
    else -> Palette.Teal
}

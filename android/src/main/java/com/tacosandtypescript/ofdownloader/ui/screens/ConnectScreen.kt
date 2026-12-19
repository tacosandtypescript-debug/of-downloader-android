package com.tacosandtypescript.ofdownloader.ui.screens

import androidx.activity.compose.BackHandler
import com.tacosandtypescript.ofdownloader.ui.AppAlertDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.tacosandtypescript.ofdownloader.AppContainer
import com.tacosandtypescript.ofdownloader.auth.SessionCredentials
import com.tacosandtypescript.ofdownloader.auth.SessionInfo
import com.tacosandtypescript.ofdownloader.auth.SessionStatus
import com.tacosandtypescript.ofdownloader.auth.importer.LocalSessionDocument
import com.tacosandtypescript.ofdownloader.auth.importer.SessionFileImporter
import com.tacosandtypescript.ofdownloader.ui.AppButton
import com.tacosandtypescript.ofdownloader.ui.AppOutlinedButton
import com.tacosandtypescript.ofdownloader.ui.ErrorCard
import com.tacosandtypescript.ofdownloader.ui.PremiumCard
import com.tacosandtypescript.ofdownloader.ui.ScreenHeader
import com.tacosandtypescript.ofdownloader.ui.StatusPill
import com.tacosandtypescript.ofdownloader.ui.formatDate
import com.tacosandtypescript.ofdownloader.ui.relativeTime
import com.tacosandtypescript.ofdownloader.ui.theme.Palette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val EXTENSION_REPO_URL = "https://github.com/tacosandtypescript-debug/of-downloader-browser-extensions"

internal fun SessionStatus.label(): String = when (this) {
    SessionStatus.NONE -> "SIN SESIÓN"
    SessionStatus.PENDING -> "PENDIENTE DE VERIFICACIÓN"
    SessionStatus.VALID -> "SESIÓN VÁLIDA"
    SessionStatus.EXPIRED -> "SESIÓN EXPIRADA"
    SessionStatus.INVALID -> "SESIÓN INVÁLIDA"
    SessionStatus.INCOMPLETE -> "SESIÓN INCOMPLETA"
    SessionStatus.NETWORK_ERROR -> "ERROR DE CONEXIÓN"
}

internal fun SessionStatus.color(): Color = when (this) {
    SessionStatus.VALID -> Palette.Success
    SessionStatus.PENDING -> Palette.Info
    SessionStatus.NETWORK_ERROR -> Palette.Warning
    SessionStatus.EXPIRED -> Palette.Warning
    SessionStatus.INVALID, SessionStatus.INCOMPLETE -> Palette.Danger
    SessionStatus.NONE -> Color(0xFF9CA3AF)
}

/** Conectar cuenta: importación guiada de una sesión exportada y estado de la sesión. Nunca muestra valores secretos. */
@Composable
fun ConnectScreen(container: AppContainer, onDone: () -> Unit, embedded: Boolean = false) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    val importer = remember(container) { SessionFileImporter(container.session::save) }
    val info by container.session.info.collectAsState()
    // No rememberSaveable: los secretos nunca entran en Bundle ni en estado persistente de UI.
    var pending by remember { mutableStateOf<SessionCredentials?>(null) }
    var busy by remember { mutableStateOf(false) }
    var importError by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var qrMode by remember { mutableStateOf(false) }
    var fromQr by remember { mutableStateOf(false) }
    val hasSession = info.status != SessionStatus.NONE

    BackHandler(enabled = pending != null && !busy && !qrMode) { pending = null }

    fun verify() {
        scope.launch {
            busy = true
            notice = null
            try {
                container.session.verify()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } finally {
                busy = false
            }
        }
    }

    val picker = rememberLauncherForActivityResult(LocalSessionDocument()) { uri ->
        pending = null
        importError = null
        notice = null
        if (uri == null) {
            notice = "Selección cancelada. No se ha importado ningún dato."
        } else if (uri.scheme != "content") {
            importError = "Selecciona un documento local desde el selector de Android."
        } else {
            scope.launch {
                busy = true
                try {
                    pending = withContext(Dispatchers.IO) {
                        resolver.openInputStream(uri)?.use(importer::prepare) ?: throw java.io.IOException()
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (invalid: IllegalArgumentException) {
                    importError = invalid.message ?: "El archivo tiene un formato incorrecto."
                } catch (_: Exception) {
                    importError = "No se pudo leer el archivo. Comprueba que esté descargado en el teléfono y vuelve a seleccionarlo."
                } finally {
                    busy = false
                }
            }
        }
    }

    fun openPicker() {
        importError = null
        try {
            // Algunos gestores etiquetan los JSON como texto u octet-stream.
            picker.launch(arrayOf("*/*"))
        } catch (_: Exception) {
            importError = "No hay un selector de documentos disponible en este dispositivo."
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (!embedded) ScreenHeader("Conectar cuenta", "Importa una sesión de OnlyFans mediante QR o desde un archivo") {
            TextButton(onClick = onDone) { Text("Cerrar") }
        }

        val toConfirm = pending
        if (qrMode) {
            QrImportFlow(
                container = container,
                onCredentials = { pending = it; fromQr = true; qrMode = false; importError = null; notice = null },
                onCancel = { qrMode = false; notice = "Importación por QR cancelada. No se ha guardado nada y tu sesión actual sigue igual." },
            )
        } else if (toConfirm != null) {
            ImportPreview(
                busy = busy,
                replacing = hasSession,
                fromQr = fromQr,
                onConfirm = {
                    scope.launch {
                        busy = true
                        try {
                            withContext(Dispatchers.IO) { importer.confirm(toConfirm) }
                            pending = null
                            notice = if (fromQr) "Sesión importada correctamente y guardada cifrada. Comprobando con OnlyFans…" else "Sesión guardada cifrada. Comprobando con OnlyFans…"
                            container.session.verify()
                            notice = if (fromQr) "Sesión importada correctamente." else null
                            fromQr = false
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            importError = "No se pudo guardar la sesión cifrada. Puedes volver a intentarlo."
                        } finally {
                            busy = false
                        }
                    }
                },
                onCancel = { pending = null; fromQr = false; notice = "Importación cancelada. No se ha guardado nada y tu sesión actual sigue igual." },
            )
        } else {
            SessionStatusCard(info, busy, hasSession, ::verify, ::openPicker, { confirmDelete = true }, { importError = null; notice = null; qrMode = true })
            if (!hasSession) GuideCard(::openPicker, busy, { importError = null; notice = null; qrMode = true })
        }

        importError?.let { ErrorCard("No se pudo importar el archivo", detail = it, onRetry = ::openPicker) }
        notice?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }

        PremiumCard(container = MaterialTheme.colorScheme.surfaceContainer) {
            Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Tu sesión está protegida", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Se guarda cifrada con el almacén seguro de Android y solo se envía a onlyfans.com. Nunca se muestra, se registra ni se comparte. " +
                            "Cambiar o eliminar la sesión no borra tus descargas, álbumes ni favoritos. El archivo original sigue en Descargas: elimínalo cuando ya no lo necesites.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (confirmDelete) {
        AppAlertDialog(
        tone = com.tacosandtypescript.ofdownloader.ui.DialogTone.DANGER,
            onDismissRequest = { confirmDelete = false },
            title = { Text("Eliminar la sesión") },
            text = { Text("Se olvidará la sesión de OnlyFans guardada. Tus imágenes, vídeos, álbumes y favoritos no se tocan y seguirán en la galería. Para descargar de nuevo tendrás que importar una sesión.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; container.session.remove(); notice = "Sesión eliminada. La galería sigue intacta." }) {
                    Text("Eliminar sesión", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun SessionStatusCard(
    info: SessionInfo,
    busy: Boolean,
    hasSession: Boolean,
    onVerify: () -> Unit,
    onImport: () -> Unit,
    onDelete: () -> Unit,
    onImportQr: () -> Unit,
) {
    PremiumCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Default.VerifiedUser, contentDescription = null, tint = info.status.color())
                Text("Estado de la sesión", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            }
            StatusPill(info.status.label(), info.status.color())
            Text(info.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            if (hasSession) {
                Text(
                    if (info.lastVerifiedAt > 0) "Última verificación correcta: ${formatDate(info.lastVerifiedAt)} (${relativeTime(info.lastVerifiedAt)})"
                    else "Última verificación correcta: nunca",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (info.lastCheckedAt > 0 && info.lastCheckedAt != info.lastVerifiedAt) {
                    Text(
                        "Último intento: ${relativeTime(info.lastCheckedAt)}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AppButton(if (busy) "Verificando…" else "Verificar sesión", onVerify, Modifier.fillMaxWidth(), icon = Icons.Default.Refresh, enabled = !busy)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    AppOutlinedButton(
                        if (info.status == SessionStatus.EXPIRED || info.status == SessionStatus.INVALID) "Actualizar" else "Reemplazar",
                        onImport, Modifier.weight(1f), enabled = !busy,
                    )
                    AppOutlinedButton("Eliminar", onDelete, Modifier.weight(1f), enabled = !busy, danger = true)
                }
                AppOutlinedButton("Importar sesión mediante QR", onImportQr, Modifier.fillMaxWidth(), icon = Icons.Default.QrCodeScanner, enabled = !busy)
            }
        }
    }
}

@Composable
private fun GuideCard(onImport: () -> Unit, busy: Boolean, onImportQr: () -> Unit) {
    PremiumCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Importación guiada", style = MaterialTheme.typography.titleMedium)
            Text(
                "La forma más sencilla: en el ordenador, la extensión OF Downloader Exporter muestra un QR cifrado y un código; aquí lo escaneas y escribes el código. Sin Internet ni Wi-Fi.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AppButton("Importar sesión mediante QR", onImportQr, Modifier.fillMaxWidth(), icon = Icons.Default.QrCodeScanner, enabled = !busy)
            Text("O con un archivo:", style = MaterialTheme.typography.titleSmall)
            listOf(
                "Exporta la sesión con la extensión OF Downloader Exporter en tu navegador de escritorio (archivo OFBackup-auth.json).",
                "Pasa el archivo al teléfono, por ejemplo a la carpeta Descargas.",
                "Pulsa IMPORTAR SESIÓN y elígelo. Verás qué campos se detectaron, sin mostrar sus valores, y confirmarás antes de guardar.",
            ).forEachIndexed { index, step ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("${index + 1}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Text(step, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            AppOutlinedButton("IMPORTAR SESIÓN DESDE ARCHIVO", onImport, Modifier.fillMaxWidth(), icon = Icons.Default.FileOpen, enabled = !busy)
            val context = LocalContext.current
            AppOutlinedButton("Ayuda: extensión oficial", {
                try {
                    context.startActivity(
                        android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(EXTENSION_REPO_URL))
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                } catch (_: Exception) { /* sin navegador: el texto de arriba ya explica el paso */ }
            }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun ImportPreview(busy: Boolean, replacing: Boolean, fromQr: Boolean, onConfirm: () -> Unit, onCancel: () -> Unit) {
    PremiumCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Confirmar importación", style = MaterialTheme.typography.titleMedium)
            Text(if (fromQr) "Sesión recibida por QR, descifrada y con estructura válida." else "Formato ofbackup-auth, versión 1: estructura válida.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            listOf("sess", "auth_id", "x-bc", "user_agent").forEach { field ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Palette.Success)
                    Text(field, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Text("detectado · valor oculto", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(
                "Que el archivo tenga buen formato no garantiza que la sesión funcione: se comprobará con OnlyFans justo después de guardar." +
                    if (replacing) " Esto reemplaza la sesión actual; tus descargas no se tocan." else "",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AppButton("Confirmar y guardar", onConfirm, Modifier.fillMaxWidth(), enabled = !busy)
            AppOutlinedButton("Cancelar", onCancel, Modifier.fillMaxWidth(), enabled = !busy)
        }
    }
}

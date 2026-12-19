package com.tacosandtypescript.ofdownloader.ui.screens

import androidx.compose.material.icons.filled.Settings
import com.tacosandtypescript.ofdownloader.ui.HeaderStyle
import com.tacosandtypescript.ofdownloader.ui.HeroHeader
import androidx.compose.foundation.horizontalScroll
import com.tacosandtypescript.ofdownloader.ui.AppAlertDialog
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import com.tacosandtypescript.ofdownloader.ui.isWideLayout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.tacosandtypescript.ofdownloader.AppContainer
import com.tacosandtypescript.ofdownloader.BuildConfig
import com.tacosandtypescript.ofdownloader.data.CreatorSummary
import com.tacosandtypescript.ofdownloader.security.AccessCheck
import com.tacosandtypescript.ofdownloader.security.AccessManager
import com.tacosandtypescript.ofdownloader.security.AccessScope
import com.tacosandtypescript.ofdownloader.settings.MediaFilter
import com.tacosandtypescript.ofdownloader.settings.SettingsStore
import com.tacosandtypescript.ofdownloader.ui.BiometricAuth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tune
import com.tacosandtypescript.ofdownloader.ui.AppOutlinedButton
import com.tacosandtypescript.ofdownloader.ui.GroupLabel
import com.tacosandtypescript.ofdownloader.ui.PremiumCard
import com.tacosandtypescript.ofdownloader.ui.ProgressBar
import com.tacosandtypescript.ofdownloader.ui.ScreenHeader
import com.tacosandtypescript.ofdownloader.ui.SectionCard
import com.tacosandtypescript.ofdownloader.ui.SectionTitle
import com.tacosandtypescript.ofdownloader.ui.formatBytes
import kotlinx.coroutines.launch

private sealed interface Confirm {
    data object DeleteEverything : Confirm
    data object ClearSession : Confirm
    data class DeleteCreator(val creator: CreatorSummary) : Confirm
}

private enum class PasswordDialog { APP }

private enum class PinAction { RECOVERY, REMOVE }

/** Ajustes: seguridad, descargas, almacenamiento, creadores y sesión. */
@Composable
fun SettingsScreen(
    container: AppContainer,
    activity: FragmentActivity,
    onConnect: () -> Unit,
    onSecurityHistory: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val creators by container.gallery.observeCreators().collectAsState(initial = emptyList())
    var autoLock by remember { mutableIntStateOf(container.settings.autoLockMinutes) }
    var mediaFilter by remember { mutableStateOf(container.settings.mediaFilter) }
    var biometricApp by remember { mutableStateOf(container.access.biometricEnabled(AccessScope.APP)) }
    var biometricGallery by remember { mutableStateOf(container.access.biometricEnabled(AccessScope.GALLERY)) }
    var passwordDialog by remember { mutableStateOf<PasswordDialog?>(null) }
    var appPin by remember { mutableStateOf(container.access.isSetUp(AccessScope.APP)) }
    var appPinFlow by remember { mutableStateOf<PinMode?>(null) }
    var askAppPinOff by remember { mutableStateOf(false) }
    var intrusionOn by remember { mutableStateOf(container.settings.intrusionEnabled) }
    var intrusionLimit by remember { mutableIntStateOf(container.settings.intrusionLimit) }
    var intrusionPhoto by remember { mutableStateOf(container.settings.intrusionPhoto) }
    val incidentChanges by container.intrusion.changes.collectAsState()
    val incidentTotal = remember(incidentChanges) { container.intrusion.log.all().size }
    var pinFlow by remember { mutableStateOf<PinMode?>(null) }
    var askPin by remember { mutableStateOf<PinAction?>(null) }
    var galleryLock by remember { mutableIntStateOf(container.settings.galleryLockMinutes) }
    var recoveryDialog by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Confirm?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val cameraPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted ->
        intrusionPhoto = granted
        container.settings.intrusionPhoto = granted
        message = if (granted) "Foto del intento activada. Android mostrará su indicador de cámara al usarla."
        else "Sin permiso de cámara: los intentos se registrarán igualmente, sin foto."
    }
    var usedBytes by remember { mutableLongStateOf(0L) }
    var freeBytes by remember { mutableLongStateOf(0L) }
    val sessionInfo by container.session.info.collectAsState()
    val connected = sessionInfo.status != com.tacosandtypescript.ofdownloader.auth.SessionStatus.NONE

    LaunchedEffect(creators.size) {
        usedBytes = container.gallery.storageUsedBytes()
        freeBytes = container.gallery.freeBytes()
    }

    fun toggleBiometric(scope: AccessScope, enable: Boolean, onChanged: (Boolean) -> Unit) {
        if (!enable) {
            container.access.disableBiometric(scope)
            onChanged(false)
            return
        }
        if (!BiometricAuth.available(activity)) {
            message = "Este dispositivo no tiene huella ni rostro configurados."
            return
        }
        val cipher = container.access.prepareBiometricEnable(scope)
        BiometricAuth.prompt(
            activity = activity,
            title = "Activar desbloqueo biométrico",
            subtitle = "Confirma tu identidad",
            cipher = cipher,
            onSuccess = { authorized ->
                container.access.completeBiometricEnable(scope, authorized)
                onChanged(true)
                message = "Desbloqueo biométrico activado."
            },
            onError = { text -> message = text },
        )
    }

    // Horizontal: cuenta y seguridad a la izquierda; apariencia, almacenamiento y datos a la derecha.
    // Vertical: una sola columna, igual que antes.
    val leadingItems: LazyListScope.() -> Unit = {
        item { HeroHeader("Ajustes", "Seguridad, almacenamiento y configuración", Icons.Default.Settings, HeaderStyle.ORBIT) }

        message?.let { text ->
            item { PremiumCard(container = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)) { Text(text, modifier = Modifier.padding(14.dp), style = MaterialTheme.typography.bodyMedium) } }
        }

        item { GroupLabel(Icons.Default.Person, "Cuenta") }

        item {
            SectionCard {
                SectionTitle("Sesión")
                Text(
                    text = if (connected) "${sessionInfo.status.label()} · ${sessionInfo.message}" else "No hay ninguna sesión importada.",
                    color = if (connected) sessionInfo.status.color() else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = onConnect, modifier = Modifier.fillMaxWidth()) {
                    Text(if (connected) "Gestionar sesión" else "Conectar cuenta")
                }
                if (container.access.isSetUp(AccessScope.APP)) {
                    OutlinedButton(
                        onClick = { container.access.lockApp() },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Bloquear la app") }
                }
                if (connected) AppOutlinedButton("Eliminar sesión de OnlyFans", { confirm = Confirm.ClearSession }, Modifier.fillMaxWidth(), danger = true)
            }
        }

        item { GroupLabel(Icons.Default.Lock, "SEGURIDAD") }
        item {
            SectionCard {
                SectionTitle("PIN de inicio (entrada a la app)")
                SwitchRow(
                    label = "Pedir PIN de inicio al abrir la app",
                    checked = appPin,
                    onCheckedChange = { checked -> if (checked) appPinFlow = PinMode.CREATE else askAppPinOff = true },
                )
                if (appPin) {
                    AppOutlinedButton("Cambiar PIN de inicio", { appPinFlow = PinMode.CHANGE }, Modifier.fillMaxWidth())
                }
                SwitchRow(
                    label = "Desbloqueo biométrico de la app",
                    checked = biometricApp,
                    enabled = appPin,
                    onCheckedChange = { checked ->
                        toggleBiometric(AccessScope.APP, checked) { biometricApp = it }
                    },
                )
                Text("Bloqueo automático", fontWeight = FontWeight.SemiBold)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                ) {
                    SettingsStore.AUTO_LOCK_OPTIONS.forEach { (value, label) ->
                        FilterChip(
                            selected = autoLock == value,
                            onClick = { autoLock = value; container.settings.autoLockMinutes = value },
                            label = { Text(label) },
                        )
                    }
                }
            }
        }
        item {
            SectionCard {
                SectionTitle("Detección de intrusos")
                SwitchRow(
                    label = "Detectar intentos de acceso",
                    checked = intrusionOn,
                    onCheckedChange = { intrusionOn = it; container.settings.intrusionEnabled = it },
                )
                if (intrusionOn) {
                    Text("Fallos seguidos que generan una alerta", fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1 to "1 intento", 2 to "2 intentos", 3 to "3 intentos").forEach { (value, label) ->
                            FilterChip(
                                selected = intrusionLimit == value,
                                onClick = { intrusionLimit = value; container.settings.intrusionLimit = value },
                                label = { Text(label) },
                            )
                        }
                    }
                    SwitchRow(
                        label = "Foto del intento (cámara frontal)",
                        checked = intrusionPhoto,
                        onCheckedChange = { on ->
                            if (!on) { intrusionPhoto = false; container.settings.intrusionPhoto = false }
                            else if (androidx.core.content.ContextCompat.checkSelfPermission(activity, android.Manifest.permission.CAMERA) ==
                                android.content.pm.PackageManager.PERMISSION_GRANTED
                            ) { intrusionPhoto = true; container.settings.intrusionPhoto = true }
                            else cameraPermission.launch(android.Manifest.permission.CAMERA)
                        },
                    )
                    Text(
                        "Cada PIN incorrecto se registra con su fecha y hora. Al llegar al límite se crea una alerta que verás al desbloquear. " +
                            "La foto usa la cámara frontal solo con tu permiso, con la app abierta y con el indicador de cámara de Android; se guarda cifrada en el teléfono y nunca se envía. Si no hay permiso, el intento se registra sin foto.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                AppOutlinedButton("Historial de intentos ($incidentTotal)", onSecurityHistory, Modifier.fillMaxWidth())
            }
        }
        item {
            SectionCard {
                SectionTitle("PIN de la bóveda (Galería y Descargas)")
                val galleryPasswordSet = container.access.isSetUp(AccessScope.GALLERY)
                AppOutlinedButton(
                    if (galleryPasswordSet) "Cambiar PIN de la bóveda" else "Crear PIN de la bóveda (6 dígitos)",
                    { pinFlow = if (galleryPasswordSet) PinMode.CHANGE else PinMode.CREATE },
                    Modifier.fillMaxWidth(),
                )
                if (galleryPasswordSet) {
                    AppOutlinedButton(
                        if (container.access.hasRecovery()) "Cambiar pregunta de recuperación" else "Definir pregunta de recuperación del PIN",
                        { askPin = PinAction.RECOVERY },
                        Modifier.fillMaxWidth(),
                    )
                }
                SwitchRow(
                    label = "Biometría para la bóveda (huella o rostro)",
                    checked = biometricGallery,
                    enabled = galleryPasswordSet,
                    onCheckedChange = { checked ->
                        toggleBiometric(AccessScope.GALLERY, checked) { biometricGallery = it }
                    },
                )
                Text("Bloqueo de la galería", fontWeight = FontWeight.SemiBold)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                ) {
                    SettingsStore.GALLERY_LOCK_OPTIONS.forEach { (value, label) ->
                        FilterChip(
                            selected = galleryLock == value,
                            onClick = { galleryLock = value; container.settings.galleryLockMinutes = value },
                            label = { Text(label) },
                        )
                    }
                }
                Text(
                    "«Al salir» pide el PIN cada vez que dejas la galería. Con minutos, se vuelve a pedir tras ese tiempo sin tocar nada. Siempre se bloquea al enviar la app a segundo plano.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (galleryPasswordSet) {
                    AppOutlinedButton("Quitar PIN de la galería", { askPin = PinAction.REMOVE }, Modifier.fillMaxWidth(), danger = true)
                }
            }
        }
    }
    val trailingItems: LazyListScope.() -> Unit = {
        item { GroupLabel(Icons.Default.Palette, "Apariencia") }
        item {
            SectionCard {
                SectionTitle("Tema")
                Text("Oscuro premium: negro carbón con acento violeta. Es el único tema disponible y reduce el brillo en pantallas OLED.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
        item { GroupLabel(Icons.Default.Tune, "Configuración") }
        item {
            SectionCard {
                SectionTitle("Contenido por defecto")
                Text("Tipo de contenido por defecto", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MediaFilter.entries.forEach { option ->
                        FilterChip(
                            selected = mediaFilter == option,
                            onClick = {
                                mediaFilter = option
                                container.settings.mediaFilter = option
                            },
                            label = { Text(option.label) },
                        )
                    }
                }
            }
        }

        item { GroupLabel(Icons.Default.Storage, "Almacenamiento y caché") }
        item {
            SectionCard {
                SectionTitle("Espacio y caché")
                Text(
                    text = "Ubicación: almacenamiento privado de la app. Otras aplicaciones no ven estos archivos.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val total = (usedBytes + freeBytes).coerceAtLeast(1L)
                ProgressBar(usedBytes.toFloat() / total)
                Text("Galería: ${formatBytes(usedBytes)} · Libre en el dispositivo: ${formatBytes(freeBytes)}", style = MaterialTheme.typography.bodyMedium)
                val appContext = coil3.compose.LocalPlatformContext.current
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            container.cache.clearAll(appContext)
                            message = "Caché limpiada. Las descargas y la galería no se han tocado."
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Limpiar caché de perfiles y miniaturas") }
                Text(
                    "Borra solo los datos guardados para ver perfiles más rápido. No borra archivos descargados.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item {
            SectionCard {
                SectionTitle("Creadores descargados")
                if (creators.isEmpty()) {
                    Text("No hay creadores descargados.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        items(creators, key = { it.creatorId }) { creator ->
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(creator.name.ifBlank { creator.username }, fontWeight = FontWeight.SemiBold)
                        Text(
                            "${plural(creator.imageCount, "foto", "fotos")} · ${plural(creator.videoCount, "vídeo", "vídeos")}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { confirm = Confirm.DeleteCreator(creator) }) {
                        Text("Eliminar", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        item {
            SectionCard {
                SectionTitle("Datos")
                AppOutlinedButton("Eliminar toda la galería", { confirm = Confirm.DeleteEverything }, Modifier.fillMaxWidth(), danger = true)
            }
        }

        item {
            Text(
                text = "OF Downloader ${BuildConfig.VERSION_NAME} · motor nativo Kotlin",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    val settingsPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)
    if (isWideLayout()) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            LazyColumn(Modifier.weight(0.5f).fillMaxHeight(), contentPadding = settingsPadding, verticalArrangement = Arrangement.spacedBy(12.dp), content = leadingItems)
            LazyColumn(Modifier.weight(0.5f).fillMaxHeight(), contentPadding = settingsPadding, verticalArrangement = Arrangement.spacedBy(12.dp), content = trailingItems)
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = settingsPadding,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            leadingItems()
            trailingItems()
        }
    }
    appPinFlow?.let { mode ->
        PinFlowDialog(
            container, mode, pinScope = AccessScope.APP,
            onDone = { text -> appPinFlow = null; message = text; appPin = container.access.isSetUp(AccessScope.APP) },
            onDismiss = { appPinFlow = null },
        )
    }
    if (askAppPinOff) {
        PinPromptDialog(
            container = container, pinScope = AccessScope.APP,
            title = "Desactivar la protección", subtitle = "Introduce tu PIN. La app dejará de pedirlo; tus archivos siguen cifrados.",
            onVerified = {
                askAppPinOff = false
                container.access.removeAppPinAuthorized()
                appPin = false
                biometricApp = false
                message = "Protección con PIN desactivada."
            },
            onDismiss = { askAppPinOff = false },
        )
    }
    pinFlow?.let { mode ->
        PinFlowDialog(
            container, mode,
            onDone = { text -> pinFlow = null; message = text; biometricGallery = container.access.biometricEnabled(AccessScope.GALLERY) },
            onDismiss = { pinFlow = null },
        )
    }
    askPin?.let { action ->
        PinPromptDialog(
            container = container,
            title = if (action == PinAction.REMOVE) "Quitar el PIN" else "Confirma tu PIN",
            subtitle = if (action == PinAction.REMOVE) "Se quitará el PIN. Tus archivos no se borran." else "Introduce tu PIN para continuar.",
            onVerified = {
                askPin = null
                if (action == PinAction.REMOVE) {
                    container.access.removeGalleryPinAuthorized()
                    biometricGallery = false
                    message = "PIN eliminado. La galería queda cerrada hasta que crees uno nuevo; tus archivos siguen en su sitio."
                } else {
                    recoveryDialog = true
                }
            },
            onDismiss = { askPin = null },
        )
    }
    if (recoveryDialog) {
        var question by remember { mutableStateOf(container.access.recoveryQuestion().orEmpty()) }
        var answer by remember { mutableStateOf("") }
        var problem by remember { mutableStateOf<String?>(null) }
        AppAlertDialog(
            onDismissRequest = { recoveryDialog = false },
            title = { Text("Recuperación del PIN") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Define una pregunta que solo tú sepas. Si olvidas el PIN, responderla te permite crear uno nuevo. La respuesta se guarda cifrada.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(question, { question = it }, label = { Text("Tu pregunta") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(answer, { answer = it }, label = { Text("Tu respuesta") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                    problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        if (container.access.setRecovery(question, answer.toCharArray())) {
                            recoveryDialog = false
                            message = "Pregunta de recuperación guardada."
                        } else problem = "Escribe una pregunta (4+ letras) y una respuesta (3+ letras)."
                    }
                }) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { recoveryDialog = false }) { Text("Cancelar") } },
        )
    }

    passwordDialog?.let { target ->
        val scopeFor = if (target == PasswordDialog.APP) AccessScope.APP else AccessScope.GALLERY
        val creating = !container.access.isSetUp(scopeFor)
        ChangePasswordDialog(
            title = when {
                creating && target == PasswordDialog.APP -> "Crear contraseña de acceso"
                creating -> "Crear contraseña de la galería"
                target == PasswordDialog.APP -> "Cambiar contraseña de acceso"
                else -> "Cambiar contraseña de la galería"
            },
            requireCurrent = !creating,
            onDismiss = { passwordDialog = null },
            onSubmit = { current, replacement ->
                if (creating) {
                    val error = createPassword(container, scopeFor, replacement)
                    if (error == null) {
                        message = if (scopeFor == AccessScope.APP) {
                            "Contraseña de acceso creada."
                        } else {
                            "Contraseña de la galería creada."
                        }
                    }
                    error
                } else {
                    val result = container.access.changePassword(
                        scopeFor,
                        current.toCharArray(),
                        replacement.toCharArray(),
                    )
                    when (result) {
                        AccessCheck.Granted -> {
                            message = "Contraseña actualizada."
                            null
                        }
                        is AccessCheck.Denied -> "La contraseña actual no es correcta."
                        is AccessCheck.LockedOut -> "Espera antes de volver a intentarlo."
                        AccessCheck.TooShort -> "Usa al menos ${AccessManager.MIN_PASSWORD_LENGTH} caracteres."
                        AccessCheck.NotSetUp -> "Todavía no hay contraseña configurada."
                    }
                }
            },
        )
    }

    confirm?.let { action ->
        val (title, body, label) = when (action) {
            Confirm.DeleteEverything -> Triple(
                "Eliminar toda la galería",
                "Se borrarán todos los archivos descargados de este dispositivo. No se puede deshacer.",
                "Eliminar todo",
            )
            Confirm.ClearSession -> Triple(
                "Eliminar la sesión",
                "Se olvidará la sesión de OnlyFans guardada en la app. Tus descargas, álbumes y favoritos no se tocan.",
                "Eliminar sesión",
            )
            is Confirm.DeleteCreator -> Triple(
                "Eliminar a ${action.creator.name.ifBlank { action.creator.username }}",
                "Se borrarán sus fotos y vídeos descargados. No se puede deshacer.",
                "Eliminar",
            )
        }
        AppAlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(title) },
            text = { Text(body) },
            confirmButton = {
                TextButton(onClick = {
                    val pending = action
                    confirm = null
                    scope.launch {
                        when (pending) {
                            Confirm.DeleteEverything -> {
                                container.gallery.deleteEverything()
                                message = "Galería eliminada."
                            }
                            Confirm.ClearSession -> {
                                container.session.remove()
                                message = "Sesión eliminada. La galería sigue intacta."
                            }
                            is Confirm.DeleteCreator -> {
                                container.gallery.deleteCreator(pending.creator.creatorId, pending.creator.username)
                                message = "Archivos de ${pending.creator.username} eliminados."
                            }
                        }
                    }
                }) {
                    Text(label, color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirm = null }) { Text("Cancelar") }
            },
        )
    }
}

/**
 * Crea una contraseña desde Ajustes. Devuelve el error a mostrar, o `null` si se guardó.
 * La de galería y la de acceso deben ser distintas entre sí.
 */
private suspend fun createPassword(container: AppContainer, scope: AccessScope, password: String): String? {
    if (scope == AccessScope.GALLERY && container.access.matchesStored(AccessScope.APP, password.toCharArray())) {
        return "La contraseña de la galería debe ser distinta de la de acceso."
    }
    if (scope == AccessScope.APP && container.access.isSetUp(AccessScope.GALLERY) &&
        container.access.matchesStored(AccessScope.GALLERY, password.toCharArray())
    ) {
        return "La contraseña de acceso debe ser distinta de la de la galería."
    }
    return when (container.access.setUp(scope, password.toCharArray())) {
        AccessCheck.Granted -> null
        AccessCheck.TooShort -> "Usa al menos ${AccessManager.MIN_PASSWORD_LENGTH} caracteres."
        else -> "No se pudo guardar la contraseña."
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, enabled: Boolean = true, onCheckedChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(text = label, modifier = Modifier.weight(1f))
        Switch(checked = checked, enabled = enabled, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ChangePasswordDialog(
    title: String,
    requireCurrent: Boolean,
    onDismiss: () -> Unit,
    onSubmit: suspend (current: String, replacement: String) -> String?,
) {
    val scope = rememberCoroutineScope()
    var current by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (requireCurrent) {
                    OutlinedTextField(
                        value = current,
                        onValueChange = { current = it },
                        label = { Text("Contraseña actual") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                OutlinedTextField(
                    value = replacement,
                    onValueChange = { replacement = it },
                    label = { Text("Contraseña nueva") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = repeat,
                    onValueChange = { repeat = it },
                    label = { Text("Repite la nueva") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let { Text(text = it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    if (replacement != repeat) {
                        error = "Las contraseñas nuevas no coinciden."
                        return@TextButton
                    }
                    scope.launch {
                        busy = true
                        val failure = onSubmit(current, replacement)
                        busy = false
                        if (failure == null) onDismiss() else error = failure
                    }
                },
            ) { Text("Guardar") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

private fun plural(n: Long, one: String, many: String): String = if (n == 1L) "1 $one" else "$n $many"

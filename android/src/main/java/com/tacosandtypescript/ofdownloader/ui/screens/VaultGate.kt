package com.tacosandtypescript.ofdownloader.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.tacosandtypescript.ofdownloader.AppContainer
import com.tacosandtypescript.ofdownloader.security.AccessCheck
import com.tacosandtypescript.ofdownloader.security.AccessManager
import com.tacosandtypescript.ofdownloader.security.AccessScope
import com.tacosandtypescript.ofdownloader.security.unlock.UnlockController
import com.tacosandtypescript.ofdownloader.security.unlock.UnlockResult
import com.tacosandtypescript.ofdownloader.security.unlock.UnlockStage
import com.tacosandtypescript.ofdownloader.ui.BiometricAuth
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Barrera de la bóveda: Galería, Descargas, álbumes, visor e importación comparten este mismo PIN.
 * [content] solo se compone con la bóveda desbloqueada; recibe una función para volver a bloquearla.
 * Si el estado de desbloqueo caduca (inactividad, salir de la app), vuelve a pedir el PIN.
 */
@Composable
fun VaultLocked(
    container: AppContainer,
    onSettings: () -> Unit,
    onCancel: (() -> Unit)? = null,
    content: @Composable (relock: () -> Unit) -> Unit,
) {
    if (!container.access.isSetUp(AccessScope.GALLERY)) {
        NoGalleryPassword(onSettings)
        return
    }
    var unlocked by remember { mutableStateOf(container.access.isGalleryUnlocked()) }
    LaunchedEffect(unlocked) {
        while (unlocked) {
            delay(2_000)
            if (!container.access.isGalleryUnlocked()) unlocked = false
        }
    }
    if (!unlocked) {
        VaultGate(container, onUnlocked = { unlocked = true }, onCancel = onCancel)
        return
    }
    content { container.access.lockGallery(); unlocked = false }
}

/** Teclado del PIN de la bóveda con las 4 etapas reales: verificar → desencriptar → preparar → acceso concedido. */
@Composable
internal fun VaultGate(container: AppContainer, onUnlocked: () -> Unit, onCancel: (() -> Unit)? = null) {
    val scope = rememberCoroutineScope()
    val activity = androidx.activity.compose.LocalActivity.current as? FragmentActivity
    var error by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var reset by remember { mutableIntStateOf(0) }
    var recover by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val unlock = remember { UnlockController() }
    val state by unlock.state.collectAsState()

    fun fail(text: String) { error = text; tick++; reset++ }

    fun check(pin: String) {
        scope.launch {
            val result = unlock.run(
                verify = { container.access.verify(AccessScope.GALLERY, pin.toCharArray()) },
                // Solo ahora, con el PIN de la bóveda validado, se recuperan las claves y se abre el índice.
                prepare = { onStep -> container.preparePrivateAccess(onStep) },
                grant = { ready ->
                    if (com.tacosandtypescript.ofdownloader.BuildConfig.DEBUG) android.util.Log.i("OFUnlock", "vault verify_ms=${ready.verifyMs} prepare_ms=${ready.prepareMs}")
                    delay(UnlockController.SUCCESS_TRANSITION_MS)
                    container.access.unlockGallery()
                    onUnlocked()
                },
            )
            if (result is UnlockResult.Rejected) when (val c = result.check) {
                is AccessCheck.Denied -> fail("PIN incorrecto. Intentos restantes: ${c.attemptsLeft}.")
                is AccessCheck.LockedOut -> fail("Demasiados intentos. Espera unos minutos.")
                else -> fail("No se pudo verificar el PIN.")
            }
        }
    }

    fun biometric() {
        val host = activity ?: return
        val cipher = container.access.prepareBiometricUnlock(AccessScope.GALLERY)
        if (cipher == null) { error = "La biometría ya no está disponible. Usa el PIN."; tick++; return }
        BiometricAuth.prompt(
            activity = host, title = "Abrir la bóveda privada", subtitle = "Confirma tu identidad", cipher = cipher,
            onSuccess = { authorized ->
                if (container.access.completeBiometricUnlock(AccessScope.GALLERY, authorized)) {
                    // La biometría solo es una comodidad: pasa por las mismas etapas reales de preparación.
                    scope.launch {
                        unlock.run(
                            verify = { AccessCheck.Granted },
                            prepare = { onStep -> container.preparePrivateAccess(onStep) },
                            grant = { delay(UnlockController.SUCCESS_TRANSITION_MS); container.access.unlockGallery(); onUnlocked() },
                        )
                    }
                } else { error = "No se pudo verificar la huella."; tick++ }
            },
            onError = { text -> if (text.isNotBlank()) note = text },
        )
    }

    val canUseBiometric = activity != null && container.access.biometricEnabled(AccessScope.GALLERY) && BiometricAuth.available(activity)

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PinPad(
                title = "Bóveda privada",
                subtitle = note ?: "Introduce el PIN de la bóveda (${AccessManager.PIN_LENGTH} dígitos)",
                error = error, errorTick = tick, resetKey = reset,
                busy = state.busy,
                onComplete = { pin -> check(pin) },
                leftAction = if (canUseBiometric) ({ BiometricKey(onClick = { biometric() }) }) else null,
            )
            TextButton(onClick = {
                if (container.access.hasRecovery()) recover = true
                else {
                    error = null
                    note = "No definiste una pregunta de recuperación, así que el PIN no se puede restablecer. Puedes crearla en Ajustes → Seguridad con la bóveda desbloqueada."
                }
            }) { Text("¿Olvidaste tu PIN?") }
            if (onCancel != null) TextButton(onClick = onCancel) { Text("Cancelar") }
        }
        AnimatedVisibility(
            visible = state.stage != UnlockStage.IDLE, enter = fadeIn(tween(120)), exit = fadeOut(tween(140)),
        ) {
            UnlockOverlay(
                stage = if (state.stage == UnlockStage.IDLE) UnlockStage.VERIFYING else state.stage,
                fraction = state.prepareFraction, onBack = { unlock.clearError() }, vault = true, step = state.done,
            )
        }
    }

    if (recover) {
        PinFlowDialog(
            container, PinMode.RECOVER,
            onDone = { message -> recover = false; error = null; note = message; reset++ },
            onDismiss = { recover = false },
        )
    }
}

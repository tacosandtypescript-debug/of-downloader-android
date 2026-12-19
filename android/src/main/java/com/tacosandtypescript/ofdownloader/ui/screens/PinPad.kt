package com.tacosandtypescript.ofdownloader.ui.screens

import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.runtime.State
import androidx.compose.runtime.rememberUpdatedState
import com.tacosandtypescript.ofdownloader.AppContainer
import com.tacosandtypescript.ofdownloader.security.AccessCheck
import com.tacosandtypescript.ofdownloader.security.AccessManager
import com.tacosandtypescript.ofdownloader.security.AccessScope
import com.tacosandtypescript.ofdownloader.ui.AppButton
import com.tacosandtypescript.ofdownloader.ui.AppOutlinedButton
import com.tacosandtypescript.ofdownloader.ui.pressScale
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Teclado de PIN de seis dígitos: círculos que se rellenan al instante, teclas que responden al tocar
 * (no al soltar), vibración suave y sacudida si el PIN es incorrecto. Cambiar [resetKey] vacía los círculos.
 *
 * Rendimiento: el PIN vive en un estado aislado que solo leen los círculos y la tecla de borrar, así una pulsación
 * no recompone el resto de la pantalla; no hay trabajo criptográfico en la pulsación (la verificación la hace quien
 * recibe [onComplete], fuera del hilo principal).
 */
@Composable
fun PinPad(
    title: String,
    subtitle: String?,
    error: String?,
    errorTick: Int,
    resetKey: Int,
    busy: Boolean,
    onComplete: (String) -> Unit,
    modifier: Modifier = Modifier,
    leftAction: (@Composable () -> Unit)? = null,
) {
    val pinState = remember(resetKey) { mutableStateOf("") }
    // Evita entradas duplicadas: tras el sexto dígito no se aceptan más pulsaciones hasta que se reinicie el teclado.
    val submitted = remember(resetKey) { booleanArrayOf(false) }
    val haptic = LocalHapticFeedback.current
    val currentBusy by rememberUpdatedState(busy)
    val currentComplete by rememberUpdatedState(onComplete)
    val shake = remember { Animatable(0f) }
    LaunchedEffect(errorTick) {
        if (errorTick > 0) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            for (target in listOf(-14f, 14f, -9f, 9f, -4f, 4f, 0f)) shake.animateTo(target, tween(38))
        }
    }

    fun press(digit: Char) {
        if (currentBusy || submitted[0]) return
        val current = pinState.value
        if (current.length >= AccessManager.PIN_LENGTH) return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val next = current + digit
        pinState.value = next
        if (next.length == AccessManager.PIN_LENGTH) {
            submitted[0] = true
            com.tacosandtypescript.ofdownloader.security.unlock.UnlockTrace.sixthDigit()
            currentComplete(next)
        }
    }

    // En horizontal el teclado no cabe a lo alto: título y puntos van a la izquierda y las teclas, más pequeñas, a la derecha.
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val landscape = config.screenWidthDp > config.screenHeightDp
    val keySize = if (landscape) ((config.screenHeightDp - 110) / 4 - 10).coerceIn(44, 76).dp else KEY_SIZE
    val keyGap = if (landscape) 10.dp else 14.dp
    val keyFont = if (landscape) 22.sp else 28.sp

    val header: @Composable () -> Unit = {
        Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        PinStatus(pinState, error, subtitle)
        PinDots(pinState) { shake.value }
    }
    val keypad: @Composable () -> Unit = {
        androidx.compose.runtime.CompositionLocalProvider(LocalKeySize provides keySize) {
            Column(verticalArrangement = Arrangement.spacedBy(keyGap), horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = if (landscape) 0.dp else 8.dp)) {
                listOf("123", "456", "789").forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(if (landscape) 16.dp else 22.dp)) {
                        row.forEach { digit -> KeyCircle(onPress = { press(digit) }) { Text(digit.toString(), fontSize = keyFont, fontWeight = FontWeight.Medium) } }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(if (landscape) 16.dp else 22.dp)) {
                    Box(Modifier.size(keySize), contentAlignment = Alignment.Center) { leftAction?.invoke() }
                    KeyCircle(onPress = { press('0') }) { Text("0", fontSize = keyFont, fontWeight = FontWeight.Medium) }
                    BackspaceKey(pinState) { if (!currentBusy && !submitted[0] && pinState.value.isNotEmpty()) pinState.value = pinState.value.dropLast(1) }
                }
            }
        }
    }
    val debugTouch = if (com.tacosandtypescript.ofdownloader.BuildConfig.DEBUG) Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                if (e.type == androidx.compose.ui.input.pointer.PointerEventType.Press) {
                    com.tacosandtypescript.ofdownloader.security.unlock.UnlockTrace.touch(e.changes[0].uptimeMillis)
                }
            }
        }
    } else Modifier

    if (landscape) {
        Row(
            modifier.fillMaxWidth().then(debugTouch),
            horizontalArrangement = Arrangement.spacedBy(48.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.widthIn(max = 320.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) { header() }
            keypad()
        }
    } else {
        Column(
            modifier.fillMaxWidth().then(debugTouch),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) { header(); keypad() }
    }
}

internal val LocalKeySize = androidx.compose.runtime.compositionLocalOf { 76.dp }

/** El aviso de error desaparece en cuanto el usuario empieza a escribir de nuevo. */
@Composable
private fun PinStatus(pinState: State<String>, error: String?, subtitle: String?) {
    val shownError = if (pinState.value.isEmpty()) error else null
    Text(
        shownError ?: subtitle.orEmpty(),
        style = MaterialTheme.typography.bodyMedium,
        color = if (shownError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 6.dp),
        minLines = 2,
    )
}

@Composable
private fun PinDots(pinState: State<String>, shakeOffset: () -> Float) {
    val count = pinState.value.length
    LaunchedEffect(count) {
        androidx.compose.runtime.withFrameNanos { }
        com.tacosandtypescript.ofdownloader.security.unlock.UnlockTrace.dotDrawn(count)
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier.offset { IntOffset(shakeOffset().dp.roundToPx(), 0) }.padding(vertical = 10.dp),
    ) {
        repeat(AccessManager.PIN_LENGTH) { index -> PinDot(filled = index < count) }
    }
}

/** El círculo se rellena en el mismo cuadro; solo el «pop» de escala es animado. */
@Composable
private fun PinDot(filled: Boolean) {
    val primary = MaterialTheme.colorScheme.primary
    val outline = MaterialTheme.colorScheme.outline
    val scale by animateFloatAsState(if (filled) 1.15f else 1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessHigh), label = "dotScale")
    Box(
        Modifier.size(15.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .drawBehind {
                if (filled) drawCircle(primary)
                drawCircle(if (filled) primary else outline, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
            },
    )
}

@Composable
private fun BackspaceKey(pinState: State<String>, onDelete: () -> Unit) {
    Box(
        Modifier.size(LocalKeySize.current).clip(CircleShape).clickable(role = Role.Button, onClick = onDelete),
        contentAlignment = Alignment.Center,
    ) {
        if (pinState.value.isNotEmpty()) Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "Borrar", modifier = Modifier.size(26.dp))
    }
}

private val Color_Transparent = androidx.compose.ui.graphics.Color.Transparent
private val KEY_SIZE = 76.dp

/** Tecla redonda: actúa en el instante del toque (no al soltar) y responde con una escala rápida. */
@Composable
private fun KeyCircle(onPress: () -> Unit, content: @Composable () -> Unit) {
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (pressed) 0.88f else 1f, spring(stiffness = Spring.StiffnessHigh), label = "keyScale")
    val base = MaterialTheme.colorScheme.surfaceContainerHigh
    val hot = MaterialTheme.colorScheme.surfaceContainerHighest
    val action by rememberUpdatedState(onPress)
    Box(
        modifier = Modifier
            .size(LocalKeySize.current)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .drawBehind { drawCircle(if (pressed) hot else base) }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    pressed = true
                    action()
                    waitForUpOrCancellation()
                    pressed = false
                }
            }
            .semantics(mergeDescendants = true) { role = Role.Button; onClick { action(); true } },
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
fun BiometricKey(onClick: () -> Unit) {
    Box(Modifier.size(KEY_SIZE).clip(CircleShape).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(Icons.Default.Fingerprint, contentDescription = "Usar huella o rostro", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
    }
}

enum class PinMode { CREATE, CHANGE, RECOVER }

private enum class Step { CURRENT, ANSWER, NEW, CONFIRM, QUESTION }

/**
 * Flujo a pantalla completa: crear PIN (con pregunta de recuperación opcional), cambiarlo o restablecerlo
 * respondiendo la pregunta de recuperación definida por el usuario.
 */
@Composable
fun PinFlowDialog(container: AppContainer, mode: PinMode, onDone: (String) -> Unit, onDismiss: () -> Unit, pinScope: AccessScope = AccessScope.GALLERY) {
    val access = container.access
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf(when (mode) { PinMode.CREATE -> Step.NEW; PinMode.CHANGE -> Step.CURRENT; PinMode.RECOVER -> Step.ANSWER }) }
    var currentPin by remember { mutableStateOf("") }
    var firstPin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var reset by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var question by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf("") }

    fun fail(message: String) { error = message; tick++; reset++ }
    fun describe(check: AccessCheck): String = when (check) {
        is AccessCheck.Denied -> "PIN incorrecto. Intentos restantes: ${check.attemptsLeft}."
        is AccessCheck.LockedOut -> "Demasiados intentos. Espera unos minutos."
        AccessCheck.TooShort -> "El PIN debe tener ${AccessManager.PIN_LENGTH} dígitos."
        AccessCheck.NotSetUp -> "Todavía no hay PIN configurado."
        AccessCheck.Granted -> ""
    }

    suspend fun finishPin(newPin: String) {
        val check = when (mode) {
            PinMode.CHANGE -> access.changePassword(pinScope, currentPin.toCharArray(), newPin.toCharArray())
            else -> access.setUp(pinScope, newPin.toCharArray())
        }
        if (check is AccessCheck.Granted) {
            currentPin = ""
            if (mode == PinMode.CREATE && pinScope == AccessScope.GALLERY) {
                step = Step.QUESTION
                error = null
            } else {
                onDone(when { mode == PinMode.CHANGE -> "PIN actualizado."; mode == PinMode.CREATE -> "Protección con PIN activada."; else -> "PIN restablecido. Ya puedes abrir la galería." })
            }
        } else {
            fail(describe(check))
            step = Step.NEW
        }
    }

    Dialog(onDismissRequest = {}, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false, securePolicy = androidx.compose.ui.window.SecureFlagPolicy.SecureOn)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth()) { TextButton(onClick = onDismiss) { Text("Cancelar") } }
                Box(Modifier.padding(top = 12.dp))
                when (step) {
                    Step.CURRENT -> PinPad(
                        "PIN actual", "Introduce tu PIN para continuar", error, tick, reset, busy,
                        onComplete = { pin ->
                            scope.launch {
                                busy = true
                                val check = access.verify(pinScope, pin.toCharArray())
                                busy = false
                                if (check is AccessCheck.Granted) { currentPin = pin; error = null; reset++; step = Step.NEW }
                                else fail(describe(check))
                            }
                        },
                    )
                    Step.ANSWER -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                        Text("Recuperar el PIN", style = MaterialTheme.typography.headlineSmall)
                        Text(access.recoveryQuestion().orEmpty(), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                        OutlinedTextField(
                            answer, { answer = it }, label = { Text("Tu respuesta") }, singleLine = true,
                            visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
                        )
                        error?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
                        AppButton("Continuar", {
                            scope.launch {
                                busy = true
                                val check = access.verifyRecovery(answer.toCharArray())
                                busy = false
                                answer = ""
                                if (check is AccessCheck.Granted) { error = null; reset++; step = Step.NEW } else error = describe(check).replace("PIN", "respuesta")
                            }
                        }, Modifier.fillMaxWidth(), enabled = !busy && answer.isNotBlank())
                    }
                    Step.NEW -> PinPad(
                        when (mode) { PinMode.CREATE -> "Crea tu PIN"; PinMode.CHANGE -> "Nuevo PIN"; PinMode.RECOVER -> "Nuevo PIN" },
                        if (pinScope == AccessScope.APP) "Elige ${AccessManager.PIN_LENGTH} dígitos para proteger la app" else "Elige ${AccessManager.PIN_LENGTH} dígitos para abrir la galería privada", error, tick, reset, busy,
                        onComplete = { pin -> firstPin = pin; error = null; reset++; step = Step.CONFIRM },
                    )
                    Step.CONFIRM -> PinPad(
                        "Confirma el PIN", "Vuelve a introducir el mismo PIN", error, tick, reset, busy,
                        onComplete = { pin ->
                            if (pin != firstPin) {
                                firstPin = ""
                                fail("Los PIN no coinciden. Empieza de nuevo.")
                                step = Step.NEW
                            } else {
                                scope.launch { busy = true; finishPin(pin); busy = false }
                            }
                        },
                    )
                    Step.QUESTION -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("PIN creado", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                        Text(
                            "Define tu propia pregunta de recuperación para poder restablecer el PIN si lo olvidas. Elige algo que solo tú sepas. " +
                                "Sin ella, un PIN olvidado no se puede recuperar. La respuesta se guarda cifrada y nunca en texto.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedTextField(question, { question = it }, label = { Text("Tu pregunta") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(
                            answer, { answer = it }, label = { Text("Tu respuesta") }, singleLine = true,
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Text),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        AppButton("Guardar recuperación", {
                            scope.launch {
                                if (access.setRecovery(question, answer.toCharArray())) onDone("PIN creado con recuperación.")
                                else error = "Escribe una pregunta (4+ letras) y una respuesta (3+ letras)."
                            }
                        }, Modifier.fillMaxWidth(), enabled = question.isNotBlank() && answer.isNotBlank())
                        AppOutlinedButton("Omitir por ahora", { onDone("PIN creado. No definiste recuperación.") }, Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

/** Pide el PIN en un diálogo a pantalla completa (por ejemplo antes de compartir). */
@Composable
fun PinPromptDialog(container: AppContainer, title: String, subtitle: String, onVerified: () -> Unit, onDismiss: () -> Unit, extra: (@Composable () -> Unit)? = null, pinScope: AccessScope = AccessScope.GALLERY) {
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var reset by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, securePolicy = androidx.compose.ui.window.SecureFlagPolicy.SecureOn)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth()) { TextButton(onClick = onDismiss) { Text("Cancelar") } }
                PinPad(title, subtitle, error, tick, reset, busy, onComplete = { pin ->
                    scope.launch {
                        busy = true
                        val check = container.access.verify(pinScope, pin.toCharArray())
                        busy = false
                        if (check is AccessCheck.Granted) onVerified()
                        else {
                            error = when (check) {
                                is AccessCheck.Denied -> "PIN incorrecto. Intentos restantes: ${check.attemptsLeft}."
                                is AccessCheck.LockedOut -> "Demasiados intentos. Espera unos minutos."
                                else -> "No se pudo verificar el PIN."
                            }
                            tick++; reset++
                        }
                    }
                })
                extra?.invoke()
            }
        }
    }
}

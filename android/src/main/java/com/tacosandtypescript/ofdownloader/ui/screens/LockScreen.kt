package com.tacosandtypescript.ofdownloader.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.tacosandtypescript.ofdownloader.AppContainer
import com.tacosandtypescript.ofdownloader.OfDownloaderApp
import com.tacosandtypescript.ofdownloader.security.AccessCheck
import com.tacosandtypescript.ofdownloader.security.AccessScope
import com.tacosandtypescript.ofdownloader.ui.BiometricAuth
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import com.tacosandtypescript.ofdownloader.BuildConfig
import com.tacosandtypescript.ofdownloader.security.unlock.UnlockController
import com.tacosandtypescript.ofdownloader.security.unlock.UnlockResult
import com.tacosandtypescript.ofdownloader.security.unlock.UnlockStage
import kotlinx.coroutines.delay
import androidx.compose.ui.draw.drawBehind
import com.tacosandtypescript.ofdownloader.ui.appear
import com.tacosandtypescript.ofdownloader.ui.rememberAmbientPhase
import com.tacosandtypescript.ofdownloader.ui.theme.Palette
import kotlinx.coroutines.launch

private val LockBackground = Color(0xFF060608)
/** Progreso máximo mientras el dedo arrastra la cortina; el resto se completa al soltar. */
private const val DRAG_MAX_LIVE = 0.97f
private val LockMuted = Color(0xFF8B8B97)

/**
 * Pantalla de bloqueo discreta: solo un candado, «Contenido protegido» y «Desliza hacia arriba».
 * No muestra nombre, logotipo ni información de la app. Al deslizar hacia arriba la cortina sube como
 * una ventana y aparece el teclado de PIN. Un PIN incorrecto muestra únicamente «Contraseña incorrecta».
 */
@Composable
fun LockScreen(container: AppContainer, activity: FragmentActivity) {
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    var error by remember { mutableStateOf<String?>(null) }
    var errorTick by remember { mutableIntStateOf(0) }
    var resetKey by remember { mutableIntStateOf(0) }
    val unlock = remember { UnlockController() }
    val unlockState by unlock.state.collectAsState()
    // La capa de desbloqueo solo aparece si el proceso tarda más de un instante (evita parpadeos).
    var pastThreshold by remember { mutableStateOf(false) }
    var displayStage by remember { mutableStateOf(UnlockStage.VERIFYING) }
    val overlayShown = unlockState.stage != UnlockStage.IDLE && (pastThreshold || unlockState.stage == UnlockStage.ERROR)
    val biometricAvailable = container.access.biometricEnabled(AccessScope.APP) && BiometricAuth.available(activity)

    fun wrong() {
        error = "Contraseña incorrecta"
        errorTick++
        resetKey++
    }

    fun unlocked() {
        com.tacosandtypescript.ofdownloader.security.unlock.UnlockTrace.mark("unlock_called")
        container.intrusion.onUnlocked()
        container.access.unlockApp()
    }

    /**
     * Desbloqueo real en tres etapas: verificar PIN (PBKDF2), preparar la bóveda (claves e índice) y entrar.
     * Un único proceso a la vez: el controlador rechaza cualquier petición mientras hay otra en curso.
     */
    fun check(pin: String) {
        scope.launch {
            val result = unlock.run(
                verify = {
                    com.tacosandtypescript.ofdownloader.security.unlock.UnlockTrace.mark("verify_start")
                    container.access.verify(AccessScope.APP, pin.toCharArray()).also { com.tacosandtypescript.ofdownloader.security.unlock.UnlockTrace.mark("verify_end") }
                },
                // El PIN de inicio NO abre la bóveda: no se recuperan claves ni se descifra nada aquí (eso lo hace el PIN de la bóveda).
                prepare = { _ -> com.tacosandtypescript.ofdownloader.security.unlock.UnlockTrace.mark("prepare_end") },
                grant = { ready ->
                    if (BuildConfig.DEBUG) android.util.Log.i("OFUnlock", "verify_ms=${ready.verifyMs} prepare_ms=${ready.prepareMs}")
                    // Si la comprobación fue casi instantánea no se muestra la confirmación.
                    if (ready.operationsMs >= UnlockController.SHOW_AFTER_MS) delay(UnlockController.SUCCESS_TRANSITION_MS)
                    unlocked()
                },
            )
            when (result) {
                is UnlockResult.Rejected -> when (result.check) {
                    is AccessCheck.Denied -> {
                        wrong()
                        // El registro y la foto no bloquean la interfaz: se hacen en segundo plano.
                        (activity.application as OfDownloaderApp).launchBackground { container.intrusion.onFailedAttempt() }
                    }
                    // Espera por demasiados fallos: no se revela nada más, ni se cuenta como intento nuevo.
                    else -> wrong()
                }
                UnlockResult.Granted, UnlockResult.InProgress, UnlockResult.Failed -> Unit
            }
        }
    }

    // Retrasa la capa de desbloqueo: si el proceso acaba antes del umbral, nunca aparece.
    LaunchedEffect(unlockState.stage) {
        when (unlockState.stage) {
            UnlockStage.IDLE -> pastThreshold = false
            UnlockStage.ERROR -> pastThreshold = true
            else -> if (!pastThreshold) {
                delay(UnlockController.SHOW_AFTER_MS)
                pastThreshold = true
            }
        }
    }
    LaunchedEffect(unlockState.stage) {
        if (unlockState.stage != UnlockStage.IDLE) displayStage = unlockState.stage
    }

    fun useBiometric() {
        val cipher = container.access.prepareBiometricUnlock(AccessScope.APP) ?: return
        BiometricAuth.prompt(
            activity = activity,
            title = "Desbloquear",
            subtitle = "Confirma tu identidad",
            cipher = cipher,
            onSuccess = { authorized -> if (container.access.completeBiometricUnlock(AccessScope.APP, authorized)) unlocked() },
            onError = { },
        )
    }

    // Con el teclado visible, «atrás» vuelve a la cortina en lugar de salir.
    BackHandler(enabled = overlayShown || progress.value > 0.5f) {
        if (overlayShown) {
            // Durante la verificación o la preparación «atrás» no interrumpe el proceso; tras un error vuelve al teclado.
            if (unlockState.stage == UnlockStage.ERROR) unlock.clearError()
        } else scope.launch { progress.animateTo(0f, tween(320, easing = FastOutSlowInEasing)); error = null; resetKey++ }
    }

    androidx.compose.material3.Surface(Modifier.fillMaxSize(), color = LockBackground, contentColor = Color(0xFFE6E6EC)) {
    BoxWithConstraints(Modifier.fillMaxSize().background(LockBackground)) {
        val heightPx = with(androidx.compose.ui.platform.LocalDensity.current) { maxHeight.toPx() }
        // Siempre la altura actual: el gesto de abajo se crea una vez y debe leer la altura tras girar el teléfono.
        val currentHeightPx by rememberUpdatedState(heightPx)
        val p = progress.value
        val lightPhase by rememberAmbientPhase(16_000, fps = 15, maxRunMs = 15_000L)

        // Capa del teclado: aparece por debajo mientras la cortina sube.
        if (p > 0.01f) {
            Box(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                    .graphicsLayer { alpha = ((p - 0.15f) / 0.85f).coerceIn(0f, 1f); translationY = (1f - p) * heightPx * 0.12f; scaleX = 0.96f + 0.04f * p; scaleY = 0.96f + 0.04f * p },
                contentAlignment = Alignment.Center,
            ) {
                PinPad(
                    title = "Contenido protegido",
                    subtitle = null,
                    error = error,
                    errorTick = errorTick,
                    resetKey = resetKey,
                    busy = unlockState.busy,
                    onComplete = { check(it) },
                    leftAction = if (biometricAvailable) ({ BiometricKey { useBiometric() } }) else null,
                )
            }
        }

        // Cortina: sube como una ventana, siguiendo el dedo.
        if (p < 0.99f) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { translationY = -p * heightPx; alpha = 1f - (p * 0.6f) }
                    .background(LockBackground)
                    .drawBehind {
                        // Luz violeta muy tenue que respira detrás del candado: sin nombre ni logotipo.
                        val t = lightPhase
                        val c = Offset(size.width * 0.5f, size.height * (0.46f + 0.02f * kotlin.math.sin(t * 6.2832f)))
                        val r = size.minDimension * (0.62f + 0.05f * kotlin.math.cos(t * 6.2832f))
                        drawCircle(Brush.radialGradient(listOf(Palette.Accent.copy(alpha = 0.16f), Color.Transparent), center = c, radius = r), radius = r, center = c)
                        for (i in 0 until 10) {
                            val x = ((i * 0.618f) % 1f) * size.width
                            val y = ((((i * 0.381f + 0.2f) - t * 0.3f) % 1f) + 1f) % 1f * size.height
                            drawCircle(Palette.Accent.copy(alpha = 0.07f + 0.02f * (i % 3)), radius = (1.2f + (i % 3) * 0.6f).dp.toPx(), center = Offset(x, y))
                        }
                    }
                    // Un toque también abre el teclado (ratón, accesibilidad o espejo de pantalla).
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { scope.launch { progress.animateTo(1f, tween(380, easing = FastOutSlowInEasing)) } },
                        )
                    }
                    .pointerInput(Unit) {
                        var drag = 0f
                        detectVerticalDragGestures(
                            onDragStart = { drag = 0f },
                            onDragEnd = {
                                scope.launch {
                                    if (progress.value > 0.1f) progress.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
                                    else progress.animateTo(0f, tween(260))
                                }
                            },
                            onDragCancel = { scope.launch { progress.animateTo(0f, tween(260)) } },
                            onVerticalDrag = { change, amount ->
                                change.consume()
                                drag += amount
                                // Nunca llega a 1 mientras el dedo está abajo: al completarse, la cortina dejaba de componerse
                                // a mitad del gesto, Compose cancelaba el arrastre y la cortina volvía a su sitio (sobre todo en horizontal).
                                // La apertura completa se hace al soltar.
                                val target = (-drag / (currentHeightPx * 0.55f)).coerceIn(0f, DRAG_MAX_LIVE)
                                scope.launch { progress.snapTo(target) }
                            },
                        )
                    },
            ) {
                // Borde inferior luminoso, como el canto de una persiana que se levanta.
                Box(
                    Modifier.align(Alignment.BottomCenter).fillMaxSize().padding(top = 0.dp)
                        .background(Brush.verticalGradient(0.9f to Color.Transparent, 1f to Color(0x1AFFFFFF))),
                )
                Column(
                    Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = Palette.Accent.copy(alpha = 0.85f), modifier = Modifier.size(30.dp).appear(0, rise = 18))
                    Text("Contenido protegido", color = Color(0xFFE6E6EC), fontSize = 18.sp, textAlign = TextAlign.Center, modifier = Modifier.appear(1, rise = 18))
                }
                SwipeHint(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 56.dp).appear(3, rise = 24))
            }
        }

        // Etapas del desbloqueo: encima de todo, con fundido, solo si el proceso dura más de un instante.
        AnimatedVisibility(
            visible = overlayShown,
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(140)),
        ) {
            UnlockOverlay(
                stage = displayStage,
                fraction = unlockState.prepareFraction,
                onBack = { unlock.clearError() },
            )
        }
    }

    }

    LaunchedEffect(Unit) { progress.snapTo(0f) }
}

@Composable
private fun SwipeHint(modifier: Modifier) {
    val transition = rememberInfiniteTransition(label = "hint")
    val bob by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "bob")
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Icon(
            Icons.Default.KeyboardArrowUp, contentDescription = null, tint = LockMuted,
            modifier = Modifier.size(30.dp).graphicsLayer { translationY = -bob * 14.dp.toPx() }.alpha(0.35f + 0.65f * (1f - bob)),
        )
        Text("Desliza hacia arriba", color = LockMuted, fontSize = 14.sp)
    }
}

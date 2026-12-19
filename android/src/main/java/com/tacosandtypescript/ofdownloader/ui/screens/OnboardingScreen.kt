package com.tacosandtypescript.ofdownloader.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.tacosandtypescript.ofdownloader.AppContainer
import com.tacosandtypescript.ofdownloader.auth.SessionStatus
import com.tacosandtypescript.ofdownloader.security.AccessScope
import com.tacosandtypescript.ofdownloader.ui.AppButton
import com.tacosandtypescript.ofdownloader.ui.AppOutlinedButton
import com.tacosandtypescript.ofdownloader.ui.theme.Palette

private const val STEPS = 4

/**
 * Asistente de primera ejecución: bienvenida → PIN → sesión (opcional) → listo.
 * Reutiliza el flujo de PIN y la importación/verificación de sesión que ya existen; no guarda nada nuevo
 * por su cuenta, no muestra valores secretos y no toca descargas ni galería.
 */
@Composable
fun OnboardingScreen(container: AppContainer, onFinished: () -> Unit) {
    // Solo el número de paso; ningún secreto entra en el estado guardado.
    var step by rememberSaveable { mutableIntStateOf(0) }
    var pinDialog by remember { mutableStateOf(false) }
    var pinMessage by remember { mutableStateOf<String?>(null) }
    var pinDone by remember { mutableStateOf(container.access.isSetUp(AccessScope.APP)) }
    val sessionInfo by container.session.info.collectAsState()

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(STEPS) { i ->
                    Box(
                        Modifier.weight(1f).height(4.dp).clip(CircleShape)
                            .background(if (i <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                    )
                }
            }
            Text("Paso ${step + 1} de $STEPS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))

            AnimatedContent(
                targetState = step, modifier = Modifier.weight(1f),
                transitionSpec = {
                    (slideInHorizontally { it / 4 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 4 } + fadeOut())
                },
                label = "onboarding",
            ) { current ->
                when (current) {
                    0 -> StepPage(Icons.Default.VerifiedUser, "Bienvenido", "Tu centro multimedia privado. Vamos a dejarlo listo en un minuto.") {
                        Bullet("Tus archivos se guardan cifrados en este teléfono.")
                        Bullet("La app se protege con un PIN que solo tú conoces.")
                        Bullet("Si quieres, conectas tu cuenta de OnlyFans con un archivo de sesión.")
                    }
                    1 -> StepPage(Icons.Default.Lock, "Crea tu PIN", "Protege la entrada a la app con un PIN de ${com.tacosandtypescript.ofdownloader.security.AccessManager.PIN_LENGTH} dígitos.") {
                        if (pinDone) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(Icons.Default.CheckCircle, null, tint = Palette.Success)
                                Text(pinMessage ?: "PIN creado.", style = MaterialTheme.typography.titleSmall)
                            }
                        } else {
                            Text(
                                "No se guarda el PIN, solo una huella protegida. Si lo olvidas no hay recuperación: tendrías que reinstalar la app.",
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            AppButton("Crear PIN", { pinDialog = true }, Modifier.fillMaxWidth(), icon = Icons.Default.Lock)
                        }
                    }
                    2 -> Column(Modifier.fillMaxSize()) {
                        Text("Conecta tu cuenta", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "Es opcional: puedes hacerlo luego en Ajustes. La sesión se guarda cifrada y se comprueba con OnlyFans.",
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
                        )
                        Box(Modifier.weight(1f)) { ConnectScreen(container, onDone = {}, embedded = true) }
                    }
                    else -> StepPage(Icons.Default.CheckCircle, "Todo listo", "Resumen de tu configuración.") {
                        SummaryRow("PIN de la app", if (pinDone) "Activo" else "No creado")
                        SummaryRow(
                            "Sesión de OnlyFans",
                            when (sessionInfo.status) {
                                SessionStatus.NONE -> "Sin conectar (puedes hacerlo en Ajustes)"
                                SessionStatus.VALID -> "Conectada y verificada"
                                SessionStatus.PENDING -> "Guardada, pendiente de verificar"
                                else -> "Guardada, con aviso: ${sessionInfo.message}"
                            },
                        )
                        Text(
                            "Este asistente no volverá a aparecer.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                when (step) {
                    0 -> AppButton("Empezar", { step = 1 }, Modifier.fillMaxWidth())
                    1 -> AppButton("Continuar", { step = 2 }, Modifier.fillMaxWidth(), enabled = pinDone)
                    2 -> {
                        val connected = sessionInfo.status != SessionStatus.NONE
                        AppButton(if (connected) "Continuar" else "Omitir por ahora", { step = 3 }, Modifier.fillMaxWidth())
                    }
                    else -> AppButton("Entrar a la aplicación", onFinished, Modifier.fillMaxWidth())
                }
                if (step in 1..3) TextButton(onClick = { step -= 1 }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Atrás") }
            }
        }
    }

    if (pinDialog) {
        PinFlowDialog(
            container = container, mode = PinMode.CREATE, pinScope = AccessScope.APP,
            onDone = { message -> pinDialog = false; pinDone = true; pinMessage = message },
            onDismiss = { pinDialog = false },
        )
    }
}

@Composable
private fun StepPage(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        Box(Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
        }
        Text(title, style = MaterialTheme.typography.headlineMedium)
        Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        content()
    }
}

@Composable
private fun Bullet(text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        Icon(Icons.Default.CheckCircle, null, tint = Palette.Success, modifier = Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleSmall)
    }
}

package com.tacosandtypescript.ofdownloader.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.tacosandtypescript.ofdownloader.AppContainer
import com.tacosandtypescript.ofdownloader.security.AccessCheck
import com.tacosandtypescript.ofdownloader.security.AccessScope
import com.tacosandtypescript.ofdownloader.ui.BiometricAuth
import kotlinx.coroutines.launch

/**
 * Pide de nuevo el PIN (o la biometría) de la galería antes de compartir contenido protegido.
 * Usa el mismo control de intentos y bloqueo que el desbloqueo de la galería.
 */
@Composable
fun ShareAuthDialog(container: AppContainer, count: Int, onAuthorized: () -> Unit, onDismiss: () -> Unit) {
    val activity = androidx.activity.compose.LocalActivity.current as? FragmentActivity
    var note by remember { mutableStateOf<String?>(null) }
    PinPromptDialog(
        container = container,
        title = "Confirmar para compartir",
        subtitle = note ?: "Vas a sacar $count ${if (count == 1) "archivo" else "archivos"} de la galería privada. Introduce tu PIN.",
        onVerified = onAuthorized,
        onDismiss = onDismiss,
        extra = {
            if (activity != null && container.access.biometricEnabled(AccessScope.GALLERY) && BiometricAuth.available(activity)) {
                androidx.compose.material3.TextButton(onClick = {
                    val cipher = container.access.prepareBiometricUnlock(AccessScope.GALLERY)
                    if (cipher == null) {
                        note = "La biometría ya no está disponible. Usa el PIN."
                    } else {
                        BiometricAuth.prompt(
                            activity = activity,
                            title = "Compartir desde la galería",
                            subtitle = "Confirma tu identidad",
                            cipher = cipher,
                            onSuccess = { authorized ->
                                if (container.access.completeBiometricUnlock(AccessScope.GALLERY, authorized)) onAuthorized()
                                else note = "No se pudo verificar la huella."
                            },
                            onError = { text -> if (text.isNotBlank()) note = text },
                        )
                    }
                }) { Text("Usar huella o rostro") }
            }
        },
    )
}

package com.tacosandtypescript.ofdownloader

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.net.Uri
import android.os.Bundle
import androidx.core.content.IntentCompat
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import com.tacosandtypescript.ofdownloader.ui.AppRoot
import com.tacosandtypescript.ofdownloader.ui.theme.OfDownloaderTheme

/** FragmentActivity es necesaria para BiometricPrompt. */
class MainActivity : FragmentActivity() {
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            (application as OfDownloaderApp).container.access.onScreenOff()
        }
    }

    // Salir (inicio, recientes, otra app): bloqueo inmediato, sin esperar al ciclo de vida del proceso.
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) (application as OfDownloaderApp).container.access.onBackgrounded()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenOff) }
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Siempre activo (también en depuración): sin capturas, sin grabación y tarjeta negra en «recientes».
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        // Tarjeta neutra en «recientes»: fondo y color principal negros, sin icono ni vista previa.
        if (Build.VERSION.SDK_INT >= 33) {
            setTaskDescription(android.app.ActivityManager.TaskDescription.Builder().setBackgroundColor(android.graphics.Color.BLACK).setPrimaryColor(android.graphics.Color.BLACK).build())
        }
        // Apagar la pantalla o bloquear el teléfono cuenta como salir de la app.
        androidx.core.content.ContextCompat.registerReceiver(this, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleShare(intent)
        val container = (application as OfDownloaderApp).container
        setContent {
            OfDownloaderTheme {
                AppRoot(container = container, activity = this)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    /**
     * Recibe archivos de «Compartir» (ACTION_SEND / ACTION_SEND_MULTIPLE). Solo se aceptan URI `content://`
     * con permiso temporal de lectura; las rutas `file://` se rechazan. Nada se lee hasta que el usuario
     * desbloquea la app y confirma en la pantalla de importación.
     */
    private fun handleShare(intent: Intent?) {
        if (intent == null) return
        val found: List<Uri> = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            else -> return
        }.ifEmpty {
            val clip = intent.clipData
            if (clip == null) emptyList() else (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
        }
        val uris = found.filter { it.scheme == "content" }.distinct()
        // El intent se consume: una recreación de la actividad no vuelve a importar.
        setIntent(Intent())
        if (uris.isNotEmpty()) (application as OfDownloaderApp).container.pendingImport.value = uris
    }
}

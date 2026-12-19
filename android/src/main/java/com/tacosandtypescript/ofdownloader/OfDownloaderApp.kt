package com.tacosandtypescript.ofdownloader

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class OfDownloaderApp : Application(), coil3.SingletonImageLoader.Factory {
    /** Sin caché de disco: las vistas previas remotas no se guardan en claro en `cache/`. Solo memoria. */
    override fun newImageLoader(context: coil3.PlatformContext): coil3.ImageLoader =
        coil3.ImageLoader.Builder(context).diskCache(null).build()

    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        createNotificationChannels()
        // Al bloquear la app se vacían la caché de interfaz y la de contenido descifrado (miniaturas e imágenes en RAM).
        appScope.launch {
            container.access.appUnlocked.collect { unlocked ->
                if (!unlocked) { container.uiCache.clear(); container.mediaVault.clearMemoryCaches() }
            }
        }

        ProcessLifecycleOwner.get().lifecycle.addObserver(LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    container.access.onForegrounded()
                    // Copias temporales de envíos anteriores: se borran pasados unos minutos.
                    appScope.launch { runCatching { com.tacosandtypescript.ofdownloader.share.ShareHelper.cleanup(this@OfDownloaderApp, 5 * 60_000L) } }
                }
                Lifecycle.Event.ON_STOP -> {
                    container.access.onBackgrounded()
                    if (!container.access.isGalleryUnlocked()) container.mediaVault.clearMemoryCaches()
                }
                else -> Unit
            }
        })

        // Descargas que quedaron en curso tras cerrar la app pasan a "pausadas".
        appScope.launch { container.downloads.reconcile() }
        // Cifra y verifica los medios que quedaron en claro de versiones anteriores.
        appScope.launch {
            // Restos de la antigua caché de disco de imágenes (en claro): se eliminan.
            runCatching { java.io.File(cacheDir, "coil3_disk_cache").deleteRecursively() }
            runCatching { com.tacosandtypescript.ofdownloader.share.ShareHelper.cleanup(this@OfDownloaderApp, 0L) }
            runCatching { container.migration.run() }
        }
    }

    /** Trabajo que debe terminar aunque la pantalla de bloqueo cambie (registro de intentos, foto). */
    fun launchBackground(block: suspend () -> Unit) {
        appScope.launch { runCatching { block() } }
    }

    private fun createNotificationChannels() {
        val channel = NotificationChannel(
            DOWNLOADS_CHANNEL,
            getString(R.string.channel_downloads),
            NotificationManager.IMPORTANCE_LOW,
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        const val DOWNLOADS_CHANNEL = "downloads"
    }
}

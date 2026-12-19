package com.tacosandtypescript.ofdownloader

import android.content.Context
import com.tacosandtypescript.ofdownloader.auth.SessionStore
import com.tacosandtypescript.ofdownloader.data.AppDatabase
import com.tacosandtypescript.ofdownloader.engine.DownloadManager
import com.tacosandtypescript.ofdownloader.engine.SigningRulesStore
import com.tacosandtypescript.ofdownloader.gallery.GalleryRepository
import com.tacosandtypescript.ofdownloader.security.AccessManager
import com.tacosandtypescript.ofdownloader.security.SecureVault
import com.tacosandtypescript.ofdownloader.settings.SettingsStore
import java.io.File

/** Dependencias compartidas de la app (composición manual, sin framework de inyección). */
class AppContainer(context: Context) {
    private val appContext: Context = context.applicationContext

    val settings = SettingsStore(appContext)
    val vault = SecureVault(appContext)
    val access = AccessManager(appContext, vault, settings)
    private val sessionStore = SessionStore(vault)

    init {
        // Restos de la antigua cuenta de Google: ya no existe esa función.
        vault.removeSecret("google_account_email")
    }

    val database: AppDatabase = AppDatabase.create(appContext)

    /** Medios privados y cifrados (AES-256-GCM): almacenamiento interno de la app, fuera de MediaStore. */
    val mediaVault = com.tacosandtypescript.ofdownloader.storage.MediaVault(appContext, vault).also {
        com.tacosandtypescript.ofdownloader.storage.MediaVault.current = it
    }

    /** Carpeta antigua con medios en claro: solo existe hasta que se migra. */
    val legacyMediaRoot: File = File(appContext.filesDir, "media")
    val gallery = GalleryRepository(database, mediaVault)
    val migration = com.tacosandtypescript.ofdownloader.storage.LegacyMigration(appContext, database, mediaVault, legacyMediaRoot)
    /** Detección de intrusos: registro y fotos cifrados en `filesDir/security`. */
    val intrusion = com.tacosandtypescript.ofdownloader.storage.KeystoreDekWrapper(vault).let { wrapper ->
        com.tacosandtypescript.ofdownloader.security.IntrusionManager(
            settings, com.tacosandtypescript.ofdownloader.security.PrefsStreakStore(appContext),
            com.tacosandtypescript.ofdownloader.security.IntrusionLog(File(appContext.filesDir, "security"), wrapper),
            com.tacosandtypescript.ofdownloader.security.IntruderCamera(appContext),
            wrapper,
        )
    }
    val cache = com.tacosandtypescript.ofdownloader.cache.CreatorCache(database)
    val rules = SigningRulesStore(File(File(appContext.filesDir, "engine"), "dynamic-rules.json"))
    val session = com.tacosandtypescript.ofdownloader.auth.SessionManager(appContext, sessionStore, rules)
    val downloads = DownloadManager(appContext, database)

    /** Importación desde «Compartir» de otras apps: archivos recibidos pendientes de confirmar (en memoria). */
    /** Caché en memoria de datos de la API y cifras de pantalla (se vacía al bloquear la app). */
    val uiCache = com.tacosandtypescript.ofdownloader.ui.UiCache()

    val pendingImport = kotlinx.coroutines.flow.MutableStateFlow<List<android.net.Uri>?>(null)
    val importer = com.tacosandtypescript.ofdownloader.imports.ImportManager(appContext, mediaVault, database)

    /** Descargador rápido: su propia base de datos y su propia cola, separadas de las descargas de creadores. */
    /** Intentos y usos de las transferencias por QR (solo identificadores y contadores, nunca datos de sesión). */
    val qrGuard = com.tacosandtypescript.ofdownloader.qrtransfer.QrTransferGuard(
        com.tacosandtypescript.ofdownloader.qrtransfer.SharedPrefsQrRegistry(appContext),
    )

    val quick = com.tacosandtypescript.ofdownloader.quick.QuickDownloadManager(
        database, mediaVault, com.tacosandtypescript.ofdownloader.quick.QuickDatabase.create(appContext),
    )

    /**
     * Preparación local tras verificar el PIN: recuperar la clave de nombres, probar la cadena de claves del
     * Keystore y abrir el índice. Coste independiente del número de archivos: no recorre ni descifra medios.
     * Informa de cada paso real con `onStep(hechos, total)`.
     */
    suspend fun preparePrivateAccess(onStep: (done: Int, total: Int) -> Unit = { _, _ -> }) =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val total = 3
            mediaVault.prepareUnlock()
            onStep(1, total)
            mediaVault.verifyKeyChain()
            onStep(2, total)
            database.openHelper.readableDatabase.query("SELECT 1 FROM media_files LIMIT 1").use { it.moveToFirst() }
            onStep(3, total)
        }
}

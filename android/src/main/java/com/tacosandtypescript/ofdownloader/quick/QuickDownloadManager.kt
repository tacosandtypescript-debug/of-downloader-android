package com.tacosandtypescript.ofdownloader.quick

import com.tacosandtypescript.ofdownloader.auth.AllowedHosts
import com.tacosandtypescript.ofdownloader.data.AppDatabase
import com.tacosandtypescript.ofdownloader.data.MediaFileEntity
import com.tacosandtypescript.ofdownloader.imports.ImportRules
import com.tacosandtypescript.ofdownloader.storage.MediaVault
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URI
import java.util.concurrent.ConcurrentHashMap

/**
 * Descargador rápido: valida el enlace, lo analiza, descarga el vídeo directamente a la bóveda privada
 * y mantiene la bandeja de enlaces.
 *
 * Procesa un enlace cada vez. Si la app se cierra durante una descarga, esa descarga queda como
 * interrumpida: no se reanuda sola y el enlace hay que volver a pegarlo. No usa la cola de descargas de
 * creadores ni su base de datos.
 */
class QuickDownloadManager(
    private val mainDb: AppDatabase,
    private val vault: MediaVault,
    store: QuickDatabase,
) {
    sealed interface Submit {
        data class Accepted(val id: Long) : Submit
        data class Rejected(val reason: String) : Submit
    }

    /** Enlace completo y proveedor. Solo en memoria: permite reintentar mientras la app esté abierta. */
    private class Pending(val provider: LinkProvider, val url: String)

    private val dao = store.links()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val fetcher = QuickFetcher(vault)
    private val queue = Channel<Long>(Channel.UNLIMITED)
    private val pending = ConcurrentHashMap<Long, Pending>()
    private val stops: MutableSet<Long> = ConcurrentHashMap.newKeySet()
    private var lastProgressWrite = 0L

    /** Bandeja reciente (las últimas 50 entradas). */
    val items: Flow<List<QuickLinkEntity>> = dao.observeRecent()

    init {
        scope.launch {
            // Lo que estaba en curso cuando se cerró la app no puede seguir: no hay enlace en memoria para reintentarlo.
            dao.withStatus(QuickStatus.IN_FLIGHT).forEach { row ->
                dao.advance(row.id, QuickStatus.ERROR, INTERRUPTED, now())
            }
            for (id in queue) {
                try {
                    process(id)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    // Un fallo inesperado no debe parar la cola: el enlace queda en error y el resto sigue.
                    dao.advance(id, QuickStatus.ERROR, "Error inesperado al procesar el enlace. $RETRY_HINT", now())
                    pending.remove(id)
                }
            }
        }
    }

    /** Valida y encola [raw]. Nada se descarga hasta que el enlace se analiza. */
    suspend fun submit(raw: String): Submit = withContext(Dispatchers.IO) {
        precheck(raw)?.let { return@withContext Submit.Rejected(it) }
        val url = (QuickLinks.parse(raw) as LinkInput.Valid).url
        val provider = PROVIDERS.first { it.matches(url) }
        val canonical = provider.canonical(url)
        if (dao.countWith(canonical, QuickStatus.IN_FLIGHT) > 0) {
            return@withContext Submit.Rejected("Ese enlace ya está en la cola.")
        }
        val now = now()
        val id = dao.insert(
            QuickLinkEntity(
                provider = provider.id.name,
                canonicalUrl = canonical,
                title = provider.titleHint(url),
                status = QuickStatus.WAITING,
                quality = "",
                message = "En espera.",
                bytesDone = 0,
                bytesTotal = 0,
                mediaId = 0,
                albumId = 0,
                createdAt = now,
                updatedAt = now,
            ),
        )
        pending[id] = Pending(provider, url)
        queue.send(id)
        Submit.Accepted(id)
    }

    /** Cancela una entrada. Si está en curso, se detiene en el siguiente bloque. */
    suspend fun cancel(id: Long) {
        val row = dao.byId(id) ?: return
        when (row.status) {
            QuickStatus.WAITING -> {
                dao.cancelWaiting(id, "Cancelado antes de empezar.", now())
                pending.remove(id)
            }
            QuickStatus.ANALYZING, QuickStatus.DOWNLOADING -> stops.add(id)
        }
    }

    /**
     * Vuelve a intentar una entrada con error. Si el enlace ya no está en memoria (la app se cerró),
     * devuelve `false` y deja el motivo en la entrada: hay que volver a pegar el enlace.
     */
    suspend fun retry(id: Long): Boolean {
        val row = dao.byId(id) ?: return false
        if (row.status != QuickStatus.ERROR) return false
        if (pending[id] == null) {
            dao.advance(id, QuickStatus.ERROR, RETRY_HINT, now())
            return false
        }
        if (dao.requeue(id, "En espera.", now()) == 0) return false
        queue.send(id)
        return true
    }

    /** Quita una entrada que ya no está en curso. */
    suspend fun remove(id: Long): Boolean {
        val removed = dao.deleteFinished(id, QuickStatus.IN_FLIGHT) > 0
        if (removed) pending.remove(id)
        return removed
    }

    /** Quita todas las entradas que ya no están en curso. */
    suspend fun clearFinished(): Int {
        dao.withStatus(listOf(QuickStatus.ERROR, QuickStatus.DONE, QuickStatus.CANCELLED)).forEach { pending.remove(it.id) }
        return dao.clearFinished(QuickStatus.IN_FLIGHT)
    }

    private suspend fun process(id: Long) {
        try {
            val row = dao.byId(id) ?: return
            if (row.status != QuickStatus.WAITING) return
            val link = pending[id] ?: return fail(id, RETRY_HINT)
            dao.advance(id, QuickStatus.ANALYZING, "Analizando el enlace…", now())
            val resolution = try {
                link.provider.resolve(link.url)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                Resolution.Failed("No se pudo analizar el enlace.")
            }
            if (id in stops) return cancelled(id)
            when (resolution) {
                is Resolution.Ready -> download(id, link, resolution)
                is Resolution.Unsupported -> fail(id, resolution.message)
                is Resolution.Unavailable -> fail(id, resolution.message)
                is Resolution.Failed -> fail(id, resolution.message)
            }
        } finally {
            stops.remove(id)
        }
    }

    private suspend fun download(id: Long, link: Pending, ready: Resolution.Ready) {
        val option = ready.options.best() ?: return fail(id, "El enlace no tiene ninguna versión de vídeo.")
        val mediaId = QuickLinks.mediaIdFor(link.provider.canonical(link.url))
        val albumId = albumIdFor()
        if (mainDb.media().exists(albumId, mediaId)) {
            return complete(id, QuickStatus.DONE, "Ya estaba en tu bóveda, en «$ALBUM».", mediaId, albumId, 0)
        }
        val now = now()
        dao.setResolved(id, ready.title, option.label, option.sizeBytes.coerceAtLeast(0L), now)
        dao.advance(id, QuickStatus.DOWNLOADING, "Descargando…", now)

        val target = vault.fileFor(albumId, mediaId)
        when (val outcome = fetcher.fetch(
            url = option.url,
            target = target,
            shouldStop = { id in stops },
            onBytes = { done, total -> progress(id, done, total) },
        )) {
            is QuickFetcher.Outcome.Saved ->
                // Si se canceló justo al terminar, el archivo recién guardado se retira: la cancelación manda.
                if (id in stops) {
                    vault.deleteMedia(target.path)
                    cancelled(id)
                } else {
                    save(id, ready, target, mediaId, albumId, outcome.bytes)
                }
            QuickFetcher.Outcome.Stopped -> cancelled(id)
            is QuickFetcher.Outcome.Failed -> fail(id, outcome.message)
        }
    }

    /** Registra el vídeo en la bóveda, en el álbum del descargador rápido. */
    private suspend fun save(id: Long, ready: Resolution.Ready, target: File, mediaId: Long, albumId: Long, bytes: Long) {
        val now = now()
        val inserted = mainDb.media().insert(
            MediaFileEntity(
                creatorId = albumId,
                creatorUsername = "quick",
                creatorName = ALBUM,
                mediaId = mediaId,
                postId = 0,
                kind = "VIDEO",
                filePath = target.path,
                fileName = ImportRules.fileName(ready.title, mediaId, "VIDEO"),
                sizeBytes = bytes,
                durationMs = vault.videoDurationMs(target),
                publishedAt = now,
                downloadedAt = now,
                quality = QUALITY_ORIGINAL,
            ),
        )
        if (inserted < 0) {
            vault.deleteMedia(target.path)
            return fail(id, "Ese vídeo ya estaba en la bóveda.")
        }
        complete(id, QuickStatus.DONE, "Guardado cifrado en la bóveda, en «$ALBUM».", mediaId, albumId, bytes)
    }

    /** Álbum del descargador rápido: reutiliza el existente o crea uno con el siguiente id libre. */
    private suspend fun albumIdFor(): Long {
        val albums = mainDb.media().albums()
        albums.firstOrNull { it.name == ALBUM }?.let { return it.id }
        return ImportRules.nextAlbumId(albums.map { it.id })
    }

    private suspend fun fail(id: Long, message: String) {
        dao.advance(id, QuickStatus.ERROR, message, now())
    }

    private suspend fun complete(id: Long, status: String, message: String, mediaId: Long, albumId: Long, bytes: Long) {
        dao.complete(id, status, message, mediaId, albumId, bytes, now())
        pending.remove(id)
    }

    private suspend fun cancelled(id: Long) {
        dao.forceCancelled(id, "Cancelado.", now())
        pending.remove(id)
    }

    /** Progreso real, escrito como mucho cada [PROGRESS_INTERVAL_MS]. Sin porcentajes inventados. */
    private fun progress(id: Long, done: Long, total: Long) {
        val now = System.currentTimeMillis()
        if (now - lastProgressWrite < PROGRESS_INTERVAL_MS) return
        lastProgressWrite = now
        scope.launch { dao.setProgress(id, done, total.coerceAtLeast(0L), now) }
    }

    companion object {
        const val ALBUM = "Descargador rápido"
        const val RETRY_HINT = "Vuelve a pegar el enlace para reintentarlo."
        const val UNSUPPORTED =
            "Este enlace no es compatible. Admitimos enlaces de X y enlaces directos a un archivo de vídeo " +
                "(.mp4, .m4v, .mov o .webm) que empiecen por https://."
        const val ONLYFANS = "Los enlaces de OnlyFans se descargan desde Creadores o Descargas."
        private const val INTERRUPTED = "Se interrumpió al cerrar la app. $RETRY_HINT"
        private const val QUALITY_ORIGINAL = "ORIGINAL"
        private const val PROGRESS_INTERVAL_MS = 500L

        /** Proveedores registrados. Para añadir una plataforma, se implementa [LinkProvider] y se añade aquí. */
        private val PROVIDERS: List<LinkProvider> = listOf(XLinkProvider(), DirectVideoProvider())

        /** Motivo por el que [raw] no se puede usar, o `null` si es un enlace compatible. No usa red. */
        fun precheck(raw: String): String? {
            val input = QuickLinks.parse(raw)
            if (input is LinkInput.Invalid) return input.reason
            val url = (input as LinkInput.Valid).url
            if (AllowedHosts.isOnlyFansHost(URI(url).host)) return ONLYFANS
            if (PROVIDERS.none { it.matches(url) }) return UNSUPPORTED
            return null
        }

        private fun now(): Long = System.currentTimeMillis()
    }
}

package com.tacosandtypescript.ofdownloader.engine

import com.tacosandtypescript.ofdownloader.data.AppDatabase
import com.tacosandtypescript.ofdownloader.data.DownloadJobEntity
import com.tacosandtypescript.ofdownloader.data.JobScope
import com.tacosandtypescript.ofdownloader.data.MediaFileEntity
import com.tacosandtypescript.ofdownloader.gallery.MediaInspector
import com.tacosandtypescript.ofdownloader.storage.MediaVault
import com.tacosandtypescript.ofdownloader.gallery.MediaNaming
import com.tacosandtypescript.ofdownloader.settings.MediaFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * Ejecuta una descarga: recorre publicaciones, descarga los medios permitidos y actualiza
 * el progreso en Room. Es reanudable: los archivos ya guardados y los `.part` se reutilizan.
 *
 * Pausar y cancelar se detectan con [shouldStop]; el estado de la fila lo fija quien pide la pausa.
 */
class DownloadJobRunner(
    private val job: DownloadJobEntity,
    private val client: OfApiClient,
    private val downloader: MediaDownloader,
    private val database: AppDatabase,
    private val vault: MediaVault,
    private val shouldStop: () -> Boolean,
) {
    sealed interface RunResult {
        data object Completed : RunResult
        data object Stopped : RunResult
        data object AuthFailed : RunResult
        data class Failed(val message: String) : RunResult
    }

    private val jobs = database.jobs()
    private val mediaDao = database.media()
    private val filter = MediaFilter.fromName(job.mediaFilter)

    private var done = job.doneItems
    private var skipped = job.skippedItems
    private var failed = job.failedItems
    private var bytes = job.bytesDone
    private var bytesSinceFlush = 0L
    private var lastFlushAt = 0L
    private var speed = 0L
    private var fallbackSaved = 0
    private var previewOnly = 0

    suspend fun run(): RunResult {
        try {
            if (job.scope == JobScope.POSTS) {
                for ((postId, mediaIds) in SelectionCodec.decode(job.postIds)) {
                    if (shouldStop()) return RunResult.Stopped
                    val post = client.post(postId)
                    handlePost(post, mediaIds)?.let { return it }
                }
            } else {
                for (category in PostCategory.entries) {
                    var cursor: Double? = null
                    while (true) {
                        if (shouldStop()) return RunResult.Stopped
                        val page = client.postsPage(job.creatorId, category, cursor)
                        for (post in page.items) {
                            handlePost(post)?.let { return it }
                        }
                        if (!page.hasMore || page.items.isEmpty() || page.nextCursor == (cursor ?: 0.0)) break
                        cursor = page.nextCursor
                    }
                }
            }
            flush(completionMessage(), force = true)
            return RunResult.Completed
        } catch (exception: ApiException) {
            return if (exception.status == 401 || exception.status == 403) {
                RunResult.AuthFailed
            } else {
                RunResult.Failed(exception.message ?: "Error de la API.")
            }
        }
    }

    /** Devuelve un resultado final si la descarga debe terminar, o `null` para seguir. */
    private suspend fun handlePost(post: JSONObject, onlyMedia: Set<Long>? = null): RunResult? {
        val postId = post.optLong("id", 0L)
        val publishedAt = MediaExtraction.publishedAtMs(post) ?: System.currentTimeMillis()

        for (candidate in MediaExtraction.candidates(post)) {
            if (shouldStop()) return RunResult.Stopped
            if (onlyMedia != null && candidate.mediaId !in onlyMedia) continue
            val kind = candidate.kind
            val url = candidate.url
            if (candidate.status == MediaStatus.PREVIEW_ONLY && kind != null && allows(kind)) previewOnly++
            if (candidate.status != MediaStatus.DIRECT || kind == null || url == null || !allows(kind)) {
                skipped++
                flush("Revisando publicación $postId")
                continue
            }
            if (mediaDao.exists(job.creatorId, candidate.mediaId)) {
                skipped++
                flush("Revisando publicación $postId")
                continue
            }

            // Nombre en disco opaco (HMAC): no revela creador, fecha ni publicación.
            val target = vault.fileFor(job.creatorId, candidate.mediaId)
            val logicalName = MediaNaming.fileName(publishedAt, postId, candidate.mediaId, candidate.extension)
            if (target.isFile && vault.plainLength(target)?.let { it > 0 } == true) {
                // Ya estaba cifrado y es válido (p. ej. tras borrar la base de datos): solo se reindexa.
                record(target, logicalName, kind, postId, candidate.mediaId, publishedAt)
                skipped++
                flush("Revisando publicación $postId")
                continue
            }

            when (val outcome = downloadWithRetries(url, target)) {
                is MediaDownloader.Outcome.Saved -> {
                    record(target, logicalName, kind, postId, candidate.mediaId, publishedAt, qualityOf(candidate))
                    database.cache().setFailed(job.creatorId, candidate.mediaId, 0L)
                    if (candidate.fallback) fallbackSaved++
                    done++
                }
                MediaDownloader.Outcome.Stopped -> return RunResult.Stopped
                is MediaDownloader.Outcome.Failed -> {
                    if (outcome.authFailure) return RunResult.AuthFailed
                    database.cache().setFailed(job.creatorId, candidate.mediaId, System.currentTimeMillis())
                    failed++
                }
            }
            flush("Descargando publicación $postId")
        }
        return null
    }

    /** Informa de lo que no pudo ser la versión de máxima calidad. */
    private fun completionMessage(): String {
        val notes = buildList {
            if (fallbackSaved > 0) add("$fallbackSaved con la mejor alternativa (el original no estaba disponible)")
            if (previewOnly > 0) add("$previewOnly omitidos: la cuenta solo recibe miniatura o vista previa")
        }
        return if (notes.isEmpty()) "Completada en máxima calidad" else "Completada. " + notes.joinToString("; ")
    }

    private suspend fun downloadWithRetries(url: String, target: File): MediaDownloader.Outcome {
        var last: MediaDownloader.Outcome = MediaDownloader.Outcome.Failed("Sin intentos.")
        for (attempt in 1..MAX_ATTEMPTS) {
            val outcome = try {
                downloader.download(url, target, shouldStop) { chunk ->
                    bytes += chunk
                    bytesSinceFlush += chunk
                }
            } catch (exception: java.io.IOException) {
                MediaDownloader.Outcome.Failed(exception.message ?: "Error de red.")
            } catch (exception: IllegalArgumentException) {
                MediaDownloader.Outcome.Failed("URL de medio no válida.")
            }
            when (outcome) {
                is MediaDownloader.Outcome.Saved, MediaDownloader.Outcome.Stopped -> return outcome
                is MediaDownloader.Outcome.Failed -> {
                    if (outcome.authFailure) return outcome
                    last = outcome
                    if (attempt < MAX_ATTEMPTS) delay(RETRY_DELAY_MS * attempt)
                }
            }
        }
        return last
    }

    private fun qualityOf(candidate: MediaCandidate): String = when {
        candidate.fallback -> "ALTERNATIVE"
        candidate.quality?.tier == MediaQuality.ORIGINAL -> "ORIGINAL"
        else -> "FULL"
    }

    private suspend fun record(file: File, logicalName: String, kind: MediaKind, postId: Long, mediaId: Long, publishedAt: Long, quality: String = "") {
        val entity = withContext(Dispatchers.IO) {
            MediaFileEntity(
                creatorId = job.creatorId,
                creatorUsername = job.creatorUsername,
                creatorName = job.creatorName,
                mediaId = mediaId,
                postId = postId,
                kind = kind.name,
                filePath = file.absolutePath,
                fileName = logicalName,
                sizeBytes = vault.plainLength(file) ?: file.length(),
                durationMs = if (kind == MediaKind.VIDEO) MediaInspector.durationMs(vault, file) else 0L,
                publishedAt = publishedAt,
                downloadedAt = System.currentTimeMillis(),
                quality = quality,
            )
        }
        mediaDao.insert(entity)
        // Miniatura cifrada (opcional): no frena ni hace fallar la descarga.
        withContext(Dispatchers.IO) { runCatching { vault.thumbnail(file.absolutePath) } }
    }

    private fun allows(kind: MediaKind): Boolean = when (filter) {
        MediaFilter.ALL -> true
        MediaFilter.IMAGES -> kind == MediaKind.IMAGE
        MediaFilter.VIDEOS -> kind == MediaKind.VIDEO
    }

    private suspend fun flush(message: String, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastFlushAt < FLUSH_INTERVAL_MS) return
        if (lastFlushAt > 0L) {
            speed = bytesSinceFlush * 1000L / (now - lastFlushAt).coerceAtLeast(1L)
        }
        jobs.updateProgress(
            id = job.id,
            done = done,
            skipped = skipped,
            failed = failed,
            total = job.totalItems,
            bytes = bytes,
            speed = speed,
            message = message,
            now = now,
        )
        bytesSinceFlush = 0L
        lastFlushAt = now
    }

    private companion object {
        const val MAX_ATTEMPTS = 3
        const val RETRY_DELAY_MS = 2_000L
        const val FLUSH_INTERVAL_MS = 1_000L
    }
}

package com.tacosandtypescript.ofdownloader.imports

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import com.tacosandtypescript.ofdownloader.data.AppDatabase
import com.tacosandtypescript.ofdownloader.data.MediaFileEntity
import com.tacosandtypescript.ofdownloader.storage.MediaVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/** Un archivo recibido de otra app (solo metadatos; el contenido se lee al importar). */
data class SharedItem(val uri: Uri, val name: String, val mime: String, val size: Long, val kind: String?) {
    val supported: Boolean get() = kind != null
}

data class ImportFailure(val name: String, val reason: String)
data class ImportResult(val images: Int, val videos: Int, val failures: List<ImportFailure>) {
    val saved: Int get() = images + videos
}

/** Reglas puras de álbumes y tipos, sin Android: se prueban en JVM. */
object ImportRules {
    /** Los álbumes importados usan ids negativos propios (−1 está reservado a Favoritos). */
    const val PERSONAL_ID = -1000L
    const val PERSONAL_NAME = "Álbum personal"
    const val QUALITY_IMPORTED = "IMPORTED"

    fun isAlbum(creatorId: Long) = creatorId <= PERSONAL_ID

    fun nextAlbumId(existing: Collection<Long>): Long = (existing.filter { isAlbum(it) } + PERSONAL_ID).min() - 1

    /** `IMAGE`, `VIDEO` o null si no es un medio admitido. El tipo declarado manda; si es genérico, la extensión. */
    fun kindOf(mime: String?, name: String, guessByExtension: (String) -> String? = { null }): String? {
        fun fromMime(m: String?) = when {
            m == null -> null
            m.startsWith("image/", true) -> "IMAGE"
            m.startsWith("video/", true) -> "VIDEO"
            else -> null
        }
        return fromMime(mime) ?: fromMime(guessByExtension(name.substringAfterLast('.', "").lowercase()))
    }

    fun cleanAlbumName(raw: String): String? {
        val t = raw.trim().replace(Regex("\\s+"), " ").take(60)
        return t.ifBlank { null }
    }

    fun fileName(raw: String?, mediaId: Long, kind: String): String {
        val cleaned = raw?.trim()?.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")?.take(120).orEmpty()
        return cleaned.ifBlank { "importado_$mediaId." + if (kind == "VIDEO") "mp4" else "jpg" }
    }
}

/**
 * Importa a la bóveda privada archivos recibidos por «Compartir». Solo lee las URI recibidas (permiso temporal):
 * nunca las modifica ni las borra. Cada archivo se cifra mientras se copia (AES-256-GCM), se verifica descifrándolo
 * y comparando su huella SHA-256 con la del original, y solo entonces se publica en el índice.
 */
class ImportManager(context: Context, private val vault: MediaVault, private val database: AppDatabase) {
    private val appContext = context.applicationContext
    private val gate = Mutex()

    suspend fun describe(uris: List<Uri>): List<SharedItem> = withContext(Dispatchers.IO) {
        val map = MimeTypeMap.getSingleton()
        uris.map { uri ->
            var name = uri.lastPathSegment?.substringAfterLast('/').orEmpty()
            var size = -1L
            try {
                appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        c.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { c.getString(it)?.let { n -> name = n } }
                        c.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !c.isNull(it) }?.let { size = c.getLong(it) }
                    }
                }
            } catch (_: Exception) { /* sin metadatos: se usa lo que haya */ }
            val declared = try { appContext.contentResolver.getType(uri) } catch (_: Exception) { null }
            val kind = ImportRules.kindOf(declared, name) { ext -> map.getMimeTypeFromExtension(ext) }
            val mime = declared?.takeIf { it.startsWith("image/") || it.startsWith("video/") }
                ?: map.getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
                ?: declared ?: "application/octet-stream"
            SharedItem(uri, name.ifBlank { "archivo" }, mime, size, kind)
        }
    }

    /** Miniatura solo en memoria, del contenido original. */
    suspend fun preview(item: SharedItem, maxSide: Int = 256): Bitmap? = withContext(Dispatchers.IO) {
        try {
            when (item.kind) {
                "IMAGE" -> {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    appContext.contentResolver.openInputStream(item.uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                    var sample = 1
                    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
                    appContext.contentResolver.openInputStream(item.uri)?.use {
                        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                    }
                }
                "VIDEO" -> {
                    val r = MediaMetadataRetriever()
                    try {
                        r.setDataSource(appContext, item.uri)
                        r.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: r.getFrameAtTime(0L)
                    } finally { r.release() }
                }
                else -> null
            }
        } catch (_: Exception) { null }
    }

    suspend fun albums(): List<com.tacosandtypescript.ofdownloader.data.AlbumRow> = withContext(Dispatchers.IO) { database.media().albums() }

    /** Un solo proceso de importación a la vez. `onProgress(hechos, total)` se llama tras cada archivo. */
    suspend fun import(
        items: List<SharedItem>,
        albumId: Long,
        albumName: String,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): ImportResult? = withContext(Dispatchers.IO) {
        if (!gate.tryLock()) return@withContext null
        try {
            var images = 0
            var videos = 0
            val failures = mutableListOf<ImportFailure>()
            items.forEachIndexed { index, item ->
                try {
                    importOne(item, albumId, albumName)
                    if (item.kind == "VIDEO") videos++ else images++
                } catch (cancel: kotlinx.coroutines.CancellationException) {
                    throw cancel
                } catch (e: Exception) {
                    failures += ImportFailure(item.name, reasonOf(e))
                }
                onProgress(index + 1, items.size)
            }
            ImportResult(images, videos, failures)
        } finally { gate.unlock() }
    }

    private class Unsupported : Exception()
    private class VerifyFailed : Exception()

    private fun reasonOf(e: Exception): String = when (e) {
        is Unsupported -> "Tipo de archivo no admitido (solo imágenes y vídeos)."
        is VerifyFailed -> "No superó la verificación tras cifrarlo; no se guardó."
        is SecurityException -> "El permiso temporal de lectura ya no es válido."
        is java.io.FileNotFoundException -> "No se pudo leer el archivo original."
        else -> "No se pudo importar este archivo."
    }

    private suspend fun importOne(item: SharedItem, albumId: Long, albumName: String) {
        val kind = item.kind ?: throw Unsupported()
        var mediaId = 0L
        do { mediaId = java.util.concurrent.ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE) } while (database.media().exists(albumId, mediaId))
        val target = vault.fileFor(albumId, mediaId).also { it.parentFile?.mkdirs() }
        val part = vault.partialFor(target)
        part.delete()
        try {
            val source = MessageDigest.getInstance("SHA-256")
            var total = 0L
            val input = appContext.contentResolver.openInputStream(item.uri) ?: throw java.io.FileNotFoundException()
            val writer = vault.createWriter(part)
            try {
                input.use { stream ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = stream.read(buf)
                        if (n < 0) break
                        source.update(buf, 0, n)
                        writer.write(buf, 0, n)
                        total += n
                    }
                }
                if (total == 0L) throw VerifyFailed()
                writer.finish()
            } finally { writer.close() }
            // Verificación: longitud y huella del contenido descifrado frente al original.
            if (vault.plainLength(part) != total) throw VerifyFailed()
            val check = MessageDigest.getInstance("SHA-256")
            vault.openReader(part).use { r ->
                val stream = r.inputStream()
                val buf = ByteArray(64 * 1024)
                while (true) { val n = stream.read(buf); if (n < 0) break; check.update(buf, 0, n) }
            }
            if (!MessageDigest.isEqual(source.digest(), check.digest())) throw VerifyFailed()
            if (!part.renameTo(target)) throw VerifyFailed()
            val now = System.currentTimeMillis()
            val inserted = database.media().insert(
                MediaFileEntity(
                    creatorId = albumId, creatorUsername = "album", creatorName = albumName, mediaId = mediaId, postId = 0,
                    kind = kind, filePath = target.path, fileName = ImportRules.fileName(item.name, mediaId, kind),
                    sizeBytes = total, durationMs = if (kind == "VIDEO") vault.videoDurationMs(target) else 0L,
                    publishedAt = now, downloadedAt = now, quality = ImportRules.QUALITY_IMPORTED,
                ),
            )
            if (inserted < 0) { vault.deleteMedia(target.path); throw VerifyFailed() }
        } catch (e: Exception) {
            part.delete()
            throw e
        }
    }
}

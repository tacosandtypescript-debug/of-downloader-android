package com.tacosandtypescript.ofdownloader.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.tacosandtypescript.ofdownloader.data.MediaFileEntity
import com.tacosandtypescript.ofdownloader.storage.MediaVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Comparte archivos de la galería con el selector nativo de Android (Sharesheet).
 * Los medios están cifrados: compartir descifra una copia temporal privada solo de lo elegido y la entrega
 * por `content://` con permiso temporal. Nada se exporta automáticamente. Los originales no se tocan.
 */
object ShareHelper {
    /** WhatsApp admite hasta 30 archivos por envío; otras apps tienen límites propios. */
    const val SUGGESTED_MAX = 30

    sealed interface Prepared {
        data class Ready(val chooser: Intent, val count: Int, val skipped: Int) : Prepared
        data object Nothing : Prepared
    }

    /** Divide un envío grande en lotes que las apps receptoras suelen admitir. */
    fun <T> batches(items: List<T>, size: Int = SUGGESTED_MAX): List<List<T>> = items.chunked(size.coerceAtLeast(1))

    fun authority(context: Context): String = "${context.packageName}.fileprovider"

    /** Solo archivos reales dentro de la carpeta de medios de la galería. */
    internal fun isInsideRoot(root: File, file: File): Boolean = try {
        val base = root.canonicalFile.path + File.separator
        file.canonicalFile.path.startsWith(base) && file.isFile
    } catch (_: Exception) {
        false
    }

    internal fun mimeOf(file: File, kind: String): String {
        val byExtension = MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase())
        return byExtension ?: if (kind == "VIDEO") "video/*" else "image/*"
    }

    // Tipo MIME común: imágenes, vídeos o comodín total si se mezclan imágenes y vídeos.
    internal fun combinedMime(kinds: Collection<String>): String {
        val distinct = kinds.toSet()
        return when {
            distinct == setOf("IMAGE") -> "image/*"
            distinct == setOf("VIDEO") -> "video/*"
            else -> "*/*"
        }
    }

    /** Carpeta temporal privada (caché interna) con las copias descifradas de un envío. */
    private fun shareDir(context: Context) = File(context.cacheDir, "share")

    /**
     * Excepción explícita a la privacidad: descifra SOLO los archivos elegidos a una copia temporal privada
     * y la entrega con un URI `content://` de permiso temporal. Una vez que otra app la recibe, esa copia
     * queda fuera del espacio privado y OF Media ya no la controla. Los originales cifrados no se tocan.
     */
    suspend fun prepare(context: Context, vault: MediaVault, items: List<MediaFileEntity>, title: String): Prepared =
        withContext(Dispatchers.IO) {
            cleanup(context, 0L)
            val batch = File(shareDir(context), java.util.UUID.randomUUID().toString().take(12)).also { it.mkdirs() }
            val prepared = ArrayList<Pair<MediaFileEntity, File>>()
            for ((index, item) in items.withIndex()) {
                val src = File(item.filePath)
                if (!vault.isVaultPath(item.filePath) || !src.isFile) continue
                val ext = item.fileName.substringAfterLast('.', "").lowercase().ifEmpty { if (item.kind == "VIDEO") "mp4" else "jpg" }
                val out = File(batch, "OFMedia_${index + 1}.$ext")
                try {
                    vault.openReader(src).use { reader ->
                        out.outputStream().use { o -> reader.inputStream().copyTo(o, 64 * 1024) }
                    }
                    prepared += item to out
                } catch (_: Exception) {
                    out.delete()
                }
            }
            if (prepared.isEmpty()) { batch.deleteRecursively(); return@withContext Prepared.Nothing }
            val uris: List<Uri> = prepared.map { FileProvider.getUriForFile(context, authority(context), it.second) }
            val send = if (prepared.size == 1) {
                Intent(Intent.ACTION_SEND).apply {
                    type = mimeOf(prepared[0].second, prepared[0].first.kind)
                    putExtra(Intent.EXTRA_STREAM, uris[0])
                }
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = combinedMime(prepared.map { it.first.kind })
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                }
            }
            val clip = ClipData.newRawUri("", uris[0]).also { data -> uris.drop(1).forEach { data.addItem(ClipData.Item(it)) } }
            send.clipData = clip
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val chooser = Intent.createChooser(send, title).apply {
                clipData = clip
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            Prepared.Ready(chooser, prepared.size, items.size - prepared.size)
        }

    /** Borra (con sobrescritura) las copias temporales de envíos con más de [olderThanMs] de antigüedad. */
    fun cleanup(context: Context, olderThanMs: Long) {
        val root = shareDir(context)
        val now = System.currentTimeMillis()
        root.listFiles()?.forEach { batch ->
            if (now - batch.lastModified() >= olderThanMs) {
                batch.walkBottomUp().forEach { f ->
                    if (f.isFile) {
                        try { java.io.RandomAccessFile(f, "rw").use { r -> r.write(ByteArray(minOf(f.length(), 1L shl 20).toInt())) } } catch (_: Exception) {}
                    }
                    f.delete()
                }
            }
        }
    }
}

package com.tacosandtypescript.ofdownloader.quick

import com.tacosandtypescript.ofdownloader.auth.AllowedHosts
import com.tacosandtypescript.ofdownloader.engine.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.URI

/**
 * Enlaces directos a un archivo de vídeo servido por HTTPS (`.mp4`, `.m4v`, `.mov`, `.webm`).
 *
 * No rastrea páginas ni extrae vídeos de ellas. Solo comprueba con una petición mínima que el enlace
 * devuelve un vídeo y su tamaño. Sin cookies ni cabeceras de sesión.
 */
class DirectVideoProvider : LinkProvider {
    override val id = ProviderId.DIRECT

    override fun matches(url: String): Boolean {
        val uri = try {
            URI(url)
        } catch (_: Exception) {
            return false
        }
        return uri.scheme.equals("https", ignoreCase = true) &&
            !AllowedHosts.isOnlyFansHost(uri.host) &&
            isVideoPath(uri.rawPath.orEmpty())
    }

    override fun canonical(url: String): String = QuickLinks.redact(url)

    override fun titleHint(url: String): String = QuickLinks.fileNameOf(url)

    override suspend fun resolve(url: String): Resolution = withContext(Dispatchers.IO) {
        val response = try {
            Http.open(url, mapOf("User-Agent" to USER_AGENT, "Range" to "bytes=0-0", "Accept" to "video/*"))
        } catch (_: IOException) {
            return@withContext Resolution.Failed("Error de red al consultar el enlace.")
        } catch (_: Exception) {
            // Http.open rechaza lo que no sea HTTPS o no sea una URL válida.
            return@withContext Resolution.Unsupported("El enlace no se puede abrir de forma segura.")
        }
        try {
            when (response.code) {
                200, 206 -> Unit
                401, 403 -> return@withContext Resolution.Unavailable(
                    "El servidor no permite acceder a este vídeo (HTTP ${response.code}).",
                )
                404, 410 -> return@withContext Resolution.Unavailable(
                    "El vídeo ya no está disponible (HTTP ${response.code}).",
                )
                else -> return@withContext Resolution.Failed("El servidor respondió HTTP ${response.code}.")
            }
            val type = response.connection.contentType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
            val typeOk = type.startsWith("video/") ||
                (type == "application/octet-stream" && isVideoPath(URI(url).rawPath.orEmpty()))
            if (!typeOk) {
                return@withContext Resolution.Unsupported(
                    "El enlace no apunta a un vídeo (tipo: ${type.ifEmpty { "desconocido" }}).",
                )
            }
            val total = totalBytes(response.code, response.connection.getHeaderField("Content-Range"), response.connection.contentLengthLong)
            if (total > MAX_BYTES) {
                return@withContext Resolution.Unavailable("El vídeo pesa más de 2 GB; esta versión no lo descarga.")
            }
            Resolution.Ready(
                title = QuickLinks.fileNameOf(url),
                options = listOf(VideoOption(label = "Original", url = url, height = 0, bitrate = 0, sizeBytes = total)),
            )
        } finally {
            response.connection.disconnect()
        }
    }

    companion object {
        const val USER_AGENT = "OF-Downloader"
        const val MAX_BYTES = 2L * 1024 * 1024 * 1024
        private val VIDEO_EXTENSIONS = setOf("mp4", "m4v", "mov", "webm")

        internal fun isVideoPath(path: String): Boolean =
            path.substringAfterLast('.', "").lowercase() in VIDEO_EXTENSIONS

        /** Tamaño total: de `Content-Range` (respuesta parcial) o de `Content-Length`. -1 si no se conoce. */
        internal fun totalBytes(code: Int, contentRange: String?, contentLength: Long): Long {
            if (code == 206) {
                contentRange?.substringAfter('/', "")?.trim()?.toLongOrNull()?.let { return it }
            }
            return if (contentLength >= 0) contentLength else -1L
        }
    }
}

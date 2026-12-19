package com.tacosandtypescript.ofdownloader.engine

import com.tacosandtypescript.ofdownloader.auth.AllowedHosts
import com.tacosandtypescript.ofdownloader.auth.SessionCredentials
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.tacosandtypescript.ofdownloader.storage.MediaVault
import com.tacosandtypescript.ofdownloader.storage.VaultWriter
import java.io.File
import java.io.IOException
import java.net.URI

/**
 * Descarga un medio a disco.
 *
 * - La cookie de sesión solo se envía a hosts de OnlyFans.
 */
class MediaDownloader(private val session: SessionCredentials, private val vault: MediaVault) {

    sealed interface Outcome {
        data class Saved(val bytes: Long) : Outcome
        data object Stopped : Outcome
        data class Failed(val message: String, val authFailure: Boolean = false) : Outcome
    }

    /**
     * Descarga cifrando sobre la marcha: lo que llega por red se escribe ya cifrado (AES-256-GCM) en
     * `<destino>.part`; nunca existe una copia en claro en disco. Al terminar se cierra con su pie
     * autenticado, se comprueba y se renombra de forma atómica.
     */
    suspend fun download(
        url: String,
        target: File,
        shouldStop: () -> Boolean,
        onBytes: (Long) -> Unit,
    ): Outcome = withContext(Dispatchers.IO) {
        target.parentFile?.mkdirs()
        val partial = vault.partialFor(target)
        var writer: VaultWriter? = vault.resumeWriter(partial)
        if (writer == null && partial.exists()) partial.delete()
        val resumeFrom = writer?.resumeOffset ?: 0L

        val headers = buildMap {
            put("User-Agent", session.userAgent)
            put("Referer", "https://onlyfans.com/")
            if (AllowedHosts.isOnlyFansHost(URI(url).host)) {
                put("Cookie", "auth_id=${session.authId}; sess=${session.sess}")
            }
            if (resumeFrom > 0) put("Range", "bytes=$resumeFrom-")
        }

        val response = try {
            com.tacosandtypescript.ofdownloader.engine.Http.open(url, headers)
        } catch (_: IOException) {
            writer?.close()
            return@withContext Outcome.Failed("Error de red al descargar.")
        }

        try {
            when (response.code) {
                416 -> {
                    writer?.close(); writer = null
                    partial.delete()
                    return@withContext Outcome.Failed("El rango de reanudación no es válido.")
                }
                401, 403 -> { writer?.close(); return@withContext Outcome.Failed("La sesión no es válida.", authFailure = true) }
                !in 200..299 -> { writer?.close(); return@withContext Outcome.Failed("HTTP ${response.code} al descargar.") }
            }

            // Verificación previa: debe ser un medio (no una página de error) y el tamaño debe poder comprobarse.
            if (MediaIntegrity.wrongContentType(response.connection.contentType)) {
                writer?.close()
                return@withContext Outcome.Failed("El servidor no devolvió una imagen o un vídeo.")
            }
            val append = response.code == 206 && resumeFrom > 0
            // Con Content-Encoding (gzip) la longitud anunciada es la comprimida: no sirve para comparar.
            val encoded = response.connection.contentEncoding?.let { !it.equals("identity", true) } == true
            val expectedTotal = if (encoded) null else MediaIntegrity.expectedTotal(
                response.code, if (append) resumeFrom else 0L,
                response.connection.contentLengthLong, response.connection.getHeaderField("Content-Range"),
            )
            if (!append) {
                // Respuesta completa (o sin reanudación): se empieza un archivo cifrado nuevo.
                writer?.close()
                partial.delete()
                writer = vault.createWriter(partial)
            }
            val out = writer!!

            try {
                response.connection.inputStream.use { input ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    var checkedHead = append
                    while (true) {
                        if (shouldStop()) { out.close(); return@withContext Outcome.Stopped }
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (!checkedHead && read > 0) {
                            checkedHead = true
                            if (MediaIntegrity.looksLikeTextError(buffer.copyOf(minOf(read, 64)))) {
                                out.close(); partial.delete()
                                return@withContext Outcome.Failed("El servidor devolvió texto en lugar de un archivo.")
                            }
                        }
                        out.write(buffer, 0, read)
                        onBytes(read.toLong())
                    }
                }
            } catch (_: IOException) {
                // El .part cifrado se conserva para reanudar más tarde.
                out.close()
                return@withContext Outcome.Failed("Se interrumpió la descarga.")
            }

            val plain = out.finish()
            if (plain == 0L) {
                partial.delete()
                return@withContext Outcome.Failed("El servidor devolvió un archivo vacío.")
            }
            if (expectedTotal != null && plain != expectedTotal) {
                // Descarga cortada o con tamaño distinto al anunciado: no se da por buena.
                partial.delete()
                return@withContext Outcome.Failed("El tamaño no coincide con el anunciado por el servidor ($plain de $expectedTotal bytes).")
            }
            if (vault.plainLength(partial) != plain) {
                partial.delete()
                return@withContext Outcome.Failed("El archivo cifrado no pasó la verificación.")
            }
            if (target.isFile) target.delete()
            if (!partial.renameTo(target)) {
                return@withContext Outcome.Failed("No se pudo guardar el archivo.")
            }
            Outcome.Saved(plain)
        } finally {
            response.connection.disconnect()
        }
    }

    companion object {
        const val PARTIAL_SUFFIX = ".part"
        private const val BUFFER_BYTES = 64 * 1024
    }
}

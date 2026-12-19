package com.tacosandtypescript.ofdownloader.quick

import com.tacosandtypescript.ofdownloader.engine.Http
import com.tacosandtypescript.ofdownloader.engine.MediaIntegrity
import com.tacosandtypescript.ofdownloader.storage.MediaVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Descarga un vídeo directamente a la bóveda. Lo que llega por red se cifra mientras se escribe
 * (AES-256-GCM) en `<destino>.part`: nunca existe una copia en claro en disco. Al terminar se verifica
 * el tamaño y se renombra. Si algo falla o se cancela, el `.part` se borra; no hay reanudación.
 */
class QuickFetcher(private val vault: MediaVault) {

    sealed interface Outcome {
        data class Saved(val bytes: Long) : Outcome
        data object Stopped : Outcome
        data class Failed(val message: String) : Outcome
    }

    /**
     * [onBytes] recibe (bytes recibidos, bytes anunciados o -1). [shouldStop] se consulta en cada bloque.
     */
    suspend fun fetch(
        url: String,
        target: File,
        shouldStop: () -> Boolean,
        onBytes: (received: Long, declared: Long) -> Unit,
    ): Outcome = withContext(Dispatchers.IO) {
        target.parentFile?.mkdirs()
        val partial = vault.partialFor(target)
        partial.delete()
        val response = try {
            Http.open(url, mapOf("User-Agent" to DirectVideoProvider.USER_AGENT, "Accept" to "video/*"))
        } catch (_: IOException) {
            return@withContext Outcome.Failed("Error de red al descargar.")
        } catch (_: Exception) {
            return@withContext Outcome.Failed("El enlace no se puede abrir de forma segura.")
        }
        try {
            if (response.code !in 200..299) {
                return@withContext Outcome.Failed("El servidor respondió HTTP ${response.code}.")
            }
            if (MediaIntegrity.wrongContentType(response.connection.contentType)) {
                return@withContext Outcome.Failed("El servidor no devolvió un vídeo.")
            }
            // Con Content-Encoding la longitud anunciada es la comprimida: no sirve para comprobar.
            val encoded = response.connection.contentEncoding?.let { !it.equals("identity", true) } == true
            val declared = if (encoded) -1L else response.connection.contentLengthLong
            if (declared > DirectVideoProvider.MAX_BYTES) {
                return@withContext Outcome.Failed("El vídeo pesa más de 2 GB; no se descarga.")
            }

            val writer = vault.createWriter(partial)
            var received = 0L
            var checkedHead = false
            try {
                response.connection.inputStream.use { input ->
                    val buffer = ByteArray(BUFFER_BYTES)
                    while (true) {
                        if (shouldStop()) {
                            writer.close()
                            partial.delete()
                            return@withContext Outcome.Stopped
                        }
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (!checkedHead) {
                            checkedHead = true
                            if (MediaIntegrity.looksLikeTextError(buffer.copyOf(minOf(read, 64)))) {
                                writer.close()
                                partial.delete()
                                return@withContext Outcome.Failed("El servidor devolvió texto en lugar de un vídeo.")
                            }
                        }
                        received += read
                        if (received > DirectVideoProvider.MAX_BYTES) {
                            writer.close()
                            partial.delete()
                            return@withContext Outcome.Failed("El vídeo supera el límite de 2 GB.")
                        }
                        writer.write(buffer, 0, read)
                        onBytes(received, declared)
                    }
                }
            } catch (_: IOException) {
                writer.close()
                partial.delete()
                return@withContext Outcome.Failed("Se interrumpió la descarga. Puedes reintentarla.")
            }

            val plain = try {
                writer.finish()
            } finally {
                writer.close()
            }
            if (plain == 0L) {
                partial.delete()
                return@withContext Outcome.Failed("El servidor devolvió un archivo vacío.")
            }
            if (declared >= 0 && plain != declared) {
                partial.delete()
                return@withContext Outcome.Failed("El tamaño no coincide con el anunciado ($plain de $declared bytes).")
            }
            if (vault.plainLength(partial) != plain) {
                partial.delete()
                return@withContext Outcome.Failed("El archivo cifrado no pasó la verificación.")
            }
            if (target.isFile) target.delete()
            if (!partial.renameTo(target)) {
                partial.delete()
                return@withContext Outcome.Failed("No se pudo guardar el archivo en la bóveda.")
            }
            Outcome.Saved(plain)
        } finally {
            response.connection.disconnect()
        }
    }

    private companion object {
        const val BUFFER_BYTES = 64 * 1024
    }
}

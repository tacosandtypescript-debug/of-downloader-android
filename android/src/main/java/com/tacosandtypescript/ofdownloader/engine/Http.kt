package com.tacosandtypescript.ofdownloader.engine

import com.tacosandtypescript.ofdownloader.auth.AllowedHosts
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/** Respuesta ya abierta; el llamador debe cerrar [connection]. */
class OpenedResponse(val connection: HttpURLConnection, val code: Int)

/**
 * HTTP mínimo con HttpURLConnection.
 *
 * - Solo HTTPS.
 * - Las redirecciones se siguen a mano: la cabecera `Cookie` solo viaja a hosts de OnlyFans,
 *   aunque una redirección lleve a otro dominio.
 */
object Http {
    private const val MAX_REDIRECTS = 5
    const val CONNECT_TIMEOUT_MS = 15_000
    const val READ_TIMEOUT_MS = 45_000

    fun open(url: String, headers: Map<String, String>): OpenedResponse {
        var current = url
        var currentHeaders = headers
        for (hop in 0..MAX_REDIRECTS) {
            val uri = URI(current)
            require(uri.scheme.equals("https", ignoreCase = true)) { "Solo se admiten conexiones HTTPS." }
            if (!AllowedHosts.isOnlyFansHost(uri.host)) {
                currentHeaders = withoutSessionHeaders(currentHeaders)
            }
            val connection = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                currentHeaders.forEach { (name, value) -> setRequestProperty(name, value) }
            }
            val code = connection.responseCode
            val location = connection.getHeaderField("Location")
            if (code in 300..399 && location != null) {
                connection.disconnect()
                if (hop == MAX_REDIRECTS) break
                current = uri.resolve(location).toString()
                continue
            }
            return OpenedResponse(connection, code)
        }
        throw IOException("Demasiadas redirecciones.")
    }

    internal fun withoutSessionHeaders(headers: Map<String, String>): Map<String, String> =
        headers.filterKeys { it.lowercase() !in setOf("cookie", "authorization", "user-id", "x-bc", "app-token", "sign", "time") }

    /** Lee el cuerpo con un límite de tamaño. */
    fun readBody(response: OpenedResponse, maxBytes: Int): ByteArray {
        val stream = if (response.code in 200..299) response.connection.inputStream else response.connection.errorStream
        return stream?.use { input ->
            val buffer = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(chunk)
                if (read < 0) break
                if (buffer.size() + read > maxBytes) throw IOException("La respuesta supera el tamaño permitido.")
                buffer.write(chunk, 0, read)
            }
            buffer.toByteArray()
        } ?: ByteArray(0)
    }
}

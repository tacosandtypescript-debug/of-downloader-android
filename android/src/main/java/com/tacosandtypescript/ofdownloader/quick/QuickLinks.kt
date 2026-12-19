package com.tacosandtypescript.ofdownloader.quick

import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest

/** Resultado de leer el texto que pegó el usuario. */
sealed interface LinkInput {
    /** [url] es el enlace completo. Se usa en memoria y no se guarda tal cual. */
    data class Valid(val url: String) : LinkInput

    data class Invalid(val reason: String) : LinkInput
}

/**
 * Validación y limpieza de enlaces. No usa red ni Android: todo lo que decide aquí se puede probar en JVM.
 */
object QuickLinks {
    private val URL_IN_TEXT = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val IPV4 = Regex("""\d{1,3}(\.\d{1,3}){3}""")

    /** Parámetros de seguimiento que se eliminan. `utm_*` se trata aparte. */
    private val TRACKING_KEYS = setOf("fbclid", "gclid", "ref_src", "igshid", "si", "s", "t")

    /** Primer enlace http(s) dentro de un texto libre, o `null` si el texto no contiene ninguno. */
    fun firstUrlIn(text: String?): String? =
        text?.let { URL_IN_TEXT.find(it)?.value?.trimEnd('.', ',', ';', ')') }

    /** Valida lo que pegó el usuario. Acepta solo `https://` sin credenciales, sin puerto propio y sin IP literal. */
    fun parse(raw: String): LinkInput {
        val text = raw.trim()
        if (text.isEmpty()) return LinkInput.Invalid("Pega un enlace antes de descargar.")
        val candidate = firstUrlIn(text) ?: text
        val uri = try {
            URI(candidate)
        } catch (_: Exception) {
            return LinkInput.Invalid("Eso no es un enlace válido.")
        }
        if (!uri.scheme.equals("https", ignoreCase = true)) {
            return LinkInput.Invalid("Solo se admiten enlaces que empiezan por https://.")
        }
        val host = uri.host?.lowercase() ?: return LinkInput.Invalid("El enlace no indica un servidor válido.")
        if (uri.rawUserInfo != null) return LinkInput.Invalid("No se admiten enlaces con usuario o contraseña.")
        if (uri.port != -1 && uri.port != 443) return LinkInput.Invalid("El enlace usa un puerto que no se admite.")
        if (!host.contains('.') || host.endsWith(".localhost") || host.contains(':') || IPV4.matches(host)) {
            return LinkInput.Invalid("El servidor del enlace no se admite.")
        }
        val path = uri.rawPath.orEmpty().ifEmpty { "/" }
        return LinkInput.Valid(build(host, path, withoutTracking(uri.rawQuery)))
    }

    /** Forma del enlace sin query ni fragmento: lo único que se guarda de un enlace genérico. */
    fun redact(url: String): String {
        val uri = URI(url)
        val host = uri.host?.lowercase().orEmpty()
        return build(host, uri.rawPath.orEmpty().ifEmpty { "/" }, null)
    }

    /** Quita parámetros de seguimiento y devuelve la query restante, o `null` si no queda ninguno. */
    fun withoutTracking(query: String?): String? {
        if (query.isNullOrEmpty()) return null
        return query.split('&')
            .filter { part ->
                val key = part.substringBefore('=').lowercase()
                key.isNotEmpty() && key !in TRACKING_KEYS && !key.startsWith("utm_")
            }
            .joinToString("&")
            .ifEmpty { null }
    }

    /** Identificador de medio estable a partir del enlace guardado: el mismo enlace siempre da el mismo id. */
    fun mediaIdFor(canonical: String): Long {
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        var value = 0L
        for (i in 0 until 8) value = (value shl 8) or (digest[i].toLong() and 0xff)
        return (value and Long.MAX_VALUE).let { if (it == 0L) 1L else it }
    }

    /** Nombre de archivo sugerido a partir de la última parte de la ruta, sin parámetros. */
    fun fileNameOf(url: String): String {
        val path = try {
            URI(url).rawPath.orEmpty()
        } catch (_: Exception) {
            ""
        }
        val name = path.substringAfterLast('/').ifEmpty { "vídeo" }
        return try {
            URLDecoder.decode(name, "UTF-8")
        } catch (_: Exception) {
            name
        }
    }

    private fun build(host: String, path: String, query: String?): String =
        "https://$host$path" + (query?.let { "?$it" } ?: "")
}

package com.tacosandtypescript.ofdownloader.engine

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

/** Una versión descargable de un medio, tal como la declara la API. */
data class MediaSource(
    val url: String,
    /** [MediaQuality.ORIGINAL], [MediaQuality.FULL] o [MediaQuality.DIRECT]. */
    val tier: Int,
    val width: Int = 0,
    val height: Int = 0,
    /** Tamaño declarado por la API (0 = no declarado). */
    val declaredSize: Long = 0L,
    val label: String = "",
) {
    val pixels: Long get() = if (width > 0 && height > 0) width.toLong() * height else if (height > 0) height.toLong() * height else 0L
}

/**
 * Selección de la mejor versión disponible de un medio.
 *
 * Solo se consideran versiones descargables de verdad: nunca miniaturas ni vistas previas
 * (`thumb`, `preview`, `squarePreview`) ni listas HLS/DASH. Entre las candidatas gana el original;
 * si hay varias resoluciones, la de más píxeles. No se eliude nada: solo se eligen enlaces que la
 * propia respuesta de la API ofrece a esta cuenta.
 */
object MediaQuality {
    const val ORIGINAL = 4
    const val FULL = 3
    const val DIRECT = 2

    /** URLs que la API presenta como miniatura o vista previa: nunca se descargan. */
    fun previewUrls(media: JSONObject): Set<String> {
        val result = linkedSetOf<String>()
        val files = media.optJSONObject("files")
        for (key in PREVIEW_KEYS) {
            files?.opt(key)?.let { collect(it, result, 0) }
            media.opt(key)?.let { collect(it, result, 0) }
        }
        return result
    }

    fun sources(media: JSONObject): List<MediaSource> {
        val found = mutableListOf<MediaSource>()
        val files = media.optJSONObject("files")

        files?.opt("source")?.let { addFrom(it, ORIGINAL, "original", found) }
        media.opt("source")?.let { addFrom(it, ORIGINAL, "original", found) }
        media.opt("original")?.let { addFrom(it, ORIGINAL, "original", found) }

        files?.opt("full")?.let { full ->
            addFrom(full, FULL, "completa", found)
            (full as? JSONObject)?.optJSONArray("sources")?.let { list ->
                for (i in 0 until list.length()) list.optJSONObject(i)?.let { addFrom(it, FULL, "completa", found) }
            }
        }
        media.optJSONObject("videoSources")?.let { videoSources ->
            val keys = videoSources.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val url = httpsOrNull(videoSources.optString(key)) ?: continue
                val height = key.toIntOrNull() ?: 0
                val isSource = key.equals("source", true) || key.equals("original", true)
                found += MediaSource(url, if (isSource) ORIGINAL else FULL, 0, height, 0L, if (isSource) "original" else "${key}p")
            }
        }
        for (key in listOf("full", "url", "src", "download")) {
            media.opt(key)?.let { addFrom(it, DIRECT, "directa", found) }
        }

        val previews = previewUrls(media)
        return found
            .filter { it.url !in previews }
            .filterNot { isPlaylist(it.url) }
            .distinctBy { it.url }
    }

    /** La mejor de [sources] según el orden descrito arriba, o `null` si no hay ninguna válida. */
    fun best(sources: List<MediaSource>): MediaSource? = sources.maxWithOrNull(COMPARATOR)

    private val COMPARATOR = Comparator<MediaSource> { a, b ->
        // Si ambas declaran resolución, manda la resolución; si no, manda el nivel (original > completa > directa).
        if (a.pixels > 0 && b.pixels > 0 && a.pixels != b.pixels) return@Comparator a.pixels.compareTo(b.pixels)
        if (a.tier != b.tier) return@Comparator a.tier.compareTo(b.tier)
        if (a.pixels != b.pixels) return@Comparator a.pixels.compareTo(b.pixels)
        a.declaredSize.compareTo(b.declaredSize)
    }

    private val PREVIEW_KEYS = listOf("thumb", "preview", "squarePreview")

    private fun addFrom(value: Any?, tier: Int, label: String, out: MutableList<MediaSource>) {
        when (value) {
            is String -> httpsOrNull(value)?.let { out += MediaSource(it, tier, label = label) }
            is JSONObject -> {
                val url = listOf("url", "source", "src", "download").firstNotNullOfOrNull { key ->
                    (value.opt(key) as? String)?.let(::httpsOrNull)
                } ?: return
                out += MediaSource(
                    url, tier,
                    width = value.optInt("width", 0), height = value.optInt("height", 0),
                    declaredSize = value.optLong("size", 0L), label = label,
                )
            }
            else -> Unit
        }
    }

    private fun collect(value: Any?, into: MutableSet<String>, depth: Int) {
        if (depth > 3) return
        when (value) {
            is String -> httpsOrNull(value)?.let(into::add)
            is JSONObject -> value.keys().forEach { collect(value.opt(it), into, depth + 1) }
            is JSONArray -> for (i in 0 until value.length()) collect(value.opt(i), into, depth + 1)
        }
    }

    private fun isPlaylist(url: String): Boolean {
        val path = runCatching { URI(url).path.orEmpty() }.getOrDefault("").lowercase()
        return path.endsWith(".m3u8") || path.endsWith(".mpd")
    }

    private fun httpsOrNull(value: String): String? {
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        return if (uri.scheme == "https" && !uri.host.isNullOrEmpty()) value else null
    }
}

/** Comprobaciones del archivo recibido, previas a darlo por guardado. */
object MediaIntegrity {
    /** Rechaza respuestas que claramente no son un medio (página de error HTML, JSON, texto). */
    fun looksLikeTextError(head: ByteArray): Boolean {
        val text = head.take(64).toByteArray().toString(Charsets.ISO_8859_1).trimStart().lowercase()
        return text.startsWith("<") || text.startsWith("{") || text.startsWith("[") ||
            text.startsWith("<!doctype") || text.startsWith("error")
    }

    /** `true` si el `Content-Type` declarado es incompatible con una imagen o un vídeo. */
    fun wrongContentType(contentType: String?): Boolean {
        val type = contentType?.substringBefore(';')?.trim()?.lowercase() ?: return false
        if (type.isEmpty()) return false
        return !(type.startsWith("image/") || type.startsWith("video/") || type == "application/octet-stream" || type == "binary/octet-stream")
    }

    /** Bytes totales esperados según las cabeceras, o `null` si el servidor no los declara. */
    fun expectedTotal(code: Int, resumeFrom: Long, contentLength: Long, contentRange: String?): Long? {
        if (code == 206) {
            val total = contentRange?.substringAfter('/', "")?.trim()?.toLongOrNull()
            if (total != null) return total
            return if (contentLength >= 0) resumeFrom + contentLength else null
        }
        return if (contentLength >= 0) contentLength else null
    }
}

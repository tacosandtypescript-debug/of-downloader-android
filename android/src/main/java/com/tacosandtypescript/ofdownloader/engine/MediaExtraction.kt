package com.tacosandtypescript.ofdownloader.engine

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

enum class MediaKind { IMAGE, VIDEO }

enum class MediaStatus { DIRECT, LOCKED, DRM, UNSUPPORTED, MISSING, PREVIEW_ONLY }

/** Un medio de una publicación, ya clasificado. Solo los `DIRECT` se descargan. */
data class MediaCandidate(
    val mediaId: Long,
    val kind: MediaKind?,
    val url: String?,
    val status: MediaStatus,
    val extension: String,
    /** Miniatura para mostrar en la lista; no se usa para descargar. */
    val thumbUrl: String? = null,
    /** Versión elegida: nivel ([MediaQuality.ORIGINAL] = archivo original) y resolución declarada. */
    val quality: MediaSource? = null,
    /** Hay una versión mejor que no se pudo usar y se descargó la mejor alternativa disponible. */
    val fallback: Boolean = false,
)

/**
 * Clasificación de medios de una publicación. Port de `iter_direct_media` (ios/of_ios/media.py).
 *
 * Se omiten sin intentar eludir nada: contenido bloqueado para la cuenta, DRM,
 * listas HLS/DASH y audio.
 */
object MediaExtraction {
    private val URL_KEYS = listOf("url", "src", "download", "source", "original", "full", "preview", "thumb")
    private val QUALITY_KEYS = listOf("full", "preview", "thumb")
    private val TOP_LEVEL_URL_KEYS = listOf("url", "src", "source", "download")
    private val IMAGE_EXTENSIONS = setOf(".jpg", ".jpeg", ".png", ".webp", ".gif", ".heic")
    private val VIDEO_EXTENSIONS = setOf(".mp4", ".mov", ".webm", ".m4v")
    private val PUBLISH_KEYS = listOf("postedAtPrecise", "postedAt", "publishDate", "createdAt")

    fun candidates(post: JSONObject): List<MediaCandidate> {
        val list: JSONArray = post.optJSONArray("media") ?: return emptyList()
        return (0 until list.length()).mapNotNull { list.optJSONObject(it) }
            .map { classify(it).copy(thumbUrl = thumbOf(it)) }
    }

    /** Miniatura o vista previa declarada por la API (`files.thumb`, `files.preview`, `preview`, `thumb`). */
    internal fun thumbOf(media: JSONObject): String? {
        val files = media.optJSONObject("files")
        if (files != null) {
            for (key in listOf("thumb", "preview", "squarePreview", "full")) {
                findUrl(files.opt(key), 0)?.let { return it }
            }
        }
        for (key in listOf("thumb", "preview")) findUrl(media.opt(key), 0)?.let { return it }
        return null
    }

    fun classify(media: JSONObject): MediaCandidate {
        val mediaId = media.optLong("id", 0L)
        val sources = MediaQuality.sources(media)
        val best = MediaQuality.best(sources)
        val url = best?.url
        val kind = kindOf(media.optString("type").lowercase(), url ?: legacyUrl(media))
        val files = media.optJSONObject("files")

        val locked = media.opt("canView") == false ||
            truthy(media.opt("isBlocked")) ||
            truthy(media.opt("isLocked")) ||
            truthy(media.opt("locked"))
        if (locked) return MediaCandidate(mediaId, kind, null, MediaStatus.LOCKED, "")

        val drm = truthy(media.opt("isDrm")) || truthy(media.opt("drm")) || (files != null && truthy(files.opt("drm")))
        if (url == null) {
            // Si la API solo ofrece miniatura o vista previa no se guarda como si fuera el medio.
            val legacy = legacyUrl(media)
            if (!drm && legacy != null && pathOf(legacy).lowercase().let { it.endsWith(".m3u8") || it.endsWith(".mpd") }) {
                return MediaCandidate(mediaId, kind, null, MediaStatus.UNSUPPORTED, "")
            }
            val previewOnly = !drm && (MediaQuality.previewUrls(media).isNotEmpty() || legacyUrl(media) != null)
            val status = when {
                drm -> MediaStatus.DRM
                previewOnly -> MediaStatus.PREVIEW_ONLY
                else -> MediaStatus.MISSING
            }
            return MediaCandidate(mediaId, kind, null, status, "")
        }

        val path = pathOf(url).lowercase()
        if (path.endsWith(".m3u8") || path.endsWith(".mpd")) {
            return MediaCandidate(mediaId, kind, null, MediaStatus.UNSUPPORTED, "")
        }
        if (kind == null) return MediaCandidate(mediaId, null, null, MediaStatus.UNSUPPORTED, "")
        // Es "alternativa" si la API anuncia un original que no se pudo usar (p. ej. una lista HLS) y se baja otra versión.
        val fallback = best.tier < MediaQuality.ORIGINAL && hasUnusableOriginal(media)
        return MediaCandidate(mediaId, kind, url, MediaStatus.DIRECT, extensionFor(url, kind), quality = best, fallback = fallback)
    }

    private fun hasUnusableOriginal(media: JSONObject): Boolean {
        val files = media.optJSONObject("files")
        val declared = listOfNotNull(files?.opt("source"), media.opt("source"), media.opt("original"))
        val hasUrl = declared.any { value ->
            when (value) {
                is String -> value.startsWith("https://")
                is JSONObject -> listOf("url", "source", "src", "download").any { (value.opt(it) as? String)?.startsWith("https://") == true }
                else -> false
            }
        }
        return hasUrl && MediaQuality.sources(media).none { it.tier == MediaQuality.ORIGINAL }
    }

    /** Selección antigua (full > preview > thumb); solo se usa para distinguir "solo vista previa" y deducir el tipo. */
    private fun legacyUrl(media: JSONObject): String? = directUrl(media)

    /** Fecha de publicación en milisegundos, si la publicación la incluye. */
    fun publishedAtMs(post: JSONObject): Long? {
        for (key in PUBLISH_KEYS) {
            val raw = post.opt(key) ?: continue
            val seconds = when (raw) {
                is Number -> raw.toDouble()
                is String -> raw.toDoubleOrNull() ?: runCatching { java.time.Instant.parse(raw).toEpochMilli() / 1000.0 }.getOrNull()
                else -> null
            } ?: continue
            return (seconds * 1000).toLong()
        }
        return null
    }

    internal fun directUrl(media: JSONObject): String? {
        val files = media.optJSONObject("files")
        if (files != null) {
            for (quality in QUALITY_KEYS) {
                findUrl(files.opt(quality), 0)?.let { return it }
            }
        }
        for (key in TOP_LEVEL_URL_KEYS) {
            findUrl(media.opt(key), 0)?.let { return it }
        }
        return null
    }

    internal fun kindOf(type: String, url: String?): MediaKind? {
        when (type) {
            "photo", "gif" -> return MediaKind.IMAGE
            "video" -> return MediaKind.VIDEO
            "audio" -> return null
        }
        val extension = extensionOf(url)
        return when {
            extension in IMAGE_EXTENSIONS -> MediaKind.IMAGE
            extension in VIDEO_EXTENSIONS -> MediaKind.VIDEO
            else -> null
        }
    }

    internal fun extensionFor(url: String, kind: MediaKind): String {
        val extension = extensionOf(url)
        if (extension in IMAGE_EXTENSIONS || extension in VIDEO_EXTENSIONS) return extension
        return if (kind == MediaKind.VIDEO) ".mp4" else ".jpg"
    }

    private fun extensionOf(url: String?): String {
        if (url == null) return ""
        val name = pathOf(url).substringAfterLast('/')
        val extension = name.substringAfterLast('.', "")
        if (extension.isEmpty() || extension.length > 6 || !extension.all { it.isLetterOrDigit() }) return ""
        return ".${extension.lowercase()}"
    }

    private fun pathOf(url: String): String = runCatching { URI(url).path.orEmpty() }.getOrDefault("")

    private fun findUrl(value: Any?, depth: Int): String? {
        if (depth > 3) return null
        return when (value) {
            is String -> httpsOrNull(value)
            is JSONObject -> URL_KEYS.firstNotNullOfOrNull { findUrl(value.opt(it), depth + 1) }
            is JSONArray -> (0 until value.length()).firstNotNullOfOrNull { findUrl(value.opt(it), depth + 1) }
            else -> null
        }
    }

    private fun httpsOrNull(value: String): String? {
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        return if (uri.scheme == "https" && !uri.host.isNullOrEmpty()) value else null
    }

    /** Equivalente a la veracidad de Python para los indicadores booleanos de la API. */
    private fun truthy(value: Any?): Boolean = when {
        value == null || value == JSONObject.NULL -> false
        value is Boolean -> value
        value is Number -> value.toDouble() != 0.0
        value is String -> value.isNotEmpty()
        else -> true
    }
}

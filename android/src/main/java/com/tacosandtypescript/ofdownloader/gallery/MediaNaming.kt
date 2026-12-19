package com.tacosandtypescript.ofdownloader.gallery

import com.tacosandtypescript.ofdownloader.engine.MediaKind
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Nombres de carpetas y archivos seguros y estables. */
object MediaNaming {
    private val UNSAFE = Regex("[^A-Za-z0-9._-]+")
    private val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC)

    /** Solo letras, números, `.`, `_` y `-`; máximo 100 caracteres. */
    fun safeName(value: String?, fallback: String): String {
        val cleaned = value?.let { UNSAFE.replace(it, "_").trim('.', '_').take(100) }
        return if (cleaned.isNullOrEmpty()) fallback else cleaned
    }

    /** `AAAAMMDD_<publicación>_<medio>.<ext>`, con la fecha de publicación en UTC. */
    fun fileName(publishedAtMs: Long, postId: Long, mediaId: Long, extension: String): String =
        "${DATE.format(Instant.ofEpochMilli(publishedAtMs))}_${postId}_${mediaId}$extension"

    fun folderFor(kind: MediaKind): String = if (kind == MediaKind.IMAGE) "imagenes" else "videos"
}

package com.tacosandtypescript.ofdownloader.engine

/**
 * Selección guardada en `DownloadJobEntity.postIds`: `"12,34:99:100"`.
 * Un número solo = toda la publicación; `post:media:media` = solo esos medios.
 * Es compatible con los trabajos antiguos (solo IDs de publicación).
 */
object SelectionCodec {
    fun encode(selection: Map<Long, Set<Long>?>): String = selection.entries.joinToString(",") { (post, media) ->
        if (media == null) post.toString() else (listOf(post) + media.sorted()).joinToString(":")
    }

    fun decode(raw: String): List<Pair<Long, Set<Long>?>> = raw.split(',').mapNotNull { token ->
        val parts = token.trim().split(':').mapNotNull { it.toLongOrNull() }
        val post = parts.firstOrNull() ?: return@mapNotNull null
        post to if (parts.size > 1) parts.drop(1).toSet() else null
    }
}

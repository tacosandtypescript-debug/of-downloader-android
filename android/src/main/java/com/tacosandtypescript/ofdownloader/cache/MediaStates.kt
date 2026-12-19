package com.tacosandtypescript.ofdownloader.cache

import com.tacosandtypescript.ofdownloader.data.CachedMediaEntity
import com.tacosandtypescript.ofdownloader.data.DownloadJobEntity
import com.tacosandtypescript.ofdownloader.data.JobScope
import com.tacosandtypescript.ofdownloader.data.JobStatus
import com.tacosandtypescript.ofdownloader.engine.SelectionCodec
import com.tacosandtypescript.ofdownloader.settings.MediaFilter

/** Estado visual de un medio. La identidad es siempre (creador, mediaId), nunca el nombre del archivo. */
enum class MediaState { DOWNLOADED, PENDING, FAILED, NEW, NONE }

object MediaStates {
    /**
     * Medios que están esperando en una descarga activa (en cola, en curso o en pausa) y aún no se han guardado.
     * Una descarga de todo el perfil cubre todos los medios disponibles que su filtro admite.
     */
    fun pendingIds(
        jobs: List<DownloadJobEntity>,
        media: List<CachedMediaEntity>,
        downloaded: Set<Long>,
    ): Set<Long> {
        val result = HashSet<Long>()
        for (job in jobs) {
            if (job.status != JobStatus.QUEUED && job.status != JobStatus.RUNNING && job.status != JobStatus.PAUSED) continue
            if (job.scope == JobScope.POSTS) {
                val selection = SelectionCodec.decode(job.postIds).toMap()
                for (item in media) {
                    if (item.postId !in selection) continue
                    val only = selection.getValue(item.postId)
                    if (only == null || item.mediaId in only) result.add(item.mediaId)
                }
            } else {
                val filter = MediaFilter.fromName(job.mediaFilter)
                for (item in media) {
                    val kindOk = when (filter) {
                        MediaFilter.ALL -> true
                        MediaFilter.IMAGES -> item.kind == "IMAGE"
                        MediaFilter.VIDEOS -> item.kind == "VIDEO"
                    }
                    if (kindOk && item.available) result.add(item.mediaId)
                }
            }
        }
        result.removeAll(downloaded)
        return result
    }

    fun stateOf(item: CachedMediaEntity, downloaded: Set<Long>, pending: Set<Long>): MediaState = when {
        item.mediaId in downloaded -> MediaState.DOWNLOADED
        item.mediaId in pending -> MediaState.PENDING
        item.failedAt > 0L -> MediaState.FAILED
        item.isNew && item.available -> MediaState.NEW
        else -> MediaState.NONE
    }
}

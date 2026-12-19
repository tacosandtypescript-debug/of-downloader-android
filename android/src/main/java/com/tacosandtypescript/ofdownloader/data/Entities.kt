package com.tacosandtypescript.ofdownloader.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Estados de una descarga. */
object JobStatus {
    const val QUEUED = "QUEUED"
    const val RUNNING = "RUNNING"
    const val PAUSED = "PAUSED"
    const val DONE = "DONE"
    const val FAILED = "FAILED"
    const val CANCELLED = "CANCELLED"
}

/** Alcance de una descarga: todo el contenido de un creador o publicaciones concretas. */
object JobScope {
    const val CREATOR = "CREATOR"
    const val POSTS = "POSTS"
}

@Entity(tableName = "download_jobs")
data class DownloadJobEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val scope: String,
    val creatorId: Long,
    val creatorUsername: String,
    val creatorName: String,
    /** IDs separados por comas cuando el alcance es POSTS. */
    val postIds: String,
    /** Nombre de `MediaFilter`. */
    val mediaFilter: String,
    val status: String,
    /** Total estimado de medios; 0 si se desconoce. */
    val totalItems: Int,
    val doneItems: Int,
    val skippedItems: Int,
    val failedItems: Int,
    val bytesDone: Long,
    val bytesPerSecond: Long,
    val message: String,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Metadatos de un archivo descargado. La clave única evita guardar dos veces el mismo medio. */
@Entity(
    tableName = "media_files",
    indices = [
        Index(value = ["creatorId", "mediaId"], unique = true),
        Index(value = ["creatorId"]),
    ],
)
data class MediaFileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val creatorId: Long,
    val creatorUsername: String,
    val creatorName: String,
    val mediaId: Long,
    val postId: Long,
    /** `IMAGE` o `VIDEO`. */
    val kind: String,
    val filePath: String,
    val fileName: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val publishedAt: Long,
    val downloadedAt: Long,
    @androidx.room.ColumnInfo(defaultValue = "0") val favorite: Boolean = false,
    /** `ORIGINAL`, `FULL` (la mayor versión que ofrece la API) o `ALTERNATIVE` (mejor alternativa); vacío = anterior al sistema de calidad. */
    @androidx.room.ColumnInfo(defaultValue = "''") val quality: String = "",
)

/** Ficha de un creador guardada en local. Solo metadatos: nunca archivos descargados. */
@Entity(tableName = "cached_creators", indices = [Index(value = ["username"])])
data class CachedCreatorEntity(
    @PrimaryKey val id: Long,
    val username: String,
    val name: String,
    val avatarUrl: String,
    val about: String,
    val postsCount: Int,
    val photosCount: Int,
    val videosCount: Int,
    /** Última vez que se consultó la API para este creador. */
    val syncedAt: Long,
    /** Fecha (ms) de la publicación más reciente guardada: sirve para pedir solo lo nuevo. */
    val newestPostMs: Long,
    /** Fecha (ms) de la publicación más antigua cargada; 0 = nada cargado, -1 = ya se cargó todo. */
    @androidx.room.ColumnInfo(defaultValue = "0") val oldestPostMs: Long = 0L,
)

/** Un medio de una publicación (metadatos y miniatura). La URL de descarga no se guarda: caduca. */
@Entity(
    tableName = "cached_media",
    primaryKeys = ["creatorId", "mediaId"],
    indices = [Index(value = ["creatorId"])],
)
data class CachedMediaEntity(
    val creatorId: Long,
    val mediaId: Long,
    val postId: Long,
    /** `IMAGE` o `VIDEO`. */
    val kind: String,
    val thumbUrl: String?,
    /** Falso si la cuenta no puede ver o descargar este medio (bloqueado, DRM, formato no admitido). */
    val available: Boolean,
    val durationMs: Long,
    val publishedAt: Long,
    val postText: String,
    /** Apareció en una sincronización posterior a la primera carga y aún no se ha descargado. */
    @androidx.room.ColumnInfo(defaultValue = "0") val isNew: Boolean = false,
    /** Cuándo se vio por primera vez (ms). */
    @androidx.room.ColumnInfo(defaultValue = "0") val firstSeenAt: Long = 0L,
    /** Última descarga fallida (ms); 0 si no ha fallado o ya se descargó. */
    @androidx.room.ColumnInfo(defaultValue = "0") val failedAt: Long = 0L,
)

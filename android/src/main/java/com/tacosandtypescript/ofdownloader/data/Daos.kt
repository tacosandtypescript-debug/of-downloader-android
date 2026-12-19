package com.tacosandtypescript.ofdownloader.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Resumen de un creador para la galería. */
data class CreatorSummary(
    val creatorId: Long,
    val username: String,
    val name: String,
    val imageCount: Long,
    val videoCount: Long,
    val lastDownloadedAt: Long,
    val coverPath: String?,
    val avatarUrl: String?,
)

data class QualityCount(val quality: String, val total: Int)

data class PathSize(val id: Long, val filePath: String, val sizeBytes: Long)

data class NewCount(val creatorId: Long, val total: Int)

@Dao
interface JobDao {
    @Insert
    suspend fun insert(job: DownloadJobEntity): Long

    @Query("SELECT * FROM download_jobs WHERE id = :id")
    suspend fun find(id: Long): DownloadJobEntity?

    @Query("SELECT * FROM download_jobs ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<DownloadJobEntity>>

    @Query("SELECT * FROM download_jobs WHERE status IN ('QUEUED', 'RUNNING')")
    suspend fun unfinished(): List<DownloadJobEntity>

    @Query("UPDATE download_jobs SET status = :status, message = :message, bytesPerSecond = 0, updatedAt = :now WHERE id = :id")
    suspend fun setStatus(id: Long, status: String, message: String, now: Long): Int

    @Query(
        "UPDATE download_jobs SET status = :to, message = :message, updatedAt = :now " +
            "WHERE id = :id AND status = :from",
    )
    suspend fun setStatusIf(id: Long, from: String, to: String, message: String, now: Long): Int

    @Query(
        "UPDATE download_jobs SET doneItems = :done, skippedItems = :skipped, failedItems = :failed, " +
            "totalItems = :total, bytesDone = :bytes, bytesPerSecond = :speed, message = :message, updatedAt = :now " +
            "WHERE id = :id",
    )
    suspend fun updateProgress(
        id: Long,
        done: Int,
        skipped: Int,
        failed: Int,
        total: Int,
        bytes: Long,
        speed: Long,
        message: String,
        now: Long,
    ): Int

    @Query("DELETE FROM download_jobs WHERE status IN ('DONE', 'CANCELLED', 'FAILED')")
    suspend fun deleteFinished(): Int
}

@Dao
interface MediaDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(file: MediaFileEntity): Long

    @Query("SELECT EXISTS(SELECT 1 FROM media_files WHERE creatorId = :creatorId AND mediaId = :mediaId)")
    suspend fun exists(creatorId: Long, mediaId: Long): Boolean

    @Query("SELECT * FROM media_files WHERE creatorId = :creatorId")
    fun observeByCreator(creatorId: Long): Flow<List<MediaFileEntity>>

    @Query("SELECT * FROM media_files WHERE creatorId = :creatorId")
    suspend fun byCreator(creatorId: Long): List<MediaFileEntity>

    @Query(
        "SELECT creatorId AS creatorId, MAX(creatorUsername) AS username, MAX(creatorName) AS name, " +
            "SUM(CASE WHEN kind = 'IMAGE' THEN 1 ELSE 0 END) AS imageCount, " +
            "SUM(CASE WHEN kind = 'VIDEO' THEN 1 ELSE 0 END) AS videoCount, " +
            "MAX(downloadedAt) AS lastDownloadedAt, " +
            "MAX(CASE WHEN kind = 'IMAGE' THEN filePath ELSE NULL END) AS coverPath, " +
            "(SELECT c.avatarUrl FROM cached_creators c WHERE c.id = media_files.creatorId) AS avatarUrl " +
            "FROM media_files GROUP BY creatorId ORDER BY lastDownloadedAt DESC",
    )
    fun observeCreators(): Flow<List<CreatorSummary>>

    @Query("SELECT * FROM media_files WHERE favorite = 1")
    fun observeFavorites(): Flow<List<MediaFileEntity>>

    @Query("UPDATE media_files SET favorite = :favorite WHERE id IN (:ids)")
    suspend fun setFavorite(ids: List<Long>, favorite: Boolean): Int

    @Query("DELETE FROM media_files WHERE id = :id")
    suspend fun deleteById(id: Long): Int

    @Query("SELECT filePath FROM media_files WHERE creatorId = :creatorId")
    suspend fun pathsByCreator(creatorId: Long): List<String>

    @Query("SELECT * FROM media_files WHERE id = :id")
    suspend fun byId(id: Long): MediaFileEntity?

    @Query("SELECT id, filePath FROM media_files")
    suspend fun allPaths(): List<IdPath>

    @Query("UPDATE media_files SET filePath = :path WHERE id = :id")
    suspend fun setPath(id: Long, path: String): Int

    @Query("DELETE FROM media_files WHERE creatorId = :creatorId")
    suspend fun deleteByCreator(creatorId: Long): Int

    @Query("DELETE FROM media_files")
    suspend fun deleteAll(): Int

    @Query("SELECT id, filePath, sizeBytes FROM media_files WHERE creatorId IN (:creatorIds)")
    suspend fun filesOf(creatorIds: List<Long>): List<PathSize>

    @Query("DELETE FROM media_files WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>): Int

    @Query("SELECT filePath FROM media_files")
    suspend fun everyPath(): List<String>

    /** Álbumes importados (ids de creador propios, ≤ −1000). */
    @Query("SELECT creatorId AS id, MAX(creatorName) AS name FROM media_files WHERE creatorId <= -1000 GROUP BY creatorId ORDER BY name")
    suspend fun albums(): List<AlbumRow>

    @Query("SELECT quality AS quality, COUNT(*) AS total FROM media_files WHERE creatorId = :creatorId GROUP BY quality")
    fun observeQuality(creatorId: Long): Flow<List<QualityCount>>

    @Query("SELECT COALESCE(SUM(sizeBytes), 0) FROM media_files")
    suspend fun totalBytes(): Long
}

@Dao
interface CacheDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCreator(creator: CachedCreatorEntity)

    @Query("SELECT * FROM cached_creators WHERE username = :username COLLATE NOCASE LIMIT 1")
    suspend fun creatorByUsername(username: String): CachedCreatorEntity?

    @Query("SELECT * FROM cached_creators WHERE username = :username COLLATE NOCASE LIMIT 1")
    fun observeCreator(username: String): Flow<CachedCreatorEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMedia(media: List<CachedMediaEntity>)

    @Query("SELECT * FROM cached_media WHERE creatorId = :creatorId ORDER BY publishedAt DESC, mediaId DESC")
    fun observeMedia(creatorId: Long): Flow<List<CachedMediaEntity>>

    @Query("SELECT * FROM cached_media WHERE creatorId = :creatorId AND mediaId IN (:ids)")
    suspend fun existing(creatorId: Long, ids: List<Long>): List<CachedMediaEntity>

    @Query("UPDATE cached_media SET failedAt = :at WHERE creatorId = :creatorId AND mediaId = :mediaId")
    suspend fun setFailed(creatorId: Long, mediaId: Long, at: Long): Int

    @Query("SELECT * FROM cached_creators")
    suspend fun allCreators(): List<CachedCreatorEntity>

    @Query("SELECT * FROM cached_creators")
    fun observeAllCreators(): Flow<List<CachedCreatorEntity>>

    /** Medios nuevos (aparecidos tras la primera carga) que aún no están descargados, por creador. */
    @Query(
        "SELECT c.creatorId AS creatorId, COUNT(*) AS total FROM cached_media c " +
            "WHERE c.isNew = 1 AND c.available = 1 AND NOT EXISTS " +
            "(SELECT 1 FROM media_files m WHERE m.creatorId = c.creatorId AND m.mediaId = c.mediaId) " +
            "GROUP BY c.creatorId",
    )
    fun observeNewCounts(): Flow<List<NewCount>>

    @Query("DELETE FROM cached_media")
    suspend fun clearMedia(): Int

    @Query("DELETE FROM cached_creators")
    suspend fun clearCreators(): Int

    @Query("SELECT COUNT(*) FROM cached_media")
    suspend fun mediaCount(): Int
}

data class IdPath(val id: Long, val filePath: String)

/** Álbum importado existente. */
data class AlbumRow(val id: Long, val name: String)

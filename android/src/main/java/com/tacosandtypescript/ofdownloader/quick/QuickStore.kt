package com.tacosandtypescript.ofdownloader.quick

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/** Estados de un enlace en la bandeja del descargador rápido. */
object QuickStatus {
    const val WAITING = "WAITING"
    const val ANALYZING = "ANALYZING"
    const val DOWNLOADING = "DOWNLOADING"
    const val DONE = "DONE"
    const val ERROR = "ERROR"
    const val CANCELLED = "CANCELLED"

    /** Estados en los que el enlace todavía tiene trabajo pendiente. */
    val IN_FLIGHT = listOf(WAITING, ANALYZING, DOWNLOADING)
}

/**
 * Una entrada de la bandeja. Solo guarda la forma canónica del enlace (sin query ni datos de sesión),
 * nunca el enlace completo.
 */
@Entity(tableName = "quick_links")
data class QuickLinkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Nombre de [ProviderId]: `X` o `DIRECT`. */
    val provider: String,
    val canonicalUrl: String,
    val title: String,
    val status: String,
    /** Etiqueta de la calidad elegida, vacía hasta que se analiza. */
    val quality: String,
    val message: String,
    val bytesDone: Long,
    /** Bytes totales conocidos; 0 si se desconocen. */
    val bytesTotal: Long,
    /** Id del medio en la bóveda cuando está guardado; 0 si no. */
    val mediaId: Long,
    /** Álbum de la bóveda donde está guardado; 0 si no. */
    val albumId: Long,
    val createdAt: Long,
    val updatedAt: Long,
)

@Dao
interface QuickLinkDao {
    @Query("SELECT * FROM quick_links ORDER BY createdAt DESC, id DESC LIMIT 50")
    fun observeRecent(): Flow<List<QuickLinkEntity>>

    @Insert
    suspend fun insert(item: QuickLinkEntity): Long

    @Query("SELECT * FROM quick_links WHERE id = :id")
    suspend fun byId(id: Long): QuickLinkEntity?

    @Query("SELECT * FROM quick_links WHERE status IN (:statuses)")
    suspend fun withStatus(statuses: List<String>): List<QuickLinkEntity>

    @Query("SELECT COUNT(*) FROM quick_links WHERE canonicalUrl = :url AND status IN (:statuses)")
    suspend fun countWith(url: String, statuses: List<String>): Int

    /** Escrituras del procesador: nunca pisan una cancelación. */
    @Query("UPDATE quick_links SET status = :status, message = :message, updatedAt = :now WHERE id = :id AND status != 'CANCELLED'")
    suspend fun advance(id: Long, status: String, message: String, now: Long): Int

    @Query("UPDATE quick_links SET title = :title, quality = :quality, bytesTotal = :total, updatedAt = :now WHERE id = :id AND status != 'CANCELLED'")
    suspend fun setResolved(id: Long, title: String, quality: String, total: Long, now: Long): Int

    @Query("UPDATE quick_links SET bytesDone = :done, bytesTotal = :total, updatedAt = :now WHERE id = :id AND status = 'DOWNLOADING'")
    suspend fun setProgress(id: Long, done: Long, total: Long, now: Long): Int

    @Query(
        "UPDATE quick_links SET status = :status, message = :message, mediaId = :mediaId, albumId = :albumId, " +
            "bytesDone = :done, updatedAt = :now WHERE id = :id AND status != 'CANCELLED'",
    )
    suspend fun complete(id: Long, status: String, message: String, mediaId: Long, albumId: Long, done: Long, now: Long): Int

    /** Cancelación de quien procesa: fija el estado final aunque llegue tarde. */
    @Query("UPDATE quick_links SET status = 'CANCELLED', message = :message, updatedAt = :now WHERE id = :id")
    suspend fun forceCancelled(id: Long, message: String, now: Long): Int

    /** Cancelación pedida por el usuario antes de empezar. */
    @Query("UPDATE quick_links SET status = 'CANCELLED', message = :message, updatedAt = :now WHERE id = :id AND status = 'WAITING'")
    suspend fun cancelWaiting(id: Long, message: String, now: Long): Int

    @Query("UPDATE quick_links SET status = 'WAITING', message = :message, updatedAt = :now WHERE id = :id AND status = 'ERROR'")
    suspend fun requeue(id: Long, message: String, now: Long): Int

    /** Quita una entrada que ya no está en curso. */
    @Query("DELETE FROM quick_links WHERE id = :id AND status NOT IN (:inFlight)")
    suspend fun deleteFinished(id: Long, inFlight: List<String>): Int

    @Query("DELETE FROM quick_links WHERE status NOT IN (:inFlight)")
    suspend fun clearFinished(inFlight: List<String>): Int
}

/** Base de datos propia del descargador rápido. Separada de la de descargas y creadores a propósito. */
@Database(entities = [QuickLinkEntity::class], version = 1, exportSchema = false)
abstract class QuickDatabase : RoomDatabase() {
    abstract fun links(): QuickLinkDao

    companion object {
        fun create(context: Context): QuickDatabase =
            Room.databaseBuilder(context.applicationContext, QuickDatabase::class.java, "quick_links.db").build()
    }
}

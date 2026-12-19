@file:OptIn(kotlinx.coroutines.FlowPreview::class)

package com.tacosandtypescript.ofdownloader.gallery

import com.tacosandtypescript.ofdownloader.data.AppDatabase
import com.tacosandtypescript.ofdownloader.data.CreatorSummary
import com.tacosandtypescript.ofdownloader.data.MediaFileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.withContext
import com.tacosandtypescript.ofdownloader.storage.MediaVault

/** Acceso a los medios descargados: índice en Room y archivos en disco. */
class GalleryRepository(
    private val database: AppDatabase,
    private val vault: MediaVault,
) {
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Default)

    /**
     * Una sola consulta compartida por todas las pantallas. Mantiene el último resultado en memoria (solo metadatos)
     * hasta 60 s tras dejar de usarse: al volver a una pantalla aparece al instante y se refresca en segundo plano.
     * Las ráfagas de cambios (p. ej. muchas descargas seguidas) se agrupan para no redibujar en cada fila.
     */
    private fun <T> Flow<List<T>>.shared(name: String): StateFlow<List<T>?> =
        smooth().onEach { com.tacosandtypescript.ofdownloader.ui.UiPerf.count(name) }
            .map<List<T>, List<T>?> { it }
            .stateIn(scope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 60_000, replayExpirationMillis = 60_000), null)

    private fun <T> Flow<T>.smooth(ms: Long = 120): Flow<T> = flow {
        var first = true
        emitAll(this@smooth.debounce { if (first) { first = false; 0L } else ms })
    }

    private val creatorsShared by lazy { database.media().observeCreators().shared("db_creators") }
    private val favoritesShared by lazy { database.media().observeFavorites().shared("db_favorites") }
    private val mediaShared = object : LinkedHashMap<Long, StateFlow<List<MediaFileEntity>?>>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, StateFlow<List<MediaFileEntity>?>>) = size > 4
    }

    /** `null` = todavía sin cargar (distinto de «vacío»). */
    fun creatorsState(): StateFlow<List<CreatorSummary>?> = creatorsShared
    fun favoritesState(): StateFlow<List<MediaFileEntity>?> = favoritesShared
    fun creatorMediaState(creatorId: Long): StateFlow<List<MediaFileEntity>?> = synchronized(mediaShared) {
        mediaShared.getOrPut(creatorId) {
            (if (creatorId == FAVORITES) database.media().observeFavorites() else database.media().observeByCreator(creatorId)).shared("db_creator_media")
        }
    }

    fun observeCreators(): Flow<List<CreatorSummary>> = creatorsShared.filterNotNull()

    /** `FAVORITES` es un álbum virtual con los favoritos de todos los creadores. */
    fun observeCreatorMedia(creatorId: Long): Flow<List<MediaFileEntity>> = creatorMediaState(creatorId).filterNotNull()

    fun observeQuality(creatorId: Long): Flow<List<com.tacosandtypescript.ofdownloader.data.QualityCount>> = database.media().observeQuality(creatorId)

    /** Todos los archivos de los creadores indicados (para compartir por lotes). */
    suspend fun filesOfCreators(ids: Collection<Long>): List<MediaFileEntity> = withContext(Dispatchers.IO) {
        ids.flatMap { database.media().byCreator(it) }.sortedBy { it.downloadedAt }
    }

    fun observeFavorites(): Flow<List<MediaFileEntity>> = favoritesShared.filterNotNull()

    suspend fun setFavorite(ids: Collection<Long>, favorite: Boolean) {
        if (ids.isNotEmpty()) database.media().setFavorite(ids.toList(), favorite)
    }

    companion object {
        const val FAVORITES = -1L
    }

    suspend fun deleteFile(item: MediaFileEntity) {
        withContext(Dispatchers.IO) {
            vault.deleteMedia(item.filePath)
            database.media().deleteById(item.id)
        }
    }

    suspend fun deleteCreator(creatorId: Long, username: String) {
        withContext(Dispatchers.IO) {
            database.media().pathsByCreator(creatorId).forEach { vault.deleteMedia(it) }
            database.media().deleteByCreator(creatorId)
        }
    }

    /** Resumen previo a una eliminación masiva: cuántos archivos y cuánto espacio se liberará. */
    data class DeletePreview(val files: Int, val bytes: Long)

    /** Resultado verificado de una eliminación. */
    data class DeleteResult(val files: Int, val bytesFreed: Long, val leftovers: Int)

    suspend fun previewDelete(creatorIds: Collection<Long>): DeletePreview = withContext(Dispatchers.IO) {
        val files = database.media().filesOf(creatorIds.toList())
        DeletePreview(files.size, files.sumOf { vault.diskBytesFor(it.filePath) })
    }

    /**
     * Elimina todo el contenido de los creadores indicados. Orden pensado para que una interrupción no deje
     * la galería inconsistente: primero se quita el índice (los archivos huérfanos ya no se ven y los barre
     * [reconcile]) y luego los archivos, la miniatura y los parciales. No toca sesión, perfiles ni ajustes,
     * ni el caché de publicaciones (sirve para volver a sincronizar).
     */
    suspend fun deleteCreators(creatorIds: Collection<Long>, onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }): DeleteResult =
        withContext(Dispatchers.IO) {
            val rows = database.media().filesOf(creatorIds.toList())
            val bytes = rows.sumOf { vault.diskBytesFor(it.filePath) }
            rows.chunked(50).forEach { chunk -> database.media().deleteByIds(chunk.map { it.id }) }
            var done = 0
            rows.forEach { row ->
                vault.deleteMedia(row.filePath)
                onProgress(++done, rows.size)
            }
            val leftovers = rows.count { !vault.isFullyRemoved(it.filePath) }
            vault.clearMemoryCaches()
            DeleteResult(rows.size, bytes, leftovers)
        }

    /** Quita del índice lo que ya no existe en disco y borra de la bóveda lo que no está en el índice. */
    suspend fun reconcile(): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val missing = database.media().allPaths().filter { !java.io.File(it.filePath).isFile }
        missing.chunked(50).forEach { chunk -> database.media().deleteByIds(chunk.map { it.id }) }
        val swept = vault.sweepOrphans(database.media().everyPath().toSet())
        missing.size to swept.first
    }

    suspend fun deleteEverything() {
        withContext(Dispatchers.IO) {
            vault.deleteAll()
            database.media().deleteAll()
        }
    }

    suspend fun storageUsedBytes(): Long = withContext(Dispatchers.IO) {
        vault.encryptedSizeBytes()
    }

    /** Espacio libre en la partición donde está la galería. */
    fun freeBytes(): Long = vault.root.parentFile?.usableSpace ?: 0L
}

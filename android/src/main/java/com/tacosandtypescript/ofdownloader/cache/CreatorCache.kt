package com.tacosandtypescript.ofdownloader.cache

import coil3.SingletonImageLoader
import coil3.PlatformContext
import com.tacosandtypescript.ofdownloader.data.AppDatabase
import com.tacosandtypescript.ofdownloader.data.CachedCreatorEntity
import com.tacosandtypescript.ofdownloader.data.CachedMediaEntity
import com.tacosandtypescript.ofdownloader.engine.MediaExtraction
import com.tacosandtypescript.ofdownloader.engine.MediaKind
import com.tacosandtypescript.ofdownloader.engine.MediaStatus
import com.tacosandtypescript.ofdownloader.engine.OfApiClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.json.JSONObject

/**
 * Caché persistente de creadores y sus medios: solo metadatos y direcciones de miniatura.
 * Los archivos descargados viven en la galería y no se tocan aquí.
 */
class CreatorCache(private val database: AppDatabase) {
    private val dao = database.cache()
    @Volatile private var progressPage = 0

    fun observeCreator(username: String) = dao.observeCreator(username)
    fun observeMedia(creatorId: Long) = dao.observeMedia(creatorId)
    suspend fun creator(username: String): CachedCreatorEntity? = dao.creatorByUsername(username)

    sealed interface Result {
        /** Datos al día: se consultó la API (o el caché era reciente). */
        data class Updated(val newPosts: Int, val skipped: Boolean) : Result
        /** No se pudo actualizar; el caché anterior se conserva intacto. */
        data class Offline(val message: String) : Result
    }

    /**
     * Actualiza un creador, de lo más nuevo a lo más antiguo.
     * - Normal: revisa las publicaciones más recientes (pocas páginas) para detectar lo nuevo.
     * - [loadOlder]: continúa hacia atrás desde donde se quedó la carga anterior.
     * Sin [force], un caché de menos de [FRESH_MS] no consulta la API. El caché anterior nunca se borra.
     * [onProgress] recibe el número de publicaciones revisadas.
     */
    suspend fun refresh(
        client: OfApiClient,
        username: String,
        force: Boolean,
        loadOlder: Boolean = false,
        onProgress: (Int) -> Unit = {},
    ): Result {
        val cached = dao.creatorByUsername(username)
        val now = System.currentTimeMillis()
        if (!force && !loadOlder && cached != null && cached.syncedAt > 0 && now - cached.syncedAt < FRESH_MS) {
            return Result.Updated(0, skipped = true)
        }
        return try {
            val profile = client.profile(username)
            val id = profile.optLong("id")
            if (id <= 0) return Result.Offline("OnlyFans no devolvió ese perfil.")
            var newest = cached?.newestPostMs ?: 0L
            var oldest = cached?.oldestPostMs ?: 0L
            suspend fun save(syncedAt: Long) = dao.upsertCreator(creatorFrom(profile, id, syncedAt, newest, oldest))
            // La ficha se guarda ya, para que la pantalla pueda mostrar los medios según llegan.
            save(cached?.syncedAt ?: 0L)

            val firstLoad = oldest == 0L
            val continuing = loadOlder && oldest > 0
            var cursor: Double? = if (continuing) oldest / 1000.0 else null
            val normalRefresh = !loadOlder && !firstLoad
            val maxPages = when {
                loadOlder -> OLDER_PAGES
                firstLoad -> FIRST_PAGES
                else -> REFRESH_PAGES
            }
            var seen = 0
            var pages = 0
            progressPage = 0
            var exhausted = false
            while (pages < maxPages) {
                progressPage = pages + 1
                val page = client.timelineNewestFirst(id, cursor)
                pages++
                val fetched = page.items.flatMap { mediaRows(id, it) }
                val known = fetched.chunked(400).flatMap { dao.existing(id, it.map { row -> row.mediaId }) }
                    .associateBy { it.mediaId }
                // Un medio nuevo en una sincronización normal es «nuevo»; lo que ya estaba conserva su estado.
                val rows = fetched.map { row ->
                    val old = known[row.mediaId]
                    if (old != null) {
                        row.copy(isNew = old.isNew, firstSeenAt = old.firstSeenAt, failedAt = old.failedAt)
                    } else {
                        row.copy(isNew = normalRefresh, firstSeenAt = now)
                    }
                }
                if (rows.isNotEmpty()) dao.upsertMedia(rows)
                val fullyKnown = fetched.all { it.mediaId in known }
                for (post in page.items) {
                    val published = MediaExtraction.publishedAtMs(post) ?: continue
                    newest = maxOf(newest, published)
                    if (firstLoad || continuing) oldest = if (oldest <= 0) published else minOf(oldest, published)
                }
                seen += page.items.size
                save(cached?.syncedAt ?: 0L)
                onProgress(seen)
                if (!page.hasMore || page.items.isEmpty() || page.nextCursor == (cursor ?: -1.0)) {
                    exhausted = true
                    break
                }
                // Sincronización normal: al llegar a una página ya conocida no hay nada más nuevo detrás.
                if (normalRefresh && fullyKnown) break
                cursor = page.nextCursor
                delay(PAGE_DELAY_MS)
            }
            if ((firstLoad || continuing) && exhausted) oldest = -1L
            save(now)
            Result.Updated(seen, skipped = false)
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Result.Offline("${exception.message ?: "No se pudo actualizar."} (página $progressPage)")
        }
    }

    /** Borra metadatos y miniaturas en disco. No toca descargas, galería, sesión ni ajustes. */
    suspend fun clearAll(context: PlatformContext) {
        dao.clearMedia()
        dao.clearCreators()
        val loader = SingletonImageLoader.get(context)
        loader.memoryCache?.clear()
        loader.diskCache?.clear()
    }

    private fun creatorFrom(profile: JSONObject, id: Long, now: Long, newest: Long, oldest: Long) = CachedCreatorEntity(
        id = id,
        username = profile.optString("username"),
        name = profile.optString("name").ifBlank { profile.optString("username") },
        avatarUrl = profile.optString("avatar").takeIf { it.startsWith("https://") }.orEmpty(),
        about = profile.optString("rawAbout").ifBlank { profile.optString("about") }
            .replace(Regex("<[^>]*>"), " ").replace(Regex("\\s+"), " ").trim(),
        postsCount = profile.optInt("postsCount", 0),
        photosCount = profile.optInt("photosCount", 0),
        videosCount = profile.optInt("videosCount", 0),
        syncedAt = now,
        newestPostMs = newest,
        oldestPostMs = oldest,
    )

    private fun mediaRows(creatorId: Long, post: JSONObject): List<CachedMediaEntity> {
        val list = post.optJSONArray("media") ?: return emptyList()
        val postId = post.optLong("id")
        val published = MediaExtraction.publishedAtMs(post) ?: 0L
        val text = (post.optString("rawText").ifBlank { post.optString("text") })
            .replace(Regex("<[^>]*>"), " ").replace(Regex("\\s+"), " ").trim().take(300)
        return (0 until list.length()).mapNotNull { index ->
            val media = list.optJSONObject(index) ?: return@mapNotNull null
            val candidate = MediaExtraction.classify(media)
            val kind = candidate.kind ?: return@mapNotNull null
            if (candidate.mediaId <= 0) return@mapNotNull null
            CachedMediaEntity(
                creatorId = creatorId,
                mediaId = candidate.mediaId,
                postId = postId,
                kind = if (kind == MediaKind.VIDEO) "VIDEO" else "IMAGE",
                thumbUrl = MediaExtraction.thumbOf(media),
                available = candidate.status == MediaStatus.DIRECT,
                durationMs = (media.optDouble("duration", 0.0) * 1000).toLong().coerceAtLeast(0L),
                publishedAt = published,
                postText = text,
            )
        }
    }

    private companion object {
        const val FRESH_MS = 10 * 60 * 1000L
        const val FIRST_PAGES = 4
        const val REFRESH_PAGES = 12
        const val OLDER_PAGES = 6
        const val PAGE_DELAY_MS = 400L
    }
}

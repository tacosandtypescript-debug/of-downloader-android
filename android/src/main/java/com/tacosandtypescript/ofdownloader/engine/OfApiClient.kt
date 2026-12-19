package com.tacosandtypescript.ofdownloader.engine

import com.tacosandtypescript.ofdownloader.auth.SessionCredentials
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.math.BigDecimal
import java.net.URLEncoder

/** Error de la API. El mensaje nunca incluye credenciales. */
class ApiException(message: String, val status: Int = 0, cause: Throwable? = null) : Exception(message, cause) {
    companion object {
        /** La API respondió, pero con otra cuenta distinta a la de la sesión. */
        const val ACCOUNT_MISMATCH = -1
    }
}

/** Categorías de publicaciones que recorre una descarga completa (igual que el motor iOS). */
enum class PostCategory(val path: String) {
    TIMELINE("posts"),
    ARCHIVED("posts/archived"),
    STREAMS("posts/streams"),
}

data class PostPage(val items: List<JSONObject>, val nextCursor: Double, val hasMore: Boolean)

/** Cliente firmado de la API de OnlyFans, con reintentos. Port de `OnlyFansApi` (ios/of_ios/api.py). */
class OfApiClient(
    private val session: SessionCredentials,
    private val rules: SigningRulesStore,
) {
    suspend fun me(): JSONObject {
        com.tacosandtypescript.ofdownloader.ui.UiPerf.count("api_me")
        val account = getObject("$API_ROOT/users/me")
        if (account.optLong("id", -1).toString() != session.authId) {
            throw ApiException("OnlyFans no devolvió la cuenta correspondiente a la sesión importada.", ApiException.ACCOUNT_MISMATCH)
        }
        return account
    }

    suspend fun profile(username: String): JSONObject =
        getObject("$API_ROOT/users/${encodePath(username)}")

    suspend fun post(postId: Long): JSONObject =
        getObject("$API_ROOT/posts/$postId?skip_users=all")

    suspend fun subscriptions(): List<JSONObject> =
        com.tacosandtypescript.ofdownloader.subscriptions.SubscriptionsReader(::getJson).read()

    /** Una página de publicaciones. `cursor` es `afterPublishTime` de la página anterior. */
    suspend fun postsPage(modelId: Long, category: PostCategory, cursor: Double?): PostPage {
        var query = "limit=100&order=publish_date_asc&skip_users=all&skip_users_dups=1&format=infinite"
        if (category == PostCategory.TIMELINE) query += "&pinned=0"
        if (cursor != null) query += "&afterPublishTime=${cursorParam(cursor)}"
        val url = "$API_ROOT/users/$modelId/${category.path}?$query"
        val (batch, hasMore) = itemsAndMore(getJson(url))

        var maxTime = cursor ?: 0.0
        for (post in batch) {
            val candidate = publishTimeSeconds(post) ?: continue
            if (candidate > maxTime) maxTime = candidate
        }
        return PostPage(batch, maxTime, hasMore == true)
    }

    /**
     * Página de publicaciones de la línea de tiempo, de la más nueva a la más antigua.
     * `before` es la fecha (segundos) de la publicación más antigua ya vista. Solo lectura de metadatos.
     */
    suspend fun timelineNewestFirst(modelId: Long, before: Double?): PostPage {
        var query = "limit=50&order=publish_date_desc&skip_users=all&skip_users_dups=1&format=infinite&pinned=0"
        if (before != null) query += "&beforePublishTime=${cursorParam(before)}"
        val (batch, hasMore) = itemsAndMore(getJson("$API_ROOT/users/$modelId/posts?$query"))
        var oldest = before ?: Double.MAX_VALUE
        for (post in batch) {
            val candidate = publishTimeSeconds(post) ?: continue
            if (candidate < oldest) oldest = candidate
        }
        return PostPage(batch, if (oldest == Double.MAX_VALUE) 0.0 else oldest, hasMore == true)
    }

    private suspend fun getObject(url: String): JSONObject {
        val data = getJson(url)
        require(data is JSONObject) { "La API devolvió una respuesta inesperada." }
        return data
    }

    /** GET firmado con reintentos. Renueva las reglas una vez si la firma se rechaza. */
    suspend fun getJson(url: String): Any = withContext(Dispatchers.IO) {
        com.tacosandtypescript.ofdownloader.ui.UiPerf.count("api_get")
        require(com.tacosandtypescript.ofdownloader.auth.AllowedHosts.isOnlyFansHost(java.net.URI(url).host)) {
            "Las consultas autenticadas solo se permiten a OnlyFans."
        }
        var forceRules = false
        var lastError: IOException? = null
        for (attempt in 0..MAX_RETRIES) {
            try {
                val headers = signedHeaders(url, forceRules)
                forceRules = false
                val response = Http.open(url, headers)
                try {
                    when (response.code) {
                        in 200..299 -> return@withContext JSONTokener(
                            String(Http.readBody(response, MAX_JSON_BYTES), Charsets.UTF_8),
                        ).nextValue()
                        400, 401, 403 -> {
                            // OnlyFans responde 400 «Please refresh the page» cuando la firma no vale.
                            // Se prueban las reglas que publican las fuentes y se conserva la que funcione.
                            if (attempt == 0) {
                                val current = rules.get(force = false)
                                for (alternative in rules.alternatives(current)) {
                                    val retry = Http.open(url, signedHeaders(url, false, alternative))
                                    try {
                                        if (retry.code in 200..299) {
                                            rules.commit(alternative)
                                            return@withContext JSONTokener(
                                                String(Http.readBody(retry, MAX_JSON_BYTES), Charsets.UTF_8),
                                            ).nextValue()
                                        }
                                    } finally {
                                        retry.connection.disconnect()
                                    }
                                }
                                forceRules = false
                                lastError = null
                            }
                            if (response.code == 400) throw ApiException(
                                ApiRejection.message(400, try { Http.readBody(response, 16 * 1024) } catch (_: Exception) { ByteArray(0) }),
                                400,
                            )
                            throw ApiException(
                                if (response.code == 401) "OnlyFans rechazó la autenticación (HTTP 401). Vuelve a conectar la cuenta."
                                else "OnlyFans denegó el acceso (HTTP 403). No se ha podido verificar la sesión.",
                                response.code,
                            )
                        }
                        429 -> {
                            delay(2_000L * (attempt + 1))
                            continue
                        }
                        else -> throw ApiException(
                            ApiRejection.message(response.code, try { Http.readBody(response, 16 * 1024) } catch (_: Exception) { ByteArray(0) }),
                            response.code,
                        )
                    }
                } finally {
                    response.connection.disconnect()
                }
            } catch (exception: IOException) {
                lastError = exception
                if (attempt < MAX_RETRIES) delay(1_000L * (attempt + 1))
            }
        }
        throw ApiException(
            if (lastError == null) "OnlyFans limitó las consultas (HTTP 429). Espera antes de actualizar."
            else "No se pudo completar la conexión con OnlyFans.",
            status = if (lastError == null) 429 else 0,
        )
    }

    private suspend fun signedHeaders(url: String, forceRules: Boolean, using: SigningRules? = null): Map<String, String> {
        val signing = using ?: rules.get(force = forceRules)
        val timestamp = System.currentTimeMillis().toString()
        return mapOf(
            "accept" to "application/json, text/plain, */*",
            "app-token" to signing.appToken,
            "user-id" to session.authId,
            "x-bc" to session.xBc,
            "referer" to "https://onlyfans.com/",
            "user-agent" to session.userAgent,
            "cookie" to "auth_id=${session.authId}; sess=${session.sess}",
            "sign" to signing.signature(url, session.authId, timestamp),
            "time" to timestamp,
        )
    }

    companion object {
        const val API_ROOT = "https://onlyfans.com/api2/v2"
        private const val MAX_RETRIES = 2
        private const val MAX_JSON_BYTES = 8 * 1024 * 1024

        /** OnlyFans rechaza el cursor sin parte decimal («Unsupported param format»): siempre con 6 decimales. */
        internal fun cursorParam(seconds: Double): String =
            BigDecimal.valueOf(seconds).setScale(6, java.math.RoundingMode.HALF_UP).toPlainString()

        private fun encodePath(value: String): String =
            URLEncoder.encode(value, "UTF-8").replace("+", "%20")

        private fun publishTimeSeconds(post: JSONObject): Double? {
            for (key in listOf("postedAtPrecise", "postedAt", "publishDate", "createdAt")) {
                if (!post.has(key) || post.isNull(key)) continue
                val value = post.get(key)
                val parsed = when (value) {
                    is Number -> value.toDouble()
                    is String -> value.toDoubleOrNull() ?: runCatching { java.time.Instant.parse(value).toEpochMilli() / 1000.0 }.getOrNull()
                    else -> null
                }
                if (parsed != null) return parsed
            }
            return null
        }

        /** Normaliza listas de OnlyFans sin asumir un solo envoltorio (`list`, `posts`, `items`, `data`). */
        internal fun itemsAndMore(data: Any?): Pair<List<JSONObject>, Boolean?> {
            when (data) {
                is JSONArray -> return objects(data) to null
                is JSONObject -> {
                    var batch: JSONArray? = null
                    for (key in listOf("list", "posts", "items")) {
                        if (batch == null) batch = data.optJSONArray(key)
                    }
                    if (batch == null) batch = data.optJSONArray("data")
                    if (batch == null) {
                        val nested = data.optJSONObject("data") ?: throw ApiException("OnlyFans no devolvió una lista de publicaciones reconocible.")
                        return itemsAndMore(nested)
                    }
                    val normalized = objects(batch)
                    var more: Boolean? = null
                    for (key in listOf("hasMore", "has_more", "hasNext", "has_next")) {
                        if (data.has(key)) {
                            more = data.opt(key) == true
                            break
                        }
                    }
                    if (more == null && normalized.size >= 100) more = true
                    return normalized to more
                }
                else -> throw ApiException("OnlyFans devolvió una lista de publicaciones con formato incorrecto.")
            }
        }

        private fun objects(array: JSONArray): List<JSONObject> =
            (0 until array.length()).map { array.optJSONObject(it)
                ?: throw ApiException("OnlyFans devolvió una publicación con formato incorrecto.") }
    }
}

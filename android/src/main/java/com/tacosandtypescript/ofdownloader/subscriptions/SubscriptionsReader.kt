package com.tacosandtypescript.ofdownloader.subscriptions

import com.tacosandtypescript.ofdownloader.engine.ApiException
import com.tacosandtypescript.ofdownloader.engine.OfApiClient
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI

/** GET de suscripciones activas: conserva todas las páginas y nunca confunde un error con lista vacía. */
class SubscriptionsReader(private val get: suspend (String) -> Any) {
    suspend fun read(): List<JSONObject> {
        val result = mutableListOf<JSONObject>()
        val seen = HashSet<Long>()
        var offset = 0
        while (true) {
            val data = get("${OfApiClient.API_ROOT}/subscriptions/subscribes?offset=$offset&limit=10&type=active&format=infinite")
            val (batch, more) = page(data)
            if (batch.isEmpty()) {
                if (more == true) throw ApiException("OnlyFans devolvió una página vacía indicando que había más resultados.")
                break
            }
            var added = 0
            for (item in batch) {
                val id = item.optLong("id", -1)
                if (id <= 0) throw ApiException("OnlyFans devolvió una suscripción sin identificador válido.")
                if (seen.add(id)) { result.add(item); added++ }
            }
            if (more == false || (more == null && batch.size < 10)) break
            if (added == 0) throw ApiException("OnlyFans repitió una página de suscripciones. No se puede garantizar la lista completa.")
            offset += batch.size
        }
        return result
    }

    internal fun page(data: Any): Pair<List<JSONObject>, Boolean?> {
        if (data is JSONArray) return objects(data) to null
        if (data !is JSONObject) throw ApiException("Formato de suscripciones no reconocido.")
        for (key in listOf("list", "posts", "items", "data")) {
            val value = data.opt(key)
            if (value is JSONArray) {
                val moreKey = listOf("hasMore", "has_more", "hasNext", "has_next").firstOrNull { data.has(it) }
                val more = moreKey?.let {
                    data.opt(it) as? Boolean ?: throw ApiException("Indicador de paginación no válido.")
                }
                return objects(value) to more
            }
        }
        data.optJSONObject("data")?.let { return page(it) }
        throw ApiException("OnlyFans no devolvió una lista de suscripciones reconocible.")
    }

    private fun objects(array: JSONArray): List<JSONObject> = (0 until array.length()).map {
        array.optJSONObject(it) ?: throw ApiException("OnlyFans devolvió una entrada de suscripción incorrecta.")
    }
}

/** Nombres de campos procedentes del normalizador de suscripciones del CLI existente. */
data class SubscriptionCreator(val id: Long, val username: String, val name: String, val avatar: String?) {
    companion object {
        fun from(json: JSONObject): SubscriptionCreator {
            val id = json.optLong("id", -1)
            val username = json.optString("username").trim()
            if (id <= 0 || !username.matches(Regex("[A-Za-z0-9_.-]+"))) {
                throw ApiException("OnlyFans devolvió un perfil sin identificador o nombre de usuario válido.")
            }
            val avatarValue = listOf("avatarUrl", "avatar_url", "avatar", "profilePicture", "profilePictureUrl", "profile_image")
                .firstNotNullOfOrNull { key ->
                    when (val value = json.opt(key)) {
                        is String -> value.takeIf { it.isNotBlank() }
                        is JSONObject -> listOf("url", "source", "src", "full", "fullSize")
                            .firstNotNullOfOrNull { (value.opt(it) as? String)?.takeIf(String::isNotBlank) }
                        else -> null
                    }
                }
            return SubscriptionCreator(id, username,
                json.optString("name").takeIf { it.isNotBlank() && it != "null" } ?: username,
                httpsUrl(avatarValue))
        }
    }
}

internal fun httpsUrl(value: String?): String? {
    if (value == null) return null
    val uri = runCatching { URI(value) }.getOrNull() ?: return null
    return value.takeIf { uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null }
}

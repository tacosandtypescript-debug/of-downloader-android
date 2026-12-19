package com.tacosandtypescript.ofdownloader.ui

import com.tacosandtypescript.ofdownloader.subscriptions.SubscriptionCreator
import org.json.JSONObject

/**
 * Caché en memoria (nunca en disco) de datos ya obtenidos de la API y de cifras de pantalla, para que Inicio y
 * Creadores aparezcan al instante al volver y solo se revaliden en segundo plano cuando han caducado.
 * Solo metadatos; se asocia a la cuenta (authId) y se descarta si la sesión cambia.
 */
class UiCache {
    class Stamped<T>(val value: T, val at: Long, val account: String)

    @Volatile private var subs: Stamped<List<SubscriptionCreator>>? = null
    @Volatile private var profile: Stamped<JSONObject>? = null
    @Volatile var storageBytes: Long = -1L
    @Volatile var freeBytes: Long = -1L

    fun subscriptions(account: String?): Stamped<List<SubscriptionCreator>>? = subs?.takeIf { it.account == account }
    fun putSubscriptions(account: String, list: List<SubscriptionCreator>) { subs = Stamped(list, System.currentTimeMillis(), account) }

    fun profile(account: String?): Stamped<JSONObject>? = profile?.takeIf { it.account == account }
    fun putProfile(account: String, json: JSONObject) { profile = Stamped(json, System.currentTimeMillis(), account) }

    fun isFresh(s: Stamped<*>?, ttlMs: Long, now: Long = System.currentTimeMillis()) = s != null && now - s.at in 0 until ttlMs

    fun clear() { subs = null; profile = null; storageBytes = -1L; freeBytes = -1L }

    companion object {
        const val SUBSCRIPTIONS_TTL_MS = 10 * 60_000L
        const val PROFILE_TTL_MS = 5 * 60_000L
    }
}

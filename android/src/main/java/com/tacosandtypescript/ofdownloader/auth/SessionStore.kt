package com.tacosandtypescript.ofdownloader.auth

import com.tacosandtypescript.ofdownloader.security.SecureVault
import org.json.JSONException
import org.json.JSONObject

/** Guarda la sesión de OnlyFans cifrada con el Android Keystore. */
class SessionStore(private val vault: SecureVault) {

    fun load(): SessionCredentials? {
        val bytes = vault.getSecret(NAME) ?: return null
        return try {
            val json = JSONObject(String(bytes, Charsets.UTF_8))
            SessionCredentials(
                sess = json.getString("sess"),
                authId = json.getString("auth_id"),
                xBc = json.getString("x-bc"),
                userAgent = json.getString("user_agent"),
            )
        } catch (_: JSONException) {
            null
        } finally {
            bytes.fill(0)
        }
    }

    fun save(credentials: SessionCredentials) {
        val json = JSONObject()
            .put("sess", credentials.sess)
            .put("auth_id", credentials.authId)
            .put("x-bc", credentials.xBc)
            .put("user_agent", credentials.userAgent)
        val bytes = json.toString().toByteArray(Charsets.UTF_8)
        try {
            vault.putSecret(NAME, bytes)
        } finally {
            bytes.fill(0)
        }
    }

    /** Hay algo guardado (aunque esté dañado o incompleto). */
    fun exists(): Boolean = vault.getSecret(NAME)?.also { it.fill(0) } != null

    fun clear() {
        vault.removeSecret(NAME)
    }

    private companion object {
        const val NAME = "onlyfans_session"
    }
}

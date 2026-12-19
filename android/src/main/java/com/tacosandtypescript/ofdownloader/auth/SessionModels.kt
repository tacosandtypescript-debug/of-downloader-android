package com.tacosandtypescript.ofdownloader.auth

import java.security.MessageDigest

/** Credenciales de la sesión. `toString` nunca muestra los valores secretos. */
data class SessionCredentials(
    val sess: String,
    val authId: String,
    val xBc: String,
    val userAgent: String,
) {
    override fun toString(): String = "SessionCredentials(authId=***, sess=***, xBc=***, userAgent=***)"
}

object SessionValidator {
    private val LIMITS = mapOf("sess" to 4096, "auth_id" to 32, "x-bc" to 512, "user_agent" to 1024)

    /** Separa un header `Cookie` en nombre → valor, sin conservar duplicados. */
    fun parseCookieHeader(raw: String): Map<String, String> {
        val values = linkedMapOf<String, String>()
        for (part in raw.split(";")) {
            val separator = part.indexOf('=')
            if (separator <= 0) continue
            val name = part.substring(0, separator).trim()
            val value = part.substring(separator + 1).trim().removeSurrounding("\"")
            if (name.isNotEmpty()) values.putIfAbsent(name, value)
        }
        return values
    }

    /** Unifica los nombres que usan las distintas fuentes de cookies y almacenamiento. */
    fun normalize(raw: Map<String, String>): Map<String, String> {
        val values = linkedMapOf<String, String>()
        raw["sess"]?.let { values["sess"] = it }
        raw["auth_id"]?.let { values["auth_id"] = it }
        raw["userId"]?.let { values.putIfAbsent("auth_id", it) }
        raw["auth_uid"]?.let { values.putIfAbsent("auth_id", it) }
        for (key in listOf("x-bc", "x_bc", "bcTokenSha", "bcToken", "bc_token")) {
            raw[key]?.let { values.putIfAbsent("x-bc", it) }
        }
        return values
    }

    /**
     * Valida los valores y devuelve credenciales listas para usar.
     * Los mensajes de error nunca incluyen los valores.
     */
    fun validate(values: Map<String, String>): SessionCredentials {
        val missing = listOf("sess", "auth_id", "x-bc", "user_agent").filter { values[it].isNullOrBlank() }
        require(missing.isEmpty()) {
            "Faltan datos de la sesión: ${missing.joinToString { if (it == "user_agent") "User-Agent" else it }}."
        }
        val cleaned = LIMITS.mapValues { (key, limit) ->
            val value = values.getValue(key).trim()
            require(value.length <= limit && value.none { it.code < 32 }) { "El campo $key no tiene un formato válido." }
            value
        }
        require(cleaned.getValue("auth_id").all { it.isDigit() }) { "auth_id debe contener solo números." }
        return SessionCredentials(
            sess = cleaned.getValue("sess"),
            authId = cleaned.getValue("auth_id"),
            xBc = cleaned.getValue("x-bc"),
            userAgent = cleaned.getValue("user_agent"),
        )
    }

    /**
     * Valor de respaldo para `x-bc` cuando la web no lo expone (comportamiento heredado del
     * prototipo Android): SHA-1 de `auth_id:user_agent:sess`.
     */
    fun fallbackXBc(authId: String, userAgent: String, sess: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest("$authId:$userAgent:$sess".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}

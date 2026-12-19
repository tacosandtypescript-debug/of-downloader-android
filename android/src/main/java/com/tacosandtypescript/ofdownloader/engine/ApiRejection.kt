package com.tacosandtypescript.ofdownloader.engine

import org.json.JSONObject

/** Traduce únicamente mensajes conocidos exactos. Nunca refleja texto remoto arbitrario. */
object ApiRejection {
    fun message(status: Int, body: ByteArray): String {
        val known = runCatching {
            val json = JSONObject(body.toString(Charsets.UTF_8))
            json.optJSONObject("error")?.optString("message")?.trim()?.lowercase()
        }.getOrNull()
        val detail = when (known) {
            "invalid request", "invalid request." -> "El servidor indicó que la solicitud no es válida."
            "access denied", "access denied." -> "El servidor denegó el acceso."
            "invalid sign", "invalid signature", "invalid signature." -> "El servidor indicó que la firma de la solicitud no es válida."
            "please refresh the page", "please refresh the page." -> "El servidor solicita recargar la página de origen."
            else -> "El servidor no proporcionó un motivo reconocido que se pueda mostrar de forma segura."
        }
        return "OnlyFans rechazó la consulta (HTTP $status). $detail"
    }
}

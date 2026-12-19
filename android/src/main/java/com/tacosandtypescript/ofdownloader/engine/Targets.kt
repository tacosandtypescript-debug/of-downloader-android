package com.tacosandtypescript.ofdownloader.engine

import java.net.URI

/** Interpreta lo que escribe el usuario: un nombre, un enlace de perfil o un ID de publicación. */
object Targets {
    private val USERNAME = Regex("[A-Za-z0-9._-]{1,64}")
    private val ONLYFANS_HOSTS = setOf("onlyfans.com", "www.onlyfans.com")

    /** Nombre de usuario a partir de `usuario`, `@usuario` o `https://onlyfans.com/usuario`. */
    fun profileUsername(input: String): String? {
        val raw = input.trim()
        if (raw.isEmpty()) return null
        val candidate = if (raw.contains("://")) {
            val uri = runCatching { URI(raw) }.getOrNull() ?: return null
            val host = uri.host?.lowercase() ?: return null
            if (host !in ONLYFANS_HOSTS) return null
            uri.path.orEmpty().trim('/').substringBefore('/')
        } else {
            raw.trimStart('@')
        }
        return candidate.takeIf { USERNAME.matches(it) }
    }

    /** ID numérico de publicación a partir de un número o de `https://onlyfans.com/.../123456`. */
    fun postId(input: String): Long? {
        val raw = input.trim()
        raw.toLongOrNull()?.let { return if (it > 0) it else null }
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        if (host !in ONLYFANS_HOSTS) return null
        return uri.path.orEmpty().split('/').lastOrNull { it.isNotEmpty() }?.toLongOrNull()?.takeIf { it > 0 }
    }
}

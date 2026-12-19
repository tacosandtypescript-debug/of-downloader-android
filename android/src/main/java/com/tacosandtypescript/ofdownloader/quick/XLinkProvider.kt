package com.tacosandtypescript.ofdownloader.quick

import java.net.URI

/**
 * Proveedor de enlaces de X (antes Twitter).
 *
 * Reconoce y valida los enlaces de publicación y extrae el identificador. No descarga el vídeo: X solo
 * entrega sus variantes de vídeo mediante su API oficial, que requiere una cuenta de desarrollador con
 * acceso de pago. Esta versión no tiene esa integración y no intenta extraer el vídeo de la página.
 */
class XLinkProvider : LinkProvider {
    override val id = ProviderId.X

    /** Referencia a una publicación: usuario (si el enlace lo trae) e identificador numérico. */
    data class StatusRef(val user: String?, val statusId: String)

    override fun matches(url: String): Boolean = parse(url) != null

    override fun canonical(url: String): String {
        val ref = parse(url) ?: return QuickLinks.redact(url)
        return if (ref.user != null) "https://x.com/${ref.user}/status/${ref.statusId}"
        else "https://x.com/i/status/${ref.statusId}"
    }

    override fun titleHint(url: String): String {
        val ref = parse(url) ?: return "Publicación de X"
        return if (ref.user != null) "Publicación de X de @${ref.user}" else "Publicación de X ${ref.statusId}"
    }

    override suspend fun resolve(url: String): Resolution = Resolution.Unsupported(MESSAGE)

    companion object {
        const val MESSAGE =
            "Los vídeos de X necesitan acceso a su API oficial con una cuenta de desarrollador y una tarifa de pago. " +
                "Esta versión no tiene esa conexión configurada, así que no intenta extraer el vídeo de la página."

        private val HOSTS = setOf("x.com", "www.x.com", "mobile.x.com", "twitter.com", "www.twitter.com", "mobile.twitter.com")
        private val USER_STATUS = Regex("""/([A-Za-z0-9_]{1,15})/status/(\d{5,25})(?:/.*)?""")
        private val WEB_STATUS = Regex("""/i/(?:web/)?status/(\d{5,25})(?:/.*)?""")

        /** Extrae la publicación de un enlace de X, o `null` si el enlace no es de una publicación. */
        fun parse(url: String): StatusRef? {
            val uri = try {
                URI(url)
            } catch (_: Exception) {
                return null
            }
            if (!uri.scheme.equals("https", ignoreCase = true)) return null
            if (uri.host?.lowercase() !in HOSTS) return null
            val path = uri.rawPath ?: return null
            USER_STATUS.matchEntire(path)?.let { return StatusRef(it.groupValues[1], it.groupValues[2]) }
            WEB_STATUS.matchEntire(path)?.let { return StatusRef(null, it.groupValues[1]) }
            return null
        }
    }
}

package com.tacosandtypescript.ofdownloader.auth

/** Las cookies y cabeceras de la sesión de OnlyFans solo se envían a hosts de onlyfans.com. */
object AllowedHosts {
    /** Solo a estos hosts se envían las cookies de la sesión de OnlyFans. */
    fun isOnlyFansHost(host: String?): Boolean {
        val normalized = host?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return false
        return normalized == "onlyfans.com" || normalized.endsWith(".onlyfans.com")
    }
}

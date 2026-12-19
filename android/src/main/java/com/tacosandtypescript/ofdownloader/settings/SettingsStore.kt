package com.tacosandtypescript.ofdownloader.settings

import android.content.Context

/** Tipo de contenido que se descarga. */
enum class MediaFilter(val label: String) {
    ALL("Fotos y vídeos"),
    IMAGES("Solo fotos"),
    VIDEOS("Solo vídeos");

    companion object {
        fun fromName(name: String?): MediaFilter = entries.firstOrNull { it.name == name } ?: ALL
    }
}

/** Ajustes no sensibles (sin contraseñas ni credenciales). */
class SettingsStore(context: Context) : com.tacosandtypescript.ofdownloader.security.IntrusionConfig {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Minutos de inactividad antes de bloquear: 0 = al salir, -1 = nunca. */
    var autoLockMinutes: Int
        get() = prefs.getInt(KEY_AUTO_LOCK, DEFAULT_AUTO_LOCK)
        set(value) {
            prefs.edit().putInt(KEY_AUTO_LOCK, value).apply()
        }

    /** Minutos de inactividad en la galería antes de pedir el PIN. 0 = al salir de la galería. */
    var galleryLockMinutes: Int
        get() = prefs.getInt(KEY_GALLERY_LOCK, 0)
        set(value) {
            prefs.edit().putInt(KEY_GALLERY_LOCK, value).apply()
        }

    /** Detección de intrusos: registra los PIN incorrectos de la pantalla de bloqueo. */
    override var intrusionEnabled: Boolean
        get() = prefs.getBoolean(KEY_INTRUSION, true)
        set(value) { prefs.edit().putBoolean(KEY_INTRUSION, value).apply() }

    /** Fallos seguidos (1–3) que generan un evento de seguridad. */
    override var intrusionLimit: Int
        get() = prefs.getInt(KEY_INTRUSION_LIMIT, 3).coerceIn(1, 3)
        set(value) { prefs.edit().putInt(KEY_INTRUSION_LIMIT, value.coerceIn(1, 3)).apply() }

    /** Foto frontal del intento. Solo funciona si el usuario concedió el permiso de cámara. */
    override var intrusionPhoto: Boolean
        get() = prefs.getBoolean(KEY_INTRUSION_PHOTO, false)
        set(value) { prefs.edit().putBoolean(KEY_INTRUSION_PHOTO, value).apply() }

    /** `null` = nunca decidido todavía (instalación nueva o actualización de una versión sin asistente). */
    var onboardingDone: Boolean?
        get() = if (prefs.contains(KEY_ONBOARDING)) prefs.getBoolean(KEY_ONBOARDING, true) else null
        set(value) { prefs.edit().apply { if (value == null) remove(KEY_ONBOARDING) else putBoolean(KEY_ONBOARDING, value) }.apply() }

    var mediaFilter: MediaFilter
        get() = MediaFilter.fromName(prefs.getString(KEY_MEDIA_FILTER, null))
        set(value) {
            prefs.edit().putString(KEY_MEDIA_FILTER, value.name).apply()
        }

    companion object {
        /** Por defecto se bloquea al salir de la app (0). El usuario puede ampliarlo en Ajustes. */
        const val DEFAULT_AUTO_LOCK = 0
        val AUTO_LOCK_OPTIONS: List<Pair<Int, String>> = listOf(
            0 to "Al salir de la app",
            1 to "Tras 1 minuto",
            5 to "Tras 5 minutos",
            15 to "Tras 15 minutos",
            -1 to "Nunca",
        )
        private const val PREFS = "of_settings"
        val GALLERY_LOCK_OPTIONS: List<Pair<Int, String>> = listOf(0 to "Al salir", 1 to "1 min", 5 to "5 min", 15 to "15 min")
        private const val KEY_GALLERY_LOCK = "gallery_lock_minutes"
        private const val KEY_AUTO_LOCK = "auto_lock_minutes"
        private const val KEY_INTRUSION = "intrusion_enabled"
        private const val KEY_INTRUSION_LIMIT = "intrusion_limit"
        private const val KEY_INTRUSION_PHOTO = "intrusion_photo"
        private const val KEY_ONBOARDING = "onboarding_done"
        private const val KEY_MEDIA_FILTER = "media_filter"
    }
}

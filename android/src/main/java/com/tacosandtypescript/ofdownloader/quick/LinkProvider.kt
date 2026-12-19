package com.tacosandtypescript.ofdownloader.quick

enum class ProviderId(val label: String) {
    X("X"),
    DIRECT("Enlace directo"),
}

/** Una forma de obtener el vídeo. [url] es el enlace de descarga: solo vive en memoria y nunca se guarda. */
data class VideoOption(
    val label: String,
    val url: String,
    /** Altura en píxeles; 0 si se desconoce. */
    val height: Int,
    /** Bitrate en bits por segundo; 0 si se desconoce. */
    val bitrate: Long,
    /** Tamaño en bytes; -1 si se desconoce. */
    val sizeBytes: Long,
)

sealed interface Resolution {
    data class Ready(val title: String, val options: List<VideoOption>) : Resolution

    /** La plataforma o el formato no se pueden descargar con esta versión de la app. */
    data class Unsupported(val message: String) : Resolution

    /** El contenido no existe, ya no está disponible o el servidor lo rechaza. */
    data class Unavailable(val message: String) : Resolution

    /** Error transitorio, por ejemplo de red. Se puede reintentar. */
    data class Failed(val message: String) : Resolution
}

/**
 * Un proveedor reconoce sus enlaces y sabe qué vídeos ofrecen. Para añadir una plataforma basta con
 * implementar esta interfaz y registrarla en [QuickDownloadManager].
 */
interface LinkProvider {
    val id: ProviderId

    /** Si el proveedor reconoce el enlace. No usa red. */
    fun matches(url: String): Boolean

    /** Forma sin parámetros ni datos de sesión. Es la clave de la cola y lo único que se guarda. */
    fun canonical(url: String): String

    /** Título provisional mientras se analiza el enlace. */
    fun titleHint(url: String): String

    /** Analiza el enlace y devuelve las opciones de vídeo, o el motivo por el que no se pueden obtener. */
    suspend fun resolve(url: String): Resolution
}

/** Mejor opción: la de mayor altura y, a igualdad, la de mayor bitrate. */
fun List<VideoOption>.best(): VideoOption? =
    maxWithOrNull(compareBy<VideoOption> { it.height }.thenBy { it.bitrate })

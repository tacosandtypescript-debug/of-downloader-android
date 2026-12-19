package com.tacosandtypescript.ofdownloader.gallery

enum class SortOrder(val label: String) {
    NEWEST("Más recientes primero"),
    OLDEST("Más antiguos primero"),
    NAME("Nombre del creador"),
    DOWNLOADED("Fecha de descarga"),
}

/** Campos necesarios para ordenar, independientes de Room. */
data class SortKeys(
    val name: String,
    val creator: String,
    val publishedAt: Long,
    val downloadedAt: Long,
)

object GallerySort {
    fun comparator(order: SortOrder): Comparator<SortKeys> = when (order) {
        SortOrder.NEWEST -> compareByDescending<SortKeys> { it.publishedAt }
            .thenByDescending { it.downloadedAt }
            .thenBy { it.name }
        SortOrder.OLDEST -> compareBy<SortKeys> { it.publishedAt }
            .thenBy { it.downloadedAt }
            .thenBy { it.name }
        SortOrder.NAME -> compareBy<SortKeys> { it.creator.lowercase() }
            .thenByDescending { it.publishedAt }
            .thenBy { it.name }
        SortOrder.DOWNLOADED -> compareByDescending<SortKeys> { it.downloadedAt }
            .thenByDescending { it.publishedAt }
            .thenBy { it.name }
    }

    fun <T> sortItems(items: List<T>, order: SortOrder, keys: (T) -> SortKeys): List<T> {
        val comparator = comparator(order)
        return items.sortedWith(Comparator { a, b -> comparator.compare(keys(a), keys(b)) })
    }

    /** Búsqueda sin distinguir mayúsculas: true si alguno de los campos contiene el texto. */
    fun matchesQuery(query: String, vararg fields: String): Boolean {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) return true
        return fields.any { it.lowercase().contains(needle) }
    }
}

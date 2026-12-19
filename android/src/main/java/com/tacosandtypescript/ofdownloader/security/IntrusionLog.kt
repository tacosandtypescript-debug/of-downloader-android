package com.tacosandtypescript.ofdownloader.security

import com.tacosandtypescript.ofdownloader.storage.DekWrapper
import com.tacosandtypescript.ofdownloader.storage.VaultReader
import com.tacosandtypescript.ofdownloader.storage.VaultWriter
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** Estado de un incidente en el historial. */
enum class IncidentStatus(val label: String) {
    /** Fallos por debajo del límite: solo se registra. */
    LOGGED("Registrado"),
    /** Se alcanzó el límite y el propietario aún no lo ha visto. */
    PENDING("Pendiente de revisar"),
    /** El propietario lo vio (ventana de aviso o detalles). */
    SEEN("Revisado"),
    DISMISSED("Descartado"),
}

/** Resultado de intentar hacer la foto del intento. */
enum class PhotoState(val label: String) {
    CAPTURED("Foto guardada"),
    NOT_REQUESTED("Foto no habilitada"),
    NO_PERMISSION("Sin permiso de cámara"),
    UNAVAILABLE("Cámara no disponible"),
    NONE("Sin foto"),
}

data class Incident(
    val id: String,
    val firstAt: Long,
    val lastAt: Long,
    val attempts: Int,
    val triggered: Boolean,
    val status: IncidentStatus,
    val photoState: PhotoState,
    /** Nombre del archivo cifrado de la foto (opaco), o `null`. */
    val photo: String?,
)

/**
 * Registro de incidentes cifrado en reposo (AES-256-GCM, mismo formato `.ofm` que los medios).
 * Una sola lista pequeña en `security/incidents.ofm`; las fotos son archivos cifrados aparte.
 * Nunca contiene el PIN introducido ni datos del dispositivo.
 */
class IntrusionLog(private val dir: File, private val wrapper: DekWrapper) {
    private val file = File(dir, "incidents.ofm")
    private val photos = File(dir, "p")
    private var cache: MutableList<Incident>? = null

    init { photos.mkdirs() }

    fun photoFile(name: String): File = File(photos, name)

    @Synchronized
    fun all(): List<Incident> = load().sortedByDescending { it.lastAt }

    @Synchronized
    fun get(id: String): Incident? = load().firstOrNull { it.id == id }

    @Synchronized
    fun pending(): List<Incident> = load().filter { it.status == IncidentStatus.PENDING }.sortedByDescending { it.lastAt }

    @Synchronized
    fun upsert(incident: Incident) {
        val list = load()
        val i = list.indexOfFirst { it.id == incident.id }
        if (i >= 0) list[i] = incident else list.add(incident)
        save(list)
    }

    @Synchronized
    fun setStatus(ids: Collection<String>, status: IncidentStatus) {
        val list = load()
        var changed = false
        list.indices.forEach { i ->
            if (list[i].id in ids && list[i].status != status) { list[i] = list[i].copy(status = status); changed = true }
        }
        if (changed) save(list)
    }

    @Synchronized
    fun delete(ids: Collection<String>) {
        val list = load()
        list.filter { it.id in ids }.forEach { it.photo?.let { p -> wipe(photoFile(p)) } }
        save(list.filterNot { it.id in ids }.toMutableList())
    }

    @Synchronized
    fun deleteAll() {
        photos.listFiles()?.forEach { wipe(it) }
        cache = mutableListOf()
        wipe(file)
    }

    /** Sobrescribe con ceros y borra. */
    private fun wipe(f: File) {
        if (!f.exists()) return
        try {
            java.io.RandomAccessFile(f, "rw").use { r ->
                val z = ByteArray(64 * 1024); var left = r.length(); r.seek(0)
                while (left > 0) { val n = minOf(left, z.size.toLong()).toInt(); r.write(z, 0, n); left -= n }
                r.fd.sync()
            }
        } catch (_: IOException) {}
        f.delete()
    }

    private fun load(): MutableList<Incident> {
        cache?.let { return it }
        val list = mutableListOf<Incident>()
        if (file.isFile) {
            try {
                VaultReader(file, wrapper).use { r ->
                    val arr = JSONArray(String(r.inputStream().readBytes(), Charsets.UTF_8))
                    for (i in 0 until arr.length()) list += fromJson(arr.getJSONObject(i))
                }
            } catch (_: Exception) {
                // Registro ilegible o manipulado: se descarta (no se muestra nada falso).
            }
        }
        cache = list
        return list
    }

    private fun save(list: MutableList<Incident>) {
        cache = list
        dir.mkdirs()
        val bytes = JSONArray().also { a -> list.forEach { a.put(toJson(it)) } }.toString().toByteArray(Charsets.UTF_8)
        val tmp = File(dir, "incidents.tmp")
        VaultWriter.create(tmp, wrapper).use { it.write(bytes, 0, bytes.size); it.finish() }
        if (file.exists()) file.delete()
        if (!tmp.renameTo(file)) { tmp.delete(); throw IOException("No se pudo guardar el registro") }
    }

    private fun toJson(i: Incident) = JSONObject()
        .put("id", i.id).put("first", i.firstAt).put("last", i.lastAt).put("n", i.attempts)
        .put("trig", i.triggered).put("st", i.status.name).put("ps", i.photoState.name).put("ph", i.photo ?: JSONObject.NULL)

    private fun fromJson(o: JSONObject) = Incident(
        id = o.getString("id"), firstAt = o.getLong("first"), lastAt = o.getLong("last"), attempts = o.getInt("n"),
        triggered = o.getBoolean("trig"),
        status = IncidentStatus.entries.firstOrNull { it.name == o.optString("st") } ?: IncidentStatus.LOGGED,
        photoState = PhotoState.entries.firstOrNull { it.name == o.optString("ps") } ?: PhotoState.NONE,
        photo = if (o.isNull("ph")) null else o.getString("ph"),
    )
}

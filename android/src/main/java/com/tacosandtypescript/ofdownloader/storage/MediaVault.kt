package com.tacosandtypescript.ofdownloader.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import android.util.LruCache
import com.tacosandtypescript.ofdownloader.security.SecureVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Almacén privado y cifrado de los medios descargados.
 *
 * - Todo vive en `filesDir/vault` (almacenamiento interno de la app): nunca en DCIM, Pictures, Movies,
 *   Download ni en MediaStore. `.nomedia` es solo una capa extra, no la protección.
 * - Los nombres de archivo son un HMAC con una clave secreta: no revelan creador, fecha ni publicación.
 * - El contenido y las miniaturas se guardan cifrados con AES-256-GCM (véase [VaultFormat]).
 * - Para mostrar o reproducir se descifra en memoria, bloque a bloque; no se crean copias en claro.
 */
class MediaVault(context: Context, private val secure: SecureVault, private val wrapper: DekWrapper = KeystoreDekWrapper(secure)) {
    private val appContext = context.applicationContext
    val root = File(appContext.filesDir, "vault")
    private val thumbRoot = File(root, "t")
    private val namingKey = lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        val existing = secure.readSecretStrict(NAME_KEY)
        if (existing != null) {
            if (existing.size != 32) { existing.fill(0); throw java.security.GeneralSecurityException("Clave local no válida.") }
            existing
        } else {
            // Una bóveda con datos y sin clave exige recuperación; nunca generar otra por encima.
            if (root.walkTopDown().any { it.isFile && it.name != ".nomedia" }) {
                throw java.security.GeneralSecurityException("No se pudo recuperar la clave de la bóveda.")
            }
            VaultFormat.randomBytes(32).also { secure.putSecret(NAME_KEY, it) }
        }
    }
    private val nameKey: ByteArray get() = namingKey.value

    /**
     * Prueba real de la cadena de claves del Keystore: envuelve y desenvuelve un valor aleatorio en memoria.
     * No abre ni modifica ningún archivo de la bóveda.
     */
    fun verifyKeyChain() {
        val probe = VaultFormat.randomBytes(32)
        val aad = "unlock-probe".toByteArray()
        try {
            val (iv, wrapped) = wrapper.wrap(probe, aad)
            val back = wrapper.unwrap(iv, wrapped, aad)
            try {
                if (!java.security.MessageDigest.isEqual(back, probe)) throw java.security.GeneralSecurityException("Prueba de claves fallida.")
            } finally { back.fill(0) }
        } finally { probe.fill(0) }
    }

    /** Recupera/verifica la clave de nombres. Los medios siguen cifrados y se leen bajo demanda. */
    fun prepareUnlock() {
        if (!namingKey.isInitialized()) { namingKey.value; return }
        val recovered = secure.readSecretStrict(NAME_KEY)
            ?: throw java.security.GeneralSecurityException("No se pudo recuperar la clave de la bóveda.")
        try {
            if (!java.security.MessageDigest.isEqual(recovered, namingKey.value)) {
                throw java.security.GeneralSecurityException("No se pudo recuperar la clave de la bóveda.")
            }
        } finally { recovered.fill(0) }
    }

    private val thumbCache = object : LruCache<String, Bitmap>(maxOf(1 shl 20, (Runtime.getRuntime().maxMemory() / 8).toInt())) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val imageCache = object : LruCache<String, Bitmap>(maxOf(1 shl 20, (Runtime.getRuntime().maxMemory() / 6).toInt())) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val thumbGate = Semaphore(3)

    init {
        root.mkdirs(); thumbRoot.mkdirs()
        // Capa extra (no la medida principal): evita que cualquier indexador de medios mire aquí.
        runCatching { File(root, ".nomedia").createNewFile() }
    }

    // ---- Rutas -------------------------------------------------------------------------------

    fun fileFor(creatorId: Long, mediaId: Long): File {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(nameKey, "HmacSHA256")) }
        val hex = mac.doFinal("$creatorId:$mediaId".toByteArray()).joinToString("") { "%02x".format(it) }.take(32)
        return File(File(root, hex.substring(0, 2)), "$hex$EXT")
    }

    fun partialFor(target: File): File = File(target.path + PART)

    fun thumbFile(media: File): File = File(thumbRoot, media.name)

    fun isVaultPath(path: String): Boolean = try {
        File(path).canonicalPath.startsWith(root.canonicalPath + File.separator)
    } catch (_: IOException) {
        false
    }

    // ---- Lectura y escritura -----------------------------------------------------------------

    fun createWriter(file: File): VaultWriter = VaultWriter.create(file, wrapper)
    fun resumeWriter(file: File): VaultWriter? = VaultWriter.resume(file, wrapper)
    fun openReader(file: File): VaultReader = VaultReader(file, wrapper)

    /** Longitud en claro verificando cabecera y pie, o `null` si el archivo no es válido. */
    fun plainLength(file: File): Long? = try { openReader(file).use { it.plainLength } } catch (_: IOException) { null }

    /** Comprueba (descifrando todo) que el archivo es íntegro. */
    fun verify(file: File): Boolean = try { openReader(file).use { it.verifyAll() }; true } catch (_: IOException) { false }

    fun mediaDataSource(reader: VaultReader): MediaDataSource = object : MediaDataSource() {
        override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int = reader.read(position, buffer, offset, size)
        override fun getSize(): Long = reader.plainLength
        override fun close() = Unit
    }

    fun videoDurationMs(file: File): Long = try {
        openReader(file).use { reader ->
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(mediaDataSource(reader))
                r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            } finally { r.release() }
        }
    } catch (_: Exception) { 0L }

    // ---- Imágenes y miniaturas (descifradas solo en memoria) ---------------------------------

    /** Miniatura ya descifrada en la caché de memoria, sin tocar disco ni hilos: permite dibujarla en el primer cuadro. */
    fun peekThumbnail(path: String): Bitmap? = thumbCache.get(path)
    fun peekImage(path: String): Bitmap? = imageCache.get(path)

    /** Miniatura cifrada en disco y en caché de memoria. Imagen o vídeo (primer fotograma). */
    suspend fun thumbnail(path: String, maxSide: Int = 384): Bitmap? {
        thumbCache.get(path)?.let { return it }
        return withContext(Dispatchers.IO) {
            thumbGate.withPermit {
                thumbCache.get(path)?.let { return@withPermit it }
                val media = File(path)
                val stored = thumbFile(media)
                var bmp: Bitmap? = null
                if (stored.isFile) {
                    bmp = try { openReader(stored).use { r -> BitmapFactory.decodeStream(r.inputStream()) } } catch (_: Exception) { stored.delete(); null }
                }
                if (bmp == null) {
                    bmp = try { renderThumbnail(media, maxSide) } catch (_: Exception) { null }
                    bmp?.let { writeThumbnail(stored, it) }
                }
                bmp?.also { thumbCache.put(path, it) }
            }
        }
    }

    /** Imagen a resolución de pantalla, solo en memoria. */
    suspend fun image(path: String, maxSide: Int = 2048): Bitmap? {
        imageCache.get(path)?.let { return it }
        return withContext(Dispatchers.IO) {
            try {
                openReader(File(path)).use { decodeSampled(it, maxSide) }
                    // El muestreo por potencias de 2 puede dejar hasta el doble del tamaño pedido: se ajusta al tope.
                    ?.let { b -> scaleDown(b, maxSide).also { if (it !== b) b.recycle() } }
                    ?.also { imageCache.put(path, it) }
            } catch (_: Exception) { null }
        }
    }

    private fun renderThumbnail(media: File, maxSide: Int): Bitmap? = openReader(media).use { reader ->
        decodeSampled(reader, maxSide) ?: run {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(mediaDataSource(reader))
                val frame = r.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: r.getFrameAtTime(0L)
                frame?.let { scaleDown(it, maxSide) }
            } finally { r.release() }
        }
    }

    private fun decodeSampled(reader: VaultReader, maxSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeStream(reader.inputStream(), null, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeStream(reader.inputStream(), null, opts)
    }

    private fun scaleDown(src: Bitmap, maxSide: Int): Bitmap {
        val scale = maxSide.toFloat() / maxOf(src.width, src.height)
        if (scale >= 1f) return src
        return Bitmap.createScaledBitmap(src, (src.width * scale).toInt().coerceAtLeast(1), (src.height * scale).toInt().coerceAtLeast(1), true)
    }

    private fun writeThumbnail(target: File, bmp: Bitmap) {
        try {
            val jpeg = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 82, it) }.toByteArray()
            val tmp = File(target.path + ".tmp")
            VaultWriter.create(tmp, wrapper).also { it.write(jpeg, 0, jpeg.size); it.finish() }
            if (!tmp.renameTo(target)) tmp.delete()
        } catch (_: Exception) { /* la miniatura es opcional */ }
    }

    // ---- Borrado -----------------------------------------------------------------------------

    /** Sobrescribe con ceros y borra. En flash/F2FS no garantiza el borrado físico; el contenido ya estaba cifrado. */
    fun secureDelete(file: File) {
        if (!file.exists()) return
        try {
            RandomAccessFile(file, "rw").use { raf ->
                val zeros = ByteArray(64 * 1024)
                var left = raf.length()
                raf.seek(0)
                while (left > 0) { val n = minOf(left, zeros.size.toLong()).toInt(); raf.write(zeros, 0, n); left -= n }
                raf.fd.sync()
            }
        } catch (_: IOException) { /* se borra igualmente */ }
        file.delete()
    }

    fun deleteMedia(path: String) {
        val media = File(path)
        secureDelete(media)
        secureDelete(thumbFile(media))
        secureDelete(partialFor(media))
        thumbCache.remove(path); imageCache.remove(path)
    }

    /** Bytes que ocupan en disco el medio cifrado, su miniatura y su parcial (para informar del espacio liberado). */
    fun diskBytesFor(path: String): Long {
        val media = File(path)
        return listOf(media, thumbFile(media), partialFor(media)).sumOf { if (it.isFile) it.length() else 0L }
    }

    /** `true` si no queda en disco ni el medio, ni su miniatura, ni su parcial. */
    fun isFullyRemoved(path: String): Boolean {
        val media = File(path)
        return listOf(media, thumbFile(media), partialFor(media)).none { it.exists() }
    }

    /**
     * Borra lo que quede en la bóveda y no esté referenciado en el índice: medios, parciales y miniaturas
     * huérfanos (p. ej. de una operación interrumpida). Respeta lo reciente ([minAgeMs]) para no tocar
     * una descarga que se está escribiendo. Devuelve (archivos, bytes).
     */
    fun sweepOrphans(referenced: Set<String>, minAgeMs: Long = 10 * 60_000L, now: Long = System.currentTimeMillis()): Pair<Int, Long> {
        val canonical = referenced.mapNotNull { runCatching { File(it).canonicalPath }.getOrNull() }.toSet()
        val referencedThumbs = referenced.map { thumbFile(File(it)).canonicalPath }.toSet()
        var count = 0
        var bytes = 0L
        root.walkTopDown().filter { it.isFile && it.name != ".nomedia" }.toList().forEach { f ->
            if (now - f.lastModified() < minAgeMs) return@forEach
            val path = runCatching { f.canonicalPath }.getOrNull() ?: return@forEach
            val isThumb = f.parentFile?.canonicalPath == thumbRoot.canonicalPath
            val owner = when {
                isThumb -> path in referencedThumbs
                f.name.endsWith(PART) -> path.removeSuffix(PART) in canonical
                else -> path in canonical
            }
            if (!owner) { bytes += f.length(); secureDelete(f); count++ }
        }
        return count to bytes
    }

    fun deleteAll() {
        root.listFiles()?.forEach { if (it.name != ".nomedia") it.deleteRecursively() }
        thumbRoot.mkdirs()
        thumbCache.evictAll(); imageCache.evictAll()
    }

    fun encryptedSizeBytes(): Long = root.walkTopDown().filter { it.isFile && it.name.endsWith(EXT) }.sumOf { it.length() }

    fun clearMemoryCaches() { thumbCache.evictAll(); imageCache.evictAll() }

    companion object {
        const val EXT = ".ofm"
        const val PART = ".part"
        private const val NAME_KEY = "vault_name_key"
        @Volatile var current: MediaVault? = null
    }
}

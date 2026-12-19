package com.tacosandtypescript.ofdownloader.storage

import com.tacosandtypescript.ofdownloader.security.SecureVault
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** El archivo cifrado está dañado, truncado o manipulado (falló la verificación de integridad). */
class VaultCorruptException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Formato `.ofm` — cifrado en reposo AES-256-GCM por bloques con acceso aleatorio.
 *
 * ```
 * cabecera (72 B): "OFM1" | iv de envoltura (12) | clave de archivo envuelta (32+16) | prefijo de nonce (8)
 * bloque i       : AES-GCM(clave de archivo, nonce = prefijo||i, AAD = cabecera||0x00)  → 64 KiB + 16 B de etiqueta
 * pie (24 B)     : AES-GCM(longitud en claro, nonce = prefijo||0xFFFFFFFF, AAD = cabecera||0x01)
 * ```
 * - Cada archivo tiene su propia clave aleatoria de 256 bits; esa clave se guarda **envuelta** con una
 *   clave AES-256 no exportable del Android Keystore. Ninguna clave está en el código ni en claro en disco.
 * - Cada bloque lleva su propia etiqueta GCM: se verifica antes de entregar un solo byte descifrado.
 * - El pie autentica la longitud total: un archivo truncado o ampliado se rechaza al abrirlo.
 */
/** Envuelve y desenvuelve la clave de cada archivo. En la app lo hace el Keystore; en pruebas, una clave en memoria. */
interface DekWrapper {
    /** Devuelve `iv` y texto cifrado (clave + etiqueta). */
    fun wrap(dek: ByteArray, aad: ByteArray): Pair<ByteArray, ByteArray>
    fun unwrap(iv: ByteArray, wrapped: ByteArray, aad: ByteArray): ByteArray
}

/** Implementación real: clave AES-256 no exportable del Android Keystore. */
class KeystoreDekWrapper(private val secure: SecureVault) : DekWrapper {
    override fun wrap(dek: ByteArray, aad: ByteArray): Pair<ByteArray, ByteArray> {
        secure.ensureKey(VaultFormat.WRAP_ALIAS, requireUserAuth = false)
        val c = secure.encryptCipher(VaultFormat.WRAP_ALIAS)
        c.updateAAD(aad)
        val out = c.doFinal(dek)
        return c.iv to out
    }

    override fun unwrap(iv: ByteArray, wrapped: ByteArray, aad: ByteArray): ByteArray {
        val c = secure.decryptCipher(VaultFormat.WRAP_ALIAS, iv)
        c.updateAAD(aad)
        return c.doFinal(wrapped)
    }
}

object VaultFormat {
    const val MAGIC_SIZE = 4
    const val IV = 12
    const val TAG = 16
    const val WRAPPED = 32 + TAG
    const val PREFIX = 8
    const val HEADER = MAGIC_SIZE + IV + WRAPPED + PREFIX
    const val CHUNK = 64 * 1024
    const val RECORD = CHUNK + TAG
    const val FOOTER = 8 + TAG
    val MAGIC = byteArrayOf('O'.code.toByte(), 'F'.code.toByte(), 'M'.code.toByte(), '1'.code.toByte())
    const val WRAP_ALIAS = "of_media_master"

    private val random = SecureRandom()

    fun randomBytes(n: Int): ByteArray = ByteArray(n).also { random.nextBytes(it) }

    internal fun nonce(prefix: ByteArray, index: Int): ByteArray =
        ByteBuffer.allocate(IV).put(prefix).putInt(index).array()

    internal fun aad(header: ByteArray, footer: Boolean): ByteArray = header + byteArrayOf(if (footer) 1 else 0)

    internal fun cipher(mode: Int, key: SecretKey, nonce: ByteArray, aad: ByteArray): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, key, GCMParameterSpec(TAG * 8, nonce))
            updateAAD(aad)
        }

    /** Crea cabecera nueva con una clave de archivo aleatoria envuelta por el Keystore. */
    internal fun newHeader(wrapper: DekWrapper): Pair<ByteArray, SecretKey> {
        val dek = randomBytes(32)
        val prefix = randomBytes(PREFIX)
        val (iv, wrapped) = wrapper.wrap(dek, MAGIC + prefix)
        val header = MAGIC + iv + wrapped + prefix
        check(header.size == HEADER)
        return header to SecretKeySpec(dek, "AES")
    }

    internal fun unwrap(wrapper: DekWrapper, header: ByteArray): SecretKey {
        if (header.size != HEADER || !header.copyOfRange(0, MAGIC_SIZE).contentEquals(MAGIC)) {
            throw VaultCorruptException("Cabecera no válida")
        }
        val iv = header.copyOfRange(MAGIC_SIZE, MAGIC_SIZE + IV)
        val wrapped = header.copyOfRange(MAGIC_SIZE + IV, MAGIC_SIZE + IV + WRAPPED)
        val prefix = header.copyOfRange(HEADER - PREFIX, HEADER)
        return try {
            SecretKeySpec(wrapper.unwrap(iv, wrapped, MAGIC + prefix), "AES")
        } catch (e: GeneralSecurityException) {
            throw VaultCorruptException("No se pudo abrir la clave del archivo", e)
        }
    }

    /** ¿Tiene la forma de un archivo de la bóveda? (solo mira la cabecera, no la autentica). */
    fun looksEncrypted(file: File): Boolean = try {
        RandomAccessFile(file, "r").use { f ->
            val magic = ByteArray(MAGIC_SIZE)
            file.length() >= HEADER + FOOTER && f.read(magic) == MAGIC_SIZE && magic.contentEquals(MAGIC)
        }
    } catch (_: IOException) {
        false
    }
}

/**
 * Escribe un archivo cifrado en streaming. Admite reanudar un `.part` (descarga pausada):
 * se conservan los bloques completos y se continúa desde el siguiente.
 */
class VaultWriter private constructor(
    private val raf: RandomAccessFile,
    private val header: ByteArray,
    private val key: SecretKey,
    private var nextChunk: Int,
    /** Desplazamiento en claro desde el que hay que seguir escribiendo. */
    val resumeOffset: Long,
) : Closeable {
    private val prefix = header.copyOfRange(VaultFormat.HEADER - VaultFormat.PREFIX, VaultFormat.HEADER)
    private val buffer = ByteArray(VaultFormat.CHUNK)
    private var filled = 0
    private var total = resumeOffset
    private var closed = false

    fun write(data: ByteArray, off: Int, len: Int) {
        var pos = off
        var left = len
        while (left > 0) {
            val n = minOf(left, VaultFormat.CHUNK - filled)
            System.arraycopy(data, pos, buffer, filled, n)
            filled += n; pos += n; left -= n; total += n
            if (filled == VaultFormat.CHUNK) flushChunk()
        }
    }

    private fun flushChunk() {
        if (filled == 0) return
        val c = VaultFormat.cipher(Cipher.ENCRYPT_MODE, key, VaultFormat.nonce(prefix, nextChunk), VaultFormat.aad(header, false))
        raf.write(c.doFinal(buffer, 0, filled))
        nextChunk++
        filled = 0
    }

    /** Cierra el archivo con su pie autenticado. Tras esto el archivo es válido y completo. */
    fun finish(): Long {
        flushChunk()
        val c = VaultFormat.cipher(Cipher.ENCRYPT_MODE, key, VaultFormat.nonce(prefix, -1), VaultFormat.aad(header, true))
        raf.write(c.doFinal(ByteBuffer.allocate(8).putLong(total).array()))
        raf.fd.sync()
        raf.close()
        closed = true
        return total
    }

    /** Aborta sin pie: el `.part` queda reanudable (se pierde, como mucho, el último bloque parcial). */
    override fun close() {
        if (!closed) { closed = true; raf.close() }
    }

    companion object {
        fun create(file: File, wrapper: DekWrapper): VaultWriter {
            file.parentFile?.mkdirs()
            val (header, key) = VaultFormat.newHeader(wrapper)
            val raf = RandomAccessFile(file, "rw")
            raf.setLength(0)
            raf.write(header)
            return VaultWriter(raf, header, key, 0, 0L)
        }

        /** Devuelve `null` si el `.part` no es reanudable (se debe empezar de cero). */
        fun resume(file: File, wrapper: DekWrapper): VaultWriter? {
            if (!file.isFile || file.length() < VaultFormat.HEADER) return null
            return try {
                val raf = RandomAccessFile(file, "rw")
                val header = ByteArray(VaultFormat.HEADER)
                raf.readFully(header)
                val key = VaultFormat.unwrap(wrapper, header)
                val whole = ((raf.length() - VaultFormat.HEADER) / VaultFormat.RECORD).toInt()
                raf.setLength(VaultFormat.HEADER + whole.toLong() * VaultFormat.RECORD)
                raf.seek(raf.length())
                VaultWriter(raf, header, key, whole, whole.toLong() * VaultFormat.CHUNK)
            } catch (_: IOException) {
                null
            }
        }
    }
}

/** Lector con acceso aleatorio: autentica cada bloque antes de devolver datos. */
class VaultReader(private val file: File, wrapper: DekWrapper) : Closeable {
    private val raf = RandomAccessFile(file, "r")
    private val header = ByteArray(VaultFormat.HEADER)
    private val key: SecretKey
    private val prefix: ByteArray
    val plainLength: Long
    private val chunkCount: Int
    private var cachedIndex = -1
    private var cached = ByteArray(0)

    init {
        try {
            val size = raf.length()
            if (size < VaultFormat.HEADER + VaultFormat.FOOTER) throw VaultCorruptException("Archivo demasiado corto")
            raf.readFully(header)
            key = VaultFormat.unwrap(wrapper, header)
            prefix = header.copyOfRange(VaultFormat.HEADER - VaultFormat.PREFIX, VaultFormat.HEADER)
            raf.seek(size - VaultFormat.FOOTER)
            val footer = ByteArray(VaultFormat.FOOTER)
            raf.readFully(footer)
            val length = try {
                ByteBuffer.wrap(
                    VaultFormat.cipher(Cipher.DECRYPT_MODE, key, VaultFormat.nonce(prefix, -1), VaultFormat.aad(header, true)).doFinal(footer),
                ).long
            } catch (e: GeneralSecurityException) {
                throw VaultCorruptException("El pie del archivo no supera la verificación", e)
            }
            val chunks = ((length + VaultFormat.CHUNK - 1) / VaultFormat.CHUNK).toInt()
            val expected = VaultFormat.HEADER + length + chunks.toLong() * VaultFormat.TAG + VaultFormat.FOOTER
            if (length < 0 || expected != size) throw VaultCorruptException("Longitud inconsistente")
            plainLength = length
            chunkCount = chunks
        } catch (e: Throwable) {
            raf.close()
            throw e
        }
    }

    private fun chunk(index: Int): ByteArray {
        if (index == cachedIndex) return cached
        val plainStart = index.toLong() * VaultFormat.CHUNK
        val plainLen = minOf(VaultFormat.CHUNK.toLong(), plainLength - plainStart).toInt()
        val record = ByteArray(plainLen + VaultFormat.TAG)
        raf.seek(VaultFormat.HEADER + index.toLong() * VaultFormat.RECORD)
        raf.readFully(record)
        val plain = try {
            VaultFormat.cipher(Cipher.DECRYPT_MODE, key, VaultFormat.nonce(prefix, index), VaultFormat.aad(header, false)).doFinal(record)
        } catch (e: GeneralSecurityException) {
            throw VaultCorruptException("El bloque $index no supera la verificación de integridad", e)
        }
        cachedIndex = index
        cached = plain
        return plain
    }

    /** Copia hasta [len] bytes desde la posición en claro [pos]; devuelve -1 al final. */
    @Synchronized
    fun read(pos: Long, dst: ByteArray, off: Int, len: Int): Int {
        if (pos >= plainLength) return -1
        var done = 0
        var p = pos
        while (done < len && p < plainLength) {
            val c = chunk((p / VaultFormat.CHUNK).toInt())
            val inChunk = (p % VaultFormat.CHUNK).toInt()
            val n = minOf(len - done, c.size - inChunk)
            System.arraycopy(c, inChunk, dst, off + done, n)
            done += n; p += n
        }
        return done
    }

    fun inputStream(): InputStream = object : InputStream() {
        private var pos = 0L
        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
        }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = read(pos, b, off, len)
            if (n > 0) pos += n
            return n
        }
        override fun available(): Int = (plainLength - pos).coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
    }

    /** Autentica y descifra todo el archivo. Devuelve el SHA-256 del contenido en claro. */
    @Synchronized
    fun verifyAll(): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        for (i in 0 until chunkCount) digest.update(chunk(i))
        cachedIndex = -1; cached = ByteArray(0)
        return digest.digest()
    }

    override fun close() {
        cached = ByteArray(0)
        raf.close()
    }
}

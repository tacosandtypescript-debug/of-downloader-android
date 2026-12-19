package com.tacosandtypescript.ofdownloader.qrtransfer

import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Motivos por los que un QR o un paquete se rechaza. Los mensajes nunca incluyen datos de la sesión. */
sealed class QrTransferException(message: String) : Exception(message) {
    class NotOurs : QrTransferException("Este QR no es de OF Downloader.")
    class OtherTransfer : QrTransferException("Este QR pertenece a otra transferencia. Empieza de nuevo con un QR nuevo.")
    class Corrupt(detail: String) : QrTransferException(detail)
    class Expired : QrTransferException("El QR caducó. Genera uno nuevo en la extensión.")
    class WrongCode : QrTransferException("El código no es correcto.")
}

/** Un fragmento ya validado: `OF1.<i>.<n>.<h8>.<datos base64url>`. */
class QrFragment(val index: Int, val total: Int, val id: String, val data: ByteArray)

object QrPacket {
    const val VERSION = 1
    const val HEADER_LENGTH = 35
    const val ITERATIONS = 600_000
    const val MAX_FRAGMENTS = 400
    const val MAX_PACKET_BYTES = 32 * 1024
    const val SKEW_SECONDS = 60L
    private val ID = Regex("^[0-9a-f]{8}$")

    fun parseFragment(text: String): QrFragment {
        if (!text.startsWith("OF1.")) throw QrTransferException.NotOurs()
        val parts = text.split('.', limit = 5)
        if (parts.size != 5) throw QrTransferException.NotOurs()
        val index = parts[1].toIntOrNull()
        val total = parts[2].toIntOrNull()
        if (index == null || total == null || total !in 1..MAX_FRAGMENTS || index !in 1..total) {
            throw QrTransferException.Corrupt("El QR tiene una numeración incorrecta.")
        }
        if (!ID.matches(parts[3])) throw QrTransferException.Corrupt("El QR está dañado.")
        val data = try {
            Base64.getUrlDecoder().decode(parts[4])
        } catch (_: IllegalArgumentException) {
            throw QrTransferException.Corrupt("El QR está dañado.")
        }
        return QrFragment(index, total, parts[3], data)
    }

    fun sha256Prefix(packet: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(packet).take(4).joinToString("") { "%02x".format(it) }

    /** Mismo criterio que la extensión: mayúsculas, sin guiones ni espacios, O→0, I y L→1. */
    fun normalizeCode(text: String): String =
        text.uppercase().filterNot { it == '-' || it.isWhitespace() }.replace('O', '0').replace('I', '1').replace('L', '1')

    fun isWellFormedCode(code: String): Boolean = code.length == 12 && code.all { it in ALPHABET }

    const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

    /** Segundos de vida restantes según la cabecera (negativo si caducó). Lanza si el paquete es ilegible. */
    fun secondsLeft(packet: ByteArray, nowSeconds: Long): Long {
        requireHeader(packet)
        val created = readUInt32(packet, 1)
        val ttl = ((packet[5].toInt() and 0xff) shl 8 or (packet[6].toInt() and 0xff)).toLong()
        return created + ttl + SKEW_SECONDS - nowSeconds
    }

    /** True si el reloj del teléfono es anterior en más de la tolerancia a la creación del paquete. */
    private fun isFromFuture(packet: ByteArray, nowSeconds: Long) = nowSeconds < readUInt32(packet, 1) - SKEW_SECONDS

    private fun requireHeader(packet: ByteArray) {
        if (packet.size < HEADER_LENGTH + 16) throw QrTransferException.Corrupt("El paquete está incompleto.")
        if (packet[0].toInt() != VERSION) throw QrTransferException.Corrupt("Versión de QR no admitida. Actualiza la extensión y la app.")
    }

    private fun readUInt32(b: ByteArray, off: Int): Long =
        ((b[off].toLong() and 0xff) shl 24) or ((b[off + 1].toLong() and 0xff) shl 16) or
            ((b[off + 2].toLong() and 0xff) shl 8) or (b[off + 3].toLong() and 0xff)

    /**
     * Descifra el paquete con el código. Devuelve el texto plano (el llamador debe borrarlo).
     * Lanza [QrTransferException.WrongCode] si el código no es el correcto o si el paquete fue modificado.
     */
    fun open(packet: ByteArray, code: String, nowSeconds: Long): ByteArray {
        requireHeader(packet)
        if (secondsLeft(packet, nowSeconds) < 0 || isFromFuture(packet, nowSeconds)) throw QrTransferException.Expired()
        val header = packet.copyOfRange(0, HEADER_LENGTH)
        val salt = header.copyOfRange(7, 23)
        val nonce = header.copyOfRange(23, 35)
        val spec = PBEKeySpec(normalizeCode(code).toCharArray(), salt, ITERATIONS, 256)
        val keyBytes = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, nonce))
            cipher.updateAAD(header)
            return cipher.doFinal(packet, HEADER_LENGTH, packet.size - HEADER_LENGTH)
        } catch (_: java.security.GeneralSecurityException) {
            throw QrTransferException.WrongCode()
        } finally {
            keyBytes.fill(0)
        }
    }
}

/** Reúne fragmentos en cualquier orden, ignora repetidos y rechaza los de otra transferencia. */
class QrAssembler {
    private var total = 0
    private var id: String? = null
    private val pieces = HashMap<Int, ByteArray>()

    val transferId: String? get() = id
    val received: Int get() = pieces.size
    val expected: Int get() = total
    val isComplete: Boolean get() = total > 0 && pieces.size == total
    fun missing(): List<Int> = (1..total).filter { it !in pieces }

    enum class Added { NEW, DUPLICATE }

    fun add(fragment: QrFragment): Added {
        if (id == null) {
            id = fragment.id
            total = fragment.total
        } else if (id != fragment.id || total != fragment.total) {
            throw QrTransferException.OtherTransfer()
        }
        if (pieces.containsKey(fragment.index)) return Added.DUPLICATE
        pieces[fragment.index] = fragment.data
        return Added.NEW
    }

    /** Paquete reconstruido. Comprueba la integridad (SHA-256) antes de entregarlo. */
    fun packet(): ByteArray {
        if (!isComplete) throw QrTransferException.Corrupt("Faltan fragmentos: ${missing().joinToString()}.")
        val size = pieces.values.sumOf { it.size }
        if (size > QrPacket.MAX_PACKET_BYTES) throw QrTransferException.Corrupt("El paquete es demasiado grande.")
        val out = ByteArray(size)
        var off = 0
        for (i in 1..total) {
            val piece = pieces.getValue(i)
            piece.copyInto(out, off)
            off += piece.size
        }
        if (QrPacket.sha256Prefix(out) != id) {
            out.fill(0)
            throw QrTransferException.Corrupt("Integridad incorrecta: algún QR se leyó mal o fue modificado. Empieza de nuevo.")
        }
        return out
    }

    fun clear() {
        pieces.values.forEach { it.fill(0) }
        pieces.clear()
        id = null
        total = 0
    }
}

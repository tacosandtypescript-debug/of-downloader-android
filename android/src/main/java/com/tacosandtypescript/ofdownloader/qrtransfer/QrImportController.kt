package com.tacosandtypescript.ofdownloader.qrtransfer

import com.google.gson.JsonArray
import com.google.gson.JsonParser
import com.tacosandtypescript.ofdownloader.auth.SessionCredentials
import com.tacosandtypescript.ofdownloader.auth.SessionValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Lógica de la importación por QR, sin Android ni cámara. No guarda nada: entrega las credenciales ya
 * validadas y la pantalla pide confirmación antes de guardarlas. Todo el estado vive solo en memoria.
 */
class QrImportController(
    private val guard: QrTransferGuard,
    private val nowSeconds: () -> Long = { System.currentTimeMillis() / 1000 },
) {
    sealed interface Scan {
        /** QR ajeno a OF Downloader: se ignora en silencio mientras el usuario apunta la cámara. */
        data object Ignored : Scan
        data class Progress(val received: Int, val total: Int, val duplicate: Boolean) : Scan
        /** Todos los fragmentos están y la integridad es correcta: falta el código. */
        data class Complete(val secondsLeft: Long) : Scan
        data class Rejected(val message: String) : Scan
    }

    sealed interface Submit {
        data class Imported(val credentials: SessionCredentials) : Submit
        data class BadFormat(val message: String) : Submit
        data class WrongCode(val attemptsLeft: Int) : Submit
        data class Failed(val message: String, val finished: Boolean) : Submit
    }

    private val assembler = QrAssembler()
    private var packet: ByteArray? = null

    val transferId: String? get() = assembler.transferId
    val progress: Pair<Int, Int> get() = assembler.received to assembler.expected
    val hasPacket: Boolean get() = packet != null

    fun attemptsLeft(): Int = assembler.transferId?.let { (guard.status(it) as? QrTransferGuard.Status.Open)?.attemptsLeft } ?: QrTransferGuard.MAX_ATTEMPTS

    fun onScan(text: String): Scan {
        if (packet != null) return Scan.Ignored
        val fragment = try {
            QrPacket.parseFragment(text)
        } catch (_: QrTransferException.NotOurs) {
            return Scan.Ignored
        } catch (e: QrTransferException) {
            return Scan.Rejected(e.message.orEmpty())
        }
        if (assembler.transferId == null) {
            when (guard.status(fragment.id)) {
                QrTransferGuard.Status.Used -> return Scan.Rejected("Este QR ya se usó. Genera uno nuevo en la extensión.")
                QrTransferGuard.Status.Burned -> return Scan.Rejected("Este QR se anuló por demasiados intentos. Genera uno nuevo.")
                is QrTransferGuard.Status.Open -> Unit
            }
        }
        val added = try {
            assembler.add(fragment)
        } catch (e: QrTransferException) {
            return Scan.Rejected(e.message.orEmpty())
        }
        if (!assembler.isComplete) return Scan.Progress(assembler.received, assembler.expected, added == QrAssembler.Added.DUPLICATE)
        return try {
            val built = assembler.packet()
            val left = QrPacket.secondsLeft(built, nowSeconds())
            if (left < 0) {
                built.fill(0)
                clear()
                Scan.Rejected(QrTransferException.Expired().message.orEmpty())
            } else {
                packet = built
                Scan.Complete(left)
            }
        } catch (e: QrTransferException) {
            clear()
            Scan.Rejected(e.message.orEmpty())
        }
    }

    suspend fun submit(rawCode: String): Submit {
        val built = packet ?: return Submit.Failed("No hay ningún QR leído.", finished = true)
        val id = assembler.transferId ?: return Submit.Failed("No hay ningún QR leído.", finished = true)
        val code = QrPacket.normalizeCode(rawCode)
        if (!QrPacket.isWellFormedCode(code)) return Submit.BadFormat("El código tiene 12 caracteres (letras y números).")
        when (guard.status(id)) {
            QrTransferGuard.Status.Used -> return finish("Este QR ya se usó. Genera uno nuevo en la extensión.")
            QrTransferGuard.Status.Burned -> return finish("Este QR se anuló por demasiados intentos. Genera uno nuevo.")
            is QrTransferGuard.Status.Open -> Unit
        }
        var plain: ByteArray? = null
        try {
            plain = withContext(Dispatchers.Default) { QrPacket.open(built, code, nowSeconds()) }
        } catch (_: QrTransferException.WrongCode) {
            val left = guard.recordWrongCode(id)
            return if (left <= 0) finish("Demasiados intentos. El QR se anuló: genera uno nuevo en la extensión.") else Submit.WrongCode(left)
        } catch (e: QrTransferException) {
            return finish(e.message.orEmpty())
        }
        // Descifrado correcto: el QR queda gastado de inmediato, se importe o no.
        guard.markUsed(id)
        return try {
            val credentials = parseSession(plain)
            Submit.Imported(credentials)
        } catch (e: IllegalArgumentException) {
            finish(e.message ?: "La sesión recibida no es válida.")
        } finally {
            plain.fill(0)
            clear()
        }
    }

    private fun finish(message: String): Submit.Failed {
        clear()
        return Submit.Failed(message, finished = true)
    }

    /** Borra fragmentos y paquete de memoria. Se llama al completar, cancelar o salir de la pantalla. */
    fun clear() {
        packet?.fill(0)
        packet = null
        assembler.clear()
    }

    companion object {
        /** El texto plano es `[sess, auth_id, x-bc, user_agent]`. Los mensajes de error nunca incluyen valores. */
        fun parseSession(plain: ByteArray): SessionCredentials {
            val array = try {
                JsonParser.parseString(String(plain, Charsets.UTF_8)) as? JsonArray
            } catch (_: Exception) {
                null
            }
            require(array != null && array.size() == 4) { "La sesión recibida no tiene el formato esperado." }
            val values = array.map {
                require(it.isJsonPrimitive && it.asJsonPrimitive.isString) { "La sesión recibida no tiene el formato esperado." }
                it.asString
            }
            return SessionValidator.validate(
                mapOf("sess" to values[0], "auth_id" to values[1], "x-bc" to values[2], "user_agent" to values[3]),
            )
        }
    }
}

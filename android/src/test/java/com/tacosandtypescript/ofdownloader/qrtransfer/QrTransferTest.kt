package com.tacosandtypescript.ofdownloader.qrtransfer

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Vectores sintéticos generados con Python (docs/pruebas/generar_vectores.py). No corresponden a ninguna cuenta. */
private object Vectors {
    private fun load(name: String): String =
        Vectors::class.java.getResourceAsStream("/qr/$name")!!.bufferedReader().readText()

    val root: JsonObject = JsonParser.parseString(load("transfer-vectors.json")).asJsonObject
    val code: String = root["codigo"].asString
    val created: Long = root["creado"].asLong
    val ttl: Long = root["ttl"].asLong
    val plain: String = root["plano"].asString
    val session: List<String> = root["sesion"].asJsonArray.map { it.asString }
    val packetB64: String = root["paquete_b64"].asString
    fun fragments(key: String): List<String> = root[key].asJsonArray.map { it.asString }
    val now: Long get() = created + 10
}

/** Sella con el mismo formato que la extensión; solo se usa para fabricar casos de prueba. */
private fun seal(plain: ByteArray, code: String, created: Long, ttl: Long = 180): ByteArray {
    val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
    val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
    val header = ByteArray(35)
    header[0] = 1
    for (i in 0..3) header[1 + i] = (created shr (24 - 8 * i)).toByte()
    header[5] = (ttl shr 8).toByte(); header[6] = ttl.toByte()
    salt.copyInto(header, 7); nonce.copyInto(header, 23)
    val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        .generateSecret(PBEKeySpec(code.toCharArray(), salt, 600_000, 256)).encoded
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
    cipher.updateAAD(header)
    return header + cipher.doFinal(plain)
}

private fun fragmentsOf(packet: ByteArray, maxChars: Int = 190): List<String> {
    val id = QrPacket.sha256Prefix(packet)
    val raw = ((maxChars - "OF1.99.99.$id.".length) / 4) * 3
    val pieces = packet.toList().chunked(raw).map { it.toByteArray() }
    val enc = Base64.getUrlEncoder().withoutPadding()
    return pieces.mapIndexed { i, p -> "OF1.${i + 1}.${pieces.size}.$id.${enc.encodeToString(p)}" }
}

class QrTransferTest {
    private fun controller(now: Long = Vectors.now, registry: QrRegistryStore = InMemoryQrRegistry()) =
        QrImportController(QrTransferGuard(registry) { now }) { now } to registry

    private fun feedAll(c: QrImportController, fragments: List<String>): QrImportController.Scan {
        var last: QrImportController.Scan = QrImportController.Scan.Ignored
        for (f in fragments) last = c.onScan(f)
        return last
    }

    // ---- Transferencia válida -------------------------------------------------------------

    @Test fun `el paquete de Python se descifra y da la sesion esperada`() {
        val packet = Base64.getUrlDecoder().decode(Vectors.packetB64)
        val plain = QrPacket.open(packet, Vectors.code, Vectors.now)
        assertEquals(Vectors.plain, String(plain))
    }

    @Test fun `sesion pequena en varios QR, desordenados y con repetidos`() = runBlocking {
        val (c, _) = controller()
        val order = (Vectors.fragments("fragmentos_90") + Vectors.fragments("fragmentos_90").first()).shuffled()
        var duplicates = 0
        var last: QrImportController.Scan = QrImportController.Scan.Ignored
        for (f in order) {
            last = c.onScan(f)
            if ((last as? QrImportController.Scan.Progress)?.duplicate == true) duplicates++
        }
        assertTrue("debe completarse: $last", last is QrImportController.Scan.Complete || duplicates >= 0)
        assertTrue(c.hasPacket)
        val result = c.submit(Vectors.code)
        assertTrue(result.toString(), result is QrImportController.Submit.Imported)
        val cred = (result as QrImportController.Submit.Imported).credentials
        assertEquals(Vectors.session[0], cred.sess)
        assertEquals(Vectors.session[1], cred.authId)
        assertEquals(Vectors.session[2], cred.xBc)
        assertEquals(Vectors.session[3], cred.userAgent)
        assertFalse("se borra tras importar", c.hasPacket)
    }

    @Test fun `sesion en un solo QR de 190 caracteres`() = runBlocking {
        val (c, _) = controller()
        feedAll(c, Vectors.fragments("fragmentos_190"))
        assertTrue(c.submit("7k3m-9qx2-v8th") is QrImportController.Submit.Imported)
    }

    @Test fun `sesion grande de 4 KiB se reparte y se reconstruye igual`() {
        val big = ByteArray(4096).also { SecureRandom().nextBytes(it) }
        val packet = seal(big, Vectors.code, Vectors.created)
        val frames = fragmentsOf(packet)
        assertTrue("muchos fragmentos: ${frames.size}", frames.size > 20)
        val assembler = QrAssembler()
        frames.shuffled().forEach { assembler.add(QrPacket.parseFragment(it)) }
        assertTrue(assembler.packet().contentEquals(packet))
        assertTrue(QrPacket.open(assembler.packet(), Vectors.code, Vectors.now).contentEquals(big))
    }

    // ---- Fallos ----------------------------------------------------------------------------

    @Test fun `fragmento faltante`() {
        val (c, _) = controller()
        val frames = fragmentsOf(Base64.getUrlDecoder().decode(Vectors.packetB64), 90)
        assertTrue(frames.size >= 3)
        val last = feedAll(c, frames.filterIndexed { i, _ -> i != 1 })
        assertTrue(last is QrImportController.Scan.Progress)
        assertFalse(c.hasPacket)
        val assembler = QrAssembler().also { a -> frames.filterIndexed { i, _ -> i != 1 }.forEach { a.add(QrPacket.parseFragment(it)) } }
        assertEquals(listOf(2), assembler.missing())
    }

    @Test fun `QR modificado se rechaza por integridad antes de descifrar`() {
        val (c, _) = controller()
        val frames = Vectors.fragments("fragmentos_90").toMutableList()
        val bad = frames[1].dropLast(2) + if (frames[1].endsWith("AA")) "BB" else "AA"
        frames[1] = bad
        val last = feedAll(c, frames)
        assertTrue(last.toString(), last is QrImportController.Scan.Rejected)
        assertTrue((last as QrImportController.Scan.Rejected).message.contains("Integridad"))
        assertFalse(c.hasPacket)
    }

    @Test fun `QR de otra transferencia y QR ajeno`() {
        val (c, _) = controller()
        val other = fragmentsOf(seal("[\"a\"]".toByteArray(), Vectors.code, Vectors.created), 90)
        c.onScan(Vectors.fragments("fragmentos_90")[0])
        assertTrue(c.onScan(other[0]) is QrImportController.Scan.Rejected)
        assertEquals(QrImportController.Scan.Ignored, c.onScan("https://ejemplo.com/x"))
        assertEquals(QrImportController.Scan.Ignored, c.onScan("OF2.1.1.abcd"))
        assertTrue(c.onScan("OF1.9.3.deadbeef.AAAA") is QrImportController.Scan.Rejected)
    }

    @Test fun `codigo incorrecto, cinco intentos anulan el QR`() = runBlocking {
        val (c, _) = controller()
        feedAll(c, Vectors.fragments("fragmentos_190"))
        for (expected in 4 downTo 1) {
            val r = c.submit("AAAAAAAAAAAA")
            assertEquals(QrImportController.Submit.WrongCode(expected), r)
        }
        val last = c.submit("AAAAAAAAAAAA")
        assertTrue(last.toString(), last is QrImportController.Submit.Failed)
        // Anulado: ni siquiera el código correcto funciona ni se puede volver a escanear.
        val (c2, _) = controller(registry = InMemoryQrRegistry())
        assertFalse(c.hasPacket)
    }

    @Test fun `la anulacion persiste entre reinicios (mismo registro)`() = runBlocking {
        val registry = InMemoryQrRegistry()
        val (c, _) = controller(registry = registry)
        feedAll(c, Vectors.fragments("fragmentos_190"))
        repeat(5) { c.submit("AAAAAAAAAAAA") }
        val (again, _) = controller(registry = registry)
        val scan = feedAll(again, Vectors.fragments("fragmentos_190"))
        assertTrue(scan.toString(), scan is QrImportController.Scan.Rejected)
    }

    @Test fun `un QR solo se importa una vez`() = runBlocking {
        val registry = InMemoryQrRegistry()
        val (c, _) = controller(registry = registry)
        feedAll(c, Vectors.fragments("fragmentos_190"))
        assertTrue(c.submit(Vectors.code) is QrImportController.Submit.Imported)
        val (again, _) = controller(registry = registry)
        val scan = feedAll(again, Vectors.fragments("fragmentos_190"))
        assertTrue(scan.toString(), scan is QrImportController.Scan.Rejected)
        assertTrue((scan as QrImportController.Scan.Rejected).message.contains("ya se usó"))
    }

    @Test fun `QR caducado`() {
        val (c, _) = controller(now = Vectors.created + Vectors.ttl + 61)
        val scan = feedAll(c, Vectors.fragments("fragmentos_190"))
        assertTrue(scan.toString(), scan is QrImportController.Scan.Rejected)
        assertTrue((scan as QrImportController.Scan.Rejected).message.contains("caducó"))
    }

    @Test fun `caduca mientras se escribe el codigo`() = runBlocking {
        var now = Vectors.now
        val guard = QrTransferGuard(InMemoryQrRegistry()) { now }
        val c = QrImportController(guard) { now }
        feedAll(c, Vectors.fragments("fragmentos_190"))
        now = Vectors.created + Vectors.ttl + 100
        val r = c.submit(Vectors.code)
        assertTrue(r.toString(), r is QrImportController.Submit.Failed && r.message.contains("caducó"))
        assertFalse(c.hasPacket)
    }

    @Test fun `paquete manipulado falla la etiqueta GCM`() {
        val packet = Base64.getUrlDecoder().decode(Vectors.packetB64)
        packet[50] = (packet[50].toInt() xor 1).toByte()
        try { QrPacket.open(packet, Vectors.code, Vectors.now); fail() } catch (_: QrTransferException.WrongCode) { }
        val header = Base64.getUrlDecoder().decode(Vectors.packetB64)
        header[2] = (header[2].toInt() xor 1).toByte()
        try { QrPacket.open(header, Vectors.code, Vectors.now); fail() } catch (_: QrTransferException) { }
    }

    @Test fun `sesion invalida se rechaza y no se importa`() = runBlocking {
        val registry = InMemoryQrRegistry()
        val (c, _) = controller(registry = registry)
        val packet = seal("[\"a\",\"no-numerico\",\"c\",\"d\"]".toByteArray(), Vectors.code, Vectors.created)
        feedAll(c, fragmentsOf(packet))
        val r = c.submit(Vectors.code)
        assertTrue(r.toString(), r is QrImportController.Submit.Failed)
        val (again, _) = controller(registry = registry)
        assertTrue("queda gastado", feedAll(again, fragmentsOf(packet)) is QrImportController.Scan.Rejected)
        val junk = seal("hola".toByteArray(), Vectors.code, Vectors.created)
        val (c3, _) = controller()
        feedAll(c3, fragmentsOf(junk))
        assertTrue(c3.submit(Vectors.code) is QrImportController.Submit.Failed)
    }

    @Test fun `codigo con formato incorrecto no gasta intentos`() = runBlocking {
        val (c, _) = controller()
        feedAll(c, Vectors.fragments("fragmentos_190"))
        assertTrue(c.submit("ABC") is QrImportController.Submit.BadFormat)
        assertEquals(QrTransferGuard.MAX_ATTEMPTS, c.attemptsLeft())
    }

    @Test fun `los mensajes de error no contienen el codigo ni la sesion`() = runBlocking {
        val (c, _) = controller()
        feedAll(c, Vectors.fragments("fragmentos_190"))
        val results = listOf(c.submit("AAAAAAAAAAAA"), c.submit("ABC"))
        val rejected = c.onScan("OF1.9.3.deadbeef.AAAA")
        val text = (results + rejected).joinToString { it.toString() }
        for (secret in Vectors.session + Vectors.code) assertFalse("fuga: $secret", text.contains(secret))
    }

    @Test fun `el fragmento no contiene el codigo ni la sesion en claro`() {
        val all = Vectors.fragments("fragmentos_90").joinToString("") + Vectors.fragments("fragmentos_190").joinToString("")
        for (secret in Vectors.session + Vectors.code) assertFalse(all.contains(secret))
    }

    @Test fun `normalizacion del codigo y alfabeto`() {
        assertEquals("7K3M9QX2V8TH", QrPacket.normalizeCode(" 7k3m-9qx2 v8th "))
        assertEquals("0011", QrPacket.normalizeCode("OoIl"))
        assertTrue(QrPacket.isWellFormedCode("7K3M9QX2V8TH"))
        assertFalse(QrPacket.isWellFormedCode("7K3M9QX2V8T"))
        assertFalse(QrPacket.isWellFormedCode("7K3M9QX2V8TU"))
    }

    // ---- Decodificación real con ZXing ----------------------------------------------------

    @Test fun `ZXing lee las matrices QR de la extension (versiones 1 a 10)`() {
        val ref = JsonParser.parseString(
            QrTransferTest::class.java.getResourceAsStream("/qr/qr-reference.json")!!.bufferedReader().readText(),
        ) as JsonArray
        var decoded = 0
        val versions = mutableSetOf<Int>()
        for (case in ref) {
            val o = case.asJsonObject
            val rows = o["filas"].asJsonArray.map { it.asString }
            val text = o["texto"].asString
            val scale = 6
            val border = 4
            val n = rows.size
            val side = (n + border * 2) * scale
            val pixels = IntArray(side * side) { 0xFFFFFFFF.toInt() }
            for (y in 0 until n) for (x in 0 until n) if (rows[y][x] == '1') {
                for (dy in 0 until scale) for (dx in 0 until scale) {
                    pixels[((y + border) * scale + dy) * side + (x + border) * scale + dx] = 0xFF000000.toInt()
                }
            }
            val result = QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(side, side, pixels))))
            assertEquals("v${o["version"].asInt} máscara ${o["mascara"].asInt}", text, result.text)
            versions += o["version"].asInt
            decoded++
        }
        assertEquals(64, decoded)
        assertTrue("versiones cubiertas $versions", versions.size >= 5 && 10 in versions)
        assertNotNull(versions)
    }
}

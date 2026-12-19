package com.tacosandtypescript.ofdownloader.storage

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class VaultFormatTest {
    private class MemWrapper(val master: ByteArray = VaultFormat.randomBytes(32)) : DekWrapper {
        override fun wrap(dek: ByteArray, aad: ByteArray): Pair<ByteArray, ByteArray> {
            val iv = VaultFormat.randomBytes(12)
            val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(master, "AES"), GCMParameterSpec(128, iv)); updateAAD(aad) }
            return iv to c.doFinal(dek)
        }
        override fun unwrap(iv: ByteArray, wrapped: ByteArray, aad: ByteArray): ByteArray {
            val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, SecretKeySpec(master, "AES"), GCMParameterSpec(128, iv)); updateAAD(aad) }
            return c.doFinal(wrapped)
        }
    }

    private val wrapper = MemWrapper()
    private fun tmp(): File = File.createTempFile("vault", ".ofm").also { it.deleteOnExit() }

    private fun write(data: ByteArray, file: File = tmp()): File {
        VaultWriter.create(file, wrapper).use { w ->
            var i = 0
            while (i < data.size) { val n = minOf(10_007, data.size - i); w.write(data, i, n); i += n }
            w.finish()
        }
        return file
    }

    private fun sample(n: Int) = ByteArray(n) { (it * 31 + 7).toByte() }

    @Test fun roundTripVariousSizes() {
        for (n in listOf(1, 100, VaultFormat.CHUNK - 1, VaultFormat.CHUNK, VaultFormat.CHUNK + 1, 3 * VaultFormat.CHUNK + 123)) {
            val data = sample(n)
            val f = write(data)
            VaultReader(f, wrapper).use { r ->
                assertEquals(n.toLong(), r.plainLength)
                assertArrayEquals(data, r.inputStream().readBytes())
            }
        }
    }

    @Test fun ciphertextHasNoPlaintext() {
        val marker = "JFIF-SECRET-MARKER-0123456789".toByteArray()
        val data = ByteArray(200_000) { marker[it % marker.size] }
        val raw = write(data).readBytes()
        assertFalse(String(raw, Charsets.ISO_8859_1).contains("SECRET-MARKER"))
        assertTrue(VaultFormat.looksEncrypted(write(data)))
    }

    @Test fun randomAccessReads() {
        val data = sample(5 * VaultFormat.CHUNK + 999)
        VaultReader(write(data), wrapper).use { r ->
            for (pos in listOf(0L, 1L, 65535L, 65536L, 200_000L, data.size - 10L)) {
                val buf = ByteArray(70_000)
                val n = r.read(pos, buf, 0, buf.size)
                assertArrayEquals(data.copyOfRange(pos.toInt(), pos.toInt() + n), buf.copyOf(n))
            }
            assertEquals(-1, r.read(data.size.toLong(), ByteArray(4), 0, 4))
        }
    }

    @Test fun tamperedByteIsRejected() {
        val data = sample(2 * VaultFormat.CHUNK)
        val f = write(data)
        RandomAccessFile(f, "rw").use { it.seek(VaultFormat.HEADER + 5000L); val b = it.read(); it.seek(VaultFormat.HEADER + 5000L); it.write(b xor 1) }
        VaultReader(f, wrapper).use { r ->
            try { r.inputStream().readBytes(); fail("debió fallar") } catch (_: VaultCorruptException) {}
        }
    }

    @Test fun truncationAndAppendAreRejected() {
        val f = write(sample(3 * VaultFormat.CHUNK))
        val whole = f.readBytes()
        val cut = tmp().also { it.writeBytes(whole.copyOf(whole.size - VaultFormat.RECORD - VaultFormat.FOOTER)) }
        try { VaultReader(cut, wrapper).close(); fail() } catch (_: VaultCorruptException) {}
        val grown = tmp().also { it.writeBytes(whole + ByteArray(10)) }
        try { VaultReader(grown, wrapper).close(); fail() } catch (_: VaultCorruptException) {}
    }

    @Test fun reorderedChunksAreRejected() {
        val f = write(sample(3 * VaultFormat.CHUNK))
        val b = f.readBytes()
        val a0 = VaultFormat.HEADER; val a1 = a0 + VaultFormat.RECORD
        val swapped = b.copyOf()
        System.arraycopy(b, a0, swapped, a1, VaultFormat.RECORD)
        System.arraycopy(b, a1, swapped, a0, VaultFormat.RECORD)
        val g = tmp().also { it.writeBytes(swapped) }
        VaultReader(g, wrapper).use { r -> try { r.verifyAll(); fail() } catch (_: VaultCorruptException) {} }
    }

    @Test fun wrongMasterKeyIsRejected() {
        val f = write(sample(1000))
        try { VaultReader(f, MemWrapper()).close(); fail() } catch (_: VaultCorruptException) {}
    }

    @Test fun plaintextFileIsNotAVaultFile() {
        val f = tmp().also { it.writeBytes(ByteArray(500) { 0xFF.toByte() }) }
        assertFalse(VaultFormat.looksEncrypted(f))
        try { VaultReader(f, wrapper).close(); fail() } catch (_: VaultCorruptException) {}
    }

    @Test fun resumeContinuesPartialDownload() {
        val data = sample(4 * VaultFormat.CHUNK + 777)
        val f = tmp()
        val first = VaultWriter.create(f, wrapper)
        first.write(data, 0, 2 * VaultFormat.CHUNK + 500)
        first.close() // corte: el último bloque parcial se pierde
        val resumed = VaultWriter.resume(f, wrapper)!!
        assertEquals(2L * VaultFormat.CHUNK, resumed.resumeOffset)
        val from = resumed.resumeOffset.toInt()
        resumed.write(data, from, data.size - from)
        resumed.finish()
        VaultReader(f, wrapper).use { assertArrayEquals(data, it.inputStream().readBytes()); it.verifyAll() }
    }

    @Test fun resumeOfGarbageReturnsNull() {
        assertNull(VaultWriter.resume(tmp().also { it.writeBytes(ByteArray(300)) }, wrapper))
    }

    @Test fun eachFileGetsDifferentKeyMaterial() {
        val a = write(sample(1000)).readBytes().copyOf(VaultFormat.HEADER)
        val b = write(sample(1000)).readBytes().copyOf(VaultFormat.HEADER)
        assertFalse(a.contentEquals(b))
    }
}

package com.tacosandtypescript.ofdownloader.auth.importer

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/** Lectura acotada, UTF-8 estricto; el llamador conserva la responsabilidad de cerrar el flujo. */
object SessionFileReader {
    const val MAX_BYTES = 64 * 1024

    fun read(input: InputStream): String {
        val buffer = ByteArray(MAX_BYTES + 1)
        var size = 0
        try {
            while (size < buffer.size) {
                val count = input.read(buffer, size, buffer.size - size)
                if (count < 0) break
                if (count == 0) {
                    val next = input.read()
                    if (next < 0) break
                    buffer[size++] = next.toByte()
                } else size += count
            }
            return decode(buffer.copyOf(size))
        } finally {
            buffer.fill(0)
        }
    }

    private fun decode(bytes: ByteArray): String {
        try {
            require(bytes.isNotEmpty()) { "El archivo está vacío." }
            require(bytes.size <= MAX_BYTES) { "El archivo supera el límite de 64 KiB." }
            return try {
                Charsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString().removePrefix("\uFEFF")
            } catch (_: java.nio.charset.CharacterCodingException) {
                throw IllegalArgumentException("El archivo debe estar codificado en UTF-8.")
            }
        } finally {
            bytes.fill(0)
        }
    }
}

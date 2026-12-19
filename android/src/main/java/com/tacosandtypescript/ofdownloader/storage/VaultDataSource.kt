@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.tacosandtypescript.ofdownloader.storage

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import java.io.File
import java.io.IOException

/**
 * Fuente de datos de ExoPlayer que lee del archivo cifrado y descifra en memoria, bloque a bloque.
 * Cada bloque se autentica antes de entregarse al reproductor; no hay copia en claro en disco.
 */
class VaultDataSource(private val vault: MediaVault) : BaseDataSource(/* isNetwork = */ false) {
    private var reader: VaultReader? = null
    private var uri: Uri? = null
    private var position = 0L
    private var remaining = 0L

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        val r = try {
            vault.openReader(File(requireNotNull(dataSpec.uri.path)))
        } catch (e: IOException) {
            throw androidx.media3.datasource.DataSourceException(e, androidx.media3.common.PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        }
        reader = r
        if (dataSpec.position > r.plainLength) throw androidx.media3.datasource.DataSourceException(androidx.media3.common.PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        position = dataSpec.position
        remaining = if (dataSpec.length == C.LENGTH_UNSET.toLong()) r.plainLength - position else minOf(dataSpec.length, r.plainLength - position)
        transferStarted(dataSpec)
        return remaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (remaining == 0L) return C.RESULT_END_OF_INPUT
        val n = try {
            reader!!.read(position, buffer, offset, minOf(length.toLong(), remaining).toInt())
        } catch (e: IOException) {
            throw androidx.media3.datasource.DataSourceException(e, androidx.media3.common.PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        }
        if (n <= 0) return C.RESULT_END_OF_INPUT
        position += n; remaining -= n
        bytesTransferred(n)
        return n
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        try { reader?.close() } finally {
            reader = null
            if (uri != null) { uri = null; transferEnded() }
        }
    }

    class Factory(private val vault: MediaVault) : DataSource.Factory {
        override fun createDataSource(): DataSource = VaultDataSource(vault)
    }
}

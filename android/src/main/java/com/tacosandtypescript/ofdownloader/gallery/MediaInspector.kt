package com.tacosandtypescript.ofdownloader.gallery

import com.tacosandtypescript.ofdownloader.storage.MediaVault
import java.io.File

object MediaInspector {
    /** Duración de un vídeo cifrado en milisegundos (se lee descifrando en memoria), o 0 si no puede leerse. */
    fun durationMs(vault: MediaVault, file: File): Long = vault.videoDurationMs(file)
}

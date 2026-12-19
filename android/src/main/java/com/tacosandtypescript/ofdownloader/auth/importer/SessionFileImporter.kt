package com.tacosandtypescript.ofdownloader.auth.importer

import com.tacosandtypescript.ofdownloader.auth.SessionCredentials
import java.io.InputStream

/** Solo procesa y guarda localmente. Ninguna etapa realiza solicitudes de red. */
class SessionFileImporter(private val save: (SessionCredentials) -> Unit) {
    fun prepare(input: InputStream): SessionCredentials =
        SessionFileValidator.validate(SessionFileReader.read(input))

    fun confirm(credentials: SessionCredentials) = save(credentials)
}

package com.tacosandtypescript.ofdownloader.auth.importer

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.tacosandtypescript.ofdownloader.auth.SessionCredentials
import com.tacosandtypescript.ofdownloader.auth.SessionValidator
import java.io.StringReader
import java.time.Instant

/** Formato documentado por OF Downloader Exporter 1.0.6, lib/export-data.js. */
object SessionFileValidator {
    fun validate(text: String): SessionCredentials {
        val root = try {
            JsonReader(StringReader(text)).use { reader ->
                reader.strictness = Strictness.STRICT
                val value = readValue(reader, 0)
                require(reader.peek() == JsonToken.END_DOCUMENT)
                require(value.isJsonObject)
                value.asJsonObject
            }
        } catch (_: Exception) {
            throw IllegalArgumentException("El archivo no contiene un objeto JSON válido (sin claves duplicadas ni contenido adicional).")
        }
        require(string(root, "format") == "ofbackup-auth") { "Formato no compatible: se esperaba ofbackup-auth." }
        val version = root.get("version")
        require(version is JsonPrimitive && version.isNumber && version.asString == "1") {
            "Versión no compatible: se requiere version 1."
        }
        val created = string(root, "created_at")
        try {
            Instant.parse(created)
        } catch (_: Exception) {
            throw IllegalArgumentException("El campo created_at debe ser una fecha ISO-8601 válida.")
        }
        val auth = root.get("auth")
        require(auth is JsonObject) { "Falta el objeto auth o tiene un formato incorrecto." }
        val values = listOf("sess", "auth_id", "x-bc", "user_agent").associateWith { string(auth, it) }
        return SessionValidator.validate(values)
    }

    private fun string(obj: JsonObject, key: String): String {
        val value = obj.get(key)
        require(value is JsonPrimitive && value.isString && value.asString.isNotBlank()) {
            "Falta el campo $key o debe ser texto no vacío."
        }
        return value.asString
    }

    private fun readValue(reader: JsonReader, depth: Int): JsonElement {
        require(depth <= 16)
        return when (reader.peek()) {
            JsonToken.BEGIN_OBJECT -> JsonObject().apply {
                reader.beginObject()
                while (reader.hasNext()) {
                    val name = reader.nextName()
                    require(!has(name))
                    add(name, readValue(reader, depth + 1))
                }
                reader.endObject()
            }
            JsonToken.BEGIN_ARRAY -> JsonArray().apply {
                reader.beginArray()
                while (reader.hasNext()) add(readValue(reader, depth + 1))
                reader.endArray()
            }
            JsonToken.STRING -> JsonPrimitive(reader.nextString())
            JsonToken.NUMBER -> JsonPrimitive(com.google.gson.internal.LazilyParsedNumber(reader.nextString()))
            JsonToken.BOOLEAN -> JsonPrimitive(reader.nextBoolean())
            JsonToken.NULL -> { reader.nextNull(); JsonNull.INSTANCE }
            else -> throw IllegalArgumentException()
        }
    }
}

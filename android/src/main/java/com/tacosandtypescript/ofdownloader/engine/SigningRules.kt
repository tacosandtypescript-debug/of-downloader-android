package com.tacosandtypescript.ofdownloader.engine

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.security.MessageDigest

/**
 * Reglas de firma de peticiones. Port de `ios/of_ios/api.py`.
 *
 * Firma: SHA-1 sobre `static_param \n timestamp \n path?query \n auth_id`; el checksum suma
 * los dígitos ASCII del hash en los índices indicados y aplica una constante. El resultado
 * se formatea con `format`, con la misma semántica de `str.format` de Python (`{}` decimal,
 * `{:x}` hexadecimal).
 */
data class SigningRules(
    val staticParam: String,
    val format: String,
    val checksumIndexes: List<Int>,
    val checksumConstant: Long,
    val appToken: String,
) {
    /** Valor del encabezado `sign` para [url] con el [timestamp] en milisegundos. */
    fun signature(url: String, authId: String, timestamp: String): String {
        val uri = URI(url)
        val path = (uri.rawPath ?: "/") + (uri.rawQuery?.let { "?$it" } ?: "")
        val digest = sha1Hex(listOf(staticParam, timestamp, path, authId).joinToString("\n"))
        val checksum = checksumIndexes.sumOf { digest[it].code.toLong() } + checksumConstant
        return applyFormat(format, digest, kotlin.math.abs(checksum))
    }

    companion object {
        /**
         * Identificador público de la aplicación, no una credencial. Se envía en la cabecera `app-token` de cada
         * petición y no entra en el cálculo de `sign` (SHA-1 de static_param, timestamp, ruta y auth_id). La
         * autenticación de la cuenta la hacen `sess`, `auth_id` y `x-bc`, que vienen de la sesión importada y no
         * están en el código. Se usa solo si las reglas remotas no traen `app-token`. Ver SECURITY.md.
         */
        const val DEFAULT_APP_TOKEN = "33d57ade8c02dbc5a333db99ff9ae26a"
        private const val SHA1_HEX_LENGTH = 40

        /** Lee y valida reglas. Lanza excepciones si el formato no es el esperado. */
        fun parse(data: JSONObject): SigningRules {
            val format = if (data.optString("suffix").isNotEmpty()) {
                "${data.getString("prefix")}:{}:{:x}:${data.getString("suffix")}"
            } else {
                data.getString("format")
            }
            val indexes = data.getJSONArray("checksum_indexes").toIntList()
            val appToken = data.optString("app-token").ifEmpty {
                data.optString("app_token").ifEmpty { DEFAULT_APP_TOKEN }
            }
            val rules = SigningRules(
                staticParam = data.getString("static_param"),
                format = format,
                checksumIndexes = indexes,
                checksumConstant = data.getLong("checksum_constant"),
                appToken = appToken,
            )
            require(rules.staticParam.isNotEmpty() && rules.format.isNotEmpty() && rules.checksumIndexes.isNotEmpty()) {
                "Las reglas de firma están vacías."
            }
            require(rules.staticParam.length <= 128 && rules.format.length <= 512) { "Reglas de firma demasiado largas." }
            require(rules.appToken.isNotEmpty() && rules.appToken.length <= 128) { "app-token no válido." }
            require(rules.checksumIndexes.all { it in 0 until SHA1_HEX_LENGTH }) { "Índices de checksum fuera de rango." }
            return rules
        }

        internal fun sha1Hex(text: String): String =
            MessageDigest.getInstance("SHA-1")
                .digest(text.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it.toInt() and 0xff) }

        /** Aplica el formato con el orden de argumentos de Python: (digest, checksum). */
        internal fun applyFormat(format: String, digest: String, checksum: Long): String {
            val out = StringBuilder()
            var argument = 0
            var index = 0
            while (index < format.length) {
                val char = format[index]
                when {
                    char == '{' && format.getOrNull(index + 1) == '{' -> {
                        out.append('{')
                        index += 2
                    }
                    char == '}' && format.getOrNull(index + 1) == '}' -> {
                        out.append('}')
                        index += 2
                    }
                    char == '{' -> {
                        val end = format.indexOf('}', index)
                        require(end > index) { "Formato de firma inválido." }
                        val spec = format.substring(index + 1, end)
                        val position = argument++
                        out.append(
                            when (spec) {
                                "" -> when (position) {
                                    0 -> digest
                                    1 -> checksum.toString()
                                    else -> throw IllegalArgumentException("Formato de firma inválido.")
                                }
                                ":x" -> if (position == 1) checksum.toString(16) else
                                    throw IllegalArgumentException("Formato de firma inválido.")
                                else -> throw IllegalArgumentException("Formato de firma inválido.")
                            },
                        )
                        index = end + 1
                    }
                    else -> {
                        out.append(char)
                        index++
                    }
                }
            }
            return out.toString()
        }

        private fun JSONArray.toIntList(): List<Int> = (0 until length()).map { getInt(it) }
    }
}

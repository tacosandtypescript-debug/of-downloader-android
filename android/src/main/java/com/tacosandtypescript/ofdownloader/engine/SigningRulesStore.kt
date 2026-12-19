package com.tacosandtypescript.ofdownloader.engine

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * Obtiene las reglas de firma desde las fuentes del motor iOS, las valida y las guarda en caché.
 * Las reglas no contienen credenciales; solo se usan para firmar.
 */
class SigningRulesStore(private val file: File) {
    @Volatile private var cached: SigningRules? = null

    suspend fun get(force: Boolean = false): SigningRules = withContext(Dispatchers.IO) {
        if (!force) {
            cached?.let { return@withContext it }
            loadFromDisk()?.let {
                cached = it
                return@withContext it
            }
        }
        fetchFromSources()
    }

    /**
     * Todas las reglas que publican las fuentes ahora mismo, salvo [exclude]. Sirve para probar cuál
     * acepta OnlyFans cuando una firma se rechaza; las fuentes públicas no siempre están al día.
     */
    suspend fun alternatives(exclude: SigningRules?): List<SigningRules> = withContext(Dispatchers.IO) {
        RULE_SOURCES.mapNotNull { source ->
            try {
                val response = Http.open(source, mapOf("User-Agent" to "OF-Downloader-Android/0.2"))
                val body = try {
                    if (response.code !in 200..299) return@mapNotNull null
                    Http.readBody(response, MAX_RULES_BYTES)
                } finally {
                    response.connection.disconnect()
                }
                val text = String(body, Charsets.UTF_8)
                SigningRules.parse(JSONObject(text)).takeIf { it != exclude }?.let { it to text }
            } catch (_: Exception) {
                null
            }
        }.distinctBy { it.first }.map { (rules, text) -> pending[rules] = text; rules }
    }

    /** Guarda como válidas las reglas que OnlyFans acaba de aceptar. */
    fun commit(rules: SigningRules) {
        val text = pending[rules] ?: return
        writeAtomically(text)
        cached = rules
        pending.clear()
    }

    private val pending = java.util.concurrent.ConcurrentHashMap<SigningRules, String>()


    private fun loadFromDisk(): SigningRules? {
        if (!file.isFile) return null
        if (System.currentTimeMillis() - file.lastModified() > MAX_AGE_MS) return null
        return try {
            SigningRules.parse(JSONObject(file.readText(Charsets.UTF_8)))
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchFromSources(): SigningRules {
        var lastError: Exception? = null
        for (source in RULE_SOURCES) {
            try {
                val response = Http.open(source, mapOf("User-Agent" to "OF-Downloader-Android/0.2"))
                val body = try {
                    if (response.code !in 200..299) throw IllegalStateException("HTTP ${response.code}")
                    Http.readBody(response, MAX_RULES_BYTES)
                } finally {
                    response.connection.disconnect()
                }
                val text = String(body, Charsets.UTF_8)
                val rules = SigningRules.parse(JSONObject(text))
                writeAtomically(text)
                cached = rules
                return rules
            } catch (exception: Exception) {
                lastError = exception
            }
        }
        throw ApiException("No se pudieron actualizar las reglas de firma.", cause = lastError)
    }

    private fun writeAtomically(text: String) {
        file.parentFile?.mkdirs()
        val temporary = File(file.path + ".tmp")
        temporary.writeText(text, Charsets.UTF_8)
        if (!temporary.renameTo(file)) {
            file.delete()
            temporary.renameTo(file)
        }
    }

    companion object {
        private const val MAX_AGE_MS = 6 * 60 * 60 * 1000L
        private const val MAX_RULES_BYTES = 256 * 1024
        private val RULE_SOURCES = listOf(
            "https://raw.githubusercontent.com/xagler/dynamic-rules/main/onlyfans.json",
            "https://raw.githubusercontent.com/datawhores/onlyfans-dynamic-rules/main/dynamicRules.json",
        )
    }
}

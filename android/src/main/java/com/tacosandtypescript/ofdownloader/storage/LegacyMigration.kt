package com.tacosandtypescript.ofdownloader.storage

import android.content.Context
import com.tacosandtypescript.ofdownloader.data.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * Migra medios guardados en claro (`filesDir/media/...`) al almacén cifrado.
 *
 * Para cada archivo: cifra a un `.part`, descifra todo el resultado y compara su SHA-256 con el
 * del original; solo entonces actualiza la base de datos y borra el original. Si algo falla,
 * el original se conserva intacto y la migración se reintenta en el siguiente arranque.
 */
class LegacyMigration(
    context: Context,
    private val database: AppDatabase,
    private val vault: MediaVault,
    private val legacyRoot: File,
) {
    data class Report(val migrated: Int, val failed: Int, val untracked: Int)

    private val mutex = Mutex()
    private val prefs = context.getSharedPreferences("storage_migration", Context.MODE_PRIVATE)

    fun hasPending(): Boolean = legacyRoot.exists() && legacyRoot.walkTopDown().any { it.isFile }

    suspend fun run(): Report = mutex.withLock {
        withContext(Dispatchers.IO) {
            var ok = 0
            var bad = 0
            val dao = database.media()
            val legacyBase = runCatching { legacyRoot.canonicalPath + File.separator }.getOrDefault("")
            for (row in dao.allPaths()) {
                val src = File(row.filePath)
                val isLegacy = runCatching { src.canonicalPath.startsWith(legacyBase) }.getOrDefault(false)
                if (!isLegacy) continue
                val entity = dao.byId(row.id) ?: continue
                if (!src.isFile) { continue }
                val target = vault.fileFor(entity.creatorId, entity.mediaId)
                val part = vault.partialFor(target)
                try {
                    // Recuperación: si un intento previo ya dejó un destino íntegro con el mismo contenido, se reutiliza.
                    if (!(target.isFile && matches(src, target))) {
                        part.delete()
                        target.parentFile?.mkdirs()
                        vault.createWriter(part).use { w ->
                            src.inputStream().use { input ->
                                val buf = ByteArray(64 * 1024)
                                while (true) { val n = input.read(buf); if (n < 0) break; w.write(buf, 0, n) }
                            }
                            w.finish()
                        }
                        if (!matches(src, part)) { part.delete(); bad++; continue }
                        if (target.exists()) target.delete()
                        if (!part.renameTo(target)) { part.delete(); bad++; continue }
                    }
                    // Comprobación final: el archivo cifrado se abre y su longitud coincide.
                    if (vault.plainLength(target) != src.length()) { bad++; continue }
                    dao.setPath(row.id, target.absolutePath)
                    vault.secureDelete(src)
                    ok++
                } catch (_: Exception) {
                    part.delete()
                    bad++
                }
            }
            // Carpetas vacías y restos de .part de la carpeta antigua.
            legacyRoot.walkBottomUp().forEach { f ->
                if (f.isFile && f.name.endsWith(MediaVault.PART)) vault.secureDelete(f)
                else if (f.isDirectory && f != legacyRoot && f.list().isNullOrEmpty()) f.delete()
            }
            val left = legacyRoot.walkTopDown().count { it.isFile }
            if (left == 0) legacyRoot.deleteRecursively()
            prefs.edit().putInt("last_migrated", ok).putInt("last_failed", bad).apply()
            Report(ok, bad, left - bad.coerceAtMost(left))
        }
    }

    private fun matches(plain: File, encrypted: File): Boolean = try {
        val a = MessageDigest.getInstance("SHA-256")
        plain.inputStream().use { i -> val b = ByteArray(64 * 1024); while (true) { val n = i.read(b); if (n < 0) break; a.update(b, 0, n) } }
        vault.openReader(encrypted).use { it.verifyAll().contentEquals(a.digest()) }
    } catch (_: Exception) { false }
}

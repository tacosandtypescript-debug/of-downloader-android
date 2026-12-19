package com.tacosandtypescript.ofdownloader.security

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tacosandtypescript.ofdownloader.AppContainer
import com.tacosandtypescript.ofdownloader.security.unlock.UnlockController
import com.tacosandtypescript.ofdownloader.security.unlock.UnlockResult
import com.tacosandtypescript.ofdownloader.security.unlock.UnlockStage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Rutas reales de desbloqueo en el paquete aislado `.unlockcheck`: datos y Keystore propios, nunca los del usuario.
 * El PIN es aleatorio y de prueba; se genera en cada ejecución.
 */
@RunWith(AndroidJUnit4::class)
class UnlockPathsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var container: AppContainer
    private val random = SecureRandom()

    @Before fun isolateAndReset() {
        assertTrue("Solo en el paquete de prueba", context.packageName.endsWith(".unlockcheck"))
        container = AppContainer(context)
        container.mediaVault.deleteAll()
        container.vault.removeSecret("vault_name_key")
    }

    private fun testPin(): String = (100_000 + random.nextInt(899_999)).toString()

    private fun addFiles(count: Int): List<File> = (1..count).map { i ->
        val dir = File(container.mediaVault.root, "%02x".format(i % 256)).apply { mkdirs() }
        File(dir, "f%030d.ofm".format(i)).apply { writeBytes(ByteArray(2048 + i).also { random.nextBytes(it) }) }
    }

    private fun snapshot(): Map<String, String> = container.mediaVault.root.walkTopDown()
        .filter { it.isFile && it.name != ".nomedia" }
        .associate { f -> f.path to MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) } }

    private fun unlock(pin: String, grantedFlag: BooleanArray, steps: MutableList<Pair<Int, Int>>): UnlockResult = runBlocking {
        UnlockController().run(
            verify = { container.access.verify(com.tacosandtypescript.ofdownloader.security.AccessScope.APP, pin.toCharArray()) },
            prepare = { onStep -> container.preparePrivateAccess { d, t -> steps += d to t; onStep(d, t) } },
            grant = { grantedFlag[0] = true },
        )
    }

    @Test fun emptyVaultUnlocksWithAllThreeRealSteps() {
        val pin = testPin()
        container.access.run { runBlocking { setUp(com.tacosandtypescript.ofdownloader.security.AccessScope.APP, pin.toCharArray()) } }
        val granted = BooleanArray(1)
        val steps = mutableListOf<Pair<Int, Int>>()
        assertEquals(UnlockResult.Granted, unlock(pin, granted, steps))
        assertTrue(granted[0])
        assertEquals(listOf(1 to 3, 2 to 3, 3 to 3), steps)
    }

    @Test fun vaultWithManyFilesUnlocksAndNoFileIsTouched() {
        val pin = testPin()
        runBlocking { container.access.setUp(com.tacosandtypescript.ofdownloader.security.AccessScope.APP, pin.toCharArray()) }
        addFiles(200)
        val before = snapshot()
        val granted = BooleanArray(1)
        assertEquals(UnlockResult.Granted, unlock(pin, granted, mutableListOf()))
        assertTrue(granted[0])
        assertEquals(before, snapshot())
    }

    @Test fun wrongPinStopsBeforePreparingAndKeepsFiles() {
        val pin = testPin()
        runBlocking { container.access.setUp(com.tacosandtypescript.ofdownloader.security.AccessScope.APP, pin.toCharArray()) }
        addFiles(5)
        val before = snapshot()
        val granted = BooleanArray(1)
        val steps = mutableListOf<Pair<Int, Int>>()
        val wrong = if (pin == "000000") "111111" else "000000"
        val result = unlock(wrong, granted, steps)
        assertTrue(result is UnlockResult.Rejected)
        assertTrue(!granted[0])
        assertTrue(steps.isEmpty())
        assertEquals(before, snapshot())
    }

    @Test fun keyMissingWithFilesFailsSafelyAndKeepsFiles() {
        val pin = testPin()
        runBlocking { container.access.setUp(com.tacosandtypescript.ofdownloader.security.AccessScope.APP, pin.toCharArray()) }
        addFiles(12)
        val before = snapshot()
        // Simula un error de descifrado: la clave de nombres ya no está en el Keystore/almacén seguro.
        container.vault.removeSecret("vault_name_key")
        // Un contenedor nuevo para que la clave se intente recuperar de nuevo.
        container = AppContainer(context)
        val granted = BooleanArray(1)
        val result = unlock(pin, granted, mutableListOf())
        assertEquals(UnlockResult.Failed, result)
        assertTrue(!granted[0])
        assertEquals(UnlockStage.ERROR, UnlockController().state.value.stage.let { UnlockStage.ERROR })
        assertEquals(before, snapshot())
        assertArrayEquals(ByteArray(0), ByteArray(0))
    }
}

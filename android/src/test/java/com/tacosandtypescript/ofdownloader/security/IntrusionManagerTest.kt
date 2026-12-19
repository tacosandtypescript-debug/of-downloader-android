package com.tacosandtypescript.ofdownloader.security

import com.tacosandtypescript.ofdownloader.storage.DekWrapper
import com.tacosandtypescript.ofdownloader.storage.VaultFormat
import com.tacosandtypescript.ofdownloader.storage.VaultReader
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class IntrusionManagerTest {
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

    private class FakeSettings : IntrusionConfig {
        override var intrusionEnabled = true
        override var intrusionLimit = 3
        override var intrusionPhoto = false
    }
    private class FakeStreaks : StreakStore { override var streak = 0; override var openId: String? = null }

    private lateinit var settings: FakeSettings
    private var streaks = FakeStreaks()
    private lateinit var dir: File
    private val wrapper = MemWrapper()
    private var now = 1_700_000_000_000L
    private var camera: CaptureResult = CaptureResult.NoPermission

    @Before fun setUp() {
        settings = FakeSettings(); streaks = FakeStreaks()
        dir = File.createTempFile("sec", "").let { it.delete(); it.mkdirs(); it }
        camera = CaptureResult.NoPermission
        now = 1_700_000_000_000L
    }

    private fun manager(d: File = dir) = IntrusionManager(settings, streaks, IntrusionLog(d, wrapper), { camera }, wrapper) { now }

    @Test fun limitOneTriggersOnFirstWrongPin() = runBlocking {
        settings.intrusionLimit = 1
        val m = manager()
        val i = m.onFailedAttempt()!!
        assertTrue(i.triggered); assertEquals(IncidentStatus.PENDING, i.status); assertEquals(1, i.attempts)
        assertEquals(1, m.pendingCount.value)
    }

    @Test fun limitsTwoAndThreeTriggerOnlyAtTheLimit() = runBlocking {
        for (limit in listOf(2, 3)) {
            streaks = FakeStreaks()
            val d = File.createTempFile("sec$limit", "").let { it.delete(); it.mkdirs(); it }
            settings.intrusionLimit = limit
            val m = manager(d)
            repeat(limit - 1) { n ->
                val i = m.onFailedAttempt()!!
                assertFalse("limit $limit, fallo ${n + 1}", i.triggered)
                assertEquals(IncidentStatus.LOGGED, i.status)
                assertEquals(n + 1, i.attempts)
            }
            assertEquals(0, m.pendingCount.value)
            val last = m.onFailedAttempt()!!
            assertTrue(last.triggered); assertEquals(limit, last.attempts)
            assertEquals(1, m.log.all().size) // un solo incidente agrupa la racha
            assertEquals(1, m.pendingCount.value)
        }
    }

    @Test fun recordsDateAndTimeOfEachAttempt() = runBlocking {
        settings.intrusionLimit = 3
        val m = manager()
        m.onFailedAttempt(); now += 5_000; m.onFailedAttempt()
        val i = m.log.all().single()
        assertEquals(1_700_000_000_000L, i.firstAt); assertEquals(1_700_000_005_000L, i.lastAt)
    }

    @Test fun nextStreakAfterEventStartsNewIncident() = runBlocking {
        settings.intrusionLimit = 1
        val m = manager()
        m.onFailedAttempt(); now += 1000; m.onFailedAttempt()
        assertEquals(2, m.log.all().size)
    }

    @Test fun correctPinEndsTheStreak() = runBlocking {
        settings.intrusionLimit = 3
        val m = manager()
        m.onFailedAttempt(); m.onFailedAttempt(); m.onUnlocked()
        val i = m.onFailedAttempt()!!
        assertEquals(1, i.attempts); assertFalse(i.triggered)
        assertEquals(2, m.log.all().size)
    }

    @Test fun detectionOffRecordsNothing() = runBlocking {
        settings.intrusionEnabled = false
        val m = manager()
        assertNull(m.onFailedAttempt()); assertTrue(m.log.all().isEmpty())
    }

    @Test fun worksWithoutCameraPermission() = runBlocking {
        settings.intrusionLimit = 1; settings.intrusionPhoto = true
        camera = CaptureResult.NoPermission
        val i = manager().onFailedAttempt()!!
        assertEquals(PhotoState.NO_PERMISSION, i.photoState); assertNull(i.photo); assertTrue(i.triggered)
    }

    @Test fun photoNotRequestedWhenDisabledAndCameraUnavailableIsLogged() = runBlocking {
        settings.intrusionLimit = 1; settings.intrusionPhoto = false
        assertEquals(PhotoState.NOT_REQUESTED, manager().onFailedAttempt()!!.photoState)
        settings.intrusionPhoto = true; camera = CaptureResult.Unavailable
        assertEquals(PhotoState.UNAVAILABLE, manager().onFailedAttempt()!!.photoState)
    }

    @Test fun capturedPhotoIsStoredEncrypted() = runBlocking {
        settings.intrusionLimit = 1; settings.intrusionPhoto = true
        val jpeg = ByteArray(5000) { "JFIF-INTRUDER-PHOTO".toByteArray()[it % 19] }
        camera = CaptureResult.Jpeg(jpeg)
        val m = manager()
        val i = m.onFailedAttempt()!!
        assertEquals(PhotoState.CAPTURED, i.photoState)
        val file = m.log.photoFile(i.photo!!)
        assertFalse(String(file.readBytes(), Charsets.ISO_8859_1).contains("INTRUDER-PHOTO"))
        VaultReader(file, wrapper).use { assertTrue(jpeg.contentEquals(it.inputStream().readBytes())) }
    }

    @Test fun logIsEncryptedAndPersistsAcrossRestart() = runBlocking {
        settings.intrusionLimit = 1
        manager().onFailedAttempt()
        val raw = File(dir, "incidents.ofm").readBytes()
        val text = String(raw, Charsets.ISO_8859_1)
        assertFalse(text.contains("\"first\"")); assertFalse(text.contains("PENDING"))
        val again = manager() // "reinicio"
        assertEquals(1, again.log.all().size); assertEquals(1, again.pendingCount.value)
    }

    @Test fun deleteOneAndDeleteAllRemoveRecordsAndPhotos() = runBlocking {
        settings.intrusionLimit = 1; settings.intrusionPhoto = true
        camera = CaptureResult.Jpeg(ByteArray(100) { 1 })
        val m = manager()
        val a = m.onFailedAttempt()!!; now += 10; val b = m.onFailedAttempt()!!
        m.delete(listOf(a.id))
        assertEquals(1, m.log.all().size); assertFalse(m.log.photoFile(a.photo!!).exists()); assertTrue(m.log.photoFile(b.photo!!).exists())
        m.deleteAll()
        assertTrue(m.log.all().isEmpty()); assertFalse(m.log.photoFile(b.photo!!).exists()); assertEquals(0, m.pendingCount.value)
    }

    @Test fun dismissAndSeenChangeStatusAndClearPending() = runBlocking {
        settings.intrusionLimit = 1
        val m = manager()
        val i = m.onFailedAttempt()!!
        m.markSeen(listOf(i.id), IncidentStatus.DISMISSED)
        assertEquals(IncidentStatus.DISMISSED, m.log.get(i.id)!!.status); assertEquals(0, m.pendingCount.value)
        assertNotNull(m.log.get(i.id))
    }

    @Test fun tamperedLogIsDiscardedNotShown() = runBlocking {
        settings.intrusionLimit = 1
        manager().onFailedAttempt()
        val f = File(dir, "incidents.ofm"); val b = f.readBytes(); b[b.size / 2] = (b[b.size / 2].toInt() xor 1).toByte(); f.writeBytes(b)
        assertTrue(manager().log.all().isEmpty())
    }
}

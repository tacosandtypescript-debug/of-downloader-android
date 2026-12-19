package com.tacosandtypescript.ofdownloader.security

import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tacosandtypescript.ofdownloader.storage.MediaVault
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Solo se instala en .unlockcheck, UID/Keystore/archivos independientes de los del propietario. */
@RunWith(AndroidJUnit4::class)
class UnlockBaselineTest {
    @Test fun measureRealOperationsWithoutChangingProductionData() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(context.packageName.endsWith(".unlockcheck"))
        val fixture = charArrayOf('6','5','4','3','2','1')
        val hash = PasswordHasher.hash(fixture)
        repeat(3) {
            val start = SystemClock.elapsedRealtimeNanos()
            assertTrue(PasswordHasher.verify(fixture, hash))
            metric("verify", start)
        }
        val secure = SecureVault(context)
        secure.putSecret("unlock_benchmark", ByteArray(32) { 7 })
        repeat(3) {
            val start = SystemClock.elapsedRealtimeNanos()
            val bytes = secure.getSecret("unlock_benchmark")!!
            metric("key_recovery", start)
            bytes.fill(0)
        }
        val start = SystemClock.elapsedRealtimeNanos()
        MediaVault(context, secure)
        metric("media_vault_constructor", start)
        secure.removeSecret("unlock_benchmark")
        fixture.fill('\u0000')
    }
    private fun metric(phase: String, start: Long) {
        Log.i("OFUnlockMetrics", "phase=$phase elapsed_ms=${(SystemClock.elapsedRealtimeNanos()-start)/1_000_000.0}")
    }
}

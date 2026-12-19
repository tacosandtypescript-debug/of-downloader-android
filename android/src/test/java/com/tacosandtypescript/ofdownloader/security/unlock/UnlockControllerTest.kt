package com.tacosandtypescript.ofdownloader.security.unlock

import com.tacosandtypescript.ofdownloader.security.AccessCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnlockControllerTest {
    private fun controller(ticks: LongArray = longArrayOf(0)) =
        UnlockController(nanoTime = { ticks[0] })

    @Test fun successGoesThroughVerifyingPreparingGranted() = runTest {
        val c = controller()
        val seen = mutableListOf<UnlockStage>()
        val steps = mutableListOf<Pair<Int, Int>>()
        var granted: UnlockState? = null
        val result = c.run(
            verify = { seen += c.state.value.stage; AccessCheck.Granted },
            prepare = { onStep -> seen += c.state.value.stage; onStep(1, 3); steps += 1 to 3; onStep(3, 3); steps += 3 to 3 },
            grant = { granted = it },
        )
        assertEquals(UnlockResult.Granted, result)
        assertEquals(listOf(UnlockStage.VERIFYING, UnlockStage.PREPARING), seen)
        assertEquals(listOf(1 to 3, 3 to 3), steps)
        assertEquals(UnlockStage.GRANTED, granted?.stage)
        assertEquals(UnlockStage.GRANTED, c.state.value.stage)
        assertEquals(1f, c.state.value.prepareFraction, 0f)
    }

    @Test fun wrongPinDoesNotPrepareNorGrant() = runTest {
        val c = controller()
        var prepared = false
        var granted = false
        val denied = AccessCheck.Denied(attemptsLeft = 4, lockedForMs = 0)
        val result = c.run(
            verify = { denied },
            prepare = { prepared = true },
            grant = { granted = true },
        )
        assertEquals(UnlockResult.Rejected(denied), result)
        assertFalse(prepared)
        assertFalse(granted)
        assertEquals(UnlockStage.IDLE, c.state.value.stage)
    }

    @Test fun lockedOutIsRejectedWithoutPreparing() = runTest {
        val c = controller()
        val result = c.run(verify = { AccessCheck.LockedOut(1000) }, prepare = { error("no debe llamarse") }, grant = { error("no") })
        assertTrue(result is UnlockResult.Rejected)
    }

    @Test fun prepareFailureStopsInErrorAndNeverGrants() = runTest {
        val c = controller()
        var granted = false
        val result = c.run(
            verify = { AccessCheck.Granted },
            prepare = { onStep -> onStep(1, 3); throw IllegalStateException("clave no disponible") },
            grant = { granted = true },
        )
        assertEquals(UnlockResult.Failed, result)
        assertFalse(granted)
        assertEquals(UnlockStage.ERROR, c.state.value.stage)
        // El mensaje mostrado es genérico: no incluye el detalle técnico.
        assertFalse(UnlockController.ERROR_MESSAGE.contains("clave no disponible"))
        c.clearError()
        assertEquals(UnlockStage.IDLE, c.state.value.stage)
    }

    @Test fun secondRequestWhileRunningIsIgnored() = runTest {
        val c = controller()
        val release = CompletableDeferred<Unit>()
        val first = async {
            c.run(verify = { release.await(); AccessCheck.Granted }, prepare = {}, grant = {})
        }
        // Espera a que la primera petición esté dentro de la verificación.
        kotlinx.coroutines.yield()
        assertEquals(UnlockResult.InProgress, c.run(verify = { error("no debe llamarse") }, prepare = {}, grant = {}))
        release.complete(Unit)
        assertEquals(UnlockResult.Granted, first.await())
    }

    @Test fun cancellationResetsToIdleAndRethrows() = runTest {
        val c = controller()
        var threw = false
        try {
            c.run(verify = { AccessCheck.Granted }, prepare = { throw CancellationException("cancelado") }, grant = {})
        } catch (_: CancellationException) {
            threw = true
        }
        assertTrue(threw)
        assertEquals(UnlockStage.IDLE, c.state.value.stage)
    }

    @Test fun timingsComeFromInjectedClock() = runTest {
        val ticks = longArrayOf(0)
        val c = UnlockController(nanoTime = { ticks[0] })
        var ready: UnlockState? = null
        c.run(
            verify = { ticks[0] += 3_300_000_000L; AccessCheck.Granted },
            prepare = { ticks[0] += 40_000_000L },
            grant = { ready = it },
        )
        assertEquals(3300L, ready!!.verifyMs)
        assertEquals(40L, ready!!.prepareMs)
        assertEquals(3340L, ready!!.operationsMs)
    }

    @Test fun progressFractionIsRealAndBounded() {
        assertEquals(0f, UnlockState(UnlockStage.PREPARING, done = 0, total = 0).prepareFraction, 0f)
        assertEquals(1f / 3f, UnlockState(UnlockStage.PREPARING, done = 1, total = 3).prepareFraction, 0.0001f)
        assertEquals(1f, UnlockState(UnlockStage.PREPARING, done = 5, total = 3).prepareFraction, 0f)
    }
}

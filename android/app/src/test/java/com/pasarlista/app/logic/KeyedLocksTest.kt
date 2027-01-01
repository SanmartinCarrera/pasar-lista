package com.pasarlista.app.logic

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class KeyedLocksTest {
    @Test fun mismaClaveMismoCandado() {
        val locks = KeyedLocks()
        assertSame(locks.of("a"), locks.of("a"))
        assertNotSame(locks.of("a"), locks.of("b"))
    }

    @Test fun esperarHastaQueTermineLoPendiente() = runTest {
        val locks = KeyedLocks()
        locks.of("a").lock()
        var done = false
        launch { locks.awaitIdle("a"); done = true }
        runCurrent()
        assertFalse(done)
        locks.awaitIdle("b") // otra lista no espera
        locks.of("a").unlock()
        runCurrent()
        assertTrue(done)
    }

    @Test fun lasEscriturasEnColaVanAntes() = runTest {
        val locks = KeyedLocks()
        val order = mutableListOf<String>()
        locks.of("a").lock()
        launch { locks.of("a").withLock { order += "guardar" } }
        runCurrent()
        launch { locks.awaitIdle("a"); order += "abrir" }
        runCurrent()
        locks.of("a").unlock()
        runCurrent()
        assertTrue(order == listOf("guardar", "abrir"))
    }
}

package com.pasarlista.app.logic

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/** Un candado por clave (lista o archivo), compartido por toda la app. */
class KeyedLocks {
    private val locks = ConcurrentHashMap<String, Mutex>()

    fun of(key: String): Mutex = locks.computeIfAbsent(key) { Mutex() }

    /** Espera a que acabe lo que ya está en cola para esa clave (el candado es FIFO). */
    suspend fun awaitIdle(key: String) = of(key).withLock { }
}

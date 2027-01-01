package com.pasarlista.app.photos

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.coroutines.cancellation.CancellationException

interface RemotePhotos {
    /** clave del niño → id de la foto */
    suspend fun index(): Map<String, String>
    suspend fun download(id: String): ByteArray
    /** Sube (sustituyendo la anterior) y devuelve el id nuevo. */
    suspend fun upload(key: String, jpeg: ByteArray): String
}

/**
 * Fotos en el móvil (dir/<clave>.jpg) con un índice clave → id de Drive.
 * Una foto hecha sin conexión queda "pendiente" (id vacío) y se sube con syncPending().
 */
class PhotoStore(private val dir: File, private val remote: RemotePhotos) {
    private val mutex = Mutex()
    private val indexFile = File(dir, "indice.json")

    fun file(key: String): File? = File(dir, "$key.jpg").takeIf { it.exists() }

    suspend fun refresh(keys: Collection<String>, onPhoto: (String) -> Unit) {
        val remoteIndex = remote.index()
        for (key in keys) {
            val id = remoteIndex[key] ?: continue
            val local = mutex.withLock { readIndex()[key] }
            if (local == id || local == PENDING) continue
            val bytes = try {
                remote.download(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                continue
            }
            mutex.withLock { store(key, bytes, id) }
            onPhoto(key)
        }
    }

    suspend fun save(key: String, jpeg: ByteArray): Boolean {
        mutex.withLock { store(key, jpeg, PENDING) }
        return upload(key)
    }

    suspend fun syncPending() {
        val keys = mutex.withLock { readIndex().filterValues { it == PENDING }.keys.toList() }
        keys.forEach { upload(it) }
    }

    private suspend fun upload(key: String): Boolean {
        val bytes = withContext(Dispatchers.IO) { file(key)?.readBytes() } ?: return false
        val id = try {
            remote.upload(key, bytes)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return false
        }
        mutex.withLock {
            withContext(Dispatchers.IO) {
                val idx = readIndex()
                if (idx[key] == PENDING) { idx[key] = id; writeIndex(idx) }
            }
        }
        return true
    }

    private suspend fun store(key: String, bytes: ByteArray, id: String) = withContext(Dispatchers.IO) {
        dir.mkdirs()
        File(dir, "$key.jpg").writeBytes(bytes)
        writeIndex(readIndex().apply { put(key, id) })
    }

    private fun readIndex(): MutableMap<String, String> = try {
        Json.decodeFromString<Map<String, String>>(indexFile.readText()).toMutableMap()
    } catch (e: Exception) {
        mutableMapOf()
    }

    private fun writeIndex(map: Map<String, String>) {
        dir.mkdirs()
        indexFile.writeText(Json.encodeToString(map))
    }

    private companion object {
        const val PENDING = ""
    }
}

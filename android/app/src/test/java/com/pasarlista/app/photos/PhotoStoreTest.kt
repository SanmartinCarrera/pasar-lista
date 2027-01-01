package com.pasarlista.app.photos

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException

class PhotoStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    class FakeRemote : RemotePhotos {
        val files = mutableMapOf<String, Pair<String, ByteArray>>()   // clave → (id, bytes)
        var online = true
        var downloads = 0
        private var next = 1
        override suspend fun index() = check().let { files.mapValues { it.value.first } }
        override suspend fun download(id: String): ByteArray {
            check(); downloads++
            return files.values.first { it.first == id }.second
        }
        override suspend fun upload(key: String, jpeg: ByteArray): String {
            check(); val id = "id${next++}"; files[key] = id to jpeg; return id
        }
        private fun check() { if (!online) throw IOException("sin conexión") }
    }

    @Test fun descargaSoloLasQueCambian() = runTest {
        val remote = FakeRemote().apply { files["ANA_PEREZ"] = "a1" to byteArrayOf(1); files["LUIS_RUIZ"] = "l1" to byteArrayOf(2) }
        val store = PhotoStore(tmp.root, remote)
        val seen = mutableListOf<String>()
        store.refresh(listOf("ANA_PEREZ", "EVA_SANZ")) { seen += it }
        assertEquals(listOf("ANA_PEREZ"), seen)
        assertArrayEquals(byteArrayOf(1), store.file("ANA_PEREZ")!!.readBytes())
        store.refresh(listOf("ANA_PEREZ")) { seen += it }
        assertEquals(1, remote.downloads)
    }

    @Test fun guardarSubeYQuedaEnCache() = runTest {
        val remote = FakeRemote()
        val store = PhotoStore(tmp.root, remote)
        assertTrue(store.save("ANA_PEREZ", byteArrayOf(9)))
        assertEquals("id1", remote.files["ANA_PEREZ"]!!.first)
        store.refresh(listOf("ANA_PEREZ")) { error("no debería descargar") }
    }

    @Test fun sinConexionQuedaPendienteYSeSubeDespues() = runTest {
        val remote = FakeRemote().apply { online = false }
        val store = PhotoStore(tmp.root, remote)
        assertFalse(store.save("ANA_PEREZ", byteArrayOf(7)))
        assertTrue(store.file("ANA_PEREZ") != null)
        remote.online = true
        remote.files["ANA_PEREZ"] = "viejo" to byteArrayOf(0)
        store.refresh(listOf("ANA_PEREZ")) { error("no debe pisar una foto pendiente") }
        store.syncPending()
        assertArrayEquals(byteArrayOf(7), remote.files["ANA_PEREZ"]!!.second)
    }
}

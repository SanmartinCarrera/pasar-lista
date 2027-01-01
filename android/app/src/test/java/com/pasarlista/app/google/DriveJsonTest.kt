package com.pasarlista.app.google

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DriveJsonTest {
    @Test fun listaDeArchivos() {
        val (files, next) = DriveJson.files("""{"nextPageToken":"p2","files":[{"id":"1","name":"ANA_PEREZ.jpg"},{"id":"2","name":"x.png"}]}""")
        assertEquals(listOf(DriveFile("1", "ANA_PEREZ.jpg"), DriveFile("2", "x.png")), files)
        assertEquals("p2", next)
        assertNull(DriveJson.files("""{"files":[]}""").second)
    }

    @Test fun id() = assertEquals("abc", DriveJson.id("""{"id":"abc"}"""))

    @Test fun multipart() {
        val body = String(DriveJson.multipart("""{"name":"A.jpg"}""", "JPEG".toByteArray(), "BND"))
        assertEquals(
            "--BND\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n{\"name\":\"A.jpg\"}\r\n" +
                "--BND\r\nContent-Type: image/jpeg\r\n\r\nJPEG\r\n--BND--\r\n", body)
    }
}

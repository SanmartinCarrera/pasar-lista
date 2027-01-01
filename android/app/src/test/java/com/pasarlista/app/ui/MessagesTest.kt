package com.pasarlista.app.ui

import com.pasarlista.app.excel.MissingFileException
import com.pasarlista.app.excel.SaveFailedException
import com.pasarlista.app.excel.XlsxFormatException
import com.pasarlista.app.google.AuthException
import com.pasarlista.app.google.AuthRequiredException
import com.pasarlista.app.google.HttpException
import com.pasarlista.app.logic.AccessException
import com.pasarlista.app.logic.SheetChangedException
import com.pasarlista.app.logic.SheetFormatException
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class MessagesTest {
    private val offline = "Sin conexión con Google. Comprueba internet y vuelve a intentarlo."
    private val busy = "Google no responde ahora, prueba en un momento."

    @Test fun sinConexion() {
        assertEquals(offline, friendlyMessage(UnknownHostException("Unable to resolve host \"sheets.googleapis.com\"")))
        assertEquals(offline, friendlyMessage(SocketTimeoutException("timeout")))
        assertEquals(offline, friendlyMessage(IOException("Connection reset")))
    }

    @Test fun erroresDeGoogle() {
        assertEquals(busy, friendlyMessage(HttpException(500, "{\"error\":{}}")))
        assertEquals(busy, friendlyMessage(HttpException(503, "")))
        assertEquals(busy, friendlyMessage(HttpException(429, "quota")))
        assertEquals("Hay que volver a iniciar sesión con Google. Vuelve a intentarlo.", friendlyMessage(HttpException(401, "x")))
        assertEquals(GENERIC_ERROR, friendlyMessage(HttpException(400, "{\"error\":\"bad\"}")))
    }

    @Test fun nuestrosMensajesPasanTalCual() {
        listOf(
            SheetChangedException(), AccessException("Sin acceso"), MissingFileException(),
            SaveFailedException(IOException("x")), SheetFormatException("No hay pestaña JULIO"),
            XlsxFormatException("Excel dañado"), AuthException("Falta permiso"), AuthRequiredException(),
        ).forEach { assertEquals(it.message, friendlyMessage(it)) }
    }

    @Test fun loDemasEsGenerico() {
        assertEquals(GENERIC_ERROR, friendlyMessage(IllegalStateException("Expected BEGIN_OBJECT")))
        assertEquals(GENERIC_ERROR, friendlyMessage(RuntimeException()))
    }
}

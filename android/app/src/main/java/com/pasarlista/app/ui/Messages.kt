package com.pasarlista.app.ui

import com.pasarlista.app.excel.MissingFileException
import com.pasarlista.app.excel.SaveFailedException
import com.pasarlista.app.excel.XlsxFormatException
import com.pasarlista.app.google.AuthException
import com.pasarlista.app.google.HttpException
import com.pasarlista.app.logic.AccessException
import com.pasarlista.app.logic.NoActivityException
import com.pasarlista.app.logic.RosterException
import com.pasarlista.app.logic.SheetChangedException
import com.pasarlista.app.logic.SheetFormatException
import java.io.IOException

const val GENERIC_ERROR = "Algo ha fallado. Vuelve a intentarlo."

/** Texto para el usuario a partir de un error: nunca inglés ni detalles técnicos. */
fun friendlyMessage(e: Throwable): String = when (e) {
    // Nuestros errores ya traen el mensaje en español
    is SheetChangedException, is AccessException, is MissingFileException, is SaveFailedException,
    is NoActivityException, is RosterException, is SheetFormatException, is XlsxFormatException, is AuthException -> e.message ?: GENERIC_ERROR
    is HttpException -> when {
        e.code == 401 -> "Hay que volver a iniciar sesión con Google. Vuelve a intentarlo."
        e.code == 429 || e.code >= 500 -> "Google no responde ahora, prueba en un momento."
        else -> GENERIC_ERROR
    }
    is IOException -> "Sin conexión con Google. Comprueba internet y vuelve a intentarlo."
    else -> GENERIC_ERROR
}

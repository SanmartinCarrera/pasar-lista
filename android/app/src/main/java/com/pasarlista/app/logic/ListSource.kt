package com.pasarlista.app.logic

/**
 * De dónde salen las celdas: una hoja de Google o un Excel del móvil.
 * Filas y columnas en base 1, como en la hoja.
 */
interface ListSource {
    suspend fun title(): String
    suspend fun sheetNames(): List<String>
    suspend fun values(sheet: String): List<List<Any?>>
    suspend fun write(sheet: String, row: Int, col: Int, value: Boolean)
}

/** Sin permiso para leer o escribir la hoja (mensaje listo para mostrar). */
class AccessException(message: String) : Exception(message)

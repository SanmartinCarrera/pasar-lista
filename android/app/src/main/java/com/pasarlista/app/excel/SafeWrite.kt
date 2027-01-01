package com.pasarlista.app.excel

import com.pasarlista.app.logic.RowEdit
import com.pasarlista.app.logic.SheetDate
import java.io.File

/**
 * Sobrescribe un archivo sin que pueda quedar estropeado:
 * 1. guarda una copia del original en `backup` (si no se puede, no se toca el archivo);
 * 2. escribe `updated`;
 * 3. lo vuelve a leer y comprueba con `isSaved` que ha quedado bien;
 * 4. si falla la escritura o la comprobación, vuelve a escribir el original y lanza SaveFailedException
 *    (o MissingFileException si el archivo ya no está).
 * La copia se queda en `backup` (se sustituye en el siguiente guardado).
 */
fun safeOverwrite(
    original: ByteArray,
    updated: ByteArray,
    backup: File,
    write: (ByteArray) -> Unit,
    read: () -> ByteArray,
    isSaved: (ByteArray) -> Boolean,
) {
    try {
        backup.parentFile?.mkdirs()
        backup.writeBytes(original)
    } catch (e: Exception) {
        throw SaveFailedException(e)
    }
    try {
        write(updated)
        if (!isSaved(read())) throw SaveFailedException(null)
    } catch (e: Exception) {
        try {
            write(backup.readBytes())
        } catch (_: Exception) {
            // No se pudo restaurar: la copia sigue en `backup`.
        }
        throw if (e is SaveFailedException || e is MissingFileException) e else SaveFailedException(e)
    }
}

/** ¿El Excel `bytes` se puede abrir y contiene esas celdas? (una celda vacía y un texto vacío son lo mismo) */
fun rowsAre(bytes: ByteArray, edits: List<RowEdit>): Boolean = try {
    val book = Xlsx(bytes)
    edits.groupBy { it.sheet }.all { (sheet, rows) ->
        val values = book.values(sheet)
        rows.all { e ->
            e.values.withIndex().all { (i, v) ->
                val saved = values.getOrNull(e.row - 1)?.getOrNull(e.col - 1 + i) ?: ""
                when (v) {
                    null -> true
                    is String -> saved == xmlText(v)
                    is Number -> saved == v.toDouble()
                    is SheetDate -> saved == v.serial.toDouble() || saved == v.toString()
                    else -> saved == v
                }
            }
        }
    }
} catch (e: Exception) {
    false
}

/** ¿El Excel `bytes` se puede abrir y la casilla (fila/columna en base 1) vale `value`? */
fun cellIs(bytes: ByteArray, sheet: String, row: Int, col: Int, value: Boolean): Boolean = try {
    Xlsx(bytes).values(sheet).getOrNull(row - 1)?.getOrNull(col - 1) == value
} catch (e: Exception) {
    false
}

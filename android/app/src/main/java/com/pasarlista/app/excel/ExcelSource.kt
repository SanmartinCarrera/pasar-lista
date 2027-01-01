package com.pasarlista.app.excel

import android.content.ContentResolver
import android.net.Uri
import com.pasarlista.app.logic.KeyedLocks
import com.pasarlista.app.logic.RowEdit
import com.pasarlista.app.logic.EditableSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

class MissingFileException :
    Exception("No encuentro el Excel. ¿Lo has movido o borrado? Toca la tarjeta para volver a elegirlo.")

class SaveFailedException(cause: Throwable?) :
    Exception("No se pudo guardar el Excel. Comprueba que sigue en el móvil y vuelve a marcar.", cause)

/**
 * Un Excel del móvil (elegido con el selector de archivos). Cada marca se guarda al momento en el archivo,
 * con copia de seguridad y comprobación (ver safeOverwrite): el Excel nunca debe quedar estropeado.
 */
class ExcelSource(
    private val resolver: ContentResolver,
    private val uri: Uri,
    private val displayName: String,
    /** Carpeta para la copia de seguridad antes de cada guardado. */
    private val backupDir: File,
) : EditableSource {
    /** El mismo archivo puede estar abierto desde varias pantallas: un candado por archivo para toda la app. */
    private val lock = fileLocks.of(uri.toString())

    private suspend fun load(): Xlsx = withContext(Dispatchers.IO) {
        Xlsx(readBytes())
    }

    /** Lee el archivo entero. Cualquier fallo de acceso al URI (archivo borrado, permiso revocado, URI inválido) es "no encuentro el Excel". */
    private fun readBytes(): ByteArray {
        val bytes = try {
            resolver.openInputStream(uri)?.use { it.readBytes() }
        } catch (e: FileNotFoundException) {
            null
        } catch (e: SecurityException) {
            null
        } catch (e: IOException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        } catch (e: UnsupportedOperationException) {
            null
        }
        return bytes ?: throw MissingFileException()
    }

    override suspend fun title() = displayName.removeSuffix(".xlsx").removeSuffix(".XLSX")
    // Leer también con el candado: así nunca se lee un archivo a medio sobrescribir.
    override suspend fun sheetNames() = lock.withLock { load().sheetNames() }
    override suspend fun values(sheet: String) = lock.withLock { load().values(sheet) }

    override suspend fun write(sheet: String, row: Int, col: Int, value: Boolean) = lock.withLock {
        withContext(Dispatchers.IO) {
            // Se prepara el archivo entero en memoria; se sobrescribe con copia, comprobación y vuelta atrás.
            val original = readBytes()
            val updated = Xlsx(original).withBoolean(sheet, row, col, value)
            safeOverwrite(original, updated, backupFile(), ::overwrite, ::readBytes) { cellIs(it, sheet, row, col, value) }
        }
    }

    override suspend fun formulasOf(sheets: List<String>) = lock.withLock { load().let { x -> sheets.map(x::formulas) } }
    override suspend fun valuesOf(sheets: List<String>) = lock.withLock { load().let { x -> sheets.map(x::values) } }

    override suspend fun put(edits: List<RowEdit>) = lock.withLock {
        withContext(Dispatchers.IO) {
            val original = readBytes()
            safeOverwrite(original, Xlsx(original).withRows(edits), backupFile(), ::overwrite, ::readBytes) { rowsAre(it, edits) }
        }
    }

    /** El archivo entero, sin ninguna marca a medio guardar. */
    suspend fun bytes(): ByteArray = lock.withLock { withContext(Dispatchers.IO) { readBytes() } }

    /** true si el archivo existe y está vacío (recién creado por el selector de Android). */
    suspend fun isBlank(): Boolean = lock.withLock {
        withContext(Dispatchers.IO) { try { readBytes().isEmpty() } catch (e: MissingFileException) { false } }
    }

    /** Escribe un Excel nuevo y comprueba que se lee igual. Si se eligió un archivo que ya existía y algo falla, se recupera. */
    suspend fun create(bytes: ByteArray) = lock.withLock {
        withContext(Dispatchers.IO) {
            safeOverwrite(readBytes(), bytes, backupFile(), ::overwrite, ::readBytes) { it.contentEquals(bytes) }
        }
    }

    /** Copia del último estado bueno: filesDir/copias/<sha1 del URI>.xlsx */
    private fun backupFile(): File {
        val hash = MessageDigest.getInstance("SHA-1").digest(uri.toString().toByteArray())
            .joinToString("") { "%02x".format(it) }
        return File(backupDir, "$hash.xlsx")
    }

    /**
     * Sobrescribe el archivo entero. Si el proveedor no admite "wt" (o no devuelve stream),
     * se trunca explícitamente con el descriptor: así, si el zip nuevo es más corto,
     * no quedan bytes viejos al final.
     */
    private fun overwrite(out: ByteArray) {
        try {
            val stream = try {
                resolver.openOutputStream(uri, "wt")
            } catch (e: IllegalArgumentException) {
                null
            } catch (e: UnsupportedOperationException) {
                null
            }
            if (stream != null) {
                stream.use { it.write(out) }
            } else {
                writeTruncatedViaDescriptor(out)
            }
        } catch (e: FileNotFoundException) {
            throw MissingFileException()
        } catch (e: SecurityException) {
            throw MissingFileException()
        } catch (e: IOException) {
            throw SaveFailedException(e)
        } catch (e: IllegalArgumentException) {
            throw SaveFailedException(e)
        } catch (e: UnsupportedOperationException) {
            throw SaveFailedException(e)
        }
    }

    private fun writeTruncatedViaDescriptor(out: ByteArray) {
        resolver.openFileDescriptor(uri, "rw")?.use { pfd ->
            val stream = FileOutputStream(pfd.fileDescriptor)
            stream.channel.truncate(0)
            stream.write(out)
            stream.flush()
        } ?: throw MissingFileException()
    }

    private companion object {
        val fileLocks = KeyedLocks()
    }
}

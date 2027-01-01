package com.pasarlista.app.store

import com.pasarlista.app.logic.Draft
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/** La lista a medio crear, para no perder lo escrito si se sale de la app. */
class DraftStore(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true }

    fun load(): Draft? = try {
        if (file.exists()) json.decodeFromString<Draft>(file.readText()) else null
    } catch (e: Exception) {
        null
    }

    fun save(draft: Draft) {
        val tmp = File(file.path + ".tmp")
        tmp.writeText(json.encodeToString(draft))
        if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
    }

    fun clear() { file.delete() }
}

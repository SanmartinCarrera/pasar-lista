package com.pasarlista.app.store

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class SavedList(
    val id: String, val name: String, val type: Type, val ref: String,
    /** Año en que empieza el curso si la lista se creó con la app (y entonces se pueden editar los niños). */
    val course: Int? = null,
) {
    enum class Type { GOOGLE, EXCEL }
}

/** Las listas añadidas en la app (no los datos: solo dónde están). */
class MyLists(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true }

    @Synchronized
    fun all(): List<SavedList> = try {
        if (file.exists()) json.decodeFromString<List<SavedList>>(file.readText()) else emptyList()
    } catch (e: Exception) {
        emptyList()
    }

    @Synchronized
    fun add(item: SavedList): SavedList {
        val current = all()
        current.firstOrNull { it.ref == item.ref }?.let { return it }
        save(current + item)
        return item
    }

    @Synchronized
    fun remove(id: String) = save(all().filterNot { it.id == id })

    @Synchronized
    fun replaceRef(id: String, ref: String, course: Int? = null) =
        save(all().map { if (it.id == id) it.copy(ref = ref, course = course) else it })

    /** Una lista recién creada: si su archivo ya estaba en la app (se eligió uno existente), sustituye a la entrada vieja. */
    @Synchronized
    fun put(item: SavedList) = save(all().filterNot { it.ref == item.ref } + item)

    /** Escribe en un temporal y lo renombra: si se corta a mitad, el archivo anterior sigue bien. */
    private fun save(items: List<SavedList>) {
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(json.encodeToString(items))
        if (!tmp.renameTo(file)) {
            file.delete()
            check(tmp.renameTo(file)) { "No se pudo guardar la lista" }
        }
    }
}

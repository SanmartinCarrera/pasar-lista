package com.pasarlista.app.google

import com.pasarlista.app.logic.AccessException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

enum class Access(val role: String) { OWNER("owner"), EDIT("writer"), VIEW("reader") }

/** Alguien con acceso a la hoja. `anyone`: no es una persona, es «cualquiera con el enlace». */
data class Person(val id: String, val name: String, val email: String?, val access: Access, val anyone: Boolean = false)

data class SheetAccess(val people: List<Person>, val canShare: Boolean)

/** Primero el dueño, luego «cualquiera con el enlace» (que se vea), y el resto por nombre. */
fun List<Person>.sortedForDisplay() = sortedWith(
    compareBy({ if (it.access == Access.OWNER) 0 else if (it.anyone) 1 else 2 }, { it.name.lowercase() }))

private val EMAIL = Regex("[^\\s@,;]+@[^\\s@,;]+\\.[^\\s@,;.]{2,}")
fun isEmail(s: String) = EMAIL.matches(s.trim())

/** Nombre para el Excel que se envía, sin caracteres que no valen en un archivo. */
fun excelFileName(list: String): String =
    list.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim(' ', '.').take(80).ifEmpty { "lista" } + ".xlsx"

object SharingJson {
    private fun JsonObject.text(key: String) = this[key]?.jsonPrimitive?.content

    fun people(json: String): Pair<List<Person>, String?> {
        val root = Json.parseToJsonElement(json).jsonObject
        val people = (root["permissions"] as? JsonArray).orEmpty().map { it.jsonObject }
            .filter { it["deleted"]?.jsonPrimitive?.boolean != true }
            .map { p ->
                val email = p.text("emailAddress")
                val anyone = p.text("type") == "anyone"
                Person(
                    id = p.text("id")!!,
                    name = if (anyone) "Cualquiera con el enlace" else p.text("displayName")?.ifBlank { null } ?: email ?: p.text("domain") ?: "Alguien",
                    email = email,
                    access = when (p.text("role")) {
                        "owner" -> Access.OWNER
                        "writer", "organizer", "fileOrganizer" -> Access.EDIT
                        else -> Access.VIEW
                    },
                    anyone = anyone,
                )
            }
        return people to root.text("nextPageToken")
    }

    fun canShare(json: String): Boolean =
        Json.parseToJsonElement(json).jsonObject["capabilities"]?.jsonObject?.get("canShare")?.jsonPrimitive?.boolean == true

    fun invite(email: String, access: Access) = buildJsonObject {
        put("type", "user"); put("role", access.role); put("emailAddress", email)
    }.toString()

    fun role(access: Access) = buildJsonObject { put("role", access.role) }.toString()
}

/** Quién puede abrir una hoja. Solo personas concretas: nunca crea acceso «cualquiera con el enlace». */
class SheetSharing(private val http: GoogleHttp) {
    private fun url(id: String) = "https://www.googleapis.com/drive/v3/files/$id"

    suspend fun load(id: String): SheetAccess {
        val canShare = SharingJson.canShare(call("GET", "${url(id)}?fields=capabilities(canShare)&supportsAllDrives=true"))
        // Quien solo puede ver la hoja no puede consultar con quién está compartida
        if (!canShare) return SheetAccess(emptyList(), false)
        val all = mutableListOf<Person>()
        var page: String? = null
        do {
            val (people, next) = SharingJson.people(call("GET", "${url(id)}/permissions?pageSize=100&supportsAllDrives=true" +
                "&fields=nextPageToken,permissions(id,type,role,emailAddress,displayName,domain,deleted)" +
                (page?.let { "&pageToken=${urlEncode(it)}" } ?: "")))
            all += people
            page = next
        } while (page != null)
        return SheetAccess(all.sortedForDisplay(), true)
    }

    /** Google manda un correo de aviso (es obligatorio si la dirección no es una cuenta de Google). */
    suspend fun invite(id: String, email: String, access: Access) {
        try {
            call("POST", "${url(id)}/permissions?sendNotificationEmail=true&supportsAllDrives=true&fields=id", SharingJson.invite(email, access))
        } catch (e: HttpException) {
            throw if (e.code == 400) AccessException("Google no acepta ese correo. Revisa que esté bien escrito.") else e
        }
    }

    suspend fun change(id: String, person: Person, access: Access) {
        call("POST", "${url(id)}/permissions/${urlEncode(person.id)}?supportsAllDrives=true&fields=id", SharingJson.role(access),
            mapOf("X-HTTP-Method-Override" to "PATCH"))
    }

    suspend fun remove(id: String, person: Person) {
        call("DELETE", "${url(id)}/permissions/${urlEncode(person.id)}?supportsAllDrives=true")
    }

    private suspend fun call(method: String, url: String, body: String? = null, headers: Map<String, String> = emptyMap()): String = try {
        String(http.request(method, url, body?.toByteArray(), headers = headers))
    } catch (e: HttpException) {
        throw when (e.code) {
            403 -> AccessException("Google no te deja cambiar quién ve esta hoja. Pídeselo a su dueño.")
            404 -> AccessException("No tienes acceso a esta hoja, o esa persona ya no estaba en ella.")
            else -> e
        }
    }
}

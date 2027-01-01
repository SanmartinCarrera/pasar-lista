package com.pasarlista.app.google

import com.pasarlista.app.photos.RemotePhotos
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

data class DriveFile(val id: String, val name: String)

object DriveJson {
    fun files(json: String): Pair<List<DriveFile>, String?> {
        val root = Json.parseToJsonElement(json).jsonObject
        val files = (root["files"] as? JsonArray).orEmpty().map {
            val o = it.jsonObject
            DriveFile(o["id"]!!.jsonPrimitive.content, o["name"]!!.jsonPrimitive.content)
        }
        return files to root["nextPageToken"]?.jsonPrimitive?.content
    }

    fun email(json: String): String =
        Json.parseToJsonElement(json).jsonObject["user"]!!.jsonObject["emailAddress"]!!.jsonPrimitive.content

    fun id(json: String): String = Json.parseToJsonElement(json).jsonObject["id"]!!.jsonPrimitive.content

    fun multipart(meta: String, jpeg: ByteArray, boundary: String): ByteArray =
        ("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n" +
            "--$boundary\r\nContent-Type: image/jpeg\r\n\r\n").toByteArray() +
            jpeg + "\r\n--$boundary--\r\n".toByteArray()
}

/**
 * Carpeta "Pasar lista - fotos" en Drive. Si hay varias con ese nombre (la del dueño compartida
 * y otra), se usa la más antigua: la original. Si no hay ninguna visible, no hay fotos;
 * la carpeta se crea al subir la primera.
 * Si hay fotos repetidas de un niño, index() las pide por createdTime y gana la más reciente.
 */
class DrivePhotos(private val http: GoogleHttp) : RemotePhotos {
    private val api = "https://www.googleapis.com/drive/v3/files"
    private var folderId: String? = null

    /** Al cambiar de cuenta, la carpeta es otra. */
    fun forgetFolder() { folderId = null }

    /** La carpeta de fotos, o null si no hay ninguna visible (y `create` es false). */
    private suspend fun folder(create: Boolean): String? {
        folderId?.let { return it }
        val q = "name = '$FOLDER' and mimeType = 'application/vnd.google-apps.folder' and trashed = false"
        val found = DriveJson.files(get("$api?q=${urlEncode(q)}&orderBy=createdTime&pageSize=10&fields=files(id,name)")).first
        val id = found.firstOrNull()?.id ?: if (!create) return null else DriveJson.id(String(http.request("POST", "$api?fields=id",
            """{"name":"$FOLDER","mimeType":"application/vnd.google-apps.folder"}""".toByteArray())))
        folderId = id
        return id
    }

    override suspend fun index(): Map<String, String> {
        val q = "'${folder(create = false) ?: return emptyMap()}' in parents and trashed = false"
        val out = mutableMapOf<String, String>()
        var page: String? = null
        do {
            val url = "$api?q=${urlEncode(q)}&orderBy=createdTime&pageSize=1000&fields=nextPageToken,files(id,name)" +
                (page?.let { "&pageToken=${urlEncode(it)}" } ?: "")
            val (files, next) = DriveJson.files(get(url))
            files.filter { it.name.endsWith(".jpg") }.forEach { out[it.name.removeSuffix(".jpg")] = it.id }
            page = next
        } while (page != null)
        return out
    }

    override suspend fun download(id: String): ByteArray = http.request("GET", "$api/$id?alt=media")

    override suspend fun upload(key: String, jpeg: ByteArray): String {
        val parent = folder(create = true)!!
        val name = "$key.jpg"
        // Mandar las anteriores a la papelera (si no se puede, se sube igual: gana la más reciente)
        val q = "name = '$name' and '$parent' in parents and trashed = false"
        DriveJson.files(get("$api?q=${urlEncode(q)}&fields=files(id,name)")).first.forEach {
            try {
                http.request("POST", "$api/${it.id}", """{"trashed":true}""".toByteArray(),
                    headers = mapOf("X-HTTP-Method-Override" to "PATCH"))
            } catch (e: HttpException) { /* sin permiso para borrar la vieja: no pasa nada */ }
        }
        val boundary = "pasarlista-" + UUID.randomUUID()
        val body = DriveJson.multipart("""{"name":"$name","parents":["$parent"]}""", jpeg, boundary)
        return DriveJson.id(String(http.request("POST",
            "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id",
            body, "multipart/related; boundary=$boundary")))
    }

    private suspend fun get(url: String) = String(http.request("GET", url))

    companion object {
        const val FOLDER = "Pasar lista - fotos"
    }
}

package com.pasarlista.app.google

import com.pasarlista.app.logic.AccessException
import com.pasarlista.app.logic.EditableSource
import com.pasarlista.app.logic.RowEdit
import com.pasarlista.app.logic.columnLetters
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

object SheetsJson {
    private val ID = Regex("/spreadsheets/d/([a-zA-Z0-9_-]+)")

    fun spreadsheetId(url: String): String? = ID.find(url)?.groupValues?.get(1)

    /** Respuesta de values.get con UNFORMATTED_VALUE → tabla (String / Double / Boolean). */
    fun toTable(json: String): List<List<Any?>> = table(Json.parseToJsonElement(json))

    /** Lo mismo para values:batchGet (una tabla por rango, en el orden pedido). */
    fun toTables(json: String): List<List<List<Any?>>> =
        Json.parseToJsonElement(json).jsonObject["valueRanges"]!!.jsonArray.map(::table)

    private fun table(e: JsonElement): List<List<Any?>> =
        (e.jsonObject["values"] as? JsonArray).orEmpty().map { r -> r.jsonArray.map(::primitive) }

    fun meta(json: String): Pair<String, List<String>> {
        val root = Json.parseToJsonElement(json).jsonObject
        val title = root["properties"]!!.jsonObject["title"]!!.jsonPrimitive.content
        val sheets = (root["sheets"] as? JsonArray).orEmpty().map {
            it.jsonObject["properties"]!!.jsonObject["title"]!!.jsonPrimitive.content
        }
        return title to sheets
    }

    fun a1(sheet: String, row: Int, col: Int) = "'" + sheet.replace("'", "''") + "'!" + columnLetters(col) + row

    private fun primitive(e: JsonElement): Any? = when {
        e is JsonNull -> null
        e !is JsonPrimitive -> e.toString()
        e.isString -> e.content
        e.booleanOrNull != null -> e.booleanOrNull
        else -> e.doubleOrNull ?: e.content
    }
}

/** Una hoja de Google a la que el usuario tiene acceso con su cuenta. */
class SheetsSource(id: String, private val http: GoogleHttp) : EditableSource {
    private val base = "https://sheets.googleapis.com/v4/spreadsheets/$id"
    private var meta: Pair<String, List<String>>? = null

    private suspend fun meta(): Pair<String, List<String>> =
        meta ?: SheetsJson.meta(call("GET", "$base?fields=properties.title,sheets.properties.title")).also { meta = it }

    override suspend fun title() = meta().first
    override suspend fun sheetNames() = meta().second

    override suspend fun values(sheet: String): List<List<Any?>> {
        val range = urlEncode("'" + sheet.replace("'", "''") + "'")
        return SheetsJson.toTable(call("GET", "$base/values/$range?valueRenderOption=UNFORMATTED_VALUE"))
    }

    override suspend fun write(sheet: String, row: Int, col: Int, value: Boolean) {
        val range = urlEncode(SheetsJson.a1(sheet, row, col))
        call("PUT", "$base/values/$range?valueInputOption=RAW", """{"values":[[$value]]}""".toByteArray())
    }

    override suspend fun valuesOf(sheets: List<String>) = batch(sheets, "UNFORMATTED_VALUE")
    override suspend fun formulasOf(sheets: List<String>) = batch(sheets, "FORMULA")

    private suspend fun batch(sheets: List<String>, render: String): List<List<List<Any?>>> {
        val ranges = sheets.joinToString("") { "&ranges=" + urlEncode("'" + it.replace("'", "''") + "'") }
        return SheetsJson.toTables(call("GET", "$base/values:batchGet?valueRenderOption=$render$ranges"))
    }

    override suspend fun put(edits: List<RowEdit>) {
        val ids = SheetsWrite.sheetIds(call("GET", "$base?fields=sheets.properties(sheetId,title)"))
        call("POST", "$base:batchUpdate", SheetsWrite.rows(edits, ids).toByteArray())
    }

    private suspend fun call(method: String, url: String, body: ByteArray? = null): String = try {
        String(http.request(method, url, body))
    } catch (e: HttpException) {
        throw when (e.code) {
            403, 404 -> AccessException("No tienes acceso a esta hoja; pide que te la compartan (como editor).")
            else -> e
        }
    }
}

package com.pasarlista.app.google

import com.pasarlista.app.logic.AccessException
import com.pasarlista.app.logic.RosterException
import com.pasarlista.app.logic.RowEdit
import com.pasarlista.app.logic.SheetDate
import com.pasarlista.app.logic.SheetFormatException
import com.pasarlista.app.logic.Tab
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.ConnectException
import java.net.UnknownHostException

/** Cuerpos JSON de la API de Sheets para crear una hoja y escribir filas (texto literal y casillas). */
object SheetsWrite {
    private val NOTHING = JsonObject(emptyMap())

    private fun cell(v: Any?, bold: Boolean = false): JsonObject = if (v == null || v == "") NOTHING else buildJsonObject {
        put("userEnteredValue", buildJsonObject { 
            when (v) {
                is Boolean -> put("boolValue", v)
                is Number -> put("numberValue", v)
                is SheetDate -> put("numberValue", v.serial)
                else -> put("stringValue", v.toString())
            }
        })
        if (v is Boolean) put("dataValidation", buildJsonObject { put("condition", buildJsonObject { put("type", "BOOLEAN") }) })
        if (v is SheetDate) put("userEnteredFormat", buildJsonObject {
            put("numberFormat", buildJsonObject { put("type", "DATE"); put("pattern", "d/m/yyyy") })
        })
        if (bold) put("userEnteredFormat", buildJsonObject { put("textFormat", buildJsonObject { put("bold", true) }) })
    }

    private fun row(values: List<Any?>, bold: Boolean = false) =
        buildJsonObject { put("values", JsonArray(values.map { cell(it, bold) })) }

    fun create(title: String, tabs: List<Tab>): String = buildJsonObject {
        put("properties", buildJsonObject { put("title", title); put("locale", "es_ES") })
        put("sheets", JsonArray(tabs.map { t ->
            buildJsonObject {
                put("properties", buildJsonObject {
                    put("title", t.title)
                    put("gridProperties", buildJsonObject {
                        put("rowCount", t.rows.size + 200)   // hueco para añadir niños
                        put("columnCount", t.rows.maxOf { it.size })
                        put("frozenRowCount", 1)
                    })
                })
                put("data", JsonArray(listOf(buildJsonObject {
                    put("rowData", JsonArray(t.rows.mapIndexed { i, r -> row(r, bold = i == 0) }))
                })))
            }
        }))
    }.toString()

    /** Todas las filas en un solo batchUpdate: o se aplican todas o ninguna. */
    fun rows(edits: List<RowEdit>, sheetIds: Map<String, Int>): String = buildJsonObject {
        put("requests", JsonArray(edits.map { e ->
            val id = sheetIds[e.sheet] ?: throw SheetFormatException("No hay pestaña ${e.sheet}")
            buildJsonObject {
                put(if (e.append) "appendCells" else "updateCells", buildJsonObject {
                    if (e.append) put("sheetId", id) else put("start", buildJsonObject {
                        put("sheetId", id)
                        put("rowIndex", e.row - 1)
                        put("columnIndex", e.col - 1)
                    })
                    put("rows", JsonArray(listOf(row(e.values))))
                    put("fields", fields(e))
                })
            }
        }))
    }.toString()

    /** Solo lo que se escribe: así no se borran el desplegable del cinturón ni los formatos de la hoja. */
    private fun fields(e: RowEdit): String = listOfNotNull(
        "userEnteredValue",
        "dataValidation".takeIf { e.values.any { it is Boolean } },
        // En un número quita el formato de la celda: si era de fecha, un peso se vería como una fecha
        "userEnteredFormat.numberFormat".takeIf { e.values.any { it is Number || it is SheetDate } },
    ).joinToString(",")

    fun sheetIds(json: String): Map<String, Int> =
        Json.parseToJsonElement(json).jsonObject["sheets"]!!.jsonArray.associate {
            val p = it.jsonObject["properties"]!!.jsonObject
            // La API omite sheetId cuando vale 0
            p["title"]!!.jsonPrimitive.content to (p["sheetId"]?.jsonPrimitive?.int ?: 0)
        }

    fun createdId(json: String): String = Json.parseToJsonElement(json).jsonObject["spreadsheetId"]!!.jsonPrimitive.content
}

/** Crea la hoja en el Drive del usuario, de una sola vez. Devuelve su enlace. */
suspend fun createSpreadsheet(http: GoogleHttp, title: String, tabs: List<Tab>): String {
    val json = try {
        String(http.request("POST", "https://sheets.googleapis.com/v4/spreadsheets?fields=spreadsheetId",
            SheetsWrite.create(title, tabs).toByteArray()))
    } catch (e: HttpException) {
        throw if (e.code == 403) AccessException("Google no deja crear la hoja. Revisa que diste permiso a la app.") else e
    } catch (e: IOException) {
        // Sin conexión no se ha creado nada; si se cortó esperando la respuesta, no se sabe.
        throw if (e is UnknownHostException || e is ConnectException) e
        else RosterException("Se cortó la conexión y puede que la lista sí se haya creado. Mira en tu Drive antes de repetir.")
    }
    return "https://docs.google.com/spreadsheets/d/${SheetsWrite.createdId(json)}/edit"
}

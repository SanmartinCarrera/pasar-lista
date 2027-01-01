package com.pasarlista.app.google

import com.pasarlista.app.logic.RowEdit
import com.pasarlista.app.logic.SheetDate
import com.pasarlista.app.logic.Tab
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetsWriteTest {
    @Test fun crearHojaConCasillas() {
        val root = Json.parseToJsonElement(SheetsWrite.create("Mi \"lista\"",
            listOf(Tab("ENERO", listOf(listOf("NOMBRE", "L 4"), listOf("Ana", false)))))).jsonObject
        assertEquals("Mi \"lista\"", root["properties"]!!.jsonObject["title"]!!.jsonPrimitive.content)
        val sheet = root["sheets"]!!.jsonArray[0].jsonObject
        assertEquals("ENERO", sheet["properties"]!!.jsonObject["title"]!!.jsonPrimitive.content)
        val rows = sheet["data"]!!.jsonArray[0].jsonObject["rowData"]!!.jsonArray
        val cell = rows[1].jsonObject["values"]!!.jsonArray[1].jsonObject
        assertEquals(false, cell["userEnteredValue"]!!.jsonObject["boolValue"]!!.jsonPrimitive.boolean)
        assertEquals("BOOLEAN", cell["dataValidation"]!!.jsonObject["condition"]!!.jsonObject["type"]!!.jsonPrimitive.content)
    }

    @Test fun escribirFilas() {
        val root = Json.parseToJsonElement(SheetsWrite.rows(listOf(RowEdit("ENERO", 3, 2, listOf("=A1", null, false))),
            mapOf("ENERO" to 77))).jsonObject
        val u = root["requests"]!!.jsonArray[0].jsonObject["updateCells"]!!.jsonObject
        val start = u["start"]!!.jsonObject
        assertEquals(listOf(77, 2, 1), listOf("sheetId", "rowIndex", "columnIndex").map { start[it]!!.jsonPrimitive.int })
        val cells = u["rows"]!!.jsonArray[0].jsonObject["values"]!!.jsonArray
        // Un texto que empieza por "=" va como texto, nunca como fórmula
        assertEquals("=A1", cells[0].jsonObject["userEnteredValue"]!!.jsonObject["stringValue"]!!.jsonPrimitive.content)
        assertTrue(cells[1].jsonObject.isEmpty())
    }

    @Test fun filaNuevaVaDetrasDeLaUltima() {
        val req = Json.parseToJsonElement(SheetsWrite.rows(listOf(RowEdit("ENERO", 3, 1, listOf("Ana"), append = true)),
            mapOf("ENERO" to 77))).jsonObject["requests"]!!.jsonArray[0].jsonObject["appendCells"]!!.jsonObject
        assertEquals(77, req["sheetId"]!!.jsonPrimitive.int)
        assertEquals(setOf("sheetId", "rows", "fields"), req.keys)
    }

    @Test fun variasPestañasDeUnaVez() = assertEquals(listOf(listOf(listOf("A", true)), emptyList()),
        SheetsJson.toTables("""{"valueRanges":[{"range":"X","values":[["A",true]]},{"range":"Y"}]}"""))

    private fun fieldsOf(v: Any?) = Json.parseToJsonElement(SheetsWrite.rows(listOf(RowEdit("E", 1, 1, listOf(v))), mapOf("E" to 1)))
        .jsonObject["requests"]!!.jsonArray[0].jsonObject["updateCells"]!!.jsonObject["fields"]!!.jsonPrimitive.content

    @Test fun escribirUnDatoNoBorraElDesplegable() {
        assertEquals("userEnteredValue", fieldsOf("naranja"))
        assertEquals("userEnteredValue", fieldsOf(""))
        assertEquals("userEnteredValue,dataValidation", fieldsOf(true))
        assertEquals("userEnteredValue,userEnteredFormat.numberFormat", fieldsOf(32.5))
        assertEquals("userEnteredValue,userEnteredFormat.numberFormat", fieldsOf(SheetDate(43000)))
    }

    @Test fun idsDePestañas() = assertEquals(mapOf("ENERO" to 0, "CINTURONES" to 12),
        SheetsWrite.sheetIds("""{"sheets":[{"properties":{"title":"ENERO"}},{"properties":{"sheetId":12,"title":"CINTURONES"}}]}"""))
}

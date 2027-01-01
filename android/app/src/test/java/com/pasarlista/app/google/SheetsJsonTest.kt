package com.pasarlista.app.google

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SheetsJsonTest {
    @Test fun idDeLaUrl() {
        assertEquals("1-Ab9_abc", SheetsJson.spreadsheetId("https://docs.google.com/spreadsheets/d/1-Ab9_abc/edit#gid=0"))
        assertEquals("XYZ", SheetsJson.spreadsheetId("https://docs.google.com/spreadsheets/d/XYZ"))
        assertNull(SheetsJson.spreadsheetId("https://example.com/hoja"))
    }

    @Test fun tablaConTiposSinFormato() {
        val json = """{"range":"NOV!A1:D3","majorDimension":"ROWS","values":[["NOMBRE","L 3"],["ANA",true,5,""],[]]}"""
        assertEquals(listOf(listOf("NOMBRE", "L 3"), listOf("ANA", true, 5.0, ""), listOf()), SheetsJson.toTable(json))
        assertEquals(emptyList<List<Any?>>(), SheetsJson.toTable("""{"range":"NOV!A1"}"""))
    }

    @Test fun tituloYPestañas() {
        val json = """{"properties":{"title":"Grupo A 26-27"},"sheets":[{"properties":{"title":"OCTUBRE"}},{"properties":{"title":"lista"}}]}"""
        assertEquals("Grupo A 26-27" to listOf("OCTUBRE", "lista"), SheetsJson.meta(json))
    }

    @Test fun rangoA1ConComillas() {
        assertEquals("'NOVIEMBRE'!D4", SheetsJson.a1("NOVIEMBRE", 4, 4))
        assertEquals("'O''BRIEN'!AB10", SheetsJson.a1("O'BRIEN", 10, 28))
    }

    @Test fun codificarUrl() = assertEquals("'NOV%20X'!A1", urlEncode("'NOV X'!A1").replace("%27", "'").replace("%21", "!"))
}

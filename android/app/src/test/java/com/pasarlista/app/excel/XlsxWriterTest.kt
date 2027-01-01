package com.pasarlista.app.excel

import com.pasarlista.app.logic.Draft
import com.pasarlista.app.logic.NewStudent
import com.pasarlista.app.logic.RowEdit
import com.pasarlista.app.logic.SheetDate
import com.pasarlista.app.logic.buildTabs
import com.pasarlista.app.logic.detectLayout
import com.pasarlista.app.logic.readStudents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class XlsxWriterTest {
    private val tabs = buildTabs(Draft(name = "X", days = listOf('L'), course = 2026, months = listOf(12, 1),
        students = listOf(NewStudent("Ana & <Eva>", "Peña \"Uno\"", "blanco"))))
    private val book = newXlsx(tabs)

    @Test fun loEscritoSeLeeIgual() {
        val x = Xlsx(book)
        assertEquals(listOf("DICIEMBRE", "ENERO", "CINTURONES"), x.sheetNames())
        val v = x.values("DICIEMBRE")
        assertEquals(listOf("NOMBRE", "APELLIDOS", "HORARIO", "CINT.", "L 7"), v[0].take(5))
        assertEquals("Ana & <Eva>", v[1][0])
        assertEquals("Peña \"Uno\"", v[1][1])
        assertEquals(false, v[1][4])
    }

    @Test fun marcarFuncionaEnUnExcelNuevo() =
        assertEquals(true, Xlsx(Xlsx(book).withBoolean("ENERO", 2, 5, true)).values("ENERO")[1][4])

    @Test fun variasFilasEnVariasPestañas() {
        val edits = listOf("DICIEMBRE", "ENERO").map { RowEdit(it, 3, 1, listOf("Beto", "Prueba", null, "verde", false, false)) }
        val out = Xlsx(book).withRows(edits)
        for (tab in listOf("DICIEMBRE", "ENERO")) {
            val v = Xlsx(out).values(tab); val l = detectLayout(v)
            assertEquals(listOf("Ana & <eva>", "Beto"), readStudents(v, l, l.days[0]).map { it.first })
        }
        assertTrue(rowsAre(out, edits))
        assertFalse(rowsAre(book, edits))
    }

    @Test fun caracteresProhibidosEnXmlNoRompenElArchivo() {
        val t = buildTabs(Draft(name = "X", days = listOf('L'), course = 2026, months = listOf(12),
            students = listOf(NewStudent("An\u0001a", "Prueba"))))
        assertEquals("Ana", Xlsx(newXlsx(t)).values("DICIEMBRE")[1][0])
    }

    @Test fun sustituirUnaFormulaYPonerNumerosYFechas() {
        val main = """<row r="1"><c r="A1" t="inlineStr"><is><t>NOMBRE</t></is></c></row><row r="2"><c r="A2" s="1"><f>OCTUBRE!A2</f><v>1</v></c><c r="B2" s="1"/></row>"""
        val b = XlsxFixture.build(listOf("ENERO" to main), emptyList())
        assertEquals("=OCTUBRE!A2", Xlsx(b).formulas("ENERO")[1][0])
        val edits = listOf(RowEdit("ENERO", 2, 1, listOf("verde"), replaceFormula = true), RowEdit("ENERO", 2, 2, listOf(SheetDate(43000))),
            RowEdit("ENERO", 2, 3, listOf(32.5)), RowEdit("ENERO", 2, 4, listOf(SheetDate(43000))))
        val out = Xlsx(b).withRows(edits)
        assertEquals(listOf("verde", 43000.0, 32.5, "22/9/2017"), Xlsx(out).values("ENERO")[1])
        assertEquals("verde", Xlsx(out).formulas("ENERO")[1][0])
        assertTrue(rowsAre(out, edits))
        org.junit.Assert.assertThrows(XlsxFormatException::class.java) { Xlsx(b).withRows(listOf(RowEdit("ENERO", 2, 1, listOf("x")))) }
    }
}

package com.pasarlista.app.excel

import com.pasarlista.app.excel.XlsxFixture.t
import com.pasarlista.app.logic.detectLayout
import com.pasarlista.app.logic.readStudents
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class XlsxTest {
    // shared: 0 NOMBRE, 1 HORARIO, 2 X 4, 3 ANA, 4 L-X, 5 LUIS, 6 RICO (texto enriquecido con fonética)
    private val shared = listOf(t("NOMBRE"), t("HORARIO"), t("X 4"), t("ANA"), t("L-X"), t("LUIS"),
        "<r><t>RI</t></r><r><t>CO</t></r><rPh sb=\"0\" eb=\"1\"><t>x</t></rPh>")
    private val octubre = """
        <row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c><c r="C1" t="inlineStr"><is><t>L 2</t></is></c><c r="D1" t="s"><v>2</v></c></row>
        <row r="2"><c r="A2" t="s"><v>3</v></c><c r="B2" t="s"><v>4</v></c><c r="C2" s="1" t="b"><v>1</v></c></row>
        <row r="4"><c r="A4" t="s"><v>5</v></c><c r="C4" s="1" t="b"><v>0</v></c><c r="E4"><v>7</v></c></row>
        <row r="5"><c r="A5" t="s"><v>6</v></c><c r="C5"><f>1+1</f><v>2</v></c></row>
    """.trimIndent()
    private val book = XlsxFixture.build(listOf("OCTUBRE" to octubre, "CINTURONES" to ""), shared)

    private fun entry(bytes: ByteArray, name: String): ByteArray {
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            while (true) { val e = z.nextEntry ?: break; if (e.name == name) return z.readBytes() }
        }
        error("no está $name")
    }

    @Test fun nombresDePestañas() = assertEquals(listOf("OCTUBRE", "CINTURONES"), Xlsx(book).sheetNames())

    @Test fun valores() {
        val v = Xlsx(book).values("OCTUBRE")
        assertEquals(listOf("NOMBRE", "HORARIO", "L 2", "X 4"), v[0])
        assertEquals(listOf("ANA", "L-X", true), v[1])
        assertEquals(emptyList<Any?>(), v[2])
        assertEquals(listOf("LUIS", null, false, null, 7.0), v[3])
        assertEquals("RICO", v[4][0])
        assertEquals(emptyList<List<Any?>>(), Xlsx(book).values("CINTURONES"))
    }

    @Test fun marcarCasillaExistenteConservaEstilos() {
        val out = Xlsx(book).withBoolean("OCTUBRE", 4, 3, true)
        val v = Xlsx(out).values("OCTUBRE")
        assertEquals(listOf("LUIS", null, true, null, 7.0), v[3])
        assertArrayEquals(entry(book, "xl/styles.xml"), entry(out, "xl/styles.xml"))
        assertArrayEquals(entry(book, "xl/sharedStrings.xml"), entry(out, "xl/sharedStrings.xml"))
        val sheet = String(entry(out, "xl/worksheets/sheet1.xml"))
        val cell = Regex("<c [^>]*r=\"C4\"[^>]*>").find(sheet)!!.value
        assertTrue(cell, cell.contains("s=\"1\"") && cell.contains("t=\"b\""))
    }

    @Test fun marcarCeldaQueNoExisteLaInsertaEnOrden() {
        val out = Xlsx(book).withBoolean("OCTUBRE", 4, 4, true)
        assertEquals(listOf("LUIS", null, false, true, 7.0), Xlsx(out).values("OCTUBRE")[3])
    }

    @Test fun marcarEnFilaQueNoExiste() {
        val out = Xlsx(book).withBoolean("OCTUBRE", 3, 3, true)
        val v = Xlsx(out).values("OCTUBRE")
        assertEquals(listOf(null, null, true), v[2])
        assertEquals("LUIS", v[3][0])
    }

    @Test fun desmarcar() {
        val out = Xlsx(book).withBoolean("OCTUBRE", 2, 3, false)
        assertEquals(false, Xlsx(out).values("OCTUBRE")[1][2])
    }

    @Test fun noTocaCeldasConFormula() {
        assertThrows(XlsxFormatException::class.java) { Xlsx(book).withBoolean("OCTUBRE", 5, 3, true) }
    }

    @Test fun archivoQueNoEsExcel() {
        assertThrows(XlsxFormatException::class.java) { Xlsx("hola".toByteArray()) }
    }

    @Test fun pestañaInexistente() {
        assertThrows(XlsxFormatException::class.java) { Xlsx(book).values("MAYO") }
    }

    @Test fun integracionConLaLogica() {
        val v = Xlsx(book).values("OCTUBRE")
        val l = detectLayout(v)
        val alumnos = readStudents(v, l, l.days[0])
        assertEquals(listOf("Ana", "Luis", "Rico"), alumnos.map { it.first })
        assertEquals(listOf(true, false, false), alumnos.map { it.present })
    }
}

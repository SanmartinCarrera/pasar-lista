package com.pasarlista.app.logic

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Hojas con el mismo aspecto que las del club (columnas que cambian de sitio, fórmulas), con datos inventados. */
class RecordsTest {
    private class Src(val raw: LinkedHashMap<String, MutableList<MutableList<Any?>>>) : EditableSource {
        val edits = mutableListOf<RowEdit>()
        override suspend fun title() = "Club"
        override suspend fun sheetNames() = raw.keys.toList()
        private fun eval(v: Any?): Any? = if (v is String && v.startsWith("=LINK ")) {
            val (tab, r, c) = v.removePrefix("=LINK ").substringBefore(' ').split("!", ",")
            eval(raw.getValue(tab)[r.toInt()][c.toInt()])
        } else if (v is String && v.startsWith("=")) "CALC" else v
        override suspend fun values(sheet: String): List<List<Any?>> = raw.getValue(sheet).map { it.map(::eval) }
        override suspend fun formulasOf(sheets: List<String>): List<List<List<Any?>>> = sheets.map { s -> raw.getValue(s).map { it.toList() } }
        override suspend fun write(sheet: String, row: Int, col: Int, value: Boolean) {}
        override suspend fun put(edits: List<RowEdit>) {
            this.edits += edits
            edits.forEach { e -> e.values.forEachIndexed { i, v ->
                val r = raw.getValue(e.sheet)[e.row - 1]
                while (r.size < e.col + i) r.add(null)
                r[e.col - 1 + i] = if (v is SheetDate) v.serial.toDouble() else v
            } }
        }
    }

    private fun rows(vararg r: List<Any?>) = r.map { it.toMutableList() }.toMutableList()
    private val nac = SheetDate.of(LocalDate.of(2018, 3, 12)).serial.toDouble()

    private val src = Src(linkedMapOf(
        "NOVIEMBRE" to rows(
            listOf("NOMBRE", "APELLIDOS", "TELÉFONO", "F. NAC", "PESO", "L 2", "CINT.", "CINTURÓN", "FECHA", "CATEGORIA", "HORARIO"),
            listOf("ANA", "PRUEBA UNO", 600000001.0, nac, 30.0, true, "blanco", "=SPARK", "", "=YEAR(D2)", "L-X"),
            listOf("BETO", "PRUEBA DOS", "600 000 002", "", "", false, "", "=SPARK", "", "=YEAR(D3)", "")),
        // Otro orden de columnas, y cinturón y fecha copiados del mes anterior
        "DICIEMBRE" to rows(
            listOf("PESO", "NOMBRE", "APELLIDOS", "TELÉFONO", "F. NAC", "HORARIO", "L 7", "CINT.", "FECHA", "CATEGORIA"),
            listOf("", "ANA", "PRUEBA UNO", 600000001.0, nac, "L-X", false, "=LINK NOVIEMBRE!1,6 ", "=LINK NOVIEMBRE!1,8 ", "=YEAR(E2)"),
            listOf("", "BETO", "PRUEBA DOS", "600 000 002", "", "", false, "=LINK NOVIEMBRE!2,6 ", "=LINK NOVIEMBRE!2,8 ", "=YEAR(E3)")),
        "ENERO" to rows(
            listOf("NOMBRE", "APELLIDOS", "TELÉFONO", "PESO", "HORARIO", "CINT.", "FECHA"),
            listOf("BETO", "PRUEBA DOS", "600 000 002", "", "", "=LINK DICIEMBRE!2,7 ", "=LINK DICIEMBRE!2,8 "),
            listOf("ANA", "PRUEBA UNO", 600000001.0, "", "SOLO X", "=LINK DICIEMBRE!1,7 ", "=LINK DICIEMBRE!1,8 ")),
        "CINTURONES" to rows(listOf("CLAVE", "CINTURÓN", "FONDO", "TEXTO"), listOf("blanco", "blanco", "#fff", "#fff"),
            listOf("blancoamarillo", "blanco amarillo", "#fff", "#ff0")),
    ))
    private fun service(date: LocalDate = LocalDate.of(2026, 12, 9)) = RecordService(src, null) { date }
    private fun ana(b: RecordBook) = b.records.first { it.first == "Ana" }
    private fun ChildRecord.field(label: String) = fields.first { it.label == label }

    @Test fun fichaConLosDatosDeLaHoja() = runBlocking {
        val b = service().load()
        assertEquals("DICIEMBRE", b.month)
        assertFalse(b.readOnly)
        assertEquals(listOf("blanco", "blanco amarillo"), b.beltNames)
        val a = ana(b)
        assertEquals("600000001", a.field("Teléfono").value)
        assertEquals("12/3/2018", a.field("Fecha de nacimiento").value)
        assertEquals("blanco", a.field("Cinturón").value)
        assertTrue(a.field("Cinturón").editable)
        // Este mes no hay peso: se enseña el último, diciendo de cuándo es
        assertEquals("30", a.field("Peso").value)
        assertEquals("noviembre", a.field("Peso").from)
        assertFalse(a.field("Categoría").editable)
        assertNull(a.fields.find { it.label.startsWith("L 7") })
    }

    @Test fun cinturonSoloEsteMesYConFecha() = runBlocking {
        val s = service(); val b = s.load(); val a = ana(b)
        s.save(a, mapOf(a.field("Cinturón").id to "blanco amarillo", a.field("Fecha del cinturón").id to "9/12/2026"))
        assertEquals(listOf("DICIEMBRE", "DICIEMBRE"), src.edits.map { it.sheet })
        assertTrue(src.edits.all { it.row == 2 && it.replaceFormula })
        assertEquals("blanco", src.raw.getValue("NOVIEMBRE")[1][6])
        // Las fórmulas lo llevan solo a enero
        assertEquals("blanco amarillo", src.values("ENERO")[2][5])
        assertEquals("9/12/2026", ana(s.load()).field("Fecha del cinturón").value)
    }

    @Test fun pesoEsteMesYLosSiguientes() = runBlocking {
        val s = service(); val a = ana(s.load())
        s.save(a, mapOf(a.field("Peso").id to "32,5"))
        assertEquals(30.0, src.raw.getValue("NOVIEMBRE")[1][4])
        assertEquals(32.5, src.raw.getValue("DICIEMBRE")[1][0])
        assertEquals(32.5, src.raw.getValue("ENERO")[2][3])
        val p = ana(s.load())
        assertEquals("32,5", p.field("Peso").value)
        assertEquals(listOf("noviembre" to "30", "diciembre" to "32,5"), p.weights)
    }

    @Test fun loDistintoEnOtroMesSeRespeta() = runBlocking {
        val s = service(); val a = ana(s.load())
        s.save(a, mapOf(a.field("Horario").id to "L", a.field("Teléfono").id to "611 111 111"))
        assertEquals("L", src.raw.getValue("DICIEMBRE")[1][5])
        assertEquals("SOLO X", src.raw.getValue("ENERO")[2][4])
        assertEquals("611 111 111", src.raw.getValue("ENERO")[2][2])
        assertEquals(600000001.0, src.raw.getValue("NOVIEMBRE")[1][2])
    }

    @Test fun cambiarElNombre() = runBlocking {
        val s = service(); val a = ana(s.load())
        assertThrows(RosterException::class.java) { runBlocking { s.save(a, mapOf(a.field("Nombre").id to "beto", a.field("Apellidos").id to "prueba dos")) } }
        assertThrows(RosterException::class.java) { runBlocking { s.save(a, mapOf(a.field("Nombre").id to " ")) } }
        assertEquals(nameKey("Anabel Prueba Uno"), s.save(a, mapOf(a.field("Nombre").id to "Anabel")))
        assertEquals("Anabel", src.raw.getValue("ENERO")[2][0])
        assertEquals("ANA", src.raw.getValue("NOVIEMBRE")[1][0])
    }

    @Test fun noGuardaSiAlguienLoHaCambiadoMientras() = runBlocking {
        val s = service(); val a = ana(s.load())
        src.raw.getValue("DICIEMBRE")[1][3] = "699 999 999"
        assertThrows(RosterException::class.java) { runBlocking { s.save(a, mapOf(a.field("Teléfono").id to "1")) } }
        assertTrue(src.edits.isEmpty())
    }

    @Test fun valoresIncorrectos() = runBlocking {
        val s = service(); val a = ana(s.load())
        for ((label, bad) in listOf("Peso" to "mucho", "Peso" to "900", "Fecha de nacimiento" to "31/2/2018", "Cinturón" to "rosa"))
            assertThrows("$label $bad", RosterException::class.java) { runBlocking { s.save(a, mapOf(a.field(label).id to bad)) } }
        assertThrows(RosterException::class.java) { runBlocking { s.save(a, mapOf(a.field("Categoría").id to "X")) } }
        assertTrue(src.edits.isEmpty())
    }

    @Test fun vaciarUnDato() = runBlocking {
        val s = service(); val a = ana(s.load())
        s.save(a, mapOf(a.field("Teléfono").id to ""))
        assertEquals("", src.raw.getValue("ENERO")[2][2])
    }

    @Test fun enVeranoSoloSeVe() = runBlocking {
        val s = service(LocalDate.of(2027, 7, 15)); val b = s.load()
        assertEquals("ENERO", b.month)
        assertTrue(b.readOnly)
        val a = ana(b)
        assertThrows(RosterException::class.java) { runBlocking { s.save(a, mapOf(a.field("Teléfono").id to "1")) } }
        Unit
    }

    @Test fun nombreYHorarioEnUnaSolaColumna() = runBlocking {
        val one = Src(linkedMapOf("DICIEMBRE" to rows(listOf("NOMBRE", "PESO", "J 3"), listOf("PRUEBA UNO, ANA  SOLO JUEVES", 30.0, false), listOf("", 30.0, 1.0))))
        val s = RecordService(one, null) { LocalDate.of(2026, 12, 9) }
        val b = s.load()
        assertEquals(listOf("Ana"), b.records.map { it.first })
        assertEquals("PRUEBA UNO, ANA  SOLO JUEVES", b.records[0].field("Nombre").value)
    }

    @Test fun listaNuevaTraeLasColumnas() {
        val t = buildTabs(Draft(name = "X", days = listOf('L'), course = 2026, months = listOf(12), students = listOf(NewStudent("Ana", "Prueba"))))
        assertTrue(t[0].rows[0].containsAll(listOf("TELÉFONO", "F. NAC", "PESO", "FECHA")))
    }

    @Test fun formulasQueSoloCopianOtroMes() {
        assertTrue(isMonthLink("""=IF(OCTUBRE!Q2="","",OCTUBRE!Q2)"""))
        assertTrue(isMonthLink("='ENERO'!P2"))
        assertFalse(isMonthLink("=IF(T2=\"\",\"\",VLOOKUP(T2,CINTURONES!\$A\$2:\$E\$13,5,FALSE))"))
        assertFalse(isMonthLink("=YEAR(B30)"))
    }

    @Test fun telefonosParaLlamar() {
        assertEquals(listOf("600000001"), phoneNumbers("600 00 00 01"))
        assertEquals(listOf("600000001", "611111111"), phoneNumbers("600000001    611 111 111"))
        assertEquals(listOf("600000001", "981000000"), phoneNumbers("+34 600000001 (madre) / 981-00-00-00"))
        assertEquals(listOf("+351912345678"), phoneNumbers("+351 912 345 678"))
        assertEquals(emptyList<String>(), phoneNumbers("no tiene"))
    }
}

package com.pasarlista.app.logic

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class FakeEditable(val tabs: LinkedHashMap<String, MutableList<MutableList<Any?>>>) : EditableSource {
    var puts = 0
    override suspend fun formulasOf(sheets: List<String>) = valuesOf(sheets)
    override suspend fun title() = "Prueba"
    override suspend fun sheetNames() = tabs.keys.toList()
    override suspend fun values(sheet: String): List<List<Any?>> = tabs.getValue(sheet).map { it.toList() }
    override suspend fun write(sheet: String, row: Int, col: Int, value: Boolean) { tabs.getValue(sheet)[row - 1][col - 1] = value }
    override suspend fun put(edits: List<RowEdit>) {
        puts++
        edits.forEach { e ->
            val rows = tabs.getValue(e.sheet)
            while (rows.size < e.row) rows.add(mutableListOf())
            val r = rows[e.row - 1]
            e.values.forEachIndexed { i, v ->
                while (r.size < e.col + i) r.add(null)
                r[e.col - 1 + i] = v
            }
        }
    }
}

class RosterTest {
    private val src = FakeEditable(LinkedHashMap(buildTabs(Draft(
        name = "Infantil", days = listOf('L', 'X'), course = 2026, months = listOf(11, 12, 1),
        students = listOf(NewStudent("Ana", "Prueba Uno", "blanco", listOf('X')), NewStudent("Beto", "Prueba Dos")),
    )).associate { t -> t.title to t.rows.map { it.toMutableList() }.toMutableList() }))

    private fun service(date: LocalDate = LocalDate.of(2026, 12, 9)) = RosterService(src, 2026) { date }
    private fun names(tab: String) = runBlocking {
        val v = src.values(tab); val l = detectLayout(v); readStudents(v, l, l.days[0]).map { it.first }
    }

    @Test fun leeLosNiños() = runBlocking {
        val r = service().load()
        assertEquals(listOf("Ana", "Beto"), r.students.map { it.first })
        assertEquals(listOf('L', 'X'), r.days)
        assertTrue(r.students.all { it.active })
    }

    @Test fun añadirSoloEnElMesActualYLosSiguientes() = runBlocking {
        service().add(NewStudent("Eva", "Prueba Tres", "naranja", listOf('L')))
        assertEquals(listOf("Ana", "Beto"), names("NOVIEMBRE"))
        assertEquals(listOf("Ana", "Beto", "Eva"), names("DICIEMBRE"))
        assertEquals(listOf("Ana", "Beto", "Eva"), names("ENERO"))
        assertEquals(1, src.puts)   // todos los meses en un solo guardado
        val v = src.values("ENERO"); val l = detectLayout(v)
        val eva = readStudents(v, l, l.days[1]).last()
        assertEquals("naranja", eva.beltName)
        assertEquals(false, eva.scheduled)
        assertEquals(false, eva.present)
    }

    @Test fun noDuplica() {
        assertThrows(RosterException::class.java) { runBlocking { service().add(NewStudent("ana", "PRUEBA UNO")) } }
        assertEquals(0, src.puts)
    }

    @Test fun bajaYAltaSinPerderAsistenciaNiHorario() = runBlocking {
        val ana = service().load().students[0]
        src.write("DICIEMBRE", 2, 5, true)
        service().setActive(ana.key, false)
        assertEquals(listOf("Ana", "Beto"), names("NOVIEMBRE"))
        assertEquals(listOf("Beto"), names("DICIEMBRE"))
        assertEquals(listOf("Beto"), names("ENERO"))
        assertEquals(true, src.values("DICIEMBRE")[1][4])
        assertEquals(false, service().load().students[0].active)

        service().setActive(ana.key, true)
        assertEquals(listOf("Ana", "Beto"), names("DICIEMBRE"))
        assertEquals(listOf('X'), service().load().students[0].days)
    }

    @Test fun cursoSinEmpezarTocaTodosLosMeses() = runBlocking {
        service(LocalDate.of(2026, 7, 1)).add(NewStudent("Eva", "Prueba Tres"))
        assertEquals(3, listOf("NOVIEMBRE", "DICIEMBRE", "ENERO").count { "Eva" in names(it) })
    }

    @Test fun cursoTerminado() {
        val e = assertThrows(RosterException::class.java) { runBlocking { service(LocalDate.of(2027, 2, 1)).load() } }
        assertTrue(e.message!!.contains("terminado"))
    }

    @Test fun bajaEscritaAManoEnElClubNoSeOculta() {
        for (text in listOf("BAJA", "BAJA EN ENERO", "baja")) {
            val v = listOf(listOf<Any?>("NOMBRE", "HORARIO", "L 7"), listOf<Any?>("ANA", text, false))
            val l = detectLayout(v)
            assertEquals(1, readStudents(v, l, l.days[0]).size)
        }
    }

    @Test fun elHorarioEscritoAManoVuelveIgual() = runBlocking {
        src.tabs.getValue("ENERO")[2][2] = "L-X 13:40"
        val beto = service().load().students[1]
        service().setActive(beto.key, false)
        assertEquals("BAJA (TODOS)", src.values("DICIEMBRE")[2][2])
        service().setActive(beto.key, true)
        assertEquals("L-X 13:40", src.values("ENERO")[2][2])
        assertEquals("", src.values("DICIEMBRE")[2][2])
    }

    @Test fun alPasarListaNuncaSeUsaElMesDeOtroCurso() = runBlocking {
        fun at(y: Int, m: Int, d: Int) = runBlocking { AttendanceService(src, 2026) { LocalDate.of(y, m, d) }.overview() }
        assertEquals("L 7", at(2026, 12, 7).today!!.label)
        assertEquals("L 4", at(2027, 1, 4).today!!.label)
        assertTrue(at(2027, 12, 7).error!!.message!!.contains("terminado"))
        assertTrue(at(2026, 1, 5).error!!.message!!.contains("no ha empezado"))
        assertTrue(at(2027, 5, 3).error is NoActivityException)   // mes sin actividad
        // Las hojas del club (sin curso) siguen igual
        assertEquals("L 7", AttendanceService(src) { LocalDate.of(2027, 12, 7) }.overview().today!!.label)
    }
}

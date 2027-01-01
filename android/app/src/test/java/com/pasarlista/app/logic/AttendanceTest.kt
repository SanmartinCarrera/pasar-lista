package com.pasarlista.app.logic

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.LocalDate

class AttendanceTest {
    private val nov = listOf<List<Any?>>(
        listOf("NOMBRE", "APELLIDOS", "HORARIO", "L 3", "X 5", "CINT."),
        listOf("ANA", "PEREZ", "L-X", false, false, "blanco"),
        listOf("LUIS", "GIL", "SOLO X", false, true, ""),
    )
    private val belts = listOf<List<Any?>>(listOf("CINTURON", "FONDO"), listOf("BLANCO", "#fff"))

    private fun source() = FakeSource.of("lista" to listOf(), "NOVIEMBRE" to nov, "CINTURONES" to belts)
    private fun service(src: ListSource, day: Int = 3) = AttendanceService(src) { LocalDate.of(2026, 11, day) }

    @Test fun overviewConClaseHoy() = runTest {
        val o = service(source()).overview()
        assertEquals("NOVIEMBRE", o.month)
        assertEquals("L 3", o.today?.label)
        assertNull(o.error)
    }

    @Test fun overviewSinClaseHoy() = runTest {
        val o = service(source(), day = 4).overview()
        assertNull(o.today)
        assertNull(o.error)
    }

    @Test fun overviewSinPestañaDelMesNoLanza() = runTest {
        val o = AttendanceService(source()) { LocalDate.of(2026, 7, 1) }.overview()
        assertEquals("No hay pestaña JULIO", o.error?.message)
    }

    @Test fun sesionDeHoyConCinturones() = runTest {
        val s = service(source()).session()
        assertEquals("NOVIEMBRE", s.sheet)
        assertEquals(4, s.day!!.col)
        assertEquals(listOf("Ana" to true, "Luis" to false), s.students.map { it.first to it.scheduled })
        assertEquals(Belt("#fff", "#fff"), s.belts["BLANCO"])
    }

    @Test fun sesionDeOtroDia() = runTest {
        val s = service(source()).session(col = 5)
        assertEquals("X 5", s.day!!.label)
        assertEquals(listOf(false, true), s.students.map { it.present })
    }

    @Test fun sesionSinClaseDevuelveDias() = runTest {
        val s = service(source(), day = 4).session()
        assertNull(s.day)
        assertEquals(listOf("L 3", "X 5"), s.days.map { it.label })
    }

    @Test fun marcarEscribeTrasComprobar() = runTest {
        val src = source()
        val svc = service(src)
        val ana = svc.session().students[0]
        svc.setAttendance("NOVIEMBRE", ana.row, 4, true, ana.key, "L 3")
        assertEquals(listOf("NOVIEMBRE!2,4=true"), src.writes)
        assertEquals(true, svc.session().students[0].present)
    }

    @Test fun marcarFallaSiLaFilaCambio() = runTest {
        val src = source()
        val svc = service(src)
        val luis = svc.session().students[1]
        assertThrows(SheetChangedException::class.java) {
            kotlinx.coroutines.runBlocking { svc.setAttendance("NOVIEMBRE", 2, 4, true, luis.key, "L 3") }
        }
        assertThrows(SheetChangedException::class.java) {
            kotlinx.coroutines.runBlocking { svc.setAttendance("NOVIEMBRE", luis.row, 4, true, luis.key, "X 5") }
        }
        assertEquals(emptyList<String>(), src.writes)
    }

    @Test fun validarDevuelveTitulo() = runTest {
        assertEquals("Prueba", service(source()).validate())
        // En julio usa la primera pestaña de mes que haya
        assertEquals("Prueba", AttendanceService(source()) { LocalDate.of(2026, 7, 1) }.validate())
    }

    @Test fun validarSinMeses() = runTest {
        val e = assertThrows(SheetFormatException::class.java) {
            kotlinx.coroutines.runBlocking { service(FakeSource.of("Hoja1" to listOf())).validate() }
        }
        assertNotNull(e.message)
    }

    @Test fun validarSinNombre() = runTest {
        assertThrows(SheetFormatException::class.java) {
            kotlinx.coroutines.runBlocking { service(FakeSource.of("NOVIEMBRE" to listOf(listOf("X")))).validate() }
        }
    }
}

package com.pasarlista.app.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class NewListTest {
    private val draft = Draft(
        name = "Infantil", days = listOf('L', 'X'), course = 2026, months = listOf(9, 1),
        students = listOf(NewStudent("Ana", "Prueba Uno", "blanco", listOf('X')), NewStudent("Beto", "Prueba Dos")),
    )

    @Test fun fechasDelMesEnOrden() {
        assertEquals(listOf("L 4", "X 6", "L 11", "X 13", "L 18", "X 20", "L 25", "X 27"),
            dayLabels(2027, 1, listOf('X', 'L')))
        assertEquals("L 1", dayLabels(2027, 2, listOf('L')).first())
    }

    @Test fun elAñoDependeDelCurso() {
        assertEquals(2026, yearOf(2026, 9))
        assertEquals(2026, yearOf(2026, 12))
        assertEquals(2027, yearOf(2026, 1))
        assertEquals(2027, yearOf(2026, 8))
    }

    @Test fun cursoPorDefecto() {
        assertEquals(2026, defaultCourse(LocalDate.of(2026, 12, 31)))
        assertEquals(2026, defaultCourse(LocalDate.of(2027, 5, 1)))
        assertEquals(2027, defaultCourse(LocalDate.of(2027, 7, 1)))   // en verano se prepara el siguiente
    }

    @Test fun pestañasEnOrdenDeCursoYLegiblesPorLaApp() {
        val tabs = buildTabs(draft)
        assertEquals(listOf("SEPTIEMBRE", "ENERO", BELTS_SHEET), tabs.map { it.title })
        val enero = tabs[1].rows
        val layout = detectLayout(enero)
        assertEquals("L 4", layout.days.first().label)
        val lunes = readStudents(enero, layout, layout.days[0])
        assertEquals(listOf("Ana" to false, "Beto" to true), lunes.map { it.first to it.scheduled })
        assertEquals(listOf(false, false), lunes.map { it.present })
        assertEquals("Prueba Uno", lunes[0].last)
        assertEquals("#ffffff", readBelts(tabs[2].rows).getValue("BLANCO").a)
        assertEquals(2026, readCourse(tabs[2].rows))
    }

    @Test fun lasHojasDelClubNoTienenMarcaDeCurso() =
        assertNull(readCourse(listOf(listOf("CINTURÓN", "FONDO", "TEXTO"), listOf("blanco", "#fff", ""))))

    @Test fun horarioIdaYVuelta() {
        for (days in listOf(listOf('L'), listOf('L', 'X'), listOf('V', 'S'), listOf('D'), emptyList()))
            assertEquals(days, parseSchedule(scheduleText(days)))
        // Una S o D suelta en una hoja del club se sigue ignorando, como en la web
        assertEquals(listOf('L'), parseSchedule("L (D. Juan)"))
    }

    @Test fun validarNiño() {
        assertNull(studentError(NewStudent("Eva", "Prueba"), draft.students))
        assertTrue(studentError(NewStudent(" ", "Prueba"), emptyList())!!.contains("nombre"))
        assertTrue(studentError(NewStudent("Eva", ""), emptyList())!!.contains("apellidos"))
        assertTrue(studentError(NewStudent("ANA", "prueba  uno"), draft.students)!!.contains("Ya hay"))
    }

    @Test fun pasosCompletos() {
        assertTrue(draft.readyDays && draft.readyMonths && draft.readyStudents)
        assertFalse(draft.copy(name = " ").readyDays)
        assertFalse(draft.copy(days = emptyList()).readyDays)
        assertFalse(draft.copy(months = emptyList()).readyMonths)
        assertFalse(draft.copy(students = emptyList()).readyStudents)
    }
}

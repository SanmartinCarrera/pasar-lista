package com.pasarlista.app.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class SheetTest {
    private val tabla: List<List<Any?>> = listOf(
        listOf("", "", ""),
        listOf("", "CLUB", ""),
        listOf("NOMBRE", "APELLIDOS", "HORARIO", "L 2", "X 4", "V 6", "CINT."),
        listOf("ANA", "PEREZ", "L-X", true, false, false, "blanco"),
        listOf("", "", "", "", "", "", ""),                 // hueco
        listOf("LUIS", "GIL", "SOLO V", false, false, true, ""),
        listOf("", "", "", 1.0, 0.0, 1.0, ""),              // fila de totales
    )

    @Test fun cabeceraEnCualquierFilaYDias() {
        val l = detectLayout(tabla)
        assertEquals(2, l.headerRow)
        assertEquals(0, l.nameCol)
        assertEquals(2, l.scheduleCol)
        assertEquals(6, l.beltCol)
        assertEquals(listOf(Triple(4, 'L', 2), Triple(5, 'X', 4), Triple(6, 'V', 6)),
            l.days.map { Triple(it.col, it.letter, it.day) })
        assertEquals("L 2", l.days[0].label)
    }

    @Test fun alumnosPresenciaYAQuienLeToca() {
        val l = detectLayout(tabla)
        val lunes = readStudents(tabla, l, l.days[0])
        assertEquals(listOf(
            listOf<Any>(4, "Ana", true, true),
            listOf<Any>(6, "Luis", false, false)),
            lunes.map { listOf(it.row, it.first, it.present, it.scheduled) })
        assertEquals("blanco", lunes[0].beltName)
        val viernes = readStudents(tabla, l, l.days[2])
        assertEquals(listOf(false, true), viernes.map { it.scheduled })
    }

    @Test fun horarioDentroDelNombre() {
        val v: List<List<Any?>> = listOf(
            listOf("N", "NOMBRE", "M 3", "J 5"),
            listOf(1.0, "PEREZ GIL, ANA      SOLO JUEVES", false, false),
            listOf(2.0, "ruiz luis solo martes ", false, false),
            listOf(3.0, "SANZ, EVA", false, false),
        )
        val l = detectLayout(v)
        val martes = readStudents(v, l, l.days[0])
        assertEquals(listOf(
            Triple("Ana", "Perez Gil", false),
            Triple("Ruiz Luis", "", true),
            Triple("Eva", "Sanz", true)),
            martes.map { Triple(it.first, it.last, it.scheduled) })
    }

    @Test fun horarioDentroDelNombreConNbsp() {
        val v: List<List<Any?>> = listOf(
            listOf("NOMBRE", "M 3", "J 5"),
            listOf("RUIZ, LUIS solo martes", false, false),
        )
        val l = detectLayout(v)
        val alumno = readStudents(v, l, l.days[0])[0]
        assertEquals("Luis", alumno.first)
        assertEquals("Ruiz", alumno.last)
        assertEquals(true, alumno.scheduled)
        assertEquals(false, readStudents(v, l, l.days[1])[0].scheduled)
    }

    @Test fun casillaComoTextoTrue() {
        val v: List<List<Any?>> = listOf(listOf("NOMBRE", "L 1"), listOf("ANA", "TRUE"))
        val l = detectLayout(v)
        assertEquals(true, readStudents(v, l, l.days[0])[0].present)
    }

    @Test fun sinCabeceraNombreDaErrorClaro() {
        val e = assertThrows(SheetFormatException::class.java) { detectLayout(listOf(listOf("a", "b"))) }
        assertEquals(true, e.message!!.contains("NOMBRE"))
    }

    @Test fun cinturones() {
        val v: List<List<Any?>> = listOf(
            listOf("CINTURÓN", "FONDO", "TEXTO"),
            listOf("Blanco", "#ffffff", ""),
            listOf("Amarillo naranja", "#ffff00", "#ff6d01"),
            listOf("", "#000", "#000"),
        )
        assertEquals(mapOf(
            "BLANCO" to Belt("#ffffff", "#ffffff"),
            "AMARILLO NARANJA" to Belt("#ffff00", "#ff6d01")), readBelts(v))
        assertEquals(emptyMap<String, Belt>(), readBelts(listOf(listOf("X"))))
    }

    @Test fun pestañaDelMes() {
        val names = listOf("lista", "Octubre", "NOVIEMBRE ", "CINTURONES")
        assertEquals("NOVIEMBRE ", findMonthSheet(names, 11))
        assertEquals("Octubre", findMonthSheet(names, 10))
        assertNull(findMonthSheet(names, 7))
    }
}

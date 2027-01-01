package com.pasarlista.app.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextTest {
    @Test fun horarios() {
        assertEquals(listOf('L', 'X'), parseSchedule("L-X 13:40"))
        assertEquals(listOf('L', 'X', 'V'), parseSchedule("L-X-V 13:40"))
        assertEquals(listOf('V'), parseSchedule("SOLO V"))
        assertEquals(listOf('M'), parseSchedule("SOLO MARTES"))
        assertEquals(listOf('M', 'J'), parseSchedule("SOLO MARTES(OCT.)+ JUEVES SIGUIENTES"))
        assertEquals(emptyList<Char>(), parseSchedule("PREGUNTAR PADRES"))
        assertEquals(emptyList<Char>(), parseSchedule(""))
        assertEquals(emptyList<Char>(), parseSchedule(null))
    }

    @Test fun nombres() {
        assertEquals(Name("Ana", "Perez Gil"), splitName("PEREZ GIL, ANA ", ""))
        assertEquals(Name("Lucía", "Ruiz Sanz"), splitName("LUCÍA", "RUIZ SANZ"))
        assertNull(splitName("", "X"))
        assertEquals(nameKey("RUIZ SANZ LUCIA"), nameKey("Lucía Ruiz Sanz"))
    }

    @Test fun normalizeQuitaTildesYEspacios() {
        assertEquals("MIERCOLES 5", normalize("  miércoles   5 "))
        assertEquals("", normalize(null))
        assertEquals("5", normalize(5.0))
    }

    @Test fun cellTextComoJavaScript() {
        assertEquals("5", cellText(5.0))
        assertEquals("5.5", cellText(5.5))
        assertEquals("true", cellText(true))
        assertEquals("", cellText(null))
    }

    @Test fun titleCaseConGuionesYApostrofes() {
        assertEquals("Ana-Belén O'Neill", titleCase("ANA-BELÉN O'NEILL"))
    }

    @Test fun espaciosInvisiblesComoJavaScript() {
        // NBSP (U+00A0) y BOM (U+FEFF) cuentan como \s en JavaScript (Code.gs)
        assertEquals("PEREZ GIL", normalize("PEREZ GIL"))
        assertEquals(nameKey("Ana Perez Gil"), nameKey("Ana Perez Gil"))
        assertEquals("ANA_GIL_PEREZ", nameKey("Ana﻿Perez Gil"))
        assertEquals(Name("Ana", "Perez Gil"), splitName("PEREZ GIL, ANA", ""))
    }

    @Test fun letrasDeColumna() {
        assertEquals("A", columnLetters(1))
        assertEquals("Z", columnLetters(26))
        assertEquals("AB", columnLetters(28))
    }
}

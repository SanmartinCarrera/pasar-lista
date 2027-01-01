package com.pasarlista.app.logic

import java.text.Normalizer

private val MARKS = Regex("[\\u0300-\\u036f]")
/** Clase de caracteres equivalente a \s de JavaScript (incluye NBSP, BOM y otros espacios Unicode). */
internal const val JS_SPACE = "[\\s\\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]"
private val SPACES = Regex("$JS_SPACE+")
private val NOT_LETTER_OR_SPACE = Regex("[^A-Z ]")
private val NOT_LETTERS = Regex("[^A-Z]+")
private val DAY_WORDS = mapOf("LUNES" to 'L', "MARTES" to 'M', "MIERCOLES" to 'X', "JUEVES" to 'J', "VIERNES" to 'V',
    // Solo como palabra: una S o D suelta en una hoja escrita a mano no es un día
    "SABADO" to 'S', "DOMINGO" to 'D')

/** Texto de una celda como lo daría String() en JavaScript: 5.0 → "5", true → "true", null → "". */
fun cellText(v: Any?): String = when (v) {
    null -> ""
    is Double -> if (!v.isInfinite() && v % 1.0 == 0.0) v.toLong().toString() else v.toString()
    is Float -> cellText(v.toDouble())
    else -> v.toString()
}

/** Mayúsculas, sin tildes, espacios simples. */
fun normalize(v: Any?): String =
    Normalizer.normalize(cellText(v), Normalizer.Form.NFD).replace(MARKS, "")
        .uppercase().replace(SPACES, " ").trim()

/** "ANA-BELÉN" → "Ana-Belén": mayúscula tras inicio, espacio, guion o apóstrofo. */
fun titleCase(s: String): String {
    val sb = StringBuilder(s.length)
    var afterSeparator = true
    for (ch in s.lowercase()) {
        sb.append(if (afterSeparator && !ch.isWhitespace()) ch.uppercaseChar() else ch)
        afterSeparator = ch.isWhitespace() || ch == '-' || ch == '\''
    }
    return sb.toString()
}

data class Name(val first: String, val last: String)

/** Separa nombre y apellidos. Acepta "NOMBRE" + "APELLIDOS" o "APELLIDOS, NOMBRE". */
fun splitName(nameCell: Any?, surnameCell: Any?): Name? {
    val name = cellText(nameCell).replace(SPACES, " ").trim()
    val surname = cellText(surnameCell).replace(SPACES, " ").trim()
    if (name.isEmpty()) return null
    val comma = name.indexOf(',')
    if (surname.isEmpty() && comma >= 0) {
        return Name(titleCase(name.substring(comma + 1).trim()), titleCase(name.substring(0, comma).trim()))
    }
    return Name(titleCase(name), titleCase(surname))
}

/** Clave estable para la foto: palabras del nombre completo, sin tildes, ordenadas. */
fun nameKey(full: String): String =
    normalize(full).replace(NOT_LETTER_OR_SPACE, " ").split(' ')
        .filter { it.isNotEmpty() }.sorted().joinToString("_")

/**
 * Días de la semana del HORARIO: "L-X 13:40" → [L, X]; "SOLO MARTES" → [M].
 * Lista vacía si no se entiende: entonces se pregunta siempre.
 */
fun parseSchedule(text: Any?): List<Char> {
    val out = mutableListOf<Char>()
    for (w in normalize(text).split(NOT_LETTERS)) {
        val d = DAY_WORDS[w] ?: if (w.length == 1 && w[0] in "LMXJV") w[0] else null
        if (d != null && d !in out) out.add(d)
    }
    return out
}

/** 1 → "A", 27 → "AA". */
fun columnLetters(col: Int): String {
    var n = col
    val sb = StringBuilder()
    while (n > 0) {
        val m = (n - 1) % 26
        sb.insert(0, 'A' + m)
        n = (n - 1) / 26
    }
    return sb.toString()
}

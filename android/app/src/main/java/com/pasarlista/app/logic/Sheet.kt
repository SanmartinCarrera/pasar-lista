package com.pasarlista.app.logic

data class Day(val col: Int, val letter: Char, val day: Int, val label: String)

data class Layout(
    val headerRow: Int,
    val nameCol: Int,
    val surnameCol: Int,
    val scheduleCol: Int,
    val beltCol: Int,
    val days: List<Day>,
)

data class Student(
    val row: Int,
    val first: String,
    val last: String,
    val key: String,
    val present: Boolean,
    val scheduled: Boolean,
    val beltName: String,
)

data class Belt(val a: String, val b: String)

class SheetFormatException(message: String) : Exception(message)

val MONTHS = listOf("ENERO", "FEBRERO", "MARZO", "ABRIL", "MAYO", "JUNIO", "JULIO",
    "AGOSTO", "SEPTIEMBRE", "OCTUBRE", "NOVIEMBRE", "DICIEMBRE")

const val BELTS_SHEET = "CINTURONES"

private val DAY_HEADER = Regex("([LMXJVSD])\\s*\\.?\\s*(\\d{1,2})")
private val NOTE = Regex("$JS_SPACE+solo$JS_SPACE+(.*)$", RegexOption.IGNORE_CASE)

private val INACTIVE = Regex("BAJA \\((.*)\\)")
private const val ALL_DAYS = "TODOS"

/**
 * Niño dado de baja con la app: HORARIO "BAJA (L-X)" o "BAJA (TODOS)". Dentro va el horario tal como estaba.
 * Un "BAJA" a secas escrito a mano en una hoja del club no cuenta: se sigue leyendo como siempre.
 */
fun isInactive(schedule: Any?): Boolean = INACTIVE.matches(cellText(schedule).trim())

fun inactiveSchedule(schedule: Any?): String = "BAJA (${cellText(schedule).trim().ifEmpty { ALL_DAYS }})"

fun activeSchedule(schedule: Any?): String =
    INACTIVE.matchEntire(cellText(schedule).trim())!!.groupValues[1].let { if (it == ALL_DAYS) "" else it }

/** Busca en las 15 primeras filas la que contiene "NOMBRE" y las columnas importantes. */
fun detectLayout(values: List<List<Any?>>): Layout {
    for (r in 0 until minOf(values.size, 15)) {
        val h = values[r].map(::normalize)
        val nameCol = h.indexOf("NOMBRE")
        if (nameCol < 0) continue
        val days = h.mapIndexedNotNull { c, cell ->
            DAY_HEADER.matchEntire(cell)?.let { m ->
                Day(c + 1, m.groupValues[1][0], m.groupValues[2].toInt(), cellText(values[r][c]).trim())
            }
        }
        return Layout(
            headerRow = r,
            nameCol = nameCol,
            surnameCol = h.indexOf("APELLIDOS"),
            scheduleCol = h.indexOf("HORARIO"),
            beltCol = h.indexOfFirst { it == "CINT." || it == "CINT" },
            days = days,
        )
    }
    throw SheetFormatException("No encuentro la fila con \"NOMBRE\"")
}

/** Nombre de una fila, o null si no es un niño. El horario puede ir dentro del nombre: "PEREZ, ANA  solo martes". */
fun rowName(row: List<Any?>, layout: Layout): Name? {
    val raw = row.getOrNull(layout.nameCol)
    if (raw !is String && raw !is Number) return null
    val text = cellText(raw)
    val note = NOTE.find(text)
    return splitName(if (note != null) text.substring(0, note.range.first) else text,
        if (layout.surnameCol >= 0) row.getOrNull(layout.surnameCol) else "")
}

/** Lee los niños de la tabla para una columna-día concreta. */
fun readStudents(values: List<List<Any?>>, layout: Layout, day: Day): List<Student> {
    val out = mutableListOf<Student>()
    for (r in layout.headerRow + 1 until values.size) {
        val row = values[r]
        val name = rowName(row, layout) ?: continue
        if (layout.scheduleCol >= 0 && isInactive(row.getOrNull(layout.scheduleCol))) continue
        val note = NOTE.find(cellText(row.getOrNull(layout.nameCol)))
        var sched = if (layout.scheduleCol >= 0) parseSchedule(row.getOrNull(layout.scheduleCol)) else emptyList()
        if (sched.isEmpty() && note != null) sched = parseSchedule(note.groupValues[1])
        val mark = row.getOrNull(day.col - 1)
        out += Student(
            row = r + 1,
            first = name.first,
            last = name.last,
            key = nameKey(name.first + " " + name.last),
            present = mark == true || cellText(mark).uppercase() == "TRUE",
            scheduled = sched.isEmpty() || day.letter in sched,
            beltName = if (layout.beltCol >= 0) cellText(row.getOrNull(layout.beltCol)).trim() else "",
        )
    }
    return out
}

/** Pestaña CINTURONES: columnas CINTURÓN, FONDO y (opcional) TEXTO. */
fun readBelts(values: List<List<Any?>>): Map<String, Belt> {
    val header = values.firstOrNull()?.map(::normalize) ?: return emptyMap()
    val iName = header.indexOf("CINTURON")
    val iA = header.indexOf("FONDO")
    val iB = header.indexOf("TEXTO")
    if (iName < 0 || iA < 0) return emptyMap()
    val out = mutableMapOf<String, Belt>()
    for (r in 1 until values.size) {
        val row = values[r]
        val name = row.getOrNull(iName)
        if (cellText(name).isEmpty()) continue
        val a = cellText(row.getOrNull(iA)).trim()
        val b = if (iB >= 0) cellText(row.getOrNull(iB)).trim() else ""
        out[normalize(name)] = Belt(a, b.ifEmpty { a })
    }
    return out
}

/** Nombres de cinturón tal como están escritos en la hoja (son los del desplegable). */
fun readBeltNames(values: List<List<Any?>>): List<String> {
    val i = values.firstOrNull()?.map(::normalize)?.indexOf("CINTURON") ?: return emptyList()
    return if (i < 0) emptyList() else values.drop(1).map { cellText(it.getOrNull(i)).trim() }.filter { it.isNotEmpty() }
}

/** Pestaña del mes (1..12), comparando sin tildes ni mayúsculas. */
fun findMonthSheet(names: List<String>, month: Int): String? =
    names.firstOrNull { normalize(it) == MONTHS[month - 1] }

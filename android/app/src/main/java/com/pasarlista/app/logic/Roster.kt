package com.pasarlista.app.logic

import java.time.LocalDate
import java.time.YearMonth

/** Celdas seguidas de una fila (base 1). null = vacía (solo se usa en filas nuevas). */
data class RowEdit(
    val sheet: String, val row: Int, val col: Int, val values: List<Any?>,
    /** Fila nueva: en Google va detrás de la última que haya al guardar (otro móvil puede haber añadido una). */
    val append: Boolean = false,
    /** La celda tiene una fórmula que copia otro mes y se sustituye a propósito. */
    val replaceFormula: Boolean = false,
)

/** Una fuente en la que además se pueden escribir filas. Todas las ediciones se guardan juntas o ninguna. */
interface EditableSource : ListSource {
    suspend fun put(edits: List<RowEdit>)

    /** Varias pestañas de una vez. */
    suspend fun valuesOf(sheets: List<String>): List<List<List<Any?>>> = sheets.map { values(it) }

    /** Lo mismo, pero en las celdas con fórmula viene la fórmula ("=…") en vez del resultado. */
    suspend fun formulasOf(sheets: List<String>): List<List<List<Any?>>>
}

/** Mensaje listo para mostrar. */
class RosterException(message: String) : Exception(message)

data class RosterStudent(
    val first: String, val last: String, val key: String,
    val belt: String, val days: List<Char>, val active: Boolean,
)

data class Roster(val students: List<RosterStudent>, val days: List<Char>, val belts: Map<String, Belt>)

/**
 * Añadir niños y darlos de baja en una lista creada con la app.
 * Solo toca el mes actual y los siguientes del curso: los meses pasados se quedan como están.
 */
class RosterService(
    private val source: EditableSource,
    private val course: Int,
    private val today: () -> LocalDate = { LocalDate.now() },
) {
    private class Month(val sheet: String, val values: List<List<Any?>>, val layout: Layout)

    private var belts: Map<String, Belt>? = null

    private suspend fun openMonths(max: Int = 12): List<Month> {
        val names = source.sheetNames()
        val now = YearMonth.from(today())
        val sheets = COURSE_MONTHS.filter { YearMonth.of(yearOf(course, it), it) >= now }.mapNotNull { findMonthSheet(names, it) }
        if (sheets.isEmpty()) throw RosterException("El curso de esta lista ya ha terminado.")
        val wanted = sheets.take(max)
        return wanted.zip(source.valuesOf(wanted)).map { (s, v) ->
            val l = detectLayout(v)
            if (l.surnameCol < 0 || l.scheduleCol < 0) throw SheetFormatException("En $s falta la columna APELLIDOS u HORARIO")
            Month(s, v, l)
        }
    }

    private fun rows(m: Month): List<Pair<Int, RosterStudent>> =
        (m.layout.headerRow + 1 until m.values.size).mapNotNull { r ->
            val row = m.values[r]
            val name = splitName(row.getOrNull(m.layout.nameCol), row.getOrNull(m.layout.surnameCol)) ?: return@mapNotNull null
            val schedule = row.getOrNull(m.layout.scheduleCol)
            r + 1 to RosterStudent(
                name.first, name.last, nameKey(name.first + " " + name.last),
                belt = if (m.layout.beltCol >= 0) cellText(row.getOrNull(m.layout.beltCol)).trim() else "",
                days = parseSchedule(schedule), active = !isInactive(schedule),
            )
        }

    suspend fun load(): Roster {
        val m = openMonths(max = 1).first()
        val colors = belts ?: source.sheetNames().firstOrNull { normalize(it) == BELTS_SHEET }
            ?.let { readBelts(source.values(it)) }.orEmpty().also { belts = it }
        val letters = m.layout.days.map { it.letter }
        return Roster(rows(m).map { it.second }, WEEK.filter { it in letters }.toList(), colors)
    }

    suspend fun add(s: NewStudent) {
        val months = openMonths()
        studentError(s, emptyList())?.let { throw RosterException(it) }
        // Si solo falta en algunos meses, se completa en esos.
        val missing = months.filter { m -> rows(m).none { it.second.key == s.key } }
        if (missing.isEmpty()) throw RosterException("Ya hay un niño con ese nombre y apellidos.")
        source.put(missing.map { m ->
            val l = m.layout
            val cells = MutableList<Any?>(maxOf(l.nameCol, l.surnameCol, l.scheduleCol, l.beltCol, (l.days.maxOfOrNull { it.col } ?: 0) - 1) + 1) { null }
            l.days.forEach { cells[it.col - 1] = false }
            cells[l.nameCol] = s.first.trim()
            cells[l.surnameCol] = s.last.trim()
            cells[l.scheduleCol] = scheduleText(s.days)
            if (l.beltCol >= 0) cells[l.beltCol] = s.belt
            RowEdit(m.sheet, m.values.size + 1, 1, cells, append = true)
        })
    }

    /** Baja: HORARIO pasa a "BAJA (L-X)". No se borra nada; al volver a dar de alta queda como estaba. */
    suspend fun setActive(key: String, active: Boolean) {
        val edits = openMonths().flatMap { m ->
            rows(m).filter { (_, s) -> s.key == key && s.active != active }.map { (row, _) ->
                val now = m.values[row - 1].getOrNull(m.layout.scheduleCol)
                RowEdit(m.sheet, row, m.layout.scheduleCol + 1, listOf(if (active) activeSchedule(now) else inactiveSchedule(now)))
            }
        }
        if (edits.isEmpty()) throw RosterException("La lista ha cambiado. Vuelve a abrir «editar niños».")
        source.put(edits)
    }
}

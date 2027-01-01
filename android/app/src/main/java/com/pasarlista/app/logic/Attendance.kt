package com.pasarlista.app.logic

import java.time.LocalDate
import kotlin.coroutines.cancellation.CancellationException

data class Overview(val month: String?, val today: Day?, val error: Throwable?)
data class MonthDays(val sheet: String, val days: List<Day>)
data class Session(
    val sheet: String,
    val day: Day?,
    val days: List<Day>,
    val students: List<Student>,
    val belts: Map<String, Belt>,
)

class SheetChangedException :
    Exception("La hoja ha cambiado mientras pasabas lista. Vuelve a abrir el grupo.")

/** No es un fallo: hoy no hay actividad en esta lista (mes sin clases, curso sin empezar o terminado). */
class NoActivityException(message: String) : Exception(message)

/** Las reglas de Code.gs (getGroups, getDays, getSession, setAttendance) sobre cualquier fuente. */
class AttendanceService(
    private val source: ListSource,
    /** Solo en listas creadas con la app: así nunca se marca en el mes de otro curso. */
    private val course: Int? = null,
    private val today: () -> LocalDate = { LocalDate.now() },
) {
    private class Month(val names: List<String>, val sheet: String, val values: List<List<Any?>>, val layout: Layout)

    private suspend fun openMonth(): Month {
        val names = source.sheetNames()
        val m = today().monthValue
        if (course != null) {
            val year = yearOf(course, m)
            if (today().year > year) throw NoActivityException("El curso de esta lista ya ha terminado.")
            if (today().year < year) throw NoActivityException("El curso de esta lista aún no ha empezado.")
        }
        val sheet = findMonthSheet(names, m) ?: throw (
            if (course != null) NoActivityException("En ${MONTHS[m - 1].lowercase()} no hay actividad en esta lista.")
            else SheetFormatException("No hay pestaña ${MONTHS[m - 1]}"))
        val values = source.values(sheet)
        return Month(names, sheet, values, detectLayout(values))
    }

    /** Para la tarjeta de la lista: mes y si hoy hay clase. No lanza: el error va en `error`. */
    suspend fun overview(): Overview = try {
        val m = openMonth()
        Overview(m.sheet, m.layout.days.find { it.day == today().dayOfMonth }, null)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Overview(null, null, e)
    }

    suspend fun days(): MonthDays = openMonth().let { MonthDays(it.sheet, it.layout.days) }

    /** Sesión de una columna-día (por defecto, la de hoy). Si no hay, `day` es null y vienen los días. */
    suspend fun session(col: Int? = null): Session {
        val m = openMonth()
        val day = if (col != null) m.layout.days.find { it.col == col }
        else m.layout.days.find { it.day == today().dayOfMonth }
        if (day == null) return Session(m.sheet, null, m.layout.days, emptyList(), emptyMap())
        val beltSheet = m.names.firstOrNull { normalize(it) == BELTS_SHEET }
        val belts = if (beltSheet != null) readBelts(source.values(beltSheet)) else emptyMap()
        return Session(m.sheet, day, m.layout.days, readStudents(m.values, m.layout, day), belts)
    }

    /** Marca la casilla tras comprobar que la fila sigue siendo ese niño y la columna ese día. */
    suspend fun setAttendance(sheet: String, row: Int, col: Int, present: Boolean, expectedKey: String, expectedLabel: String) {
        val values = source.values(sheet)
        val layout = detectLayout(values)
        val header = cellText(values.getOrNull(layout.headerRow)?.getOrNull(col - 1)).trim()
        val day = layout.days.find { it.col == col }
        val student = day?.let { d -> readStudents(values, layout, d).find { it.row == row } }
        if (header != expectedLabel || student == null || student.key != expectedKey) throw SheetChangedException()
        source.write(sheet, row, col, present)
    }

    /** Comprueba el formato al añadir una lista. Devuelve el título del archivo. */
    suspend fun validate(): String {
        val names = source.sheetNames()
        val months = names.filter { normalize(it) in MONTHS }
        if (months.isEmpty()) throw SheetFormatException("No encuentro pestañas de meses (OCTUBRE, NOVIEMBRE…)")
        val sheet = findMonthSheet(names, today().monthValue) ?: months.first()
        detectLayout(source.values(sheet))
        return source.title()
    }
}

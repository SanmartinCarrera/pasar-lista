package com.pasarlista.app.logic

import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.time.YearMonth

/** Días de la semana en orden, como en las cabeceras de las hojas. */
const val WEEK = "LMXJVSD"

/** Meses del curso en orden: de septiembre a agosto. */
val COURSE_MONTHS = (9..12) + (1..8)

@Serializable
data class NewStudent(val first: String, val last: String, val belt: String = "", val days: List<Char> = emptyList()) {
    val key: String get() = nameKey("$first $last")
}

/** Lista a medio crear. Se guarda en el móvil a cada cambio (ver DraftStore). */
@Serializable
data class Draft(
    val name: String = "",
    val days: List<Char> = emptyList(),
    val google: Boolean = true,
    /** Año en que empieza el curso: 2026 = curso 2026-27. */
    val course: Int = 0,
    val months: List<Int> = emptyList(),
    val students: List<NewStudent> = emptyList(),
    val step: Int = 1,
) {
    val readyDays get() = name.isNotBlank() && days.isNotEmpty()
    val readyMonths get() = months.isNotEmpty()
    val readyStudents get() = students.isNotEmpty()
}

/** Una pestaña entera: true/false son casillas. */
data class Tab(val title: String, val rows: List<List<Any?>>)

fun yearOf(course: Int, month: Int) = if (month >= 9) course else course + 1

/** De julio en adelante se propone el curso que empieza ese año. */
fun defaultCourse(today: LocalDate) = if (today.monthValue >= 7) today.year else today.year - 1

/** "L 7", "X 9"…: todos los días de clase de un mes, en orden. */
fun dayLabels(year: Int, month: Int, days: List<Char>): List<String> =
    (1..YearMonth.of(year, month).lengthOfMonth()).mapNotNull { d ->
        val letter = WEEK[LocalDate.of(year, month, d).dayOfWeek.value - 1]
        if (letter in days) "$letter $d" else null
    }

/** Texto de HORARIO que parseSchedule vuelve a leer igual. Sábado y domingo, con la palabra entera. */
fun scheduleText(days: List<Char>): String = WEEK.filter { it in days }.map {
    when (it) { 'S' -> "SABADO"; 'D' -> "DOMINGO"; else -> it.toString() }
}.joinToString("-")

/** Qué le falta a un niño para poder añadirlo, o null si está bien. */
fun studentError(s: NewStudent, others: List<NewStudent>): String? = when {
    nameKey(s.first).isEmpty() -> "Escribe el nombre."
    nameKey(s.last).isEmpty() -> "Escribe los apellidos."
    others.any { it.key == s.key } -> "Ya hay un niño con ese nombre y apellidos."
    else -> null
}

/** Cinturón → colores (fondo y texto) que se escriben en la pestaña CINTURONES. */
val BELTS = linkedMapOf(
    "blanco" to Belt("#ffffff", "#ffffff"),
    "blanco amarillo" to Belt("#ffffff", "#ffff00"),
    "amarillo" to Belt("#ffff00", "#ffff00"),
    "amarillo naranja" to Belt("#ffff00", "#ff6d01"),
    "naranja" to Belt("#ff6d01", "#ff6d01"),
    "naranja verde" to Belt("#ff6d01", "#34a853"),
    "verde" to Belt("#34a853", "#34a853"),
    "verde azul" to Belt("#34a853", "#1f6bff"),
    "azul" to Belt("#1f6bff", "#1f6bff"),
    "azul marrón" to Belt("#1f6bff", "#7b4a21"),
    "marrón" to Belt("#7b4a21", "#7b4a21"),
    "negro" to Belt("#000000", "#000000"),
)

private const val COURSE_MARK = "PASAR LISTA"

/** Datos de cada niño que se rellenan en su ficha. Van detrás de los días. */
private val EXTRA = listOf("TELÉFONO", "F. NAC", "PESO", "FECHA")

/** Todas las pestañas de una lista nueva, con el mismo formato que las hojas del club. */
fun buildTabs(d: Draft): List<Tab> {
    val months = COURSE_MONTHS.filter { it in d.months }.map { m ->
        val labels = dayLabels(yearOf(d.course, m), m, d.days)
        Tab(MONTHS[m - 1], listOf<List<Any?>>(listOf("NOMBRE", "APELLIDOS", "HORARIO", "CINT.") + labels + EXTRA) +
            d.students.map { s -> listOf(s.first.trim(), s.last.trim(), scheduleText(s.days), s.belt) + labels.map { false } })
    }
    val belts = listOf<List<Any?>>(listOf("CINTURÓN", "FONDO", "TEXTO", "$COURSE_MARK ${d.course}")) +
        BELTS.map { (name, b) -> listOf(name, b.a, b.b) }
    return months + Tab(BELTS_SHEET, belts)
}

/** Curso de una lista creada con la app (marca en la cabecera de CINTURONES), o null si es de otro tipo. */
fun readCourse(belts: List<List<Any?>>): Int? = belts.firstOrNull()?.firstNotNullOfOrNull { cell ->
    Regex("$COURSE_MARK (\\d{4})").matchEntire(normalize(cell))?.groupValues?.get(1)?.toInt()
}

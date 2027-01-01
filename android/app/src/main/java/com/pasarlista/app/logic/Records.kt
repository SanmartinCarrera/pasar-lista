package com.pasarlista.app.logic

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.ResolverStyle
import java.time.temporal.ChronoUnit

/** Una fecha en una celda: días desde el 30/12/1899, como en Sheets y Excel. */
data class SheetDate(val serial: Int) {
    val date: LocalDate get() = EPOCH.plusDays(serial.toLong())
    override fun toString(): String = date.format(SHOW)

    companion object {
        private val EPOCH = LocalDate.of(1899, 12, 30)
        private val SHOW = DateTimeFormatter.ofPattern("d/M/yyyy")
        private val READ = DateTimeFormatter.ofPattern("d/M/uuuu").withResolverStyle(ResolverStyle.STRICT)

        fun of(d: LocalDate) = SheetDate(ChronoUnit.DAYS.between(EPOCH, d).toInt())
        fun parse(s: String): SheetDate? = try { of(LocalDate.parse(s.trim().replace('-', '/'), READ)) } catch (e: DateTimeParseException) { null }
    }
}

enum class FieldType { TEXT, PHONE, DATE, WEIGHT, BELT, BELT_DATE }

data class Field(
    /** Título normalizado de la columna (en cada mes puede estar en otro sitio). */
    val id: String,
    val label: String,
    val type: FieldType,
    /** Lo que se enseña. En cinturón y peso, el último apuntado aunque sea de otro mes. */
    val value: String,
    val editable: Boolean,
    /** Mes del que viene `value`, si no es el actual. */
    val from: String? = null,
    /** Lo que hay en la celda del mes actual (para saber si alguien la cambia mientras tanto). */
    val cell: String,
)

data class ChildRecord(
    val key: String, val first: String, val last: String, val active: Boolean,
    val fields: List<Field>,
    /** Mes → peso, solo cuando cambia. */
    val weights: List<Pair<String, String>>,
)

data class RecordBook(
    val records: List<ChildRecord>, val month: String,
    /** No quedan meses por delante: se puede consultar, pero no cambiar. */
    val readOnly: Boolean,
    val beltNames: List<String>, val belts: Map<String, Belt>,
)

private val MONTH_LINK = Regex("\\b(${MONTHS.joinToString("|")})\\b'?!")

/** ¿La fórmula trae el dato de otro mes? (a diferencia de las que calculan: categoría, dibujo del cinturón…) */
fun isMonthLink(formula: String): Boolean = MONTH_LINK.containsMatchIn(normalize(formula))

private fun typeOf(id: String): FieldType = when {
    id == "CINT." || id == "CINT" -> FieldType.BELT
    id == "FECHA" -> FieldType.BELT_DATE
    Regex("\\bNAC").containsMatchIn(id) -> FieldType.DATE
    id == "PESO" -> FieldType.WEIGHT
    id.startsWith("TEL") || id.startsWith("TLF") || id.startsWith("MOVIL") -> FieldType.PHONE
    else -> FieldType.TEXT
}

private fun labelOf(id: String, title: String, type: FieldType): String = when (type) {
    FieldType.BELT -> "Cinturón"
    FieldType.BELT_DATE -> "Fecha del cinturón"
    FieldType.DATE -> "Fecha de nacimiento"
    FieldType.WEIGHT -> "Peso"
    FieldType.PHONE -> if (id.matches(Regex("TEL(EFONO)?\\.?|TLF\\.?|MOVIL"))) "Teléfono" else title.lowercase().replaceFirstChar { it.uppercase() }
    FieldType.TEXT -> if (id == "CATEGORIA") "Categoría" else title.lowercase().replaceFirstChar { it.uppercase() }
}

private fun show(v: Any?, type: FieldType): String = when (type) {
    FieldType.DATE, FieldType.BELT_DATE -> if (v is Number) SheetDate(v.toInt()).toString() else cellText(v).trim()
    // Un peso como "28.5" a veces se guardó en la hoja como fecha (28 de mayo): se enseña tal cual para poder corregirlo
    FieldType.WEIGHT -> if (v is Number && v.toDouble() > 1000) SheetDate(v.toInt()).toString() else cellText(v).trim().replace('.', ',')
    else -> cellText(v)
}

/** Lo escrito en la ficha → lo que va a la celda ("" = vaciarla). */
private fun toCell(f: Field, text: String, beltNames: List<String>): Any {
    val t = text.trim()
    if (t.isEmpty()) return ""
    return when (f.type) {
        FieldType.DATE, FieldType.BELT_DATE -> SheetDate.parse(t) ?: throw RosterException("${f.label}: escribe la fecha así: 12/3/2018.")
        FieldType.WEIGHT -> t.replace(',', '.').toDoubleOrNull()?.takeIf { it in 5.0..250.0 } ?: throw RosterException("Peso: escribe solo el número, por ejemplo 32,5.")
        FieldType.BELT -> beltNames.find { it == t } ?: throw RosterException("Ese cinturón no está en la hoja CINTURONES.")
        else -> t
    }
}

/** Los números que hay en una celda de teléfono (a veces hay dos, o "600 00 00 00 (madre)"). */
fun phoneNumbers(text: String): List<String> {
    val out = mutableListOf<String>()
    var current = ""
    for (part in Regex("\\+?\\d+").findAll(text.replace(Regex("(\\+|\\b00)34(?=[\\s-]?[6-9])"), " ")).map { it.value }) {
        if (part.startsWith("+")) { current = part; continue }
        current += part
        if (current.length >= if (current.startsWith("+")) 12 else 9) { out += current; current = "" }
    }
    return out
}

/** Ver y cambiar los datos de los niños, en cualquier lista. */
class RecordService(
    private val source: EditableSource,
    private val course: Int?,
    private val today: () -> LocalDate = { LocalDate.now() },
) {
    private class Column(val id: String, val title: String, val index: Int)
    private class Row(val index: Int, val name: Name, val active: Boolean) { val key = nameKey(name.first + " " + name.last) }

    private class Month(val sheet: String, val values: List<List<Any?>>, val formulas: List<List<Any?>>) {
        val layout = detectLayout(values)
        val columns: List<Column> = values[layout.headerRow].mapIndexedNotNull { i, h ->
            val id = normalize(h)
            // Días y el dibujo del cinturón no son datos del niño
            if (id.isEmpty() || id == "CINTURON" || layout.days.any { it.col == i + 1 }) null else Column(id, cellText(h).trim(), i)
        }.distinctBy { it.id }
        val rows: List<Row> = (layout.headerRow + 1 until values.size).mapNotNull { r ->
            rowName(values[r], layout)?.let { n -> Row(r, n, layout.scheduleCol < 0 || !isInactive(values[r].getOrNull(layout.scheduleCol))) }
        }
        fun column(id: String) = columns.find { it.id == id }
        fun value(row: Int, c: Column): Any? = values[row].getOrNull(c.index)
        fun formula(row: Int, c: Column): String? = (formulas.getOrNull(row)?.getOrNull(c.index) as? String)?.takeIf { it.startsWith("=") }
        /** La fila de ese niño, si está una sola vez. */
        fun only(key: String): Row? = rows.singleOrNull { it.key == key }
        val label = sheet.trim().lowercase()
    }

    private class Book(val months: List<Month>, val now: Int, val readOnly: Boolean, val beltNames: List<String>, val belts: Map<String, Belt>)

    private suspend fun read(): Book {
        val names = source.sheetNames()
        val tabs = COURSE_MONTHS.mapNotNull { m -> findMonthSheet(names, m)?.let { m to it } }
        if (tabs.isEmpty()) throw SheetFormatException("No encuentro pestañas de meses (OCTUBRE, NOVIEMBRE…)")
        val t = today()
        // En las listas creadas con la app se sabe el año; en las del club se supone el curso actual
        val ahead = tabs.indexOfFirst { (m, _) ->
            if (course != null) YearMonth.of(yearOf(course, m), m) >= YearMonth.from(t)
            else COURSE_MONTHS.indexOf(m) >= COURSE_MONTHS.indexOf(t.monthValue)
        }
        val sheets = tabs.map { it.second }
        val beltSheet = names.firstOrNull { normalize(it) == BELTS_SHEET }
        val values = source.valuesOf(sheets + listOfNotNull(beltSheet))
        val formulas = source.formulasOf(sheets)
        val months = sheets.indices.map { Month(sheets[it], values[it], formulas[it]) }
        val belts = if (beltSheet != null) values.last() else emptyList()
        return Book(months, if (ahead < 0) months.lastIndex else ahead, ahead < 0, readBeltNames(belts), readBelts(belts))
    }

    suspend fun load(): RecordBook {
        val b = read()
        val now = b.months[b.now]
        return RecordBook(now.rows.map { record(b, it) }.sortedBy { normalize(it.first + " " + it.last) }, now.sheet.trim(), b.readOnly, b.beltNames, b.belts)
    }

    private fun record(b: Book, row: Row): ChildRecord {
        val now = b.months[b.now]
        // Último valor apuntado hasta este mes (en el club el cinturón solo se escribe el mes en que cambia)
        fun latest(c: Column, type: FieldType): Pair<String, String?> {
            val here = show(now.value(row.index, c), type)
            if (here.isNotBlank()) return here to null
            for (m in b.months.take(b.now).asReversed()) {
                val r = m.only(row.key) ?: continue
                val v = m.column(c.id)?.let { show(m.value(r.index, it), type) }
                if (!v.isNullOrBlank()) return v to m.label
            }
            return "" to null
        }
        val fields = now.columns.map { c ->
            val type = typeOf(c.id)
            val cell = show(now.value(row.index, c), type)
            val (value, from) = if (type in listOf(FieldType.BELT, FieldType.BELT_DATE, FieldType.WEIGHT)) latest(c, type) else cell to null
            val formula = now.formula(row.index, c)
            val lockedSchedule = c.index == now.layout.scheduleCol && !row.active   // "BAJA (…)": se cambia dando de alta
            Field(c.id, labelOf(c.id, c.title, type), type, value, !b.readOnly && !lockedSchedule && (formula == null || isMonthLink(formula)), from, cell)
        }
        val order = listOf("NOMBRE", "APELLIDOS")
        val types = listOf(FieldType.PHONE, FieldType.DATE, FieldType.WEIGHT, FieldType.BELT, FieldType.BELT_DATE, FieldType.TEXT)
        val weights = b.months.take(b.now + 1).mapNotNull { m ->
            val r = m.only(row.key) ?: return@mapNotNull null
            m.column("PESO")?.let { show(m.value(r.index, it), FieldType.WEIGHT) }?.takeIf { it.isNotBlank() }?.let { m.label to it }
        }.fold(emptyList<Pair<String, String>>()) { acc, w -> if (acc.lastOrNull()?.second == w.second) acc else acc + w }
        return ChildRecord(row.key, row.name.first, row.name.last, row.active,
            fields.sortedWith(compareBy({ order.indexOf(it.id).let { i -> if (i < 0) 9 else i } }, { types.indexOf(it.type) })), weights)
    }

    /**
     * Guarda los cambios (id de la columna → texto nuevo). Devuelve la clave del niño, que cambia si cambió el nombre.
     * Cinturón y su fecha: solo en el mes actual. Lo demás: también en los siguientes, si estaba igual o vacío.
     */
    suspend fun save(record: ChildRecord, changes: Map<String, String>): String {
        val b = read()
        if (b.readOnly) throw RosterException("Ya no quedan meses de este curso: los datos solo se pueden consultar.")
        val now = b.months[b.now]
        val changed = RosterException("Los datos de ${record.first} han cambiado en la hoja mientras los editabas. Vuelve a abrir su ficha.")
        val row = now.only(record.key) ?: throw changed
        val fresh = record(b, row)
        val edits = mutableListOf<RowEdit>()
        for ((id, text) in changes) {
            val seen = record.fields.first { it.id == id }
            val f = fresh.fields.find { it.id == id } ?: throw changed
            if (f.cell != seen.cell) throw changed
            if (!f.editable) throw RosterException("${f.label} no se puede cambiar aquí: lo calcula la hoja.")
            val value = toCell(f, text, b.beltNames)
            val c = now.column(id)!!
            edits += RowEdit(now.sheet, row.index + 1, c.index + 1, listOf(value), replaceFormula = now.formula(row.index, c) != null)
            if (f.type == FieldType.BELT || f.type == FieldType.BELT_DATE) continue
            for (m in b.months.drop(b.now + 1)) {
                val r = m.only(record.key) ?: continue
                val mc = m.column(id) ?: continue
                if (m.formula(r.index, mc) != null) continue
                val there = show(m.value(r.index, mc), f.type)
                if (there.isBlank() || there == f.cell) edits += RowEdit(m.sheet, r.index + 1, mc.index + 1, listOf(value))
            }
        }
        // Nombre: que se siga pudiendo leer y que no coincida con otro niño
        val cells = now.values[row.index].toMutableList()
        listOf("NOMBRE", "APELLIDOS").forEach { id -> changes[id]?.let { t -> cells[now.column(id)!!.index] = t.trim() } }
        val name = rowName(cells, now.layout)
        val key = name?.let { nameKey(it.first + " " + it.last) }
        if (name == null || nameKey(name.first).isEmpty()) throw RosterException("Escribe el nombre.")
        if (now.layout.surnameCol >= 0 && "APELLIDOS" in changes && nameKey(name.last).isEmpty()) throw RosterException("Escribe los apellidos.")
        if (key != record.key && now.rows.any { it.key == key }) throw RosterException("Ya hay un niño con ese nombre y apellidos.")
        if (edits.isNotEmpty()) source.put(edits)
        return key!!
    }
}

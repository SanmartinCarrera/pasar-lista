package com.pasarlista.app.excel

import com.pasarlista.app.logic.RowEdit
import com.pasarlista.app.logic.SheetDate
import com.pasarlista.app.logic.columnLetters
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.xml.sax.SAXException
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

class XlsxFormatException(message: String) : Exception(message)

/**
 * Un .xlsx en memoria. Para marcar una casilla solo se reescribe el XML de esa hoja
 * (y dentro, solo esa celda): estilos, colores y el resto del archivo quedan intactos.
 */
class Xlsx(bytes: ByteArray) {
    private val entries = LinkedHashMap<String, ByteArray>()
    private val sheets: List<Pair<String, String>>   // nombre → ruta dentro del zip
    private val shared: List<String>

    init {
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    if (!e.isDirectory) entries[e.name] = z.readBytes()
                }
            }
        } catch (e: IOException) {
            throw XlsxFormatException(NOT_XLSX)
        }
        val workbook = parse(entries["xl/workbook.xml"] ?: throw XlsxFormatException(NOT_XLSX))
        val targets = HashMap<String, String>()
        entries["xl/_rels/workbook.xml.rels"]?.let { parse(it) }?.let { rels ->
            elements(rels, "Relationship").forEach { targets[it.getAttribute("Id")] = it.getAttribute("Target") }
        }
        sheets = elements(workbook, "sheet").map { s ->
            val name = s.getAttribute("name")
            val target = targets[relId(s)] ?: throw XlsxFormatException("Excel incompleto: falta la pestaña $name")
            name to (if (target.startsWith("/")) target.substring(1) else "xl/$target")
        }
        shared = entries["xl/sharedStrings.xml"]?.let { b -> elements(parse(b), "si").map(::richText) } ?: emptyList()
    }

    fun sheetNames(): List<String> = sheets.map { it.first }

    fun values(sheet: String): List<List<Any?>> = table(sheet, ::cellValue)

    /** Como values(), pero en las celdas con fórmula viene "=" y la fórmula. */
    fun formulas(sheet: String): List<List<Any?>> = table(sheet) { c ->
        children(c, "f").firstOrNull()?.let { "=" + it.textContent } ?: cellValue(c)
    }

    private fun table(sheet: String, read: (Element) -> Any?): List<List<Any?>> {
        val doc = parse(entries.getValue(sheetPath(sheet)))
        val rows = sortedMapOf<Int, MutableMap<Int, Any?>>()
        var rowNo = 0
        for (rowEl in elements(doc, "row")) {
            rowNo = rowEl.getAttribute("r").toIntOrNull() ?: (rowNo + 1)
            val cells = rows.getOrPut(rowNo) { mutableMapOf() }
            var colNo = 0
            for (c in children(rowEl, "c")) {
                val ref = c.getAttribute("r")
                colNo = if (ref.isNotEmpty()) parseRef(ref).second else colNo + 1
                cells[colNo] = read(c)
            }
        }
        val maxRow = rows.keys.maxOrNull() ?: 0
        return (1..maxRow).map { r ->
            val cells = rows[r].orEmpty()
            (1..(cells.keys.maxOrNull() ?: 0)).map { cells[it] }
        }
    }

    fun withBoolean(sheet: String, row: Int, col: Int, value: Boolean): ByteArray =
        withRows(listOf(RowEdit(sheet, row, col, listOf(value))))

    /** Escribe varias celdas (textos y casillas) y devuelve el archivo nuevo. */
    fun withRows(edits: List<RowEdit>): ByteArray {
        val out = LinkedHashMap(entries)
        for ((sheet, rows) in edits.groupBy { it.sheet }) {
            val path = sheetPath(sheet)
            val doc = parse(entries.getValue(path))
            val data = elements(doc, "sheetData").firstOrNull() ?: throw XlsxFormatException("La pestaña $sheet está vacía")
            rows.forEach { e -> e.values.forEachIndexed { i, v -> if (v != null) setCell(doc, data, e.row, e.col + i, v, e.replaceFormula) } }
            out[path] = serialize(doc)
        }
        if (edits.any { e -> e.values.any { it !is Boolean } }) recalculateOnOpen(out)
        return zip(out)
    }

    private fun setCell(doc: Document, data: Element, row: Int, col: Int, value: Any, replaceFormula: Boolean) {
        val ref = columnLetters(col) + row
        val rowEl = childAt(data, "row", row, { it.getAttribute("r").toIntOrNull() }) { it.setAttribute("r", row.toString()) }
        val cell = childAt(rowEl, "c", col, { e -> e.getAttribute("r").takeIf { it.isNotEmpty() }?.let { parseRef(it).second } }) {
            it.setAttribute("r", ref)
        }
        if (replaceFormula) children(cell, "f").forEach { cell.removeChild(it) }
        if (children(cell, "f").isNotEmpty()) throw XlsxFormatException("La casilla $ref tiene una fórmula; no la cambio")
        (children(cell, "v") + children(cell, "is")).forEach { cell.removeChild(it) }
        if (value is Boolean) {
            cell.setAttribute("t", "b")
            val v = doc.createElementNS(cell.namespaceURI, qualified(cell, "v"))
            v.textContent = if (value) "1" else "0"
            cell.appendChild(v)
        } else if (value is Number || value is SheetDate && cell.hasAttribute("s")) {
            cell.removeAttribute("t")
            val v = doc.createElementNS(cell.namespaceURI, qualified(cell, "v"))
            v.textContent = if (value is SheetDate) value.serial.toString() else value.toString()
            cell.appendChild(v)
        } else {   // una fecha en una celda sin formato se vería como un número: mejor como texto
            cell.setAttribute("t", "inlineStr")
            val t = doc.createElementNS(cell.namespaceURI, qualified(cell, "t"))
            t.textContent = xmlText(value.toString())
            cell.appendChild(doc.createElementNS(cell.namespaceURI, qualified(cell, "is"))).appendChild(t)
        }
    }

    /** Excel guarda el resultado de cada fórmula: pedirle que las recalcule al abrir, porque han cambiado datos. */
    private fun recalculateOnOpen(out: MutableMap<String, ByteArray>) {
        val path = "xl/workbook.xml"
        val doc = parse(out.getValue(path))
        val root = doc.documentElement
        val calc = children(root, "calcPr").firstOrNull() ?: doc.createElementNS(root.namespaceURI, qualified(root, "calcPr")).also { el ->
            val before = listOf("sheets", "functionGroups", "externalReferences", "definedNames")
            root.insertBefore(el, before.flatMap { children(root, it) }.last().nextSibling)
        }
        calc.setAttribute("fullCalcOnLoad", "1")
        out[path] = serialize(doc)
        // Índice de fórmulas de Excel: si queda apuntando a una que ya no está, Excel dice que el archivo está dañado
        if (out.remove("xl/calcChain.xml") != null) {
            for ((file, tag) in listOf("[Content_Types].xml" to "Override", "xl/_rels/workbook.xml.rels" to "Relationship")) {
                val d = parse(out.getValue(file))
                elements(d, tag).filter { (it.getAttribute("PartName") + it.getAttribute("Target")).endsWith("calcChain.xml") }
                    .forEach { it.parentNode.removeChild(it) }
                out[file] = serialize(d)
            }
        }
    }

    private fun sheetPath(sheet: String): String {
        val path = sheets.firstOrNull { it.first == sheet }?.second ?: throw XlsxFormatException("No hay pestaña $sheet")
        if (path !in entries) throw XlsxFormatException("Excel incompleto: falta la pestaña $sheet")
        return path
    }

    private fun cellValue(c: Element): Any? {
        val v = children(c, "v").firstOrNull()?.textContent
        return when (c.getAttribute("t")) {
            "s" -> v?.toIntOrNull()?.let { shared.getOrNull(it) }
            "b" -> v == "1" || v.equals("true", ignoreCase = true)
            "inlineStr" -> children(c, "is").firstOrNull()?.let(::richText)
            "str", "e", "d" -> v
            else -> v?.toDoubleOrNull()
        }
    }

    /** Busca el hijo con ese índice (fila o columna) o lo crea en su sitio para mantener el orden. */
    private fun childAt(parent: Element, local: String, index: Int, indexOf: (Element) -> Int?, init: (Element) -> Unit): Element {
        var before: Element? = null
        for (el in children(parent, local)) {
            val i = indexOf(el) ?: throw XlsxFormatException("Formato de Excel no soportado (falta la referencia de celda)")
            if (i == index) return el
            if (i > index) { before = el; break }
        }
        val el = parent.ownerDocument.createElementNS(parent.namespaceURI, qualified(parent, local))
        init(el)
        parent.insertBefore(el, before)
        return el
    }

    private companion object {
        const val NOT_XLSX = "El archivo no es un Excel válido (.xlsx)"

        fun parse(bytes: ByteArray): Document {
            val f = DocumentBuilderFactory.newInstance()
            f.isNamespaceAware = true
            f.isExpandEntityReferences = false
            try { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) } catch (_: Exception) {}
            return try {
                f.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
            } catch (e: SAXException) {
                throw XlsxFormatException("El Excel está dañado")
            }
        }

        fun serialize(doc: Document): ByteArray {
            val t = TransformerFactory.newInstance().newTransformer()
            t.setOutputProperty(OutputKeys.ENCODING, "UTF-8")
            val out = ByteArrayOutputStream()
            t.transform(DOMSource(doc), StreamResult(out))
            return out.toByteArray()
        }

        fun zip(entries: Map<String, ByteArray>): ByteArray {
            val out = ByteArrayOutputStream()
            ZipOutputStream(out).use { z ->
                entries.forEach { (name, data) -> z.putNextEntry(ZipEntry(name)); z.write(data); z.closeEntry() }
            }
            return out.toByteArray()
        }

        fun elements(node: Document, local: String): List<Element> = node.getElementsByTagNameNS("*", local).toList()
        fun elements(node: Element, local: String): List<Element> = node.getElementsByTagNameNS("*", local).toList()

        fun org.w3c.dom.NodeList.toList(): List<Element> = (0 until length).map { item(it) as Element }

        fun children(el: Element, local: String): List<Element> {
            val out = mutableListOf<Element>()
            var n = el.firstChild
            while (n != null) {
                if (n is Element && n.localName == local) out += n
                n = n.nextSibling
            }
            return out
        }

        fun qualified(sibling: Element, local: String) = if (sibling.prefix.isNullOrEmpty()) local else "${sibling.prefix}:$local"

        /** Atributo r:id (el prefijo puede variar). */
        fun relId(el: Element): String? {
            val attrs = el.attributes
            for (i in 0 until attrs.length) {
                val a = attrs.item(i)
                if (a.localName == "id" && a.namespaceURI != null) return a.nodeValue
            }
            return null
        }

        /** Texto de <si> o <is>, uniendo los trozos de texto enriquecido y saltando la fonética (rPh). */
        fun richText(el: Element): String =
            elements(el, "t").filter { (it.parentNode as? Element)?.localName in setOf("si", "is", "r") }
                .joinToString("") { it.textContent }

        /** "AB12" → (12, 28) */
        fun parseRef(ref: String): Pair<Int, Int> {
            var col = 0
            var i = 0
            while (i < ref.length && ref[i].isLetter()) {
                col = col * 26 + (ref[i].uppercaseChar() - 'A' + 1); i++
            }
            val row = ref.substring(i).toIntOrNull() ?: throw XlsxFormatException("Referencia de celda rara: $ref")
            return row to col
        }
    }
}

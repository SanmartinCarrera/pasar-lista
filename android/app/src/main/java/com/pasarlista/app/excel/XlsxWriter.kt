package com.pasarlista.app.excel

import com.pasarlista.app.logic.Tab
import com.pasarlista.app.logic.columnLetters
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Quita los caracteres de control que XML no admite (al pegar un nombre puede colarse alguno). */
fun xmlText(s: String): String = s.filter { it >= ' ' || it == '\t' || it == '\n' }

private fun escape(s: String) = xmlText(s).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

private const val HEAD = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>"""
private const val MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
private const val REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
private const val PKG = "http://schemas.openxmlformats.org/package/2006"
private const val TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml"

/** Un .xlsx nuevo: la primera fila en negrita y fija, textos y casillas TRUE/FALSE. */
fun newXlsx(tabs: List<Tab>): ByteArray {
    val files = linkedMapOf(
        "[Content_Types].xml" to """$HEAD<Types xmlns="$PKG/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="$TYPE.sheet.main+xml"/><Override PartName="/xl/styles.xml" ContentType="$TYPE.styles+xml"/>${
            tabs.indices.joinToString("") { """<Override PartName="/xl/worksheets/sheet${it + 1}.xml" ContentType="$TYPE.worksheet+xml"/>""" }
        }</Types>""",
        "_rels/.rels" to """$HEAD<Relationships xmlns="$PKG/relationships"><Relationship Id="rId1" Type="$REL/officeDocument" Target="xl/workbook.xml"/></Relationships>""",
        "xl/workbook.xml" to """$HEAD<workbook xmlns="$MAIN" xmlns:r="$REL"><sheets>${
            tabs.withIndex().joinToString("") { (i, t) -> """<sheet name="${escape(t.title)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>""" }
        }</sheets></workbook>""",
        "xl/_rels/workbook.xml.rels" to """$HEAD<Relationships xmlns="$PKG/relationships">${
            tabs.indices.joinToString("") { """<Relationship Id="rId${it + 1}" Type="$REL/worksheet" Target="worksheets/sheet${it + 1}.xml"/>""" }
        }<Relationship Id="rId${tabs.size + 1}" Type="$REL/styles" Target="styles.xml"/></Relationships>""",
        "xl/styles.xml" to """$HEAD<styleSheet xmlns="$MAIN"><fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><name val="Calibri"/></font></fonts><fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills><borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="2"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/></cellXfs><cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>""",
    )
    tabs.forEachIndexed { i, t -> files["xl/worksheets/sheet${i + 1}.xml"] = sheetXml(t) }
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { z ->
        files.forEach { (name, text) -> z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray()); z.closeEntry() }
    }
    return out.toByteArray()
}

private fun sheetXml(tab: Tab): String {
    val rows = tab.rows.withIndex().joinToString("") { (r, row) ->
        val cells = row.withIndex().joinToString("") { (c, v) ->
            val ref = columnLetters(c + 1) + (r + 1)
            val style = if (r == 0) " s=\"1\"" else ""
            when (v) {
                null, "" -> ""
                is Boolean -> """<c r="$ref"$style t="b"><v>${if (v) 1 else 0}</v></c>"""
                else -> """<c r="$ref"$style t="inlineStr"><is><t xml:space="preserve">${escape(v.toString())}</t></is></c>"""
            }
        }
        """<row r="${r + 1}">$cells</row>"""
    }
    return """$HEAD<worksheet xmlns="$MAIN"><sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews><cols><col min="1" max="1" width="16" customWidth="1"/><col min="2" max="2" width="24" customWidth="1"/></cols><sheetData>$rows</sheetData></worksheet>"""
}

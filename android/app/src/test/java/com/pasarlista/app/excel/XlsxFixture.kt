package com.pasarlista.app.excel

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Construye un .xlsx mínimo pero válido. `sheets`: nombre → filas XML; `sharedSi`: XML interior de cada <si>. */
object XlsxFixture {
    private const val MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
    private const val REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
    const val STYLES = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="$MAIN"><fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FFFFFF00"/></patternFill></fill></fills><cellXfs count="2"><xf fillId="0"/><xf fillId="1" applyFill="1"/></cellXfs></styleSheet>"""

    fun t(s: String) = "<t xml:space=\"preserve\">$s</t>"

    fun build(sheets: List<Pair<String, String>>, sharedSi: List<String>): ByteArray {
        val files = LinkedHashMap<String, String>()
        files["[Content_Types].xml"] = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>${
            sheets.indices.joinToString("") { "<Override PartName=\"/xl/worksheets/sheet${it + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>" }
        }<Override PartName="/xl/sharedStrings.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/></Types>"""
        files["_rels/.rels"] = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="$REL/officeDocument" Target="xl/workbook.xml"/></Relationships>"""
        files["xl/workbook.xml"] = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="$MAIN" xmlns:r="$REL"><sheets>${
            sheets.mapIndexed { i, (name, _) -> "<sheet name=\"$name\" sheetId=\"${i + 1}\" r:id=\"rId${i + 1}\"/>" }.joinToString("")
        }</sheets></workbook>"""
        files["xl/_rels/workbook.xml.rels"] = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">${
            sheets.indices.joinToString("") { "<Relationship Id=\"rId${it + 1}\" Type=\"$REL/worksheet\" Target=\"worksheets/sheet${it + 1}.xml\"/>" }
        }<Relationship Id="rIdS" Type="$REL/sharedStrings" Target="sharedStrings.xml"/><Relationship Id="rIdT" Type="$REL/styles" Target="styles.xml"/></Relationships>"""
        sheets.forEachIndexed { i, (_, rows) ->
            files["xl/worksheets/sheet${i + 1}.xml"] = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="$MAIN"><sheetData>$rows</sheetData></worksheet>"""
        }
        files["xl/sharedStrings.xml"] = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<sst xmlns="$MAIN" count="${sharedSi.size}" uniqueCount="${sharedSi.size}">${sharedSi.joinToString("") { "<si>$it</si>" }}</sst>"""
        files["xl/styles.xml"] = STYLES

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            files.forEach { (name, text) ->
                z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray(Charsets.UTF_8)); z.closeEntry()
            }
        }
        return out.toByteArray()
    }
}

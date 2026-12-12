package com.sorteragent.app.core

import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Minimal hand-written .xlsx (SpreadsheetML) writer: several sheets, bold header row, wrapped text,
 * column widths, frozen header and auto-filter. Opens in Excel, LibreOffice, Google Sheets and WPS.
 */
class XlsxWriter(private val author: String = "Sorter Agent") {
    class Sheet(val name: String, val headers: List<String>, val widths: List<Double>) {
        val rows = ArrayList<List<Any?>>()
        fun row(vararg cells: Any?) { rows.add(cells.toList()) }
    }

    private val sheets = ArrayList<Sheet>()
    fun sheet(name: String, headers: List<String>, widths: List<Double> = headers.map { 18.0 }): Sheet =
        Sheet(safeName(name), headers, widths).also { sheets.add(it) }

    private fun safeName(n: String) = n.replace(Regex("[\\\\/?*\\[\\]:]"), " ").take(31).ifBlank { "Sheet" }

    private fun esc(s: String) = buildString(s.length) {
        for (c in s) when {
            c == '&' -> append("&amp;"); c == '<' -> append("&lt;"); c == '>' -> append("&gt;"); c == '"' -> append("&quot;")
            c.code < 0x20 && c != '\t' && c != '\n' && c != '\r' -> {}
            else -> append(c)
        }
    }

    private fun col(i: Int): String { var n = i + 1; val sb = StringBuilder(); while (n > 0) { val r = (n - 1) % 26; sb.insert(0, ('A' + r)); n = (n - 1) / 26 }; return sb.toString() }

    private fun sheetXml(s: Sheet): String {
        val sb = StringBuilder()
        val lastCol = col((s.headers.size - 1).coerceAtLeast(0))
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        sb.append("""<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews><sheetFormatPr defaultRowHeight="15"/><cols>""")
        s.headers.indices.forEach { i -> sb.append("""<col min="${i + 1}" max="${i + 1}" width="${s.widths.getOrElse(i) { 18.0 }}" customWidth="1"/>""") }
        sb.append("</cols><sheetData>")
        (listOf<List<Any?>>(s.headers) + s.rows).forEachIndexed { r, cells ->
            sb.append("<row r=\"${r + 1}\">")
            cells.forEachIndexed { c, v ->
                val ref = "${col(c)}${r + 1}"; val st = if (r == 0) 1 else 2
                when (v) {
                    null -> sb.append("<c r=\"$ref\" s=\"$st\"/>")
                    is Number -> sb.append("<c r=\"$ref\" s=\"$st\"><v>$v</v></c>")
                    else -> sb.append("<c r=\"$ref\" s=\"$st\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${esc(v.toString().take(32000))}</t></is></c>")
                }
            }
            sb.append("</row>")
        }
        sb.append("</sheetData>")
        if (s.rows.isNotEmpty()) sb.append("<autoFilter ref=\"A1:$lastCol${s.rows.size + 1}\"/>")
        sb.append("""<pageMargins left="0.5" right="0.5" top="0.75" bottom="0.75" header="0.3" footer="0.3"/><pageSetup orientation="landscape"/></worksheet>""")
        return sb.toString()
    }

    private val stylesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><fonts count="2"><font><sz val="10"/><name val="Roboto"/><family val="2"/></font><font><b/><sz val="10"/><color rgb="FF1A237E"/><name val="Roboto"/><family val="2"/></font></fonts><fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FFDDE1FF"/><bgColor indexed="64"/></patternFill></fill></fills><borders count="2"><border><left/><right/><top/><bottom/><diagonal/></border><border><left style="thin"><color rgb="FFB0B7D9"/></left><right style="thin"><color rgb="FFB0B7D9"/></right><top style="thin"><color rgb="FFB0B7D9"/></top><bottom style="thin"><color rgb="FFB0B7D9"/></bottom><diagonal/></border></borders><cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="3"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/><xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf><xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf></cellXfs><cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>"""

    fun write(out: OutputStream, title: String = "Sorting Report") {
        if (sheets.isEmpty()) sheet("Sheet1", listOf(""))
        val now = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date())
        val parts = LinkedHashMap<String, String>()
        parts["[Content_Types].xml"] = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""" +
            sheets.indices.joinToString("") { """<Override PartName="/xl/worksheets/sheet${it + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""" } +
            """<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/><Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/></Types>"""
        parts["_rels/.rels"] = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/><Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties" Target="docProps/app.xml"/></Relationships>"""
        parts["xl/workbook.xml"] = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><bookViews><workbookView/></bookViews><sheets>""" +
            sheets.mapIndexed { i, s -> """<sheet name="${esc(s.name)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>""" }.joinToString("") + "</sheets>" +
            (sheets.mapIndexedNotNull { i, s -> if (s.rows.isEmpty()) null else """<definedName name="_xlnm._FilterDatabase" localSheetId="$i" hidden="1">'${esc(s.name.replace("'", "''"))}'!${'$'}A${'$'}1:${'$'}${col(s.headers.size - 1)}${'$'}${s.rows.size + 1}</definedName>""" }
                .let { if (it.isEmpty()) "" else "<definedNames>${it.joinToString("")}</definedNames>" }) + "</workbook>"
        parts["xl/_rels/workbook.xml.rels"] = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            sheets.indices.joinToString("") { """<Relationship Id="rId${it + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${it + 1}.xml"/>""" } +
            """<Relationship Id="rId${sheets.size + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>"""
        parts["xl/styles.xml"] = stylesXml
        sheets.forEachIndexed { i, s -> parts["xl/worksheets/sheet${i + 1}.xml"] = sheetXml(s) }
        parts["docProps/core.xml"] = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"><dc:title>${esc(title)}</dc:title><dc:creator>${esc(author)}</dc:creator><cp:lastModifiedBy>${esc(author)}</cp:lastModifiedBy><dcterms:created xsi:type="dcterms:W3CDTF">$now</dcterms:created><dcterms:modified xsi:type="dcterms:W3CDTF">$now</dcterms:modified></cp:coreProperties>"""
        parts["docProps/app.xml"] = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties"><Application>Sorter Agent</Application></Properties>"""
        ZipOutputStream(out).use { zip -> for ((n, x) in parts) { zip.putNextEntry(ZipEntry(n)); zip.write(x.toByteArray(Charsets.UTF_8)); zip.closeEntry() } }
    }
}

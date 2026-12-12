package com.sorteragent.app.core

import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Minimal hand-written .docx (WordprocessingML) writer. Text only, Roboto everywhere.
 * Replaces Apache POI (~10 MB) with ~150 lines.
 */
class DocxWriter(private val font: String = "Roboto", private val author: String = "Sorter Agent") {

    private val body = StringBuilder()

    data class Run(val text: String, val bold: Boolean = false, val italic: Boolean = false, val sizeHalfPt: Int? = null, val color: String? = null)

    private fun esc(s: String) = buildString(s.length) {
        for (c in s) when {
            c == '&' -> append("&amp;"); c == '<' -> append("&lt;"); c == '>' -> append("&gt;")
            c == '"' -> append("&quot;")
            // strip XML-illegal control chars
            c.code < 0x20 && c != '\t' && c != '\n' && c != '\r' -> {}
            else -> append(c)
        }
    }

    private fun rPr(r: Run) = buildString {
        append("<w:rPr><w:rFonts w:ascii=\"$font\" w:hAnsi=\"$font\" w:cs=\"$font\" w:eastAsia=\"$font\"/>")
        if (r.bold) append("<w:b/>")
        if (r.italic) append("<w:i/>")
        r.color?.let { append("<w:color w:val=\"$it\"/>") }
        r.sizeHalfPt?.let { append("<w:sz w:val=\"$it\"/><w:szCs w:val=\"$it\"/>") }
        append("</w:rPr>")
    }

    fun paragraph(runs: List<Run>, style: String? = null, indentTwips: Int = 0, spacingAfter: Int? = null): DocxWriter {
        body.append("<w:p>")
        if (style != null || indentTwips > 0 || spacingAfter != null) {
            body.append("<w:pPr>")
            style?.let { body.append("<w:pStyle w:val=\"$it\"/>") }
            spacingAfter?.let { body.append("<w:spacing w:after=\"$it\"/>") }
            if (indentTwips > 0) body.append("<w:ind w:left=\"$indentTwips\"/>")
            body.append("</w:pPr>")
        }
        for (r in runs) {
            body.append("<w:r>").append(rPr(r))
            r.text.split('\n').forEachIndexed { i, part ->
                if (i > 0) body.append("<w:br/>")
                body.append("<w:t xml:space=\"preserve\">").append(esc(part)).append("</w:t>")
            }
            body.append("</w:r>")
        }
        body.append("</w:p>")
        return this
    }

    fun title(t: String) = paragraph(listOf(Run(t)), "Title")
    fun h1(t: String) = paragraph(listOf(Run(t)), "Heading1")
    fun h2(t: String) = paragraph(listOf(Run(t)), "Heading2")
    fun text(t: String, bold: Boolean = false, italic: Boolean = false) = paragraph(listOf(Run(t, bold, italic)))
    fun labeled(label: String, value: String, indent: Int = 0) =
        paragraph(listOf(Run("$label: ", bold = true), Run(value)), indentTwips = indent, spacingAfter = 20)
    fun bullet(t: String, indent: Int = 360) = paragraph(listOf(Run("•  $t")), indentTwips = indent, spacingAfter = 20)
    /** Simple bordered table; first row bold with a light header fill. Widths in twips (page text width ~9638). */
    fun table(headers: List<String>, rows: List<List<String>>, widths: List<Int>? = null): DocxWriter {
        val w = widths ?: List(headers.size) { 9638 / headers.size.coerceAtLeast(1) }
        body.append("<w:tbl><w:tblPr><w:tblW w:w=\"0\" w:type=\"auto\"/><w:tblBorders>")
        for (b in listOf("top", "left", "bottom", "right", "insideH", "insideV"))
            body.append("<w:$b w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"B0B7D9\"/>")
        body.append("</w:tblBorders><w:tblCellMar><w:left w:w=\"80\" w:type=\"dxa\"/><w:right w:w=\"80\" w:type=\"dxa\"/></w:tblCellMar></w:tblPr><w:tblGrid>")
        w.forEach { body.append("<w:gridCol w:w=\"$it\"/>") }
        body.append("</w:tblGrid>")
        (listOf(headers) + rows).forEachIndexed { ri, row ->
            body.append("<w:tr>")
            row.forEachIndexed { ci, cell ->
                body.append("<w:tc><w:tcPr><w:tcW w:w=\"${w.getOrElse(ci) { 1500 }}\" w:type=\"dxa\"/>")
                if (ri == 0) body.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"DDE1FF\"/>")
                body.append("</w:tcPr>")
                paragraph(listOf(Run(cell, bold = ri == 0, sizeHalfPt = 18)), spacingAfter = 0)
                body.append("</w:tc>")
            }
            body.append("</w:tr>")
        }
        body.append("</w:tbl>")
        return paragraph(listOf(Run("")), spacingAfter = 60)
    }

    fun separator() = paragraph(listOf(Run("")), spacingAfter = 60)

    private fun styles() = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
<w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii="$font" w:hAnsi="$font" w:cs="$font" w:eastAsia="$font"/><w:sz w:val="21"/><w:szCs w:val="21"/><w:lang w:val="en-US"/></w:rPr></w:rPrDefault>
<w:pPrDefault><w:pPr><w:spacing w:after="80" w:line="264" w:lineRule="auto"/></w:pPr></w:pPrDefault></w:docDefaults>
<w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/><w:qFormat/><w:rPr><w:rFonts w:ascii="$font" w:hAnsi="$font" w:cs="$font" w:eastAsia="$font"/></w:rPr></w:style>
<w:style w:type="paragraph" w:styleId="Title"><w:name w:val="Title"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:qFormat/><w:pPr><w:spacing w:after="120"/></w:pPr><w:rPr><w:rFonts w:ascii="$font" w:hAnsi="$font" w:cs="$font" w:eastAsia="$font"/><w:b/><w:color w:val="1A237E"/><w:sz w:val="44"/><w:szCs w:val="44"/></w:rPr></w:style>
<w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:qFormat/><w:pPr><w:keepNext/><w:spacing w:before="280" w:after="100"/><w:outlineLvl w:val="0"/></w:pPr><w:rPr><w:rFonts w:ascii="$font" w:hAnsi="$font" w:cs="$font" w:eastAsia="$font"/><w:b/><w:color w:val="283593"/><w:sz w:val="32"/><w:szCs w:val="32"/></w:rPr></w:style>
<w:style w:type="paragraph" w:styleId="Heading2"><w:name w:val="heading 2"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:qFormat/><w:pPr><w:keepNext/><w:spacing w:before="180" w:after="60"/><w:outlineLvl w:val="1"/></w:pPr><w:rPr><w:rFonts w:ascii="$font" w:hAnsi="$font" w:cs="$font" w:eastAsia="$font"/><w:b/><w:color w:val="3949AB"/><w:sz w:val="25"/><w:szCs w:val="25"/></w:rPr></w:style>
</w:styles>"""

    private fun document() = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><w:body>$body<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1134" w:right="1134" w:bottom="1134" w:left="1134" w:header="708" w:footer="708" w:gutter="0"/></w:sectPr></w:body></w:document>"""

    fun write(out: OutputStream, title: String = "Screenshot Report") {
        val now = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date())
        val parts = linkedMapOf(
            "[Content_Types].xml" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/><Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/><Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/><Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/></Types>""",
            "_rels/.rels" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/><Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties" Target="docProps/app.xml"/></Relationships>""",
            "word/_rels/document.xml.rels" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>""",
            "word/document.xml" to document(),
            "word/styles.xml" to styles(),
            "docProps/core.xml" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"><dc:title>${esc(title)}</dc:title><dc:creator>${esc(author)}</dc:creator><cp:lastModifiedBy>${esc(author)}</cp:lastModifiedBy><dcterms:created xsi:type="dcterms:W3CDTF">$now</dcterms:created><dcterms:modified xsi:type="dcterms:W3CDTF">$now</dcterms:modified></cp:coreProperties>""",
            "docProps/app.xml" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties"><Application>Sorter Agent</Application><Company>${esc(author)}</Company></Properties>""",
        )
        ZipOutputStream(out).use { zip ->
            for ((name, xml) in parts) {
                zip.putNextEntry(ZipEntry(name)); zip.write(xml.toByteArray(Charsets.UTF_8)); zip.closeEntry()
            }
        }
    }
}

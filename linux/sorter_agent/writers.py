"""Dependency-free .xlsx and .docx writers (same output as the Android app). Roboto font throughout."""
from __future__ import annotations

import datetime as _dt
import zipfile
from xml.sax.saxutils import escape as _esc


def esc(s) -> str:
    s = "" if s is None else str(s)
    s = "".join(c for c in s if c in "\t\n\r" or ord(c) >= 0x20)
    return _esc(s, {'"': "&quot;"})


def _now_iso():
    return _dt.datetime.now(_dt.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


class Xlsx:
    def __init__(self, author="Sorter Agent"):
        self.author, self.sheets = author, []

    def sheet(self, name, headers, widths=None):
        import re
        sh = {"name": (re.sub(r"[\\/?*\[\]:]", " ", name)[:31] or "Sheet"), "headers": headers,
              "widths": widths or [18] * len(headers), "rows": []}
        self.sheets.append(sh)
        return sh["rows"]

    @staticmethod
    def col(i):
        n, s = i + 1, ""
        while n:
            n, r = divmod(n - 1, 26)
            s = chr(65 + r) + s
        return s

    def _sheet_xml(self, sh):
        out = ['<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">'
               '<sheetViews><sheetView workbookViewId="0"><pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews><sheetFormatPr defaultRowHeight="15"/><cols>']
        for i, w in enumerate(sh["widths"]):
            out.append(f'<col min="{i + 1}" max="{i + 1}" width="{w}" customWidth="1"/>')
        out.append("</cols><sheetData>")
        for r, cells in enumerate([sh["headers"]] + sh["rows"]):
            out.append(f'<row r="{r + 1}">')
            for c, v in enumerate(cells):
                ref, st = f"{self.col(c)}{r + 1}", 1 if r == 0 else 2
                if v is None:
                    out.append(f'<c r="{ref}" s="{st}"/>')
                elif isinstance(v, (int, float)) and not isinstance(v, bool):
                    out.append(f'<c r="{ref}" s="{st}"><v>{v}</v></c>')
                else:
                    out.append(f'<c r="{ref}" s="{st}" t="inlineStr"><is><t xml:space="preserve">{esc(str(v)[:32000])}</t></is></c>')
            out.append("</row>")
        out.append("</sheetData>")
        if sh["rows"]:
            out.append(f'<autoFilter ref="A1:{self.col(len(sh["headers"]) - 1)}{len(sh["rows"]) + 1}"/>')
        out.append('<pageMargins left="0.5" right="0.5" top="0.75" bottom="0.75" header="0.3" footer="0.3"/><pageSetup orientation="landscape"/></worksheet>')
        return "".join(out)

    STYLES = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?><styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><fonts count="2"><font><sz val="10"/><name val="Roboto"/><family val="2"/></font><font><b/><sz val="10"/><color rgb="FF1A237E"/><name val="Roboto"/><family val="2"/></font></fonts>'
              '<fills count="3"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill><fill><patternFill patternType="solid"><fgColor rgb="FFDDE1FF"/><bgColor indexed="64"/></patternFill></fill></fills>'
              '<borders count="2"><border><left/><right/><top/><bottom/><diagonal/></border><border><left style="thin"><color rgb="FFB0B7D9"/></left><right style="thin"><color rgb="FFB0B7D9"/></right><top style="thin"><color rgb="FFB0B7D9"/></top><bottom style="thin"><color rgb="FFB0B7D9"/></bottom><diagonal/></border></borders>'
              '<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs><cellXfs count="3"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>'
              '<xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf>'
              '<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf></cellXfs><cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles></styleSheet>')

    def save(self, path, title="Sorting Report"):
        if not self.sheets:
            self.sheet("Sheet1", [""])
        n = len(self.sheets)
        parts = {
            "[Content_Types].xml": '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>'
            + "".join(f'<Override PartName="/xl/worksheets/sheet{i + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>' for i in range(n))
            + '<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/><Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/></Types>',
            "_rels/.rels": '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/><Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties" Target="docProps/app.xml"/></Relationships>',
            "xl/workbook.xml": '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><bookViews><workbookView/></bookViews><sheets>'
            + "".join(f'<sheet name="{esc(s["name"])}" sheetId="{i + 1}" r:id="rId{i + 1}"/>' for i, s in enumerate(self.sheets)) + "</sheets>"
            + (lambda dn: f"<definedNames>{dn}</definedNames>" if dn else "")("".join(
                f'<definedName name="_xlnm._FilterDatabase" localSheetId="{i}" hidden="1">\'{esc(s["name"].replace(chr(39), chr(39) * 2))}\'!$A$1:${self.col(len(s["headers"]) - 1)}${len(s["rows"]) + 1}</definedName>'
                for i, s in enumerate(self.sheets) if s["rows"])) + "</workbook>",
            "xl/_rels/workbook.xml.rels": '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
            + "".join(f'<Relationship Id="rId{i + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet{i + 1}.xml"/>' for i in range(n))
            + f'<Relationship Id="rId{n + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>',
            "xl/styles.xml": self.STYLES,
            "docProps/core.xml": f'<?xml version="1.0" encoding="UTF-8" standalone="yes"?><cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"><dc:title>{esc(title)}</dc:title><dc:creator>{esc(self.author)}</dc:creator><cp:lastModifiedBy>{esc(self.author)}</cp:lastModifiedBy><dcterms:created xsi:type="dcterms:W3CDTF">{_now_iso()}</dcterms:created><dcterms:modified xsi:type="dcterms:W3CDTF">{_now_iso()}</dcterms:modified></cp:coreProperties>',
            "docProps/app.xml": '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties"><Application>Sorter Agent</Application></Properties>',
        }
        for i, s in enumerate(self.sheets):
            parts[f"xl/worksheets/sheet{i + 1}.xml"] = self._sheet_xml(s)
        _zip(path, parts)


def _zip(path, parts):
    with zipfile.ZipFile(path, "w", zipfile.ZIP_DEFLATED) as z:
        for name, xml in parts.items():
            z.writestr(name, xml.encode("utf-8"))


class Docx:
    def __init__(self, font="Roboto", author="Sorter Agent"):
        self.font, self.author, self.body = font, author, []

    def _rpr(self, bold=False, italic=False, size=None, color=None):
        f = self.font
        s = f'<w:rPr><w:rFonts w:ascii="{f}" w:hAnsi="{f}" w:cs="{f}" w:eastAsia="{f}"/>'
        s += "<w:b/>" if bold else ""
        s += "<w:i/>" if italic else ""
        s += f'<w:color w:val="{color}"/>' if color else ""
        s += f'<w:sz w:val="{size}"/><w:szCs w:val="{size}"/>' if size else ""
        return s + "</w:rPr>"

    def para(self, runs, style=None, indent=0, after=None):
        b = ["<w:p>"]
        if style or indent or after is not None:
            b.append("<w:pPr>")
            if style:
                b.append(f'<w:pStyle w:val="{style}"/>')
            if after is not None:
                b.append(f'<w:spacing w:after="{after}"/>')
            if indent:
                b.append(f'<w:ind w:left="{indent}"/>')
            b.append("</w:pPr>")
        for r in runs:
            text, kw = (r, {}) if isinstance(r, str) else (r[0], r[1])
            b.append("<w:r>" + self._rpr(**kw))
            for i, part in enumerate(str(text).split("\n")):
                if i:
                    b.append("<w:br/>")
                b.append(f'<w:t xml:space="preserve">{esc(part)}</w:t>')
            b.append("</w:r>")
        b.append("</w:p>")
        self.body.append("".join(b))
        return self

    def title(self, t): return self.para([t], "Title")
    def h1(self, t): return self.para([t], "Heading1")
    def h2(self, t): return self.para([t], "Heading2")
    def text(self, t, bold=False, italic=False): return self.para([(t, {"bold": bold, "italic": italic})])
    def labeled(self, k, v, indent=0): return self.para([(f"{k}: ", {"bold": True}), str(v)], indent=indent, after=20)
    def bullet(self, t, indent=360): return self.para([f"•  {t}"], indent=indent, after=20)

    def table(self, headers, rows, widths=None):
        w = widths or [9638 // max(len(headers), 1)] * len(headers)
        b = ['<w:tbl><w:tblPr><w:tblW w:w="0" w:type="auto"/><w:tblBorders>']
        for e in ("top", "left", "bottom", "right", "insideH", "insideV"):
            b.append(f'<w:{e} w:val="single" w:sz="4" w:space="0" w:color="B0B7D9"/>')
        b.append('</w:tblBorders><w:tblCellMar><w:left w:w="80" w:type="dxa"/><w:right w:w="80" w:type="dxa"/></w:tblCellMar></w:tblPr><w:tblGrid>')
        b += [f'<w:gridCol w:w="{x}"/>' for x in w]
        b.append("</w:tblGrid>")
        self.body.append("".join(b))
        for ri, row in enumerate([headers] + rows):
            self.body.append("<w:tr>")
            for ci, cell in enumerate(row):
                shd = '<w:shd w:val="clear" w:color="auto" w:fill="DDE1FF"/>' if ri == 0 else ""
                self.body.append(f'<w:tc><w:tcPr><w:tcW w:w="{w[ci] if ci < len(w) else 1500}" w:type="dxa"/>{shd}</w:tcPr>')
                self.para([(cell, {"bold": ri == 0, "size": 18})], after=0)
                self.body.append("</w:tc>")
            self.body.append("</w:tr>")
        self.body.append("</w:tbl>")
        return self.para([""], after=60)

    def save(self, path, title="Report"):
        f = self.font
        rf = f'<w:rFonts w:ascii="{f}" w:hAnsi="{f}" w:cs="{f}" w:eastAsia="{f}"/>'
        styles = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?><w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">'
                  f'<w:docDefaults><w:rPrDefault><w:rPr>{rf}<w:sz w:val="21"/><w:szCs w:val="21"/><w:lang w:val="en-US"/></w:rPr></w:rPrDefault><w:pPrDefault><w:pPr><w:spacing w:after="80" w:line="264" w:lineRule="auto"/></w:pPr></w:pPrDefault></w:docDefaults>'
                  f'<w:style w:type="paragraph" w:default="1" w:styleId="Normal"><w:name w:val="Normal"/><w:qFormat/><w:rPr>{rf}</w:rPr></w:style>'
                  f'<w:style w:type="paragraph" w:styleId="Title"><w:name w:val="Title"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:qFormat/><w:pPr><w:spacing w:after="120"/></w:pPr><w:rPr>{rf}<w:b/><w:color w:val="1A237E"/><w:sz w:val="44"/><w:szCs w:val="44"/></w:rPr></w:style>'
                  f'<w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:qFormat/><w:pPr><w:keepNext/><w:spacing w:before="280" w:after="100"/><w:outlineLvl w:val="0"/></w:pPr><w:rPr>{rf}<w:b/><w:color w:val="283593"/><w:sz w:val="32"/><w:szCs w:val="32"/></w:rPr></w:style>'
                  f'<w:style w:type="paragraph" w:styleId="Heading2"><w:name w:val="heading 2"/><w:basedOn w:val="Normal"/><w:next w:val="Normal"/><w:qFormat/><w:pPr><w:keepNext/><w:spacing w:before="180" w:after="60"/><w:outlineLvl w:val="1"/></w:pPr><w:rPr>{rf}<w:b/><w:color w:val="3949AB"/><w:sz w:val="25"/><w:szCs w:val="25"/></w:rPr></w:style></w:styles>')
        doc = ('<?xml version="1.0" encoding="UTF-8" standalone="yes"?><w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><w:body>'
               + "".join(self.body) + '<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1134" w:right="1134" w:bottom="1134" w:left="1134" w:header="708" w:footer="708" w:gutter="0"/></w:sectPr></w:body></w:document>')
        parts = {
            "[Content_Types].xml": '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/><Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/><Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/><Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/></Types>',
            "_rels/.rels": '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/><Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties" Target="docProps/app.xml"/></Relationships>',
            "word/_rels/document.xml.rels": '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>',
            "word/document.xml": doc, "word/styles.xml": styles,
            "docProps/core.xml": f'<?xml version="1.0" encoding="UTF-8" standalone="yes"?><cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"><dc:title>{esc(title)}</dc:title><dc:creator>{esc(self.author)}</dc:creator><cp:lastModifiedBy>{esc(self.author)}</cp:lastModifiedBy><dcterms:created xsi:type="dcterms:W3CDTF">{_now_iso()}</dcterms:created><dcterms:modified xsi:type="dcterms:W3CDTF">{_now_iso()}</dcterms:modified></cp:coreProperties>',
            "docProps/app.xml": '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties"><Application>Sorter Agent</Application></Properties>',
        }
        _zip(path, parts)

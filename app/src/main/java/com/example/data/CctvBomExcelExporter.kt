package com.example.data

import com.example.model.CableRoutingMode
import com.example.model.CctvProject
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.roundToInt

object CctvBomExcelExporter {

    const val XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    /**
     * Generates a valid two-sheet OOXML (.xlsx) workbook containing:
     * - Sheet 1: المقايسة وطلب المشتريات التقريبية + ملخص الموقع
     * - Sheet 2: تفاصيل أطوال السلك والعدسات لكل كاميرا بالمتر
     */
    fun buildBomXlsx(
        project: CctvProject,
        routingMode: CableRoutingMode
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            fun putText(path: String, xml: String) {
                zos.putNextEntry(ZipEntry(path))
                zos.write(xml.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
            }

            putText(
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>"""
            )

            putText(
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""
            )

            putText(
                "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="المشتريات التقريبية" sheetId="1" r:id="rId1"/>
    <sheet name="الكاميرات والأسلاك" sheetId="2" r:id="rId2"/>
  </sheets>
</workbook>"""
            )

            putText(
                "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
  <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""
            )

            putText(
                "xl/styles.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="3">
    <font><sz val="11"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
    <font><b/><sz val="12"/><color rgb="FF0D47A1"/><name val="Calibri"/></font>
  </fonts>
  <fills count="4">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF0D47A1"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFE3F2FD"/></patternFill></fill>
  </fills>
  <borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
  <cellXfs count="3">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/>
    <xf numFmtId="0" fontId="2" fillId="3" borderId="0" xfId="0" applyFont="1" applyFill="1"/>
  </cellXfs>
</styleSheet>"""
            )

            // Sheet 1: Summary + Estimated Purchasing List (BOM)
            val s1 = StringBuilder()
            s1.appendLine("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            s1.appendLine("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")

            fun addTextRow(sb: StringBuilder, rowNum: Int, cols: List<String>, style: Int = 0) {
                sb.append("<row r=\"$rowNum\">")
                cols.forEachIndexed { idx, value ->
                    val colLetter = ('A' + idx)
                    val sAttr = if (style > 0) " s=\"$style\"" else ""
                    sb.append("<c r=\"$colLetter$rowNum\"$sAttr t=\"inlineStr\"><is><t>${escapeXml(value)}</t></is></c>")
                }
                sb.appendLine("</row>")
            }

            addTextRow(s1, 1, listOf("مقايسة وطلب المشتريات التقريبية (CCTV)", project.siteName.ifBlank { "مشروع كاميرات" }, project.spaceType), style = 2)
            addTextRow(
                s1,
                2,
                listOf(
                    "الأبعاد: ${project.roomWidthMeters}م × ${project.roomLengthMeters}م",
                    "ارتفاع السقف: ${project.ceilingHeightMeters}م",
                    "عدد الكاميرات: ${project.cameras.size}",
                    "إجمالي السلك (${project.cableType}): ${project.totalCableMeters} م",
                    "التمديد: ${routingMode.tagSuffix}"
                )
            )
            addTextRow(s1, 4, listOf("م", "الصنف المطلوب شراؤه", "الفئة", "الكمية المقدرة", "الوحدة", "ملاحظات التنفيذ"), style = 1)

            project.materials.forEachIndexed { index, mat ->
                val rowNum = index + 5
                s1.append("<row r=\"$rowNum\">")
                s1.append("<c r=\"A$rowNum\"><v>${index + 1}</v></c>")
                s1.append("<c r=\"B$rowNum\" t=\"inlineStr\"><is><t>${escapeXml(mat.name)}</t></is></c>")
                s1.append("<c r=\"C$rowNum\" t=\"inlineStr\"><is><t>${escapeXml(mat.category)}</t></is></c>")
                s1.append("<c r=\"D$rowNum\"><v>${mat.quantity}</v></c>")
                s1.append("<c r=\"E$rowNum\" t=\"inlineStr\"><is><t>${escapeXml(mat.unit)}</t></is></c>")
                val note = if (mat.category.contains("كابل")) "شامل 8% هالك وتمديد ${routingMode.tagSuffix}" else "تقدير فني حسب المخطط"
                s1.append("<c r=\"F$rowNum\" t=\"inlineStr\"><is><t>${escapeXml(note)}</t></is></c>")
                s1.appendLine("</row>")
            }

            val rollsEstimate = ((project.totalCableMeters / 100.0) * 10.0).roundToInt() / 10.0
            val footerRow = project.materials.size + 6
            addTextRow(
                s1,
                footerRow,
                listOf("ملخص الكابلات:", "إجمالي السلك بالهالك", "${project.totalCableMeters} متر", "ما يعادل تقريباً", "$rollsEstimate لفة (100م)"),
                style = 2
            )

            s1.appendLine("</sheetData></worksheet>")
            putText("xl/worksheets/sheet1.xml", s1.toString())

            // Sheet 2: Camera Breakdown
            val s2 = StringBuilder()
            s2.appendLine("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            s2.appendLine("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
            addTextRow(s2, 1, listOf("كود", "وصف الكاميرا", "النوع", "العدسة (mm)", "زاوية الرؤية", "ارتفاع التركيب (م)", "طول السلك من DVR (م)", "الموقع X (م)", "الموقع Y (م)"), style = 1)
            project.cameras.forEachIndexed { idx, cam ->
                val rowNum = idx + 2
                val xm = ((cam.xNorm * project.roomWidthMeters) * 10.0).roundToInt() / 10.0
                val ym = ((cam.yNorm * project.roomLengthMeters) * 10.0).roundToInt() / 10.0
                s2.append("<row r=\"$rowNum\">")
                s2.append("<c r=\"A$rowNum\" t=\"inlineStr\"><is><t>C${idx + 1}</t></is></c>")
                s2.append("<c r=\"B$rowNum\" t=\"inlineStr\"><is><t>${escapeXml(cam.label)}</t></is></c>")
                s2.append("<c r=\"C$rowNum\" t=\"inlineStr\"><is><t>${escapeXml(cam.cameraType)}</t></is></c>")
                s2.append("<c r=\"D$rowNum\"><v>${cam.lensMm}</v></c>")
                s2.append("<c r=\"E$rowNum\"><v>${cam.fovDeg.toInt()}</v></c>")
                s2.append("<c r=\"F$rowNum\"><v>${cam.mountHeightMeters}</v></c>")
                s2.append("<c r=\"G$rowNum\"><v>${cam.cableMeters}</v></c>")
                s2.append("<c r=\"H$rowNum\"><v>$xm</v></c>")
                s2.append("<c r=\"I$rowNum\"><v>$ym</v></c>")
                s2.appendLine("</row>")
            }
            s2.appendLine("</sheetData></worksheet>")
            putText("xl/worksheets/sheet2.xml", s2.toString())
        }
        return baos.toByteArray()
    }

    private fun escapeXml(s: String): String =
        s.replace("&", "&amp;")
            .replace("\"", "&quot;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
}

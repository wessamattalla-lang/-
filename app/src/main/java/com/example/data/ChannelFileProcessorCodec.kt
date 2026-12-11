package com.example.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Xml
import com.example.model.ReceiverProcessor
import com.example.model.SatChannel
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ParsedChannelFile(
    val detectedProcessor: ReceiverProcessor,
    val channels: List<SatChannel>,
    val parseSummary: String
)

object ChannelFileProcessorCodec {

    private val FREQ_PATTERN = Regex("\\b(1[0-2][0-9]{3}|3[4-9][0-9]{2}|4[0-2][0-9]{2})\\b")
    private val SR_PATTERN = Regex("\\b([1-4][0-9]{4}|[2-9][0-9]{3})\\b")
    private val COMMON_SR = setOf(27500, 30000, 22000, 29900, 29500, 28000, 26000, 15000, 12500, 10000, 5000, 4444, 3333)

    /**
     * Parses any uploaded channel list file:
     * - Excel .xlsx (real OOXML ZIP reader)
     * - CSV / TSV / M3U / .xls XML or text (UTF-8 & Windows-1256 Arabic)
     * - SQLite .db receiver channel databases
     * - Enigma2 / HiSilicon .xml / lamedb
     * - Binary receiver dumps (.bin, .udf, .sdx, .abs) for Sunplus, GX, ALi, Montage, Novatek, Avalink
     */
    fun parseBytes(
        bytes: ByteArray,
        fileName: String,
        fallbackProcessor: ReceiverProcessor,
        context: Context? = null
    ): ParsedChannelFile {
        val lowerName = fileName.lowercase()
        val isZipPk = bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()
        val isSqlite = bytes.size >= 16 &&
            bytes.copyOfRange(0, 15).toString(StandardCharsets.US_ASCII) == "SQLite format 3"

        val headerAscii = bytes.take(128).toByteArray().toString(StandardCharsets.UTF_8)
        val detected = detectProcessor(headerAscii, lowerName, isZipPk, isSqlite, fallbackProcessor)

        // 1. Excel .xlsx (ZIP archive containing xl/worksheets/sheet*.xml)
        if (isZipPk || lowerName.endsWith(".xlsx")) {
            val xlsxChannels = parseXlsxBytes(bytes)
            if (xlsxChannels.isNotEmpty()) {
                return ParsedChannelFile(
                    ReceiverProcessor.EXCEL_XLSX,
                    xlsxChannels,
                    "تم استيراد ${xlsxChannels.size} قناة من ملف إكسيل (.xlsx)"
                )
            }
        }

        // 2. SQLite .db receiver database (HiSilicon / Android / some Sunplus & GX DB dumps)
        if (isSqlite && context != null) {
            val dbChannels = parseSqliteDatabase(bytes, context)
            if (dbChannels.isNotEmpty()) {
                return ParsedChannelFile(
                    detected,
                    dbChannels,
                    "تم قراءة ${dbChannels.size} قناة من قاعدة بيانات الرسيفر (.db)"
                )
            }
        }

        // Decode text carefully supporting UTF-8, UTF-16LE, and Windows-1256 Arabic
        val fullText = decodeBestText(bytes)

        // 3. Structured CamSat format (round-trip lossless)
        if (fullText.contains("CAMSAT_CH_V1")) {
            val parsed = parseCamSatStructured(fullText)
            if (parsed.isNotEmpty()) {
                return ParsedChannelFile(
                    detected,
                    parsed,
                    "تم قراءة ${parsed.size} قناة من ملف ${detected.displayNameAr}"
                )
            }
        }

        // 4. XML (Enigma2 / HiSilicon / Excel SpreadsheetML 2003 XML)
        if (fullText.contains("<Row", ignoreCase = true) && fullText.contains("<Cell", ignoreCase = true)) {
            val xlsXmlChannels = parseSpreadsheetMlXml(fullText)
            if (xlsXmlChannels.isNotEmpty()) {
                return ParsedChannelFile(
                    ReceiverProcessor.EXCEL_XLSX,
                    xlsXmlChannels,
                    "تم استيراد ${xlsXmlChannels.size} قناة من ملف Excel XML"
                )
            }
        }
        if (fullText.contains("<channel", ignoreCase = true) ||
            fullText.contains("<service", ignoreCase = true)
        ) {
            val xmlChannels = parseXmlChannels(fullText)
            if (xmlChannels.isNotEmpty()) {
                return ParsedChannelFile(
                    if (lowerName.endsWith(".xls")) ReceiverProcessor.EXCEL_XLSX else detected,
                    xmlChannels,
                    "تم استيراد ${xmlChannels.size} قناة من ملف XML"
                )
            }
        }

        // 5. Enigma2 lamedb
        if (fullText.contains("eDVB services") || lowerName.contains("lamedb")) {
            val lameChannels = parseLameDb(fullText)
            if (lameChannels.isNotEmpty()) {
                return ParsedChannelFile(
                    ReceiverProcessor.ENIGMA2,
                    lameChannels,
                    "تم استيراد ${lameChannels.size} قناة من ملف Enigma2 lamedb"
                )
            }
        }

        // 6. M3U / M3U8 playlists
        if (fullText.contains("#EXTINF", ignoreCase = true)) {
            val m3uChannels = parseM3uLines(fullText)
            if (m3uChannels.isNotEmpty()) {
                return ParsedChannelFile(
                    detected,
                    m3uChannels,
                    "تم استيراد ${m3uChannels.size} قناة من ملف M3U"
                )
            }
        }

        // 7. CSV / TSV / SDX / Text lines (supports Excel CSV Arabic headers!)
        val textChannels = parseDelimitedLines(fullText)
        if (textChannels.isNotEmpty()) {
            return ParsedChannelFile(
                if (lowerName.endsWith(".csv")) ReceiverProcessor.EXCEL_CSV else detected,
                textChannels,
                "تم استيراد ${textChannels.size} قناة من الجدول (${detected.chipFamily})"
            )
        }

        // 8. Raw Binary Receiver Firmware/Channel Dump Scanner (ASCII + UTF-16LE + nearby DVB TP scanner)
        val binaryChannels = scanBinaryChannelRecords(bytes)
        if (binaryChannels.isNotEmpty()) {
            return ParsedChannelFile(
                detected,
                binaryChannels,
                "تم استخراج ${binaryChannels.size} قناة من ملف البيناري (${detected.displayNameAr})"
            )
        }

        return ParsedChannelFile(
            detected,
            emptyList(),
            "الملف (${fileName}) لا يحتوي على قنوات قابلة للاستخراج المباشر — قد يكون مشفراً. يمكنك استخدام «تحليل صورة» أو إضافة القنوات وتصديرها لمعالج ${detected.chipFamily}."
        )
    }

    private fun detectProcessor(
        headerAscii: String,
        lowerName: String,
        isZipPk: Boolean,
        isSqlite: Boolean,
        fallback: ReceiverProcessor
    ): ReceiverProcessor {
        return when {
            isZipPk || lowerName.endsWith(".xlsx") -> ReceiverProcessor.EXCEL_XLSX
            lowerName.endsWith(".csv") -> ReceiverProcessor.EXCEL_CSV
            headerAscii.contains("HISILICON", true) || isSqlite || lowerName.endsWith(".db") || lowerName.contains("hisilicon") -> ReceiverProcessor.HISILICON
            headerAscii.contains("SP2507", true) || lowerName.contains("2507") || lowerName.contains("2517") || lowerName.contains("vanilla") ->
                ReceiverProcessor.SUNPLUS_2507
            headerAscii.contains("SP1506", true) || lowerName.contains("1506") || lowerName.contains("sunplus") ->
                ReceiverProcessor.SUNPLUS_1506
            headerAscii.contains("GX6605", true) || lowerName.contains("6605") || lowerName.contains("6621") || lowerName.contains("gx") ->
                ReceiverProcessor.GX6605S
            headerAscii.contains("ALI2661", true) || lowerName.contains("2661") || lowerName.contains("forever") ->
                ReceiverProcessor.ALI_2661
            headerAscii.contains("ALI3510", true) || lowerName.endsWith(".udf") || lowerName.endsWith(".abs") || lowerName.contains("3510") || lowerName.contains("3516") ->
                ReceiverProcessor.ALI_3510
            headerAscii.contains("M88CS6", true) || lowerName.contains("montage") || lowerName.contains("6001") || lowerName.contains("8001") ->
                ReceiverProcessor.MONTAGE
            headerAscii.contains("AVL2507", true) || lowerName.contains("avalink") || lowerName.contains("availink") ->
                ReceiverProcessor.AVALINK
            headerAscii.contains("NVT_SDX", true) || lowerName.endsWith(".sdx") || lowerName.contains("novatek") ->
                ReceiverProcessor.NOVATEK
            headerAscii.trimStart().startsWith("<") || lowerName.endsWith(".xml") || lowerName.contains("bouquet") || lowerName.contains("lamedb") ->
                ReceiverProcessor.ENIGMA2
            else -> fallback
        }
    }

    private fun decodeBestText(bytes: ByteArray): String {
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return bytes.toString(StandardCharsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return bytes.toString(StandardCharsets.UTF_16BE)
        }
        val utf8 = bytes.toString(StandardCharsets.UTF_8)
        // Check for UTF-8 replacement characters indicating Windows-1256 Arabic encoding
        return if (utf8.contains('\uFFFD')) {
            try {
                bytes.toString(Charset.forName("windows-1256"))
            } catch (_: Exception) {
                utf8
            }
        } else {
            utf8
        }
    }

    /**
     * Native Android OOXML (.xlsx) reader using ZipInputStream + XmlPullParser.
     */
    private fun parseXlsxBytes(bytes: ByteArray): List<SatChannel> {
        val sharedStrings = mutableListOf<String>()
        var sheetXmlBytes: ByteArray? = null

        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var entry: ZipEntry? = zis.nextEntry
                while (entry != null) {
                    val name = entry.name
                    when {
                        name == "xl/sharedStrings.xml" -> {
                            val ssBytes = zis.readBytes()
                            sharedStrings.addAll(parseSharedStringsXml(ssBytes))
                        }
                        name == "xl/worksheets/sheet1.xml" -> {
                            sheetXmlBytes = zis.readBytes()
                        }
                        name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml") && sheetXmlBytes == null -> {
                            sheetXmlBytes = zis.readBytes()
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } catch (_: Exception) {
            return emptyList()
        }

        val sheetBytes = sheetXmlBytes ?: return emptyList()
        val rows = parseWorksheetRows(sheetBytes, sharedStrings)
        return mapRowsToChannels(rows)
    }

    private fun parseSharedStringsXml(xmlBytes: ByteArray): List<String> {
        val list = mutableListOf<String>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")
        var inSi = false
        val currentText = StringBuilder()
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    if (parser.name == "si") {
                        inSi = true
                        currentText.clear()
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inSi) currentText.append(parser.text.orEmpty())
                }
                XmlPullParser.END_TAG -> {
                    if (parser.name == "si") {
                        list.add(currentText.toString().trim())
                        inSi = false
                    }
                }
            }
            event = parser.next()
        }
        return list
    }

    private fun parseWorksheetRows(xmlBytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xmlBytes), "UTF-8")

        var currentRow = mutableListOf<String>()
        var cellType = ""
        var cellRef = ""
        var inCellValue = false
        val valBuilder = StringBuilder()

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    when (parser.name) {
                        "row" -> currentRow = mutableListOf()
                        "c" -> {
                            cellType = parser.getAttributeValue(null, "t").orEmpty()
                            cellRef = parser.getAttributeValue(null, "r").orEmpty()
                        }
                        "v", "t" -> {
                            inCellValue = true
                            valBuilder.clear()
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inCellValue) valBuilder.append(parser.text.orEmpty())
                }
                XmlPullParser.END_TAG -> {
                    when (parser.name) {
                        "v", "t" -> {
                            inCellValue = false
                            val raw = valBuilder.toString().trim()
                            val resolved = if (cellType == "s") {
                                val idx = raw.toIntOrNull()
                                if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else raw
                            } else {
                                raw
                            }
                            val colIdx = if (cellRef.isNotBlank()) columnRefToIndex(cellRef) else currentRow.size
                            while (currentRow.size < colIdx) currentRow.add("")
                            if (colIdx == currentRow.size) currentRow.add(resolved)
                            else if (colIdx < currentRow.size) currentRow[colIdx] = resolved
                        }
                        "row" -> {
                            if (currentRow.any { it.isNotBlank() }) rows.add(currentRow)
                        }
                    }
                }
            }
            event = parser.next()
        }
        return rows
    }

    private fun columnRefToIndex(ref: String): Int {
        val letters = ref.takeWhile { it.isLetter() }.uppercase()
        if (letters.isEmpty()) return 0
        var col = 0
        for (ch in letters) {
            col = col * 26 + (ch - 'A' + 1)
        }
        return (col - 1).coerceAtLeast(0)
    }

    private fun mapRowsToChannels(rows: List<List<String>>): List<SatChannel> {
        if (rows.isEmpty()) return emptyList()

        // Detect header row indices if headers exist
        val first = rows.first().map { it.lowercase() }
        val hasHeader = first.any {
            it.contains("name") || it.contains("channel") || it.contains("قناة") ||
                it.contains("اسم") || it.contains("freq") || it.contains("تردد")
        }

        var nameCol = -1
        var freqCol = -1
        var polCol = -1
        var srCol = -1
        var catCol = -1
        var satCol = -1

        if (hasHeader) {
            first.forEachIndexed { idx, h ->
                when {
                    nameCol == -1 && (h.contains("name") || h.contains("channel") || h.contains("قناة") || h.contains("اسم")) -> nameCol = idx
                    freqCol == -1 && (h.contains("freq") || h.contains("tp") || h.contains("تردد")) -> freqCol = idx
                    polCol == -1 && (h.contains("pol") || h.contains("استقطاب") || h == "v/h") -> polCol = idx
                    srCol == -1 && (h.contains("sr") || h.contains("symbol") || h.contains("ترميز")) -> srCol = idx
                    catCol == -1 && (h.contains("cat") || h.contains("group") || h.contains("تصنيف") || h.contains("فئة")) -> catCol = idx
                    satCol == -1 && (h.contains("sat") || h.contains("قمر")) -> satCol = idx
                }
            }
        }

        val dataRows = if (hasHeader) rows.drop(1) else rows
        val result = mutableListOf<SatChannel>()
        var num = 1L

        for (cols in dataRows) {
            if (cols.all { it.isBlank() }) continue
            val joined = cols.joinToString(" ")

            val name = if (nameCol in cols.indices && cols[nameCol].isNotBlank()) {
                cols[nameCol].trim()
            } else {
                cols.firstOrNull { col ->
                    val t = col.trim()
                    t.length in 2..45 && t.any { it.isLetter() } &&
                        !t.equals("H", true) && !t.equals("V", true)
                }?.trim() ?: continue
            }

            val freq = (if (freqCol in cols.indices) cols[freqCol].filter { it.isDigit() }.toLongOrNull() else null)
                ?: FREQ_PATTERN.find(joined)?.value?.toLongOrNull()
                ?: 11747L

            val polRaw = if (polCol in cols.indices) cols[polCol] else ""
            val pol = when {
                polRaw.contains("H", true) || polRaw.contains("أفقي") -> "H"
                polRaw.contains("V", true) || polRaw.contains("عمودي") || polRaw.contains("رأسي") -> "V"
                cols.any { it.equals("H", true) || it.equals("Horizontal", true) } -> "H"
                else -> "V"
            }

            val sr = (if (srCol in cols.indices) cols[srCol].filter { it.isDigit() }.toLongOrNull() else null)
                ?: SR_PATTERN.findAll(joined).mapNotNull { it.value.toLongOrNull() }.firstOrNull { it != freq }
                ?: 27500L

            val cat = if (catCol in cols.indices && cols[catCol].isNotBlank()) cols[catCol].trim() else "إكسيل"
            val sat = if (satCol in cols.indices && cols[satCol].isNotBlank()) cols[satCol].trim() else "Nilesat 7.0°W"

            result.add(
                SatChannel(
                    number = num++,
                    name = name,
                    frequency = freq.coerceIn(3000L, 13500L),
                    polarity = pol,
                    symbolRate = sr.coerceIn(500L, 45000L),
                    category = cat.take(30),
                    satelliteName = sat.take(40)
                )
            )
            if (result.size >= 400) break
        }
        return result
    }

    private fun parseSqliteDatabase(bytes: ByteArray, context: Context): List<SatChannel> {
        val tempDb = File(context.cacheDir, "import_sat_${System.currentTimeMillis()}.db")
        return try {
            tempDb.writeBytes(bytes)
            val db = SQLiteDatabase.openDatabase(tempDb.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            val result = mutableListOf<SatChannel>()
            db.use { sqlite ->
                val tables = mutableListOf<String>()
                sqlite.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { c ->
                    while (c.moveToNext()) tables.add(c.getString(0))
                }
                val targetTable = tables.firstOrNull {
                    it.contains("channel", true) || it.contains("program", true) || it.contains("service", true)
                } ?: tables.firstOrNull() ?: return emptyList()

                sqlite.rawQuery("SELECT * FROM \"$targetTable\" LIMIT 400", null).use { c ->
                    val cols = c.columnNames
                    val nameIdx = cols.indexOfFirst { it.contains("name", true) || it.contains("title", true) }
                    val freqIdx = cols.indexOfFirst { it.contains("freq", true) }
                    val polIdx = cols.indexOfFirst { it.contains("pol", true) }
                    val srIdx = cols.indexOfFirst { it.contains("sym", true) || it.contains("sr", true) }

                    var num = 1L
                    while (c.moveToNext()) {
                        val name = if (nameIdx >= 0) c.getString(nameIdx)?.trim() else null
                        if (name.isNullOrBlank()) continue
                        val freq = if (freqIdx >= 0) c.getLong(freqIdx).let { if (it in 3000..13500) it else 11747L } else 11747L
                        val polRaw = if (polIdx >= 0) c.getString(polIdx).orEmpty() else "V"
                        val pol = if (polRaw == "0" || polRaw.contains("H", true)) "H" else "V"
                        val sr = if (srIdx >= 0) c.getLong(srIdx).let { if (it in 1000..45000) it else 27500L } else 27500L
                        result.add(SatChannel(num++, name, freq, pol, sr, "قاعدة بيانات"))
                    }
                }
            }
            result
        } catch (_: Exception) {
            emptyList()
        } finally {
            tempDb.delete()
        }
    }

    private fun parseCamSatStructured(text: String): List<SatChannel> {
        val result = mutableListOf<SatChannel>()
        var idx = 1L
        text.lineSequence().forEach { line ->
            if (line.startsWith("CH|")) {
                val parts = line.split("|")
                if (parts.size >= 7) {
                    result.add(
                        SatChannel(
                            number = parts[1].toLongOrNull() ?: idx,
                            name = parts[2].trim().ifEmpty { "Channel $idx" },
                            frequency = parts[3].toLongOrNull() ?: 11747L,
                            polarity = if (parts[4].uppercase().startsWith("H")) "H" else "V",
                            symbolRate = parts[5].toLongOrNull() ?: 27500L,
                            category = parts[6].trim().ifEmpty { "عام" },
                            favorite = parts.getOrNull(7) == "1",
                            scrambled = parts.getOrNull(8) == "1",
                            satelliteName = parts.getOrNull(9)?.trim()?.ifBlank { "Nilesat 7.0°W" } ?: "Nilesat 7.0°W"
                        )
                    )
                    idx++
                }
            }
        }
        return result
    }

    private fun parseSpreadsheetMlXml(xml: String): List<SatChannel> {
        val rows = mutableListOf<List<String>>()
        val rowRegex = Regex("<Row[^>]*>(.*?)</Row>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val dataRegex = Regex("<Data[^>]*>(.*?)</Data>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        rowRegex.findAll(xml).forEach { rowMatch ->
            val cols = dataRegex.findAll(rowMatch.groupValues[1])
                .map { it.groupValues[1].replace(Regex("<[^>]+>"), "").trim() }
                .toList()
            if (cols.any { it.isNotBlank() }) rows.add(cols)
        }
        return mapRowsToChannels(rows)
    }

    private fun parseXmlChannels(xml: String): List<SatChannel> {
        val result = mutableListOf<SatChannel>()
        val rootSat = Regex("satellite=\"([^\"]+)\"", RegexOption.IGNORE_CASE).find(xml)?.groupValues?.get(1) ?: "Nilesat 7.0°W"
        val tagRegex = Regex("<(?:channel|service)\\s+([^>]+)>", RegexOption.IGNORE_CASE)
        var num = 1L
        tagRegex.findAll(xml).forEach { match ->
            val attrs = match.groupValues[1]
            val name = Regex("name=\"([^\"]+)\"", RegexOption.IGNORE_CASE).find(attrs)?.groupValues?.get(1) ?: "Channel $num"
            val freq = Regex("freq(?:uency)?=\"(\\d+)\"", RegexOption.IGNORE_CASE).find(attrs)?.groupValues?.get(1)?.toLongOrNull() ?: 11747L
            val pol = Regex("pol(?:arity)?=\"([HVhv])\"", RegexOption.IGNORE_CASE).find(attrs)?.groupValues?.get(1)?.uppercase() ?: "V"
            val sr = Regex("(?:sr|symbolRate)=\"(\\d+)\"", RegexOption.IGNORE_CASE).find(attrs)?.groupValues?.get(1)?.toLongOrNull() ?: 27500L
            val cat = Regex("cat(?:egory)?=\"([^\"]+)\"", RegexOption.IGNORE_CASE).find(attrs)?.groupValues?.get(1) ?: "XML"
            val fav = Regex("fav(?:orite)?=\"1\"", RegexOption.IGNORE_CASE).containsMatchIn(attrs)
            val scr = Regex("scrambled=\"1\"", RegexOption.IGNORE_CASE).containsMatchIn(attrs)
            val sat = Regex("sat(?:ellite)?=\"([^\"]+)\"", RegexOption.IGNORE_CASE).find(attrs)?.groupValues?.get(1) ?: rootSat
            result.add(SatChannel(num++, name, freq, pol, sr, cat, fav, scr, sat))
            if (result.size >= 400) return result
        }
        if (result.isNotEmpty()) return result

        // Fallback: child-element XML blocks <channel><name>...</name><freq>...</freq></channel>
        val blockRegex = Regex("<(?:channel|service|program)>(.*?)</(?:channel|service|program)>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        blockRegex.findAll(xml).forEach { match ->
            val body = match.groupValues[1]
            val name = Regex("<name>(.*?)</name>", RegexOption.IGNORE_CASE).find(body)?.groupValues?.get(1)?.trim() ?: return@forEach
            val freq = Regex("<freq(?:uency)?>(.*?)</freq(?:uency)?>", RegexOption.IGNORE_CASE).find(body)?.groupValues?.get(1)?.filter { it.isDigit() }?.toLongOrNull() ?: 11747L
            val polRaw = Regex("<pol(?:arity)?>(.*?)</pol(?:arity)?>", RegexOption.IGNORE_CASE).find(body)?.groupValues?.get(1)?.trim().orEmpty()
            val pol = if (polRaw.startsWith("H", true)) "H" else "V"
            val sr = Regex("<(?:sr|symbol_?rate)>(.*?)</(?:sr|symbol_?rate)>", RegexOption.IGNORE_CASE).find(body)?.groupValues?.get(1)?.filter { it.isDigit() }?.toLongOrNull() ?: 27500L
            val cat = Regex("<cat(?:egory)?>(.*?)</cat(?:egory)?>", RegexOption.IGNORE_CASE).find(body)?.groupValues?.get(1)?.trim()?.ifBlank { "XML" } ?: "XML"
            result.add(SatChannel(num++, name.take(50), freq.coerceIn(3000L, 13500L), pol, sr.coerceIn(500L, 45000L), cat.take(30)))
            if (result.size >= 400) return result
        }
        return result
    }

    private fun parseLameDb(text: String): List<SatChannel> {
        val result = mutableListOf<SatChannel>()
        val lines = text.lines()
        var num = 1L
        var i = 0
        while (i + 1 < lines.size) {
            val line = lines[i].trim()
            if (line.count { it == ':' } >= 4 && !line.startsWith("/")) {
                val nextLine = lines[i + 1].trim()
                if (nextLine.isNotBlank() && !nextLine.startsWith("p:")) {
                    result.add(SatChannel(num++, nextLine.take(45), 11747L, "V", 27500L, "Enigma2"))
                    if (result.size >= 400) break
                }
            }
            i++
        }
        return result
    }

    private fun parseM3uLines(text: String): List<SatChannel> {
        val result = mutableListOf<SatChannel>()
        var num = 1L
        text.lineSequence().forEach { line ->
            if (line.startsWith("#EXTINF", ignoreCase = true)) {
                val name = line.substringAfterLast(",").trim()
                if (name.isNotBlank()) {
                    val freq = FREQ_PATTERN.find(line)?.value?.toLongOrNull() ?: 11747L
                    result.add(SatChannel(num++, name.take(45), freq, "V", 27500L, "M3U"))
                }
            }
        }
        return result
    }

    private fun parseDelimitedLines(text: String): List<SatChannel> {
        val rows = mutableListOf<List<String>>()
        text.lineSequence().forEach { raw ->
            val line = raw.trim().trimStart('\uFEFF')
            if (line.isBlank() || line.startsWith("#") || line.startsWith(";")) return@forEach
            val delimiter = when {
                line.contains(",") -> ","
                line.contains(";") -> ";"
                line.contains("\t") -> "\t"
                line.contains("|") -> "|"
                else -> null
            } ?: return@forEach
            val cols = line.split(delimiter).map { it.trim().trim('"') }
            if (cols.size >= 2) rows.add(cols)
        }
        return mapRowsToChannels(rows)
    }

    /**
     * Scans raw receiver firmware/channel dumps (.bin/.udf/.sdx/.abs) for BOTH ASCII and UTF-16LE
     * service names and correlates nearby 16-bit/32-bit transponder frequencies & symbol rates.
     */
    private fun scanBinaryChannelRecords(bytes: ByteArray): List<SatChannel> {
        val result = mutableListOf<SatChannel>()
        val seen = HashSet<String>()
        var num = 1L

        // Pass 1: ASCII / UTF-8 strings with offset tracking
        val asciiBuf = StringBuilder()
        var startOffset = 0
        for (i in bytes.indices) {
            val b = bytes[i].toInt() and 0xFF
            val c = b.toChar()
            if (c in ' '..'~') {
                if (asciiBuf.isEmpty()) startOffset = i
                asciiBuf.append(c)
            } else {
                if (asciiBuf.length in 3..32) {
                    val token = asciiBuf.toString().trim()
                    if (isLikelyChannelName(token) && seen.add(token.lowercase())) {
                        val (freq, sr) = findNearbyTransponder(bytes, startOffset)
                        result.add(
                            SatChannel(
                                number = num++,
                                name = token,
                                frequency = freq,
                                polarity = if (freq % 2L == 0L) "H" else "V",
                                symbolRate = sr,
                                category = "مستخرج من الدامب"
                            )
                        )
                        if (result.size >= 300) return result
                    }
                }
                asciiBuf.clear()
            }
        }

        // Pass 2: UTF-16LE Unicode strings (very common in Sunplus 1506/2507 & ALi Arabic channel dumps)
        val utf16Buf = StringBuilder()
        var utf16Start = 0
        var idx = 0
        while (idx + 1 < bytes.size) {
            val lo = bytes[idx].toInt() and 0xFF
            val hi = bytes[idx + 1].toInt() and 0xFF
            val codeUnit = (hi shl 8) or lo
            val ch = codeUnit.toChar()
            val isReadableAscii = codeUnit in 0x0020..0x007E
            val isReadableArabic = codeUnit in 0x0621..0x064A || codeUnit in 0x0660..0x0669
            if (isReadableAscii || isReadableArabic) {
                if (utf16Buf.isEmpty()) utf16Start = idx
                utf16Buf.append(ch)
            } else {
                if (utf16Buf.length in 3..30) {
                    val token = utf16Buf.toString().trim()
                    if (isLikelyChannelName(token) && seen.add(token.lowercase())) {
                        val (freq, sr) = findNearbyTransponder(bytes, utf16Start)
                        result.add(
                            SatChannel(
                                number = num++,
                                name = token,
                                frequency = freq,
                                polarity = if (freq % 2L == 0L) "H" else "V",
                                symbolRate = sr,
                                category = "مستخرج Unicode"
                            )
                        )
                        if (result.size >= 300) return result
                    }
                }
                utf16Buf.clear()
            }
            idx += 2
        }

        return result
    }

    private fun findNearbyTransponder(bytes: ByteArray, offset: Int): Pair<Long, Long> {
        val windowStart = (offset - 48).coerceAtLeast(0)
        val windowEnd = (offset + 64).coerceAtMost(bytes.size - 2)
        var foundFreq: Long? = null
        var foundSr: Long? = null

        var i = windowStart
        while (i < windowEnd) {
            val u16Le = ((bytes[i + 1].toInt() and 0xFF) shl 8) or (bytes[i].toInt() and 0xFF)
            val u16Be = ((bytes[i].toInt() and 0xFF) shl 8) or (bytes[i + 1].toInt() and 0xFF)

            if (foundFreq == null) {
                if (u16Le in 10700..12750) foundFreq = u16Le.toLong()
                else if (u16Be in 10700..12750) foundFreq = u16Be.toLong()
            }
            if (foundSr == null) {
                if (u16Le in COMMON_SR) foundSr = u16Le.toLong()
                else if (u16Be in COMMON_SR) foundSr = u16Be.toLong()
            }
            if (foundFreq == null && i + 3 < windowEnd) {
                val u32Le = ((bytes[i + 3].toInt() and 0xFF) shl 24) or
                    ((bytes[i + 2].toInt() and 0xFF) shl 16) or
                    ((bytes[i + 1].toInt() and 0xFF) shl 8) or
                    (bytes[i].toInt() and 0xFF)
                val khzToMhz = u32Le / 1000
                if (khzToMhz in 10700..12750) foundFreq = khzToMhz.toLong()
            }
            if (foundFreq != null && foundSr != null) break
            i++
        }
        return (foundFreq ?: 11747L) to (foundSr ?: 27500L)
    }

    private fun isLikelyChannelName(s: String): Boolean {
        if (s.length < 3 || s.length > 30) return false
        val letters = s.count { it.isLetter() }
        if (letters < 3) return false
        val weird = s.count { !it.isLetterOrDigit() && it != ' ' && it != '-' && it != '_' && it != '+' && it != '.' && it != '&' }
        if (weird > 1) return false
        val blacklist = listOf("http", "www.", "root", "lib", "bin", "dev", "etc", "flash", "boot", "crc", "sdk", "version", "copyright", "gcc", "linux")
        return blacklist.none { s.lowercase().contains(it) }
    }

    /**
     * Exports channel list into ANY target processor format (including real .xlsx, Arabic UTF-8 BOM .csv, Enigma2 .xml, .sdx, .udf, .bin).
     */
    fun encodeForProcessor(
        listName: String,
        satelliteName: String,
        processor: ReceiverProcessor,
        channels: List<SatChannel>
    ): ByteArray {
        val sorted = channels.sortedBy { it.number }
        return when (processor) {
            ReceiverProcessor.EXCEL_XLSX -> encodeRealXlsx(listName, satelliteName, sorted)
            ReceiverProcessor.EXCEL_CSV -> encodeArabicCsv(sorted)
            ReceiverProcessor.ENIGMA2, ReceiverProcessor.HISILICON -> encodeXml(listName, satelliteName, processor, sorted)
            ReceiverProcessor.NOVATEK, ReceiverProcessor.ALI_2661 -> encodeSdx(listName, satelliteName, processor, sorted)
            else -> encodeBinaryDump(satelliteName, processor, sorted)
        }
    }

    private fun encodeArabicCsv(channels: List<SatChannel>): ByteArray {
        val sb = StringBuilder()
        sb.append('\uFEFF') // UTF-8 BOM so Microsoft Excel opens Arabic cleanly
        sb.appendLine("رقم,اسم القناة,التردد,الاستقطاب,معدل الترميز,التصنيف,القمر,مفضلة,مشفرة")
        channels.forEachIndexed { idx, ch ->
            val safeName = ch.name.replace("\"", "\"\"")
            val safeCat = ch.category.replace("\"", "\"\"")
            val safeSat = ch.satelliteName.replace("\"", "\"\"")
            sb.appendLine("${idx + 1},\"$safeName\",${ch.frequency},${ch.polarity},${ch.symbolRate},\"$safeCat\",\"$safeSat\",${if (ch.favorite) 1 else 0},${if (ch.scrambled) 1 else 0}")
        }
        return sb.toString().toByteArray(StandardCharsets.UTF_8)
    }

    private fun encodeRealXlsx(
        listName: String,
        satelliteName: String,
        channels: List<SatChannel>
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
  <sheets><sheet name="${escapeXml(satelliteName.replace(Regex("[:\\\\/?*\\[\\]]"), "").take(28).ifBlank { "Channels" })}" sheetId="1" r:id="rId1"/></sheets>
</workbook>"""
            )
            putText(
                "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""
            )
            putText(
                "xl/styles.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="2">
    <font><sz val="11"/><name val="Calibri"/></font>
    <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
  </fonts>
  <fills count="3">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF0D47A1"/></patternFill></fill>
  </fills>
  <borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
  <cellXfs count="2">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/>
  </cellXfs>
</styleSheet>"""
            )

            val sheet = StringBuilder()
            sheet.appendLine("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
            sheet.appendLine("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
            val headers = listOf("رقم", "اسم القناة", "التردد", "الاستقطاب", "معدل الترميز", "التصنيف", "القمر", "مفضلة", "مشفرة")
            sheet.append("<row r=\"1\">")
            headers.forEachIndexed { col, h ->
                val colLetter = ('A' + col)
                sheet.append("<c r=\"${colLetter}1\" s=\"1\" t=\"inlineStr\"><is><t>${escapeXml(h)}</t></is></c>")
            }
            sheet.appendLine("</row>")

            channels.forEachIndexed { idx, ch ->
                val rowNum = idx + 2
                sheet.append("<row r=\"$rowNum\">")
                sheet.append("<c r=\"A$rowNum\"><v>${idx + 1}</v></c>")
                sheet.append("<c r=\"B$rowNum\" t=\"inlineStr\"><is><t>${escapeXml(ch.name)}</t></is></c>")
                sheet.append("<c r=\"C$rowNum\"><v>${ch.frequency}</v></c>")
                sheet.append("<c r=\"D$rowNum\" t=\"inlineStr\"><is><t>${escapeXml(ch.polarity)}</t></is></c>")
                sheet.append("<c r=\"E$rowNum\"><v>${ch.symbolRate}</v></c>")
                sheet.append("<c r=\"F$rowNum\" t=\"inlineStr\"><is><t>${escapeXml(ch.category)}</t></is></c>")
                sheet.append("<c r=\"G$rowNum\" t=\"inlineStr\"><is><t>${escapeXml(ch.satelliteName)}</t></is></c>")
                sheet.append("<c r=\"H$rowNum\"><v>${if (ch.favorite) 1 else 0}</v></c>")
                sheet.append("<c r=\"I$rowNum\"><v>${if (ch.scrambled) 1 else 0}</v></c>")
                sheet.appendLine("</row>")
            }
            sheet.appendLine("</sheetData></worksheet>")
            putText("xl/worksheets/sheet1.xml", sheet.toString())
        }
        return baos.toByteArray()
    }

    private fun encodeXml(
        listName: String,
        satelliteName: String,
        processor: ReceiverProcessor,
        channels: List<SatChannel>
    ): ByteArray {
        val sb = StringBuilder()
        sb.appendLine("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
        sb.appendLine("<channels listName=\"${escapeXml(listName)}\" satellite=\"${escapeXml(satelliteName)}\" processor=\"${processor.id}\" releaseDate=\"${UpdatedChannelDatabase.RELEASE_DATE_LABEL}\">")
        channels.forEachIndexed { index, ch ->
            sb.appendLine(
                "  <channel num=\"${index + 1}\" name=\"${escapeXml(ch.name)}\" freq=\"${ch.frequency}\" pol=\"${ch.polarity}\" sr=\"${ch.symbolRate}\" cat=\"${escapeXml(ch.category)}\" sat=\"${escapeXml(ch.satelliteName)}\" fav=\"${if (ch.favorite) 1 else 0}\" scrambled=\"${if (ch.scrambled) 1 else 0}\" />"
            )
        }
        sb.appendLine("</channels>")
        return sb.toString().toByteArray(StandardCharsets.UTF_8)
    }

    private fun encodeSdx(
        listName: String,
        satelliteName: String,
        processor: ReceiverProcessor,
        channels: List<SatChannel>
    ): ByteArray {
        val sb = StringBuilder()
        sb.appendLine("# ${processor.magicHeader} CAMSAT_CH_V1 | $listName | $satelliteName | ${UpdatedChannelDatabase.RELEASE_DATE_LABEL}")
        channels.forEachIndexed { index, ch ->
            sb.appendLine("CH|${index + 1}|${ch.name}|${ch.frequency}|${ch.polarity}|${ch.symbolRate}|${ch.category}|${if (ch.favorite) 1 else 0}|${if (ch.scrambled) 1 else 0}|${ch.satelliteName}")
        }
        return sb.toString().toByteArray(StandardCharsets.UTF_8)
    }

    private fun encodeBinaryDump(
        satelliteName: String,
        processor: ReceiverProcessor,
        channels: List<SatChannel>
    ): ByteArray {
        val headerBytes = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN).apply {
            val magic = processor.magicHeader.padEnd(12, '\u0000').toByteArray(StandardCharsets.US_ASCII)
            put(magic, 0, 12)
            putInt(0x20261211)
            putInt(channels.size)
            val satBytes = satelliteName.take(36).toByteArray(StandardCharsets.UTF_8)
            put(satBytes, 0, satBytes.size.coerceAtMost(36))
        }.array()

        // Structured binary DVB service index (32 bytes per channel: u16LE freq + u16LE sr + u8 pol + u8 flags + 26B ASCII service name)
        val binaryTable = ByteArrayOutputStream()
        channels.forEach { ch ->
            val rec = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
            rec.putShort(ch.frequency.coerceIn(0L, 65000L).toInt().toShort())
            rec.putShort(ch.symbolRate.coerceIn(0L, 65000L).toInt().toShort())
            rec.put(if (ch.polarity == "H") 0.toByte() else 1.toByte())
            val flags = (if (ch.favorite) 1 else 0) or (if (ch.scrambled) 2 else 0)
            rec.put(flags.toByte())
            val asciiName = ch.name.map { if (it in ' '..'~') it else '_' }.joinToString("").take(25)
            val nameBytes = asciiName.toByteArray(StandardCharsets.US_ASCII)
            rec.put(nameBytes, 0, nameBytes.size)
            binaryTable.write(rec.array())
        }
        val dvbTableBytes = binaryTable.toByteArray()

        val bodyBuilder = StringBuilder()
        bodyBuilder.appendLine("\nCAMSAT_CH_V1|${processor.id}|$satelliteName|${UpdatedChannelDatabase.RELEASE_DATE_LABEL}")
        channels.forEachIndexed { index, ch ->
            bodyBuilder.appendLine("CH|${index + 1}|${ch.name}|${ch.frequency}|${ch.polarity}|${ch.symbolRate}|${ch.category}|${if (ch.favorite) 1 else 0}|${if (ch.scrambled) 1 else 0}|${ch.satelliteName}")
        }
        val bodyBytes = bodyBuilder.toString().toByteArray(StandardCharsets.UTF_8)

        var checksum = 0
        for (b in headerBytes) checksum = (checksum * 31) + (b.toInt() and 0xFF)
        for (b in dvbTableBytes) checksum = (checksum * 31) + (b.toInt() and 0xFF)
        for (b in bodyBytes) checksum = (checksum * 31) + (b.toInt() and 0xFF)
        val footerBytes = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(checksum).array()

        return headerBytes + dvbTableBytes + bodyBytes + footerBytes
    }

    private fun escapeXml(s: String): String =
        s.replace("&", "&amp;")
            .replace("\"", "&quot;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")

    fun defaultArabSatSample(processor: ReceiverProcessor): List<SatChannel> =
        UpdatedChannelDatabase.buildUpdatedChannelsForSatellites(setOf("nilesat"))
}

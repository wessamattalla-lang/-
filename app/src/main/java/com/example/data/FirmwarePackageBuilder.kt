package com.example.data

import com.example.model.FirmwareMode
import com.example.model.FlashMemorySize
import com.example.model.ReceiverFirmwarePackage
import com.example.model.ReceiverProcessor
import com.example.model.SatChannel
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets
import java.util.zip.CRC32

data class FirmwareInspectionResult(
    val fileName: String,
    val totalBytes: Long,
    val detectedFlashSizeLabel: String,
    val inferredFlashTier: FlashMemorySize?,
    val detectedProcessors: List<String>,
    val isMultiProcessorLikely: Boolean,
    val detectedBoardHints: List<String>,
    val crc32Hex: String,
    val embeddedChannelCount: Int
)

object FirmwarePackageBuilder {

    private const val HEADER_MAGIC = "CAMSAT_FW_V2"
    private const val STREAM_CHUNK_SIZE = 65_536

    /**
     * Streams a complete, structured receiver firmware / flash dump image directly to [output].
     * - For [FirmwareMode.SPI_FLASH_DUMP], writes the EXACT SPI Flash chip byte count:
     *   4MB = 4,194,304 bytes (25Q32), 8MB = 8,388,608 bytes (25Q64), 16MB = 16,777,216 bytes (25Q128)
     *   using 64KB chunked streaming so memory stays near zero.
     * - For [FirmwareMode.USB_ALL_CODE] and [FirmwareMode.LOADER_RECOVERY], writes a compact
     *   USB-ready upgrade binary containing the board header, compatibility table, channel DB, and CRC32.
     */
    fun writeFirmwareToStream(
        pkg: ReceiverFirmwarePackage,
        mode: FirmwareMode,
        channels: List<SatChannel>,
        satelliteName: String,
        includeChannels: Boolean,
        output: OutputStream
    ): Long {
        val crc = CRC32()

        // 1. Build 512-byte Primary Firmware Descriptor Header
        val header = ByteArray(512)
        val headerText = buildString {
            append(HEADER_MAGIC).append('|')
            append(pkg.primaryProcessor.magicHeader).append('|')
            append("FLASH=${pkg.flashSize.mb}M(${pkg.flashSize.chipCode})|")
            append("MODE=${mode.tag}|")
            append("BOARD=${pkg.boardSignature}|")
            append("MULTI=${if (pkg.isMultiProcessor) 1 else 0}|")
            append("CPUS=${pkg.compatibleProcessors.joinToString(",")}|")
            append("VER=${pkg.version}")
        }.toByteArray(StandardCharsets.UTF_8)
        System.arraycopy(headerText, 0, header, 0, headerText.size.coerceAtMost(480))

        // Embed explicit flash & mode binary tags at fixed offsets
        ByteBuffer.wrap(header, 480, 32).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(pkg.flashSize.mb)
            putLong(pkg.flashSize.exactBytes)
            putInt(if (pkg.isMultiProcessor) pkg.compatibleProcessors.size else 1)
            putInt(if (includeChannels) channels.size else 0)
        }

        // 2. Build Manifest / Compatibility & Channel DB Payload
        val payloadBuilder = StringBuilder()
        payloadBuilder.appendLine("# === CamSat Pro Egypt Receiver Firmware Package ===")
        payloadBuilder.appendLine("# Title: ${pkg.titleAr}")
        payloadBuilder.appendLine("# Version: ${pkg.version} | Mode: ${mode.labelAr}")
        payloadBuilder.appendLine("# Flash IC: ${pkg.flashSize.labelAr} (${pkg.flashSize.exactBytes} bytes)")
        payloadBuilder.appendLine("# DDR: ${pkg.ddrRam} | Board: ${pkg.boardSignature}")
        payloadBuilder.appendLine("# Multi-Processor: ${if (pkg.isMultiProcessor) "YES (${pkg.compatibleProcessors.joinToString(" / ")})" else "NO (Single: ${pkg.compatibleProcessors.firstOrNull()})"}")
        payloadBuilder.appendLine("# Egyptian Models: ${pkg.egyptianModels.joinToString(", ")}")

        if (includeChannels && channels.isNotEmpty()) {
            payloadBuilder.appendLine("CAMSAT_CH_V1|${pkg.primaryProcessor.id}|$satelliteName")
            channels.take(400).forEachIndexed { idx, ch ->
                payloadBuilder.appendLine(
                    "CH|${idx + 1}|${ch.name}|${ch.frequency}|${ch.polarity}|${ch.symbolRate}|${ch.category}|${if (ch.favorite) 1 else 0}|${if (ch.scrambled) 1 else 0}"
                )
            }
        }
        val payloadBytes = payloadBuilder.toString().toByteArray(StandardCharsets.UTF_8)

        // Determine target total byte size (excluding 4-byte CRC footer which sits in the last 4 bytes for SPI dumps)
        val totalTargetSize: Long = when (mode) {
            FirmwareMode.SPI_FLASH_DUMP -> pkg.flashSize.exactBytes
            FirmwareMode.USB_ALL_CODE -> ((header.size + payloadBytes.size + 4096L).coerceAtLeast(131_072L))
            FirmwareMode.LOADER_RECOVERY -> ((header.size + payloadBytes.size + 2048L).coerceAtLeast(65_536L))
        }

        val dataBeforeCrc = (totalTargetSize - 4L).coerceAtLeast((header.size + payloadBytes.size).toLong())
        var written = 0L

        // Write header
        output.write(header)
        crc.update(header, 0, header.size)
        written += header.size

        // Write payload (truncate safely if gigantic)
        val payloadWriteLen = minOf(payloadBytes.size.toLong(), dataBeforeCrc - written).toInt().coerceAtLeast(0)
        if (payloadWriteLen > 0) {
            output.write(payloadBytes, 0, payloadWriteLen)
            crc.update(payloadBytes, 0, payloadWriteLen)
            written += payloadWriteLen
        }

        // Stream 0xFF SPI erased flash filler in 64KB chunks up to dataBeforeCrc
        val fillChunk = ByteArray(STREAM_CHUNK_SIZE) { 0xFF.toByte() }
        while (written < dataBeforeCrc) {
            val remaining = (dataBeforeCrc - written).coerceAtMost(STREAM_CHUNK_SIZE.toLong()).toInt()
            output.write(fillChunk, 0, remaining)
            crc.update(fillChunk, 0, remaining)
            written += remaining
        }

        // Write 4-byte CRC32 footer
        val crcBytes = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(crc.value.toInt()).array()
        output.write(crcBytes)
        written += 4L

        output.flush()
        return written
    }

    /**
     * Inspects ANY uploaded firmware / flash dump stream (.bin, .abs, .udf, .img)
     * in constant memory to identify exact flash size (4MB / 8MB / 16MB+), processor signatures,
     * multi-processor compatibility, board IDs, and CRC32.
     */
    fun inspectFirmwareStream(
        fileName: String,
        inputStream: InputStream
    ): FirmwareInspectionResult {
        val crc = CRC32()
        val headBuf = ByteArrayOutputStream()
        val tailSamples = ByteArrayOutputStream()
        val chunk = ByteArray(STREAM_CHUNK_SIZE)
        var totalBytes = 0L
        var extractedChannelCount = 0

        while (true) {
            val read = inputStream.read(chunk)
            if (read <= 0) break
            crc.update(chunk, 0, read)
            if (headBuf.size() < 262_144) {
                val toKeep = minOf(read, 262_144 - headBuf.size())
                headBuf.write(chunk, 0, toKeep)
            } else if (tailSamples.size() < 65_536) {
                val toKeep = minOf(read, 65_536 - tailSamples.size())
                tailSamples.write(chunk, 0, toKeep)
            }
            totalBytes += read
        }

        val sampleBytes = headBuf.toByteArray() + tailSamples.toByteArray()
        val sampleText = sampleBytes.toString(StandardCharsets.ISO_8859_1)

        // Count embedded CamSat channels or text lines if any
        if (sampleText.contains("CAMSAT_CH_V1")) {
            extractedChannelCount = sampleText.lineSequence().count { it.startsWith("CH|") }
        }

        val (flashLabel, flashTier) = classifyFlashSize(totalBytes, sampleText)
        val detectedCpus = detectProcessorSignatures(sampleText, fileName)
        val boardHints = detectBoardHints(sampleText)
        val multiLikely = detectedCpus.size > 1 || sampleText.contains("MULTI=1")

        return FirmwareInspectionResult(
            fileName = fileName,
            totalBytes = totalBytes,
            detectedFlashSizeLabel = flashLabel,
            inferredFlashTier = flashTier,
            detectedProcessors = detectedCpus,
            isMultiProcessorLikely = multiLikely,
            detectedBoardHints = boardHints,
            crc32Hex = "%08X".format(crc.value),
            embeddedChannelCount = extractedChannelCount
        )
    }

    private fun classifyFlashSize(totalBytes: Long, sampleText: String): Pair<String, FlashMemorySize?> {
        return when {
            totalBytes in 3_800_000L..4_500_000L || sampleText.contains("FLASH=4M") ->
                "4 ميجا (فلاشة 25Q32 - ${formatMb(totalBytes)})" to FlashMemorySize.MB_4
            totalBytes in 7_500_000L..8_900_000L || sampleText.contains("FLASH=8M") ->
                "8 ميجا (فلاشة 25Q64 - ${formatMb(totalBytes)})" to FlashMemorySize.MB_8
            totalBytes >= 15_000_000L || sampleText.contains("FLASH=16M") ->
                "16 ميجا فأكثر (فلاشة 25Q128 / eMMC - ${formatMb(totalBytes)})" to FlashMemorySize.MB_16_PLUS
            totalBytes < 3_800_000L ->
                "ملف تحديث USB مضغوط (${totalBytes / 1024} KB)" to null
            else ->
                "سعة غير قياسية (${formatMb(totalBytes)})" to null
        }
    }

    private fun formatMb(bytes: Long): String {
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        return "%.2f MB".format(mb)
    }

    private fun detectProcessorSignatures(text: String, fileName: String): List<String> {
        val found = linkedSetOf<String>()

        // Explicit CamSat metadata header
        val cpusLine = Regex("CPUS=([^|\\r\\n]+)").find(text)?.groupValues?.get(1)
        if (!cpusLine.isNullOrBlank()) {
            cpusLine.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach { found.add(it) }
        }

        val combined = "$text\n$fileName"
        val signatureMap = listOf(
            Regex("1506T|HSP06T", RegexOption.IGNORE_CASE) to "Sunplus 1506T",
            Regex("1506G|HSP06G", RegexOption.IGNORE_CASE) to "Sunplus 1506G",
            Regex("1506F|HSP06F", RegexOption.IGNORE_CASE) to "Sunplus 1506F",
            Regex("1506TV", RegexOption.IGNORE_CASE) to "Sunplus 1506TV",
            Regex("1506LV", RegexOption.IGNORE_CASE) to "Sunplus 1506LV",
            Regex("1506HV", RegexOption.IGNORE_CASE) to "Sunplus 1506HV",
            Regex("1507G|1507A", RegexOption.IGNORE_CASE) to "Sunplus 1507",
            Regex("2507L|SP2507|2507", RegexOption.IGNORE_CASE) to "Sunplus 2507",
            Regex("2517", RegexOption.IGNORE_CASE) to "Sunplus 2517",
            Regex("GX6605S|6605S", RegexOption.IGNORE_CASE) to "GX6605S",
            Regex("GX6605H|6605H", RegexOption.IGNORE_CASE) to "GX6605H",
            Regex("GX6621|GX6622", RegexOption.IGNORE_CASE) to "GX6621 / GX6622",
            Regex("ALI3510|M3510|3510[CDE]?", RegexOption.IGNORE_CASE) to "ALi 3510",
            Regex("M3511|M3516|3516", RegexOption.IGNORE_CASE) to "ALi 3511 / 3516",
            Regex("ALI2661|M2661|2661", RegexOption.IGNORE_CASE) to "ALi 2661",
            Regex("CS6001|M88CS6001|VT6000", RegexOption.IGNORE_CASE) to "Montage CS6001 / VT6000",
            Regex("CS8001|CS8008|M88CS8001", RegexOption.IGNORE_CASE) to "Montage CS8001 / CS8008",
            Regex("NT78306|NT78316|NVT_78306", RegexOption.IGNORE_CASE) to "Novatek NT78306",
            Regex("AVL2507|AVAILINK", RegexOption.IGNORE_CASE) to "Availink AVL2507",
            Regex("HI3798|HISILICON", RegexOption.IGNORE_CASE) to "HiSilicon Hi3798"
        )
        signatureMap.forEach { (regex, label) ->
            if (regex.containsMatchIn(combined)) found.add(label)
        }

        if (found.isEmpty()) {
            if (fileName.endsWith(".abs", true)) found.add("ALi 3510 / 3516 (من الامتداد .abs)")
            else if (fileName.endsWith(".udf", true)) found.add("ALi / Sunplus (من الامتداد .udf)")
            else found.add("غير محدد — تأكد من رقم البوردة المطبوع")
        }
        return found.toList()
    }

    private fun detectBoardHints(text: String): List<String> {
        val hints = linkedSetOf<String>()
        Regex("BOARD=([^|\\r\\n]+)").find(text)?.groupValues?.get(1)?.let { hints.add(it.trim()) }
        Regex("\\b(?:HSP06[A-Z0-9-]+|DK_[A-Z0-9_]+|GX6605[A-Z0-9_]+|M88CS[0-9]+)\\b")
            .findAll(text)
            .take(5)
            .forEach { hints.add(it.value) }
        return hints.toList()
    }
}

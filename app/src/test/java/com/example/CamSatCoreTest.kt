package com.example

import com.example.data.CctvAiPlannerRepository
import com.example.data.CctvBomExcelExporter
import com.example.data.ChannelFileProcessorCodec
import com.example.data.FirmwarePackageBuilder
import com.example.data.SatelliteAlignmentMath
import com.example.data.UpdatedChannelDatabase
import com.example.model.CableRoutingMode
import com.example.model.CameraNode
import com.example.model.CctvProject
import com.example.model.EgyptianFirmwareCatalog
import com.example.model.FirmwareMode
import com.example.model.FlashMemorySize
import com.example.model.ReceiverProcessor
import com.example.model.SatChannel
import com.example.model.SatelliteCatalog
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CamSatCoreTest {

    private val sampleChannels = listOf(
        SatChannel(1, "قناة القرآن الكريم", 12149, "H", 27500, "ديني", favorite = true, scrambled = false),
        SatChannel(2, "MBC 1 HD", 11470, "V", 27500, "مسلسلات", favorite = true, scrambled = false),
        SatChannel(3, "OnTime Sports 1", 11861, "V", 27500, "رياضة", favorite = false, scrambled = false),
        SatChannel(4, "beIN Sports HD 1", 11013, "H", 27500, "رياضة", favorite = true, scrambled = true)
    )

    @Test
    fun `xlsx export and import round trip preserves Arabic and frequencies`() {
        val bytes = ChannelFileProcessorCodec.encodeForProcessor(
            listName = "نايل سات",
            satelliteName = "Nilesat 7.0W",
            processor = ReceiverProcessor.EXCEL_XLSX,
            channels = sampleChannels
        )
        assertTrue(bytes.size > 200)
        assertEquals(0x50.toByte(), bytes[0])
        assertEquals(0x4B.toByte(), bytes[1])

        val parsed = ChannelFileProcessorCodec.parseBytes(
            bytes = bytes,
            fileName = "nilesat.xlsx",
            fallbackProcessor = ReceiverProcessor.SUNPLUS_1506
        )
        assertEquals(ReceiverProcessor.EXCEL_XLSX, parsed.detectedProcessor)
        assertEquals(4, parsed.channels.size)
        assertEquals("قناة القرآن الكريم", parsed.channels[0].name)
        assertEquals(12149L, parsed.channels[0].frequency)
        assertEquals("H", parsed.channels[0].polarity)
        assertEquals("MBC 1 HD", parsed.channels[1].name)
        assertEquals(11470L, parsed.channels[1].frequency)
        assertEquals("V", parsed.channels[1].polarity)
    }

    @Test
    fun `arabic csv export and import round trip works`() {
        val bytes = ChannelFileProcessorCodec.encodeForProcessor(
            listName = "قائمة عربية",
            satelliteName = "Nilesat",
            processor = ReceiverProcessor.EXCEL_CSV,
            channels = sampleChannels
        )
        val parsed = ChannelFileProcessorCodec.parseBytes(
            bytes = bytes,
            fileName = "channels_ar.csv",
            fallbackProcessor = ReceiverProcessor.SUNPLUS_1506
        )
        assertEquals(ReceiverProcessor.EXCEL_CSV, parsed.detectedProcessor)
        assertEquals(4, parsed.channels.size)
        assertEquals("OnTime Sports 1", parsed.channels[2].name)
        assertEquals(11861L, parsed.channels[2].frequency)
    }

    @Test
    fun `all 12 receiver processors encode and re-import cleanly`() {
        ReceiverProcessor.entries.forEach { proc ->
            val fileName = "test_${proc.id.lowercase()}.${proc.fileExtension}"
            val encoded = ChannelFileProcessorCodec.encodeForProcessor(
                listName = "TestList",
                satelliteName = "Nilesat 7.0W",
                processor = proc,
                channels = sampleChannels
            )
            val parsed = ChannelFileProcessorCodec.parseBytes(
                bytes = encoded,
                fileName = fileName,
                fallbackProcessor = ReceiverProcessor.SUNPLUS_1506
            )
            assertEquals("Failed round-trip count for ${proc.id}", 4, parsed.channels.size)
            assertEquals("Failed processor detection for ${proc.id}", proc, parsed.detectedProcessor)
        }
    }

    @Test
    fun `spreadsheetml excel xml parses cleanly`() {
        val xml = """
            <?xml version="1.0"?>
            <Workbook>
              <Worksheet>
                <Table>
                  <Row><Cell><Data>اسم القناة</Data></Cell><Cell><Data>التردد</Data></Cell><Cell><Data>الاستقطاب</Data></Cell><Cell><Data>الترميز</Data></Cell></Row>
                  <Row><Cell><Data>Al Jazeera</Data></Cell><Cell><Data>10971</Data></Cell><Cell><Data>V</Data></Cell><Cell><Data>27500</Data></Cell></Row>
                  <Row><Cell><Data>Al Arabiya</Data></Cell><Cell><Data>11747</Data></Cell><Cell><Data>V</Data></Cell><Cell><Data>27500</Data></Cell></Row>
                </Table>
              </Worksheet>
            </Workbook>
        """.trimIndent().toByteArray(StandardCharsets.UTF_8)

        val parsed = ChannelFileProcessorCodec.parseBytes(xml, "channels_excel.xls", ReceiverProcessor.SUNPLUS_1506)
        assertEquals(2, parsed.channels.size)
        assertEquals("Al Jazeera", parsed.channels[0].name)
        assertEquals(10971L, parsed.channels[0].frequency)
    }

    @Test
    fun `raw binary dump extracts ascii and utf16le channels with nearby tp`() {
        val buf = ByteBuffer.allocate(256).order(ByteOrder.LITTLE_ENDIAN)
        // Write 16-bit frequency 11861 & SR 27500 near ASCII channel name
        buf.putShort(11861.toShort())
        buf.putShort(27500.toShort())
        buf.put("ON Time Sports".toByteArray(StandardCharsets.US_ASCII))
        buf.put(0.toByte())
        // Pad a bit
        buf.position(96)
        // UTF-16LE Arabic channel name
        buf.put("القاهرة".toByteArray(StandardCharsets.UTF_16LE))
        buf.putShort(0)

        val parsed = ChannelFileProcessorCodec.parseBytes(
            bytes = buf.array(),
            fileName = "unknown_sunplus_2507.bin",
            fallbackProcessor = ReceiverProcessor.SUNPLUS_2507
        )
        assertEquals(ReceiverProcessor.SUNPLUS_2507, parsed.detectedProcessor)
        assertTrue(parsed.channels.any { it.name.contains("ON Time Sports") && it.frequency == 11861L })
        assertTrue(parsed.channels.any { it.name.contains("القاهرة") })
    }

    @Test
    fun `cctv metric engineering computes accurate wall vs ceiling cable runs`() {
        val repo = CctvAiPlannerRepository()
        val project = CctvProject(
            siteName = "معرض قياسي",
            spaceType = "متجر",
            roomWidthMeters = 10.0,
            roomLengthMeters = 12.0,
            ceilingHeightMeters = 3.5,
            cableType = "CAT6 PoE",
            dvrPositionX = 0.10,
            dvrPositionY = 0.10,
            cameras = listOf(
                CameraNode("كاميرا 1", xNorm = 0.90, yNorm = 0.90, mountHeightMeters = 3.0, lensMm = 3.6)
            )
        )

        val wallPlan = repo.recalculateProjectEngineering(project, CableRoutingMode.WALL_PERIMETER)
        val ceilingPlan = repo.recalculateProjectEngineering(project, CableRoutingMode.CEILING_DIRECT)

        val wallCamMeters = wallPlan.cameras.first().cableMeters
        val ceilingCamMeters = ceilingPlan.cameras.first().cableMeters

        // dx = 8.0m, dy = 9.6m -> Manhattan = 17.6m (+0.5m bend = 18.1m) vs Euclidean ~ 12.496m
        // + DVR vertical rise (2.0m) + cam vertical drop (0.5m) + slack (1.5m) = +4.0m
        assertTrue("Wall perimeter ($wallCamMeters) should exceed ceiling direct ($ceilingCamMeters)", wallCamMeters > ceilingCamMeters + 4.0)
        assertTrue(wallPlan.totalCableMeters > wallCamMeters)
        assertTrue(wallPlan.materials.any { it.name.contains("NVR") })
        assertTrue(wallPlan.materials.any { it.name.contains("PoE") })
    }

    @Test
    fun `satellite look angles for cairo nilesat are in expected range`() {
        val angles = SatelliteAlignmentMath.calculateLookAngles(
            userLatDeg = 30.0444,
            userLonDeg = 31.2357,
            satLonDeg = -7.0
        )
        assertTrue("Azimuth should be ~233 deg, got ${angles.trueAzimuthDeg}", angles.trueAzimuthDeg in 225.0..242.0)
        assertTrue("Elevation should be ~39 deg, got ${angles.elevationDeg}", angles.elevationDeg in 35.0..45.0)
    }

    @Test
    fun `egypt firmware catalog distinguishes 4MB 8MB 16MB and multi vs single processor`() {
        val pkgs = EgyptianFirmwareCatalog.packages
        assertTrue(pkgs.any { it.flashSize == FlashMemorySize.MB_4 })
        assertTrue(pkgs.any { it.flashSize == FlashMemorySize.MB_8 })
        assertTrue(pkgs.any { it.flashSize == FlashMemorySize.MB_16_PLUS })
        assertTrue(pkgs.any { it.isMultiProcessor })
        assertTrue(pkgs.any { !it.isMultiProcessor })
    }

    @Test
    fun `firmware builder generates exact 4MB and 8MB spi flash dumps and inspects multi processor metadata`() {
        val pkg4m = EgyptianFirmwareCatalog.packages.first { it.flashSize == FlashMemorySize.MB_4 && it.isMultiProcessor }
        val baos4m = ByteArrayOutputStream()
        val written4m = FirmwarePackageBuilder.writeFirmwareToStream(
            pkg = pkg4m,
            mode = FirmwareMode.SPI_FLASH_DUMP,
            channels = sampleChannels,
            satelliteName = "Nilesat 7.0W",
            includeChannels = true,
            output = baos4m
        )
        assertEquals(4L * 1024L * 1024L, written4m)
        assertEquals(4 * 1024 * 1024, baos4m.size())

        val inspected = FirmwarePackageBuilder.inspectFirmwareStream(
            fileName = "${pkg4m.id}.bin",
            inputStream = ByteArrayInputStream(baos4m.toByteArray())
        )
        assertEquals(FlashMemorySize.MB_4, inspected.inferredFlashTier)
        assertTrue(inspected.isMultiProcessorLikely)
        assertTrue(inspected.detectedProcessors.size >= 2)
        assertEquals(4, inspected.embeddedChannelCount)

        val pkg8m = EgyptianFirmwareCatalog.packages.first { it.flashSize == FlashMemorySize.MB_8 }
        val baos8m = ByteArrayOutputStream()
        val written8m = FirmwarePackageBuilder.writeFirmwareToStream(
            pkg = pkg8m,
            mode = FirmwareMode.SPI_FLASH_DUMP,
            channels = emptyList(),
            satelliteName = "Nilesat",
            includeChannels = false,
            output = baos8m
        )
        assertEquals(8L * 1024L * 1024L, written8m)
    }

    @Test
    fun `satellite catalog includes 30 distinct satellites and updated single vs multi-sat channel packs`() {
        val sats = SatelliteCatalog.satellites
        assertEquals(30, sats.size)
        assertEquals(30, sats.map { it.id }.distinct().size)

        val singleNilesat = UpdatedChannelDatabase.buildUpdatedChannelsForSatellites(setOf("nilesat"))
        assertTrue(singleNilesat.size >= 30)
        assertTrue(singleNilesat.all { it.satelliteName.contains("Nilesat", ignoreCase = true) })

        val multiSat = UpdatedChannelDatabase.buildUpdatedChannelsForSatellites(
            setOf("nilesat", "amos4w", "hotbird", "badr")
        )
        assertTrue(multiSat.size > singleNilesat.size + 15)
        assertTrue(multiSat.any { it.satelliteName.contains("Amos", ignoreCase = true) })
        assertTrue(multiSat.any { it.satelliteName.contains("Hotbird", ignoreCase = true) })
        assertTrue(multiSat.any { it.satelliteName.contains("Badr", ignoreCase = true) })

        // Verify multi-sat xlsx round-trip preserves satelliteName and embeds xl/styles.xml
        val xlsxBytes = ChannelFileProcessorCodec.encodeForProcessor(
            listName = "MultiSat",
            satelliteName = "Multi-Sat",
            processor = ReceiverProcessor.EXCEL_XLSX,
            channels = multiSat
        )
        val zipEntries = mutableSetOf<String>()
        ZipInputStream(ByteArrayInputStream(xlsxBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                zipEntries.add(entry.name)
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        assertTrue(zipEntries.contains("xl/styles.xml"))
        assertTrue(zipEntries.contains("xl/worksheets/sheet1.xml"))

        val parsed = ChannelFileProcessorCodec.parseBytes(xlsxBytes, "multisat.xlsx", ReceiverProcessor.SUNPLUS_1506)
        assertEquals(multiSat.size, parsed.channels.size)
        assertTrue(parsed.channels.any { it.satelliteName.contains("Hotbird", ignoreCase = true) })
    }

    @Test
    fun `cctv bom excel exporter produces valid two-sheet xlsx with materials and cable lengths`() {
        val repo = CctvAiPlannerRepository()
        val project = repo.recalculateProjectEngineering(
            CctvProject(
                siteName = "فيلا التجمع",
                spaceType = "فيلا",
                roomWidthMeters = 12.0,
                roomLengthMeters = 15.0,
                ceilingHeightMeters = 3.2,
                cableType = "RG59+Power",
                cameras = listOf(
                    CameraNode("المدخل الرئيسي", 0.5, 0.1, 90.0, 103.0, 9.0, 10.0, "Dome 5MP", 2.8, 3.0),
                    CameraNode("البوابة الخارجية", 0.9, 0.9, 225.0, 54.0, 22.0, 18.0, "Bullet 5MP IR", 6.0, 3.2)
                )
            ),
            CableRoutingMode.WALL_PERIMETER
        )

        val xlsx = CctvBomExcelExporter.buildBomXlsx(project, CableRoutingMode.WALL_PERIMETER)
        assertTrue(xlsx.size > 400)
        assertEquals(0x50.toByte(), xlsx[0])
        assertEquals(0x4B.toByte(), xlsx[1])

        val entryContents = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(xlsx)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryContents[entry.name] = zis.readBytes().toString(StandardCharsets.UTF_8)
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        assertTrue(entryContents.containsKey("xl/styles.xml"))
        assertTrue(entryContents.containsKey("xl/worksheets/sheet1.xml"))
        assertTrue(entryContents.containsKey("xl/worksheets/sheet2.xml"))
        val sheet1 = entryContents["xl/worksheets/sheet1.xml"].orEmpty()
        val sheet2 = entryContents["xl/worksheets/sheet2.xml"].orEmpty()
        assertTrue(sheet1.contains("فيلا التجمع"))
        assertTrue(sheet1.contains("RG59+Power"))
        assertTrue(sheet2.contains("البوابة الخارجية"))
    }
}

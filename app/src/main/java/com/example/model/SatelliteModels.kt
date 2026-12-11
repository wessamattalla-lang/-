package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class ReceiverProcessor(
    val id: String,
    val displayNameAr: String,
    val chipFamily: String,
    val fileExtension: String,
    val magicHeader: String
) {
    SUNPLUS_1506(
        id = "SUNPLUS_1506",
        displayNameAr = "صن بلس 1506 (Sunplus 1506G/T/LV)",
        chipFamily = "Sunplus 1506",
        fileExtension = "bin",
        magicHeader = "SP1506"
    ),
    SUNPLUS_2507(
        id = "SUNPLUS_2507",
        displayNameAr = "صن بلس 2507 / 2517 فانيليا",
        chipFamily = "Sunplus 2507",
        fileExtension = "bin",
        magicHeader = "SP2507"
    ),
    GX6605S(
        id = "GX6605S",
        displayNameAr = "جي إكس GX6605S / 6605H / 6621",
        chipFamily = "GX6605S",
        fileExtension = "bin",
        magicHeader = "GX6605"
    ),
    ALI_3510(
        id = "ALI_3510",
        displayNameAr = "معالج Ali 3510 / 3511 / 3516",
        chipFamily = "ALi 3510",
        fileExtension = "udf",
        magicHeader = "ALI3510"
    ),
    ALI_2661(
        id = "ALI_2661",
        displayNameAr = "معالج Ali 2661 / Forever 4K",
        chipFamily = "ALi 2661",
        fileExtension = "sdx",
        magicHeader = "ALI2661"
    ),
    MONTAGE(
        id = "MONTAGE",
        displayNameAr = "مونتاج Montage CS6001 / CS8001",
        chipFamily = "Montage",
        fileExtension = "bin",
        magicHeader = "M88CS6"
    ),
    NOVATEK(
        id = "NOVATEK",
        displayNameAr = "نوفاتيك Novatek NT78306",
        chipFamily = "Novatek",
        fileExtension = "sdx",
        magicHeader = "NVT_SDX"
    ),
    AVALINK(
        id = "AVALINK",
        displayNameAr = "أفالينك Availink AVL2507",
        chipFamily = "Availink",
        fileExtension = "bin",
        magicHeader = "AVL2507"
    ),
    HISILICON(
        id = "HISILICON",
        displayNameAr = "هايسيليكون HiSilicon / Android",
        chipFamily = "HiSilicon",
        fileExtension = "xml",
        magicHeader = "<?xml"
    ),
    ENIGMA2(
        id = "ENIGMA2",
        displayNameAr = "إنيجما 2 (Enigma2 / Dreambox)",
        chipFamily = "Enigma2",
        fileExtension = "xml",
        magicHeader = "<?xml"
    ),
    EXCEL_XLSX(
        id = "EXCEL_XLSX",
        displayNameAr = "ملف إكسيل (.xlsx)",
        chipFamily = "Excel XLSX",
        fileExtension = "xlsx",
        magicHeader = "PK"
    ),
    EXCEL_CSV(
        id = "EXCEL_CSV",
        displayNameAr = "جدول إكسيل CSV عربي",
        chipFamily = "CSV Table",
        fileExtension = "csv",
        magicHeader = "number"
    );

    companion object {
        fun fromId(id: String): ReceiverProcessor =
            entries.firstOrNull { it.id == id } ?: SUNPLUS_1506
    }
}

@Keep
@IgnoreExtraProperties
data class SatChannel(
    val number: Long = 1L,
    val name: String = "",
    val frequency: Long = 10971L,
    val polarity: String = "V",
    val symbolRate: Long = 27500L,
    val category: String = "عام",
    val favorite: Boolean = false,
    val scrambled: Boolean = false,
    val satelliteName: String = "Nilesat 7.0°W"
)

@Keep
@IgnoreExtraProperties
data class ChannelListFile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val listName: String = "",
    val processorType: String = ReceiverProcessor.SUNPLUS_1506.id,
    val satelliteName: String = "Nilesat 7.0°W",
    val sourceFileName: String = "",
    val channels: List<SatChannel> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class SatelliteTarget(
    val id: String,
    val nameAr: String,
    val nameEn: String,
    val orbitalLongitude: Double,
    val band: String,
    val sampleTp: String
)

object SatelliteCatalog {
    val satellites: List<SatelliteTarget> = listOf(
        SatelliteTarget("nilesat", "نايل سات 7.0° غرب", "Nilesat 7.0°W", -7.0, "Ku-Band", "11747 V 27500"),
        SatelliteTarget("eutelsat7w", "يوتلسات 7.3° غرب", "Eutelsat 7W A", -7.3, "Ku-Band", "10930 H 27500"),
        SatelliteTarget("eutelsat8w", "يوتلسات 8.0° غرب", "Eutelsat 8W B", -8.0, "Ku-Band", "11096 H 27500"),
        SatelliteTarget("amos4w", "أموس 4.0° غرب", "Amos 4.0°W", -4.0, "Ku-Band", "11030 V 27500"),
        SatelliteTarget("badr", "عرب سات / بدر 26.0° شرق", "Badr-4/7/8 26.0°E", 26.0, "Ku-Band", "11938 V 27500"),
        SatelliteTarget("eshailsat", "سهيل سات 25.5° شرق", "Es'hail-2 25.5°E", 25.5, "Ku-Band", "11310 V 27500"),
        SatelliteTarget("hotbird", "هوت بيرد 13.0° شرق", "Hotbird 13.0°E", 13.0, "Ku-Band", "11054 H 27500"),
        SatelliteTarget("astra19", "أسترا 19.2° شرق", "Astra 19.2°E", 19.2, "Ku-Band", "11494 H 22000"),
        SatelliteTarget("turksat", "تركسات 42.0° شرق", "Turksat 42.0°E", 42.0, "Ku-Band", "12380 V 27500"),
        SatelliteTarget("yahsat", "ياه سات 52.5° شرق", "Yahsat 52.5°E", 52.5, "Ku-Band", "11843 V 27500"),
        SatelliteTarget("thor", "ثور 0.8° غرب", "Thor 0.8°W", -0.8, "Ku-Band", "11785 H 28000"),
        SatelliteTarget("bulgariasat", "بلغاريا سات 1.9° شرق", "BulgariaSat 1.9°E", 1.9, "Ku-Band", "12380 H 30000"),
        SatelliteTarget("eutelsat3e", "يوتلسات 3.1° شرق", "Eutelsat 3B 3.1°E", 3.1, "Ku-Band", "11617 V 10000"),
        SatelliteTarget("astra4e", "أسترا 4.8° شرق (سيريس)", "Astra 4A 4.8°E", 4.8, "Ku-Band", "11766 H 27500"),
        SatelliteTarget("eutelsat7e", "يوتلسات 7.0° شرق", "Eutelsat 7B 7.0°E", 7.0, "Ku-Band", "11492 V 30000"),
        SatelliteTarget("eutelsat9e", "يوتلسات 9.0° شرق", "Eutelsat 9B 9.0°E", 9.0, "Ku-Band", "11727 V 30000"),
        SatelliteTarget("eutelsat16e", "يوتلسات 16.0° شرق", "Eutelsat 16A 16.0°E", 16.0, "Ku-Band", "11554 V 30000"),
        SatelliteTarget("arabsat20e", "عرب سات 20.0° شرق", "Arabsat 5C 20.0°E", 20.0, "C/Ku-Band", "12523 V 27500"),
        SatelliteTarget("eutelsat21e", "يوتلسات 21.6° شرق", "Eutelsat 21B 21.6°E", 21.6, "Ku-Band", "11528 V 2220"),
        SatelliteTarget("astra23e", "أسترا 23.5° شرق", "Astra 3B 23.5°E", 23.5, "Ku-Band", "11856 V 29900"),
        SatelliteTarget("astra28e", "أسترا 28.2° شرق", "Astra 2E/2F 28.2°E", 28.2, "Ku-Band", "11778 V 27500"),
        SatelliteTarget("arabsat30e", "عرب سات 30.5° شرق", "Arabsat 5A 30.5°E", 30.5, "Ku-Band", "12520 H 27500"),
        SatelliteTarget("eutelsat36e", "يوتلسات 36.0° شرق", "Eutelsat 36B 36.0°E", 36.0, "Ku-Band", "11727 L 27500"),
        SatelliteTarget("hellassat", "هيلاس سات 39.0° شرق", "Hellas Sat 39.0°E", 39.0, "Ku-Band", "12271 H 30000"),
        SatelliteTarget("azerspace", "أذربيجان سات 46.0° شرق", "Azerspace-1 46.0°E", 46.0, "Ku-Band", "11175 H 30000"),
        SatelliteTarget("express53e", "إكسبرس 53.0° شرق", "Express-AM6 53.0°E", 53.0, "Ku-Band", "12594 V 27500"),
        SatelliteTarget("intelsat62e", "إنتلسات 62.0° شرق", "Intelsat 39 62.0°E", 62.0, "Ku-Band", "11555 V 30000"),
        SatelliteTarget("express14w", "إكسبرس 14.0° غرب", "Express-AM8 14.0°W", -14.0, "Ku-Band", "11638 H 16660"),
        SatelliteTarget("telstar15w", "تيلستار 15.0° غرب", "Telstar 12V 15.0°W", -15.0, "Ku-Band", "12608 H 19279"),
        SatelliteTarget("hispasat30w", "هيسباسات 30.0° غرب", "Hispasat 30.0°W", -30.0, "Ku-Band", "12130 H 27500")
    )
}

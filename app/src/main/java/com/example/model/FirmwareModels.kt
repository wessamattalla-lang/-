package com.example.model

enum class FlashMemorySize(
    val mb: Int,
    val exactBytes: Long,
    val chipCode: String,
    val labelAr: String,
    val shortBadge: String
) {
    MB_4(4, 4L * 1024L * 1024L, "25Q32", "4 ميجا (فلاشة 25Q32)", "4MB • 25Q32"),
    MB_8(8, 8L * 1024L * 1024L, "25Q64", "8 ميجا (فلاشة 25Q64)", "8MB • 25Q64"),
    MB_16_PLUS(16, 16L * 1024L * 1024L, "25Q128 / eMMC", "16 ميجا فأكثر (25Q128)", "16MB+ • 25Q128")
}

enum class FirmwareMode(val labelAr: String, val tag: String) {
    USB_ALL_CODE("تحديث USB (AllCode)", "USB"),
    SPI_FLASH_DUMP("دامب مبرمجة كامل (4/8/16MB)", "SPI"),
    LOADER_RECOVERY("سوفت إحياء / حل اللمبة الحمراء", "BOOT")
}

data class ReceiverFirmwarePackage(
    val id: String,
    val titleAr: String,
    val version: String,
    val primaryProcessor: ReceiverProcessor,
    val processorFamilyFilter: String,
    val compatibleProcessors: List<String>,
    val multiProcessorNoteAr: String,
    val flashSize: FlashMemorySize,
    val boardSignature: String,
    val ddrRam: String,
    val egyptianModels: List<String>,
    val defaultMode: FirmwareMode,
    val fileExtension: String,
    val featuresAr: List<String>,
    val warningAr: String
) {
    val isMultiProcessor: Boolean
        get() = compatibleProcessors.size > 1
}

object EgyptianFirmwareCatalog {

    val processorFamilyFilters: List<String> = listOf(
        "الكل",
        "Sunplus",
        "GX",
        "ALi",
        "Montage",
        "Novatek",
        "Availink",
        "HiSilicon"
    )

    val packages: List<ReceiverFirmwarePackage> = listOf(
        // --- SUNPLUS FAMILY (4MB, 8MB, 16MB+) ---
        ReceiverFirmwarePackage(
            id = "sp_1506_t_g_f_4m",
            titleAr = "سوفت صن بلس 1506T / 1506G / 1506F (فلاشة 4 ميجا)",
            version = "V4.12.EG",
            primaryProcessor = ReceiverProcessor.SUNPLUS_1506,
            processorFamilyFilter = "Sunplus",
            compatibleProcessors = listOf("Sunplus 1506T", "Sunplus 1506G", "Sunplus 1506F"),
            multiProcessorNoteAr = "ملف مشترك يعمل على معالجات 1506T و 1506G و 1506F بنفس هيكلة اللودر 4 ميجا",
            flashSize = FlashMemorySize.MB_4,
            boardSignature = "HSP06T0S4-B / DK_1506_4M",
            ddrRam = "DDR2 512Mb",
            egyptianModels = listOf("كيوماكس H1 Mini", "ترومان 999 ميني", "سيناتور S1506", "ريدلاين ميني", "فري بوكس"),
            defaultMode = FirmwareMode.USB_ALL_CODE,
            fileExtension = "bin",
            featuresAr = listOf("دعم فلاشة واي فاي RT5370 & MT7601", "تحديث ترددات النايل سات", "إصلاح مشكلة توقف اليوتيوب"),
            warningAr = "مخصص لفلاشة 4 ميجا (25Q32) فقط — لا تمرر لنسخة 8 ميجا 1506TV"
        ),
        ReceiverFirmwarePackage(
            id = "sp_1506_tv_lv_hv_4m",
            titleAr = "سوفت صن بلس 1506TV / 1506LV / 1506HV (فلاشة 4 ميجا)",
            version = "V5.08.EG",
            primaryProcessor = ReceiverProcessor.SUNPLUS_1506,
            processorFamilyFilter = "Sunplus",
            compatibleProcessors = listOf("Sunplus 1506TV", "Sunplus 1506LV", "Sunplus 1506HV"),
            multiProcessorNoteAr = "متوافق مع عائلة 1506TV / 1506LV / 1506HV على بوردات 4 ميجا ذات سيرفر فانيليا/ناشير",
            flashSize = FlashMemorySize.MB_4,
            boardSignature = "SP1506TV_4M_V2",
            ddrRam = "DDR2 512Mb",
            egyptianModels = listOf("نوفا اير 4M", "تايجر 1506TV", "هايتك ميني", "كايرو سات", "دريك 750"),
            defaultMode = FirmwareMode.USB_ALL_CODE,
            fileExtension = "bin",
            featuresAr = listOf("تفعيل سيرفر Vanilla & Nashare", "دعم الصوتيات TimeShift", "ملف قنوات عربي مدمج"),
            warningAr = "تأكد أن حجم الفلاشة 4 ميجا (25Q32) قبل الشحن باللودر"
        ),
        ReceiverFirmwarePackage(
            id = "sp_1506_tv_lv_8m",
            titleAr = "سوفت صن بلس 1506TV / 1506LV / 1506HV (فلاشة 8 ميجا)",
            version = "V6.24.EG",
            primaryProcessor = ReceiverProcessor.SUNPLUS_1506,
            processorFamilyFilter = "Sunplus",
            compatibleProcessors = listOf("Sunplus 1506TV (8M)", "Sunplus 1506LV (8M)", "Sunplus 1506HV (8M)"),
            multiProcessorNoteAr = "سوفت مشترك لبوردات 8 ميجا (1506TV / LV / HV) بدعم IPTV و Xtream",
            flashSize = FlashMemorySize.MB_8,
            boardSignature = "HSP06TV0S8-A / 1506_8M",
            ddrRam = "DDR3 1Gb",
            egyptianModels = listOf("سيناتور 999 WiFi", "كيوماكس MST-999 H2 8M", "نوفا I-Mac", "ريدلاين M1"),
            defaultMode = FirmwareMode.USB_ALL_CODE,
            fileExtension = "bin",
            featuresAr = listOf("سيرفر Nashare Pro + Nova IPTV", "دعم بلوتوث وريموت إضافي", "دعم H.265 الجزئي"),
            warningAr = "حجم الفلاشة 8 ميجا (25Q64) — لا يقبل على أجهزة 4 ميجا نهائياً"
        ),
        ReceiverFirmwarePackage(
            id = "sp_1507_hevc_8m",
            titleAr = "سوفت صن بلس 1507G / 1507A H.265 (فلاشة 8 ميجا)",
            version = "V3.40.HEVC",
            primaryProcessor = ReceiverProcessor.SUNPLUS_1506,
            processorFamilyFilter = "Sunplus",
            compatibleProcessors = listOf("Sunplus 1507G", "Sunplus 1507A"),
            multiProcessorNoteAr = "يعمل على معالجات 1507G و 1507A الداعمة لضغط الصورة H.265 HEVC",
            flashSize = FlashMemorySize.MB_8,
            boardSignature = "SP1507_HEVC_8M",
            ddrRam = "DDR3 1Gb",
            egyptianModels = listOf("سيناتور برايم", "ستارسات 4040 HD", "سبايدر T888", "تايجر 1507"),
            defaultMode = FirmwareMode.USB_ALL_CODE,
            fileExtension = "bin",
            featuresAr = listOf("فك شفرات Biss و Tandberg", "سيرفر Funcam / Vanilla", "تشغيل H.265 10-bit"),
            warningAr = "مخصص لأجهزة 1507 فقط بفلاشة 8 ميجا (25Q64)"
        ),
        ReceiverFirmwarePackage(
            id = "sp_2507_2517_8m",
            titleAr = "سوفت صن بلس 2507 / 2507L / 2517D (فلاشة 8 ميجا)",
            version = "V7.15.EG",
            primaryProcessor = ReceiverProcessor.SUNPLUS_2507,
            processorFamilyFilter = "Sunplus",
            compatibleProcessors = listOf("Sunplus 2507", "Sunplus 2507L", "Sunplus 2517D"),
            multiProcessorNoteAr = "ملف موحد لبوردات صن بلس الحديثة 2507 و 2507L و 2517D سعة 8 ميجا",
            flashSize = FlashMemorySize.MB_8,
            boardSignature = "SP2507L_8M_V3",
            ddrRam = "DDR3 1Gb",
            egyptianModels = listOf("سيناتور 999 بلوتوث", "نوفا 10000 برو", "هايتك No.1", "دريك 900 بلوتوث"),
            defaultMode = FirmwareMode.USB_ALL_CODE,
            fileExtension = "bin",
            featuresAr = listOf("ترجمة فورية Auto Translation", "صوتيات تايم شيفت فائقة السرعة", "تطبيقات Xtream & Apollo"),
            warningAr = "فلاشة 8 ميجا (25Q64) — تأكد من نوع البوردة قبل التحويل"
        ),
        ReceiverFirmwarePackage(
            id = "sp_2507_2517_16m",
            titleAr = "سوفت صن بلس 2507 / 2517 فائق الأداء (16 ميجا فأكثر)",
            version = "V8.02.PRO",
            primaryProcessor = ReceiverProcessor.SUNPLUS_2507,
            processorFamilyFilter = "Sunplus",
            compatibleProcessors = listOf("Sunplus 2507 (16M)", "Sunplus 2517 (16M)"),
            multiProcessorNoteAr = "نسخة السعة الكبيرة 16 ميجا المشتركة بين معالجات 2507 و 2517 كاملة السيرفرات",
            flashSize = FlashMemorySize.MB_16_PLUS,
            boardSignature = "SP2517_16M_FULL",
            ddrRam = "DDR3 2Gb",
            egyptianModels = listOf("سيناتور كابتن", "نوفا برو ماكس 16M", "ستارسات T14 إكستريم", "تايجر 2507 برو"),
            defaultMode = FirmwareMode.USB_ALL_CODE,
            fileExtension = "bin",
            featuresAr = listOf("سيرفر Forever / Nashare V2", "واجهة 4K UI سلسة", "دعم Dual WiFi & LAN"),
            warningAr = "للفلاشات 16 ميجا (25Q128) فقط — حجم السوفت لا يقبل على 8 ميجا"
        ),

        // --- GX (NationalChip) FAMILY ---
        ReceiverFirmwarePackage(
            id = "gx_6605s_4m_strict",
            titleAr = "سوفت جي إكس GX6605S الأصلي (فلاشة 4 ميجا)",
            version = "V2.95.GX",
            primaryProcessor = ReceiverProcessor.GX6605S,
            processorFamilyFilter = "GX",
            compatibleProcessors = listOf("GX6605S"),
            multiProcessorNoteAr = "مخصص لمعالج GX6605S فقط — أكثر معالج انتشاراً في الرسيفرات الميني بمصر",
            flashSize = FlashMemorySize.MB_4,
            boardSignature = "GX6605S_S2_4M",
            ddrRam = "DDR2 512Mb (مدمج)",
            egyptianModels = listOf("كيوماكس سالك H1/H2 ميني", "تايجر Z400 ميني", "سيناتور S2525", "ستار لايف V1", "ماتريكس 999"),
            defaultMode = FirmwareMode.USB_ALL_CODE,
            fileExtension = "bin",
            featuresAr = listOf("علاج تهنيج وتشنج القنوات", "دعم واي فاي MT7601", "سرعة تنقل عالية"),
            warningAr = "خاص بمعالج GX6605S فلاشة 4 ميجا (25Q32) فقط — انتبه لاختلاف الريموت"
        ),
        ReceiverFirmwarePackage(
            id = "gx_6605_multi_4m",
            titleAr = "سوفت تحويل مشترك GX6605S / GX6605H / GX6605N (4 ميجا)",
            version = "V3.18.UNI",
            primaryProcessor = ReceiverProcessor.GX6605S,
            processorFamilyFilter = "GX",
            compatibleProcessors = listOf("GX6605S", "GX6605H", "GX6605N"),
            multiProcessorNoteAr = "سوفت تحويل موحد يعمل على بوردات GX6605S و 6605H و 6605N فلاشة 4 ميجا مع دعم الريموت الجوكر",
            flashSize = FlashMemorySize.MB_4,
            boardSignature = "GX6605_SDK_UNI_4M",
            ddrRam = "DDR2 512Mb",
            egyptianModels = listOf("ريد وان ميني", "دريك 888", "إيكولينك ميني", "ترومان GX ميني"),
            defaultMode = FirmwareMode.USB_ALL_CODE,
            fileExtension = "bin",
            featuresAr = listOf("دعم ريموتات LM و تايجر وصف واحد", "تحديث سيرفر Funcam / Nashare", "استقرار YouTube & IPTV"),
            warningAr = "فلاشة 4 ميجا (25Q32) — احتفظ بملف الفلاشة الأصلي قبل التحويل"
        ),
        ReceiverFirmwarePackage(
            id = "gx_6605h_d_8m",
            titleAr = "سوفت GX6605H / GX6605D H.265 (فلاشة 8 ميجا)",
            version = "V4.40.H265",
            primaryProcessor = ReceiverProcessor.GX6605S,
            processorFamilyFilter = "GX",
            compatibleProcessors = listOf("GX6605H (8M)", "GX6605D (8M)"),
            multiProcessorNoteAr = "يعمل على معالجات GX6605H و GX6605D بمساحة فلاشة 8 ميجا ودعم كودك H.265",
            flashSize = FlashMemorySize.MB_8,
            boardSignature = "GX6605H_HEVC_8M",
            ddrRam = "DDR3 1Gb",
            egyptianModels = listOf("سيناتور S3030 8M", "تايجر T8 ميني 8M", "ستار لايف بلس 8M"),
            defaultMode = FirmwareMode.USB_ALL_CODE,
            fileExtension = "bin",
            featuresAr = listOf("دعم قنوات H.265", "ترجمة DVB وقوائم عربية كاملة", "دعم USB LAN"),
            warningAr = "فلاشة 8 ميجا (25Q64) فقط"
        ),
        ReceiverFirmwarePackage(
            id = "gx_6621_6622_16m",
            titleAr = "سوفت GX6621 / GX6622 إكستريم (16 ميجا فأكثر)",
            version = "V5.60.EXT",
            primaryProcessor = ReceiverProcessor.GX6605S,
            processorFamilyFilter = "GX",
            compatibleProcessors = listOf("GX6621", "GX6622"),
            multiProcessorNoteAr = "ملف مشترك بين معالجات GX6621 و GX6622 سعة 16 ميجا لأنظمة Forever / Orca",
            flashSize = FlashMemorySize.MB_16_PLUS,
            boardSignature = "GX6622_EXT_16M",
            ddrRam = "DDR3 2Gb",
            egyptianModels = listOf("ستارسات 2090 إكستريم", "سيناتور A100", "كيوماكس H8"),
            defaultMode = FirmwareMode.USB_ALL_CODE,
            fileExtension = "bin",
            featuresAr = listOf("سيرفر Forever / Mars", "جودة صورة فائقة Full HD", "تطبيقات NetLink & Apollo"),
            warningAr = "للفلاشات 16 ميجا (25Q128) فقط"
        ),

        // --- ALi FAMILY ---
        ReceiverFirmwarePackage(
            id = "ali_3510_c_d_e_4m",
            titleAr = "سوفت معالج ALi 3510C / 3510D / 3510E (فلاشة 4 ميجا)",
            version = "V3.75.ALI",
            primaryProcessor = ReceiverProcessor.ALI_3510,
            processorFamilyFilter = "ALi",
            compatibleProcessors = listOf("ALi 3510C", "ALi 3510D", "ALi 3510E"),
            multiProcessorNoteAr = "متوافق مع عائلة ALi 3510 (C / D / E) فلاشة 4 ميجا — يقبل عبر USB أو لودر ALi Upgrade",
            flashSize = FlashMemorySize.MB_4,
            boardSignature = "ALI3510C_GS_4M",
            ddrRam = "DDR2 512Mb",
            egyptianModels = listOf("كيوماكس MST-999 V1/V2/V3", "ترومان 9090 أوبشن", "تايجر AG"),
            defaultMode = FirmwareMode.USB_ALL_CODE,
            fileExtension = "abs",
            featuresAr = listOf("حل مشكلة اللمبة الحمراء بلودر RS232", "تشغيل سيرفرات CCCam & Newcamd", "دعم ملفات القنوات UDF"),
            warningAr = "فلاشة 4 ميجا (25Q32) — امتداد .abs أو .bin"
        ),
        ReceiverFirmwarePackage(
            id = "ali_3511_3516_8m",
            titleAr = "سوفت معالج ALi 3511 / ALi 3516 (فلاشة 8 ميجا)",
            version = "V4.88.GS",
            primaryProcessor = ReceiverProcessor.ALI_3510,
            processorFamilyFilter = "ALi",
            compatibleProcessors = listOf("ALi 3511", "ALi 3516"),
            multiProcessorNoteAr = "سوفت جي شير مشترك لمعالجات ALi 3511 و ALi 3516 بمساحة 8 ميجا",
            flashSize = FlashMemorySize.MB_8,
            boardSignature = "ALI3516_GS_8M",
            ddrRam = "DDR3 1Gb",
            egyptianModels = listOf("كيوماكس H3 / H4 / H5 / H7", "جيانت 2500 HD", "ستارسات 8800 HD"),
            defaultMode = FirmwareMode.USB_ALL_CODE,
            fileExtension = "bin",
            featuresAr = listOf("تفعيل سيرفر G-Share & Forever", "تحديث شفرات Auto Biss", "استقرار على الواي فاي والكابل"),
            warningAr = "مخصص لفلاشة 8 ميجا (25Q64) فقط — استخدم AllCode للتحديث"
        ),
        ReceiverFirmwarePackage(
            id = "ali_2661_forever_16m",
            titleAr = "سوفت ALi 2661 فوريفر 4K الأصلي (16 ميجا فأكثر)",
            version = "V2.10.4K",
            primaryProcessor = ReceiverProcessor.ALI_2661,
            processorFamilyFilter = "ALi",
            compatibleProcessors = listOf("ALi 2661"),
            multiProcessorNoteAr = "خاص بمعالج ALi 2661 فئة الـ 4K بفلاشة 16 ميجا فقط",
            flashSize = FlashMemorySize.MB_16_PLUS,
            boardSignature = "ALI2661_FOREVER_16M",
            ddrRam = "DDR4 2Gb / 4Gb",
            egyptianModels = listOf("سيناتور A10 / A20 / هالك", "ستارسات 200 إكستريم 4K", "تايجر وان مليون V3"),
            defaultMode = FirmwareMode.USB_ALL_CODE,
            fileExtension = "bin",
            featuresAr = listOf("دعم 4K 60fps & HDR10", "سيرفر Forever Pro + Apollo", "تشغيل القنوات الصوتية بدقة"),
            warningAr = "معالج ALi 2661 سعة 16 ميجا (25Q128) فقط — ممنوع تمريره لـ 3516"
        ),

        // --- MONTAGE FAMILY ---
        ReceiverFirmwarePackage(
            id = "montage_cs6001_vt6000_4m",
            titleAr = "سوفت مونتاج Montage CS6001 / VT6000 (فلاشة 4 ميجا)",
            version = "V2.35.MT",
            primaryProcessor = ReceiverProcessor.MONTAGE,
            processorFamilyFilter = "Montage",
            compatibleProcessors = listOf("Montage CS6001", "Montage VT6000"),
            multiProcessorNoteAr = "يعمل على معالجات مونتاج CS6001 و VT6000 فلاشة 4 ميجا بمصر",
            flashSize = FlashMemorySize.MB_4,
            boardSignature = "M88CS6001_4M",
            ddrRam = "DDR2 512Mb",
            egyptianModels = listOf("كايرو سات ميني", "ترومان M1", "فري بوكس مونتاج", "إيكولينك تورنيدو"),
            defaultMode = FirmwareMode.USB_ALL_CODE,
            fileExtension = "bin",
            featuresAr = listOf("إصلاح فقدان الإشارة الوهمي", "ملف قنوات نايل سات حديث", "دعم فلاشة RT5370"),
            warningAr = "فلاشة 4 ميجا (25Q32) فقط"
        ),
        ReceiverFirmwarePackage(
            id = "montage_cs8001_8008_8m",
            titleAr = "سوفت مونتاج Montage CS8001 / CS8008 (فلاشة 8 ميجا)",
            version = "V3.50.MT8",
            primaryProcessor = ReceiverProcessor.MONTAGE,
            processorFamilyFilter = "Montage",
            compatibleProcessors = listOf("Montage CS8001", "Montage CS8008"),
            multiProcessorNoteAr = "ملف مشترك لبوردات مونتاج الحديثة CS8001 و CS8008 سعة 8 ميجا الداعمة لـ H.265",
            flashSize = FlashMemorySize.MB_8,
            boardSignature = "M88CS8001_8M",
            ddrRam = "DDR3 1Gb",
            egyptianModels = listOf("ريدلاين M8 مونتاج", "تايجر مونتاج 8M", "صن بوكس HD"),
            defaultMode = FirmwareMode.USB_ALL_CODE,
            fileExtension = "bin",
            featuresAr = listOf("تفعيل الصوتيات و IPTV", "دعم H.265 HEVC", "تشغيل بلوتوث وواي فاي مدمج"),
            warningAr = "فلاشة 8 ميجا (25Q64) فقط"
        ),

        // --- NOVATEK FAMILY ---
        ReceiverFirmwarePackage(
            id = "novatek_78306_78316_8m",
            titleAr = "سوفت نوفاتيك Novatek NT78306 / NT78316 (فلاشة 8 ميجا)",
            version = "V2.80.NVT",
            primaryProcessor = ReceiverProcessor.NOVATEK,
            processorFamilyFilter = "Novatek",
            compatibleProcessors = listOf("Novatek NT78306", "Novatek NT78316"),
            multiProcessorNoteAr = "متوافق مع معالجات نوفاتيك NT78306 و NT78316 فلاشة 8 ميجا",
            flashSize = FlashMemorySize.MB_8,
            boardSignature = "NVT_78306_8M",
            ddrRam = "DDR3 1Gb",
            egyptianModels = listOf("سيناتور N1", "ماتريكس نوفاتيك", "ريد وان 78306"),
            defaultMode = FirmwareMode.USB_ALL_CODE,
            fileExtension = "bin",
            featuresAr = listOf("واجهة سريعة وخفيفة", "دعم ملفات القنوات SDX", "دعم تايم شيفت وصوتيات"),
            warningAr = "فلاشة 8 ميجا (25Q64) فقط"
        ),

        // --- AVAILINK + CROSS-CPU COMBO ---
        ReceiverFirmwarePackage(
            id = "availink_2507_combo_8m",
            titleAr = "سوفت أفالينك AVL2507 + صن بلس 2507 (كومبو 8 ميجا)",
            version = "V4.05.AVL",
            primaryProcessor = ReceiverProcessor.AVALINK,
            processorFamilyFilter = "Availink",
            compatibleProcessors = listOf("Availink AVL2507", "Sunplus 2507"),
            multiProcessorNoteAr = "ملف هجين متوافق مع بوردات Availink AVL2507 وبوردات Sunplus 2507 المتطابقة في البين أوت 8 ميجا",
            flashSize = FlashMemorySize.MB_8,
            boardSignature = "AVL2507_SP2507_8M",
            ddrRam = "DDR3 1Gb",
            egyptianModels = listOf("سيناتور AVL", "نوفا 2507 AVL", "سبايدر فوريفر ميني"),
            defaultMode = FirmwareMode.USB_ALL_CODE,
            fileExtension = "bin",
            featuresAr = listOf("حل مشكلة عدم قبول السوفت", "تفعيل سيرفر Forever / Nashare", "توافق تام مع الريموت الأصلي"),
            warningAr = "فلاشة 8 ميجا (25Q64) — يراجع رقم البوردة قبل التمرير"
        ),

        // --- HISILICON / ANDROID ---
        ReceiverFirmwarePackage(
            id = "hisi_3798_16m_plus",
            titleAr = "سوفت هايسيليكون Hi3798MV200 أندرويد 4K (16 ميجا فأكثر / eMMC)",
            version = "V9.10.HISI",
            primaryProcessor = ReceiverProcessor.HISILICON,
            processorFamilyFilter = "HiSilicon",
            compatibleProcessors = listOf("HiSilicon Hi3798MV200"),
            multiProcessorNoteAr = "خاص بمعالجات HiSilicon Hi3798MV200 الأندرويد ذات الذاكرة الكبيرة فقط",
            flashSize = FlashMemorySize.MB_16_PLUS,
            boardSignature = "HI3798MV200_4K",
            ddrRam = "DDR4 2Gb + eMMC 8Gb",
            egyptianModels = listOf("كيوماكس H9 / H10 أندرويد", "تايجر X100 4K", "أيكون أيرون برو"),
            defaultMode = FirmwareMode.USB_ALL_CODE,
            fileExtension = "bin",
            featuresAr = listOf("تحديث نظام الأندرويد و DVB", "سيرفر Orca / Forever", "دعم ملفات القنوات XML و DB"),
            warningAr = "خاص بأجهزة HiSilicon أندرويد 16 ميجا فأكثر / eMMC فقط"
        )
    )
}

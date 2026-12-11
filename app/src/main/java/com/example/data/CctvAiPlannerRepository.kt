package com.example.data

import android.graphics.Bitmap
import android.util.Log
import com.example.model.CableRoutingMode
import com.example.model.CameraLens
import com.example.model.CameraNode
import com.example.model.CctvProject
import com.example.model.MaterialItem
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

private const val TAG = "CctvAiPlanner"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class CctvAiPlannerRepository {

    private val cctvPlanSchema = Schema.obj(
        properties = mapOf(
            "siteName" to Schema.string(description = "Short Arabic name for the surveyed space"),
            "spaceType" to Schema.string(description = "Type of space in Arabic e.g. متجر، شقة، مخزن، مكتب، جراج"),
            "estimatedWidthMeters" to Schema.double(description = "Accurate room width in meters estimated from architectural references"),
            "estimatedLengthMeters" to Schema.double(description = "Accurate room length in meters estimated from architectural references"),
            "dvrPositionX" to Schema.double(description = "Normalized X position 0.04..0.96 for DVR/NVR rack"),
            "dvrPositionY" to Schema.double(description = "Normalized Y position 0.04..0.96 for DVR/NVR rack"),
            "aiSummary" to Schema.string(description = "Concise Arabic engineering analysis explaining blind spots, lens choice, and metric cable routing"),
            "cameras" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "label" to Schema.string(description = "Arabic label e.g. كاميرا 1 - المدخل"),
                        "xNorm" to Schema.double(description = "Normalized X coordinate 0.04..0.96 on floor plan"),
                        "yNorm" to Schema.double(description = "Normalized Y coordinate 0.04..0.96 on floor plan"),
                        "angleDeg" to Schema.double(description = "Aim direction in degrees 0=Right, 90=Down, 180=Left, 270=Up"),
                        "lensMm" to Schema.double(description = "Lens focal length in mm: 2.8, 3.6, 6.0, or 8.0"),
                        "fovDeg" to Schema.double(description = "Field of view cone in degrees matching lensMm"),
                        "rangeMeters" to Schema.double(description = "Effective viewing distance in meters"),
                        "mountHeightMeters" to Schema.double(description = "Recommended camera mounting height in meters"),
                        "cameraType" to Schema.string(description = "Camera model e.g. Dome 5MP, Bullet 5MP IR")
                    )
                ),
                description = "Recommended CCTV camera placements covering entrances, blind spots, and corridors"
            ),
            "extraMaterials" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "name" to Schema.string(description = "Material name in Arabic"),
                        "quantity" to Schema.integer(description = "Quantity integer"),
                        "unit" to Schema.string(description = "Unit in Arabic e.g. قطعة، متر، لفة"),
                        "category" to Schema.string(description = "Category in Arabic e.g. كابلات، تثبيت، طاقة، تسجيل")
                    )
                ),
                description = "Additional site-specific accessories such as wall brackets, weatherproof boxes, UPS, or trunking"
            )
        ),
        optionalProperties = listOf("extraMaterials")
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = cctvPlanSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) return false
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary AI model timed out; failing over to flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary AI model transient failure; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun analyzeSpaceAndBuildPlan(
        sitePhotos: List<Bitmap>,
        userSiteName: String,
        userWidthMeters: Double?,
        userLengthMeters: Double?,
        ceilingHeightMeters: Double,
        cableType: String,
        routingMode: CableRoutingMode,
        extraNotes: String
    ): CctvProject {
        require(sitePhotos.isNotEmpty()) { "يرجى التقاط أو اختيار صورة واحدة على الأقل للمكان." }

        val scaledPhotos = sitePhotos.take(3).map { scaleBitmapForAi(it) }
        val dimsHint = buildString {
            if (userWidthMeters != null && userLengthMeters != null) {
                append("الأبعاد الفعلية المقاسة للمكان: العرض = $userWidthMeters متر، الطول = $userLengthMeters متر، ارتفاع السقف = $ceilingHeightMeters متر. التزم بهذه الأبعاد بدقة. ")
            } else {
                append("قدّر الأبعاد بالمتر بدقة هندسية باستخدام العناصر المرجعية في الصورة (عرض الباب القياسي 0.90م، ارتفاع الباب 2.10م، بلاط الأرضية غالباً 0.60م×0.60م، ارتفاع السقف $ceilingHeightMeters متر). ")
            }
            append("نوع السلك: $cableType، طريقة التمديد: ${routingMode.labelAr}. ")
            if (userSiteName.isNotBlank()) append("اسم الموقع: $userSiteName. ")
            if (extraNotes.isNotBlank()) append("ملاحظات الفني: $extraNotes. ")
        }

        val promptText = """
            أنت مهندس تخطيط أنظمة كاميرات مراقبة (CCTV) محترف ودقيق في المسافات بالمتر.
            حلل صور المساحة المرفقة وحدد بدقة:
            1. أماكن تركيب الكاميرات على الحوائط والزوايا (xNorm من 0.04 إلى 0.96، و yNorm من 0.04 إلى 0.96) لتغطية المداخل والزوايا الميتة والكاشير والممرات دون مناطق عمياء.
            2. عدسة كل كاميرا المناسبة للمسافة (lensMm: 2.8 للغرف القريبة/المداخل بزاوية 103°، 3.6 للغرف المتوسطة بزاوية 82°، 6.0 أو 8.0 للممرات الطويلة والمخازن) مع زاوية التوجيه (angleDeg) وارتفاع التركيب المناسب بالمتر (mountHeightMeters).
            3. أنسب مكان آمن ومخفي لوضع جهاز التسجيل (DVR/NVR) قريب من الكهرباء والراوتر.
            4. ملخص هندسي بالعربية يوضح المسافات بالمتر وسبب اختيار كل عدسة ومسار السلك.
            $dimsHint
            أخرج النتيجة بصيغة JSON مطابقة للمخطط المطلوب فقط.
        """.trimIndent()

        val inputContent = content {
            scaledPhotos.forEach { bmp -> image(bmp) }
            text(promptText)
        }

        val jsonString = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(inputContent).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("لم يُرجع نموذج الذكاء الاصطناعي بيانات صالحة.")
        }

        val json = JSONObject(jsonString)
        val width = userWidthMeters ?: ((json.optDouble("estimatedWidthMeters", 8.0).coerceIn(2.0, 200.0) * 10.0).roundToInt() / 10.0)
        val length = userLengthMeters ?: ((json.optDouble("estimatedLengthMeters", 10.0).coerceIn(2.0, 200.0) * 10.0).roundToInt() / 10.0)
        val dvrX = json.optDouble("dvrPositionX", 0.12).coerceIn(0.04, 0.96)
        val dvrY = json.optDouble("dvrPositionY", 0.12).coerceIn(0.04, 0.96)
        val siteName = userSiteName.ifBlank { json.optString("siteName", "موقع مراقبة") }
        val spaceType = json.optString("spaceType", "مساحة داخلية")
        val summary = json.optString("aiSummary", "")

        val rawCameras = mutableListOf<CameraNode>()
        val camArray = json.optJSONArray("cameras")
        if (camArray != null) {
            for (i in 0 until camArray.length()) {
                val obj = camArray.getJSONObject(i)
                val lens = CameraLens.nearest(obj.optDouble("lensMm", 3.6))
                val range = obj.optDouble("rangeMeters", lens.effectiveRangeMeters).coerceIn(2.0, 50.0)
                val mountH = obj.optDouble("mountHeightMeters", (ceilingHeightMeters - 0.3).coerceAtLeast(2.2))
                    .coerceIn(1.8, ceilingHeightMeters)
                rawCameras.add(
                    CameraNode(
                        label = obj.optString("label", "كاميرا ${i + 1}"),
                        xNorm = obj.optDouble("xNorm", 0.5).coerceIn(0.04, 0.96),
                        yNorm = obj.optDouble("yNorm", 0.5).coerceIn(0.04, 0.96),
                        angleDeg = obj.optDouble("angleDeg", 90.0),
                        fovDeg = obj.optDouble("fovDeg", lens.fovDeg).coerceIn(35.0, 120.0),
                        rangeMeters = (range * 10.0).roundToInt() / 10.0,
                        cableMeters = 10.0,
                        cameraType = obj.optString("cameraType", "Dome 5MP"),
                        lensMm = lens.mm,
                        mountHeightMeters = (mountH * 10.0).roundToInt() / 10.0
                    )
                )
            }
        }

        val extraMats = mutableListOf<MaterialItem>()
        val extraArr = json.optJSONArray("extraMaterials")
        if (extraArr != null) {
            for (i in 0 until extraArr.length()) {
                val obj = extraArr.getJSONObject(i)
                val name = obj.optString("name", "").trim()
                if (name.isNotEmpty()) {
                    extraMats.add(
                        MaterialItem(
                            name = name,
                            quantity = obj.optLong("quantity", 1L).coerceAtLeast(1L),
                            unit = obj.optString("unit", "قطعة"),
                            category = obj.optString("category", "إضافات")
                        )
                    )
                }
            }
        }

        val initialProject = CctvProject(
            siteName = siteName,
            spaceType = spaceType,
            roomWidthMeters = width,
            roomLengthMeters = length,
            ceilingHeightMeters = ceilingHeightMeters,
            cableType = cableType,
            dvrPositionX = dvrX,
            dvrPositionY = dvrY,
            aiSummary = summary,
            cameras = rawCameras
        )

        return recalculateProjectEngineering(initialProject, routingMode, extraMats)
    }

    /**
     * Computes accurate cable lengths in meters:
     * - WALL_PERIMETER: Follows actual walls around the room perimeter + vertical riser drop from ceiling to DVR rack + camera mount height drop + 1.5m service loop.
     * - CEILING_DIRECT: Straight diagonal across ceiling tray + vertical drops + 1.5m service loop.
     */
    fun recalculateProjectEngineering(
        project: CctvProject,
        routingMode: CableRoutingMode = CableRoutingMode.WALL_PERIMETER,
        extraMaterials: List<MaterialItem> = emptyList()
    ): CctvProject {
        val dvrX = project.dvrPositionX.coerceIn(0.02, 0.98)
        val dvrY = project.dvrPositionY.coerceIn(0.02, 0.98)
        val w = project.roomWidthMeters
        val l = project.roomLengthMeters
        val dvrXM = dvrX * w
        val dvrYM = dvrY * l

        val updatedCameras = project.cameras.map { cam ->
            val camXM = cam.xNorm * w
            val camYM = cam.yNorm * l

            // Horizontal distance in meters along selected routing discipline
            val horizontalMeters = when (routingMode) {
                CableRoutingMode.WALL_PERIMETER -> {
                    // Route along perimeter walls: shortest clockwise vs counter-clockwise wall path or orthogonal wall trace
                    val directWall = abs(camXM - dvrXM) + abs(camYM - dvrYM)
                    // Add corner bend allowance (0.25m per 90° bend)
                    val cornerAllowance = if (abs(camXM - dvrXM) > 0.3 && abs(camYM - dvrYM) > 0.3) 0.5 else 0.25
                    directWall + cornerAllowance
                }
                CableRoutingMode.CEILING_DIRECT -> {
                    hypot(camXM - dvrXM, camYM - dvrYM)
                }
            }

            // Vertical drops: DVR sits typically at ~1.5m height -> goes up to ceilingHeightMeters,
            // plus drop/rise at camera to cam.mountHeightMeters, plus 1.5m service slack for BNC/RJ45 termination
            val dvrVerticalRise = abs(project.ceilingHeightMeters - 1.5).coerceAtLeast(0.5)
            val camVerticalDrop = abs(project.ceilingHeightMeters - cam.mountHeightMeters).coerceAtLeast(0.3)
            val terminationSlack = 1.5

            val exactMeters = horizontalMeters + dvrVerticalRise + camVerticalDrop + terminationSlack
            val roundedCable = (exactMeters * 10.0).roundToInt() / 10.0
            cam.copy(cableMeters = roundedCable)
        }

        val netCableMeters = updatedCameras.sumOf { it.cableMeters }
        // 8% installation wastage/margin for curves & wall irregularities
        val totalMetersWithMargin = ((netCableMeters * 1.08) * 10.0).roundToInt() / 10.0
        val camCount = updatedCameras.size.toLong()
        val dvrChannels = when {
            camCount <= 4L -> 4
            camCount <= 8L -> 8
            camCount <= 16L -> 16
            else -> 32
        }

        val isIpCat6 = project.cableType.contains("CAT6", ignoreCase = true) ||
            project.cableType.contains("IP", ignoreCase = true)

        val materials = mutableListOf<MaterialItem>()
        if (camCount > 0L) {
            val domeCount = updatedCameras.count { !it.cameraType.contains("Bullet", ignoreCase = true) }.toLong()
            val bulletCount = camCount - domeCount
            if (domeCount > 0L) {
                materials.add(MaterialItem("كاميرا داخلية Dome 5MP / IP", domeCount, "قطعة", "كاميرات"))
            }
            if (bulletCount > 0L) {
                materials.add(MaterialItem("كاميرا خارجية Bullet مقاومة للعوامل", bulletCount, "قطعة", "كاميرات"))
            }
            materials.add(
                MaterialItem(
                    name = if (isIpCat6) "جهاز تسجيل شبكي NVR $dvrChannels قناة" else "جهاز تسجيل DVR $dvrChannels قناة",
                    quantity = 1L,
                    unit = "جهاز",
                    category = "تسجيل"
                )
            )
            val hddTb = if (camCount <= 4L) "1TB" else if (camCount <= 8L) "2TB" else "4TB"
            materials.add(MaterialItem("هارد ديسك مراقبة WD Purple $hddTb", 1L, "قطعة", "تسجيل"))
            materials.add(
                MaterialItem(
                    name = if (isIpCat6) "سلك شبكة Cat6 نحاس صافي" else "سلك كاميرات ${project.cableType}",
                    quantity = ceil(totalMetersWithMargin).toLong().coerceAtLeast(10L),
                    unit = "متر",
                    category = "كابلات"
                )
            )
            if (isIpCat6) {
                materials.add(MaterialItem("سويتش PoE $dvrChannels بورت", 1L, "قطعة", "طاقة وشبكة"))
                materials.add(MaterialItem("أرجات شبكة RJ45 Cat6", camCount * 2L + 2L, "قطعة", "توصيلات"))
            } else {
                materials.add(MaterialItem("كونيكتور BNC نحاس عالي الجودة", camCount * 2L, "قطعة", "توصيلات"))
                materials.add(MaterialItem("جاك باور DC ذكر/أنثى", camCount * 2L, "قطعة", "توصيلات"))
                val amps = (camCount * 1.5).roundToInt().coerceAtLeast(5)
                materials.add(MaterialItem("باور سبلاي مركزي 12V / ${amps}A", 1L, "قطعة", "طاقة وشبكة"))
            }
            materials.add(MaterialItem("بوكس حماية كاميرا PVC 10x10", camCount, "قطعة", "تثبيت"))
            val trunkingCount = ceil(totalMetersWithMargin / 2.0).toLong().coerceAtLeast(2L)
            materials.add(MaterialItem("دكت / مجرى سلك PVC 2 متر", trunkingCount, "عود", "تثبيت"))
            materials.add(MaterialItem("مشترك كهرباء + فيش ثلاثي", 1L, "قطعة", "طاقة وشبكة"))
            materials.add(MaterialItem("كابل HDMI لربط الشاشة", 1L, "قطعة", "تسجيل"))
        }

        extraMaterials.forEach { extra ->
            if (materials.none { it.name.equals(extra.name, ignoreCase = true) }) {
                materials.add(extra)
            }
        }

        return project.copy(
            totalCableMeters = totalMetersWithMargin,
            cameras = updatedCameras,
            materials = materials
        )
    }

    private fun scaleBitmapForAi(bitmap: Bitmap): Bitmap {
        val maxSide = 1280
        val width = bitmap.width
        val height = bitmap.height
        if (width <= maxSide && height <= maxSide) return bitmap
        val ratio = width.toFloat() / height.toFloat()
        val targetW: Int
        val targetH: Int
        if (width >= height) {
            targetW = maxSide
            targetH = (maxSide / ratio).toInt().coerceAtLeast(1)
        } else {
            targetH = maxSide
            targetW = (maxSide * ratio).toInt().coerceAtLeast(1)
        }
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }
}

package com.example.data

import android.graphics.Bitmap
import android.util.Log
import com.example.model.SatChannel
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

private const val TAG = "ChannelAiExtractor"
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

data class ExtractedChannelPhotoResult(
    val satelliteName: String,
    val channels: List<SatChannel>
)

class ChannelAiExtractorRepository {

    private val channelListSchema = Schema.obj(
        properties = mapOf(
            "satelliteName" to Schema.string(description = "Detected satellite name e.g. Nilesat 7.0°W or Badr 26.0°E"),
            "channels" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "number" to Schema.integer(description = "Channel order number"),
                        "name" to Schema.string(description = "Channel name exactly as shown"),
                        "frequency" to Schema.integer(description = "Transponder frequency in MHz e.g. 11747"),
                        "polarity" to Schema.enumeration(listOf("V", "H"), description = "V for Vertical, H for Horizontal"),
                        "symbolRate" to Schema.integer(description = "Symbol rate e.g. 27500"),
                        "category" to Schema.string(description = "Arabic category e.g. رياضة، أخبار، ديني، مسلسلات، عام"),
                        "scrambled" to Schema.boolean(description = "True if channel shows lock/dollar sign")
                    )
                ),
                description = "All channels visible in the uploaded photo or spreadsheet screenshot"
            )
        )
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = channelListSchema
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
            Log.w(TAG, "Primary AI model timed out; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary AI model transient failure; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun extractChannelsFromPhotos(photos: List<Bitmap>): ExtractedChannelPhotoResult {
        require(photos.isNotEmpty()) { "يرجى اختيار صورة واحدة على الأقل." }
        val scaled = photos.take(3).map { scaleForAi(it) }

        val promptText = """
            استخرج جميع قنوات الستالايت الظاهرة في الصور المرفقة (سواء كانت صورة شاشة التلفزيون/الرسيفر، ورقة ترددات، أو لقطة شاشة من ملف إكسيل).
            لكل قناة استخرج:
            - الرقم والاسم بدقة (بالعربية أو الإنجليزية كما هو ظاهر)
            - التردد بالميجاهرتز (إذا لم يظهر التردد في الصورة، استنتج أقرب تردد معروف للقناة على نايل سات أو اكتب 11747)
            - الاستقطاب (V أو H) ومعدل الترميز (غالباً 27500)
            - التصنيف بالعربية (رياضة، أخبار، ديني، أطفال، أفلام، مسلسلات، عام) وهل هي مشفرة أم لا.
            أخرج النتيجة بصيغة JSON مطابقة للمخطط فقط.
        """.trimIndent()

        val input = content {
            scaled.forEach { image(it) }
            text(promptText)
        }

        val jsonStr = runWithFallback { model ->
            val buf = StringBuilder()
            model.generateContentStream(input).collect { chunk ->
                buf.append(chunk.text.orEmpty())
            }
            buf.toString()
        }

        if (jsonStr.isBlank()) throw IllegalStateException("لم يتم استخراج أي قنوات من الصورة.")
        val json = JSONObject(jsonStr)
        val satName = json.optString("satelliteName", "Nilesat 7.0°W").ifBlank { "Nilesat 7.0°W" }
        val arr = json.optJSONArray("channels")
        val list = mutableListOf<SatChannel>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val name = obj.optString("name", "").trim()
                if (name.isBlank()) continue
                list.add(
                    SatChannel(
                        number = obj.optLong("number", (i + 1).toLong()),
                        name = name.take(50),
                        frequency = obj.optLong("frequency", 11747L).coerceIn(3000L, 13500L),
                        polarity = if (obj.optString("polarity", "V").uppercase().startsWith("H")) "H" else "V",
                        symbolRate = obj.optLong("symbolRate", 27500L).coerceIn(500L, 45000L),
                        category = obj.optString("category", "عام").take(30),
                        favorite = false,
                        scrambled = obj.optBoolean("scrambled", false)
                    )
                )
            }
        }
        return ExtractedChannelPhotoResult(satName, list)
    }

    private fun scaleForAi(bitmap: Bitmap): Bitmap {
        val maxSide = 1280
        if (bitmap.width <= maxSide && bitmap.height <= maxSide) return bitmap
        val ratio = bitmap.width.toFloat() / bitmap.height.toFloat()
        val w = if (bitmap.width >= bitmap.height) maxSide else (maxSide * ratio).toInt().coerceAtLeast(1)
        val h = if (bitmap.width >= bitmap.height) (maxSide / ratio).toInt().coerceAtLeast(1) else maxSide
        return Bitmap.createScaledBitmap(bitmap, w, h, true)
    }
}

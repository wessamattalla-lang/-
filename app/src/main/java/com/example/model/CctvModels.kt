package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class CameraLens(
    val mm: Double,
    val label: String,
    val fovDeg: Double,
    val effectiveRangeMeters: Double
) {
    WIDE_2_8(2.8, "2.8mm (زاوية واسعة)", 103.0, 9.0),
    STANDARD_3_6(3.6, "3.6mm (قياسي)", 82.0, 14.0),
    MEDIUM_6_0(6.0, "6.0mm (بعيد المدى)", 54.0, 22.0),
    ZOOM_8_0(8.0, "8.0mm (تركيز بعيد)", 40.0, 32.0);

    companion object {
        fun nearest(mm: Double): CameraLens =
            entries.minByOrNull { kotlin.math.abs(it.mm - mm) } ?: STANDARD_3_6
    }
}

enum class CableRoutingMode(val labelAr: String, val tagSuffix: String) {
    WALL_PERIMETER("تمديد على الحوائط والزوايا (أدق)", "جداري"),
    CEILING_DIRECT("تمديد مباشر في السقف / تري", "سقفي")
}

@Keep
@IgnoreExtraProperties
data class CameraNode(
    val label: String = "",
    val xNorm: Double = 0.5,
    val yNorm: Double = 0.5,
    val angleDeg: Double = 90.0,
    val fovDeg: Double = 82.0,
    val rangeMeters: Double = 14.0,
    val cableMeters: Double = 12.0,
    val cameraType: String = "Dome 5MP",
    val lensMm: Double = 3.6,
    val mountHeightMeters: Double = 3.0
)

@Keep
@IgnoreExtraProperties
data class MaterialItem(
    val name: String = "",
    val quantity: Long = 1L,
    val unit: String = "قطعة",
    val category: String = "كاميرات"
)

@Keep
@IgnoreExtraProperties
data class CctvProject(
    @DocumentId val id: String = "",
    val userId: String = "",
    val siteName: String = "",
    val spaceType: String = "",
    val roomWidthMeters: Double = 6.0,
    val roomLengthMeters: Double = 8.0,
    val ceilingHeightMeters: Double = 3.0,
    val cableType: String = "RG59+Power",
    val totalCableMeters: Double = 0.0,
    val dvrPositionX: Double = 0.12,
    val dvrPositionY: Double = 0.12,
    val aiSummary: String = "",
    val cameras: List<CameraNode> = emptyList(),
    val materials: List<MaterialItem> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

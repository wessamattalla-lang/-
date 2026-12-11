package com.example.ui.cctv

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.example.model.CableRoutingMode
import com.example.model.CctvProject
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.BlueprintCardBorder
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldLock
import com.example.ui.theme.SkySignal
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun CctvBlueprintCanvas(
    project: CctvProject,
    selectedCameraIndex: Int,
    routingMode: CableRoutingMode,
    onSelectCamera: (Int) -> Unit,
    onMoveCamera: (Int, Double, Double) -> Unit,
    onMoveDvr: (Double, Double) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentProject by rememberUpdatedState(project)
    val currentRouting by rememberUpdatedState(routingMode)
    var draggingTarget by remember { mutableStateOf<Int?>(null) }

    val labelPaint = remember {
        Paint().apply {
            color = android.graphics.Color.WHITE
            textSize = 27f
            isAntiAlias = true
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
    }
    val meterPaint = remember {
        Paint().apply {
            color = android.graphics.Color.parseColor("#38BDF8")
            textSize = 23f
            isAntiAlias = true
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.CENTER
        }
    }
    val cablePaint = remember {
        Paint().apply {
            color = android.graphics.Color.parseColor("#F59E0B")
            textSize = 22f
            isAntiAlias = true
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.CENTER
        }
    }
    val coordPaint = remember {
        Paint().apply {
            color = android.graphics.Color.parseColor("#00E5FF")
            textSize = 22f
            isAntiAlias = true
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.LEFT
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(330.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF060E24))
            .border(1.5.dp, BlueprintCardBorder, RoundedCornerShape(18.dp))
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val pad = 46f
                        val drawW = (size.width - pad * 2).coerceAtLeast(1f)
                        val drawH = (size.height - pad * 2).coerceAtLeast(1f)
                        val cameras = currentProject.cameras
                        var closestIdx = -1
                        var closestDist = Float.MAX_VALUE
                        cameras.forEachIndexed { idx, cam ->
                            val cx = pad + (cam.xNorm.toFloat() * drawW)
                            val cy = pad + (cam.yNorm.toFloat() * drawH)
                            val d = hypot(offset.x - cx, offset.y - cy)
                            if (d < closestDist && d < 66f) {
                                closestDist = d
                                closestIdx = idx
                            }
                        }
                        if (closestIdx >= 0) {
                            onSelectCamera(closestIdx)
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            val pad = 46f
                            val drawW = (size.width - pad * 2).coerceAtLeast(1f)
                            val drawH = (size.height - pad * 2).coerceAtLeast(1f)
                            val dvrX = pad + currentProject.dvrPositionX.toFloat() * drawW
                            val dvrY = pad + currentProject.dvrPositionY.toFloat() * drawH
                            if (hypot(offset.x - dvrX, offset.y - dvrY) < 58f) {
                                draggingTarget = -1
                                return@detectDragGestures
                            }
                            var closestIdx: Int? = null
                            var best = Float.MAX_VALUE
                            currentProject.cameras.forEachIndexed { idx, cam ->
                                val cx = pad + cam.xNorm.toFloat() * drawW
                                val cy = pad + cam.yNorm.toFloat() * drawH
                                val d = hypot(offset.x - cx, offset.y - cy)
                                if (d < best && d < 66f) {
                                    best = d
                                    closestIdx = idx
                                }
                            }
                            if (closestIdx != null) {
                                draggingTarget = closestIdx
                                onSelectCamera(closestIdx)
                            }
                        },
                        onDragEnd = { draggingTarget = null },
                        onDragCancel = { draggingTarget = null },
                        onDrag = { change, _ ->
                            val target = draggingTarget ?: return@detectDragGestures
                            change.consume()
                            val pad = 46f
                            val drawW = (size.width - pad * 2).coerceAtLeast(1f)
                            val drawH = (size.height - pad * 2).coerceAtLeast(1f)
                            val nx = ((change.position.x - pad) / drawW).toDouble().coerceIn(0.04, 0.96)
                            val ny = ((change.position.y - pad) / drawH).toDouble().coerceIn(0.04, 0.96)
                            if (target == -1) {
                                onMoveDvr(nx, ny)
                            } else {
                                onMoveCamera(target, nx, ny)
                            }
                        }
                    )
                }
        ) {
            val pad = 46f
            val drawW = (size.width - pad * 2).coerceAtLeast(1f)
            val drawH = (size.height - pad * 2).coerceAtLeast(1f)

            val roomW = currentProject.roomWidthMeters.toFloat().coerceAtLeast(1f)
            val roomL = currentProject.roomLengthMeters.toFloat().coerceAtLeast(1f)

            // 1. Scaled 1-meter architectural grid
            val meterStepX = drawW / roomW
            val meterStepY = drawH / roomL
            val visualStepX = if (meterStepX < 18f) meterStepX * 2f else meterStepX
            val visualStepY = if (meterStepY < 18f) meterStepY * 2f else meterStepY

            var gx = pad
            while (gx <= pad + drawW + 1f) {
                drawLine(Color(0xFF13264D), Offset(gx, pad), Offset(gx, pad + drawH), strokeWidth = 1.2f)
                gx += visualStepX.coerceAtLeast(18f)
            }
            var gy = pad
            while (gy <= pad + drawH + 1f) {
                drawLine(Color(0xFF13264D), Offset(pad, gy), Offset(pad + drawW, gy), strokeWidth = 1.2f)
                gy += visualStepY.coerceAtLeast(18f)
            }

            // Room outer wall perimeter
            drawRoundRect(
                color = SkySignal.copy(alpha = 0.78f),
                topLeft = Offset(pad, pad),
                size = Size(drawW, drawH),
                cornerRadius = CornerRadius(8f, 8f),
                style = Stroke(width = 3.5f)
            )

            // Meter dimension labels on top & bottom edges
            drawContext.canvas.nativeCanvas.drawText(
                "${currentProject.roomWidthMeters}m عرض",
                pad + drawW / 2f,
                pad - 12f,
                meterPaint
            )
            drawContext.canvas.nativeCanvas.drawText(
                "${currentProject.roomLengthMeters}m طول • ارتفاع ${currentProject.ceilingHeightMeters}m",
                pad + drawW / 2f,
                pad + drawH + 30f,
                meterPaint
            )

            val dvrPt = Offset(
                pad + currentProject.dvrPositionX.toFloat() * drawW,
                pad + currentProject.dvrPositionY.toFloat() * drawH
            )

            // 2. Cable routing paths (Wall Perimeter Manhattan vs Ceiling Direct)
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
            currentProject.cameras.forEach { cam ->
                val camPt = Offset(
                    pad + cam.xNorm.toFloat() * drawW,
                    pad + cam.yNorm.toFloat() * drawH
                )
                if (currentRouting == CableRoutingMode.WALL_PERIMETER) {
                    val elbowPt = Offset(camPt.x, dvrPt.y)
                    val cablePath = Path().apply {
                        moveTo(dvrPt.x, dvrPt.y)
                        lineTo(elbowPt.x, elbowPt.y)
                        lineTo(camPt.x, camPt.y)
                    }
                    drawPath(
                        path = cablePath,
                        color = AmberWarn.copy(alpha = 0.85f),
                        style = Stroke(width = 3f, pathEffect = dashEffect)
                    )
                    drawContext.canvas.nativeCanvas.drawText(
                        "${cam.cableMeters}m",
                        (dvrPt.x + camPt.x) / 2f,
                        (dvrPt.y - 8f).coerceIn(pad + 18f, pad + drawH - 8f),
                        cablePaint
                    )
                } else {
                    drawLine(
                        color = AmberWarn.copy(alpha = 0.85f),
                        start = dvrPt,
                        end = camPt,
                        strokeWidth = 3f,
                        pathEffect = dashEffect
                    )
                    drawContext.canvas.nativeCanvas.drawText(
                        "${cam.cableMeters}m",
                        (dvrPt.x + camPt.x) / 2f,
                        ((dvrPt.y + camPt.y) / 2f - 8f).coerceIn(pad + 18f, pad + drawH - 8f),
                        cablePaint
                    )
                }
            }

            // 3. Scaled Optical FOV Cones (1 meter = true room scale)
            val pxPerMeter = (drawW / roomW + drawH / roomL) / 2f
            currentProject.cameras.forEachIndexed { idx, cam ->
                val camPt = Offset(
                    pad + cam.xNorm.toFloat() * drawW,
                    pad + cam.yNorm.toFloat() * drawH
                )
                val isSelected = idx == selectedCameraIndex
                val coneRadius = (cam.rangeMeters.toFloat() * pxPerMeter).coerceIn(48f, drawW.coerceAtLeast(drawH) * 0.78f)
                val startAngle = (cam.angleDeg - cam.fovDeg / 2.0).toFloat()
                val sweep = cam.fovDeg.toFloat()

                drawArc(
                    color = if (isSelected) ElectricCyan.copy(alpha = 0.30f) else SkySignal.copy(alpha = 0.16f),
                    startAngle = startAngle,
                    sweepAngle = sweep,
                    useCenter = true,
                    topLeft = Offset(camPt.x - coneRadius, camPt.y - coneRadius),
                    size = Size(coneRadius * 2f, coneRadius * 2f)
                )

                val rad = Math.toRadians(cam.angleDeg)
                val endRay = Offset(
                    camPt.x + (cos(rad) * coneRadius * 0.65).toFloat(),
                    camPt.y + (sin(rad) * coneRadius * 0.65).toFloat()
                )
                drawLine(
                    color = if (isSelected) ElectricCyan else SkySignal.copy(alpha = 0.6f),
                    start = camPt,
                    end = endRay,
                    strokeWidth = 2f
                )
            }

            // 4. DVR Node
            drawRoundRect(
                color = EmeraldLock,
                topLeft = Offset(dvrPt.x - 24f, dvrPt.y - 16f),
                size = Size(48f, 32f),
                cornerRadius = CornerRadius(6f, 6f)
            )
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(dvrPt.x - 24f, dvrPt.y - 16f),
                size = Size(48f, 32f),
                cornerRadius = CornerRadius(6f, 6f),
                style = Stroke(width = 2f)
            )
            drawContext.canvas.nativeCanvas.drawText("DVR", dvrPt.x, dvrPt.y + 9f, labelPaint)

            // 5. Camera Nodes
            currentProject.cameras.forEachIndexed { idx, cam ->
                val camPt = Offset(
                    pad + cam.xNorm.toFloat() * drawW,
                    pad + cam.yNorm.toFloat() * drawH
                )
                val isSelected = idx == selectedCameraIndex
                drawCircle(
                    color = if (isSelected) ElectricCyan else Color(0xFF0E2954),
                    radius = if (isSelected) 20f else 17f,
                    center = camPt
                )
                drawCircle(
                    color = if (isSelected) Color.White else ElectricCyan,
                    radius = if (isSelected) 20f else 17f,
                    center = camPt,
                    style = Stroke(width = if (isSelected) 3.5f else 2f)
                )
                labelPaint.color = if (isSelected) android.graphics.Color.BLACK else android.graphics.Color.WHITE
                drawContext.canvas.nativeCanvas.drawText("C${idx + 1}", camPt.x, camPt.y + 9f, labelPaint)
                labelPaint.color = android.graphics.Color.WHITE
            }

            // 6. Selected Camera Exact Metric Coordinates Overlay
            val selCam = currentProject.cameras.getOrNull(selectedCameraIndex)
            if (selCam != null) {
                val xm = ((selCam.xNorm * currentProject.roomWidthMeters) * 10.0).roundToInt() / 10.0
                val ym = ((selCam.yNorm * currentProject.roomLengthMeters) * 10.0).roundToInt() / 10.0
                drawContext.canvas.nativeCanvas.drawText(
                    "C${selectedCameraIndex + 1}: X=${xm}m  Y=${ym}m  H=${selCam.mountHeightMeters}m  L=${selCam.lensMm}mm",
                    16f,
                    28f,
                    coordPaint
                )
            }
        }
    }
}

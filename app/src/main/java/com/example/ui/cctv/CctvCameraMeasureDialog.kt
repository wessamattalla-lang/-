package com.example.ui.cctv

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.BlueprintCardBorder
import com.example.ui.theme.DeepNavyBg
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldLock
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.tan

/**
 * Live CameraX + IMU pitch clinometer/rangefinder for measuring metric distances
 * from DVR rack to camera locations along walls/corridors.
 */
@Composable
fun CctvCameraMeasureDialog(
    cameraLabel: String,
    cameraMountHeightMeters: Double,
    ceilingHeightMeters: Double,
    onDismiss: () -> Unit,
    onApplyDistanceMeters: (horizontalMeters: Double, totalPathMeters: Double) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPerm = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPerm) {
            permLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    var eyeHeightMeters by remember { mutableDoubleStateOf(1.55) }
    var downwardPitchDeg by remember { mutableDoubleStateOf(18.0) }
    var sensorActive by remember { mutableStateOf(false) }
    val recordedSegments = remember { mutableStateListOf<Double>() }

    DisposableEffect(context) {
        val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val rotVector = sensorManager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val accelSensor = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val magSensor = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

        val gravity = FloatArray(3)
        val geomagnetic = FloatArray(3)
        val rotationMatrix = FloatArray(9)
        val remappedMatrix = FloatArray(9)
        val orientationAngles = FloatArray(3)
        var hasGravity = false
        var hasMag = false

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                    }
                    Sensor.TYPE_ACCELEROMETER -> {
                        System.arraycopy(event.values, 0, gravity, 0, 3)
                        hasGravity = true
                        if (!hasMag || rotVector != null) return
                        if (!SensorManager.getRotationMatrix(rotationMatrix, null, gravity, geomagnetic)) return
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        System.arraycopy(event.values, 0, geomagnetic, 0, 3)
                        hasMag = true
                        if (!hasGravity || rotVector != null) return
                        if (!SensorManager.getRotationMatrix(rotationMatrix, null, gravity, geomagnetic)) return
                    }
                }
                SensorManager.remapCoordinateSystem(
                    rotationMatrix,
                    SensorManager.AXIS_X,
                    SensorManager.AXIS_Z,
                    remappedMatrix
                )
                SensorManager.getOrientation(remappedMatrix, orientationAngles)
                // Positive values[1] means camera is pitched downward toward the base of the target wall/floor point.
                val rawDownPitch = Math.toDegrees(orientationAngles[1].toDouble())
                val clamped = rawDownPitch.coerceIn(2.5, 80.0)
                downwardPitchDeg = downwardPitchDeg + (clamped - downwardPitchDeg) * 0.25
                sensorActive = true
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        if (rotVector != null) {
            sensorManager.registerListener(listener, rotVector, SensorManager.SENSOR_DELAY_UI)
        } else {
            accelSensor?.let { sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
            magSensor?.let { sensorManager.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        }

        onDispose {
            sensorManager.unregisterListener(listener)
        }
    }

    val liveDistanceMeters = remember(eyeHeightMeters, downwardPitchDeg) {
        val rad = Math.toRadians(downwardPitchDeg.coerceIn(2.5, 80.0))
        val d = (eyeHeightMeters / tan(rad)).coerceIn(0.4, 85.0)
        (d * 10.0).roundToInt() / 10.0
    }

    val segmentsSumMeters = remember(recordedSegments.toList()) {
        (recordedSegments.sum() * 10.0).roundToInt() / 10.0
    }

    val effectiveHorizontalMeters = if (recordedSegments.isNotEmpty()) segmentsSumMeters else liveDistanceMeters

    val estimatedCableMeters = remember(effectiveHorizontalMeters, ceilingHeightMeters, cameraMountHeightMeters) {
        val dvrRise = abs(ceilingHeightMeters - 1.5).coerceAtLeast(0.5)
        val camDrop = abs(ceilingHeightMeters - cameraMountHeightMeters).coerceAtLeast(0.3)
        val raw = (effectiveHorizontalMeters + dvrRise + camDrop + 1.5) * 1.08
        (raw * 10.0).roundToInt() / 10.0
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(DeepNavyBg)
        ) {
            if (hasCameraPerm) {
                AndroidView(
                    factory = { ctx ->
                        val previewView = PreviewView(ctx)
                        val future = ProcessCameraProvider.getInstance(ctx)
                        future.addListener({
                            try {
                                val provider = future.get()
                                val preview = Preview.Builder().build().also {
                                    it.surfaceProvider = previewView.surfaceProvider
                                }
                                provider.unbindAll()
                                provider.bindToLifecycle(
                                    lifecycleOwner,
                                    CameraSelector.DEFAULT_BACK_CAMERA,
                                    preview
                                )
                            } catch (_: Exception) {
                            }
                        }, ContextCompat.getMainExecutor(ctx))
                        previewView
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Filled.CameraAlt, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(48.dp))
                    Text("يلزم إذن الكاميرا لفتح المتر البصري", style = MaterialTheme.typography.titleMedium)
                    Button(
                        onClick = { permLauncher.launch(Manifest.permission.CAMERA) },
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan)
                    ) {
                        Text("منح إذن الكاميرا", color = MaterialTheme.colorScheme.onPrimary)
                    }
                }
            }

            // Target reticle aimed at the floor corner beneath the camera / DVR point
            Canvas(modifier = Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                drawCircle(
                    color = ElectricCyan.copy(alpha = 0.9f),
                    radius = 44f,
                    center = Offset(cx, cy),
                    style = Stroke(width = 3f)
                )
                drawLine(ElectricCyan, Offset(cx - 64f, cy), Offset(cx - 22f, cy), strokeWidth = 3f)
                drawLine(ElectricCyan, Offset(cx + 22f, cy), Offset(cx + 64f, cy), strokeWidth = 3f)
                drawLine(ElectricCyan, Offset(cx, cy - 64f), Offset(cx, cy - 22f), strokeWidth = 3f)
                drawLine(ElectricCyan, Offset(cx, cy + 22f), Offset(cx, cy + 64f), strokeWidth = 3f)
                drawCircle(AmberWarn, radius = 6f, center = Offset(cx, cy))
            }

            // Top HUD Card
            Card(
                colors = CardDefaults.cardColors(containerColor = DeepNavyBg.copy(alpha = 0.88f)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(12.dp)
                    .border(1.dp, BlueprintCardBorder, RoundedCornerShape(16.dp))
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Filled.Straighten, contentDescription = null, tint = ElectricCyan)
                            Column {
                                Text("قياس المسافة بالمتر - $cameraLabel", style = MaterialTheme.typography.titleSmall, color = ElectricCyan)
                                Text(
                                    "وجّه النقطة الصفراء إلى قاعدة الحائط أسفل الكاميرا",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Filled.Close, contentDescription = "إغلاق المتر")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        MeasureStat("المسافة المباشرة", "$liveDistanceMeters م", ElectricCyan)
                        MeasureStat("مجموع الأضلاع", "$effectiveHorizontalMeters م", EmeraldLock)
                        MeasureStat("السلك المتوقع", "$estimatedCableMeters م", AmberWarn)
                    }

                    if (!sensorActive) {
                        Text(
                            "يمكنك تحريك منزلق زاوية الميل يدوياً للمعايرة (${downwardPitchDeg.roundToInt()}°)",
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberWarn
                        )
                        Slider(
                            value = downwardPitchDeg.toFloat(),
                            onValueChange = { downwardPitchDeg = it.toDouble() },
                            valueRange = 3f..75f,
                            colors = SliderDefaults.colors(thumbColor = ElectricCyan, activeTrackColor = ElectricCyan)
                        )
                    }
                }
            }

            // Bottom Controls Card
            Card(
                colors = CardDefaults.cardColors(containerColor = DeepNavyBg.copy(alpha = 0.92f)),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(12.dp)
                    .border(1.dp, BlueprintCardBorder, RoundedCornerShape(18.dp))
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Phone eye-level height calibration
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "ارتفاع الهاتف عن الأرض: ${((eyeHeightMeters * 100.0).roundToInt() / 100.0)} م",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = { eyeHeightMeters = (eyeHeightMeters - 0.05).coerceAtLeast(1.0) },
                                contentPadding = PaddingValues(horizontal = 10.dp)
                            ) { Text("-5 سم") }
                            OutlinedButton(
                                onClick = { eyeHeightMeters = (eyeHeightMeters + 0.05).coerceAtMost(2.2) },
                                contentPadding = PaddingValues(horizontal = 10.dp)
                            ) { Text("+5 سم") }
                        }
                    }

                    if (recordedSegments.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            itemsIndexed(recordedSegments) { idx, len ->
                                InputChip(
                                    selected = true,
                                    onClick = { recordedSegments.removeAt(idx) },
                                    label = { Text("ضلع ${idx + 1}: $len م ✕") }
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { recordedSegments.add(liveDistanceMeters) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("add_measured_segment_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("إضافة ضلع ($liveDistanceMeters م)")
                        }

                        if (recordedSegments.isNotEmpty()) {
                            IconButton(
                                onClick = { recordedSegments.clear() },
                                modifier = Modifier
                                    .size(48.dp)
                                    .border(1.dp, BlueprintCardBorder, RoundedCornerShape(12.dp))
                            ) {
                                Icon(Icons.Filled.RestartAlt, contentDescription = "مسح الأضلاع", tint = AmberWarn)
                            }
                        }
                    }

                    Button(
                        onClick = {
                            onApplyDistanceMeters(effectiveHorizontalMeters, estimatedCableMeters)
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldLock),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("apply_measured_distance_button")
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "تطبيق ($effectiveHorizontalMeters م) على $cameraLabel",
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MeasureStat(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium, color = color, fontWeight = FontWeight.Bold)
    }
}

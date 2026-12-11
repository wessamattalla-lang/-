package com.example.ui.compass

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.WindowManager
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.SatelliteAlignmentMath
import com.example.model.SatelliteCatalog
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.BlueprintCardBorder
import com.example.ui.theme.DeepNavyBg
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldLock
import com.google.android.gms.location.LocationServices
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun SatelliteCompassScreen(
    contentPadding: PaddingValues
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current

    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasLocationPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasCameraPerm = result[Manifest.permission.CAMERA] == true || hasCameraPerm
        hasLocationPerm = (result[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_FINE_LOCATION] == true) || hasLocationPerm
    }

    LaunchedEffect(Unit) {
        val toRequest = buildList {
            if (!hasCameraPerm) add(Manifest.permission.CAMERA)
            if (!hasLocationPerm) {
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
                add(Manifest.permission.ACCESS_FINE_LOCATION)
            }
        }
        if (toRequest.isNotEmpty()) {
            permissionLauncher.launch(toRequest.toTypedArray())
        }
    }

    // Location state (defaults to Cairo 30.0444, 31.2357 if GPS unavailable)
    var userLat by remember { mutableDoubleStateOf(30.0444) }
    var userLon by remember { mutableDoubleStateOf(31.2357) }
    var usingGps by remember { mutableStateOf(false) }

    @SuppressLint("MissingPermission")
    LaunchedEffect(hasLocationPerm) {
        if (hasLocationPerm) {
            try {
                val fused = LocationServices.getFusedLocationProviderClient(context)
                fused.lastLocation.addOnSuccessListener { loc ->
                    if (loc != null) {
                        userLat = loc.latitude
                        userLon = loc.longitude
                        usingGps = true
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    // Device orientation sensors (Azimuth 0..360 & Pitch/Elevation)
    var currentAzimuthDeg by remember { mutableDoubleStateOf(180.0) }
    var currentPitchElevationDeg by remember { mutableDoubleStateOf(35.0) }
    var sensorAccuracyText by remember { mutableStateOf("نشط") }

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

                // Remap coordinate system for upright camera sighting (phone back facing sky)
                val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
                @Suppress("DEPRECATION")
                val rot = wm.defaultDisplay?.rotation ?: Surface.ROTATION_0
                SensorManager.remapCoordinateSystem(
                    rotationMatrix,
                    SensorManager.AXIS_X,
                    SensorManager.AXIS_Z,
                    remappedMatrix
                )
                SensorManager.getOrientation(remappedMatrix, orientationAngles)

                val azDeg = ((Math.toDegrees(orientationAngles[0].toDouble()) + 360.0) % 360.0)
                // Pitch: 0 when horizon level, +up when tilted skyward
                val pitchDeg = (-Math.toDegrees(orientationAngles[1].toDouble())).coerceIn(-90.0, 90.0)

                // Low-pass smoothing
                val diffAz = SatelliteAlignmentMath.shortestAngleDiffDeg(azDeg, currentAzimuthDeg)
                currentAzimuthDeg = (currentAzimuthDeg + diffAz * 0.22 + 360.0) % 360.0
                currentPitchElevationDeg = currentPitchElevationDeg + (pitchDeg - currentPitchElevationDeg) * 0.22
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
                sensorAccuracyText = when (accuracy) {
                    SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> "دقة عالية"
                    SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> "دقة متوسطة"
                    else -> "حرك الهاتف بشكل 8 للمعايرة"
                }
            }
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

    var selectedSat by remember { mutableStateOf(SatelliteCatalog.satellites.first()) }
    var showSatSearchDialog by remember { mutableStateOf(false) }
    val lookAngles = remember(userLat, userLon, selectedSat) {
        SatelliteAlignmentMath.calculateLookAngles(userLat, userLon, selectedSat.orbitalLongitude)
    }

    val azDiff = SatelliteAlignmentMath.shortestAngleDiffDeg(lookAngles.magneticAzimuthDeg, currentAzimuthDeg)
    val elDiff = lookAngles.elevationDeg - currentPitchElevationDeg
    val isLocked = abs(azDiff) <= 4.0 && abs(elDiff) <= 5.0

    var wasLocked by remember { mutableStateOf(false) }
    LaunchedEffect(isLocked) {
        if (isLocked && !wasLocked) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        wasLocked = isLocked
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .background(DeepNavyBg)
    ) {
        // 1. Real CameraX Background or Sky Radar Fallback
        if (hasCameraPerm) {
            AndroidView(
                factory = { ctx ->
                    val previewView = PreviewView(ctx)
                    val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                    cameraProviderFuture.addListener({
                        try {
                            val cameraProvider = cameraProviderFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }
                            cameraProvider.unbindAll()
                            cameraProvider.bindToLifecycle(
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
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color(0xFF0E2148), DeepNavyBg)
                        )
                    )
            )
        }

        // 2. AR Satellite Crosshair & Target Orb Overlay
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height / 2f

            // Center sight reticle
            val reticleColor = if (isLocked) EmeraldLock else ElectricCyan
            drawCircle(
                color = reticleColor.copy(alpha = 0.85f),
                radius = 52f,
                center = Offset(cx, cy),
                style = Stroke(width = if (isLocked) 6f else 3f)
            )
            drawLine(reticleColor, Offset(cx - 72f, cy), Offset(cx - 32f, cy), strokeWidth = 3f)
            drawLine(reticleColor, Offset(cx + 32f, cy), Offset(cx + 72f, cy), strokeWidth = 3f)
            drawLine(reticleColor, Offset(cx, cy - 72f), Offset(cx, cy - 32f), strokeWidth = 3f)
            drawLine(reticleColor, Offset(cx, cy + 32f), Offset(cx, cy + 72f), strokeWidth = 3f)

            // Moving satellite target indicator mapped to angular delta (approx 45° FOV half-span)
            val pxPerDegX = (size.width * 0.42f) / 45f
            val pxPerDegY = (size.height * 0.32f) / 45f
            val targetX = (cx + (azDiff.toFloat() * pxPerDegX)).coerceIn(48f, size.width - 48f)
            val targetY = (cy - (elDiff.toFloat() * pxPerDegY)).coerceIn(140f, size.height - 200f)

            drawLine(
                color = if (isLocked) EmeraldLock else AmberWarn.copy(alpha = 0.65f),
                start = Offset(cx, cy),
                end = Offset(targetX, targetY),
                strokeWidth = 3f
            )
            drawCircle(
                color = if (isLocked) EmeraldLock else AmberWarn,
                radius = 28f,
                center = Offset(targetX, targetY)
            )
            drawCircle(
                color = Color.White,
                radius = 36f,
                center = Offset(targetX, targetY),
                style = Stroke(width = 2.5f)
            )
        }

        // 3. Top Satellite Selector & Telemetry HUD
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { showSatSearchDialog = true },
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier.testTag("compass_all_satellites_button")
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("كل الأقمار (${SatelliteCatalog.satellites.size})", style = MaterialTheme.typography.labelMedium, color = ElectricCyan)
                }
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(SatelliteCatalog.satellites) { sat ->
                        FilterChip(
                            selected = sat.id == selectedSat.id,
                            onClick = { selectedSat = sat },
                            label = { Text(sat.nameAr) },
                            modifier = Modifier.testTag("sat_chip_${sat.id}")
                        )
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = DeepNavyBg.copy(alpha = 0.84f)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, BlueprintCardBorder, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Filled.Explore, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(18.dp))
                            Text(selectedSat.nameEn, style = MaterialTheme.typography.titleSmall, color = ElectricCyan)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Icon(Icons.Filled.MyLocation, contentDescription = null, tint = if (usingGps) EmeraldLock else AmberWarn, modifier = Modifier.size(14.dp))
                            Text(
                                text = if (usingGps) "GPS دقيق" else "موقع افتراضي • $sensorAccuracyText",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        HudAngleStat("الاتجاه (بوصلة)", "${lookAngles.magneticAzimuthDeg.roundToInt()}°", "${currentAzimuthDeg.roundToInt()}° حالي")
                        HudAngleStat("الارتفاع", "${lookAngles.elevationDeg.roundToInt()}°", "${currentPitchElevationDeg.roundToInt()}° حالي")
                        HudAngleStat("ميل العدسة Skew", "${lookAngles.lnbSkewDeg.roundToInt()}°", selectedSat.sampleTp)
                    }
                }
            }

            if (!hasCameraPerm) {
                Button(
                    onClick = { permissionLauncher.launch(arrayOf(Manifest.permission.CAMERA)) },
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.CameraAlt, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.width(6.dp))
                    Text("تفعيل الكاميرا للعرض المباشر (AR)", color = MaterialTheme.colorScheme.onPrimary)
                }
            }
        }

        // 4. Bottom Guidance & LNB Skew Card
        Card(
            colors = CardDefaults.cardColors(
                containerColor = if (isLocked) EmeraldLock.copy(alpha = 0.92f) else DeepNavyBg.copy(alpha = 0.88f)
            ),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(14.dp)
                .border(1.dp, if (isLocked) Color.White else BlueprintCardBorder, RoundedCornerShape(18.dp))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (isLocked) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = Color.White)
                            Text(
                                text = "تم توجيه الكاميرا نحو ${selectedSat.nameAr}!",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "أقوى تردد للضبط: ${selectedSat.sampleTp}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White
                        )
                    } else {
                        val turnHint = when {
                            azDiff > 4.0 -> "اتجه لليمين ${abs(azDiff).roundToInt()}° ◄"
                            azDiff < -4.0 -> "اتجه لليسار ${abs(azDiff).roundToInt()}° ►"
                            else -> "الاتجاه الأفقي مضبوط ✓"
                        }
                        val tiltHint = when {
                            elDiff > 5.0 -> "ارفع الكاميرا لأعلى ${abs(elDiff).roundToInt()}° ▲"
                            elDiff < -5.0 -> "اخفض الكاميرا لأسفل ${abs(elDiff).roundToInt()}° ▼"
                            else -> "زاوية الارتفاع مضبوطة ✓"
                        }
                        Text(turnHint, style = MaterialTheme.typography.titleSmall, color = AmberWarn)
                        Text(tiltHint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    }
                }

                // Mini LNB Skew Gauge
                Box(
                    modifier = Modifier.size(64.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val r = size.minDimension / 2f - 4f
                        val c = Offset(size.width / 2f, size.height / 2f)
                        drawCircle(Color.White.copy(alpha = 0.25f), radius = r, center = c, style = Stroke(2f))
                        val skewRad = Math.toRadians(lookAngles.lnbSkewDeg - 90.0)
                        val tip = Offset(
                            c.x + (cos(skewRad) * r).toFloat(),
                            c.y + (sin(skewRad) * r).toFloat()
                        )
                        drawLine(ElectricCyan, c, tip, strokeWidth = 5f)
                        drawCircle(ElectricCyan, radius = 5f, center = c)
                    }
                    Text(
                        text = "LNB",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }
    }

    if (showSatSearchDialog) {
        var satQuery by remember { mutableStateOf("") }
        val filtered = remember(satQuery) {
            SatelliteCatalog.satellites.filter {
                satQuery.isBlank() ||
                    it.nameAr.contains(satQuery, ignoreCase = true) ||
                    it.nameEn.contains(satQuery, ignoreCase = true) ||
                    it.sampleTp.contains(satQuery, ignoreCase = true)
            }
        }
        AlertDialog(
            onDismissRequest = { showSatSearchDialog = false },
            title = { Text("اختر القمر الصناعي (${SatelliteCatalog.satellites.size} قمر)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = satQuery,
                        onValueChange = { satQuery = it },
                        label = { Text("ابحث باسم القمر أو الدرجة أو التردد") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(300.dp)
                    ) {
                        items(filtered, key = { it.id }) { sat ->
                            val isSel = sat.id == selectedSat.id
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isSel) ElectricCyan.copy(alpha = 0.2f) else Color(0xFF142442)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedSat = sat
                                        showSatSearchDialog = false
                                    }
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(sat.nameAr, style = MaterialTheme.typography.titleSmall, color = if (isSel) ElectricCyan else Color.White)
                                    Text("${sat.nameEn} • ${sat.sampleTp}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSatSearchDialog = false }) { Text("إغلاق") }
            }
        )
    }
}

@Composable
private fun HudAngleStat(label: String, target: String, sub: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(target, style = MaterialTheme.typography.titleMedium, color = ElectricCyan, fontWeight = FontWeight.Bold)
        Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

package com.example.ui.cctv

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.CableRoutingMode
import com.example.model.CameraLens
import com.example.model.CctvProject
import com.example.model.MaterialItem
import com.example.ui.common.CreateTypedDocumentContract
import com.example.ui.common.TypedExportSpec
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.BlueprintCardBorder
import com.example.ui.theme.BlueprintSurface
import com.example.ui.theme.BlueprintSurfaceElevated
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldLock
import com.example.viewmodel.AiStatus
import com.example.viewmodel.MainAppViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun CctvPlannerScreen(
    viewModel: MainAppViewModel,
    contentPadding: PaddingValues
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val project by viewModel.activeSurvey.collectAsStateWithLifecycle()
    val routingMode by viewModel.routingMode.collectAsStateWithLifecycle()
    val selectedCamIdx by viewModel.selectedCameraIndex.collectAsStateWithLifecycle()
    val aiStatus by viewModel.aiStatus.collectAsStateWithLifecycle()
    val savedProjectsState by viewModel.cctvProjects.collectAsStateWithLifecycle()

    val capturedPhotos = remember { mutableStateListOf<Bitmap>() }
    var pendingPhotoUri by remember { mutableStateOf<Uri?>(null) }

    var siteNameInput by remember(project.id, project.siteName) { mutableStateOf(project.siteName) }
    var widthInput by remember(project.roomWidthMeters) { mutableStateOf(project.roomWidthMeters.toString()) }
    var lengthInput by remember(project.roomLengthMeters) { mutableStateOf(project.roomLengthMeters.toString()) }
    var heightInput by remember(project.ceilingHeightMeters) { mutableStateOf(project.ceilingHeightMeters.toString()) }
    var cableType by remember(project.cableType) { mutableStateOf(project.cableType) }
    var notesInput by remember { mutableStateOf("") }

    var showSavedDialog by remember { mutableStateOf(false) }
    var showMaterialDialog by remember { mutableStateOf(false) }
    var showCameraMeasureDialog by remember { mutableStateOf(false) }
    var editingMaterialIndex by remember { mutableStateOf<Int?>(null) }
    var pendingBomPayload by remember { mutableStateOf<Triple<String, ByteArray, String>?>(null) }

    val exportBomXlsxLauncher = rememberLauncherForActivityResult(
        contract = CreateTypedDocumentContract()
    ) { uri: Uri? ->
        val payload = pendingBomPayload
        pendingBomPayload = null
        if (uri != null && payload != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(payload.second)
                    out.flush()
                }
                viewModel.showMessage("تم تنزيل ملف إكسيل المشتريات (${payload.first}) بنجاح")
            } catch (e: Exception) {
                viewModel.showMessage("تعذر حفظ الإكسيل: ${e.localizedMessage}")
            }
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        if (success) {
            pendingPhotoUri?.let { uri ->
                scope.launch {
                    val bmp = withContext(Dispatchers.IO) { decodeBitmapFromUri(context, uri) }
                    if (bmp != null && capturedPhotos.size < 4) {
                        capturedPhotos.add(bmp)
                    }
                }
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val uri = createTempImageUri(context)
            pendingPhotoUri = uri
            takePictureLauncher.launch(uri)
        } else {
            viewModel.showMessage("تم رفض إذن الكاميرا. يمكنك اختيار صور من المعرض.")
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 3)
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val decoded = withContext(Dispatchers.IO) {
                    uris.mapNotNull { uri -> decodeBitmapFromUri(context, uri) }
                }
                decoded.forEach { bmp ->
                    if (capturedPhotos.size < 4) capturedPhotos.add(bmp)
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header Action Strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "مخطط الكاميرات والخامات",
                        style = MaterialTheme.typography.headlineSmall,
                        color = ElectricCyan
                    )
                    Text(
                        text = "صوّر المكان لحساب الكاميرات والمتر والسلك تلقائياً",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = { showSavedDialog = true },
                        modifier = Modifier.testTag("open_saved_projects_button")
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("المحفوظة")
                    }
                    Button(
                        onClick = { viewModel.saveCurrentCctvProject() },
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldLock),
                        modifier = Modifier.testTag("save_project_button")
                    ) {
                        Icon(Icons.Filled.BookmarkAdded, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("حفظ")
                    }
                }
            }
        }

        // Photo Capture & AI Analysis Card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = BlueprintSurfaceElevated),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, BlueprintCardBorder, RoundedCornerShape(18.dp))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "1. تصوير المساحة والمقاسات بالمتر",
                        style = MaterialTheme.typography.titleMedium
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                val hasPerm = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.CAMERA
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasPerm) {
                                    val uri = createTempImageUri(context)
                                    pendingPhotoUri = uri
                                    takePictureLauncher.launch(uri)
                                } else {
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("capture_space_photo_button")
                        ) {
                            Icon(
                                Icons.Filled.AddAPhoto,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("تصوير المكان", color = MaterialTheme.colorScheme.onPrimary)
                        }

                        OutlinedButton(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("pick_space_photo_button")
                        ) {
                            Icon(Icons.Filled.PhotoLibrary, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("من المعرض")
                        }
                    }

                    if (capturedPhotos.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            itemsIndexed(capturedPhotos) { idx, bmp ->
                                Box(
                                    modifier = Modifier
                                        .size(86.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .border(1.dp, ElectricCyan, RoundedCornerShape(12.dp))
                                ) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "صورة المساحة ${idx + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    IconButton(
                                        onClick = { capturedPhotos.removeAt(idx) },
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(28.dp)
                                            .background(BlueprintSurface.copy(alpha = 0.8f), RoundedCornerShape(8.dp))
                                    ) {
                                        Icon(
                                            Icons.Filled.Close,
                                            contentDescription = "إزالة الصورة",
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = siteNameInput,
                        onValueChange = {
                            siteNameInput = it
                            viewModel.updateProjectMetadata(
                                siteName = it,
                                spaceType = project.spaceType,
                                widthMeters = widthInput.toDoubleOrNull() ?: project.roomWidthMeters,
                                lengthMeters = lengthInput.toDoubleOrNull() ?: project.roomLengthMeters,
                                ceilingHeightMeters = heightInput.toDoubleOrNull() ?: project.ceilingHeightMeters,
                                cableType = cableType
                            )
                        },
                        label = { Text("اسم الموقع / العميل") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("site_name_input")
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = widthInput,
                            onValueChange = {
                                widthInput = it
                                it.toDoubleOrNull()?.let { w ->
                                    viewModel.updateProjectMetadata(
                                        siteNameInput,
                                        project.spaceType,
                                        w,
                                        lengthInput.toDoubleOrNull() ?: project.roomLengthMeters,
                                        heightInput.toDoubleOrNull() ?: project.ceilingHeightMeters,
                                        cableType
                                    )
                                }
                            },
                            label = { Text("العرض (م)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = lengthInput,
                            onValueChange = {
                                lengthInput = it
                                it.toDoubleOrNull()?.let { l ->
                                    viewModel.updateProjectMetadata(
                                        siteNameInput,
                                        project.spaceType,
                                        widthInput.toDoubleOrNull() ?: project.roomWidthMeters,
                                        l,
                                        heightInput.toDoubleOrNull() ?: project.ceilingHeightMeters,
                                        cableType
                                    )
                                }
                            },
                            label = { Text("الطول (م)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = heightInput,
                            onValueChange = {
                                heightInput = it
                                it.toDoubleOrNull()?.let { h ->
                                    viewModel.updateProjectMetadata(
                                        siteNameInput,
                                        project.spaceType,
                                        widthInput.toDoubleOrNull() ?: project.roomWidthMeters,
                                        lengthInput.toDoubleOrNull() ?: project.roomLengthMeters,
                                        h,
                                        cableType
                                    )
                                }
                            },
                            label = { Text("الارتفاع (م)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("نوع السلك:", style = MaterialTheme.typography.bodyMedium)
                        listOf("RG59+Power", "CAT6 PoE").forEach { type ->
                            FilterChip(
                                selected = cableType == type,
                                onClick = {
                                    cableType = type
                                    viewModel.updateProjectMetadata(
                                        siteNameInput,
                                        project.spaceType,
                                        widthInput.toDoubleOrNull() ?: project.roomWidthMeters,
                                        lengthInput.toDoubleOrNull() ?: project.roomLengthMeters,
                                        heightInput.toDoubleOrNull() ?: project.ceilingHeightMeters,
                                        type
                                    )
                                },
                                label = { Text(type) }
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("التمديد:", style = MaterialTheme.typography.bodyMedium)
                        CableRoutingMode.entries.forEach { mode ->
                            FilterChip(
                                selected = routingMode == mode,
                                onClick = { viewModel.setRoutingMode(mode) },
                                label = { Text(mode.tagSuffix) },
                                modifier = Modifier.testTag("routing_mode_${mode.name.lowercase()}")
                            )
                        }
                    }

                    OutlinedTextField(
                        value = notesInput,
                        onValueChange = { notesInput = it },
                        label = { Text("تفاصيل إضافية (مدخل، خزنة، جراج...)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (aiStatus is AiStatus.Error) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = (aiStatus as AiStatus.Error).message,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { viewModel.dismissAiError() }) {
                                    Text("إغلاق")
                                }
                            }
                        }
                    }

                    Button(
                        onClick = {
                            if (capturedPhotos.isEmpty()) {
                                viewModel.showMessage("يرجى تصوير المكان أو اختيار صورة أولاً")
                            } else {
                                viewModel.analyzePhotosForCctvPlan(
                                    photos = capturedPhotos.toList(),
                                    siteName = siteNameInput,
                                    widthMeters = widthInput.toDoubleOrNull(),
                                    lengthMeters = lengthInput.toDoubleOrNull(),
                                    ceilingHeightMeters = heightInput.toDoubleOrNull() ?: 3.0,
                                    cableType = cableType,
                                    notes = notesInput
                                )
                            }
                        },
                        enabled = aiStatus !is AiStatus.Analyzing,
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("analyze_space_ai_button")
                    ) {
                        if (aiStatus is AiStatus.Analyzing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.5.dp
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("جاري تحليل الصور ورسم المخطط...", color = MaterialTheme.colorScheme.onPrimary)
                        } else {
                            Icon(
                                Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "تحليل الصور ورسم الكاميرات والسلك",
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // Interactive Blueprint Canvas & Summary KPIs
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MetricBadge("الكاميرات", "${project.cameras.size}", ElectricCyan, Modifier.weight(1f))
                    MetricBadge("إجمالي السلك", "${project.totalCableMeters} م", AmberWarn, Modifier.weight(1f))
                    MetricBadge("المساحة", "${project.roomWidthMeters}×${project.roomLengthMeters}م", EmeraldLock, Modifier.weight(1f))
                }

                CctvBlueprintCanvas(
                    project = project,
                    selectedCameraIndex = selectedCamIdx,
                    routingMode = routingMode,
                    onSelectCamera = { viewModel.selectCamera(it) },
                    onMoveCamera = { idx, x, y -> viewModel.moveCamera(idx, x, y) },
                    onMoveDvr = { x, y -> viewModel.moveDvr(x, y) }
                )

                // Camera Controls Toolbar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = { viewModel.addCameraNode() },
                        modifier = Modifier.testTag("add_camera_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("كاميرا")
                    }
                    if (selectedCamIdx in project.cameras.indices) {
                        val selCam = project.cameras[selectedCamIdx]
                        IconButton(onClick = { viewModel.rotateSelectedCamera(-20.0) }) {
                            Icon(Icons.AutoMirrored.Filled.RotateLeft, contentDescription = "تدوير يسار", tint = ElectricCyan)
                        }
                        IconButton(onClick = { viewModel.rotateSelectedCamera(20.0) }) {
                            Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "تدوير يمين", tint = ElectricCyan)
                        }
                        FilterChip(
                            selected = true,
                            onClick = { viewModel.toggleSelectedCameraType() },
                            label = { Text(selCam.cameraType, style = MaterialTheme.typography.labelSmall) }
                        )
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { viewModel.removeSelectedCamera() }) {
                            Icon(Icons.Filled.Delete, contentDescription = "حذف الكاميرا", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }

                // Precision Lens, Height & Metric Position Card for Selected Camera
                if (selectedCamIdx in project.cameras.indices) {
                    val selCam = project.cameras[selectedCamIdx]
                    val currentXMeters = ((selCam.xNorm * project.roomWidthMeters) * 10.0).toInt() / 10.0
                    val currentYMeters = ((selCam.yNorm * project.roomLengthMeters) * 10.0).toInt() / 10.0
                    var camXInput by remember(selectedCamIdx, selCam.xNorm, project.roomWidthMeters) {
                        mutableStateOf(currentXMeters.toString())
                    }
                    var camYInput by remember(selectedCamIdx, selCam.yNorm, project.roomLengthMeters) {
                        mutableStateOf(currentYMeters.toString())
                    }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = BlueprintSurfaceElevated),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, BlueprintCardBorder, RoundedCornerShape(14.dp))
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
                                Text(
                                    text = "ضبط C${selectedCamIdx + 1}: ${selCam.label}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = ElectricCyan
                                )
                                OutlinedButton(
                                    onClick = { showCameraMeasureDialog = true },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.testTag("open_camera_rangefinder_button")
                                ) {
                                    Icon(Icons.Filled.Straighten, contentDescription = null, tint = AmberWarn, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("قياس المسافة بالكاميرا", style = MaterialTheme.typography.labelSmall, color = AmberWarn)
                                }
                            }
                            Text(
                                text = "المسافة الحالية من DVR: ${selCam.cableMeters} م سلك • تغطية ${selCam.rangeMeters}م • زاوية ${selCam.fovDeg.toInt()}°",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                itemsIndexed(CameraLens.entries) { _, lens ->
                                    FilterChip(
                                        selected = kotlin.math.abs(selCam.lensMm - lens.mm) < 0.2,
                                        onClick = { viewModel.setSelectedCameraLens(lens) },
                                        label = { Text(lens.label, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = camXInput,
                                    onValueChange = {
                                        camXInput = it
                                        it.toDoubleOrNull()?.let { xm ->
                                            viewModel.setSelectedCameraCoordinates(xm, currentYMeters)
                                        }
                                    },
                                    label = { Text("X (م)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = camYInput,
                                    onValueChange = {
                                        camYInput = it
                                        it.toDoubleOrNull()?.let { ym ->
                                            viewModel.setSelectedCameraCoordinates(currentXMeters, ym)
                                        }
                                    },
                                    label = { Text("Y (م)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { viewModel.adjustSelectedCameraHeight(-0.2) },
                                        contentPadding = PaddingValues(horizontal = 8.dp)
                                    ) { Text("-0.2") }
                                    Text(
                                        text = "H:${selCam.mountHeightMeters}م",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = EmeraldLock,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                    OutlinedButton(
                                        onClick = { viewModel.adjustSelectedCameraHeight(0.2) },
                                        contentPadding = PaddingValues(horizontal = 8.dp)
                                    ) { Text("+0.2") }
                                }
                            }
                        }
                    }
                }

                if (project.aiSummary.isNotBlank()) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = BlueprintSurface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, BlueprintCardBorder, RoundedCornerShape(14.dp))
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("التحليل الهندسي وتوزيع الزوايا", style = MaterialTheme.typography.titleSmall, color = ElectricCyan)
                            Spacer(Modifier.height(4.dp))
                            Text(project.aiSummary, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }

        // Camera Cable Run Breakdown
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = BlueprintSurfaceElevated),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, BlueprintCardBorder, RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("أطوال السلك الدقيقة لكل كاميرا (${routingMode.tagSuffix} + ارتفاع + 8% هالك)", style = MaterialTheme.typography.titleSmall)
                    project.cameras.forEachIndexed { idx, cam ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Filled.Videocam, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(16.dp))
                                Text(
                                    text = "C${idx + 1}: ${cam.label} (${cam.lensMm}mm • H:${cam.mountHeightMeters}م)",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            Text(
                                text = "${cam.cableMeters} م",
                                style = MaterialTheme.typography.labelMedium,
                                color = AmberWarn
                            )
                        }
                    }
                }
            }
        }

        // Bill of Materials (BOM)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = BlueprintSurfaceElevated),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, BlueprintCardBorder, RoundedCornerShape(18.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("المطلوب مشتريات تقريباً (BOM)", style = MaterialTheme.typography.titleMedium, color = EmeraldLock)
                            Text("جدول الخامات والكميات الجاهز للشراء", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row {
                            IconButton(onClick = {
                                editingMaterialIndex = null
                                showMaterialDialog = true
                            }) {
                                Icon(Icons.Filled.Add, contentDescription = "إضافة خامة", tint = ElectricCyan)
                            }
                            IconButton(onClick = { shareMaterialOrder(context, project) }) {
                                Icon(Icons.Filled.Share, contentDescription = "مشاركة نص الخامات", tint = ElectricCyan)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                val payload = viewModel.buildBomExcelExport()
                                pendingBomPayload = payload
                                exportBomXlsxLauncher.launch(TypedExportSpec(payload.first, payload.third))
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldLock),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("export_bom_excel_button")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
                            Spacer(Modifier.width(6.dp))
                            Text("تنزيل إكسيل المشتريات (.xlsx)")
                        }
                        OutlinedButton(
                            onClick = {
                                val (fileName, bytes, mime) = viewModel.buildBomExcelExport()
                                shareBomExcelFile(context, fileName, bytes, mime)
                            },
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("share_bom_excel_button")
                        ) {
                            Icon(Icons.Filled.TableChart, contentDescription = null, tint = ElectricCyan)
                            Spacer(Modifier.width(4.dp))
                            Text("مشاركة إكسيل")
                        }
                    }

                    project.materials.forEachIndexed { index, item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(BlueprintSurface, RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.bodyLarge)
                                Text(item.category, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "${item.quantity} ${item.unit}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ElectricCyan
                                )
                                IconButton(onClick = {
                                    editingMaterialIndex = index
                                    showMaterialDialog = true
                                }) {
                                    Icon(Icons.Filled.Edit, contentDescription = "تعديل", modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { viewModel.removeMaterial(index) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "حذف", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showMaterialDialog) {
        val initial = editingMaterialIndex?.let { project.materials.getOrNull(it) }
        EditMaterialDialog(
            initialItem = initial,
            onDismiss = { showMaterialDialog = false },
            onSave = { updatedItem ->
                viewModel.addOrUpdateMaterial(updatedItem, editingMaterialIndex)
                showMaterialDialog = false
            }
        )
    }

    if (showSavedDialog) {
        SavedCctvProjectsDialog(
            projectsState = savedProjectsState,
            onDismiss = { showSavedDialog = false },
            onSelect = { viewModel.openSavedProject(it) },
            onDelete = { viewModel.deleteCctvProject(it) }
        )
    }

    if (showCameraMeasureDialog && selectedCamIdx in project.cameras.indices) {
        val selCam = project.cameras[selectedCamIdx]
        CctvCameraMeasureDialog(
            cameraLabel = "C${selectedCamIdx + 1} - ${selCam.label}",
            cameraMountHeightMeters = selCam.mountHeightMeters,
            ceilingHeightMeters = project.ceilingHeightMeters,
            onDismiss = { showCameraMeasureDialog = false },
            onApplyDistanceMeters = { horizMeters, estCableMeters ->
                viewModel.applyMeasuredDistanceToSelectedCamera(horizMeters, estCableMeters)
            }
        )
    }
}

@Composable
private fun MetricBadge(
    label: String,
    value: String,
    accent: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = BlueprintSurfaceElevated),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.border(1.dp, BlueprintCardBorder, RoundedCornerShape(14.dp))
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium, color = accent, fontWeight = FontWeight.Bold)
        }
    }
}

private fun createTempImageUri(context: Context): Uri {
    val imagesDir = File(context.cacheDir, "images").apply { mkdirs() }
    val photoFile = File.createTempFile("site_${System.currentTimeMillis()}_", ".jpg", imagesDir)
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photoFile)
}

private fun decodeBitmapFromUri(context: Context, uri: Uri): Bitmap? {
    return try {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        var sampleSize = 1
        val maxDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
        while (maxDim / sampleSize > 1280) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        }
    } catch (_: Exception) {
        null
    }
}

private fun shareMaterialOrder(context: Context, project: CctvProject) {
    val text = buildString {
        appendLine("📋 مقايسة وطلب خامات كاميرات مراقبة - ${project.siteName}")
        appendLine("الأبعاد: ${project.roomWidthMeters}م × ${project.roomLengthMeters}م (ارتفاع ${project.ceilingHeightMeters}م)")
        appendLine("عدد الكاميرات: ${project.cameras.size} | إجمالي السلك (${project.cableType}): ${project.totalCableMeters} متر")
        appendLine("-----------------------")
        project.materials.forEachIndexed { idx, mat ->
            appendLine("${idx + 1}. ${mat.name} : ${mat.quantity} ${mat.unit}")
        }
    }
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, "مشاركة طلب الخامات"))
}

private fun shareBomExcelFile(context: Context, fileName: String, bytes: ByteArray, mimeType: String) {
    val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
    val outFile = File(exportDir, fileName)
    outFile.writeBytes(bytes)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "مشاركة ملف إكسيل المشتريات"))
}

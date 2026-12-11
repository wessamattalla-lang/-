package com.example.ui.satellite

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.BookmarkAdded
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarOutline
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.UpdatedChannelDatabase
import com.example.model.ChannelListFile
import com.example.model.ReceiverProcessor
import com.example.model.SatChannel
import com.example.model.SatelliteCatalog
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
import com.example.viewmodel.UiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun ChannelEditorScreen(
    viewModel: MainAppViewModel,
    contentPadding: PaddingValues
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val channelList by viewModel.activeChannelList.collectAsStateWithLifecycle()
    val savedListsState by viewModel.channelLists.collectAsStateWithLifecycle()
    val channelAiStatus by viewModel.channelAiStatus.collectAsStateWithLifecycle()
    val selectedSatelliteIds by viewModel.selectedSatelliteIds.collectAsStateWithLifecycle()
    val selectedProcessor = ReceiverProcessor.fromId(channelList.processorType)

    var searchQuery by remember { mutableStateOf("") }
    var activeSatFilter by remember { mutableStateOf<String?>(null) }
    var showChannelDialog by remember { mutableStateOf(false) }
    var editingChannelIndex by remember { mutableStateOf<Int?>(null) }
    var showSavedListsDialog by remember { mutableStateOf(false) }
    var showProcessorCatalogDialog by remember { mutableStateOf(false) }
    var showSatellitePickerDialog by remember { mutableStateOf(false) }
    var pendingPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var pendingExportPayload by remember { mutableStateOf<Triple<String, ByteArray, String>?>(null) }

    val availableSatsInList = remember(channelList.channels) {
        channelList.channels.map { it.satelliteName }.filter { it.isNotBlank() }.distinct()
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                if (bytes != null && bytes.isNotEmpty()) {
                    val fileName = queryDisplayName(context, uri) ?: "channels.bin"
                    viewModel.importChannelFile(bytes, fileName, selectedProcessor, context)
                } else {
                    viewModel.showMessage("الملف فارغ أو تعذر قراءته")
                }
            } catch (e: Exception) {
                viewModel.showMessage("خطأ في قراءة الملف: ${e.localizedMessage}")
            }
        }
    }

    val takeChannelPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        if (success) {
            pendingPhotoUri?.let { uri ->
                scope.launch {
                    val bmp = withContext(Dispatchers.IO) { decodeChannelBitmap(context, uri) }
                    if (bmp != null) {
                        viewModel.extractChannelsFromPhotos(listOf(bmp), selectedProcessor)
                    } else {
                        viewModel.showMessage("تعذر قراءة الصورة الملتقطة")
                    }
                }
            }
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val uri = createTempChannelPhotoUri(context)
            pendingPhotoUri = uri
            takeChannelPhotoLauncher.launch(uri)
        } else {
            viewModel.showMessage("تم رفض إذن الكاميرا. يمكنك اختيار صورة من المعرض.")
        }
    }

    val pickChannelPhotosLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 3)
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val bitmaps = withContext(Dispatchers.IO) {
                    uris.mapNotNull { decodeChannelBitmap(context, it) }
                }
                if (bitmaps.isNotEmpty()) {
                    viewModel.extractChannelsFromPhotos(bitmaps, selectedProcessor)
                } else {
                    viewModel.showMessage("تعذر قراءة الصور المختارة")
                }
            }
        }
    }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = CreateTypedDocumentContract()
    ) { uri: Uri? ->
        val payload = pendingExportPayload
        pendingExportPayload = null
        if (uri != null && payload != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(payload.second)
                    out.flush()
                }
                viewModel.showMessage("تم تنزيل ${payload.first} بنجاح بصيغة ${selectedProcessor.chipFamily}")
            } catch (e: Exception) {
                viewModel.showMessage("فشل التصدير: ${e.localizedMessage}")
            }
        }
    }

    val filteredIndexedChannels = remember(channelList.channels, searchQuery, activeSatFilter) {
        channelList.channels.mapIndexed { idx, ch -> idx to ch }.filter { (_, ch) ->
            val matchSat = activeSatFilter == null || ch.satelliteName.equals(activeSatFilter, ignoreCase = true)
            val matchSearch = searchQuery.isBlank() ||
                ch.name.contains(searchQuery, ignoreCase = true) ||
                ch.frequency.toString().contains(searchQuery) ||
                ch.category.contains(searchQuery, ignoreCase = true) ||
                ch.satelliteName.contains(searchQuery, ignoreCase = true)
            matchSat && matchSearch
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "محرر ملفات القنوات",
                        style = MaterialTheme.typography.headlineSmall,
                        color = ElectricCyan
                    )
                    Text(
                        text = "استيراد من ملف أو إكسيل أو صورة وتحويل لأي بروسيسور",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { showSavedListsDialog = true }) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("ملفاتي")
                    }
                    Button(
                        onClick = { viewModel.saveCurrentChannelList() },
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldLock),
                        modifier = Modifier.testTag("save_channel_list_button")
                    ) {
                        Icon(Icons.Filled.BookmarkAdded, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("حفظ")
                    }
                }
            }
        }

        // Processor Selector, AI Photo Import & File Actions Card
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
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("نوع البروسيسور / الصيغة المستهدفة:", style = MaterialTheme.typography.titleSmall)
                        TextButton(
                            onClick = { showProcessorCatalogDialog = true },
                            modifier = Modifier.testTag("all_processors_dialog_button")
                        ) {
                            Icon(Icons.Filled.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("كل المعالجات (${ReceiverProcessor.entries.size})")
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ReceiverProcessor.entries) { proc ->
                            FilterChip(
                                selected = proc == selectedProcessor,
                                onClick = {
                                    viewModel.convertToProcessor(proc)
                                },
                                label = {
                                    Text("${proc.chipFamily} (.${proc.fileExtension})")
                                },
                                modifier = Modifier.testTag("processor_chip_${proc.id}")
                            )
                        }
                    }

                    Text(
                        text = "المختار للتصدير: ${selectedProcessor.displayNameAr}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ElectricCyan
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = channelList.listName,
                            onValueChange = {
                                viewModel.updateChannelListMeta(it, selectedProcessor, channelList.satelliteName)
                            },
                            label = { Text("اسم الملف") },
                            singleLine = true,
                            modifier = Modifier.weight(1.2f)
                        )
                        OutlinedTextField(
                            value = channelList.satelliteName,
                            onValueChange = {
                                viewModel.updateChannelListMeta(channelList.listName, selectedProcessor, it)
                            },
                            label = { Text("القمر") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Updated Daily Satellite Pack Banner + Selector
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(BlueprintSurface, RoundedCornerShape(12.dp))
                            .border(1.dp, EmeraldLock.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "ملف قنوات محدث بتاريخ ${UpdatedChannelDatabase.RELEASE_DATE_AR}",
                                style = MaterialTheme.typography.labelLarge,
                                color = EmeraldLock,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "الأقمار المختارة: ${selectedSatelliteIds.size} من ${SatelliteCatalog.satellites.size} قمر",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = { showSatellitePickerDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldLock),
                            modifier = Modifier.testTag("open_satellites_pack_button")
                        ) {
                            Text("اختيار الأقمار")
                        }
                    }

                    // Primary Import / Export Buttons (Files & Excel & DB & XML & Binary)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { openDocumentLauncher.launch(arrayOf("*/*")) },
                            colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("import_channel_file_button")
                        ) {
                            Icon(Icons.Filled.UploadFile, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
                            Spacer(Modifier.width(6.dp))
                            Text("إدخال ملف/إكسيل", color = MaterialTheme.colorScheme.onPrimary)
                        }

                        Button(
                            onClick = {
                                val payload = viewModel.buildExportBytesForCurrentList(
                                    singleSatelliteNameFilter = activeSatFilter
                                )
                                pendingExportPayload = payload
                                createDocumentLauncher.launch(TypedExportSpec(payload.first, payload.third))
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = EmeraldLock),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("export_channel_file_button")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (activeSatFilter == null) "إنزال (.${selectedProcessor.fileExtension})"
                                else "إنزال قمر (.${selectedProcessor.fileExtension})"
                            )
                        }
                    }

                    // Photo / Screenshot AI Extraction Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val hasPerm = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.CAMERA
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasPerm) {
                                    val uri = createTempChannelPhotoUri(context)
                                    pendingPhotoUri = uri
                                    takeChannelPhotoLauncher.launch(uri)
                                } else {
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                            },
                            enabled = channelAiStatus !is AiStatus.Analyzing,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("capture_channel_photo_button")
                        ) {
                            Icon(Icons.Filled.AddAPhoto, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("تصوير شاشة/ورقة")
                        }

                        OutlinedButton(
                            onClick = {
                                pickChannelPhotosLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            enabled = channelAiStatus !is AiStatus.Analyzing,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("pick_channel_photo_button")
                        ) {
                            Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("استيراد من صورة")
                        }
                    }

                    if (channelAiStatus is AiStatus.Analyzing) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(BlueprintSurface, RoundedCornerShape(10.dp))
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = ElectricCyan,
                                strokeWidth = 2.5.dp
                            )
                            Text(
                                "جاري استخراج القنوات والترددات من الصورة بالذكاء الاصطناعي...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ElectricCyan
                            )
                        }
                    } else if (channelAiStatus is AiStatus.Error) {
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
                                    text = (channelAiStatus as AiStatus.Error).message,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { viewModel.dismissChannelAiError() }) {
                                    Text("إغلاق")
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TextButton(onClick = {
                            viewModel.loadUpdatedChannelsForSelection(selectedProcessor, mergeWithExisting = false)
                        }) {
                            Text("تحديث قنوات اليوم (${UpdatedChannelDatabase.RELEASE_DATE_LABEL})")
                        }
                        TextButton(onClick = {
                            val (fileName, bytes, mime) = viewModel.buildExportBytesForCurrentList(
                                singleSatelliteNameFilter = activeSatFilter
                            )
                            shareChannelBinaryFile(context, fileName, bytes, mime)
                        }) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("مشاركة (.${selectedProcessor.fileExtension})")
                        }
                    }
                }
            }
        }

        // Per-Satellite Filter Strip (Download 1 sat alone or view All)
        if (availableSatsInList.size > 1) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = activeSatFilter == null,
                            onClick = { activeSatFilter = null },
                            label = { Text("الكل (${channelList.channels.size})") }
                        )
                    }
                    items(availableSatsInList) { satName ->
                        FilterChip(
                            selected = activeSatFilter == satName,
                            onClick = { activeSatFilter = if (activeSatFilter == satName) null else satName },
                            label = { Text(satName.substringBefore(" ")) }
                        )
                    }
                }
            }
        }

        // Search & Channel Toolbar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = { Text("بحث في القنوات (${channelList.channels.size})") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { viewModel.sortChannelsByCategoryOrFav() }) {
                    Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = "ترتيب القنوات", tint = ElectricCyan)
                }
                Button(
                    onClick = {
                        editingChannelIndex = null
                        showChannelDialog = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan),
                    modifier = Modifier.testTag("add_channel_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
                    Text("قناة", color = MaterialTheme.colorScheme.onPrimary)
                }
            }
        }

        // Channel Rows
        itemsIndexed(
            items = filteredIndexedChannels,
            key = { _, pair -> "${pair.first}_${pair.second.name}_${pair.second.frequency}" }
        ) { _, (realIndex, channel) ->
            Card(
                colors = CardDefaults.cardColors(containerColor = BlueprintSurface),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, BlueprintCardBorder, RoundedCornerShape(14.dp))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "${channel.number}.",
                                style = MaterialTheme.typography.labelMedium,
                                color = ElectricCyan
                            )
                            Text(
                                text = channel.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            if (channel.scrambled) {
                                Icon(
                                    Icons.Filled.Lock,
                                    contentDescription = "مشفر",
                                    tint = AmberWarn,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                        Text(
                            text = "${channel.frequency} MHz ${channel.polarity} • SR ${channel.symbolRate} • ${channel.category} • ${channel.satelliteName.substringBefore(" ")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { viewModel.toggleChannelFavorite(realIndex) }) {
                            Icon(
                                imageVector = if (channel.favorite) Icons.Filled.Star else Icons.Filled.StarOutline,
                                contentDescription = "مفضلة",
                                tint = if (channel.favorite) AmberWarn else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = { viewModel.moveChannel(realIndex, realIndex - 1) },
                            enabled = realIndex > 0
                        ) {
                            Icon(Icons.Filled.ArrowUpward, contentDescription = "تحريك لأعلى", modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = { viewModel.moveChannel(realIndex, realIndex + 1) },
                            enabled = realIndex < channelList.channels.lastIndex
                        ) {
                            Icon(Icons.Filled.ArrowDownward, contentDescription = "تحريك لأسفل", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = {
                            editingChannelIndex = realIndex
                            showChannelDialog = true
                        }) {
                            Icon(Icons.Filled.Edit, contentDescription = "تعديل القناة", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { viewModel.deleteChannel(realIndex) }) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = "حذف القناة",
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }
        }
    }

    if (showProcessorCatalogDialog) {
        ProcessorCatalogDialog(
            currentProcessor = selectedProcessor,
            onDismiss = { showProcessorCatalogDialog = false },
            onSelectProcessor = { target ->
                viewModel.convertToProcessor(target)
                showProcessorCatalogDialog = false
            }
        )
    }

    if (showSatellitePickerDialog) {
        SatellitePackPickerDialog(
            selectedIds = selectedSatelliteIds,
            onToggleSat = { viewModel.toggleSatelliteSelection(it) },
            onSelectSingle = { viewModel.selectSingleSatellite(it) },
            onSelectCommonPack = { viewModel.selectAllCommonSatellitesPack() },
            onSelectAll = { viewModel.selectAllCatalogSatellites() },
            onApplyPack = { merge ->
                activeSatFilter = null
                viewModel.loadUpdatedChannelsForSelection(selectedProcessor, mergeWithExisting = merge)
                showSatellitePickerDialog = false
            },
            onDismiss = { showSatellitePickerDialog = false }
        )
    }

    if (showChannelDialog) {
        val initial = editingChannelIndex?.let { channelList.channels.getOrNull(it) }
        EditSatChannelDialog(
            initial = initial,
            onDismiss = { showChannelDialog = false },
            onSave = { updated ->
                viewModel.addOrUpdateChannel(updated, editingChannelIndex)
                showChannelDialog = false
            }
        )
    }

    if (showSavedListsDialog) {
        SavedChannelListsDialog(
            listsState = savedListsState,
            onDismiss = { showSavedListsDialog = false },
            onSelect = { viewModel.openSavedChannelList(it) },
            onDelete = { viewModel.deleteChannelList(it) }
        )
    }
}

@Composable
private fun SatellitePackPickerDialog(
    selectedIds: Set<String>,
    onToggleSat: (String) -> Unit,
    onSelectSingle: (String) -> Unit,
    onSelectCommonPack: () -> Unit,
    onSelectAll: () -> Unit,
    onApplyPack: (mergeWithExisting: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var satQuery by remember { mutableStateOf("") }
    val filteredSats = remember(satQuery) {
        SatelliteCatalog.satellites.filter {
            satQuery.isBlank() ||
                it.nameAr.contains(satQuery, ignoreCase = true) ||
                it.nameEn.contains(satQuery, ignoreCase = true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("اختيار قمر أو أكثر (${UpdatedChannelDatabase.RELEASE_DATE_AR})") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = satQuery,
                    onValueChange = { satQuery = it },
                    label = { Text("بحث في الـ ${SatelliteCatalog.satellites.size} قمر") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = selectedIds == setOf("nilesat"),
                            onClick = { onSelectSingle("nilesat") },
                            label = { Text("نايل سات فقط") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = selectedIds.size in 2..15,
                            onClick = onSelectCommonPack,
                            label = { Text("الشيرنج (7 أقمار)") }
                        )
                    }
                    item {
                        FilterChip(
                            selected = selectedIds.size == SatelliteCatalog.satellites.size,
                            onClick = onSelectAll,
                            label = { Text("كل الأقمار (${SatelliteCatalog.satellites.size})") }
                        )
                    }
                }
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(270.dp)
                ) {
                    items(filteredSats, key = { it.id }) { sat ->
                        val checked = sat.id in selectedIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    if (checked) ElectricCyan.copy(alpha = 0.14f) else BlueprintSurfaceElevated,
                                    RoundedCornerShape(10.dp)
                                )
                                .clickable { onToggleSat(sat.id) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Checkbox(checked = checked, onCheckedChange = { onToggleSat(sat.id) })
                                Column {
                                    Text(sat.nameAr, style = MaterialTheme.typography.titleSmall)
                                    Text("${sat.nameEn} • ${sat.sampleTp}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            TextButton(onClick = {
                                onSelectSingle(sat.id)
                                onApplyPack(false)
                            }) {
                                Text("لوحده")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onApplyPack(false) },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldLock)
            ) {
                Text("تحميل المختار (${selectedIds.size})")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { onApplyPack(true) }) { Text("دمج") }
                TextButton(onClick = onDismiss) { Text("إغلاق") }
            }
        }
    )
}

@Composable
private fun ProcessorCatalogDialog(
    currentProcessor: ReceiverProcessor,
    onDismiss: () -> Unit,
    onSelectProcessor: (ReceiverProcessor) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تحويل وتصدير حسب البروسيسور") },
        text = {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
            ) {
                items(ReceiverProcessor.entries) { proc ->
                    val isSelected = proc == currentProcessor
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSelected) ElectricCyan.copy(alpha = 0.16f) else BlueprintSurfaceElevated
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.dp,
                                if (isSelected) ElectricCyan else BlueprintCardBorder,
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { onSelectProcessor(proc) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(proc.displayNameAr, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${proc.chipFamily} • امتداد التصدير (.${proc.fileExtension})",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = ".${proc.fileExtension.uppercase()}",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isSelected) ElectricCyan else AmberWarn
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("إغلاق") }
        }
    )
}

@Composable
private fun EditSatChannelDialog(
    initial: SatChannel?,
    onDismiss: () -> Unit,
    onSave: (SatChannel) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var freqText by remember { mutableStateOf((initial?.frequency ?: 11747L).toString()) }
    var polarity by remember { mutableStateOf(initial?.polarity ?: "V") }
    var srText by remember { mutableStateOf((initial?.symbolRate ?: 27500L).toString()) }
    var category by remember { mutableStateOf(initial?.category ?: "عام") }
    var favorite by remember { mutableStateOf(initial?.favorite ?: false) }
    var scrambled by remember { mutableStateOf(initial?.scrambled ?: false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "إضافة قناة جديدة" else "تعديل القناة") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("اسم القناة") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = freqText,
                        onValueChange = { freqText = it.filter { c -> c.isDigit() } },
                        label = { Text("التردد (MHz)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = srText,
                        onValueChange = { srText = it.filter { c -> c.isDigit() } },
                        label = { Text("معدل الترميز") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("الاستقطاب:")
                    listOf("V", "H").forEach { pol ->
                        FilterChip(
                            selected = polarity == pol,
                            onClick = { polarity = pol },
                            label = { Text(if (pol == "V") "عمودي V" else "أفقي H") }
                        )
                    }
                }
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("التصنيف (رياضة، أخبار، ديني...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = favorite, onCheckedChange = { favorite = it })
                    Text("مفضلة")
                    Spacer(Modifier.width(12.dp))
                    Checkbox(checked = scrambled, onCheckedChange = { scrambled = it })
                    Text("مشفرة")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onSave(
                            SatChannel(
                                number = initial?.number ?: 1L,
                                name = name.trim(),
                                frequency = freqText.toLongOrNull()?.coerceIn(3000L, 13500L) ?: 11747L,
                                polarity = polarity,
                                symbolRate = srText.toLongOrNull()?.coerceIn(500L, 45000L) ?: 27500L,
                                category = category.trim().ifBlank { "عام" },
                                favorite = favorite,
                                scrambled = scrambled
                            )
                        )
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan)
            ) {
                Text("حفظ", color = MaterialTheme.colorScheme.onPrimary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}

@Composable
private fun SavedChannelListsDialog(
    listsState: UiState<List<ChannelListFile>>,
    onDismiss: () -> Unit,
    onSelect: (ChannelListFile) -> Unit,
    onDelete: (String) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("ملفات القنوات المحفوظة") },
        text = {
            when (listsState) {
                is UiState.Loading -> Text("جاري التحميل...")
                is UiState.Error -> Text(listsState.message, color = MaterialTheme.colorScheme.error)
                is UiState.Success -> {
                    if (listsState.data.isEmpty()) {
                        Text("لا توجد ملفات قنوات محفوظة بعد.")
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(280.dp)
                        ) {
                            items(listsState.data, key = { it.id }) { file ->
                                val proc = ReceiverProcessor.fromId(file.processorType)
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = BlueprintSurfaceElevated),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(1.dp, BlueprintCardBorder, RoundedCornerShape(12.dp))
                                        .clickable {
                                            onSelect(file)
                                            onDismiss()
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(file.listName, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                "${proc.chipFamily} • ${file.channels.size} قناة • ${file.satelliteName}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(onClick = { onDelete(file.id) }) {
                                            Icon(Icons.Filled.Delete, contentDescription = "حذف", tint = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("إغلاق") }
        }
    )
}

private fun createTempChannelPhotoUri(context: Context): Uri {
    val imagesDir = File(context.cacheDir, "images").apply { mkdirs() }
    val photoFile = File.createTempFile("channels_${System.currentTimeMillis()}_", ".jpg", imagesDir)
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photoFile)
}

private fun decodeChannelBitmap(context: Context, uri: Uri): Bitmap? {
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

private fun queryDisplayName(context: Context, uri: Uri): String? {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) return cursor.getString(idx)
        }
    }
    return uri.lastPathSegment
}

private fun shareChannelBinaryFile(context: Context, fileName: String, bytes: ByteArray, mimeType: String) {
    val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
    val outFile = File(exportDir, fileName)
    outFile.writeBytes(bytes)
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "مشاركة ملف القنوات"))
}


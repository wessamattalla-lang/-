package com.example.ui.satellite

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.FirmwareInspectionResult
import com.example.model.EgyptianFirmwareCatalog
import com.example.model.FirmwareMode
import com.example.model.FlashMemorySize
import com.example.model.ReceiverFirmwarePackage
import com.example.ui.common.CreateTypedDocumentContract
import com.example.ui.common.TypedExportSpec
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.BlueprintCardBorder
import com.example.ui.theme.BlueprintSurface
import com.example.ui.theme.BlueprintSurfaceElevated
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldLock
import com.example.ui.theme.SkySignal
import com.example.viewmodel.MainAppViewModel
import java.io.File

private enum class CompatibilityFilter(val labelAr: String) {
    ALL("الكل"),
    MULTI_ONLY("متعدد المعالجات (مشترك)"),
    SINGLE_ONLY("معالج واحد فقط")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FirmwareHubScreen(
    viewModel: MainAppViewModel,
    contentPadding: PaddingValues
) {
    val context = LocalContext.current
    val channelList by viewModel.activeChannelList.collectAsStateWithLifecycle()
    val inspectedFirmware by viewModel.inspectedFirmware.collectAsStateWithLifecycle()
    val firmwareBusy by viewModel.firmwareBusy.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var selectedFlashFilter by remember { mutableStateOf<FlashMemorySize?>(null) }
    var selectedFamilyFilter by remember { mutableStateOf("الكل") }
    var selectedCompatFilter by remember { mutableStateOf(CompatibilityFilter.ALL) }
    var includeChannelsInFirmware by remember { mutableStateOf(true) }

    var pendingDownload by remember { mutableStateOf<Triple<ReceiverFirmwarePackage, FirmwareMode, Boolean>?>(null) }

    val createFirmwareLauncher = rememberLauncherForActivityResult(
        contract = CreateTypedDocumentContract()
    ) { uri: Uri? ->
        val req = pendingDownload
        pendingDownload = null
        if (uri != null && req != null) {
            viewModel.exportFirmwareToUri(
                context = context,
                uri = uri,
                pkg = req.first,
                mode = req.second,
                includeChannels = req.third
            )
        }
    }

    val inspectFirmwareLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val fileName = queryFirmwareDisplayName(context, uri) ?: "firmware.bin"
            viewModel.inspectFirmwareUri(context, uri, fileName)
        }
    }

    val filteredPackages = remember(
        searchQuery,
        selectedFlashFilter,
        selectedFamilyFilter,
        selectedCompatFilter
    ) {
        EgyptianFirmwareCatalog.packages.filter { pkg ->
            val matchFlash = selectedFlashFilter == null || pkg.flashSize == selectedFlashFilter
            val matchFamily = selectedFamilyFilter == "الكل" || pkg.processorFamilyFilter.equals(selectedFamilyFilter, true)
            val matchCompat = when (selectedCompatFilter) {
                CompatibilityFilter.ALL -> true
                CompatibilityFilter.MULTI_ONLY -> pkg.isMultiProcessor
                CompatibilityFilter.SINGLE_ONLY -> !pkg.isMultiProcessor
            }
            val q = searchQuery.trim()
            val matchQuery = q.isBlank() ||
                pkg.titleAr.contains(q, true) ||
                pkg.boardSignature.contains(q, true) ||
                pkg.compatibleProcessors.any { it.contains(q, true) } ||
                pkg.egyptianModels.any { it.contains(q, true) } ||
                pkg.flashSize.chipCode.contains(q, true)
            matchFlash && matchFamily && matchCompat && matchQuery
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header + Flash Dump Inspector Trigger
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "سوفت وير معالجات مصر",
                        style = MaterialTheme.typography.headlineSmall,
                        color = ElectricCyan
                    )
                    Text(
                        text = "تمييز المساحات (4 / 8 / 16 ميجا) والمعالجات المشتركة",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = { inspectFirmwareLauncher.launch(arrayOf("*/*")) },
                    modifier = Modifier.testTag("inspect_firmware_button")
                ) {
                    Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("فحص سوفت")
                }
            }
        }

        if (firmwareBusy) {
            item {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = ElectricCyan
                )
            }
        }

        // Inspected Uploaded Firmware Report Card
        inspectedFirmware?.let { report ->
            item {
                InspectedFirmwareReportCard(
                    report = report,
                    onClose = { viewModel.clearInspectedFirmware() }
                )
            }
        }

        // Filters & Embed Channels Card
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
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = { Text("ابحث باسم الرسيفر (سيناتور، كيوماكس، تايجر) أو البروسيسور") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("firmware_search_input")
                    )

                    // Flash Memory Tiers (4MB / 8MB / 16MB+)
                    Text("حجم الفلاشة الداخلية (المساحة):", style = MaterialTheme.typography.titleSmall)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = selectedFlashFilter == null,
                                onClick = { selectedFlashFilter = null },
                                label = { Text("كل المساحات (${EgyptianFirmwareCatalog.packages.size})") },
                                modifier = Modifier.testTag("flash_filter_all")
                            )
                        }
                        items(FlashMemorySize.entries) { tier ->
                            val accent = flashTierColor(tier)
                            FilterChip(
                                selected = selectedFlashFilter == tier,
                                onClick = {
                                    selectedFlashFilter = if (selectedFlashFilter == tier) null else tier
                                },
                                leadingIcon = {
                                    Icon(Icons.Filled.Storage, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                                },
                                label = { Text(tier.shortBadge) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = accent.copy(alpha = 0.22f),
                                    selectedLabelColor = accent
                                ),
                                modifier = Modifier.testTag("flash_filter_${tier.mb}mb")
                            )
                        }
                    }

                    // Multi-Processor vs Single-Processor Filter
                    Text("التوافق مع المعالجات:", style = MaterialTheme.typography.titleSmall)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(CompatibilityFilter.entries) { filter ->
                            FilterChip(
                                selected = selectedCompatFilter == filter,
                                onClick = { selectedCompatFilter = filter },
                                label = { Text(filter.labelAr) },
                                modifier = Modifier.testTag("compat_filter_${filter.name.lowercase()}")
                            )
                        }
                    }

                    // Processor Family Filter
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(EgyptianFirmwareCatalog.processorFamilyFilters) { fam ->
                            FilterChip(
                                selected = selectedFamilyFilter == fam,
                                onClick = { selectedFamilyFilter = fam },
                                label = { Text(fam) }
                            )
                        }
                    }

                    // Embed active channel list inside exported firmware toggle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(BlueprintSurface, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "دمج ملف قنواتي داخل السوفت وير",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "${channelList.listName} (${channelList.channels.size} قناة)",
                                style = MaterialTheme.typography.bodyMedium,
                                color = ElectricCyan
                            )
                        }
                        Switch(
                            checked = includeChannelsInFirmware,
                            onCheckedChange = { includeChannelsInFirmware = it },
                            modifier = Modifier.testTag("embed_channels_switch")
                        )
                    }
                }
            }
        }

        // Empty State
        if (filteredPackages.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = BlueprintSurface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Memory, contentDescription = null, tint = AmberWarn, modifier = Modifier.size(36.dp))
                        Text("لا يوجد سوفت وير مطابق لخيارات البحث الحالية", style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }

        // Firmware Packages List
        items(filteredPackages, key = { it.id }) { pkg ->
            FirmwarePackageCard(
                pkg = pkg,
                busy = firmwareBusy,
                onDownloadUsb = {
                    pendingDownload = Triple(pkg, FirmwareMode.USB_ALL_CODE, includeChannelsInFirmware)
                    createFirmwareLauncher.launch(
                        TypedExportSpec(
                            viewModel.buildFirmwareFileName(pkg, FirmwareMode.USB_ALL_CODE),
                            "application/octet-stream"
                        )
                    )
                },
                onDownloadSpiDump = {
                    pendingDownload = Triple(pkg, FirmwareMode.SPI_FLASH_DUMP, includeChannelsInFirmware)
                    createFirmwareLauncher.launch(
                        TypedExportSpec(
                            viewModel.buildFirmwareFileName(pkg, FirmwareMode.SPI_FLASH_DUMP),
                            "application/octet-stream"
                        )
                    )
                },
                onShare = {
                    viewModel.prepareShareableFirmwareFile(
                        context = context,
                        pkg = pkg,
                        mode = FirmwareMode.USB_ALL_CODE,
                        includeChannels = includeChannelsInFirmware
                    ) { file ->
                        shareFirmwareFile(context, file)
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FirmwarePackageCard(
    pkg: ReceiverFirmwarePackage,
    busy: Boolean,
    onDownloadUsb: () -> Unit,
    onDownloadSpiDump: () -> Unit,
    onShare: () -> Unit
) {
    val flashColor = flashTierColor(pkg.flashSize)
    val compatColor = if (pkg.isMultiProcessor) EmeraldLock else AmberWarn

    Card(
        colors = CardDefaults.cardColors(containerColor = BlueprintSurfaceElevated),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, flashColor.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
            .testTag("firmware_card_${pkg.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top Badges Row: Flash Size (4MB / 8MB / 16MB+) + Multi-Processor vs Single-Processor
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .background(flashColor.copy(alpha = 0.18f), RoundedCornerShape(10.dp))
                        .border(1.dp, flashColor, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Filled.Storage, contentDescription = null, tint = flashColor, modifier = Modifier.size(15.dp))
                        Text(
                            text = pkg.flashSize.labelAr,
                            style = MaterialTheme.typography.labelMedium,
                            color = flashColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .background(compatColor.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
                        .border(1.dp, compatColor, RoundedCornerShape(10.dp))
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(
                            imageVector = if (pkg.isMultiProcessor) Icons.Filled.Hub else Icons.Filled.Memory,
                            contentDescription = null,
                            tint = compatColor,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (pkg.isMultiProcessor) {
                                "مشترك (${pkg.compatibleProcessors.size} معالجات)"
                            } else {
                                "معالج واحد محدد"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = compatColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Title & Board / DDR metadata
            Text(
                text = pkg.titleAr,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "البوردة: ${pkg.boardSignature} • الرام: ${pkg.ddrRam} • الإصدار: ${pkg.version}",
                style = MaterialTheme.typography.labelSmall,
                color = SkySignal
            )

            // Compatible Processors Highlight Box
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BlueprintSurface, RoundedCornerShape(12.dp))
                    .border(1.dp, compatColor.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = if (pkg.isMultiProcessor) "المعالجات المتوافقة مع هذا الملف:" else "المعالج المخصص لهذا الملف:",
                    style = MaterialTheme.typography.labelMedium,
                    color = compatColor,
                    fontWeight = FontWeight.Bold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    pkg.compatibleProcessors.forEach { cpu ->
                        Box(
                            modifier = Modifier
                                .background(compatColor.copy(alpha = 0.15f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(cpu, style = MaterialTheme.typography.labelMedium, color = Color.White)
                        }
                    }
                }
                Text(
                    text = pkg.multiProcessorNoteAr,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Egyptian Market Models
            Text(
                text = "أشهر الأجهزة بمصر: ${pkg.egyptianModels.joinToString(" • ")}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            // Features bullets
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                pkg.featuresAr.forEach { feat ->
                    Text(
                        text = "• $feat",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Warning Strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AmberWarn.copy(alpha = 0.12f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Filled.Warning, contentDescription = null, tint = AmberWarn, modifier = Modifier.size(16.dp))
                Text(
                    text = pkg.warningAr,
                    style = MaterialTheme.typography.labelSmall,
                    color = AmberWarn
                )
            }

            // Action Buttons: USB Upgrade, Full SPI Flash Dump (4/8/16MB), Share
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onDownloadUsb,
                    enabled = !busy,
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("download_usb_${pkg.id}")
                ) {
                    Icon(Icons.Filled.Download, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("سوفت USB (.${pkg.fileExtension})", color = MaterialTheme.colorScheme.onPrimary)
                }

                OutlinedButton(
                    onClick = onDownloadSpiDump,
                    enabled = !busy,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("download_spi_${pkg.id}")
                ) {
                    Icon(Icons.Filled.Storage, contentDescription = null, tint = flashColor, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("فلاشة ${pkg.flashSize.mb}MB", color = flashColor)
                }

                IconButton(
                    onClick = onShare,
                    enabled = !busy
                ) {
                    Icon(Icons.Filled.Share, contentDescription = "مشاركة السوفت وير", tint = ElectricCyan)
                }
            }
        }
    }
}

@Composable
private fun InspectedFirmwareReportCard(
    report: FirmwareInspectionResult,
    onClose: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = BlueprintSurface),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, EmeraldLock, RoundedCornerShape(16.dp))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.Verified, contentDescription = null, tint = EmeraldLock)
                    Text("نتيجة فحص السوفت وير: ${report.fileName}", style = MaterialTheme.typography.titleSmall, color = EmeraldLock)
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, contentDescription = "إغلاق التقرير")
                }
            }
            Text("المساحة المكتشفة: ${report.detectedFlashSizeLabel}", style = MaterialTheme.typography.bodyMedium, color = ElectricCyan)
            Text(
                text = if (report.isMultiProcessorLikely) {
                    "توافق متعدد المعالجات: ${report.detectedProcessors.joinToString(" • ")}"
                } else {
                    "المعالج المكتشف: ${report.detectedProcessors.joinToString(" • ")}"
                },
                style = MaterialTheme.typography.bodyMedium
            )
            if (report.detectedBoardHints.isNotEmpty()) {
                Text("توقيع البوردة: ${report.detectedBoardHints.joinToString(" / ")}", style = MaterialTheme.typography.labelSmall, color = AmberWarn)
            }
            Text(
                text = "الحجم بالبايت: ${report.totalBytes} B • CRC32: ${report.crc32Hex}" +
                    if (report.embeddedChannelCount > 0) " • قنوات مدمجة: ${report.embeddedChannelCount}" else "",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun flashTierColor(tier: FlashMemorySize): Color = when (tier) {
    FlashMemorySize.MB_4 -> ElectricCyan
    FlashMemorySize.MB_8 -> AmberWarn
    FlashMemorySize.MB_16_PLUS -> EmeraldLock
}

private fun queryFirmwareDisplayName(context: Context, uri: Uri): String? {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) return cursor.getString(idx)
        }
    }
    return uri.lastPathSegment
}

private fun shareFirmwareFile(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/octet-stream"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "مشاركة ملف السوفت وير"))
}

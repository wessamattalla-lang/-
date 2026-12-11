package com.example.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CctvAiPlannerRepository
import com.example.data.CctvBomExcelExporter
import com.example.data.ChannelAiExtractorRepository
import com.example.data.ChannelFileProcessorCodec
import com.example.data.FirmwareInspectionResult
import com.example.data.FirmwarePackageBuilder
import com.example.data.ProjectRepository
import com.example.data.UpdatedChannelDatabase
import com.example.model.CableRoutingMode
import com.example.model.CameraLens
import com.example.model.CameraNode
import com.example.model.CctvProject
import com.example.model.ChannelListFile
import com.example.model.FirmwareMode
import com.example.model.MaterialItem
import com.example.model.ReceiverFirmwarePackage
import com.example.model.ReceiverProcessor
import com.example.model.SatChannel
import com.example.model.SatelliteCatalog
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface AiStatus {
    data object Idle : AiStatus
    data object Analyzing : AiStatus
    data class Error(val message: String) : AiStatus
}

class MainAppViewModel(
    private val projectRepository: ProjectRepository,
    private val aiPlanner: CctvAiPlannerRepository,
    private val channelAiExtractor: ChannelAiExtractorRepository,
    private val currentUserId: String
) : ViewModel() {

    val cctvProjects: StateFlow<UiState<List<CctvProject>>> =
        projectRepository.observeCctvProjects(currentUserId)
            .map<List<CctvProject>, UiState<List<CctvProject>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing CCTV projects", rootError)
                emit(UiState.Error(rootError.message ?: "تعذر تحميل مشاريع الكاميرات"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    val channelLists: StateFlow<UiState<List<ChannelListFile>>> =
        projectRepository.observeChannelLists(currentUserId)
            .map<List<ChannelListFile>, UiState<List<ChannelListFile>>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing channel lists", rootError)
                emit(UiState.Error(rootError.message ?: "تعذر تحميل ملفات القنوات"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    private val _routingMode = MutableStateFlow(CableRoutingMode.WALL_PERIMETER)
    val routingMode: StateFlow<CableRoutingMode> = _routingMode.asStateFlow()

    private val _activeSurvey = MutableStateFlow(createDefaultBlankProject())
    val activeSurvey: StateFlow<CctvProject> = _activeSurvey.asStateFlow()

    private val _selectedCameraIndex = MutableStateFlow(0)
    val selectedCameraIndex: StateFlow<Int> = _selectedCameraIndex.asStateFlow()

    private val _aiStatus = MutableStateFlow<AiStatus>(AiStatus.Idle)
    val aiStatus: StateFlow<AiStatus> = _aiStatus.asStateFlow()

    private val _channelAiStatus = MutableStateFlow<AiStatus>(AiStatus.Idle)
    val channelAiStatus: StateFlow<AiStatus> = _channelAiStatus.asStateFlow()

    private val _activeChannelList = MutableStateFlow(createDefaultChannelList())
    val activeChannelList: StateFlow<ChannelListFile> = _activeChannelList.asStateFlow()

    private val _selectedSatelliteIds = MutableStateFlow(setOf("nilesat"))
    val selectedSatelliteIds: StateFlow<Set<String>> = _selectedSatelliteIds.asStateFlow()

    private val _inspectedFirmware = MutableStateFlow<FirmwareInspectionResult?>(null)
    val inspectedFirmware: StateFlow<FirmwareInspectionResult?> = _inspectedFirmware.asStateFlow()

    private val _firmwareBusy = MutableStateFlow(false)
    val firmwareBusy: StateFlow<Boolean> = _firmwareBusy.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    // --- CCTV Actions ---

    fun setRoutingMode(mode: CableRoutingMode) {
        _routingMode.value = mode
        _activeSurvey.value = aiPlanner.recalculateProjectEngineering(_activeSurvey.value, mode)
    }

    fun analyzePhotosForCctvPlan(
        photos: List<Bitmap>,
        siteName: String,
        widthMeters: Double?,
        lengthMeters: Double?,
        ceilingHeightMeters: Double,
        cableType: String,
        notes: String
    ) {
        viewModelScope.launch {
            _aiStatus.value = AiStatus.Analyzing
            try {
                val generated = aiPlanner.analyzeSpaceAndBuildPlan(
                    sitePhotos = photos,
                    userSiteName = siteName,
                    userWidthMeters = widthMeters,
                    userLengthMeters = lengthMeters,
                    ceilingHeightMeters = ceilingHeightMeters,
                    cableType = cableType,
                    routingMode = _routingMode.value,
                    extraNotes = notes
                )
                val existingId = _activeSurvey.value.id
                val existingCreatedAt = _activeSurvey.value.createdAt
                _activeSurvey.value = generated.copy(
                    id = existingId,
                    userId = currentUserId,
                    createdAt = existingCreatedAt
                )
                _selectedCameraIndex.value = 0
                _aiStatus.value = AiStatus.Idle
                _snackbarMessage.value = "تم تحليل المكان وحساب الكاميرات والأسلاك والخامات بدقة بالمتر"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI CCTV analysis failed", e)
                val msg = e.localizedMessage ?: "فشل تحليل الصور بالذكاء الاصطناعي"
                _aiStatus.value = AiStatus.Error(msg)
            }
        }
    }

    fun dismissAiError() {
        _aiStatus.value = AiStatus.Idle
    }

    fun dismissChannelAiError() {
        _channelAiStatus.value = AiStatus.Idle
    }

    fun startNewBlankProject() {
        _activeSurvey.value = createDefaultBlankProject()
        _selectedCameraIndex.value = 0
    }

    fun openSavedProject(project: CctvProject) {
        _activeSurvey.value = aiPlanner.recalculateProjectEngineering(project, _routingMode.value)
        _selectedCameraIndex.value = 0
    }

    fun updateProjectMetadata(
        siteName: String,
        spaceType: String,
        widthMeters: Double,
        lengthMeters: Double,
        ceilingHeightMeters: Double,
        cableType: String
    ) {
        val current = _activeSurvey.value
        val updated = current.copy(
            siteName = siteName,
            spaceType = spaceType,
            roomWidthMeters = widthMeters.coerceIn(1.0, 500.0),
            roomLengthMeters = lengthMeters.coerceIn(1.0, 500.0),
            ceilingHeightMeters = ceilingHeightMeters.coerceIn(1.5, 50.0),
            cableType = cableType
        )
        _activeSurvey.value = aiPlanner.recalculateProjectEngineering(updated, _routingMode.value)
    }

    fun selectCamera(index: Int) {
        if (index in _activeSurvey.value.cameras.indices) {
            _selectedCameraIndex.value = index
        }
    }

    fun moveCamera(index: Int, xNorm: Double, yNorm: Double) {
        val current = _activeSurvey.value
        if (index !in current.cameras.indices) return
        val updatedList = current.cameras.toMutableList()
        updatedList[index] = updatedList[index].copy(
            xNorm = xNorm.coerceIn(0.04, 0.96),
            yNorm = yNorm.coerceIn(0.04, 0.96)
        )
        _activeSurvey.value = aiPlanner.recalculateProjectEngineering(current.copy(cameras = updatedList), _routingMode.value)
    }

    fun setSelectedCameraCoordinates(xMeters: Double, yMeters: Double) {
        val current = _activeSurvey.value
        val idx = _selectedCameraIndex.value
        if (idx !in current.cameras.indices) return
        val nx = (xMeters / current.roomWidthMeters).coerceIn(0.04, 0.96)
        val ny = (yMeters / current.roomLengthMeters).coerceIn(0.04, 0.96)
        moveCamera(idx, nx, ny)
    }

    /**
     * Positions the currently selected camera at [horizontalMeters] distance from DVR
     * along its current compass vector from DVR (expanding room bounds cleanly if needed),
     * then recalculates cable lengths and BOM.
     */
    fun applyMeasuredDistanceToSelectedCamera(horizontalMeters: Double, estimatedTotalMeters: Double) {
        val current = _activeSurvey.value
        val idx = _selectedCameraIndex.value
        if (idx !in current.cameras.indices) return

        val dvrXM = current.dvrPositionX * current.roomWidthMeters
        val dvrYM = current.dvrPositionY * current.roomLengthMeters
        val cam = current.cameras[idx]
        val camXM = cam.xNorm * current.roomWidthMeters
        val camYM = cam.yNorm * current.roomLengthMeters

        var dx = camXM - dvrXM
        var dy = camYM - dvrYM
        val currentDist = kotlin.math.hypot(dx, dy)
        if (currentDist < 0.2) {
            dx = 1.0
            dy = 0.0
        } else {
            dx /= currentDist
            dy /= currentDist
        }

        val targetXM = (dvrXM + dx * horizontalMeters).coerceAtLeast(0.4)
        val targetYM = (dvrYM + dy * horizontalMeters).coerceAtLeast(0.4)

        val newWidth = maxOf(current.roomWidthMeters, targetXM + 0.5).coerceAtMost(250.0)
        val newLength = maxOf(current.roomLengthMeters, targetYM + 0.5).coerceAtMost(250.0)

        val updatedList = current.cameras.toMutableList()
        updatedList[idx] = cam.copy(
            xNorm = (targetXM / newWidth).coerceIn(0.04, 0.96),
            yNorm = (targetYM / newLength).coerceIn(0.04, 0.96)
        )

        val resized = current.copy(
            roomWidthMeters = (newWidth * 10.0).roundToInt() / 10.0,
            roomLengthMeters = (newLength * 10.0).roundToInt() / 10.0,
            cameras = updatedList
        )
        _activeSurvey.value = aiPlanner.recalculateProjectEngineering(resized, _routingMode.value)
        _snackbarMessage.value = "تم ضبط مسافة ${cam.label}: $horizontalMeters م (السلك المقدر ~$estimatedTotalMeters م)"
    }

    fun buildBomExcelExport(): Triple<String, ByteArray, String> {
        val project = _activeSurvey.value
        val bytes = CctvBomExcelExporter.buildBomXlsx(project, _routingMode.value)
        val safeBase = project.siteName.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").ifBlank { "cctv_bom" }
        val fileName = "${safeBase}_purchasing_list.xlsx"
        return Triple(fileName, bytes, CctvBomExcelExporter.XLSX_MIME)
    }

    fun moveDvr(xNorm: Double, yNorm: Double) {
        val current = _activeSurvey.value
        _activeSurvey.value = aiPlanner.recalculateProjectEngineering(
            current.copy(
                dvrPositionX = xNorm.coerceIn(0.04, 0.96),
                dvrPositionY = yNorm.coerceIn(0.04, 0.96)
            ),
            _routingMode.value
        )
    }

    fun rotateSelectedCamera(deltaDeg: Double) {
        val current = _activeSurvey.value
        val idx = _selectedCameraIndex.value
        if (idx !in current.cameras.indices) return
        val updatedList = current.cameras.toMutableList()
        val cam = updatedList[idx]
        val newAngle = (cam.angleDeg + deltaDeg + 360.0) % 360.0
        updatedList[idx] = cam.copy(angleDeg = newAngle)
        _activeSurvey.value = current.copy(cameras = updatedList)
    }

    fun setSelectedCameraLens(lens: CameraLens) {
        val current = _activeSurvey.value
        val idx = _selectedCameraIndex.value
        if (idx !in current.cameras.indices) return
        val updatedList = current.cameras.toMutableList()
        val cam = updatedList[idx]
        updatedList[idx] = cam.copy(
            lensMm = lens.mm,
            fovDeg = lens.fovDeg,
            rangeMeters = lens.effectiveRangeMeters
        )
        _activeSurvey.value = current.copy(cameras = updatedList)
    }

    fun adjustSelectedCameraHeight(deltaMeters: Double) {
        val current = _activeSurvey.value
        val idx = _selectedCameraIndex.value
        if (idx !in current.cameras.indices) return
        val updatedList = current.cameras.toMutableList()
        val cam = updatedList[idx]
        val clamped = (cam.mountHeightMeters + deltaMeters).coerceIn(1.5, current.ceilingHeightMeters)
        val rounded = (clamped * 10.0).roundToInt() / 10.0
        updatedList[idx] = cam.copy(mountHeightMeters = rounded)
        _activeSurvey.value = aiPlanner.recalculateProjectEngineering(current.copy(cameras = updatedList), _routingMode.value)
    }

    fun toggleSelectedCameraType() {
        val current = _activeSurvey.value
        val idx = _selectedCameraIndex.value
        if (idx !in current.cameras.indices) return
        val updatedList = current.cameras.toMutableList()
        val cam = updatedList[idx]
        val nextType = if (cam.cameraType.contains("Bullet", true)) "Dome 5MP" else "Bullet 5MP IR"
        updatedList[idx] = cam.copy(cameraType = nextType)
        _activeSurvey.value = aiPlanner.recalculateProjectEngineering(current.copy(cameras = updatedList), _routingMode.value)
    }

    fun addCameraNode() {
        val current = _activeSurvey.value
        if (current.cameras.size >= 24) {
            _snackbarMessage.value = "الحد الأقصى 24 كاميرا للمشروع"
            return
        }
        val num = current.cameras.size + 1
        val lens = CameraLens.STANDARD_3_6
        val newCam = CameraNode(
            label = "كاميرا $num",
            xNorm = (0.2 + (num % 4) * 0.2).coerceIn(0.1, 0.9),
            yNorm = if (num % 2 == 0) 0.85 else 0.15,
            angleDeg = if (num % 2 == 0) 270.0 else 90.0,
            fovDeg = lens.fovDeg,
            rangeMeters = lens.effectiveRangeMeters,
            cableMeters = 10.0,
            cameraType = "Dome 5MP",
            lensMm = lens.mm,
            mountHeightMeters = (current.ceilingHeightMeters - 0.3).coerceAtLeast(2.2)
        )
        val updated = current.copy(cameras = current.cameras + newCam)
        _activeSurvey.value = aiPlanner.recalculateProjectEngineering(updated, _routingMode.value)
        _selectedCameraIndex.value = updated.cameras.lastIndex
    }

    fun removeSelectedCamera() {
        val current = _activeSurvey.value
        val idx = _selectedCameraIndex.value
        if (idx !in current.cameras.indices) return
        val updatedList = current.cameras.toMutableList().apply { removeAt(idx) }
        _activeSurvey.value = aiPlanner.recalculateProjectEngineering(current.copy(cameras = updatedList), _routingMode.value)
        _selectedCameraIndex.value = (_selectedCameraIndex.value - 1).coerceAtLeast(0)
    }

    fun addOrUpdateMaterial(item: MaterialItem, editIndex: Int? = null) {
        val current = _activeSurvey.value
        val list = current.materials.toMutableList()
        if (editIndex != null && editIndex in list.indices) {
            list[editIndex] = item
        } else if (list.size < 30) {
            list.add(item)
        }
        _activeSurvey.value = current.copy(materials = list)
    }

    fun removeMaterial(index: Int) {
        val current = _activeSurvey.value
        if (index !in current.materials.indices) return
        val list = current.materials.toMutableList().apply { removeAt(index) }
        _activeSurvey.value = current.copy(materials = list)
    }

    fun saveCurrentCctvProject() {
        viewModelScope.launch {
            val result = projectRepository.saveCctvProject(_activeSurvey.value)
            result.onSuccess { docId ->
                _activeSurvey.value = _activeSurvey.value.copy(id = docId, userId = currentUserId)
                _snackbarMessage.value = "تم حفظ المخطط وطلب الخامات في السحابة"
            }.onFailure { err ->
                _snackbarMessage.value = "تعذر الحفظ: ${err.localizedMessage ?: "خطأ غير متوقع"}"
            }
        }
    }

    fun deleteCctvProject(projectId: String) {
        viewModelScope.launch {
            val res = projectRepository.deleteCctvProject(projectId)
            res.onSuccess {
                if (_activeSurvey.value.id == projectId) {
                    _activeSurvey.value = createDefaultBlankProject()
                }
                _snackbarMessage.value = "تم حذف المشروع"
            }.onFailure { err ->
                _snackbarMessage.value = "فشل الحذف: ${err.localizedMessage}"
            }
        }
    }

    // --- Satellite Channel List Actions ---

    fun importChannelFile(
        bytes: ByteArray,
        fileName: String,
        fallbackProcessor: ReceiverProcessor,
        context: Context? = null
    ) {
        viewModelScope.launch {
            val parsed = withContext(Dispatchers.Default) {
                ChannelFileProcessorCodec.parseBytes(bytes, fileName, fallbackProcessor, context)
            }
            val currentList = _activeChannelList.value
            val importedChannels = if (parsed.channels.isNotEmpty()) parsed.channels else currentList.channels
            _activeChannelList.value = ChannelListFile(
                id = currentList.id,
                userId = currentUserId,
                listName = fileName.substringBeforeLast(".").ifBlank { "ملف قنوات مستورد" },
                processorType = parsed.detectedProcessor.id,
                satelliteName = currentList.satelliteName.ifBlank { "Nilesat 7.0°W" },
                sourceFileName = fileName,
                channels = importedChannels,
                createdAt = currentList.createdAt
            )
            _snackbarMessage.value = parsed.parseSummary
        }
    }

    fun extractChannelsFromPhotos(photos: List<Bitmap>, targetProcessor: ReceiverProcessor) {
        viewModelScope.launch {
            _channelAiStatus.value = AiStatus.Analyzing
            try {
                val extracted = channelAiExtractor.extractChannelsFromPhotos(photos)
                if (extracted.channels.isEmpty()) {
                    _channelAiStatus.value = AiStatus.Error("لم يتم العثور على أسماء قنوات واضحة في الصورة.")
                    return@launch
                }
                val current = _activeChannelList.value
                _activeChannelList.value = ChannelListFile(
                    id = current.id,
                    userId = currentUserId,
                    listName = "قنوات مستخرجة من صورة - ${targetProcessor.chipFamily}",
                    processorType = targetProcessor.id,
                    satelliteName = extracted.satelliteName,
                    sourceFileName = "photo_ocr.${targetProcessor.fileExtension}",
                    channels = renumberChannels(extracted.channels),
                    createdAt = current.createdAt
                )
                _channelAiStatus.value = AiStatus.Idle
                _snackbarMessage.value = "تم استخراج ${extracted.channels.size} قناة من الصورة بنجاح"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI channel extraction failed", e)
                _channelAiStatus.value = AiStatus.Error(e.localizedMessage ?: "تعذر تحليل صورة القنوات")
            }
        }
    }

    fun convertToProcessor(target: ReceiverProcessor) {
        val current = _activeChannelList.value
        _activeChannelList.value = current.copy(
            processorType = target.id
        )
        _snackbarMessage.value = "تم التحويل وجاهز للتنزيل بصيغة ${target.displayNameAr} (.${target.fileExtension})"
    }

    fun toggleSatelliteSelection(satId: String) {
        val current = _selectedSatelliteIds.value.toMutableSet()
        if (satId in current) {
            if (current.size > 1) current.remove(satId)
        } else {
            current.add(satId)
        }
        _selectedSatelliteIds.value = current
    }

    fun selectSingleSatellite(satId: String) {
        _selectedSatelliteIds.value = setOf(satId)
    }

    fun selectAllCommonSatellitesPack() {
        _selectedSatelliteIds.value = setOf("nilesat", "amos4w", "hotbird", "badr", "eshailsat", "astra19", "turksat")
    }

    fun selectAllCatalogSatellites() {
        _selectedSatelliteIds.value = SatelliteCatalog.satellites.map { it.id }.toSet()
    }

    fun loadUpdatedChannelsForSelection(processor: ReceiverProcessor, mergeWithExisting: Boolean = false) {
        val satIds = _selectedSatelliteIds.value
        val updatedPack = UpdatedChannelDatabase.buildUpdatedChannelsForSatellites(satIds)
        val selectedTargets = SatelliteCatalog.satellites.filter { it.id in satIds }
        val satLabel = when {
            selectedTargets.size == 1 -> selectedTargets.first().nameEn
            selectedTargets.size == SatelliteCatalog.satellites.size -> "Multi-Sat (${selectedTargets.size} Sats)"
            else -> selectedTargets.joinToString(" + ") { it.nameEn.substringBefore(" ") }
        }
        val baseChannels = if (mergeWithExisting) {
            val existing = _activeChannelList.value.channels
            val seenKeys = existing.map { "${it.name.lowercase()}_${it.frequency}" }.toHashSet()
            existing + updatedPack.filter { seenKeys.add("${it.name.lowercase()}_${it.frequency}") }
        } else {
            updatedPack
        }
        val listTitle = if (selectedTargets.size == 1) {
            "${selectedTargets.first().nameAr} - محدث ${UpdatedChannelDatabase.RELEASE_DATE_LABEL}"
        } else {
            "ملف متحرك ${selectedTargets.size} أقمار - ${UpdatedChannelDatabase.RELEASE_DATE_LABEL}"
        }
        _activeChannelList.value = ChannelListFile(
            id = _activeChannelList.value.id,
            userId = currentUserId,
            listName = listTitle,
            processorType = processor.id,
            satelliteName = satLabel,
            sourceFileName = "camsat_${UpdatedChannelDatabase.RELEASE_DATE_LABEL}.${processor.fileExtension}",
            channels = renumberChannels(baseChannels)
        )
        _snackbarMessage.value = "تم تحميل ${baseChannels.size} قناة محدثة بتاريخ ${UpdatedChannelDatabase.RELEASE_DATE_LABEL} (${selectedTargets.size} قمر)"
    }

    fun loadSampleChannelList(processor: ReceiverProcessor, satelliteName: String) {
        loadUpdatedChannelsForSelection(processor, mergeWithExisting = false)
    }

    fun openSavedChannelList(listFile: ChannelListFile) {
        _activeChannelList.value = listFile
    }

    fun updateChannelListMeta(listName: String, processor: ReceiverProcessor, satelliteName: String) {
        _activeChannelList.value = _activeChannelList.value.copy(
            listName = listName,
            processorType = processor.id,
            satelliteName = satelliteName
        )
    }

    fun addOrUpdateChannel(channel: SatChannel, editIndex: Int?) {
        val current = _activeChannelList.value
        val list = current.channels.toMutableList()
        if (editIndex != null && editIndex in list.indices) {
            list[editIndex] = channel.copy(number = (editIndex + 1).toLong())
        } else if (list.size < 400) {
            list.add(channel.copy(number = (list.size + 1).toLong()))
        }
        _activeChannelList.value = current.copy(channels = renumberChannels(list))
    }

    fun moveChannel(fromIndex: Int, toIndex: Int) {
        val current = _activeChannelList.value
        val list = current.channels.toMutableList()
        if (fromIndex !in list.indices || toIndex !in list.indices) return
        val item = list.removeAt(fromIndex)
        list.add(toIndex, item)
        _activeChannelList.value = current.copy(channels = renumberChannels(list))
    }

    fun toggleChannelFavorite(index: Int) {
        val current = _activeChannelList.value
        if (index !in current.channels.indices) return
        val list = current.channels.toMutableList()
        list[index] = list[index].copy(favorite = !list[index].favorite)
        _activeChannelList.value = current.copy(channels = list)
    }

    fun deleteChannel(index: Int) {
        val current = _activeChannelList.value
        if (index !in current.channels.indices) return
        val list = current.channels.toMutableList().apply { removeAt(index) }
        _activeChannelList.value = current.copy(channels = renumberChannels(list))
    }

    fun sortChannelsByCategoryOrFav() {
        val current = _activeChannelList.value
        val sorted = current.channels.sortedWith(
            compareByDescending<SatChannel> { it.favorite }.thenBy { it.category }.thenBy { it.name }
        )
        _activeChannelList.value = current.copy(channels = renumberChannels(sorted))
        _snackbarMessage.value = "تم ترتيب القنوات حسب المفضلة والفئة"
    }

    fun saveCurrentChannelList() {
        viewModelScope.launch {
            val res = projectRepository.saveChannelList(_activeChannelList.value)
            res.onSuccess { docId ->
                _activeChannelList.value = _activeChannelList.value.copy(id = docId, userId = currentUserId)
                _snackbarMessage.value = "تم حفظ ملف القنوات في السحابة"
            }.onFailure { err ->
                _snackbarMessage.value = "فشل الحفظ: ${err.localizedMessage}"
            }
        }
    }

    fun deleteChannelList(listId: String) {
        viewModelScope.launch {
            val res = projectRepository.deleteChannelList(listId)
            res.onSuccess {
                if (_activeChannelList.value.id == listId) {
                    _activeChannelList.value = createDefaultChannelList()
                }
                _snackbarMessage.value = "تم حذف ملف القنوات"
            }
        }
    }

    fun buildExportBytesForCurrentList(
        targetProcessor: ReceiverProcessor? = null,
        singleSatelliteNameFilter: String? = null
    ): Triple<String, ByteArray, String> {
        val list = _activeChannelList.value
        val processor = targetProcessor ?: ReceiverProcessor.fromId(list.processorType)
        val filteredChannels = if (singleSatelliteNameFilter.isNullOrBlank()) {
            list.channels
        } else {
            list.channels.filter {
                it.satelliteName.equals(singleSatelliteNameFilter, ignoreCase = true) ||
                    it.satelliteName.contains(singleSatelliteNameFilter.substringBefore(" "), ignoreCase = true)
            }.ifEmpty { list.channels }
        }
        val exportSatName = singleSatelliteNameFilter ?: list.satelliteName
        val safeBase = (singleSatelliteNameFilter ?: list.listName)
            .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            .trim('_')
            .ifBlank { "channels" }
        val fileName = "${safeBase}_${UpdatedChannelDatabase.RELEASE_DATE_LABEL}_${processor.id.lowercase()}.${processor.fileExtension}"
        val bytes = ChannelFileProcessorCodec.encodeForProcessor(
            listName = list.listName,
            satelliteName = exportSatName,
            processor = processor,
            channels = filteredChannels
        )
        val mime = when (processor) {
            ReceiverProcessor.EXCEL_XLSX -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            ReceiverProcessor.EXCEL_CSV -> "text/csv"
            ReceiverProcessor.ENIGMA2, ReceiverProcessor.HISILICON -> "application/xml"
            else -> "application/octet-stream"
        }
        return Triple(fileName, bytes, mime)
    }

    // --- Receiver Firmware Hub Actions ---

    fun buildFirmwareFileName(pkg: ReceiverFirmwarePackage, mode: FirmwareMode): String {
        return "${pkg.id}_${mode.tag.lowercase()}_${pkg.flashSize.mb}MB.${pkg.fileExtension}"
    }

    fun exportFirmwareToUri(
        context: Context,
        uri: Uri,
        pkg: ReceiverFirmwarePackage,
        mode: FirmwareMode,
        includeChannels: Boolean
    ) {
        viewModelScope.launch {
            _firmwareBusy.value = true
            try {
                val list = _activeChannelList.value
                val writtenBytes = withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        FirmwarePackageBuilder.writeFirmwareToStream(
                            pkg = pkg,
                            mode = mode,
                            channels = list.channels,
                            satelliteName = list.satelliteName,
                            includeChannels = includeChannels,
                            output = out
                        )
                    } ?: throw IllegalStateException("تعذر فتح مسار الحفظ")
                }
                val sizeDesc = if (writtenBytes >= 1024L * 1024L) {
                    "%.2f MB".format(writtenBytes.toDouble() / (1024.0 * 1024.0))
                } else {
                    "${writtenBytes / 1024} KB"
                }
                _snackbarMessage.value = "تم تنزيل السوفت وير بنجاح ($sizeDesc) • ${pkg.flashSize.shortBadge}"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _snackbarMessage.value = "فشل حفظ السوفت وير: ${e.localizedMessage ?: "خطأ غير متوقع"}"
            } finally {
                _firmwareBusy.value = false
            }
        }
    }

    fun prepareShareableFirmwareFile(
        context: Context,
        pkg: ReceiverFirmwarePackage,
        mode: FirmwareMode,
        includeChannels: Boolean,
        onReady: (File) -> Unit
    ) {
        viewModelScope.launch {
            _firmwareBusy.value = true
            try {
                val list = _activeChannelList.value
                val outFile = withContext(Dispatchers.IO) {
                    val dir = File(context.cacheDir, "exports").apply { mkdirs() }
                    val file = File(dir, buildFirmwareFileName(pkg, mode))
                    file.outputStream().use { out ->
                        FirmwarePackageBuilder.writeFirmwareToStream(
                            pkg = pkg,
                            mode = mode,
                            channels = list.channels,
                            satelliteName = list.satelliteName,
                            includeChannels = includeChannels,
                            output = out
                        )
                    }
                    file
                }
                onReady(outFile)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _snackbarMessage.value = "تعذر تجهيز ملف المشاركة: ${e.localizedMessage}"
            } finally {
                _firmwareBusy.value = false
            }
        }
    }

    fun inspectFirmwareUri(context: Context, uri: Uri, fileName: String) {
        viewModelScope.launch {
            _firmwareBusy.value = true
            try {
                val result = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        FirmwarePackageBuilder.inspectFirmwareStream(fileName, stream)
                    } ?: throw IllegalStateException("تعذر قراءة الملف")
                }
                _inspectedFirmware.value = result
                _snackbarMessage.value = "تم فحص الملف: ${result.detectedFlashSizeLabel}"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _snackbarMessage.value = "تعذر فحص السوفت وير: ${e.localizedMessage}"
            } finally {
                _firmwareBusy.value = false
            }
        }
    }

    fun clearInspectedFirmware() {
        _inspectedFirmware.value = null
    }

    private fun renumberChannels(list: List<SatChannel>): List<SatChannel> =
        list.mapIndexed { idx, ch -> ch.copy(number = (idx + 1).toLong()) }

    private fun createDefaultBlankProject(): CctvProject {
        val initialCameras = listOf(
            CameraNode("كاميرا 1 - المدخل", 0.50, 0.08, 90.0, 103.0, 9.0, 12.0, "Dome 5MP", 2.8, 2.8),
            CameraNode("كاميرا 2 - الكاشير", 0.14, 0.52, 20.0, 82.0, 14.0, 9.0, "Dome 5MP", 3.6, 2.8),
            CameraNode("كاميرا 3 - الواجهة", 0.86, 0.88, 225.0, 54.0, 22.0, 16.0, "Bullet 5MP IR", 6.0, 3.0)
        )
        return aiPlanner.recalculateProjectEngineering(
            CctvProject(
                userId = currentUserId,
                siteName = "مخطط جديد",
                spaceType = "متجر / مكتب",
                roomWidthMeters = 8.0,
                roomLengthMeters = 10.0,
                ceilingHeightMeters = 3.0,
                cableType = "RG59+Power",
                dvrPositionX = 0.12,
                dvrPositionY = 0.14,
                aiSummary = "التقط صورة للمساحة لتوزيع الكاميرات تلقائياً بالذكاء الاصطناعي، أو اسحب الكاميرات واضبط العدسة والارتفاع بالمتر.",
                cameras = initialCameras
            ),
            _routingMode.value
        )
    }

    private fun createDefaultChannelList(): ChannelListFile {
        val proc = ReceiverProcessor.SUNPLUS_1506
        return ChannelListFile(
            userId = currentUserId,
            listName = "نايل سات - صن بلس 1506",
            processorType = proc.id,
            satelliteName = "Nilesat 7.0°W",
            sourceFileName = "nilesat_1506.bin",
            channels = ChannelFileProcessorCodec.defaultArabSatSample(proc)
        )
    }

    private companion object {
        const val TAG = "MainAppVM"
    }
}


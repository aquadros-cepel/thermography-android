package com.tech.thermography.android.ui.thermal_anomaly

import android.net.Uri
import android.util.Base64
import android.util.Log
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tech.thermography.android.data.local.entity.EquipmentEntity
import com.tech.thermography.android.data.local.entity.PlantEntity
import com.tech.thermography.android.data.local.entity.ThermographicRecordEntity
import com.tech.thermography.android.data.local.entity.enumeration.ConditionType
import com.tech.thermography.android.data.local.entity.enumeration.ThermographicRecordType
import com.tech.thermography.android.data.local.repository.EquipmentComponentRepository
import com.tech.thermography.android.data.local.repository.EquipmentRepository
import com.tech.thermography.android.data.local.repository.PlantRepository
import com.tech.thermography.android.data.local.repository.ThermographicRecordRepository
import com.tech.thermography.android.data.local.repository.InspectionRecordRepository
import com.tech.thermography.android.data.local.repository.EquipmentComponentTemperatureLimitsRepository
import com.tech.thermography.android.data.local.repository.RiskPeriodicityDeadlineRepository
import com.tech.thermography.android.data.local.repository.UserInfoRepository
import com.tech.thermography.android.data.local.repository.ROIRepository
import com.tech.thermography.android.data.local.storage.UserSessionStore
import com.tech.thermography.android.data.local.entity.enumeration.DatetimeUnit
import com.tech.thermography.android.data.local.entity.RiskPeriodicityDeadlineEntity
import com.tech.thermography.android.flir.FlirThermogramReader
import com.tech.thermography.android.flir.toEntity
import com.tech.thermography.android.data.local.entity.enumeration.EquipmentType
import com.tech.thermography.android.data.local.entity.enumeration.RecordSyncStatus
import com.tech.thermography.android.data.local.repository.ThermogramRepository
import com.tech.thermography.android.flir.network.FlirNetworkService

import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.tech.thermography.android.flir.network.CameraConnectionState

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import org.json.JSONObject

@HiltViewModel
class ThermalAnomalyViewModel @Inject constructor(
    @param:ApplicationContext private val context: android.content.Context,
    private val plantRepository: PlantRepository,
    private val equipmentRepository: EquipmentRepository,
    private val equipmentComponentRepository: EquipmentComponentRepository,
    private val recordRepository: ThermographicRecordRepository,
    private val inspectionRecordRepository: InspectionRecordRepository,
    private val flirReader: FlirThermogramReader,
    private val thermogramRepository: ThermogramRepository,
    private val limitsRepository: EquipmentComponentTemperatureLimitsRepository,
    private val riskRepo: RiskPeriodicityDeadlineRepository,
    private val userInfoRepository: UserInfoRepository,
    private val roiRepository: ROIRepository,
    private val sessionStore: UserSessionStore,
    private val flirNetworkService: FlirNetworkService
) : ViewModel() {


    /** Nome/modelo da câmera FLIR conectada, ou null se não conectada */
    val flirConnectedCameraName: StateFlow<String?> = flirNetworkService.connectionState
        .map { state -> if (state is CameraConnectionState.Connected) state.deviceId else null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    // ─────────────────────────────────────────────────────────────────────────

    private val _uiState = MutableStateFlow(ThermalAnomalyUiState())
    val uiState: StateFlow<ThermalAnomalyUiState> = _uiState.asStateFlow()

    private val plants: StateFlow<List<PlantEntity>> = plantRepository.getAllPlants()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    init {
        // Initialize plants in UI state
        viewModelScope.launch {
            plants.collect { allPlants ->
                _uiState.update { it.copy(availablePlants = allPlants) }
            }
        }
    }

    fun onEvent(event: ThermalAnomalyEvent) {
        when (event) {

            is ThermalAnomalyEvent.InitialDataSelectedByIds -> {
                handleInitialDataSelectedByIds(
                    plantId = event.plantId,
                    equipmentId = event.equipmentId,
                    inspectionRecordId = event.inspectionRecordId,
                    thermographicId = event.thermographicId,
                    parentRecordId = event.parentRecordId,
                    initialType = event.initialType,
                    componentId = event.componentId,
                    phase = event.phase
                )
            }
            is ThermalAnomalyEvent.PlantSelectedById -> {
                viewModelScope.launch {
                    try {
                        val plant = plantRepository.getPlantById(event.plantId)
                        if (plant != null) handlePlantSelected(plant)
                    } catch (e: Exception) {
                        Log.w("ThermAnomVM", "PlantSelectedById failed: ${e.message}")
                    }
                }
            }
            is ThermalAnomalyEvent.EquipmentSelectedById -> {
                viewModelScope.launch {
                    try {
                        val equipment = equipmentRepository.getEquipmentById(event.equipmentId)
                        if (equipment != null) handleEquipmentSelected(equipment)
                    } catch (e: Exception) {
                        Log.w("ThermAnomVM", "EquipmentSelectedById failed: ${e.message}")
                    }
                }
            }
            is ThermalAnomalyEvent.InspectionRecordSelectedById -> {
                viewModelScope.launch {
                    try {
                        val record = inspectionRecordRepository.getInspectionRecordById(event.recordId)
                        if (record != null) _uiState.update { it.copy(selectedInspectionRecord = record) }
                    } catch (e: Exception) {
                        Log.w("ThermAnomVM", "InspectionRecordSelectedById failed: ${e.message}")
                    }
                }
            }
            is ThermalAnomalyEvent.PlantSelected -> handlePlantSelected(event.plant).also { _uiState.update { it.copy(isDirty = true) } }
            is ThermalAnomalyEvent.EquipmentSelected -> handleEquipmentSelected(event.equipment).also { _uiState.update { it.copy(isDirty = true) } }
            is ThermalAnomalyEvent.ComponentSelected -> handleComponentSelected(event.component).also { _uiState.update { it.copy(isDirty = true) } }
            is ThermalAnomalyEvent.UpdateRecordName -> _uiState.update { it.copy(recordName = event.value, isDirty = true) }
            is ThermalAnomalyEvent.UpdateServiceOrder -> _uiState.update { it.copy(serviceOrder = event.value, isDirty = true) }
            is ThermalAnomalyEvent.UpdateAnalysis -> _uiState.update { it.copy(analysisDescription = event.value, isDirty = true) }
            is ThermalAnomalyEvent.UpdateCurrent -> {
                val sanitized = sanitizeOneDecimal(event.value)
                if (sanitized != null) {
                    _uiState.update { it.copy(current = sanitized, isDirty = true) }
                }
            }
            is ThermalAnomalyEvent.UpdateVoltage -> {
                val sanitized = sanitizeOneDecimal(event.value)
                if (sanitized != null) {
                    _uiState.update { it.copy(voltage = sanitized, isDirty = true) }
                }
            }
            is ThermalAnomalyEvent.UpdateWindSpeed -> {
                val sanitized = sanitizeOneDecimal(event.value)
                if (sanitized != null) {
                    _uiState.update { it.copy(windSpeed = sanitized, isDirty = true) }
                }
            }
            is ThermalAnomalyEvent.UpdateThermogramPhase -> updateThermogramPhase(event.value, isReference = false)
            is ThermalAnomalyEvent.UpdateThermogramRefPhase -> updateThermogramPhase(event.value, isReference = true)
            is ThermalAnomalyEvent.UpdateCondition -> {
                _uiState.update { it.copy(condition = event.value, isDirty = true) }
                viewModelScope.launch {
                    _uiState.value.selectedPlant?.let { p ->
                        val anomalyRecords = recordRepository.getThermographicRecordsByPlantId(p.id).first()
                        setThermalRecordName(p, event.value, anomalyRecords)
                    }
                    applyRiskPeriodicity(event.value)
                    // Atualiza recomendações e descrição de análise somente após aplicar a periodicidade/condição
                    updateAnalysisAndRecommendations()
                }
            }
            is ThermalAnomalyEvent.UpdateDeadline -> {
                _uiState.update { it.copy(deadlineExecution = event.value, isDirty = true) }
            }
            is ThermalAnomalyEvent.UpdateNextMonitoring -> {
                _uiState.update { it.copy(nextMonitoring = event.value, isDirty = true) }
            }
            is ThermalAnomalyEvent.UpdateRecommendations -> _uiState.update { it.copy(recommendations = event.value, isDirty = true) }
            is ThermalAnomalyEvent.InspectionRecordSelected -> _uiState.update { it.copy(selectedInspectionRecord = event.record, isDirty = true) }
            is ThermalAnomalyEvent.ThermographicSelectedById -> {
                viewModelScope.launch {
                    try {
                        val therm = recordRepository.getThermographicRecordById(event.thermographicId)
                        if (therm != null) {
                            val plant = therm.plantId.let { plantRepository.getPlantById(it) }
                            val equipment = therm.equipmentId.let { equipmentRepository.getEquipmentById(it) }
                            val inspectionRecord = therm.routeId?.let { inspectionRecordRepository.getInspectionRecordById(it) }
                            val component = therm.componentId?.let { equipmentComponentRepository.getEquipmentComponentById(it) }

                            var loadedThermogram: com.tech.thermography.android.data.local.entity.ThermogramEntity? = null
                            var loadedRois: List<com.tech.thermography.android.data.local.entity.ROIEntity> = emptyList()
                            var loadedThermogramRef: com.tech.thermography.android.data.local.entity.ThermogramEntity? = null
                            var loadedRoisRef: List<com.tech.thermography.android.data.local.entity.ROIEntity> = emptyList()

                            try {
                                val thermogramResult = thermogramRepository.getThermogramById(therm.thermogramId)
                                loadedThermogram = thermogramResult
                                if (thermogramResult != null) {
                                    loadedRois = roiRepository.getRoisByThermogramId(thermogramResult.id).first()
                                }
                                
                                therm.thermogramRefId?.let { refId ->
                                    val thermogramRefResult = thermogramRepository.getThermogramById(refId)
                                    loadedThermogramRef = thermogramRefResult
                                    if (thermogramRefResult != null) {
                                        loadedRoisRef = roiRepository.getRoisByThermogramId(thermogramRefResult.id).first()
                                    }
                                }
                            } catch (e: Exception) {
                                Log.w("ThermAnomVM", "Failed to load thermogram or rois: ${e.message}")
                            }

                            _uiState.update { state ->
                                state.copy(
                                    selectedPlant = plant ?: state.selectedPlant,
                                    selectedEquipment = equipment ?: state.selectedEquipment,
                                    selectedComponent = component ?: state.selectedComponent,
                                    selectedInspectionRecord = inspectionRecord ?: state.selectedInspectionRecord,
                                    recordName = therm.name,
                                    serviceOrder = therm.serviceOrder ?: "",
                                    analysisDescription = therm.analysisDescription ?: "",
                                    condition = therm.condition,
                                    recommendations = therm.recommendations ?: "",
                                    current = formatOneDecimal(therm.current),
                                    voltage = formatOneDecimal(therm.voltage),
                                    windSpeed = formatOneDecimal(therm.windSpeed),
                                    deadlineExecution = therm.deadlineExecution?.atStartOfDay(ZoneId.systemDefault())?.toInstant()?.toEpochMilli(),
                                    nextMonitoring = therm.nextMonitoring?.atStartOfDay(ZoneId.systemDefault())?.toInstant()?.toEpochMilli(),
                                    isEditing = true,
                                    thermogramId = therm.id,
                                    thermogram = loadedThermogram ?: state.thermogram,
                                    thermogramRois = loadedRois.ifEmpty { state.thermogramRois },
                                    selectedRoi = loadedRois.find { it.id == loadedThermogram?.selectedRoiId } ?: loadedRois.firstOrNull(),
                                    
                                    thermogramRef = loadedThermogramRef ?: state.thermogramRef,
                                    thermogramRefRois = loadedRoisRef.ifEmpty { state.thermogramRefRois },
                                    selectedRefRoi = loadedRoisRef.find { it.id == loadedThermogramRef?.selectedRoiId } ?: loadedRoisRef.firstOrNull(),
                                    
                                    thermogramImageUri = loadedThermogram?.localImagePath?.takeIf { it.isNotBlank() }?.toUri() ?: state.thermogramImageUri,
                                    // Preenche a imagem real (localImageRefPath) a partir do thermogram, se disponível
                                    realImageUri = loadedThermogram?.localImageRefPath?.takeIf { it.isNotBlank() }?.let { path ->
                                        when {
                                            path.startsWith("content://") -> Uri.parse(path)
                                            path.startsWith("file://") -> Uri.parse(path)
                                            else -> java.io.File(path).toUri()
                                        }
                                    } ?: state.realImageUri,
                                    // Preenche a imagem de referência a partir do thermogramRef local path
                                    thermogramRefImageUri = loadedThermogramRef?.localImagePath?.takeIf { it.isNotBlank() }?.toUri() ?: state.thermogramRefImageUri
                                )
                            }
                        }
                    } catch (e: Exception) {
                        Log.w("ThermAnomVM", "Failed to load thermographic by id: ${e.message}")
                    }
                }
            }

            is ThermalAnomalyEvent.SelectRoi -> handleRoiSelected(event.roi).also { _uiState.update { it.copy(isDirty = true) } }
            is ThermalAnomalyEvent.SelectRefRoi -> handleRefRoiSelected(event.roi).also { _uiState.update { it.copy(isDirty = true) } }
            is ThermalAnomalyEvent.UpdateThermogramImage -> handleImageSelected(event.uri).also { _uiState.update { it.copy(isDirty = true) } }
            is ThermalAnomalyEvent.UpdateRefThermogramImage -> handleRefImageSelected(event.uri).also { _uiState.update { it.copy(isDirty = true) } }
            is ThermalAnomalyEvent.UpdateRealImage -> handleRealImageSelected(event.uri).also { _uiState.update { it.copy(isDirty = true) } }

            ThermalAnomalyEvent.Save -> saveRecord()
            ThermalAnomalyEvent.Cancel -> resetForm()
        }
    }

    private fun handleInitialDataSelectedByIds(
        plantId: UUID?,
        equipmentId: UUID?,
        inspectionRecordId: UUID?,
        thermographicId: UUID?,
        parentRecordId: UUID? = null,
        initialType: ThermographicRecordType? = null,
        componentId: UUID? = null,
        phase: com.tech.thermography.android.data.local.entity.enumeration.PhaseType? = null
    ) {
        viewModelScope.launch {
            try {
                if (thermographicId != null) {
                    val therm = recordRepository.getThermographicRecordById(thermographicId)
                    if (therm != null) {
                        val plant = therm.plantId.let { plantRepository.getPlantById(it) }
                        val equipment = therm.equipmentId.let { equipmentRepository.getEquipmentById(it) }
                        val inspectionRecord = therm.routeId?.let { inspectionRecordRepository.getInspectionRecordById(it) }
                        val component = therm.componentId?.let { equipmentComponentRepository.getEquipmentComponentById(it) }

                        val filteredEquipments = plant?.let { equipmentRepository.getEquipmentsByPlantId(it.id).first() } ?: emptyList()
                        val filteredInspectionRecords = equipment?.let { inspectionRecordRepository.getInspectionRecordsByEquipmentId(it.id) } ?: emptyList()

                        val componentCode = equipment?.let { getEquipmentComponentCode(it.type) } ?: ""
                        val allComponents = equipmentComponentRepository.getAllEquipmentComponents().first()
                        val availableComponents = if (componentCode.isNotEmpty()) {
                            allComponents.filter { it.code == componentCode }
                        } else emptyList()

                        var loadedThermogram: com.tech.thermography.android.data.local.entity.ThermogramEntity? = null
                        var loadedRois: List<com.tech.thermography.android.data.local.entity.ROIEntity> = emptyList()
                        var loadedThermogramRef: com.tech.thermography.android.data.local.entity.ThermogramEntity? = null
                        var loadedRoisRef: List<com.tech.thermography.android.data.local.entity.ROIEntity> = emptyList()

                        try {
                            val thermogramResult = thermogramRepository.getThermogramById(therm.thermogramId)
                            loadedThermogram = thermogramResult
                            if (thermogramResult != null) {
                                loadedRois = roiRepository.getRoisByThermogramId(thermogramResult.id).first()
                            }

                            therm.thermogramRefId?.let { refId ->
                                val thermogramRefResult = thermogramRepository.getThermogramById(refId)
                                loadedThermogramRef = thermogramRefResult
                                if (thermogramRefResult != null) {
                                    loadedRoisRef = roiRepository.getRoisByThermogramId(thermogramRefResult.id).first()
                                }
                            }
                        } catch (e: Exception) {
                            Log.w("ThermAnomVM", "Failed to load thermogram or rois: ${e.message}")
                        }

                        _uiState.update { state ->
                            state.copy(
                                selectedPlant = plant ?: state.selectedPlant,
                                selectedEquipment = equipment ?: state.selectedEquipment,
                                equipmentType = equipment?.let { generateEquipmentTypeString(it) } ?: state.equipmentType,
                                selectedComponent = component ?: state.selectedComponent,
                                selectedInspectionRecord = inspectionRecord ?: state.selectedInspectionRecord,
                                filteredEquipments = filteredEquipments,
                                filteredInspectionRecords = filteredInspectionRecords,
                                availableComponents = availableComponents,
                                recordName = therm.name,
                                serviceOrder = therm.serviceOrder ?: "",
                                analysisDescription = therm.analysisDescription ?: "",
                                condition = therm.condition,
                                recommendations = therm.recommendations ?: "",
                                current = formatOneDecimal(therm.current),
                                voltage = formatOneDecimal(therm.voltage),
                                windSpeed = formatOneDecimal(therm.windSpeed),
                                deadlineExecution = therm.deadlineExecution?.atStartOfDay(ZoneId.systemDefault())?.toInstant()?.toEpochMilli(),
                                nextMonitoring = therm.nextMonitoring?.atStartOfDay(ZoneId.systemDefault())?.toInstant()?.toEpochMilli(),
                                isEditing = true,
                                thermogramId = therm.id,
                                thermogram = loadedThermogram ?: state.thermogram,
                                thermogramRois = loadedRois.ifEmpty { state.thermogramRois },
                                selectedRoi = loadedRois.find { it.id == loadedThermogram?.selectedRoiId } ?: loadedRois.firstOrNull(),
                                thermogramRef = loadedThermogramRef ?: state.thermogramRef,
                                thermogramRefRois = loadedRoisRef.ifEmpty { state.thermogramRefRois },
                                selectedRefRoi = loadedRoisRef.find { it.id == loadedThermogramRef?.selectedRoiId } ?: loadedRoisRef.firstOrNull(),
                                thermogramImageUri = loadedThermogram?.localImagePath?.takeIf { it.isNotBlank() }?.toUri() ?: state.thermogramImageUri,
                                realImageUri = loadedThermogram?.localImageRefPath?.takeIf { it.isNotBlank() }?.let { path ->
                                    when {
                                        path.startsWith("content://") -> Uri.parse(path)
                                        path.startsWith("file://") -> Uri.parse(path)
                                        else -> java.io.File(path).toUri()
                                    }
                                } ?: state.realImageUri,
                                thermogramRefImageUri = loadedThermogramRef?.localImagePath?.takeIf { it.isNotBlank() }?.toUri() ?: state.thermogramRefImageUri
                            )
                        }
                        return@launch
                    }
                }

                // New record
                val plant = plantId?.let { plantRepository.getPlantById(it) }
                val equipment = equipmentId?.let { equipmentRepository.getEquipmentById(it) }
                val inspectionRecord = inspectionRecordId?.let { inspectionRecordRepository.getInspectionRecordById(it) }
                val initialComponent = componentId?.let { equipmentComponentRepository.getEquipmentComponentById(it) }

                val filteredEquipments = plant?.let { equipmentRepository.getEquipmentsByPlantId(it.id).first() } ?: emptyList()
                val filteredInspectionRecords = equipment?.let { inspectionRecordRepository.getInspectionRecordsByEquipmentId(it.id) } ?: emptyList()

                val componentCode = equipment?.let { getEquipmentComponentCode(it.type) } ?: ""
                val allComponents = equipmentComponentRepository.getAllEquipmentComponents().first()
                val availableComponents = if (componentCode.isNotEmpty()) {
                    allComponents.filter { it.code == componentCode }
                } else emptyList()

                var generatedRecordName = ""
                if (plant != null) {
                    val anomalyRecords = recordRepository.getThermographicRecordsByPlantId(plant.id).first()
                    val n = anomalyRecords.size
                    val numberPart = String.format(Locale.US, "%03d", n + 1)
                    val codePart = plant.code ?: plant.name ?: plant.id.toString()
                    generatedRecordName = "CAT_${numberPart}_$codePart"
                }

                // SCRUM-31: Determine record type and parentRecordId for monitoring
                val recordType = initialType ?: ThermographicRecordType.ANOMALY_DETECTED
                val effectiveParentRecordId = parentRecordId

                _uiState.update { state ->
                    state.copy(
                        selectedPlant = plant ?: state.selectedPlant,
                        selectedEquipment = equipment ?: state.selectedEquipment,
                        equipmentType = equipment?.let { generateEquipmentTypeString(it) } ?: state.equipmentType,
                        selectedInspectionRecord = inspectionRecord ?: state.selectedInspectionRecord,
                        selectedComponent = initialComponent ?: state.selectedComponent,
                        filteredEquipments = if (filteredEquipments.isNotEmpty()) filteredEquipments else state.filteredEquipments,
                        filteredInspectionRecords = if (filteredInspectionRecords.isNotEmpty()) filteredInspectionRecords else state.filteredInspectionRecords,
                        availableComponents = if (availableComponents.isNotEmpty()) availableComponents else state.availableComponents,
                        recordName = if (state.recordName.isBlank() && generatedRecordName.isNotBlank()) generatedRecordName else state.recordName,
                        parentRecordId = effectiveParentRecordId,
                        initialPhase = phase,
                        initialType = recordType
                    )
                }

                if (plant != null) {
                    viewModelScope.launch {
                        equipmentRepository.getEquipmentsByPlantId(plant.id).collect { equipmentList ->
                            _uiState.update { it.copy(filteredEquipments = equipmentList) }
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w("ThermAnomVM", "handleInitialDataSelectedByIds failed: ${e.message}")
            }
        }
    }

    private fun handlePlantSelected(plant: PlantEntity) {
        _uiState.update { it.copy(
            selectedPlant = plant,
            selectedEquipment = null,
            filteredInspectionRecords = emptyList(),
            equipmentType = ""
        ) }
        viewModelScope.launch {
            viewModelScope.launch {
                equipmentRepository.getEquipmentsByPlantId(plant.id).collect { equipmentList ->
                    _uiState.update { it.copy(filteredEquipments = equipmentList) }
                }
            }
            val anomalyRecords = recordRepository.getThermographicRecordsByPlantId(plant.id).first()
            val condition = _uiState.value.condition
            val currentState = _uiState.value
            if (!currentState.isEditing && currentState.recordName.isBlank()) {
                val n = anomalyRecords.size
                val numberPart = String.format(Locale.US, "%03d", n + 1)
                val codePart = plant.code ?: plant.name ?: plant.id.toString()
                val generated = "CAT_${numberPart}_$codePart"
                _uiState.update { it.copy(recordName = generated) }
            } else {
                setThermalRecordName(plant, condition, anomalyRecords)
            }
        }
    }

    private fun handleEquipmentSelected(equipment: EquipmentEntity) {
        _uiState.update { it.copy(
            selectedEquipment = equipment,
            equipmentType = generateEquipmentTypeString(equipment),
            selectedComponent = null
        ) }
        viewModelScope.launch {
            val inspectionRecords = inspectionRecordRepository.getInspectionRecordsByEquipmentId(equipment.id)
            _uiState.update { it.copy(filteredInspectionRecords = inspectionRecords) }
            val componentCode = getEquipmentComponentCode(equipment.type)
            val allComponents = equipmentComponentRepository.getAllEquipmentComponents().first()
            val filteredComponents = if (componentCode.isNotEmpty()) {
                allComponents.filter { it.code == componentCode }
            } else {
                emptyList()
            }
            _uiState.update { it.copy(availableComponents = filteredComponents) }
            updateAnalysisAndRecommendations()
        }
    }

    private fun getEquipmentComponentCode(equipmentType: EquipmentType): String {
        return when (equipmentType) {
            EquipmentType.AUTOTRANSFORMER -> "TF"
            EquipmentType.POWER_TRANSFORMER -> "TF"
            EquipmentType.SHUNT_REACTOR -> "TF"
            EquipmentType.CURRENT_TRANSFORMER -> "TC"
            EquipmentType.POTENTIAL_TRANSFORMER -> "TP"
            EquipmentType.CIRCUIT_BREAKER -> "DJ"
            EquipmentType.DISCONNECT_SWITCH -> "SC"
            EquipmentType.SURGE_ARRESTER -> "PR"
            EquipmentType.CAPACITOR_BANK -> "CA"
            EquipmentType.BATTERY_BANK -> "BT"
            EquipmentType.ELECTRICAL_PANEL -> "PA"
            EquipmentType.PROTECTION_CONTROL_PANEL -> "PA"
            EquipmentType.METAL_CLAD_SWITCHGEAR -> "CB"
            EquipmentType.EMERGENCY_GENERATOR -> "GE"
            EquipmentType.BUSBAR -> "BR"
            EquipmentType.DISTRIBUTION_LINE -> "RD"
            else -> ""
        }
    }

    private fun generateEquipmentTypeString(equipment: EquipmentEntity): String {
        val code = equipment.code?.takeIf { it.isNotBlank() }
        return if (code != null) "$code (${equipment.name})" else equipment.name
    }

    private fun saveRecord() {
        val state = _uiState.value

        if (state.selectedPlant == null || state.selectedEquipment == null) {
            _uiState.update { it.copy(error = "Por favor, selecione Instalação e Equipamento") }
            return
        }

        if (state.isEditing && state.recordName.isBlank()) {
            _uiState.update { it.copy(error = "Por favor, preencha o nome do relatório para edição") }
            return
        }

        var finalRecordName = state.recordName

        viewModelScope.launch {
            try {
                val currentState = _uiState.value
                val plant = currentState.selectedPlant ?: state.selectedPlant

                if (!currentState.isEditing && finalRecordName.isBlank()) {
                    val existing = recordRepository.getThermographicRecordsByPlantId(plant.id).first()
                    val n = existing.size
                    val numberPart = String.format(Locale.US, "%03d", n + 1)
                    val codePart = plant.code ?: plant.name ?: plant.id.toString()
                    finalRecordName = "CAT_${numberPart}_$codePart"
                    _uiState.update { it.copy(recordName = finalRecordName) }
                }

                _uiState.update { it.copy(isLoading = true, error = null) }
                val conditionType = currentState.condition
                val createdById = resolveCurrentUserId()

                // 1. Persistir o termograma principal (Monitoramento)
                val thermId: UUID = currentState.thermogram?.let { t ->
                    val toInsert = t.copy(
                        createdById = createdById,
                        selectedRoiId = currentState.selectedRoi?.id,
                        maxTempRoi = currentState.selectedRoi?.maxTemp
                    )
                    if (thermogramRepository.getThermogramById(toInsert.id) != null) {
                        thermogramRepository.updateThermogram(toInsert)
                    } else {
                        thermogramRepository.insertThermogram(toInsert)
                    }
                    
                    // Salvar ROIs associadas al monitoramento
                    val roiEntities = currentState.thermogramRois.map { roi -> roi.copy(thermogramId = toInsert.id) }
                    roiRepository.insertROIs(roiEntities)
                    
                    toInsert.id
                } ?: UUID.randomUUID()

                // 2. Persistir o termograma de referência
                val thermRefId: UUID? = currentState.thermogramRef?.let { tRef ->
                    val toInsertRef = tRef.copy(
                        createdById = createdById,
                        selectedRoiId = currentState.selectedRefRoi?.id,
                        maxTempRoi = currentState.selectedRefRoi?.maxTemp
                    )
                    if (thermogramRepository.getThermogramById(toInsertRef.id) != null) {
                        thermogramRepository.updateThermogram(toInsertRef)
                    } else {
                        thermogramRepository.insertThermogram(toInsertRef)
                    }
                    
                    // Salvar ROIs associadas à referência (garantindo o vínculo com o thermogramRef)
                    val roiEntitiesRef = currentState.thermogramRefRois.map { roi -> roi.copy(thermogramId = toInsertRef.id) }
                    roiRepository.insertROIs(roiEntitiesRef)
                    
                    toInsertRef.id
                }

                val deltaT = calculateTemperatureDifference() ?: 0.0

                // SCRUM-31: Use initialType and parentRecordId for monitoring records
                val recordType = if (currentState.isEditing) {
                    // When editing, preserve the original type
                    currentState.thermogramId?.let { recordRepository.getThermographicRecordById(it) }?.type 
                        ?: ThermographicRecordType.ANOMALY_DETECTED
                } else {
                    currentState.initialType ?: ThermographicRecordType.ANOMALY_DETECTED
                }
                val parentRecordId = if (currentState.isEditing) {
                    // When editing, preserve the original parentRecordId
                    currentState.thermogramId?.let { recordRepository.getThermographicRecordById(it) }?.parentRecordId
                } else {
                    currentState.parentRecordId
                }

                val record = ThermographicRecordEntity(
                    id = if (currentState.isEditing) currentState.thermogramId ?: UUID.randomUUID() else UUID.randomUUID(),
                    name = finalRecordName,
                    type = recordType,
                    serviceOrder = state.serviceOrder.ifBlank { null },
                    createdAt = Instant.now(),
                    analysisDescription = state.analysisDescription.ifBlank { null },
                    condition = conditionType,
                    deltaT = deltaT,
                    periodicity = null,
                    deadlineExecution = state.deadlineExecution?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() },
                    nextMonitoring = state.nextMonitoring?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() },
                    recommendations = state.recommendations.ifBlank { null },
                    finished = false,
                    finishedAt = null,
                    plantId = requireNotNull(state.selectedPlant).id,
                    routeId = state.selectedInspectionRecord?.id,
                    equipmentId = requireNotNull(state.selectedEquipment).id,
                    componentId = state.selectedComponent?.id,
                    createdById = createdById,
                    finishedById = createdById,
                    thermogramId = thermId,
                    thermogramRefId = thermRefId,
                    current = state.current.replace(',', '.').toDoubleOrNull(),
                    voltage = state.voltage.replace(',', '.').toDoubleOrNull(),
                    windSpeed = state.windSpeed.replace(',', '.').toDoubleOrNull(),
                    syncStatus = RecordSyncStatus.NEW,
                    parentRecordId = parentRecordId
                )

                if (currentState.isEditing) {
                    val existingRecords = recordRepository.getThermographicRecordsByPlantId(plant.id).first()
                    val original = existingRecords.find { it.name == finalRecordName }
                    val recordToSave = if (original != null) record.copy(id = original.id, syncStatus = RecordSyncStatus.EDITED) else record
                    recordRepository.updateThermographicRecord(context, recordToSave)
                } else {
                    recordRepository.insertThermographicRecord(context, record)
                }

                _uiState.update { it.copy(isLoading = false, isSaved = true, error = null) }
            } catch (e: Exception) {
                _uiState.update { it.copy(isLoading = false, error = e.message ?: "Erro ao salvar registro") }
            }
        }
    }

    private fun resetForm() {
        _uiState.update {
            ThermalAnomalyUiState(
                availablePlants = it.availablePlants,
                filteredEquipments = emptyList()
            )
        }
    }

    fun setThermalRecordName(powerStation: PlantEntity?, condition: ConditionType, anomalyRecords: List<ThermographicRecordEntity>) {
        if (powerStation != null) {
            val lastName = powerStation.code?.split("-")?.lastOrNull() ?: ""
            if (condition == ConditionType.NORMAL) {
                val filteredRecords = anomalyRecords.filter {
                    it.plantId == powerStation.id &&
                    it.condition == ConditionType.NORMAL
                }
                val newName = if (filteredRecords.isNotEmpty()) {
                    "THERMAL_RECORD_${filteredRecords.size + 1}_$lastName"
                } else {
                    "THERMAL_RECORD_1_$lastName"
                }
                _uiState.update { it.copy(recordName = newName) }
            }
        }
    }

    private fun handleRoiSelected(roi: com.tech.thermography.android.data.local.entity.ROIEntity) {
        _uiState.update { state ->
            val updatedThermogram = state.thermogram?.copy(
                selectedRoiId = roi.id,
                maxTempRoi = roi.maxTemp
            )
            state.copy(
                selectedRoi = roi,
                thermogram = updatedThermogram
            )
        }
    }

    private fun handleRefRoiSelected(roi: com.tech.thermography.android.data.local.entity.ROIEntity) {
        _uiState.update { state ->
            val updatedThermogramRef = state.thermogramRef?.copy(
                selectedRoiId = roi.id,
                maxTempRoi = roi.maxTemp
            )
            state.copy(
                selectedRefRoi = roi,
                thermogramRef = updatedThermogramRef
            )
        }
    }

    private fun updateThermogramPhase(phase: com.tech.thermography.android.data.local.entity.enumeration.PhaseType?, isReference: Boolean) {
        val state = _uiState.value
        val thermogram = if (isReference) state.thermogramRef else state.thermogram
        val updated = thermogram?.copy(phase = phase)
        _uiState.update {
            if (isReference) it.copy(thermogramRef = updated, isDirty = true)
            else it.copy(thermogram = updated, isDirty = true)
        }
        if (updated != null) viewModelScope.launch {
            runCatching { thermogramRepository.updateThermogram(updated) }
                .onFailure { Log.w("ThermAnomVM", "Failed to update thermogram phase: ${it.message}") }
        }
    }

    // Converte URI para path absoluto (/storage/...) ou mantém string para content://
    private fun Uri.toLocalPath(): String = when (scheme) {
        "file" -> path ?: toString()
        else   -> toString()
    }

    private fun handleImageSelected(uri: Uri) {
        _uiState.update { it.copy(thermogramImageUri = uri) }

        viewModelScope.launch {
            try {
                val result = flirReader.readMetadata(uri, context)
                result.onSuccess { metadata ->
                    val currentUserId = resolveCurrentUserId()
                    val equipmentId = _uiState.value.selectedEquipment?.id ?: UUID.randomUUID()
                    
                    val realImageRef = _uiState.value.realImageUri?.toLocalPath() ?: ""
                    val localPath = uri.toLocalPath()

                    // 1. Criar Thermogram de Monitoramento
                    val thermogramId = UUID.randomUUID()
                    val thermogramMonitoring = metadata.toEntity(
                        id = thermogramId,
                        equipmentId = equipmentId,
                        createdById = currentUserId,
                        localImagePath = localPath,
                        localImageRefPath = realImageRef
                    )

                    // 2. Criar Thermogram de Referência (Cópia do metadado)
                    val thermogramRefId = UUID.randomUUID()
                    val thermogramReference = metadata.toEntity(
                        id = thermogramRefId,
                        equipmentId = equipmentId,
                        createdById = currentUserId,
                        localImagePath = localPath,
                        localImageRefPath = realImageRef
                    )

                    // 3. Criar ROIs para Monitoramento (cada ROI tem um novo ID e aponta para thermogramId)
                    val roisMonitoring = metadata.rois.map { 
                        it.toEntity(thermogramId).copy(id = UUID.randomUUID()) 
                    }
                    
                    // 4. Criar ROIs para Referência (cada ROI tem um novo ID e aponta para thermogramRefId)
                    val roisReference = metadata.rois.map { 
                        it.toEntity(thermogramRefId).copy(id = UUID.randomUUID()) 
                    }

                    // SP1 (Sp1) é o primeiro ROI para monitoramento
                    // SP2 (Sp2) é o segundo ROI para referência (só se houver 2+ ROIs)
                    val selectedRoi = roisMonitoring.firstOrNull()
                    val hasMultipleRois = roisMonitoring.size > 1
                    val selectedRefRoi = if (hasMultipleRois) roisReference.getOrNull(1) else null

                    _uiState.update {
                        it.copy(
                            thermogram = thermogramMonitoring.copy(
                                selectedRoiId = selectedRoi?.id,
                                maxTempRoi = selectedRoi?.maxTemp,
                                phase = it.initialPhase ?: thermogramMonitoring.phase
                            ),
                            thermogramRois = roisMonitoring,
                            selectedRoi = selectedRoi,

                            // Só preenche referência automaticamente se tiver mais de 1 ROI
                            thermogramRef = if (hasMultipleRois) thermogramReference.copy(
                                selectedRoiId = selectedRefRoi?.id,
                                maxTempRoi = selectedRefRoi?.maxTemp
                            ) else it.thermogramRef,
                            thermogramRefRois = if (hasMultipleRois) roisReference else it.thermogramRefRois,
                            selectedRefRoi = if (hasMultipleRois) selectedRefRoi else it.selectedRefRoi
                        )
                    }
                    _uiState.update { it.copy(thermogramError = null) }
                }
                result.onFailure { error ->
                    _uiState.update {
                        it.copy(thermogramError = "Aviso: Não foi possível ler metadados da imagem: ${error.message}")
                    }
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(thermogramError = "Erro ao processar imagem: ${e.message}") }
            }
        }
    }

    private fun handleRefImageSelected(uri: Uri) {
        _uiState.update { it.copy(thermogramRefImageUri = uri) }
        viewModelScope.launch {
            try {
                val result = flirReader.readMetadata(uri, context)
                result.onSuccess { metadata ->
                    val currentUserId = resolveCurrentUserId()
                    val equipmentId = _uiState.value.selectedEquipment?.id ?: UUID.randomUUID()
                    val realImageRef = _uiState.value.realImageUri?.toLocalPath() ?: ""
                    val localPath = uri.toLocalPath()

                    val thermogramRefId = _uiState.value.thermogramRef?.id ?: UUID.randomUUID()
                    val thermogramReference = metadata.toEntity(
                        id = thermogramRefId,
                        equipmentId = equipmentId,
                        createdById = currentUserId,
                        localImagePath = localPath,
                        localImageRefPath = realImageRef
                    )

                    val roisReference = metadata.rois.map { 
                        it.toEntity(thermogramRefId).copy(id = UUID.randomUUID()) 
                    }

                    val selectedRefRoi = roisReference.firstOrNull()

                    _uiState.update {
                        it.copy(
                            thermogramRef = thermogramReference.copy(
                                selectedRoiId = selectedRefRoi?.id,
                                maxTempRoi = selectedRefRoi?.maxTemp
                            ),
                            thermogramRefRois = roisReference,
                            selectedRefRoi = selectedRefRoi,
                            thermogramRefError = null
                        )
                    }
                }
                result.onFailure { error ->
                    _uiState.update {
                        it.copy(thermogramRefError = "Aviso: Não foi possível ler metadados da imagem: ${error.message}")
                    }
                }
            } catch (e: Exception) {
                _uiState.update { it.copy(thermogramRefError = "Erro ao processar imagem: ${e.message}") }
            }
        }
    }

    private fun handleRealImageSelected(uri: Uri) {
        // Copia a imagem selecionada para a pasta app-specific Pictures/thermalEnergy e atualiza o estado
        viewModelScope.launch {
            try {
                val destDir = java.io.File(context.getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES), "thermalEnergy")
                if (!destDir.exists()) destDir.mkdirs()
                val destFile = java.io.File(destDir, "thermogram_${UUID.randomUUID()}.jpg")

                context.contentResolver.openInputStream(uri)?.use { input ->
                    destFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }

                // Atualiza o MediaStore para garantir que o arquivo seja visível via galeria (opcional)
                try {
                    android.media.MediaScannerConnection.scanFile(context, arrayOf(destFile.absolutePath), null, null)
                } catch (_: Exception) {}

                val destUri = destFile.toUri()
                Log.d("ThermAnomVM", "Real image saved to: ${destFile.absolutePath}")

                _uiState.update { state ->
                    val path = destFile.absolutePath
                    state.copy(
                        realImageUri = destUri,
                        thermogram = state.thermogram?.copy(localImageRefPath = path),
                        thermogramRef = state.thermogramRef?.copy(localImageRefPath = path)
                    )
                }
            } catch (e: Exception) {
                // Em caso de erro, faz fallback para gravar a Uri original (não deve acontecer normalmente)
                Log.w("ThermAnomVM", "Failed to copy real image to app folder: ${e.message}")
                _uiState.update { state ->
                    val path = uri.toString()
                    state.copy(
                        realImageUri = uri,
                        thermogram = state.thermogram?.copy(localImageRefPath = path),
                        thermogramRef = state.thermogramRef?.copy(localImageRefPath = path)
                    )
                }
            }
        }
    }

    private fun updateAnalysisAndRecommendations() {
        val equipment = _uiState.value.selectedEquipment
        val component = _uiState.value.selectedComponent
        val condition = _uiState.value.condition

        if (equipment == null || component == null) {
            _uiState.update { it.copy(recommendations = "", analysisDescription = "") }
            return
        }

        viewModelScope.launch {
            val allDeadlines = riskRepo.getAllRiskPeriodicityDeadlines().first()
            val match = allDeadlines.find { it.name == condition.name }
            if (match != null) {
                val equipmentCode = equipment.code?.takeIf { it.isNotBlank() }
                val equipmentName = equipment.name
                val componentName = component.name
                val equipmentLabel = if (equipmentCode != null) "$equipmentCode ($equipmentName)" else equipmentName
                val analysisDescription = (match.description ?: "")
                    .replace("@COMPONENT", "\"$componentName\"")
                    .replace("@EQUIPMENT", "\"$equipmentLabel\"")
                _uiState.update {
                    it.copy(
                        recommendations = match.recommendations ?: "",
                        analysisDescription = analysisDescription
                    )
                }
            }
        }
    }

    fun calculateTemperatureDifference(): Double? {
        val objectTemp = _uiState.value.selectedRoi?.maxTemp
        val referenceTemp = _uiState.value.selectedRefRoi?.maxTemp ?: _uiState.value.thermogram?.reflectedTemp

        if (objectTemp == null || referenceTemp == null) return null
        return objectTemp - referenceTemp
    }

    private fun getRisk(value: Double, condition: String?): Boolean {
        if (condition.isNullOrBlank()) return false
        val lower = condition.lowercase().trim()
        if (lower == "não aplicável" || lower == "na") return false

        val parts = condition.split(" ")
        for (part in parts) {
            val regex = Regex("(<=|>=|<|>|=|≤|≥)(\\d+(\\.\\d+)?)")
            val match = regex.find(part) ?: continue
            val operator = match.groupValues[1]
            val limit = match.groupValues[2].toDoubleOrNull() ?: continue

            when (operator) {
                "<", "<=" , "≤" -> if (!(value < limit || operator == "<=" && value <= limit || operator == "≤" && value <= limit)) return false
                ">", ">=" , "≥" -> if (!(value > limit || operator == ">=" && value >= limit || operator == "≥" && value >= limit)) return false
                "=" -> if (value != limit) return false
            }
        }
        return true
    }

    private fun classifyRisk(value: Double?, limits: com.tech.thermography.android.data.local.entity.EquipmentComponentTemperatureLimitsEntity?): ConditionType {
        if (value == null || limits == null) return ConditionType.NORMAL
        return when {
            getRisk(value, limits.imminentHighRisk) -> ConditionType.IMMINENT_HIGH_RISK
            getRisk(value, limits.highRisk) -> ConditionType.HIGH_RISK
            getRisk(value, limits.mediumRisk) -> ConditionType.MEDIUM_RISK
            getRisk(value, limits.lowRisk) -> ConditionType.LOW_RISK
            getRisk(value, limits.normal) -> ConditionType.NORMAL
            else -> ConditionType.NORMAL
        }
    }

    private fun handleComponentSelected(component: com.tech.thermography.android.data.local.entity.EquipmentComponentEntity) {
        viewModelScope.launch {
            _uiState.update { it.copy(selectedComponent = component) }
            // Recalcula condição com base nos novos limites e deltaT
            val deltaT = calculateTemperatureDifference()
            val limits = limitsRepository.getEquipmentComponentTemperatureLimitsByComponentId(component.id)
            val newCondition = classifyRisk(deltaT, limits)
            _uiState.update { it.copy(condition = newCondition) }
            applyRiskPeriodicity(newCondition)
            // Atualiza recomendações e description depois que a condição foi determinada
            updateAnalysisAndRecommendations()
        }
    }

    private suspend fun getPeriodicityForCondition(condition: ConditionType): RiskPeriodicityDeadlineEntity? {
        val all = riskRepo.getAllRiskPeriodicityDeadlines().first()
        fun normalize(s: String?): String = s?.lowercase()?.replace("[^a-z0-9]".toRegex(), "") ?: ""
        val target = normalize(condition.name)
        return all.find { normalize(it.name) == target }
    }

    private suspend fun applyRiskPeriodicity(condition: ConditionType) {
        try {
            val match = getPeriodicityForCondition(condition)
            if (match != null) {
                val rec = match.recommendations ?: ""
                val deadlineMillis: Long? = if (match.deadline == null || match.deadline < 0 || match.deadlineUnit == null) {
                    null
                } else {
                    val nowZ = ZonedDateTime.now(ZoneId.systemDefault())
                    val amount = match.deadline.toLong()
                    val unit = when (match.deadlineUnit) {
                        DatetimeUnit.HOUR -> ChronoUnit.HOURS
                        DatetimeUnit.DAY -> ChronoUnit.DAYS
                        DatetimeUnit.WEEK -> ChronoUnit.WEEKS
                        DatetimeUnit.MONTH -> ChronoUnit.MONTHS
                        DatetimeUnit.YEAR -> ChronoUnit.YEARS
                    }
                    nowZ.plus(amount, unit).toInstant().toEpochMilli()
                }
                val nextMonitoringMillis: Long? = if (match.periodicity == null || match.periodicity < 0 || match.periodicityUnit == null) {
                    null
                } else {
                    val nowZ = ZonedDateTime.now(ZoneId.systemDefault())
                    val amount = match.periodicity.toLong()
                    val unit = when (match.periodicityUnit) {
                        DatetimeUnit.HOUR -> ChronoUnit.HOURS
                        DatetimeUnit.DAY -> ChronoUnit.DAYS
                        DatetimeUnit.WEEK -> ChronoUnit.WEEKS
                        DatetimeUnit.MONTH -> ChronoUnit.MONTHS
                        DatetimeUnit.YEAR -> ChronoUnit.YEARS
                    }
                    nowZ.plus(amount, unit).toInstant().toEpochMilli()
                }
                _uiState.update { it.copy(recommendations = rec, deadlineExecution = deadlineMillis, nextMonitoring = nextMonitoringMillis) }
            } else {
                _uiState.update { it.copy(recommendations = "", deadlineExecution = null) }
            }
        } catch (e: Exception) {
            _uiState.update { it.copy(error = "Erro ao carregar periodicidade: ${e.message}") }
        }
    }

    private suspend fun resolveCurrentUserId(): UUID {
        try {
            val token = sessionStore.token.first()
            if (!token.isNullOrBlank()) {
                val parts = token.split('.')
                if (parts.size >= 2) {
                    val payload = parts[1]
                    val decodedBytes = Base64.decode(payload, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
                    val payloadJson = String(decodedBytes)
                    val jo = JSONObject(payloadJson)
                    val candidates = listOf("sub", "user_id", "userId", "id")
                    for (k in candidates) {
                        if (jo.has(k)) {
                            val v = jo.optString(k).takeIf { it.isNotBlank() }
                            if (!v.isNullOrBlank()) {
                                try { return UUID.fromString(v) } catch (_: Exception) {}
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.w("ThermAnomVM", "Failed to parse token for user id: ${e.message}")
        }

        val users = userInfoRepository.getAllUserInfos().first()
        val first = users.firstOrNull()
        if (first != null) return first.id

        val defaultUser = com.tech.thermography.android.data.local.entity.UserInfoEntity(
            id = UUID.randomUUID(),
            position = "Local User",
            phoneNumber = null,
            companyId = null
        )
        userInfoRepository.insertUserInfo(defaultUser)
        return defaultUser.id
    }

    private fun sanitizeOneDecimal(value: String): String? {
        if (value.isEmpty()) return ""
        val regex = Regex("^\\d*([.,]\\d{0,1})?$")
        return if (regex.matches(value)) value else null
    }

    private fun formatOneDecimal(value: Double?): String {
        if (value == null) return ""
        return if (value % 1.0 == 0.0) value.toLong().toString() else String.format(Locale.US, "%.1f", value)
    }
}

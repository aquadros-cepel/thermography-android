package com.tech.thermography.android.ui.thermal_anomaly

import android.net.Uri
import com.tech.thermography.android.data.local.entity.EquipmentComponentEntity
import com.tech.thermography.android.data.local.entity.EquipmentEntity
import com.tech.thermography.android.data.local.entity.InspectionRecordEntity
import com.tech.thermography.android.data.local.entity.PlantEntity
import com.tech.thermography.android.data.local.entity.ROIEntity
import com.tech.thermography.android.data.local.entity.ThermogramEntity
import com.tech.thermography.android.data.local.entity.enumeration.ConditionType
import com.tech.thermography.android.data.local.entity.enumeration.ThermographicRecordType
import java.util.UUID

data class ThermalAnomalyUiState(
    // Dropdown data
    val availablePlants: List<PlantEntity> = emptyList(),
    val filteredEquipments: List<EquipmentEntity> = emptyList(),
    val filteredInspectionRecords: List<InspectionRecordEntity> = emptyList(),
    val availableComponents: List<EquipmentComponentEntity> = emptyList(),

    // Selected values
    val selectedPlant: PlantEntity? = null,
    val selectedEquipment: EquipmentEntity? = null,
    val selectedInspectionRecord: InspectionRecordEntity? = null,
    val selectedComponent: EquipmentComponentEntity? = null,

    // Form fields
    val equipmentType: String = "",
    val recordName: String = "",
    val serviceOrder: String = "",
    val analysisDescription: String = "",
    val condition: ConditionType = ConditionType.NORMAL,
    val deadlineExecution: Long? = null,
    val nextMonitoring: Long? = null,
    val recommendations: String = "",
    val current: String = "",
    val voltage: String = "",
    val windSpeed: String = "",
    // Thermogram data
    val thermogramId: UUID? = null,
    val thermogram: ThermogramEntity? = null,
    val thermogramRois: List<ROIEntity> = emptyList(),
    val selectedRoi: ROIEntity? = null,
    val thermogramImageUri: Uri? = null,
    val realImageUri: Uri? = null,

    // Reference Thermogram data
    val thermogramRef: ThermogramEntity? = null,
    val thermogramRefRois: List<ROIEntity> = emptyList(),
    val selectedRefRoi: ROIEntity? = null,
    val thermogramRefImageUri: Uri? = null,

    // SCRUM-31: Monitoring fields
    val parentRecordId: UUID? = null,
    val initialType: ThermographicRecordType? = null,
    val initialPhase: com.tech.thermography.android.data.local.entity.enumeration.PhaseType? = null,

    // UI state
    val isLoading: Boolean = false,
    val error: String? = null,
    val thermogramError: String? = null,
    val thermogramRefError: String? = null,
    val isSaved: Boolean = false,
    val isEditing: Boolean = false,
    val isDirty: Boolean = false
)

package com.tech.thermography.android.ui.thermal_anomaly

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavHostController
import com.tech.thermography.android.data.local.entity.enumeration.ConditionType
import com.tech.thermography.android.data.local.entity.enumeration.PhaseType
import com.tech.thermography.android.data.local.entity.enumeration.ThermographicRecordType
import com.tech.thermography.android.ui.components.AppOutlinedField
import com.tech.thermography.android.ui.components.AppDatePickerField
import com.tech.thermography.android.ui.components.AppExposedDropdownMenu
import com.tech.thermography.android.ui.thermal_anomaly.components.EmbeddedThermogramSection
import com.tech.thermography.android.ui.thermogram.ThermogramMode
import java.util.UUID


@Composable
fun RegistrationFields(
    uiState: ThermalAnomalyUiState,
    viewModel: ThermalAnomalyViewModel
) {
    AppExposedDropdownMenu(
        label = "INSTALAÇÃO",
        options = uiState.availablePlants,
        selectedOption = uiState.selectedPlant,
        onOptionSelected = { viewModel.onEvent(ThermalAnomalyEvent.PlantSelected(it)) },
        optionLabelProvider = { it.name ?: "" },
        enabled = false
    )

    AppExposedDropdownMenu(
        label = "LOCALIZAÇÃO DO EQUIPAMENTO",
        options = uiState.filteredEquipments,
        selectedOption = uiState.selectedEquipment,
        onOptionSelected = { viewModel.onEvent(ThermalAnomalyEvent.EquipmentSelected(it)) },
        optionLabelProvider = { it.code ?: "" },
        enabled = false
    )

    AppOutlinedField(
        value = uiState.equipmentType,
        onValueChange = {},
        label = "EQUIPAMENTO",
        enabled = false
    )

    AppExposedDropdownMenu(
        label = "ROTEIRO DE INSPEÇÃO",
        options = uiState.filteredInspectionRecords,
        selectedOption = uiState.selectedInspectionRecord,
        onOptionSelected = { viewModel.onEvent(ThermalAnomalyEvent.InspectionRecordSelected(it)) },
        optionLabelProvider = { it.name },
        enabled = false
    )

    AppOutlinedField(
        value = uiState.recordName,
        onValueChange = { viewModel.onEvent(ThermalAnomalyEvent.UpdateRecordName(it)) },
        label = "NO RELATÓRIO",
        enabled = false
    )

    AppOutlinedField(
        value = uiState.serviceOrder,
        onValueChange = { viewModel.onEvent(ThermalAnomalyEvent.UpdateServiceOrder(it)) },
        label = "ORDEM DE SERVIÇO"
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThermalAnomalyForm(
    plantId: UUID? = null,
    equipmentId: UUID? = null,
    inspectionRecordId: UUID? = null,
    thermographicId: UUID? = null,
    navController: NavHostController? = null,
    parentRecordId: UUID? = null,
    initialType: ThermographicRecordType? = null,
    componentId: UUID? = null,
    phase: PhaseType? = null,
    viewModel: ThermalAnomalyViewModel = hiltViewModel()
) {
    val isTablet = LocalConfiguration.current.smallestScreenWidthDp >= 600
    val uiState by viewModel.uiState.collectAsState()
    val flirConnectedCameraName by viewModel.flirConnectedCameraName.collectAsState()
    var showCancelDialog by remember { mutableStateOf(false) }

    // Initialize form with initial IDs atomically to prevent race conditions
    LaunchedEffect(plantId, equipmentId, inspectionRecordId, thermographicId, parentRecordId, initialType, componentId, phase) {
        viewModel.onEvent(
            ThermalAnomalyEvent.InitialDataSelectedByIds(
                plantId = plantId,
                equipmentId = equipmentId,
                inspectionRecordId = inspectionRecordId,
                thermographicId = thermographicId,
                parentRecordId = parentRecordId,
                initialType = initialType,
                componentId = componentId,
                phase = phase
            )
        )
    }

    // When saved, navigate to InspectionRecordDetail and request it to expand to the equipment
    LaunchedEffect(uiState.isSaved) {
        if (uiState.isSaved && navController != null) {
            val cameFromHome = navController.previousBackStackEntry?.destination?.route ==
                com.tech.thermography.android.navigation.NavRoutes.HOME
            if (cameFromHome) {
                try { navController.popBackStack() } catch (_: Exception) {}
                return@LaunchedEffect
            }
            val recordId = uiState.selectedInspectionRecord?.id?.toString()
            val equipmentId = uiState.selectedEquipment?.id?.toString()
            if (recordId != null && equipmentId != null) {
                val r = java.net.URLEncoder.encode(recordId, "UTF-8")
                val e = java.net.URLEncoder.encode(equipmentId, "UTF-8")
                val route = "${com.tech.thermography.android.navigation.NavRoutes.INSPECTION_RECORD_DETAIL}/$r?expandEquipmentId=$e"
                try {
                    navController.navigate(route) {
                        popUpTo(com.tech.thermography.android.navigation.NavRoutes.THERMOGRAMS) { inclusive = true }
                    }
                } catch (ex: Exception) {
                    try { navController.popBackStack() } catch (_: Exception) {}
                }
            } else {
                try { navController.popBackStack() } catch (_: Exception) {}
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        CenterAlignedTopAppBar(
            title = {
                // SCRUM-31: Show appropriate label based on type
                val typeLabel = when (uiState.initialType) {
                    ThermographicRecordType.ANOMALY_MONITORING -> "Termograma de Monitoramento"
                    ThermographicRecordType.ANOMALY_DETECTED -> "Termograma da Anomalia"
                    else -> if (uiState.isEditing) "Editar Registro Termográfico" else "Novo Registro Termográfico"
                }
                Text(typeLabel)
            },
            navigationIcon = {
                IconButton(onClick = {
                    if (uiState.isDirty) showCancelDialog = true
                    else try { navController?.popBackStack() } catch (_: Exception) {}
                }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                }
            }
        )
        // ── Sticky FLIR badge — fica visível mesmo ao rolar ──────────────────
        if (flirConnectedCameraName != null) {
            val infiniteTransition = rememberInfiniteTransition(label = "flirDot")
            val dotAlpha by infiniteTransition.animateFloat(
                initialValue = 1f,
                targetValue = 0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1000),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "dotAlpha"
            )
            HorizontalDivider(thickness = 0.5.dp, color = Color(0xFF00BCD4).copy(alpha = 0.4f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF00BCD4).copy(alpha = 0.10f))
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.FiberManualRecord,
                    contentDescription = null,
                    tint = Color(0xFF00BCD4),
                    modifier = Modifier
                        .size(10.dp)
                        .graphicsLayer {
                            alpha = dotAlpha
                        }
                )
                Text(
                    text = "Conectado à câmera $flirConnectedCameraName",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF00BCD4),
                    fontWeight = FontWeight.SemiBold
                )
            }
            HorizontalDivider(thickness = 0.5.dp, color = Color(0xFF00BCD4).copy(alpha = 0.4f))
        }
        // ─────────────────────────────────────────────────────────────────────
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
        // --- ROW SUPERIOR (Registration Data) ---
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RegistrationFields(uiState, viewModel)
        }

        // --- ROW DO MEIO (THERMOGRAM SCREEN) ---
//        if (uiState.selectedEquipment != null) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(vertical = 0.dp)) {
                    EmbeddedThermogramSection(
                        thermogramId = uiState.thermogramId,
                        thermogram = uiState.thermogram,
                        rois = uiState.thermogramRois,
                        refRois = uiState.thermogramRefRois,
                        selectedRoi = uiState.selectedRoi,
                        selectedRefRoi = uiState.selectedRefRoi,
                        thermogramImageUri = uiState.thermogramImageUri,
                        realImageUri = uiState.realImageUri,
                        thermogramRef = uiState.thermogramRef,
                        thermogramRefImageUri = uiState.thermogramRefImageUri,
                        onRefImageSelected = { uri ->
                            viewModel.onEvent(ThermalAnomalyEvent.UpdateRefThermogramImage(uri))
                        },
                        onRealImageSelected = { uri ->
                            viewModel.onEvent(ThermalAnomalyEvent.UpdateRealImage(uri))
                        },
                        mode = ThermogramMode.EDIT,
                        onRoiSelected = { roi ->
                            viewModel.onEvent(ThermalAnomalyEvent.SelectRoi(roi))
                        },
                        onRefRoiSelected = { roi ->
                            viewModel.onEvent(ThermalAnomalyEvent.SelectRefRoi(roi))
                        },
                        onImageSelected = { uri ->
                            viewModel.onEvent(ThermalAnomalyEvent.UpdateThermogramImage(uri))
                        },
                        temperatureDifference = viewModel.calculateTemperatureDifference(),
                        thermogramError = uiState.thermogramError,
                        thermogramRefError = uiState.thermogramRefError,
                        onThermogramPhaseSelected = { viewModel.onEvent(ThermalAnomalyEvent.UpdateThermogramPhase(it)) },
                        onThermogramRefPhaseSelected = { viewModel.onEvent(ThermalAnomalyEvent.UpdateThermogramRefPhase(it)) }
                    )
                }
            }
//        }

        // --- ROW INFERIOR (Analysis Data) ---
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppExposedDropdownMenu(
                    label = "COMPONENTE",
                    options = uiState.availableComponents,
                    selectedOption = uiState.selectedComponent,
                    onOptionSelected = { viewModel.onEvent(ThermalAnomalyEvent.ComponentSelected(it)) },
                    optionLabelProvider = { it.name },
                    enabled = uiState.initialType != ThermographicRecordType.ANOMALY_MONITORING,
                    modifier = Modifier.weight(1f)
                )

            }

            // CONDITION row alone
            val conditionOptions = listOf(
                ConditionType.NORMAL,
                ConditionType.LOW_RISK,
                ConditionType.MEDIUM_RISK,
                ConditionType.HIGH_RISK,
                ConditionType.IMMINENT_HIGH_RISK
            )
            val conditionLabels = mapOf(
                ConditionType.NORMAL to "Normal",
                ConditionType.LOW_RISK to "Baixo Risco",
                ConditionType.MEDIUM_RISK to "Médio Risco",
                ConditionType.HIGH_RISK to "Alto Risco",
                ConditionType.IMMINENT_HIGH_RISK to "Alto Risco Iminente"
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppExposedDropdownMenu(
                    label = "CONDIÇÃO",
                    options = conditionOptions,
                    selectedOption = uiState.condition,
                    onOptionSelected = { viewModel.onEvent(ThermalAnomalyEvent.UpdateCondition(it)) },
                    optionLabelProvider = { conditionLabels[it] ?: it.name },
                    modifier = Modifier.fillMaxWidth(),
                    isCritical = (uiState.condition == ConditionType.IMMINENT_HIGH_RISK)
                )
            }

            // Dates row: EXECUÇÃO and PRÓXIMO MONITORAMENTO
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {

                AppDatePickerField(
                    label = "MONITORAMENTO",
                    selectedDate = uiState.nextMonitoring,
                    onDateSelected = { viewModel.onEvent(ThermalAnomalyEvent.UpdateNextMonitoring(it)) },
                    modifier = Modifier.weight(1f)
                )

                AppDatePickerField(
                    label = "EXECUÇÃO",
                    selectedDate = uiState.deadlineExecution,
                    onDateSelected = { viewModel.onEvent(ThermalAnomalyEvent.UpdateDeadline(it)) },
                    modifier = Modifier.weight(1f)
                )

            }

            if (isTablet) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppOutlinedField(
                        value = uiState.current,
                        onValueChange = { viewModel.onEvent(ThermalAnomalyEvent.UpdateCurrent(it)) },
                        label = "CORRENTE (A)",
                        modifier = Modifier.weight(1f)
                    )
                    AppOutlinedField(
                        value = uiState.voltage,
                        onValueChange = { viewModel.onEvent(ThermalAnomalyEvent.UpdateVoltage(it)) },
                        label = "TENSÃO (V)",
                        modifier = Modifier.weight(1f)
                    )
                    AppOutlinedField(
                        value = uiState.windSpeed,
                        onValueChange = { viewModel.onEvent(ThermalAnomalyEvent.UpdateWindSpeed(it)) },
                        label = "VENTO (m/s)",
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppOutlinedField(
                        value = uiState.current,
                        onValueChange = { viewModel.onEvent(ThermalAnomalyEvent.UpdateCurrent(it)) },
                        label = "CORRENTE (A)",
                        modifier = Modifier.weight(1f)
                    )
                    AppOutlinedField(
                        value = uiState.voltage,
                        onValueChange = { viewModel.onEvent(ThermalAnomalyEvent.UpdateVoltage(it)) },
                        label = "TENSÃO (V)",
                        modifier = Modifier.weight(1f)
                    )
                }
                AppOutlinedField(
                    value = uiState.windSpeed,
                    onValueChange = { viewModel.onEvent(ThermalAnomalyEvent.UpdateWindSpeed(it)) },
                    label = "VELOCIDADE DO VENTO (m/s)",
                    modifier = Modifier.fillMaxWidth()
                )
            }

            AppOutlinedField(
                value = uiState.analysisDescription,
                onValueChange = { viewModel.onEvent(ThermalAnomalyEvent.UpdateAnalysis(it)) },
                label = "DESCRIÇÃO DA ANÁLISE",
                maxLines = 5,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
            )

            AppOutlinedField(
                value = uiState.recommendations,
                onValueChange = { viewModel.onEvent(ThermalAnomalyEvent.UpdateRecommendations(it)) },
                label = "RECOMENDAÇÕES",
                maxLines = 5,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
            )
        }

        // Error message (erros gerais, não relacionados a imagens)
        if (uiState.error != null) {
            Text(
                text = uiState.error!!,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }

        // Success message
        if (uiState.isSaved) {
            Text(
                text = "Registro salvo com sucesso!",
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }

        // Botões
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, androidx.compose.ui.Alignment.End)
        ) {
            TextButton(onClick = {
                if (uiState.isDirty) showCancelDialog = true
                else try { navController?.popBackStack() } catch (_: Exception) {}
            }) {
                Text("Cancelar")
            }
            Button(
                onClick = { viewModel.onEvent(ThermalAnomalyEvent.Save) },
                enabled = !uiState.isLoading
            ) {
                Text("Salvar")
            }
        }
        } // inner scrollable Column
    } // outer Column

    if (showCancelDialog) {
        AlertDialog(
            onDismissRequest = { showCancelDialog = false },
            title = { Text("Confirmação") },
            text = {
                Text(
                    "Deseja realmente Cancelar? As alterações feitas não serão salvas.",
                    style = MaterialTheme.typography.bodyLarge
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showCancelDialog = false
                    viewModel.onEvent(ThermalAnomalyEvent.Cancel)
                    try { navController?.popBackStack() } catch (_: Exception) {}
                }) {
                    Text("Sim", color = MaterialTheme.colorScheme.error, fontSize = 18.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCancelDialog = false }) {
                    Text("Não", fontSize = 18.sp)
                }
            }
        )
    }
}

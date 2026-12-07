package com.tech.thermography.android.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SyncProblem
import androidx.compose.material3.*
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.tech.thermography.android.data.local.entity.ThermographicRecordEntity
import com.tech.thermography.android.data.local.entity.enumeration.ConditionType
import com.tech.thermography.android.data.local.entity.enumeration.RecordSyncStatus
import com.tech.thermography.android.data.local.entity.enumeration.ThermographicRecordType
import com.tech.thermography.android.navigation.DeviceUtils
import com.tech.thermography.android.navigation.NavBarItems
import com.tech.thermography.android.navigation.NavRoutes
import java.io.File
import java.net.URLEncoder
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3WindowSizeClassApi::class)
@Composable
fun HomeScreen(
    navController: NavController? = null,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val navBarItems = NavBarItems.items
    var showLogoutDialog by remember { mutableStateOf(false) }
    val recentRecords by viewModel.recentRecords.collectAsState()
    val context = LocalContext.current
    val isTablet = com.tech.thermography.android.navigation.DeviceUtils.isTablet(context)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CenterAlignedTopAppBar(
            title = { Text("Thermal Energy") }
        )
        Spacer(modifier = Modifier.height(8.dp))
        Column(
            modifier = Modifier
                .widthIn(max = if (isTablet) 600.dp else 2000.dp)
                .fillMaxWidth()
                .then(
                    if (isTablet) Modifier.wrapContentHeight() 
                    else Modifier.height(180.dp)
                )
                .padding(horizontal = 8.dp, vertical = if (isTablet) 16.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(if (isTablet) 16.dp else 0.dp)
        ) {
            // Renderiza os botões em 2 linhas x 2 colunas
            for (row in 0 until 2) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    for (col in 0 until 2) {
                        val index = row * 2 + col
                        if (index < navBarItems.size) {
                            val (route, label, icon) = navBarItems[index]
                            Button(
                                onClick = {
                                    if (label == "Logout") {
                                        showLogoutDialog = true
                                    } else if (label == "Câmera") {
                                        // Roteamento inteligente: ACE (USB) → ThermogramsCameraScreen
                                        //                         Rede WiFi → FlirDiscoveryScreen
                                        val destination = if (viewModel.isAceCameraConnected()) {
                                            NavRoutes.THERMOGRAMS
                                        } else {
                                            NavRoutes.FLIR_DISCOVERY
                                        }
                                        navController?.navigate(destination)
                                    } else {
                                        navController?.navigate(route)
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(2f)
                                    .padding(if (isTablet) 12.dp else 8.dp)
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        icon, 
                                        contentDescription = label, 
                                        tint = Color.Black,
                                        modifier = Modifier.size(if (isTablet) 42.dp else 24.dp)
                                    )
                                    Text(
                                        text = label,
                                        fontSize = if (isTablet) 22.sp else 16.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))
        HorizontalDivider()
        Spacer(modifier = Modifier.height(16.dp))

        // Título da seção com quantidade de registros
        val totalRecords = recentRecords.size
        Text(
            text = "Últimos Registros Termográficos ($totalRecords)",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
        )

        if (recentRecords.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Nenhum registro encontrado",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(recentRecords) { item ->
                    RecentRecordCard(
                        item = item,
                        onClick = {
                            val p = item.record.plantId.toString()
                            val e = item.record.equipmentId.toString()
                            val r = item.record.routeId?.toString() ?: "null"
                            val t = item.record.id.toString()
                            val rp = URLEncoder.encode(p, "UTF-8")
                            val re = URLEncoder.encode(e, "UTF-8")
                            val rr = URLEncoder.encode(r, "UTF-8")
                            val rt = URLEncoder.encode(t, "UTF-8")
                            val route = "${NavRoutes.THERMAL_ANOMALY}?plantId=$rp&equipmentId=$re&inspectionRecordId=$rr&thermographicId=$rt"
                            navController?.navigate(route)
                        },
                        onMonitorClick = {
                            val parentId = when (item.record.type) {
                                ThermographicRecordType.ANOMALY_DETECTED -> item.record.id
                                ThermographicRecordType.ANOMALY_MONITORING -> item.record.parentRecordId
                                else -> null
                            }
                            val p = URLEncoder.encode(item.record.plantId.toString(), "UTF-8")
                            val e = URLEncoder.encode(item.record.equipmentId.toString(), "UTF-8")
                            val r = URLEncoder.encode(item.record.routeId?.toString() ?: "null", "UTF-8")
                            val pr = URLEncoder.encode(parentId?.toString() ?: "null", "UTF-8")
                            val c = URLEncoder.encode(item.record.componentId?.toString() ?: "null", "UTF-8")
                            val ph = URLEncoder.encode(item.thermogram?.phase?.name ?: "null", "UTF-8")
                            val type = ThermographicRecordType.ANOMALY_MONITORING.name
                            val route = "${NavRoutes.THERMAL_ANOMALY}?plantId=$p&equipmentId=$e&inspectionRecordId=$r&thermographicId=null&parentRecordId=$pr&componentId=$c&phase=$ph&type=$type"
                            navController?.navigate(route)
                        }
                    )
                }
            }
        }
    }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            title = { Text("Confirmação") },
            text = {
                Text(
                    "Deseja realmente realizar o Logout?\n\nAtenção: Após fazer o Logout você só conseguirá fazer Login e entrar novamente na aplicação se tiver conexão de rede wi-fi ou 5G.\n\n",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(bottom = 24.dp)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogoutDialog = false
                        viewModel.logout {
                            navController?.navigate(NavRoutes.LOGIN) {
                                popUpTo(NavRoutes.HOME) { inclusive = true }
                            }
                        }
                    }
                ) {
                    Text("Sim", color = MaterialTheme.colorScheme.error, fontSize = 18.sp)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }) {
                    Text("Não", fontSize = 18.sp)
                }
            }
        )
    }
}

@Composable
private fun RecentRecordCard(
    item: RecentRecordItem,
    onClick: () -> Unit,
    onMonitorClick: () -> Unit
) {
    val context = LocalContext.current
    val isTablet = DeviceUtils.isTablet(context)
    val formatter = remember {
        DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.getDefault())
    }
    val dateText = remember(item.record.createdAt) {
        item.record.createdAt
            .atZone(ZoneId.systemDefault())
            .format(formatter)
    }
    val nextMonitoringText = remember(item.record.nextMonitoring) {
        item.record.nextMonitoring?.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) ?: "--"
    }
    val conditionLabel = when (item.record.condition) {
        ConditionType.NORMAL -> "Normal"
        ConditionType.LOW_RISK -> "Baixo Risco"
        ConditionType.MEDIUM_RISK -> "Médio Risco"
        ConditionType.HIGH_RISK -> "Alto Risco"
        ConditionType.IMMINENT_HIGH_RISK -> "Risco Iminente"
    }
    val conditionColor = when (item.record.condition) {
        ConditionType.NORMAL -> Color(0xFF4CAF50)
        ConditionType.LOW_RISK -> Color(0xFF8BC34A)
        ConditionType.MEDIUM_RISK -> Color(0xFFFFC107)
        ConditionType.HIGH_RISK -> Color(0xFFFF5722)
        ConditionType.IMMINENT_HIGH_RISK -> Color(0xFFB71C1C)
    }

    // SCRUM-23: Sync status display (same logic as InspectionRecordDetailScreen)
    val isSynced = item.record.syncStatus == RecordSyncStatus.SYNCED
    val syncStatusText = if (isTablet) {
        if (isSynced) "Sincronizado" else "Não sincronizado"
    } else {
        "Sync"
    }
    val syncStatusColor = if (isSynced) Color(0xFF81C784) else Color(0xFFFF8F00) // Green for synced, Amber for pending
    val syncIcon = if (isSynced) Icons.Filled.CheckCircle else Icons.Filled.SyncProblem

    val imageUri = remember(item.thermogram) {
        val t = item.thermogram ?: return@remember null
        when {
            t.localImagePath.isNotBlank() -> File(t.localImagePath).toUri()
            !t.imagePath.isNullOrBlank() -> t.imagePath.toUri()
            else -> null
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(10.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Imagem do termograma
            Box(
                modifier = Modifier
                    .width(90.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(topStart = 10.dp, bottomStart = 10.dp))
                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center
            ) {
                if (imageUri != null) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(imageUri)
                            .crossfade(true)
                            .build(),
                        contentDescription = "Termograma",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = "🌡",
                        fontSize = 32.sp
                    )
                }
            }

            // Informações
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = item.equipment?.let { eq ->
                        val code = eq.code?.takeIf { it.isNotBlank() }
                        if (code != null) "$code (${eq.name})" else eq.name
                    } ?: item.record.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))

                // Date on left, Sync status on right - same line
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$dateText",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    // Sync status - right aligned with light green background and padding
                    Box(
                        // modifier = Modifier
                        //     .background(Color(0xFFCCCCCC), shape = 
                        //     RoundedCornerShape(6.dp)) // Very light green
                        //     .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = syncStatusText,
                                style = MaterialTheme.typography.labelMedium,
                                color = syncStatusColor,
                                fontWeight = FontWeight.Bold
                            )
                            Icon(
                                imageVector = syncIcon,
                                contentDescription = syncStatusText,
                                tint = syncStatusColor,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {

                    Box(
                        modifier = Modifier
                            .background(conditionColor, shape = RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                            .width(90.dp)
                    ) {
                        Text(
                            modifier = Modifier.align(Alignment.Center),
                            text = conditionLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    val maxTemp = item.thermogram?.maxTempRoi ?: item.thermogram?.maxTemp
                    val tempText = maxTemp?.let { String.format(Locale.getDefault(), "%.1f ºC", it) } ?: "--"
                    val deltaT = item.record.deltaT?.let { String.format(Locale.getDefault(), "%.1f ºC", it) } ?: "--"

                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Temp:",
                            style = MaterialTheme.typography.labelMedium
                            ,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )                    

                        Text(
                            text = "$tempText",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )                    
                        
                    }

                    Row(
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "ΔT:",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )                    

                        Text(
                            text = "$deltaT",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )                    
                        
                    }
                }

                if (item.record.type != ThermographicRecordType.NO_ANOMALY &&
                    item.record.condition != ConditionType.NORMAL
                ) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Monitoramento: $nextMonitoringText",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Button(
                            onClick = onMonitorClick,
                            modifier = Modifier.height(28.dp),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                        ) {
                            Text(
                                text = "Monitorar",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}



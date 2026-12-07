package com.tech.thermography.android.navigation

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.outlined.Route
import androidx.compose.material.icons.outlined.LinkedCamera
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.constraintlayout.compose.ExperimentalMotionApi
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.tech.thermography.android.ui.auth.login.LoginScreen
import com.tech.thermography.android.ui.auth.register.RegisterScreen
import com.tech.thermography.android.ui.camera.ThermogramsCameraScreen
import com.tech.thermography.android.ui.camera.ThermogramImageScreen
import com.tech.thermography.android.ui.flir_discovery.FlirDiscoveryScreen
import com.tech.thermography.android.ui.home.HomeScreen
import com.tech.thermography.android.ui.inspection_report.InspectionRecordsScreen
import com.tech.thermography.android.ui.sync.SyncScreen
import com.tech.thermography.android.ui.thermal_anomaly.ThermalAnomalyForm
import com.tech.thermography.android.ui.settings.SettingsScreen
import com.tech.thermography.android.data.local.entity.enumeration.ThermographicRecordType
import java.util.UUID

@Composable
@OptIn(ExperimentalMaterial3WindowSizeClassApi::class, ExperimentalMotionApi::class)
fun AppNavHost() {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val items = NavBarItems.items
    val bottomBarRoutes = items.map { it.first }
    val context = LocalContext.current
    val isTablet = DeviceUtils.isTablet(context)
//    val showBottomBar = currentDestination?.route in bottomBarRoutes && isTablet
    val showBottomBar = false

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    modifier = Modifier.height(90.dp)
                ) {
                    items.forEach { (route, label, icon) ->
                        NavigationBarItem(
                            icon = { Icon(icon, contentDescription = label) },
                            label = { Text(label) },
                            alwaysShowLabel = true,
                            selected = currentDestination?.hierarchy?.any { it.route == route } == true,
                            onClick = {
                                navController.navigate(route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        // Camera screen is fullscreen — system bar padding is handled internally
        val isFullscreenRoute = currentDestination?.route == NavRoutes.THERMOGRAMS

        NavHost(
            navController = navController,
            startDestination = NavRoutes.LOGIN,
            modifier = if (isFullscreenRoute) Modifier else Modifier.padding(innerPadding)
        ) {

            composable(NavRoutes.LOGIN) {
                LoginScreen(
                    onLoginSuccess = { shouldSync ->
                        val destination = if (shouldSync) NavRoutes.SYNC else NavRoutes.HOME
                        navController.navigate(destination) {
                            popUpTo(NavRoutes.LOGIN) { inclusive = true }
                        }
                    },
                    onNavigateToCreateAccount = {
                        navController.navigate(NavRoutes.REGISTER)
                    }
                )
            }

            composable(NavRoutes.REGISTER) {
                RegisterScreen(
                    onBack = {
                        navController.popBackStack()
                    }
                )
            }

            composable(NavRoutes.SYNC) {
                SyncScreen(onSyncComplete = { 
                    navController.navigate(NavRoutes.HOME) {
                        popUpTo(NavRoutes.SYNC) { inclusive = true }
                    }
                })
            }

            composable(NavRoutes.HOME) {
                HomeScreen(navController)
            }

            composable(NavRoutes.INSPECTION_RECORDS) {
                InspectionRecordsScreen(
                    onViewRouteClick = { id ->
                        navController.navigate("${NavRoutes.INSPECTION_RECORD_DETAIL}/$id")
                    },
                    navController = navController
                )
            }

            composable(NavRoutes.THERMOGRAMS) {
                ThermogramsCameraScreen(navController = navController)
            }

            composable(NavRoutes.FLIR_DISCOVERY) {
                FlirDiscoveryScreen(navController = navController)
            }

            composable("${NavRoutes.THERMOGRAM_IMAGE}/{${NavRoutes.THERMOGRAM_IMAGE_ARG}}") { backStackEntry ->
                val encodedPath = backStackEntry.arguments?.getString(NavRoutes.THERMOGRAM_IMAGE_ARG).orEmpty()
                val decodedPath = Uri.decode(encodedPath)
                val recentList = navController.previousBackStackEntry
                    ?.savedStateHandle
                    ?.get<ArrayList<String>>("thermogram_recent_list")
                    ?.toList()
                    ?: emptyList()
                ThermogramImageScreen(
                    imagePath = decodedPath,
                    imagePaths = recentList,
                    onBack = { navController.popBackStack() }
                )
            }

            // Backward-compatible route (3 segments) -> thermographicId will be null
            composable("${NavRoutes.THERMAL_ANOMALY}/{plantId}/{equipmentId}/{inspectionRecordId}") { backStackEntry ->
                val plantIdArg = backStackEntry.arguments?.getString("plantId")
                val equipmentIdArg = backStackEntry.arguments?.getString("equipmentId")
                val inspectionRecordIdArg = backStackEntry.arguments?.getString("inspectionRecordId")
                fun parseUuidOrNull(s: String?): UUID? = try { if (s == null || s == "null") null else UUID.fromString(s) } catch (_: Exception) { null }
                val plantId = parseUuidOrNull(plantIdArg)
                val equipmentId = parseUuidOrNull(equipmentIdArg)
                val inspectionRecordId = parseUuidOrNull(inspectionRecordIdArg)
                ThermalAnomalyForm(plantId, equipmentId, inspectionRecordId, null, navController)
            }

            // Thermal Anomaly form with IDs as path segments: thermal_anomaly/{plantId}/{equipmentId}/{inspectionRecordId}/{thermographicId}
            composable("${NavRoutes.THERMAL_ANOMALY}/{plantId}/{equipmentId}/{inspectionRecordId}/{thermographicId}") { backStackEntry ->
                val plantIdArg = backStackEntry.arguments?.getString("plantId")
                val equipmentIdArg = backStackEntry.arguments?.getString("equipmentId")
                val inspectionRecordIdArg = backStackEntry.arguments?.getString("inspectionRecordId")
                val thermographicIdArg = backStackEntry.arguments?.getString("thermographicId")

                fun parseUuidOrNull(s: String?): UUID? = try { if (s == null || s == "null") null else UUID.fromString(s) } catch (_: Exception) { null }

                val plantId = parseUuidOrNull(plantIdArg)
                val equipmentId = parseUuidOrNull(equipmentIdArg)
                val inspectionRecordId = parseUuidOrNull(inspectionRecordIdArg)
                val thermographicId = parseUuidOrNull(thermographicIdArg)

                ThermalAnomalyForm(plantId, equipmentId, inspectionRecordId, thermographicId, navController)
            }

            // Query-style route to avoid path matching issues: thermal_anomaly?plantId=...&equipmentId=...&inspectionRecordId=...&thermographicId=...&parentRecordId=...&type=...
            composable("${NavRoutes.THERMAL_ANOMALY}?plantId={plantId}&equipmentId={equipmentId}&inspectionRecordId={inspectionRecordId}&thermographicId={thermographicId}&parentRecordId={parentRecordId}&componentId={componentId}&phase={phase}&type={type}") { backStackEntry ->
                val plantIdArg = backStackEntry.arguments?.getString("plantId")
                val equipmentIdArg = backStackEntry.arguments?.getString("equipmentId")
                val inspectionRecordIdArg = backStackEntry.arguments?.getString("inspectionRecordId")
                val thermographicIdArg = backStackEntry.arguments?.getString("thermographicId")
                val parentRecordIdArg = backStackEntry.arguments?.getString("parentRecordId")
                val componentIdArg = backStackEntry.arguments?.getString("componentId")
                val phaseArg = backStackEntry.arguments?.getString("phase")
                val typeArg = backStackEntry.arguments?.getString("type")
                fun parseUuidOrNull(s: String?): UUID? = try { if (s == null || s == "null") null else UUID.fromString(s) } catch (_: Exception) { null }
                val plantId = parseUuidOrNull(plantIdArg)
                val equipmentId = parseUuidOrNull(equipmentIdArg)
                val inspectionRecordId = parseUuidOrNull(inspectionRecordIdArg)
                val thermographicId = parseUuidOrNull(thermographicIdArg)
                val parentRecordId = parseUuidOrNull(parentRecordIdArg)
                val componentId = parseUuidOrNull(componentIdArg)
                val phase = phaseArg?.takeIf { it != "null" }?.let { runCatching { com.tech.thermography.android.data.local.entity.enumeration.PhaseType.valueOf(it) }.getOrNull() }
                val type = typeArg?.let { ThermographicRecordType.valueOf(it) }
                ThermalAnomalyForm(plantId, equipmentId, inspectionRecordId, thermographicId, navController, parentRecordId = parentRecordId, initialType = type, componentId = componentId, phase = phase)
            }

            composable(NavRoutes.SETTINGS) {
                SettingsScreen(navController = navController)
            }

            // Inspection record detail route: inspection/{id} with optional expandEquipmentId query
            composable("${NavRoutes.INSPECTION_RECORD_DETAIL}/{id}?expandEquipmentId={expandEquipmentId}") { backStackEntry ->
                val idArg = backStackEntry.arguments?.getString("id")
                val expandArg = backStackEntry.arguments?.getString("expandEquipmentId")
                fun parseUuidOrNull(s: String?): UUID? = try { if (s == null || s == "null") null else UUID.fromString(s) } catch (_: Exception) { null }
                val uuid = parseUuidOrNull(idArg)
                val expandUuid = parseUuidOrNull(expandArg)
                if (uuid != null) {
                    com.tech.thermography.android.ui.inspection_report.InspectionRecordDetailScreen(recordId = uuid, navController = navController, expandToEquipmentId = expandUuid)
                } else {
                    // show fallback screen
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Registro inválido")
                    }
                }
            }
        }
    }
}

@Composable
private fun Context.findActivity(): Activity? {
    var context = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}

object DeviceUtils {
    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    @Composable
    fun isTablet(context: Context): Boolean {
        val activity = context.findActivity()
        if (activity != null) {
            val windowSizeClass = calculateWindowSizeClass(activity)
            // Tablets em portrait costumam ser 'Medium' (600dp+) e em landscape 'Expanded' (840dp+)
            return windowSizeClass.widthSizeClass != WindowWidthSizeClass.Compact
        }
        // Fallback baseado na configuração (útil se activity for null por algum motivo)
        val configuration = androidx.compose.ui.platform.LocalConfiguration.current
        return configuration.smallestScreenWidthDp >= 600
    }
}

object NavBarItems {
    val items = listOf(
        Triple(NavRoutes.INSPECTION_RECORDS, "Rotas", Icons.Outlined.Route),
        Triple(NavRoutes.THERMOGRAMS, "Câmera", Icons.Outlined.LinkedCamera),
        Triple(NavRoutes.SETTINGS, "Sincronização", Icons.Default.CloudDownload),
        Triple(NavRoutes.LOGIN, "Logout", Icons.AutoMirrored.Filled.Logout)
    )
}

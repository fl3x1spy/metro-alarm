package com.metroalarm

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DirectionsSubway
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.metroalarm.service.BatteryOptimizationHelper
import com.metroalarm.service.FullScreenIntentHelper
import com.metroalarm.service.LocationStatusHelper
import com.metroalarm.service.MetroTrackingService
import com.metroalarm.ui.DeviceReadinessState
import com.metroalarm.ui.MetroViewModel
import com.metroalarm.ui.UiNoticeAction
import com.metroalarm.ui.components.InteractiveMetroMap
import com.metroalarm.ui.screens.ActiveRideScreen
import com.metroalarm.ui.screens.MetroPacksScreen
import com.metroalarm.ui.screens.RouteSelectionScreen
import com.metroalarm.ui.theme.MetroAlarmTheme
import com.metroalarm.ui.theme.MetroTheme
import com.metroalarm.ui.theme.isThemeDark

class MainActivity : ComponentActivity() {

    private val viewModel: MetroViewModel by viewModels {
        MetroViewModel.Factory((application as MetroAlarmApp).container)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handleIncomingIntent(intent)

        setContent {
            val uiState by viewModel.uiState.collectAsState()
            val dark = isThemeDark(uiState.themePreference)

            SideEffect {
                enableEdgeToEdge(
                    statusBarStyle = if (dark) SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    else SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    else SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                )
            }

            MetroAlarmTheme(darkTheme = dark) {
                MetroAlarmRoot(
                    viewModel = viewModel,
                    onMinimizeApp = { moveTaskToBack(true) }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val app = application as MetroAlarmApp
        if (intent.getBooleanExtra(EXTRA_DISMISS_AND_OPEN_TRANSFER, false)) {
            app.container.rideCoordinator.dismissAlarmAndAcknowledge()
            intent.removeExtra(EXTRA_DISMISS_AND_OPEN_TRANSFER)
        }
        if (intent.getStringExtra(EXTRA_DESTINATION) == DEST_ACTIVE_RIDE) {
            viewModel.setShowTabsDuringRide(false)
            intent.removeExtra(EXTRA_DESTINATION)
        }
    }

    companion object {
        const val EXTRA_DESTINATION = "extra_destination"
        const val DEST_ACTIVE_RIDE = "dest_active_ride"
        const val EXTRA_DISMISS_AND_OPEN_TRANSFER = "extra_dismiss_and_open_transfer"
    }
}

private object AppRoutes {
    const val MAP = "map"
    const val ROUTE = "route"
    const val PACKS = "packs"
}

@Composable
private fun MetroAlarmRoot(
    viewModel: MetroViewModel,
    onMinimizeApp: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val uiState by viewModel.uiState.collectAsState()
    val rideState by viewModel.rideState.collectAsState()
    val telemetryEntries by viewModel.telemetryEntries.collectAsState()
    val showTabsDuringRide by viewModel.showTabsDuringRide.collectAsState()
    val mapViewport by viewModel.mapViewport.collectAsState()
    val mapSelectionHint by viewModel.mapSelectionHint.collectAsState()
    val mapFocusOriginNonce by viewModel.mapFocusOriginNonce.collectAsState()
    val openFavoritesSheetNonce by viewModel.openFavoritesSheetNonce.collectAsState()

    var pendingStartSimulate by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var showPreflightDialog by rememberSaveable { mutableStateOf(false) }
    var showBackRideDialog by rememberSaveable { mutableStateOf(false) }

    val requiredPermissions = remember {
        buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
    }

    fun checkReadiness(): DeviceReadinessState {
        val fineGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val notifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val missingLoc = !fineGranted && !coarseGranted
        return DeviceReadinessState(
            missingPermissions = missingLoc || !notifGranted,
            missingLocationPermission = missingLoc,
            missingNotificationPermission = !notifGranted,
            locationEnabled = LocationStatusHelper.isLocationEnabled(context),
            ignoringBatteryOptimizations = BatteryOptimizationHelper.isIgnoringBatteryOptimizations(context),
            canUseFullScreenIntent = FullScreenIntentHelper.canUseFullScreenIntent(context)
        )
    }

    fun navigateToTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun tryStartRide(simulate: Boolean) {
        val readiness = checkReadiness()
        viewModel.updateDeviceReadiness(readiness)
        // Android 14–15 требует хотя бы ACCESS_COARSE_LOCATION для foregroundServiceType="location".
        if (!simulate && readiness.missingLocationPermission) {
            pendingStartSimulate = false
            showPreflightDialog = true
            return
        }
        if (viewModel.startRide(simulate = simulate)) {
            MetroTrackingService.start(context)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val updated = checkReadiness()
        viewModel.updateDeviceReadiness(updated)
        val pendingSim = pendingStartSimulate
        if (pendingSim != null && (!updated.missingLocationPermission || pendingSim)) {
            pendingStartSimulate = null
            showPreflightDialog = false
            if (viewModel.startRide(simulate = pendingSim)) {
                MetroTrackingService.start(context)
            }
        }
    }

    // Обновляем статус разрешений, геолокации, батареи и USE_FULL_SCREEN_INTENT при каждом ON_RESUME (NAV-08).
    DisposableEffect(lifecycleOwner) {
        viewModel.updateDeviceReadiness(checkReadiness())
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.updateDeviceReadiness(checkReadiness())
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Единый поток одноразовых уведомлений через корневой SnackbarHost (STR-09, NAV-09).
    LaunchedEffect(Unit) {
        viewModel.notices.collect { notice ->
            val res = snackbarHostState.showSnackbar(
                message = notice.message,
                actionLabel = notice.actionLabel,
                duration = if (notice.action != null) SnackbarDuration.Long else SnackbarDuration.Short
            )
            if (res == SnackbarResult.ActionPerformed) {
                when (notice.action) {
                    UiNoticeAction.OPEN_MAP, UiNoticeAction.SWAP_DEST_HINT -> navigateToTab(AppRoutes.MAP)
                    UiNoticeAction.OPEN_ROUTE -> navigateToTab(AppRoutes.ROUTE)
                    UiNoticeAction.OPEN_FAVORITES -> {
                        if (navController.currentDestination?.route == AppRoutes.MAP) {
                            viewModel.requestOpenFavoritesSheet()
                        } else {
                            navigateToTab(AppRoutes.ROUTE)
                        }
                    }
                    UiNoticeAction.UNDO_DELETE_FAVORITE -> {
                        notice.deletedFavorite?.let { viewModel.undoDeleteFavorite(it) }
                    }
                    null -> Unit
                }
            }
        }
    }

    val openBatterySettings: () -> Unit = {
        runCatching {
            context.startActivity(BatteryOptimizationHelper.createExemptionIntent(context))
        }.onFailure {
            context.startActivity(BatteryOptimizationHelper.createAppDetailsIntent(context))
        }
    }

    val openFullScreenIntentSettings: () -> Unit = {
        runCatching {
            context.startActivity(BatteryOptimizationHelper.createFullScreenIntentSettingsIntent(context))
        }.onFailure {
            context.startActivity(BatteryOptimizationHelper.createAppDetailsIntent(context))
        }
    }

    val openLocationSettings: () -> Unit = {
        runCatching {
            context.startActivity(BatteryOptimizationHelper.createLocationSettingsIntent())
        }.onFailure {
            context.startActivity(BatteryOptimizationHelper.createAppDetailsIntent(context))
        }
    }

    // Предпоездочный диалог пояснения разрешений (NAV-08)
    if (showPreflightDialog) {
        AlertDialog(
            onDismissRequest = {
                showPreflightDialog = false
                pendingStartSimulate = null
            },
            title = { Text("Нужен доступ к геолокации") },
            text = {
                Text(
                    "Android требует разрешение на локацию (хотя бы приблизительную) для запуска фонового сервиса отслеживания, сканирования Wi-Fi BSSID и сотовых вышек в метро."
                )
            },
            confirmButton = {
                Button(onClick = { permissionLauncher.launch(requiredPermissions) }) {
                    Text("Выдать разрешения")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showPreflightDialog = false
                    pendingStartSimulate = null
                }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    // Диалог «Назад» во время активной поездки (NAV-03)
    if (showBackRideDialog) {
        AlertDialog(
            onDismissRequest = { showBackRideDialog = false },
            title = { Text(stringResource(R.string.ride_back_dialog_title)) },
            text = { Text(stringResource(R.string.ride_back_dialog_text)) },
            confirmButton = {
                Button(onClick = {
                    showBackRideDialog = false
                    onMinimizeApp()
                }) {
                    Text(stringResource(R.string.ride_back_dialog_minimize))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showBackRideDialog = false
                    viewModel.stopRide()
                    MetroTrackingService.stop(context)
                }) {
                    Text(
                        stringResource(R.string.ride_back_dialog_stop),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        )
    }

    // Верхнеуровневый слой сессии над NavHost (NAV-02, NAV-04)
    when {
        rideState.isActive && !showTabsDuringRide -> {
            BackHandler { showBackRideDialog = true }
            Box(modifier = Modifier.fillMaxSize()) {
                ActiveRideScreen(
                    rideState = rideState,
                    developerModeEnabled = uiState.developerModeEnabled,
                    onCorrectStation = viewModel::correctStation,
                    onConfirmTransfer = viewModel::confirmTransfer,
                    onOpenMap = {
                        viewModel.setShowTabsDuringRide(true)
                        navigateToTab(AppRoutes.MAP)
                    },
                    onStopRide = {
                        viewModel.stopRide()
                        MetroTrackingService.stop(context)
                    }
                )
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(16.dp)
                )
            }
        }

        !rideState.isActive && rideState.completed -> {
            val destName = rideState.plan?.destination?.name ?: stringResource(R.string.alarm_default_station)
            val originName = rideState.plan?.origin?.name
            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) }
            ) { padding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = MetroTheme.extended.success,
                        modifier = Modifier.size(72.dp)
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.ride_completed_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.ride_completed_subtitle, destName),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (originName != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "$originName → $destName",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(Modifier.height(32.dp))
                    Button(
                        onClick = { viewModel.acknowledgeRideCompleted(reverseRoute = true) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        Icon(Icons.Default.SwapHoriz, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.action_reverse_route))
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { viewModel.acknowledgeRideCompleted(reverseRoute = false) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        Text(stringResource(R.string.action_done))
                    }
                }
            }
        }

        else -> {
            // Если пользователь перешёл на вкладки во время активной поездки, Back возвращает на ActiveRideScreen.
            BackHandler(enabled = rideState.isActive && showTabsDuringRide) {
                viewModel.setShowTabsDuringRide(false)
            }

            val navBackStackEntry by navController.currentBackStackEntryAsState()
            val currentRoute = navBackStackEntry?.destination?.route ?: AppRoutes.MAP

            Scaffold(
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    NavigationBar {
                        NavigationBarItem(
                            selected = currentRoute == AppRoutes.MAP,
                            onClick = { navigateToTab(AppRoutes.MAP) },
                            icon = { Icon(Icons.Default.Map, contentDescription = null) },
                            label = { Text(stringResource(R.string.tab_map)) }
                        )
                        NavigationBarItem(
                            selected = currentRoute == AppRoutes.ROUTE,
                            onClick = { navigateToTab(AppRoutes.ROUTE) },
                            icon = { Icon(Icons.Default.DirectionsSubway, contentDescription = null) },
                            label = { Text(stringResource(R.string.tab_route)) }
                        )
                        NavigationBarItem(
                            selected = currentRoute == AppRoutes.PACKS,
                            onClick = { navigateToTab(AppRoutes.PACKS) },
                            icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                            label = { Text(stringResource(R.string.tab_settings)) }
                        )
                    }
                }
            ) { padding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                ) {
                    // Закреплённый мини-баннер активной поездки поверх вкладок (NAV-02)
                    if (rideState.isActive && showTabsDuringRide) {
                        val snap = rideState.snapshot
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = if (snap != null) {
                                        val stopsShort = pluralStringResource(
                                            R.plurals.stops_short,
                                            snap.stopsRemaining,
                                            snap.stopsRemaining
                                        )
                                        stringResource(R.string.ride_banner_active, snap.currentStationName, stopsShort)
                                    } else {
                                        stringResource(R.string.loading_tracking)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { viewModel.setShowTabsDuringRide(false) }) {
                                    Text(stringResource(R.string.ride_banner_return))
                                }
                            }
                        }
                    }

                    NavHost(
                        navController = navController,
                        startDestination = AppRoutes.MAP,
                        modifier = Modifier.weight(1f)
                    ) {
                        composable(AppRoutes.MAP) {
                            val pack = uiState.selectedPack
                            if (pack == null) {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    CircularProgressIndicator()
                                    Spacer(Modifier.height(12.dp))
                                    Text(stringResource(R.string.loading_metro_pack))
                                }
                            } else {
                                InteractiveMetroMap(
                                    modifier = Modifier.fillMaxSize(),
                                    pack = pack,
                                    originStation = uiState.originStation,
                                    destinationStation = uiState.destinationStation,
                                    computedPlan = uiState.computedPlan,
                                    alternativePlans = uiState.alternativePlans,
                                    selectedPlanIndex = uiState.selectedPlanIndex,
                                    favoriteRoutes = uiState.favoriteRoutes,
                                    viewportState = mapViewport,
                                    onViewportChanged = viewModel::updateMapViewport,
                                    selectionHint = mapSelectionHint,
                                    onClearSelectionHint = { viewModel.setMapSelectionHint(null) },
                                    focusOriginNonce = mapFocusOriginNonce,
                                    openFavoritesSheetNonce = openFavoritesSheetNonce,
                                    isDetectingLocation = uiState.isDetectingLocation,
                                    readinessIssuesCount = uiState.deviceReadiness.issuesCount,
                                    onOpenReadinessSettings = { navigateToTab(AppRoutes.ROUTE) },
                                    onSelectPlan = viewModel::selectAlternativePlan,
                                    previewRouteFromOrigin = viewModel::previewRouteFromOrigin,
                                    onSelectOrigin = viewModel::selectOrigin,
                                    onSelectDestination = viewModel::selectDestination,
                                    onSwapStations = viewModel::swapStations,
                                    onStartRide = { tryStartRide(simulate = false) },
                                    onDetectNearestStation = { viewModel.detectNearestStation(context) },
                                    onToggleStationClosed = viewModel::toggleStationClosed,
                                    onSaveFavorite = { viewModel.saveCurrentRouteAsFavorite() },
                                    onApplyFavorite = viewModel::applyFavorite,
                                    onDeleteFavorite = viewModel::deleteFavorite,
                                    onOpenRouteSettings = { navigateToTab(AppRoutes.ROUTE) }
                                )
                            }
                        }

                        composable(AppRoutes.ROUTE) {
                            RouteSelectionScreen(
                                modifier = Modifier.fillMaxSize(),
                                state = uiState,
                                onRequestPermissions = { permissionLauncher.launch(requiredPermissions) },
                                onOpenLocationSettings = openLocationSettings,
                                onRequestBatteryExemption = openBatterySettings,
                                onRequestFullScreenIntent = openFullScreenIntentSettings,
                                onDetectNearestStation = { viewModel.detectNearestStation(context) },
                                onOpenMap = { navigateToTab(AppRoutes.MAP) },
                                onSelectOrigin = viewModel::selectOrigin,
                                onSelectDestination = viewModel::selectDestination,
                                onSwapStations = viewModel::swapStations,
                                onSelectPlan = viewModel::selectAlternativePlan,
                                onSaveFavorite = { title -> viewModel.saveCurrentRouteAsFavorite(title) },
                                onApplyFavorite = viewModel::applyFavorite,
                                onDeleteFavorite = viewModel::deleteFavorite,
                                onPreAlertChanged = viewModel::setPreAlertStations,
                                onOutputModeChanged = viewModel::setOutputMode,
                                onTtsChanged = viewModel::setTtsEnabled,
                                onAutoTransferChanged = viewModel::setAutoContinueTransfer,
                                onQuickTestAlarm = viewModel::triggerQuickAlarmTest,
                                onStartRide = { simulate -> tryStartRide(simulate = simulate) }
                            )
                        }

                        composable(AppRoutes.PACKS) {
                            MetroPacksScreen(
                                modifier = Modifier.fillMaxSize(),
                                state = uiState,
                                telemetryEntries = telemetryEntries,
                                onSelectPack = viewModel::selectCityPack,
                                onImportJson = viewModel::importPackJson,
                                onToggleStationClosed = viewModel::toggleStationClosed,
                                onClearAllClosedStations = viewModel::clearAllClosedStations,
                                onThemeChanged = viewModel::setThemePreference,
                                onDeveloperModeChanged = viewModel::setDeveloperModeEnabled,
                                onPreAlertChanged = viewModel::setPreAlertStations,
                                onOutputModeChanged = viewModel::setOutputMode,
                                onRequestPermissions = { permissionLauncher.launch(requiredPermissions) },
                                onOpenLocationSettings = openLocationSettings,
                                onRequestBatteryExemption = openBatterySettings,
                                onRequestFullScreenIntent = openFullScreenIntentSettings,
                                onClearFingerprints = viewModel::clearFingerprints,
                                onExportFingerprints = viewModel::exportFingerprintsJson,
                                onImportFingerprints = viewModel::importFingerprintsJson,
                                onLoadLatestLogTextAsync = viewModel::readLatestTelemetryLogAsync,
                                onReplayLatestTelemetry = {
                                    if (viewModel.replayLatestTelemetry()) {
                                        MetroTrackingService.start(context)
                                    }
                                },
                                onClearTelemetryLogs = viewModel::clearTelemetryLogs,
                                onShowNotice = { msg -> viewModel.emitNotice(com.metroalarm.ui.UiNotice(msg)) }
                            )
                        }
                    }
                }
            }
        }
    }
}

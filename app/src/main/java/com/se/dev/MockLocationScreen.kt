package com.se.dev

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LocationSearching
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.outlined.DeveloperMode
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapType
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.rememberCameraPositionState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MockLocationScreen(
    viewModel: MockLocationViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    var pendingStartAfterPermission by remember { mutableStateOf(false) }
    var selectedFeature by remember { mutableStateOf<MockFeatureTab?>(null) }
    var mapType by remember { mutableStateOf(MapType.NORMAL) }
    val hasValidMapsKey = remember(context) { isMapsApiKeyReady(context) }

    val invalidCoordsMsg = stringResource(R.string.error_invalid_coords)
    val pushFailedMsg = stringResource(R.string.error_push_failed)
    val searchNotFoundMsg = stringResource(R.string.search_not_found)

    val targetLatLng = remember(uiState.targetLat, uiState.targetLng) {
        LatLng(uiState.targetLat, uiState.targetLng)
    }
    val targetMarkerState = remember { MarkerState(position = targetLatLng) }
    LaunchedEffect(targetLatLng) {
        targetMarkerState.position = targetLatLng
    }

    val realLatLng = remember(
        uiState.isMockActive,
        uiState.privacyHideRealLocation,
        uiState.realGpsLat,
        uiState.realGpsLng
    ) {
        if (!uiState.isMockActive &&
            !uiState.privacyHideRealLocation &&
            uiState.realGpsLat != null &&
            uiState.realGpsLng != null
        ) {
            LatLng(uiState.realGpsLat!!, uiState.realGpsLng!!)
        } else {
            null
        }
    }
    val realMarkerState = remember { MarkerState(position = realLatLng ?: targetLatLng) }
    LaunchedEffect(realLatLng) {
        if (realLatLng != null) {
            realMarkerState.position = realLatLng
        }
    }

    val selectedPinLatLng = remember(uiState.selectedPinLat, uiState.selectedPinLng) {
        val lat = uiState.selectedPinLat
        val lng = uiState.selectedPinLng
        if (lat != null && lng != null) LatLng(lat, lng) else null
    }
    val selectedPinMarkerState = remember { MarkerState(position = selectedPinLatLng ?: targetLatLng) }
    LaunchedEffect(selectedPinLatLng) {
        if (selectedPinLatLng != null) {
            selectedPinMarkerState.position = selectedPinLatLng
        }
    }

    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(targetLatLng, 15.5f)
    }

    LaunchedEffect(uiState.cameraCenterRequestId) {
        val target = uiState.cameraCenterTarget
        if (hasValidMapsKey && uiState.cameraCenterRequestId > 0L && target != null) {
            cameraPositionState.animate(
                CameraUpdateFactory.newLatLngZoom(LatLng(target.first, target.second), 16f)
            )
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshEnvironmentStatus()
    }

    val backgroundLocationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshEnvironmentStatus()
        if (!granted) {
            try {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        "package:${context.packageName}".toUri()
                    )
                )
            } catch (_: Exception) {
            }
        }
    }

    val overlaySettingsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshEnvironmentStatus()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        viewModel.refreshEnvironmentStatus()
        if (granted && pendingStartAfterPermission) {
            pendingStartAfterPermission = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !uiState.hasNotificationPermission) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            viewModel.setMockEnabled(true, invalidCoordsMsg, pushFailedMsg)
        } else {
            pendingStartAfterPermission = false
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.refreshEnvironmentStatus()
                    viewModel.onAppForegroundChanged(true)
                }
                Lifecycle.Event.ON_STOP -> {
                    viewModel.onAppForegroundChanged(false)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    BackHandler(
        enabled = selectedFeature != null ||
            uiState.isSearchBarOpen ||
            uiState.searchDestinationResult != null ||
            uiState.showGuardPopupDialog
    ) {
        when {
            uiState.showGuardPopupDialog -> viewModel.dismissGuardPopupDialog()
            uiState.searchDestinationResult != null -> viewModel.dismissSearchDestinationResult()
            uiState.isSearchBarOpen -> viewModel.setSearchBarOpen(false)
            else -> selectedFeature = null
        }
    }

    val handleSwitchToggle: (Boolean) -> Unit = { checked ->
        if (checked) {
            if (!uiState.hasLocationPermission) {
                pendingStartAfterPermission = true
                permissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !uiState.hasNotificationPermission) {
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                viewModel.setMockEnabled(true, invalidCoordsMsg, pushFailedMsg)
            }
        } else {
            pendingStartAfterPermission = false
            viewModel.setMockEnabled(false, invalidCoordsMsg, pushFailedMsg)
        }
    }

    val safeEngineRunning = uiState.isMockActive && uiState.safeModeEnabled
    val circleRadiusMeters = when {
        safeEngineRunning -> uiState.liveAccuracyMeters.toDouble().coerceIn(0.5, 50.0) * 6.0
        else -> when (uiState.rtkMode) {
            MockBypassHelper.RtkMode.RTK_FIX -> 18.0
            MockBypassHelper.RtkMode.RTK_FLOAT -> 35.0
            MockBypassHelper.RtkMode.DUAL_FREQ -> 65.0
            MockBypassHelper.RtkMode.AUTONOMOUS -> 110.0
        }
    }
    val circleStrokeColor = if (uiState.isMockActive) {
        MaterialTheme.colorScheme.secondary
    } else {
        MaterialTheme.colorScheme.primary
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (hasValidMapsKey) {
            GoogleMap(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("fullscreen_google_map"),
                cameraPositionState = cameraPositionState,
                properties = MapProperties(
                    isMyLocationEnabled = uiState.hasLocationPermission &&
                        (uiState.isMockActive || !uiState.privacyHideRealLocation),
                    mapType = mapType
                ),
                uiSettings = MapUiSettings(
                    zoomControlsEnabled = false,
                    myLocationButtonEnabled = false,
                    compassEnabled = false,
                    mapToolbarEnabled = false
                ),
                onMapClick = { latLng ->
                    viewModel.onMapCoordinateSelected(latLng.latitude, latLng.longitude)
                },
                onMapLongClick = { latLng ->
                    viewModel.onMapCoordinateSelected(latLng.latitude, latLng.longitude)
                }
            ) {
                Marker(
                    state = targetMarkerState,
                    title = stringResource(R.string.map_marker_target),
                    snippet = if (safeEngineRunning) {
                        String.format(
                            java.util.Locale.US,
                            "Safe Mode • %.2fm • %.0f°",
                            uiState.liveAccuracyMeters,
                            uiState.liveBearingDegrees
                        )
                    } else {
                        String.format(
                            java.util.Locale.US,
                            "%.7f, %.7f",
                            uiState.targetLat,
                            uiState.targetLng
                        )
                    },
                    rotation = 0f,
                    flat = false,
                    anchor = Offset(0.5f, 1.0f),
                    icon = BitmapDescriptorFactory.defaultMarker(
                        if (uiState.isMockActive) BitmapDescriptorFactory.HUE_GREEN
                        else BitmapDescriptorFactory.HUE_CYAN
                    )
                )
                Circle(
                    center = targetLatLng,
                    radius = circleRadiusMeters,
                    strokeColor = circleStrokeColor.copy(alpha = 0.85f),
                    fillColor = circleStrokeColor.copy(alpha = 0.16f),
                    strokeWidth = 3f
                )
                // Marker GPS asli hanya tampil saat Mock OFF, Privasi nonaktif, dan tidak mengganggu 1 koordinat aktif
                if (!uiState.isMockActive && !uiState.privacyHideRealLocation && realLatLng != null) {
                    Marker(
                        state = realMarkerState,
                        title = stringResource(R.string.map_marker_real),
                        icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_ORANGE),
                        alpha = 0.85f
                    )
                }
                if (selectedPinLatLng != null) {
                    Marker(
                        state = selectedPinMarkerState,
                        title = stringResource(R.string.map_marker_selected_pin),
                        snippet = String.format(
                            java.util.Locale.US,
                            "%.7f, %.7f",
                            selectedPinLatLng.latitude,
                            selectedPinLatLng.longitude
                        ),
                        icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_RED)
                    )
                }
            }
        } else {
            InteractiveCartographicFallbackMap(
                targetLat = uiState.targetLat,
                targetLng = uiState.targetLng,
                isActive = uiState.isMockActive,
                onCoordinateTap = viewModel::onMapCoordinateSelected,
                selectedPinLat = uiState.selectedPinLat,
                selectedPinLng = uiState.selectedPinLng
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MapTopHud(
                isActive = uiState.isMockActive,
                guardTrusted = uiState.guardTrusted,
                hasPermission = uiState.hasLocationPermission,
                safeModeEnabled = safeEngineRunning,
                randomCoordinatesEnabled = uiState.randomCoordinatesEnabled,
                privacyHideRealLocation = uiState.privacyHideRealLocation,
                targetLat = uiState.targetLat,
                targetLng = uiState.targetLng,
                topCardAddress = uiState.topCardAddress,
                rtkMode = uiState.rtkMode
            )

            AnimatedVisibility(
                visible = uiState.isSearchBarOpen,
                enter = slideInVertically { -it } + fadeIn(),
                exit = slideOutVertically { -it } + fadeOut()
            ) {
                SearchDestinationBar(
                    query = uiState.searchQuery,
                    isSearching = uiState.isSearchingPlace,
                    errorMessage = uiState.searchError,
                    onQueryChange = viewModel::onSearchQueryChanged,
                    onSubmitSearch = { viewModel.searchDestination(searchNotFoundMsg) },
                    onClose = { viewModel.setSearchBarOpen(false) }
                )
            }

            AnimatedVisibility(
                visible = uiState.hookPopup != null,
                enter = slideInVertically { -it } + fadeIn(),
                exit = slideOutVertically { -it } + fadeOut()
            ) {
                uiState.hookPopup?.let { popup ->
                    HookPopupNotificationBanner(
                        popup = popup,
                        onDismiss = viewModel::dismissHookPopup
                    )
                }
            }

            AnimatedVisibility(visible = uiState.errorMessage != null) {
                uiState.errorMessage?.let { msg ->
                    ErrorBanner(message = msg)
                }
            }

            val isMockGuardSafe = uiState.guardTrusted &&
                !uiState.fakeGpsDetected &&
                !uiState.timeTamperDetected &&
                !uiState.rootTamperDetected &&
                !uiState.nonRootMockDetected

            Box(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(end = 56.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MockGuardStatusPill(
                        isSafe = isMockGuardSafe,
                        onClick = viewModel::onMockGuardIndicatorClicked
                    )
                    HookStatusIndicatorPill(
                        isHookSafe = uiState.isHookSafe,
                        onClick = viewModel::runManualGuardScan
                    )
                }
                MapQuickControls(
                    showMapControls = hasValidMapsKey,
                    onOpenSearch = {
                        selectedFeature = null
                        viewModel.setSearchBarOpen(!uiState.isSearchBarOpen)
                    },
                    onToggleMapType = {
                        mapType = when (mapType) {
                            MapType.NORMAL -> MapType.SATELLITE
                            MapType.SATELLITE -> MapType.HYBRID
                            else -> MapType.NORMAL
                        }
                    },
                    onCenterBlueDot = {
                        val blueDotTarget = if (uiState.isMockActive) {
                            targetLatLng
                        } else {
                            realLatLng ?: targetLatLng
                        }
                        coroutineScope.launch {
                            cameraPositionState.animate(
                                CameraUpdateFactory.newLatLngZoom(blueDotTarget, 16f)
                            )
                        }
                    },
                    modifier = Modifier.align(Alignment.TopEnd)
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            RaisedCenterOnOffPill(
                isActive = uiState.isMockActive,
                onCheckedChange = handleSwitchToggle
            )

            FeatureIconDock(
                selectedFeature = selectedFeature,
                safeModeEnabled = uiState.safeModeEnabled,
                privacyHideRealLocation = uiState.privacyHideRealLocation,
                needsDeviceSetup = !uiState.hasLocationPermission ||
                    !uiState.hasBackgroundLocationPermission ||
                    !uiState.hasOverlayPermission ||
                    !uiState.hasNotificationPermission ||
                    (!uiState.isDeviceRooted && !uiState.isMockAppSelected) ||
                    !uiState.isAutoTimeEnabled,
                onSelectFeature = { feature ->
                    viewModel.setSearchBarOpen(false)
                    selectedFeature = if (selectedFeature == feature) null else feature
                }
            )
        }
    }

    if (uiState.showGuardPopupDialog) {
        GuardDetectionPopupDialog(
            guardTrusted = uiState.guardTrusted,
            fakeGpsDetected = uiState.fakeGpsDetected,
            timeTamperDetected = uiState.timeTamperDetected,
            rootDetected = uiState.rootTamperDetected,
            nonRootMockDetected = uiState.nonRootMockDetected,
            logs = uiState.guardExceptionLogs,
            onScanAgain = { viewModel.runManualGuardScan(openPopup = true) },
            onDismiss = viewModel::dismissGuardPopupDialog
        )
    }

    uiState.searchDestinationResult?.let { destination ->
        SearchDestinationBoxDialog(
            result = destination,
            onPlayMock = { selected ->
                viewModel.applySearchDestination(selected)
                handleSwitchToggle(true)
            },
            onDismiss = viewModel::dismissSearchDestinationResult
        )
    }

    if (selectedFeature != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { selectedFeature = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            contentWindowInsets = { WindowInsets.navigationBars }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (selectedFeature) {
                    MockFeatureTab.COORDINATES -> {
                        CoordinatesAndTelemetryCard(
                            latitude = uiState.latitudeInput,
                            longitude = uiState.longitudeInput,
                            rtkMode = uiState.rtkMode,
                            hasRealGps = !uiState.isMockActive && !uiState.privacyHideRealLocation && realLatLng != null,
                            onLatitudeChange = viewModel::onLatitudeChanged,
                            onLongitudeChange = viewModel::onLongitudeChanged,
                            onNormalizeCoordinates = viewModel::normalizeCoordinateInputs,
                            onRtkModeSelect = viewModel::onRtkModeSelected,
                            onUseRealGps = {
                                if (viewModel.useRealGpsAsTarget() && hasValidMapsKey) {
                                    realLatLng?.let { real ->
                                        coroutineScope.launch {
                                            cameraPositionState.animate(
                                                CameraUpdateFactory.newLatLngZoom(real, 16f)
                                            )
                                        }
                                    }
                                }
                            }
                        )
                    }
                    MockFeatureTab.SAFE_MODE -> {
                        SafeModeCard(
                            isMockActive = uiState.isMockActive,
                            safeModeEnabled = uiState.safeModeEnabled,
                            randomCoordinatesEnabled = uiState.randomCoordinatesEnabled,
                            safeAccuracyInput = uiState.safeAccuracyInput,
                            safeBearingInput = uiState.safeBearingInput,
                            safeAltitudeInput = uiState.safeAltitudeInput,
                            safeRefreshInput = uiState.safeRefreshInput,
                            onSafeAccuracyChange = viewModel::onSafeAccuracyChanged,
                            onSafeBearingChange = viewModel::onSafeBearingChanged,
                            onSafeAltitudeChange = viewModel::onSafeAltitudeChanged,
                            onSafeRefreshChange = viewModel::onSafeRefreshChanged,
                            onSafeFieldFocusChange = viewModel::onSafeFieldFocusChanged,
                            onToggleSafeMode = viewModel::setSafeModeEnabled,
                            onToggleRandomCoordinates = viewModel::setRandomCoordinatesEnabled
                        )
                    }
                    MockFeatureTab.PRIVACY -> {
                        PrivacyShieldCard(
                            privacyHideRealLocation = uiState.privacyHideRealLocation,
                            isMockActive = uiState.isMockActive,
                            onTogglePrivacyHideReal = viewModel::setPrivacyHideRealLocation,
                            onWipeTraces = viewModel::wipeLocationTraces
                        )
                    }
                    MockFeatureTab.DEVICE -> {
                        EnvironmentStatusCard(
                            hasLocationPermission = uiState.hasLocationPermission,
                            hasBackgroundLocationPermission = uiState.hasBackgroundLocationPermission,
                            hasOverlayPermission = uiState.hasOverlayPermission,
                            hasNotificationPermission = uiState.hasNotificationPermission,
                            isMockAppSelected = uiState.isMockAppSelected,
                            isDeviceRooted = uiState.isDeviceRooted,
                            isAutoTimeEnabled = uiState.isAutoTimeEnabled,
                            onRequestPermission = {
                                permissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            },
                            onRequestBackgroundPermission = {
                                if (!uiState.hasLocationPermission) {
                                    permissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                                    backgroundLocationLauncher.launch(
                                        Manifest.permission.ACCESS_BACKGROUND_LOCATION
                                    )
                                }
                            },
                            onRequestOverlayPermission = {
                                try {
                                    overlaySettingsLauncher.launch(
                                        Intent(
                                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                            "package:${context.packageName}".toUri()
                                        )
                                    )
                                } catch (_: Exception) {
                                    try {
                                        context.startActivity(Intent(Settings.ACTION_SETTINGS))
                                    } catch (_: Exception) {
                                    }
                                }
                            },
                            onRequestNotificationPermission = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notificationPermissionLauncher.launch(
                                        Manifest.permission.POST_NOTIFICATIONS
                                    )
                                }
                            },
                            onOpenDevOptions = {
                                try {
                                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                                } catch (_: Exception) {
                                    try {
                                        context.startActivity(Intent(Settings.ACTION_SETTINGS))
                                    } catch (_: Exception) {
                                    }
                                }
                            },
                            onOpenDateSettings = {
                                try {
                                    context.startActivity(Intent(Settings.ACTION_DATE_SETTINGS))
                                } catch (_: Exception) {
                                    try {
                                        context.startActivity(Intent(Settings.ACTION_SETTINGS))
                                    } catch (_: Exception) {
                                    }
                                }
                            }
                        )
                    }
                    null -> Unit
                }
            }
        }
    }
}

@Composable
private fun ErrorBanner(message: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
        }
    }
}

@Composable
private fun EnvironmentStatusCard(
    hasLocationPermission: Boolean,
    hasBackgroundLocationPermission: Boolean,
    hasOverlayPermission: Boolean,
    hasNotificationPermission: Boolean,
    isMockAppSelected: Boolean,
    isDeviceRooted: Boolean,
    isAutoTimeEnabled: Boolean,
    onRequestPermission: () -> Unit,
    onRequestBackgroundPermission: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenDevOptions: () -> Unit,
    onOpenDateSettings: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.label_environment),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            StatusRow(
                icon = Icons.Filled.MyLocation,
                label = stringResource(
                    if (hasLocationPermission) R.string.env_permission_ok else R.string.env_permission_missing
                ),
                isPositive = hasLocationPermission
            )

            StatusRow(
                icon = Icons.Filled.LocationSearching,
                label = stringResource(
                    if (hasBackgroundLocationPermission) {
                        R.string.env_background_location_ok
                    } else {
                        R.string.env_background_location_missing
                    }
                ),
                isPositive = hasBackgroundLocationPermission
            )

            StatusRow(
                icon = Icons.Filled.Layers,
                label = stringResource(
                    if (hasOverlayPermission) R.string.env_overlay_ok else R.string.env_overlay_missing
                ),
                isPositive = hasOverlayPermission
            )

            StatusRow(
                icon = Icons.Filled.NotificationsActive,
                label = stringResource(
                    if (hasNotificationPermission) R.string.env_notification_ok else R.string.env_notification_missing
                ),
                isPositive = hasNotificationPermission
            )

            StatusRow(
                icon = Icons.Outlined.DeveloperMode,
                label = stringResource(
                    if (isMockAppSelected) R.string.env_dev_options_ok else R.string.env_dev_options_missing
                ),
                isPositive = isMockAppSelected
            )

            StatusRow(
                icon = Icons.Filled.AccessTime,
                label = stringResource(
                    if (isAutoTimeEnabled) R.string.env_auto_time_ok else R.string.env_auto_time_manual
                ),
                isPositive = isAutoTimeEnabled
            )

            StatusRow(
                icon = Icons.Filled.Security,
                label = stringResource(
                    if (isDeviceRooted) R.string.env_root_detected else R.string.env_root_not_detected
                ),
                isPositive = isDeviceRooted
            )

            if (!hasLocationPermission) {
                FilledTonalButton(
                    onClick = onRequestPermission,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("grant_permission_button"),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                        contentColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Text(stringResource(R.string.action_grant_permission))
                }
            }

            if (!hasBackgroundLocationPermission) {
                FilledTonalButton(
                    onClick = onRequestBackgroundPermission,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("grant_background_location_button"),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                        contentColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Text(stringResource(R.string.action_grant_background_location))
                }
            }

            if (!hasOverlayPermission) {
                FilledTonalButton(
                    onClick = onRequestOverlayPermission,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("grant_overlay_button"),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                ) {
                    Text(stringResource(R.string.action_grant_overlay))
                }
            }

            if (!hasNotificationPermission) {
                FilledTonalButton(
                    onClick = onRequestNotificationPermission,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("grant_notification_button"),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                ) {
                    Text(stringResource(R.string.action_grant_notification))
                }
            }

            if (!isMockAppSelected) {
                FilledTonalButton(
                    onClick = onOpenDevOptions,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("open_dev_options_button"),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.action_open_dev_options),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (!isAutoTimeEnabled) {
                FilledTonalButton(
                    onClick = onOpenDateSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("open_date_settings_button"),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                ) {
                    Icon(
                        imageVector = Icons.Filled.AccessTime,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.action_open_date_settings),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusRow(
    icon: ImageVector,
    label: String,
    isPositive: Boolean
) {
    val tint = if (isPositive) {
        MaterialTheme.colorScheme.secondary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        if (isPositive) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun CoordinatesAndTelemetryCard(
    latitude: String,
    longitude: String,
    rtkMode: MockBypassHelper.RtkMode,
    hasRealGps: Boolean,
    onLatitudeChange: (String) -> Unit,
    onLongitudeChange: (String) -> Unit,
    onNormalizeCoordinates: () -> Unit,
    onRtkModeSelect: (MockBypassHelper.RtkMode) -> Unit,
    onUseRealGps: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    val isLatInvalid = !MockLocationViewModel.isValidMandatoryDecimal(latitude, -90.0, 90.0)
    val isLngInvalid = !MockLocationViewModel.isValidMandatoryDecimal(longitude, -180.0, 180.0)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.SatelliteAlt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(R.string.label_coordinates),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = latitude,
                    onValueChange = onLatitudeChange,
                    label = { Text(stringResource(R.string.label_latitude)) },
                    isError = isLatInvalid,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.labelMedium,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = { onNormalizeCoordinates() },
                        onDone = {
                            onNormalizeCoordinates()
                            focusManager.clearFocus()
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .onFocusChanged { if (!it.isFocused) onNormalizeCoordinates() }
                        .testTag("latitude_input")
                )
                OutlinedTextField(
                    value = longitude,
                    onValueChange = onLongitudeChange,
                    label = { Text(stringResource(R.string.label_longitude)) },
                    isError = isLngInvalid,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.labelMedium,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            onNormalizeCoordinates()
                            focusManager.clearFocus()
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .onFocusChanged { if (!it.isFocused) onNormalizeCoordinates() }
                        .testTag("longitude_input")
                )
            }

            if (hasRealGps) {
                FilledTonalButton(
                    onClick = onUseRealGps,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("use_real_gps_button"),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                ) {
                    Icon(
                        imageVector = Icons.Filled.MyLocation,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.action_use_real_gps),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.label_rtk_mode),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MockBypassHelper.RtkMode.entries.forEach { mode ->
                        val selected = mode == rtkMode
                        FilterChip(
                            selected = selected,
                            onClick = { onRtkModeSelect(mode) },
                            label = {
                                Text(
                                    text = mode.name.replace('_', ' '),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            },
                            modifier = Modifier.testTag("rtk_chip_${mode.name.lowercase()}"),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                                selectedLabelColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                }
            }
        }
    }
}

private fun isMapsApiKeyReady(context: Context): Boolean {
    val buildKey = runCatching { BuildConfig.MAP_API_KEY }.getOrNull().orEmpty().trim()
    if (buildKey.isNotEmpty() && buildKey != "YOUR_GOOGLE_MAPS_API_KEY" && !buildKey.startsWith("\${")) {
        return true
    }
    return try {
        val appInfo = context.packageManager.getApplicationInfo(
            context.packageName,
            PackageManager.GET_META_DATA
        )
        val manifestKey = appInfo.metaData?.getString("com.google.android.geo.API_KEY")?.trim().orEmpty()
        manifestKey.isNotEmpty() &&
            manifestKey != "YOUR_GOOGLE_MAPS_API_KEY" &&
            !manifestKey.startsWith("\${")
    } catch (_: Exception) {
        false
    }
}

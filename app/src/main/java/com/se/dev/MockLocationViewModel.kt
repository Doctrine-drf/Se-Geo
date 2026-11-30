package com.se.dev

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

data class PlaceSearchResult(
    val name: String,
    val address: String,
    val latitude: Double,
    val longitude: Double
)

data class HookPopupNotification(
    val id: Long,
    val isSafe: Boolean,
    val detail: String? = null
)

data class MockLocationUiState(
    val isMockActive: Boolean = false,
    val hasLocationPermission: Boolean = false,
    val hasBackgroundLocationPermission: Boolean = false,
    val hasOverlayPermission: Boolean = false,
    val hasNotificationPermission: Boolean = true,
    val isMockAppSelected: Boolean = false,
    val isDeviceRooted: Boolean = false,
    val isAutoTimeEnabled: Boolean = true,
    val latitudeInput: String = "-6.1753920",
    val longitudeInput: String = "106.8271530",
    val targetLat: Double = -6.1753920,
    val targetLng: Double = 106.8271530,
    val topCardAddress: String = "",
    val selectedPinLat: Double? = null,
    val selectedPinLng: Double? = null,
    val realGpsLat: Double? = null,
    val realGpsLng: Double? = null,
    val rtkMode: MockBypassHelper.RtkMode = MockBypassHelper.RtkMode.RTK_FIX,
    val safeModeEnabled: Boolean = false,
    val safeAccuracyInput: String = "",
    val safeBearingInput: String = "",
    val safeAltitudeInput: String = "",
    val safeRefreshInput: String = "",
    val randomCoordinatesEnabled: Boolean = false,
    val privacyHideRealLocation: Boolean = false,
    val liveSpeedMps: Float = 0f,
    val liveAccuracyMeters: Float = 0f,
    val liveBearingDegrees: Float = 0f,
    val liveAltitudeMeters: Double = 0.0,
    val liveRefreshIntervalMs: Long = 1000L,
    val pushCount: Long = 0L,
    val fusedActive: Boolean = false,
    val gpsActive: Boolean = false,
    val networkActive: Boolean = false,
    val localSanitizedClean: Boolean = true,
    val guardTrusted: Boolean = true,
    val isHookSafe: Boolean = true,
    val fakeGpsDetected: Boolean = false,
    val timeTamperDetected: Boolean = false,
    val rootTamperDetected: Boolean = false,
    val nonRootMockDetected: Boolean = false,
    val guardExceptionLogs: List<GuardLogEntry> = emptyList(),
    val showGuardPopupDialog: Boolean = false,
    val hookPopup: HookPopupNotification? = null,
    val isSearchBarOpen: Boolean = false,
    val searchQuery: String = "",
    val isSearchingPlace: Boolean = false,
    val searchError: String? = null,
    val searchDestinationResult: PlaceSearchResult? = null,
    val cameraCenterTarget: Pair<Double, Double>? = null,
    val cameraCenterRequestId: Long = 0L,
    val errorMessage: String? = null
)

class MockLocationViewModel(application: Application) : AndroidViewModel(application) {

    private val fusedLocationClient = LocationServices.getFusedLocationProviderClient(application)

    private val mockBypassHelper = MockBypassHelper(
        application,
        fusedLocationClient
    )

    private val locationGuard = MockLocationGuard(application, mockBypassHelper)
    private val hookSession = HookSession()
    private val popupSeq = AtomicLong(1L)

    private val _uiState = MutableStateFlow(MockLocationUiState())
    val uiState: StateFlow<MockLocationUiState> = _uiState.asStateFlow()

    companion object {
        private val MANDATORY_DECIMAL_REGEX = Regex("^-?\\d+\\.\\d+$")

        fun round7(value: Double): Double =
            Math.round(value * 10_000_000.0) / 10_000_000.0

        fun format7(value: Double): String =
            String.format(Locale.US, "%.7f", round7(value))

        fun parseMandatoryDecimalCoord(raw: String, min: Double, max: Double): Double? {
            val normalized = raw.trim().replace(',', '.')
            if (!MANDATORY_DECIMAL_REGEX.matches(normalized)) return null
            val parsed = normalized.toDoubleOrNull() ?: return null
            if (!parsed.isFinite() || parsed !in min..max) return null
            return round7(parsed)
        }

        fun isValidMandatoryDecimal(raw: String, min: Double, max: Double): Boolean =
            parseMandatoryDecimalCoord(raw, min, max) != null

        fun computeOffsetMeters(
            anchorLat: Double,
            anchorLng: Double,
            angleRad: Double,
            radiusMeters: Double
        ): Pair<Double, Double> {
            val dNorth = radiusMeters * cos(angleRad)
            val dEast = radiusMeters * sin(angleRad)
            val nextLat = round7((anchorLat + dNorth / 111_320.0).coerceIn(-89.9999999, 89.9999999))
            val cosLat = cos(Math.toRadians(anchorLat)).coerceAtLeast(0.1)
            val nextLng = round7((anchorLng + dEast / (111_320.0 * cosLat)).coerceIn(-179.9999999, 179.9999999))
            return nextLat to nextLng
        }

        fun computeRandom1mOffset(
            anchorLat: Double,
            anchorLng: Double,
            angleRad: Double,
            radiusFactor: Double = Random.nextDouble()
        ): Pair<Double, Double> {
            val radiusMeters = (0.35 + radiusFactor.coerceIn(0.0, 1.0) * 0.65).coerceIn(0.0, 1.0)
            return computeOffsetMeters(anchorLat, anchorLng, angleRad, radiusMeters)
        }

        fun distanceMetersBetween(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
            val dNorth = (lat2 - lat1) * 111_320.0
            val cosLat = cos(Math.toRadians((lat1 + lat2) * 0.5)).coerceAtLeast(0.1)
            val dEast = (lng2 - lng1) * 111_320.0 * cosLat
            return hypot(dNorth, dEast)
        }

        fun parseOptionalDecimal(raw: String, min: Double, max: Double): Double? {
            val normalized = raw.trim().replace(',', '.')
            if (normalized.isEmpty() || normalized == "-" || normalized == "." || normalized == "-.") {
                return null
            }
            val parsed = normalized.toDoubleOrNull() ?: return null
            if (!parsed.isFinite()) return null
            return parsed.coerceIn(min, max)
        }

        fun normalizeDecimalFilter(raw: String, allowNegative: Boolean): String {
            val sb = StringBuilder()
            var hasSeparator = false
            raw.forEachIndexed { index, ch ->
                when {
                    ch.isDigit() -> sb.append(ch)
                    (ch == '.' || ch == ',') && !hasSeparator -> {
                        sb.append('.')
                        hasSeparator = true
                    }
                    ch == '-' && allowNegative && index == 0 -> sb.append('-')
                }
            }
            return sb.toString()
        }

        fun formatSafeFieldDecimal(value: Double, decimals: Int): String =
            String.format(Locale.US, "%.${decimals}f", if (value.isFinite()) value else 0.0)

        fun bearingBetweenDegrees(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Float {
            val dNorth = (lat2 - lat1) * 111_320.0
            val cosLat = cos(Math.toRadians((lat1 + lat2) * 0.5)).coerceAtLeast(0.1)
            val dEast = (lng2 - lng1) * 111_320.0 * cosLat
            val deg = Math.toDegrees(atan2(dEast, dNorth))
            return (((deg % 360.0) + 360.0) % 360.0).toFloat()
        }
    }

    @Volatile
    private var userAnchorLat: Double = -6.1753920

    @Volatile
    private var userAnchorLng: Double = 106.8271530

    @Volatile
    private var realDeviceAccuracyMeters: Float? = null

    @Volatile
    private var realDeviceBearingDegrees: Float? = null

    @Volatile
    private var realDeviceAltitudeMeters: Double? = null

    @Volatile
    private var safeAccuracyManual: Boolean = false

    @Volatile
    private var safeBearingManual: Boolean = false

    @Volatile
    private var safeAltitudeManual: Boolean = false

    @Volatile
    private var safeRefreshManual: Boolean = false

    @Volatile
    private var focusedSafeField: String? = null

    @Volatile
    private var forceCoordTickReset: Boolean = false

    private var auditJob: Job? = null
    private var periodicValidationJob: Job? = null
    private var pushJob: Job? = null
    private var stopJob: Job? = null
    private var popupDismissJob: Job? = null
    private var reverseGeocodeJob: Job? = null
    private var realLocationCallback: LocationCallback? = null

    @Volatile
    private var lastGeocodedLat: Double? = null

    @Volatile
    private var lastGeocodedLng: Double? = null

    @Volatile
    private var lastPeriodicHookSafe: Boolean? = null

    @Volatile
    private var lastGuardDetectedPopupShown: Boolean = false

    init {
        viewModelScope.launch(Dispatchers.IO) {
            AppStorageStealthManager.maskAndHidePackageExternalData(getApplication())
        }
        registerDefaultHooks()
        refreshEnvironmentStatus()
        startPeriodicEnvironmentValidation()
        requestTopCardAddress(userAnchorLat, userAnchorLng, force = true)
    }

    private fun registerDefaultHooks() {
        hookSession.hooks.onPreToolUse(
            handler = { payload ->
                val rawLat = (payload.input["latitude"] as? Double) ?: 0.0
                val rawLng = (payload.input["longitude"] as? Double) ?: 0.0
                val rawAlt = (payload.input["altitude"] as? Double) ?: 40.0
                val rawBearing = (payload.input["bearing"] as? Float) ?: 0f
                val safeMode = (payload.input["safeMode"] as? Boolean) ?: false
                val manualSafeAccuracy = (payload.input["manualSafeAccuracy"] as? Boolean) ?: false
                val rawAcc = (payload.input["accuracy"] as? Float) ?: 1.5f

                val clampedLat = round7(rawLat.coerceIn(-89.9999999, 89.9999999))
                val clampedLng = round7(rawLng.coerceIn(-179.9999999, 179.9999999))
                val clampedAlt = rawAlt.coerceIn(-500.0, 20000.0)
                val normalizedBearing = ((rawBearing % 360f) + 360f) % 360f
                val clampedAcc = if (safeMode && !manualSafeAccuracy) {
                    1.0f
                } else {
                    rawAcc.coerceIn(0.01f, 500.0f)
                }

                rewriteInput(
                    mapOf(
                        "latitude" to clampedLat,
                        "longitude" to clampedLng,
                        "altitude" to clampedAlt,
                        "bearing" to normalizedBearing,
                        "accuracy" to clampedAcc
                    )
                )
            },
            match = matchTool("push_location"),
            effects = setOf(HookEffect.REWRITE_INPUT),
            name = "GeoClampRewriteHook"
        )

        hookSession.hooks.onPreToolUse(
            handler = {
                val report = locationGuard.auditAndReject(isUserMockSessionActive = true)
                if (report.timeTamperDetected) {
                    rejectInput("Ditolak oleh TimeTamper PreToolUse Guard")
                } else {
                    allowInput("Guard PreToolUse lulus")
                }
            },
            match = matchTool("push_location"),
            effects = setOf(HookEffect.ALLOW, HookEffect.REJECT),
            name = "TimeTamperPolicyHook"
        )
    }

    fun refreshEnvironmentStatus() {
        val context = getApplication<Application>()
        val fineGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val foregroundGranted = fineGranted || coarseGranted

        val backgroundGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            foregroundGranted
        }

        val overlayGranted = Settings.canDrawOverlays(context)

        val notificationGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val devSelected = MockBypassHelper.isMockLocationSelectedInDevOptions(context)
        val autoTimeEnabled = locationGuard.isAutoTimeEnabled()
        val currentState = _uiState.value
        val sessionActive = currentState.isMockActive

        if (foregroundGranted && !sessionActive && !currentState.privacyHideRealLocation) {
            startRealGpsTracking(snapCameraToReal = false)
        } else if (sessionActive || currentState.privacyHideRealLocation) {
            stopRealGpsTracking()
        }

        auditJob?.cancel()
        auditJob = viewModelScope.launch {
            stopJob?.join()
            val latestSessionActive = _uiState.value.isMockActive
            val latestDevSelected = MockBypassHelper.isMockLocationSelectedInDevOptions(context)
            val (rooted, report) = withContext(Dispatchers.IO) {
                val isRooted = mockBypassHelper.isDeviceRooted()
                val audit = locationGuard.auditAndReject(isUserMockSessionActive = latestSessionActive)
                isRooted to audit
            }
            val newEntries = locationGuard.toLogEntries(report.exceptions)
            val envMockPermitted = !latestSessionActive || rooted || latestDevSelected
            val computedHookSafe = report.isTrusted && envMockPermitted
            val detectedNow = !report.isTrusted ||
                report.fakeGpsDetected ||
                report.timeTamperDetected ||
                report.rootDetected ||
                report.nonRootMockAttemptDetected
            val shouldOpenGuardPopup = detectedNow && !lastGuardDetectedPopupShown
            lastGuardDetectedPopupShown = detectedNow
            _uiState.update { state ->
                val combinedLogs = (newEntries + state.guardExceptionLogs).take(30)
                state.copy(
                    hasLocationPermission = foregroundGranted,
                    hasBackgroundLocationPermission = backgroundGranted,
                    hasOverlayPermission = overlayGranted,
                    hasNotificationPermission = notificationGranted,
                    isMockAppSelected = latestDevSelected,
                    isDeviceRooted = rooted,
                    isAutoTimeEnabled = autoTimeEnabled,
                    guardTrusted = report.isTrusted,
                    isHookSafe = computedHookSafe,
                    fakeGpsDetected = report.fakeGpsDetected,
                    timeTamperDetected = report.timeTamperDetected,
                    rootTamperDetected = report.rootDetected,
                    nonRootMockDetected = report.nonRootMockAttemptDetected,
                    guardExceptionLogs = combinedLogs,
                    showGuardPopupDialog = state.showGuardPopupDialog || shouldOpenGuardPopup
                )
            }
            if (lastPeriodicHookSafe != null && lastPeriodicHookSafe != computedHookSafe) {
                emitHookPopup(
                    isSafe = computedHookSafe,
                    detail = if (computedHookSafe) null else report.exceptions.firstOrNull()?.message
                )
            }
            lastPeriodicHookSafe = computedHookSafe
        }
    }

    private fun startPeriodicEnvironmentValidation() {
        periodicValidationJob?.cancel()
        periodicValidationJob = viewModelScope.launch {
            while (isActive) {
                delay(4000L)
                val context = getApplication<Application>()
                val currentState = _uiState.value
                val devSelected = MockBypassHelper.isMockLocationSelectedInDevOptions(context)
                val autoTimeEnabled = locationGuard.isAutoTimeEnabled()

                val isPushRunning = pushJob?.isActive == true
                if (isPushRunning) {
                    val isRooted = currentState.isDeviceRooted ||
                        withContext(Dispatchers.IO) { mockBypassHelper.isDeviceRooted() }
                    val providersHealthy = currentState.pushCount == 0L ||
                        currentState.fusedActive ||
                        currentState.gpsActive ||
                        currentState.networkActive
                    val envMockPermitted = isRooted || devSelected
                    val computedSafe = currentState.guardTrusted && providersHealthy && envMockPermitted
                    _uiState.update { cur ->
                        cur.copy(
                            isMockAppSelected = devSelected,
                            isDeviceRooted = isRooted,
                            isAutoTimeEnabled = autoTimeEnabled,
                            isHookSafe = computedSafe
                        )
                    }
                    if (lastPeriodicHookSafe != null && lastPeriodicHookSafe != computedSafe) {
                        emitHookPopup(isSafe = computedSafe)
                    }
                    lastPeriodicHookSafe = computedSafe
                } else {
                    stopJob?.join()
                    val latestState = _uiState.value
                    val latestSessionActive = latestState.isMockActive
                    val latestDevSelected = MockBypassHelper.isMockLocationSelectedInDevOptions(context)
                    val (rooted, report, hookOutcome) = withContext(Dispatchers.IO) {
                        val isRooted = mockBypassHelper.isDeviceRooted()
                        val audit = locationGuard.auditAndReject(isUserMockSessionActive = latestSessionActive)
                        val outcome = hookSession.dispatchPreToolUse(
                            toolName = "push_location",
                            initialInput = mapOf(
                                "latitude" to latestState.targetLat,
                                "longitude" to latestState.targetLng,
                                "altitude" to latestState.liveAltitudeMeters,
                                "bearing" to latestState.liveBearingDegrees,
                                "accuracy" to latestState.liveAccuracyMeters,
                                "safeMode" to (latestState.safeModeEnabled && latestState.isMockActive),
                                "manualSafeAccuracy" to (latestState.safeModeEnabled && latestState.isMockActive &&
                                    parseOptionalDecimal(latestState.safeAccuracyInput, 0.01, 500.0) != null)
                            )
                        )
                        Triple(isRooted, audit, outcome)
                    }
                    val computedSafe = hookOutcome.allowed && report.isTrusted &&
                        (!latestSessionActive || rooted || latestDevSelected)
                    val detectedNow = !report.isTrusted ||
                        report.fakeGpsDetected ||
                        report.timeTamperDetected ||
                        report.rootDetected ||
                        report.nonRootMockAttemptDetected
                    val shouldOpenGuardPopup = detectedNow && !lastGuardDetectedPopupShown
                    lastGuardDetectedPopupShown = detectedNow
                    val newEntries = locationGuard.toLogEntries(report.exceptions)
                    _uiState.update { cur ->
                        cur.copy(
                            isMockAppSelected = latestDevSelected,
                            isDeviceRooted = rooted,
                            isAutoTimeEnabled = autoTimeEnabled,
                            guardTrusted = report.isTrusted,
                            isHookSafe = computedSafe,
                            fakeGpsDetected = report.fakeGpsDetected,
                            timeTamperDetected = report.timeTamperDetected,
                            rootTamperDetected = report.rootDetected,
                            nonRootMockDetected = report.nonRootMockAttemptDetected,
                            guardExceptionLogs = if (newEntries.isNotEmpty()) {
                                (newEntries + cur.guardExceptionLogs).take(30)
                            } else {
                                cur.guardExceptionLogs
                            },
                            showGuardPopupDialog = cur.showGuardPopupDialog || shouldOpenGuardPopup
                        )
                    }
                    if (lastPeriodicHookSafe != null && lastPeriodicHookSafe != computedSafe) {
                        emitHookPopup(
                            isSafe = computedSafe,
                            detail = if (computedSafe) null else (hookOutcome.rejectionReason ?: report.exceptions.firstOrNull()?.message)
                        )
                    }
                    lastPeriodicHookSafe = computedSafe
                }
            }
        }
    }

    fun onMockGuardIndicatorClicked() {
        runManualGuardScan(openPopup = true)
    }

    fun dismissGuardPopupDialog() {
        _uiState.update { it.copy(showGuardPopupDialog = false) }
    }

    fun runManualGuardScan(openPopup: Boolean = false) {
        val state = _uiState.value
        val sessionActive = state.isMockActive
        viewModelScope.launch {
            val report = withContext(Dispatchers.IO) {
                locationGuard.auditAndReject(isUserMockSessionActive = sessionActive)
            }
            val hookOutcome = hookSession.dispatchPreToolUse(
                toolName = "push_location",
                initialInput = mapOf(
                    "latitude" to state.targetLat,
                    "longitude" to state.targetLng,
                    "altitude" to state.liveAltitudeMeters,
                    "bearing" to state.liveBearingDegrees,
                    "accuracy" to state.liveAccuracyMeters,
                    "safeMode" to (state.safeModeEnabled && state.isMockActive),
                    "manualSafeAccuracy" to (state.safeModeEnabled && state.isMockActive &&
                        parseOptionalDecimal(state.safeAccuracyInput, 0.01, 500.0) != null)
                )
            )
            val newEntries = locationGuard.toLogEntries(report.exceptions)
            val devSelected = MockBypassHelper.isMockLocationSelectedInDevOptions(getApplication())
            val isSafe = hookOutcome.allowed && report.isTrusted &&
                (!sessionActive || state.isDeviceRooted || devSelected)
            val detectedNow = !report.isTrusted ||
                report.fakeGpsDetected ||
                report.timeTamperDetected ||
                report.rootDetected ||
                report.nonRootMockAttemptDetected
            lastGuardDetectedPopupShown = detectedNow
            lastPeriodicHookSafe = isSafe
            _uiState.update { cur ->
                cur.copy(
                    isMockAppSelected = devSelected,
                    guardTrusted = report.isTrusted,
                    isHookSafe = isSafe,
                    fakeGpsDetected = report.fakeGpsDetected,
                    timeTamperDetected = report.timeTamperDetected,
                    rootTamperDetected = report.rootDetected,
                    nonRootMockDetected = report.nonRootMockAttemptDetected,
                    guardExceptionLogs = (newEntries + cur.guardExceptionLogs).take(30),
                    showGuardPopupDialog = openPopup || detectedNow || cur.showGuardPopupDialog
                )
            }
            emitHookPopup(
                isSafe = isSafe,
                detail = if (isSafe) null else (hookOutcome.rejectionReason ?: report.exceptions.firstOrNull()?.message)
            )
        }
    }

    fun clearGuardLogs() {
        _uiState.update { it.copy(guardExceptionLogs = emptyList()) }
    }

    fun dismissHookPopup() {
        popupDismissJob?.cancel()
        _uiState.update { it.copy(hookPopup = null) }
    }

    private fun emitHookPopup(isSafe: Boolean, detail: String? = null) {
        val popup = HookPopupNotification(
            id = popupSeq.getAndIncrement(),
            isSafe = isSafe,
            detail = detail
        )
        _uiState.update { it.copy(hookPopup = popup) }
        popupDismissJob?.cancel()
        popupDismissJob = viewModelScope.launch {
            delay(3200L)
            _uiState.update { cur ->
                if (cur.hookPopup?.id == popup.id) cur.copy(hookPopup = null) else cur
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startRealGpsTracking(snapCameraToReal: Boolean) {
        val context = getApplication<Application>()
        val fineGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!fineGranted && !coarseGranted) return

        try {
            var snapped = !snapCameraToReal
            val handleRealLocation: (Location?) -> Unit = { location ->
                val curState = _uiState.value
                if (location != null &&
                    !location.isFromMockProviderCompat() &&
                    !curState.isMockActive &&
                    !curState.privacyHideRealLocation
                ) {
                    val lat = round7(location.latitude)
                    val lng = round7(location.longitude)
                    val acc = if (location.hasAccuracy() && location.accuracy.isFinite()) {
                        location.accuracy
                    } else {
                        realDeviceAccuracyMeters
                    }
                    val brg = if (location.hasBearing() && location.bearing.isFinite()) {
                        location.bearing
                    } else {
                        realDeviceBearingDegrees
                    }
                    val alt = if (location.hasAltitude() && location.altitude.isFinite()) {
                        location.altitude
                    } else {
                        realDeviceAltitudeMeters
                    }
                    realDeviceAccuracyMeters = acc
                    realDeviceBearingDegrees = brg
                    realDeviceAltitudeMeters = alt

                    _uiState.update { cur ->
                        val nextReqId = if (!snapped) cur.cameraCenterRequestId + 1L else cur.cameraCenterRequestId
                        val nextTarget = if (!snapped) (lat to lng) else cur.cameraCenterTarget
                        snapped = true
                        cur.copy(
                            realGpsLat = lat,
                            realGpsLng = lng,
                            liveSpeedMps = 0f,
                            liveAccuracyMeters = acc ?: cur.liveAccuracyMeters,
                            liveBearingDegrees = brg ?: cur.liveBearingDegrees,
                            liveAltitudeMeters = alt ?: cur.liveAltitudeMeters,
                            liveRefreshIntervalMs = 1000L,
                            cameraCenterTarget = nextTarget,
                            cameraCenterRequestId = nextReqId
                        )
                    }
                }
            }

            fusedLocationClient.lastLocation.addOnSuccessListener(handleRealLocation)
            val cts = CancellationTokenSource()
            fusedLocationClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token)
                .addOnSuccessListener(handleRealLocation)

            if (realLocationCallback == null) {
                val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2500L)
                    .setMinUpdateIntervalMillis(1200L)
                    .build()
                val callback = object : LocationCallback() {
                    override fun onLocationResult(result: LocationResult) {
                        handleRealLocation(result.lastLocation)
                    }
                }
                realLocationCallback = callback
                fusedLocationClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
            }
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
    }

    private fun stopRealGpsTracking() {
        val callback = realLocationCallback ?: return
        realLocationCallback = null
        try {
            fusedLocationClient.removeLocationUpdates(callback)
        } catch (_: Exception) {
        }
    }

    private fun Location.isFromMockProviderCompat(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            isMock
        } else {
            @Suppress("DEPRECATION")
            isFromMockProvider
        }
    }

    fun onLatitudeChanged(value: String) {
        val parsed = parseMandatoryDecimalCoord(value, -90.0, 90.0)
        if (parsed != null) {
            userAnchorLat = parsed
        }
        _uiState.update {
            it.copy(
                latitudeInput = value,
                targetLat = parsed ?: it.targetLat,
                selectedPinLat = null,
                selectedPinLng = null,
                errorMessage = null
            )
        }
    }

    fun onLongitudeChanged(value: String) {
        val parsed = parseMandatoryDecimalCoord(value, -180.0, 180.0)
        if (parsed != null) {
            userAnchorLng = parsed
        }
        _uiState.update {
            it.copy(
                longitudeInput = value,
                targetLng = parsed ?: it.targetLng,
                selectedPinLat = null,
                selectedPinLng = null,
                errorMessage = null
            )
        }
    }

    fun normalizeCoordinateInputs() {
        var changedTarget: Pair<Double, Double>? = null
        _uiState.update { cur ->
            val parsedLat = parseMandatoryDecimalCoord(cur.latitudeInput, -90.0, 90.0)
            val parsedLng = parseMandatoryDecimalCoord(cur.longitudeInput, -180.0, 180.0)
            if (parsedLat != null) userAnchorLat = parsedLat
            if (parsedLng != null) userAnchorLng = parsedLng
            val nextLat = parsedLat ?: cur.targetLat
            val nextLng = parsedLng ?: cur.targetLng
            if (nextLat != cur.targetLat || nextLng != cur.targetLng) {
                changedTarget = nextLat to nextLng
            }
            cur.copy(
                latitudeInput = parsedLat?.let(::format7) ?: cur.latitudeInput.trim().replace(',', '.'),
                longitudeInput = parsedLng?.let(::format7) ?: cur.longitudeInput.trim().replace(',', '.'),
                targetLat = nextLat,
                targetLng = nextLng
            )
        }
        changedTarget?.let { (lat, lng) -> requestTopCardAddress(lat, lng) }
    }

    fun onMapCoordinateSelected(lat: Double, lng: Double) {
        val clampedLat = round7(lat.coerceIn(-89.9999999, 89.9999999))
        val clampedLng = round7(lng.coerceIn(-179.9999999, 179.9999999))
        _uiState.update {
            it.copy(
                latitudeInput = format7(clampedLat),
                longitudeInput = format7(clampedLng),
                selectedPinLat = clampedLat,
                selectedPinLng = clampedLng,
                errorMessage = null
            )
        }
    }

    fun useRealGpsAsTarget(): Boolean {
        if (_uiState.value.privacyHideRealLocation) return false
        val lat = round7((_uiState.value.realGpsLat ?: return false).coerceIn(-89.9999999, 89.9999999))
        val lng = round7((_uiState.value.realGpsLng ?: return false).coerceIn(-179.9999999, 179.9999999))
        userAnchorLat = lat
        userAnchorLng = lng
        _uiState.update {
            it.copy(
                latitudeInput = format7(lat),
                longitudeInput = format7(lng),
                targetLat = lat,
                targetLng = lng,
                selectedPinLat = null,
                selectedPinLng = null,
                errorMessage = null
            )
        }
        requestTopCardAddress(lat, lng, force = true)
        return true
    }

    fun setSearchBarOpen(open: Boolean) {
        _uiState.update {
            it.copy(
                isSearchBarOpen = open,
                searchError = if (open) null else it.searchError
            )
        }
    }

    fun onSearchQueryChanged(query: String) {
        _uiState.update {
            it.copy(
                searchQuery = query,
                searchError = null
            )
        }
    }

    fun dismissSearchDestinationResult() {
        _uiState.update {
            it.copy(
                searchDestinationResult = null,
                selectedPinLat = null,
                selectedPinLng = null
            )
        }
    }

    fun applySearchDestination(result: PlaceSearchResult) {
        val clampedLat = round7(result.latitude.coerceIn(-89.9999999, 89.9999999))
        val clampedLng = round7(result.longitude.coerceIn(-179.9999999, 179.9999999))
        userAnchorLat = clampedLat
        userAnchorLng = clampedLng
        lastGeocodedLat = clampedLat
        lastGeocodedLng = clampedLng
        _uiState.update {
            it.copy(
                latitudeInput = format7(clampedLat),
                longitudeInput = format7(clampedLng),
                targetLat = clampedLat,
                targetLng = clampedLng,
                topCardAddress = result.address.ifBlank { result.name },
                selectedPinLat = null,
                selectedPinLng = null,
                searchDestinationResult = null,
                isSearchBarOpen = false,
                cameraCenterTarget = clampedLat to clampedLng,
                cameraCenterRequestId = it.cameraCenterRequestId + 1L,
                errorMessage = null
            )
        }
    }

    fun searchDestination(notFoundMessage: String) {
        val rawQuery = _uiState.value.searchQuery.trim()
        if (rawQuery.isEmpty()) return

        _uiState.update {
            it.copy(
                isSearchingPlace = true,
                searchError = null
            )
        }

        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                resolvePlaceByNameOrAddress(rawQuery)
            }
            if (result != null) {
                val previewLat = round7(result.latitude.coerceIn(-89.9999999, 89.9999999))
                val previewLng = round7(result.longitude.coerceIn(-179.9999999, 179.9999999))
                _uiState.update {
                    it.copy(
                        isSearchingPlace = false,
                        isSearchBarOpen = false,
                        searchError = null,
                        searchDestinationResult = result,
                        selectedPinLat = previewLat,
                        selectedPinLng = previewLng,
                        cameraCenterTarget = previewLat to previewLng,
                        cameraCenterRequestId = it.cameraCenterRequestId + 1L
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isSearchingPlace = false,
                        searchError = notFoundMessage,
                        searchDestinationResult = null
                    )
                }
            }
        }
    }

    private suspend fun resolvePlaceByNameOrAddress(query: String): PlaceSearchResult? {
        val context = getApplication<Application>()
        if (Geocoder.isPresent()) {
            val geocoderResult = queryAndroidGeocoder(context, query)
            if (geocoderResult != null) return geocoderResult
        }
        return queryNominatimPlace(query)
    }

    private suspend fun queryAndroidGeocoder(context: Context, query: String): PlaceSearchResult? {
        val geocoder = Geocoder(context, Locale.getDefault())
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            suspendCancellableCoroutine { cont ->
                try {
                    geocoder.getFromLocationName(
                        query,
                        3,
                        object : Geocoder.GeocodeListener {
                            override fun onGeocode(addresses: MutableList<Address>) {
                                if (cont.isActive) {
                                    cont.resume(addresses.firstOrNull()?.toPlaceResult(query))
                                }
                            }

                            override fun onError(errorMessage: String?) {
                                if (cont.isActive) {
                                    cont.resume(null)
                                }
                            }
                        }
                    )
                } catch (_: Exception) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        } else {
            try {
                @Suppress("DEPRECATION")
                geocoder.getFromLocationName(query, 3)?.firstOrNull()?.toPlaceResult(query)
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun Address.toPlaceResult(fallbackQuery: String): PlaceSearchResult? {
        if (!hasLatitude() || !hasLongitude()) return null
        val fullAddress = buildString {
            for (i in 0..maxAddressLineIndex) {
                val line = getAddressLine(i)?.trim()
                if (!line.isNullOrEmpty()) {
                    if (isNotEmpty()) append(", ")
                    append(line)
                }
            }
        }.ifEmpty {
            listOfNotNull(featureName, subLocality, locality, adminArea, countryName)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .joinToString(", ")
                .ifEmpty { fallbackQuery }
        }
        val placeName = featureName?.trim()
            ?.takeIf { it.isNotEmpty() && !it.all(Char::isDigit) }
            ?: subLocality?.trim()?.takeIf { it.isNotEmpty() }
            ?: locality?.trim()?.takeIf { it.isNotEmpty() }
            ?: fullAddress.substringBefore(',').trim().ifEmpty { fallbackQuery }
        return PlaceSearchResult(
            name = placeName,
            address = fullAddress,
            latitude = round7(latitude),
            longitude = round7(longitude)
        )
    }

    private fun queryNominatimPlace(query: String): PlaceSearchResult? {
        var conn: HttpURLConnection? = null
        return try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val url = URL("https://nominatim.openstreetmap.org/search?format=jsonv2&addressdetails=1&limit=1&q=$encoded")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("User-Agent", "GeoMockAndroid/1.0")
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val arr = JSONArray(body)
            if (arr.length() == 0) return null
            val obj = arr.getJSONObject(0)
            val lat = obj.optString("lat").toDoubleOrNull() ?: return null
            val lon = obj.optString("lon").toDoubleOrNull() ?: return null
            val displayName = obj.optString("display_name").trim().ifEmpty { query }
            val rawName = obj.optString("name").trim()
            val resolvedName = rawName.ifEmpty {
                displayName.substringBefore(',').trim().ifEmpty { query }
            }
            PlaceSearchResult(
                name = resolvedName,
                address = displayName,
                latitude = round7(lat),
                longitude = round7(lon)
            )
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun requestTopCardAddress(lat: Double, lng: Double, force: Boolean = false) {
        val prevLat = lastGeocodedLat
        val prevLng = lastGeocodedLng
        if (!force && prevLat != null && prevLng != null &&
            distanceMetersBetween(prevLat, prevLng, lat, lng) < 25.0 &&
            _uiState.value.topCardAddress.isNotBlank()
        ) {
            return
        }
        lastGeocodedLat = lat
        lastGeocodedLng = lng
        reverseGeocodeJob?.cancel()
        reverseGeocodeJob = viewModelScope.launch {
            val resolved = withContext(Dispatchers.IO) {
                resolveAddressFromCoordinates(lat, lng)
            }
            val fallback = getApplication<Application>().getString(R.string.address_unavailable)
            _uiState.update { cur ->
                cur.copy(topCardAddress = resolved?.takeIf { it.isNotBlank() } ?: fallback)
            }
        }
    }

    private suspend fun resolveAddressFromCoordinates(lat: Double, lng: Double): String? {
        val context = getApplication<Application>()
        if (Geocoder.isPresent()) {
            val geoAddress = queryAndroidReverseGeocoder(context, lat, lng)
            if (!geoAddress.isNullOrBlank()) return geoAddress
        }
        return queryNominatimReverse(lat, lng)
    }

    private suspend fun queryAndroidReverseGeocoder(context: Context, lat: Double, lng: Double): String? {
        val geocoder = Geocoder(context, Locale.getDefault())
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            suspendCancellableCoroutine { cont ->
                try {
                    geocoder.getFromLocation(
                        lat,
                        lng,
                        1,
                        object : Geocoder.GeocodeListener {
                            override fun onGeocode(addresses: MutableList<Address>) {
                                if (cont.isActive) {
                                    cont.resume(addresses.firstOrNull()?.toReadableAddress())
                                }
                            }

                            override fun onError(errorMessage: String?) {
                                if (cont.isActive) cont.resume(null)
                            }
                        }
                    )
                } catch (_: Exception) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        } else {
            try {
                @Suppress("DEPRECATION")
                geocoder.getFromLocation(lat, lng, 1)?.firstOrNull()?.toReadableAddress()
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun Address.toReadableAddress(): String? {
        val line = buildString {
            for (i in 0..maxAddressLineIndex) {
                val part = getAddressLine(i)?.trim()
                if (!part.isNullOrEmpty()) {
                    if (isNotEmpty()) append(", ")
                    append(part)
                }
            }
        }
        if (line.isNotEmpty()) return line
        return listOfNotNull(thoroughfare, subLocality, locality, adminArea, countryName)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(", ")
            .ifEmpty { null }
    }

    private fun queryNominatimReverse(lat: Double, lng: Double): String? {
        var conn: HttpURLConnection? = null
        return try {
            val urlStr = String.format(
                Locale.US,
                "https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat=%.7f&lon=%.7f",
                lat,
                lng
            )
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6000
                readTimeout = 6000
                setRequestProperty("User-Agent", "GeoMockAndroid/1.0")
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode !in 200..299) return null
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val obj = org.json.JSONObject(body)
            obj.optString("display_name").trim().ifEmpty { null }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    fun setPrivacyHideRealLocation(enabled: Boolean) {
        if (enabled) {
            stopRealGpsTracking()
            _uiState.update { cur ->
                val base = cur.copy(
                    privacyHideRealLocation = true,
                    realGpsLat = null,
                    realGpsLng = null
                )
                if (!cur.isMockActive) restoreDeviceTelemetryValues(base) else base
            }
        } else {
            _uiState.update { it.copy(privacyHideRealLocation = false) }
            val state = _uiState.value
            if (!state.isMockActive && state.hasLocationPermission) {
                startRealGpsTracking(snapCameraToReal = false)
            }
        }
    }

    fun wipeLocationTraces() {
        hookSession.clearTraces()
        viewModelScope.launch(Dispatchers.IO) {
            AppStorageStealthManager.wipeAllAppTraces(getApplication())
            if (!_uiState.value.isMockActive) {
                mockBypassHelper.stopBypassMock()
            }
        }
        _uiState.update { cur ->
            cur.copy(
                guardExceptionLogs = emptyList(),
                realGpsLat = if (cur.privacyHideRealLocation || cur.isMockActive) null else cur.realGpsLat,
                realGpsLng = if (cur.privacyHideRealLocation || cur.isMockActive) null else cur.realGpsLng
            )
        }
        emitHookPopup(isSafe = true)
    }

    fun onRtkModeSelected(mode: MockBypassHelper.RtkMode) {
        _uiState.update { it.copy(rtkMode = mode) }
    }

    fun onSafeFieldFocusChanged(fieldKey: String, isFocused: Boolean) {
        focusedSafeField = if (isFocused) {
            fieldKey
        } else if (focusedSafeField == fieldKey) {
            null
        } else {
            focusedSafeField
        }
    }

    fun onSafeAccuracyChanged(value: String) {
        val sanitized = normalizeDecimalFilter(value, allowNegative = false)
        safeAccuracyManual = sanitized.isNotEmpty()
        _uiState.update { it.copy(safeAccuracyInput = sanitized) }
    }

    fun onSafeBearingChanged(value: String) {
        val sanitized = normalizeDecimalFilter(value, allowNegative = false)
        safeBearingManual = sanitized.isNotEmpty()
        _uiState.update { it.copy(safeBearingInput = sanitized) }
    }

    fun onSafeAltitudeChanged(value: String) {
        val sanitized = normalizeDecimalFilter(value, allowNegative = true)
        safeAltitudeManual = sanitized.isNotEmpty()
        _uiState.update { it.copy(safeAltitudeInput = sanitized) }
    }

    fun onSafeRefreshChanged(value: String) {
        val sanitized = normalizeDecimalFilter(value, allowNegative = false)
        safeRefreshManual = sanitized.isNotEmpty()
        _uiState.update { it.copy(safeRefreshInput = sanitized) }
    }

    fun setRandomCoordinatesEnabled(enabled: Boolean) {
        val restoreLat = userAnchorLat
        val restoreLng = userAnchorLng
        if (_uiState.value.isMockActive) {
            forceCoordTickReset = true
        }
        _uiState.update { cur ->
            val shouldSnapAnchor = !enabled && cur.isMockActive
            val updateInputs = shouldSnapAnchor && cur.selectedPinLat == null && cur.selectedPinLng == null
            cur.copy(
                randomCoordinatesEnabled = enabled,
                latitudeInput = if (updateInputs) format7(restoreLat) else cur.latitudeInput,
                longitudeInput = if (updateInputs) format7(restoreLng) else cur.longitudeInput,
                targetLat = if (shouldSnapAnchor) restoreLat else cur.targetLat,
                targetLng = if (shouldSnapAnchor) restoreLng else cur.targetLng,
                liveSpeedMps = if (shouldSnapAnchor) 0f else cur.liveSpeedMps
            )
        }
    }

    private fun restoreDeviceTelemetryValues(state: MockLocationUiState): MockLocationUiState {
        val hidden = state.privacyHideRealLocation
        return state.copy(
            safeAccuracyInput = if (safeAccuracyManual) state.safeAccuracyInput else "",
            safeBearingInput = if (safeBearingManual) state.safeBearingInput else "",
            safeAltitudeInput = if (safeAltitudeManual) state.safeAltitudeInput else "",
            safeRefreshInput = if (safeRefreshManual) state.safeRefreshInput else "",
            liveSpeedMps = 0f,
            liveAccuracyMeters = if (hidden) 0f else (realDeviceAccuracyMeters ?: 0f),
            liveBearingDegrees = if (hidden) 0f else (realDeviceBearingDegrees ?: 0f),
            liveAltitudeMeters = if (hidden) 0.0 else (realDeviceAltitudeMeters ?: 0.0),
            liveRefreshIntervalMs = 1000L
        )
    }

    fun setSafeModeEnabled(enabled: Boolean) {
        _uiState.update { cur ->
            val updated = cur.copy(
                safeModeEnabled = enabled,
                safeAccuracyInput = if (!enabled && !safeAccuracyManual) "" else cur.safeAccuracyInput,
                safeBearingInput = if (!enabled && !safeBearingManual) "" else cur.safeBearingInput,
                safeAltitudeInput = if (!enabled && !safeAltitudeManual) "" else cur.safeAltitudeInput,
                safeRefreshInput = if (!enabled && !safeRefreshManual) "" else cur.safeRefreshInput
            )
            if (cur.isMockActive) updated else restoreDeviceTelemetryValues(updated)
        }
        val state = _uiState.value
        if (state.isMockActive) {
            MockLocationForegroundService.startOrUpdate(
                getApplication(),
                state.targetLat,
                state.targetLng,
                enabled
            )
            val manualAcc = if (safeAccuracyManual) parseOptionalDecimal(state.safeAccuracyInput, 0.01, 500.0)?.toFloat() else null
            val manualBearing = if (safeBearingManual) {
                parseOptionalDecimal(state.safeBearingInput, 0.0, 360.0)
                    ?.let { (((it % 360.0) + 360.0) % 360.0).toFloat() }
            } else {
                null
            }
            val manualAlt = if (safeAltitudeManual) parseOptionalDecimal(state.safeAltitudeInput, -500.0, 20000.0) else null
            val hookOutcome = hookSession.dispatchPreToolUse(
                toolName = "push_location",
                initialInput = mapOf(
                    "latitude" to state.targetLat,
                    "longitude" to state.targetLng,
                    "altitude" to (if (enabled) (manualAlt ?: state.liveAltitudeMeters) else state.liveAltitudeMeters),
                    "bearing" to (if (enabled) (manualBearing ?: state.liveBearingDegrees) else 0f),
                    "accuracy" to (if (enabled) (manualAcc ?: 1.0f) else 0.02f),
                    "safeMode" to enabled,
                    "manualSafeAccuracy" to (enabled && manualAcc != null)
                )
            )
            emitHookPopup(
                isSafe = hookOutcome.allowed,
                detail = if (hookOutcome.allowed) null else hookOutcome.rejectionReason
            )
        }
    }

    fun onAppForegroundChanged(inForeground: Boolean) {
        val state = _uiState.value
        if (!state.isMockActive) return
        val context = getApplication<Application>()
        val overlayGranted = Settings.canDrawOverlays(context)
        MockLocationForegroundService.setOverlayVisible(context, !inForeground && overlayGranted)
    }

    fun setMockEnabled(enabled: Boolean, invalidCoordsMessage: String, pushFailedMessage: String) {
        if (!enabled) {
            stopMocking()
            return
        }

        val state = _uiState.value
        val lat = parseMandatoryDecimalCoord(state.latitudeInput, -90.0, 90.0)
        val lng = parseMandatoryDecimalCoord(state.longitudeInput, -180.0, 180.0)

        if (lat == null || lng == null) {
            _uiState.update {
                it.copy(
                    isMockActive = false,
                    errorMessage = invalidCoordsMessage
                )
            }
            return
        }

        val startLat: Double = lat
        val startLng: Double = lng
        userAnchorLat = startLat
        userAnchorLng = startLng

        // Hentikan pembacaan GPS asli & hapus marker GPS asli agar hanya 1 lokasi terbaca sistem
        stopRealGpsTracking()
        stopJob?.cancel()
        stopJob = null
        auditJob?.cancel()
        auditJob = null
        pushJob?.cancel()
        lastGuardDetectedPopupShown = false

        _uiState.update {
            it.copy(
                isMockActive = true,
                latitudeInput = format7(startLat),
                longitudeInput = format7(startLng),
                targetLat = startLat,
                targetLng = startLng,
                selectedPinLat = null,
                selectedPinLng = null,
                realGpsLat = null,
                realGpsLng = null,
                pushCount = 0L,
                fakeGpsDetected = false,
                timeTamperDetected = false,
                rootTamperDetected = false,
                nonRootMockDetected = false,
                guardTrusted = true,
                isHookSafe = true,
                showGuardPopupDialog = false,
                cameraCenterTarget = startLat to startLng,
                cameraCenterRequestId = it.cameraCenterRequestId + 1L,
                errorMessage = null
            )
        }

        MockLocationForegroundService.startOrUpdate(
            getApplication(),
            startLat,
            startLng,
            state.safeModeEnabled
        )
        requestTopCardAddress(startLat, startLng)

        val sessionBaseAltitude = 32.0 + Random.nextDouble() * 53.0
        var anchorLat: Double = startLat
        var anchorLng: Double = startLng
        var currentLat: Double = startLat
        var currentLng: Double = startLng
        var lastCoordRefreshMs = 0L
        var safeDriftAngleRad = Random.nextDouble() * (2.0 * Math.PI)
        var rollingBearing = state.liveBearingDegrees
        var rollingAcc = if (state.safeModeEnabled) 1.0f else 0.02f
        var rollingSpeed = 0f
        var tickStep = 0L
        var lastEmittedPopupState: Boolean? = null
        var lastWasRandomCoords = state.randomCoordinatesEnabled

        pushJob = viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                val nowMs = SystemClock.elapsedRealtime()
                val current = _uiState.value
                val latestAnchorLat = userAnchorLat
                val latestAnchorLng = userAnchorLng
                if (latestAnchorLat != anchorLat || latestAnchorLng != anchorLng) {
                    anchorLat = latestAnchorLat
                    anchorLng = latestAnchorLng
                    currentLat = latestAnchorLat
                    currentLng = latestAnchorLng
                    lastCoordRefreshMs = 0L
                }
                if (forceCoordTickReset) {
                    forceCoordTickReset = false
                    lastCoordRefreshMs = 0L
                }

                val isSafeMode = current.safeModeEnabled
                val isRandomCoords = current.randomCoordinatesEnabled
                val manualAcc = if (isSafeMode && safeAccuracyManual) {
                    parseOptionalDecimal(current.safeAccuracyInput, 0.01, 500.0)?.toFloat()
                } else {
                    null
                }
                val manualBearing = if (isSafeMode && safeBearingManual) {
                    parseOptionalDecimal(current.safeBearingInput, 0.0, 360.0)
                        ?.let { (((it % 360.0) + 360.0) % 360.0).toFloat() }
                } else {
                    null
                }
                val manualAlt = if (isSafeMode && safeAltitudeManual) {
                    parseOptionalDecimal(current.safeAltitudeInput, -500.0, 20000.0)
                } else {
                    null
                }
                val manualRefreshMs = if (isSafeMode && safeRefreshManual) {
                    parseOptionalDecimal(current.safeRefreshInput, 100.0, 10000.0)?.toLong()?.coerceIn(100L, 10000L)
                } else {
                    null
                }

                // Refresh cepat 250-500ms (atau nilai manual user) saat Safe Mode aktif
                val refreshDelayMs = if (isSafeMode) {
                    manualRefreshMs ?: Random.nextLong(250L, 501L)
                } else {
                    1000L
                }

                // Khusus lat & long: refresh 1000ms agar tidak menimbulkan pergerakan anomali
                val coordIntervalMs = 1000L
                val shouldUpdateCoord = (lastCoordRefreshMs == 0L) || (nowMs - lastCoordRefreshMs >= coordIntervalMs)

                if (isRandomCoords) {
                    if (shouldUpdateCoord) {
                        val dtSec = if (lastCoordRefreshMs == 0L) 1.0 else ((nowMs - lastCoordRefreshMs).coerceIn(500L, 2000L) / 1000.0)
                        // Geser acak maksimal 1m dari koordinat tujuan yang dipilih pengguna setiap 1000ms
                        safeDriftAngleRad = (safeDriftAngleRad + Random.nextDouble(-0.85, 0.85)) % (2.0 * Math.PI)
                        val (nextLat, nextLng) = computeRandom1mOffset(anchorLat, anchorLng, safeDriftAngleRad)
                        val dist = distanceMetersBetween(currentLat, currentLng, nextLat, nextLng)
                        rollingSpeed = if (dist > 0.05) (dist / dtSec).toFloat().coerceIn(0.15f, 1.1f) else 0.25f
                        currentLat = nextLat
                        currentLng = nextLng
                        lastCoordRefreshMs = nowMs
                    }
                } else {
                    currentLat = anchorLat
                    currentLng = anchorLng
                    rollingSpeed = 0f
                    lastCoordRefreshMs = 0L
                }
                val snappedBackToAnchor = lastWasRandomCoords && !isRandomCoords
                lastWasRandomCoords = isRandomCoords

                if (isSafeMode) {
                    // Random coord.heading (0..360°) saat Safe Mode aktif, kecuali pengguna input manual
                    rollingBearing = manualBearing ?: (Random.nextFloat() * 360f)
                } else {
                    rollingBearing = 0f
                }

                val rawAlt = if (isSafeMode) {
                    manualAlt ?: run {
                        val wave = sin(tickStep * 0.20) * 0.85
                        val microJitter = (Random.nextDouble() - 0.5) * 0.08
                        (sessionBaseAltitude + wave + microJitter).coerceAtLeast(10.0)
                    }
                } else {
                    val altDriftSpan = when (current.rtkMode) {
                        MockBypassHelper.RtkMode.RTK_FIX -> 0.04
                        MockBypassHelper.RtkMode.RTK_FLOAT -> 0.12
                        MockBypassHelper.RtkMode.DUAL_FREQ -> 0.24
                        MockBypassHelper.RtkMode.AUTONOMOUS -> 0.40
                    }
                    (sessionBaseAltitude + sin(tickStep * 0.12) * altDriftSpan).coerceAtLeast(10.0)
                }

                rollingAcc = if (isSafeMode) {
                    manualAcc ?: 1.0f
                } else {
                    0.02f
                }

                val hookOutcome = hookSession.dispatchPreToolUse(
                    toolName = "push_location",
                    initialInput = mapOf(
                        "latitude" to currentLat,
                        "longitude" to currentLng,
                        "altitude" to rawAlt,
                        "bearing" to rollingBearing,
                        "accuracy" to rollingAcc,
                        "safeMode" to isSafeMode,
                        "manualSafeAccuracy" to (isSafeMode && manualAcc != null),
                        "rtkMode" to current.rtkMode.name
                    )
                )

                if (!hookOutcome.allowed) {
                    mockBypassHelper.stopBypassMock()
                    MockLocationForegroundService.stop(getApplication())
                    lastPeriodicHookSafe = false
                    _uiState.update {
                        restoreDeviceTelemetryValues(
                            it.copy(
                                isMockActive = false,
                                fusedActive = false,
                                gpsActive = false,
                                networkActive = false,
                                guardTrusted = false,
                                isHookSafe = false,
                                timeTamperDetected = true,
                                errorMessage = hookOutcome.rejectionReason ?: pushFailedMessage
                            )
                        )
                    }
                    emitHookPopup(isSafe = false, detail = hookOutcome.rejectionReason)
                    if (!_uiState.value.privacyHideRealLocation) {
                        startRealGpsTracking(snapCameraToReal = true)
                    }
                    break
                }

                val targetLat = (hookOutcome.finalInput["latitude"] as? Double) ?: currentLat
                val targetLng = (hookOutcome.finalInput["longitude"] as? Double) ?: currentLng
                val targetAlt = (hookOutcome.finalInput["altitude"] as? Double) ?: rawAlt
                val targetBearing = (hookOutcome.finalInput["bearing"] as? Float) ?: rollingBearing
                val targetAcc = (hookOutcome.finalInput["accuracy"] as? Float) ?: rollingAcc

                val (satsVis, satsUsed, cn0) = when (current.rtkMode) {
                    MockBypassHelper.RtkMode.RTK_FIX -> Triple(28, 24, 44.8f)
                    MockBypassHelper.RtkMode.RTK_FLOAT -> Triple(26, 22, 43.5f)
                    MockBypassHelper.RtkMode.DUAL_FREQ -> Triple(24, 20, 42.6f)
                    MockBypassHelper.RtkMode.AUTONOMOUS -> Triple(22, 19, 41.8f)
                }

                val pushed = mockBypassHelper.pushBypassMockLocation(
                    targetLat,
                    targetLng,
                    targetAlt,
                    rollingSpeed,
                    targetAcc,
                    targetBearing,
                    true,
                    !isSafeMode,
                    current.rtkMode,
                    satsVis,
                    satsUsed,
                    cn0,
                    isSafeMode
                )

                val devSelected = MockBypassHelper.isMockLocationSelectedInDevOptions(getApplication())
                val isRooted = current.isDeviceRooted || mockBypassHelper.isDeviceRooted()

                if (!pushed && (_uiState.value.pushCount == 0L || (!isRooted && !devSelected))) {
                    val nonRootBlocked = !isRooted && !devSelected
                    mockBypassHelper.stopBypassMock()
                    MockLocationForegroundService.stop(getApplication())
                    lastPeriodicHookSafe = false
                    lastGuardDetectedPopupShown = nonRootBlocked
                    _uiState.update {
                        restoreDeviceTelemetryValues(
                            it.copy(
                                isMockActive = false,
                                isMockAppSelected = devSelected,
                                isDeviceRooted = isRooted,
                                fusedActive = false,
                                gpsActive = false,
                                networkActive = false,
                                guardTrusted = !nonRootBlocked,
                                nonRootMockDetected = nonRootBlocked,
                                isHookSafe = false,
                                showGuardPopupDialog = nonRootBlocked,
                                errorMessage = pushFailedMessage
                            )
                        )
                    }
                    emitHookPopup(isSafe = false, detail = pushFailedMessage)
                    if (!_uiState.value.privacyHideRealLocation) {
                        startRealGpsTracking(snapCameraToReal = true)
                    }
                    break
                } else if (!pushed) {
                    _uiState.update {
                        it.copy(
                            isMockAppSelected = devSelected,
                            isDeviceRooted = isRooted,
                            fusedActive = false,
                            gpsActive = false,
                            networkActive = false,
                            isHookSafe = false
                        )
                    }
                } else if (pushed) {
                    val guardReport = locationGuard.auditAndReject(isUserMockSessionActive = true)
                    val newEntries = locationGuard.toLogEntries(guardReport.exceptions)
                    val injectedAcc = mockBypassHelper.lastInjectedAccuracyMeters
                    val injectedBearing = mockBypassHelper.lastInjectedBearingDegrees
                    val injectedAlt = mockBypassHelper.lastInjectedAltitudeMeters

                    val isHookSafe = hookOutcome.allowed && guardReport.isTrusted &&
                        (isRooted || devSelected)
                    lastPeriodicHookSafe = isHookSafe
                    if (lastEmittedPopupState == null || lastEmittedPopupState != isHookSafe) {
                        lastEmittedPopupState = isHookSafe
                        emitHookPopup(
                            isSafe = isHookSafe,
                            detail = if (isHookSafe) null else guardReport.exceptions.firstOrNull()?.message
                        )
                    }

                    val detectedNow = !guardReport.isTrusted ||
                        guardReport.fakeGpsDetected ||
                        guardReport.timeTamperDetected ||
                        guardReport.rootDetected ||
                        guardReport.nonRootMockAttemptDetected
                    val shouldOpenGuardPopup = detectedNow && !lastGuardDetectedPopupShown
                    lastGuardDetectedPopupShown = detectedNow

                    val coordChangedThisTick = (shouldUpdateCoord && isRandomCoords) || snappedBackToAnchor
                    _uiState.update {
                        val canSyncInputs = coordChangedThisTick &&
                            it.selectedPinLat == null &&
                            it.selectedPinLng == null &&
                            isValidMandatoryDecimal(it.latitudeInput, -90.0, 90.0) &&
                            isValidMandatoryDecimal(it.longitudeInput, -180.0, 180.0)
                        val nextSafeAccInput = when {
                            safeAccuracyManual || focusedSafeField == "accuracy" -> it.safeAccuracyInput
                            isSafeMode -> formatSafeFieldDecimal(injectedAcc.toDouble(), 2)
                            else -> ""
                        }
                        val nextSafeBearingInput = when {
                            safeBearingManual || focusedSafeField == "bearing" -> it.safeBearingInput
                            isSafeMode -> formatSafeFieldDecimal(injectedBearing.toDouble(), 1)
                            else -> ""
                        }
                        val nextSafeAltInput = when {
                            safeAltitudeManual || focusedSafeField == "altitude" -> it.safeAltitudeInput
                            isSafeMode -> formatSafeFieldDecimal(injectedAlt, 2)
                            else -> ""
                        }
                        val nextSafeRefreshInput = when {
                            safeRefreshManual || focusedSafeField == "refresh" -> it.safeRefreshInput
                            isSafeMode -> refreshDelayMs.toString()
                            else -> ""
                        }
                        it.copy(
                            isMockActive = true,
                            isMockAppSelected = devSelected,
                            isDeviceRooted = isRooted,
                            latitudeInput = if (canSyncInputs) format7(targetLat) else it.latitudeInput,
                            longitudeInput = if (canSyncInputs) format7(targetLng) else it.longitudeInput,
                            targetLat = if (coordChangedThisTick) targetLat else it.targetLat,
                            targetLng = if (coordChangedThisTick) targetLng else it.targetLng,
                            safeAccuracyInput = nextSafeAccInput,
                            safeBearingInput = nextSafeBearingInput,
                            safeAltitudeInput = nextSafeAltInput,
                            safeRefreshInput = nextSafeRefreshInput,
                            realGpsLat = null,
                            realGpsLng = null,
                            pushCount = it.pushCount + 1L,
                            fusedActive = mockBypassHelper.isLastFusedSuccess(),
                            gpsActive = mockBypassHelper.isLastGpsSuccess(),
                            networkActive = mockBypassHelper.isLastNetworkSuccess(),
                            localSanitizedClean = mockBypassHelper.isLastLocalMockClean(),
                            liveSpeedMps = rollingSpeed,
                            liveAccuracyMeters = injectedAcc,
                            liveBearingDegrees = injectedBearing,
                            liveAltitudeMeters = injectedAlt,
                            liveRefreshIntervalMs = refreshDelayMs,
                            guardTrusted = guardReport.isTrusted,
                            isHookSafe = isHookSafe,
                            fakeGpsDetected = guardReport.fakeGpsDetected,
                            timeTamperDetected = guardReport.timeTamperDetected,
                            rootTamperDetected = guardReport.rootDetected,
                            nonRootMockDetected = guardReport.nonRootMockAttemptDetected,
                            guardExceptionLogs = (newEntries + it.guardExceptionLogs).take(30),
                            showGuardPopupDialog = it.showGuardPopupDialog || shouldOpenGuardPopup,
                            errorMessage = null
                        )
                    }
                }

                tickStep++
                delay(refreshDelayMs)
            }
        }
    }

    fun stopMocking() {
        pushJob?.cancel()
        pushJob = null
        auditJob?.cancel()
        auditJob = null
        stopJob?.cancel()
        lastGuardDetectedPopupShown = false
        val restoreLat = userAnchorLat
        val restoreLng = userAnchorLng
        _uiState.update {
            restoreDeviceTelemetryValues(
                it.copy(
                    isMockActive = false,
                    latitudeInput = format7(restoreLat),
                    longitudeInput = format7(restoreLng),
                    targetLat = restoreLat,
                    targetLng = restoreLng,
                    fusedActive = false,
                    gpsActive = false,
                    networkActive = false,
                    fakeGpsDetected = false,
                    rootTamperDetected = false,
                    nonRootMockDetected = false,
                    guardTrusted = !it.timeTamperDetected,
                    isHookSafe = !it.timeTamperDetected,
                    showGuardPopupDialog = false,
                    errorMessage = null
                )
            )
        }
        MockLocationForegroundService.stop(getApplication())
        requestTopCardAddress(restoreLat, restoreLng)
        stopJob = viewModelScope.launch(Dispatchers.IO) {
            mockBypassHelper.stopBypassMock()
            withContext(Dispatchers.Main) {
                if (!_uiState.value.isMockActive) {
                    if (!_uiState.value.privacyHideRealLocation) {
                        startRealGpsTracking(snapCameraToReal = true)
                    }
                    refreshEnvironmentStatus()
                }
            }
        }
    }

    override fun onCleared() {
        auditJob?.cancel()
        periodicValidationJob?.cancel()
        pushJob?.cancel()
        stopJob?.cancel()
        popupDismissJob?.cancel()
        reverseGeocodeJob?.cancel()
        pushJob = null
        stopRealGpsTracking()
        MockLocationForegroundService.stop(getApplication())
        CoroutineScope(Dispatchers.IO).launch {
            mockBypassHelper.stopBypassMock()
        }
        super.onCleared()
    }
}

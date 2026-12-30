package com.austinwebre.lahistoricalmarkers.android.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CallMerge
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.EditLocationAlt
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ImageNotSupported
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Streetview
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.austinwebre.lahistoricalmarkers.AppContainer
import com.austinwebre.lahistoricalmarkers.android.components.CenteredTargetMapPin
import com.austinwebre.lahistoricalmarkers.android.components.ConfirmDialog
import com.austinwebre.lahistoricalmarkers.android.components.CoordinateInputFields
import com.austinwebre.lahistoricalmarkers.android.components.EditorialKicker
import com.austinwebre.lahistoricalmarkers.android.components.FormGroup
import com.austinwebre.lahistoricalmarkers.android.components.FormLabel
import com.austinwebre.lahistoricalmarkers.android.components.LahmAlert
import com.austinwebre.lahistoricalmarkers.android.components.LahmButton
import com.austinwebre.lahistoricalmarkers.android.components.LahmDivider
import com.austinwebre.lahistoricalmarkers.android.components.LocationNavigationButton
import com.austinwebre.lahistoricalmarkers.android.components.MapPin
import com.austinwebre.lahistoricalmarkers.android.components.MapWithBorder
import com.austinwebre.lahistoricalmarkers.android.components.MarkerIconPlaque
import com.austinwebre.lahistoricalmarkers.android.components.MarkerTypeSelector
import com.austinwebre.lahistoricalmarkers.android.components.PhotoCarousel
import com.austinwebre.lahistoricalmarkers.android.components.ToastBanner
import com.austinwebre.lahistoricalmarkers.android.components.hasGoogleMapsApiKey
import com.austinwebre.lahistoricalmarkers.android.components.openGoogleStreetView
import com.austinwebre.lahistoricalmarkers.android.ml.OnDeviceIntelligence
import com.austinwebre.lahistoricalmarkers.android.ml.PlaqueOcrResult
import com.austinwebre.lahistoricalmarkers.android.ml.SemanticDuplicateVerdict
import com.austinwebre.lahistoricalmarkers.android.ml.SemanticVerdictKind
import com.austinwebre.lahistoricalmarkers.android.theme.lahmPalette
import com.austinwebre.lahistoricalmarkers.domain.DuplicateCandidate
import com.austinwebre.lahistoricalmarkers.domain.DuplicateConfidence
import com.austinwebre.lahistoricalmarkers.domain.DuplicateDetector
import com.austinwebre.lahistoricalmarkers.domain.Locations
import com.austinwebre.lahistoricalmarkers.domain.TestIds
import com.austinwebre.lahistoricalmarkers.model.EditMarkerOutcome
import com.austinwebre.lahistoricalmarkers.model.EditMarkerRequestDto
import com.austinwebre.lahistoricalmarkers.model.MarkerDto
import com.austinwebre.lahistoricalmarkers.model.MarkerDuplicateCheckRequestDto
import com.austinwebre.lahistoricalmarkers.model.MarkerType
import com.austinwebre.lahistoricalmarkers.model.RegionDto
import com.austinwebre.lahistoricalmarkers.model.UserLocationDto
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs

private val AdminTopBarLight = Color(0xFF432812)
private val AdminTopBarDark = Color(0xFF17120D)
private val AdminTopBarText = Color(0xFFFAF6F0)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminScreen(
    container: AppContainer,
    markerId: Int,
    otp: String? = null,
    onMergeMarkers: ((MarkerDto, MarkerDto) -> Unit)? = null,
    onNavigateBack: () -> Unit,
) {
    val palette = lahmPalette
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isModeratorMode = otp == null
    val supportsSatelliteToggle = remember(context) { hasGoogleMapsApiKey(context) }
    var isLoading by remember { mutableStateOf(true) }
    var hasLoadError by remember { mutableStateOf(false) }
    var markerDto by remember { mutableStateOf<MarkerDto?>(null) }
    var originalLocation by remember { mutableStateOf<UserLocationDto?>(null) }
    var isHybridMap by remember { mutableStateOf(false) }
    var isAdjustingPin by remember { mutableStateOf(false) }
    var isMapMoving by remember { mutableStateOf(false) }
    var coordinatesValid by remember { mutableStateOf(true) }
    var mapRegion by remember { mutableStateOf(Locations.defaultRegion) }
    var regionVersion by remember { mutableIntStateOf(0) }
    var copiedCoordinates by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var actionToast by remember { mutableStateOf<String?>(null) }

    // Duplicate detection + on-device OCR / Gemini Nano state
    var nearbyApprovedMarkers by remember { mutableStateOf<List<MarkerDto>>(emptyList()) }
    var serverDuplicateCandidates by remember { mutableStateOf<List<DuplicateCandidate>?>(null) }
    var dismissedCandidateIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var isDismissingDuplicates by remember { mutableStateOf(false) }
    var expandedDuplicateId by remember { mutableStateOf<Int?>(null) }
    var duplicateVerdicts by remember { mutableStateOf<Map<Int, SemanticDuplicateVerdict>>(emptyMap()) }
    var judgingDuplicateIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var isScanningOcr by remember { mutableStateOf(false) }
    var ocrResult by remember { mutableStateOf<PlaqueOcrResult?>(null) }
    var ocrError by remember { mutableStateOf("") }
    var isCleaningOcrWithAi by remember { mutableStateOf(false) }
    var ocrCleanedWithAi by remember { mutableStateOf(false) }
    var llmAvailable by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        llmAvailable = OnDeviceIntelligence.isOnDeviceLlmAvailable()
    }

    LaunchedEffect(actionToast) {
        if (actionToast != null) {
            delay(2500)
            actionToast = null
        }
    }

    fun focusMapOn(latitude: Double, longitude: Double, delta: Double) {
        mapRegion = RegionDto(
            latitude = latitude,
            longitude = longitude,
            latitudeDelta = delta,
            longitudeDelta = delta,
        )
        regionVersion++
    }

    LaunchedEffect(markerId) {
        isLoading = true
        hasLoadError = false
        error = ""
        isAdjustingPin = false
        isMapMoving = false
        coordinatesValid = true
        nearbyApprovedMarkers = emptyList()
        serverDuplicateCandidates = null
        dismissedCandidateIds = emptySet()
        expandedDuplicateId = null
        duplicateVerdicts = emptyMap()
        ocrResult = null
        ocrError = ""
        ocrCleanedWithAi = false
        runCatching {
            if (isModeratorMode) {
                container.moderationApi.getMarkerById(markerId)
            } else {
                container.api.getMarkerById(markerId)
            }
        }
            .onSuccess { fetched ->
                markerDto = fetched
                originalLocation = UserLocationDto(fetched.latitude, fetched.longitude)
                focusMapOn(fetched.latitude, fetched.longitude, Locations.USER_ZOOM_DELTA)
                isLoading = false
            }
            .onFailure {
                hasLoadError = true
                error = "Failed to load marker details. Please try again."
                isLoading = false
            }
    }

    val currentLatBucket = markerDto?.let { (it.latitude * 250.0).toInt() }
    val currentLngBucket = markerDto?.let { (it.longitude * 250.0).toInt() }
    val currentIdForNearby = markerDto?.id
    val currentOcrText = ocrResult?.rawText
    LaunchedEffect(currentIdForNearby, currentLatBucket, currentLngBucket, currentOcrText) {
        val current = markerDto ?: return@LaunchedEffect
        if (isModeratorMode) {
            try {
                val response = container.moderationApi.checkMarkerDuplicates(
                    markerId = current.id,
                    request = MarkerDuplicateCheckRequestDto(
                        latitude = current.latitude,
                        longitude = current.longitude,
                        name = current.name,
                        description = current.description,
                        ocrText = currentOcrText,
                    ),
                )
                serverDuplicateCandidates = response.candidates.map { it.toDuplicateCandidate() }
                nearbyApprovedMarkers = response.nearbyMarkers
                return@LaunchedEffect
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Fall back to public region/search endpoints below
            }
        }

        val region = RegionDto(
            latitude = current.latitude,
            longitude = current.longitude,
            latitudeDelta = 0.15,
            longitudeDelta = 0.15,
        )
        val userLoc = UserLocationDto(current.latitude, current.longitude)
        val merged = linkedMapOf<Int, MarkerDto>()
        try {
            val nearby = container.api.getMarkersByRegion(
                region = region,
                userLocation = userLoc,
                typeFilters = listOf(MarkerType.OFFICIAL, MarkerType.OTHER),
            )
            nearby.filter { it.id != current.id }.forEach { merged[it.id] = it }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            // Non-fatal: continue with name search / empty list
        }
        val trimmedName = current.name.trim()
        if (trimmedName.length >= 4) {
            try {
                val byName = container.api.searchMarkers(
                    search = trimmedName,
                    userLocation = userLoc,
                )
                byName.filter { it.id != current.id }.forEach { merged[it.id] = it }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                // Non-fatal
            }
        }
        serverDuplicateCandidates = null
        nearbyApprovedMarkers = merged.values.toList()
    }

    fun submitEdit() {
        val current = markerDto ?: return
        if (!coordinatesValid) return
        val request = EditMarkerRequestDto(
            name = current.name,
            description = current.description,
            latitude = current.latitude,
            longitude = current.longitude,
            isApproved = current.isApproved,
            type = current.type,
        )
        scope.launch {
            error = ""
            submitting = true
            if (otp != null) {
                val outcome = container.api.editMarker(
                    markerId = current.id,
                    otp = otp,
                    request = request,
                )
                submitting = false
                when (outcome) {
                    is EditMarkerOutcome.Success -> onNavigateBack()
                    is EditMarkerOutcome.Unauthorized -> {
                        error = "The supplied OTP was invalid. You are not authorized to make changes."
                    }
                    is EditMarkerOutcome.Error -> {
                        error = outcome.message
                    }
                }
            } else {
                val result = runCatching {
                    container.moderationApi.editMarkerAsModerator(
                        markerId = current.id,
                        request = request,
                    )
                }
                submitting = false
                result
                    .onSuccess { onNavigateBack() }
                    .onFailure {
                        error = it.message?.takeIf { msg -> msg.isNotBlank() }
                            ?: "Failed to save marker changes. Please try again."
                    }
            }
        }
    }

    fun deleteMarker(reason: String? = null) {
        val current = markerDto ?: return
        scope.launch {
            error = ""
            deleting = true
            val result = runCatching {
                container.moderationApi.deleteMarker(current.id, reason = reason)
            }
            deleting = false
            result
                .onSuccess { onNavigateBack() }
                .onFailure {
                    error = it.message?.takeIf { msg -> msg.isNotBlank() }
                        ?: "Failed to delete marker. Please try again."
                }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "ARCHIVE MODERATION",
                            color = palette.accent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.4.sp,
                        )
                        Text(
                            text = "Edit Marker",
                            fontFamily = FontFamily.Serif,
                            color = AdminTopBarText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = AdminTopBarText,
                        )
                    }
                },
                actions = {
                    val canSave = !submitting && !deleting && markerDto != null && coordinatesValid
                    Surface(
                        onClick = { submitEdit() },
                        enabled = canSave,
                        shape = CircleShape,
                        color = if (canSave) palette.accent else AdminTopBarText.copy(alpha = 0.16f),
                        modifier = Modifier
                            .padding(end = if (isModeratorMode && markerDto != null) 2.dp else 10.dp)
                            .testTag(TestIds.ADMIN_SUBMIT_BUTTON),
                    ) {
                        Text(
                            text = if (submitting) "Saving..." else "Save",
                            color = if (canSave) AdminTopBarDark else AdminTopBarText.copy(alpha = 0.45f),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                    }
                    if (isModeratorMode && markerDto != null) {
                        IconButton(
                            onClick = { showDeleteConfirm = true },
                            enabled = !submitting && !deleting,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Delete,
                                contentDescription = "Delete Marker",
                                tint = AdminTopBarText,
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = if (palette.isDark) AdminTopBarDark else AdminTopBarLight,
                    titleContentColor = AdminTopBarText,
                    navigationIconContentColor = AdminTopBarText,
                ),
            )
        },
        containerColor = palette.background,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .background(palette.background),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding(),
            ) {
                if (palette.isDark) {
                    LahmDivider()
                }
                if (error.isNotEmpty()) {
                    Box(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
                        LahmAlert(
                            alertText = error,
                            onDismiss = { error = "" },
                            modifier = Modifier.testTag(TestIds.ADMIN_ERROR_ALERT),
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(
                            start = 16.dp,
                            end = 16.dp,
                            top = 16.dp,
                            bottom = 20.dp,
                        ),
                ) {
                    if (isLoading && !hasLoadError) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 56.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                color = palette.primary,
                                modifier = Modifier.size(48.dp),
                            )
                        }
                    }

                    val current = markerDto
                    if (!isLoading && !hasLoadError && current != null) {
                        val orig = originalLocation
                        val hasMovedPin = orig != null && (
                            abs(current.latitude - orig.latitude) > 0.000001 ||
                                abs(current.longitude - orig.longitude) > 0.000001
                            )
                        val duplicateCandidates = remember(
                            current.id,
                            current.name,
                            current.description,
                            current.latitude,
                            current.longitude,
                            nearbyApprovedMarkers,
                            serverDuplicateCandidates,
                            dismissedCandidateIds,
                            ocrResult?.rawText,
                        ) {
                            val serverList = serverDuplicateCandidates
                            if (serverList != null) {
                                serverList.filterNot { it.marker.id in dismissedCandidateIds }
                            } else {
                                DuplicateDetector.findCandidatesForMarker(
                                    targetId = current.id,
                                    targetName = current.name,
                                    targetDescription = current.description,
                                    targetLatitude = current.latitude,
                                    targetLongitude = current.longitude,
                                    approvedMarkers = nearbyApprovedMarkers.filterNot { it.id in dismissedCandidateIds },
                                    ocrText = ocrResult?.rawText,
                                )
                            }
                        }
                        val nearbyPins = remember(nearbyApprovedMarkers) {
                            nearbyApprovedMarkers.map { m ->
                                MapPin(
                                    id = m.id,
                                    title = m.name,
                                    snippet = "Existing approved marker",
                                    latitude = m.latitude,
                                    longitude = m.longitude,
                                    type = m.type,
                                )
                            }
                        }

                        // Map preview with plaque pin, nearby approved markers, satellite toggle, centered-pin adjustment & navigation FAB
                        Box(modifier = Modifier.fillMaxWidth()) {
                            MapWithBorder(
                                region = mapRegion,
                                regionVersion = regionVersion,
                                pins = nearbyPins,
                                singlePin = if (isAdjustingPin) {
                                    null
                                } else {
                                    UserLocationDto(current.latitude, current.longitude)
                                },
                                onCameraMovingChange = { moving ->
                                    if (isAdjustingPin) {
                                        isMapMoving = moving
                                    }
                                },
                                onCameraMove = { movingRegion ->
                                    if (isAdjustingPin) {
                                        val latest = markerDto ?: current
                                        if (abs(movingRegion.latitude - latest.latitude) > 1e-6 ||
                                            abs(movingRegion.longitude - latest.longitude) > 1e-6
                                        ) {
                                            markerDto = latest.copy(
                                                latitude = movingRegion.latitude,
                                                longitude = movingRegion.longitude,
                                            )
                                        }
                                    }
                                },
                                isHybrid = isHybridMap,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(240.dp),
                            )

                            if (isAdjustingPin) {
                                CenteredTargetMapPin(
                                    type = current.type,
                                    isMoving = isMapMoving,
                                    modifier = Modifier.align(Alignment.Center),
                                )

                                Surface(
                                    shape = CircleShape,
                                    color = palette.primary.copy(alpha = 0.94f),
                                    shadowElevation = 3.dp,
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(10.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.OpenWith,
                                            contentDescription = null,
                                            tint = palette.onPrimary,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            text = "Move map to position pin",
                                            color = palette.onPrimary,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }

                            if (supportsSatelliteToggle) {
                                Surface(
                                    onClick = { isHybridMap = !isHybridMap },
                                    shape = CircleShape,
                                    color = (if (palette.isDark) AdminTopBarDark else AdminTopBarLight).copy(alpha = 0.88f),
                                    border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.55f)),
                                    shadowElevation = 3.dp,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(10.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Icon(
                                            imageVector = if (isHybridMap) Icons.Filled.Map else Icons.Filled.SatelliteAlt,
                                            contentDescription = if (isHybridMap) "Standard map" else "Satellite map",
                                            tint = AdminTopBarText,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            text = if (isHybridMap) "Map" else "Satellite",
                                            color = AdminTopBarText,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }

                            LocationNavigationButton(
                                latitude = current.latitude,
                                longitude = current.longitude,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(end = 10.dp, bottom = 10.dp),
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        // Location Verification Card: Coordinates + Copy/Reset + Street View + Adjust Pin
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = palette.surface,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.LocationOn,
                                        contentDescription = null,
                                        tint = palette.primary,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        text = String.format(
                                            Locale.US,
                                            "%.5f, %.5f",
                                            current.latitude,
                                            current.longitude,
                                        ),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = palette.textPrimary,
                                    )
                                    if (hasMovedPin) {
                                        Surface(
                                            shape = CircleShape,
                                            color = palette.accent.copy(alpha = 0.24f),
                                        ) {
                                            Text(
                                                text = "Moved",
                                                color = palette.primary,
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.weight(1f))
                                    if (hasMovedPin) {
                                        val resetTarget = orig
                                        Surface(
                                            onClick = {
                                                markerDto = current.copy(
                                                    latitude = resetTarget.latitude,
                                                    longitude = resetTarget.longitude,
                                                )
                                                coordinatesValid = true
                                                focusMapOn(
                                                    resetTarget.latitude,
                                                    resetTarget.longitude,
                                                    if (isAdjustingPin) Locations.MARKER_ZOOM_DELTA else Locations.USER_ZOOM_DELTA,
                                                )
                                            },
                                            shape = CircleShape,
                                            color = palette.surfaceSecondary,
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Refresh,
                                                    contentDescription = "Reset pin location",
                                                    tint = palette.textSecondary,
                                                    modifier = Modifier.size(13.dp),
                                                )
                                                Text(
                                                    text = "Reset",
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = palette.textSecondary,
                                                )
                                            }
                                        }
                                    }
                                    Surface(
                                        onClick = {
                                            val coords = String.format(
                                                Locale.US,
                                                "%.6f, %.6f",
                                                current.latitude,
                                                current.longitude,
                                            )
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            clipboard?.setPrimaryClip(ClipData.newPlainText("Marker Coordinates", coords))
                                            copiedCoordinates = true
                                            scope.launch {
                                                delay(2000)
                                                copiedCoordinates = false
                                            }
                                        },
                                        shape = CircleShape,
                                        color = palette.surfaceSecondary,
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Icon(
                                                imageVector = if (copiedCoordinates) Icons.Filled.Check else Icons.Filled.ContentCopy,
                                                contentDescription = "Copy coordinates",
                                                tint = if (copiedCoordinates) palette.goGreen else palette.primary,
                                                modifier = Modifier.size(13.dp),
                                            )
                                            Text(
                                                text = if (copiedCoordinates) "Copied" else "Copy",
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (copiedCoordinates) palette.goGreen else palette.primary,
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Surface(
                                        onClick = {
                                            openGoogleStreetView(context, current.latitude, current.longitude)
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        color = palette.primary,
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 9.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Streetview,
                                                contentDescription = null,
                                                tint = palette.onPrimary,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "Street View",
                                                color = palette.onPrimary,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                    }

                                    Surface(
                                        onClick = {
                                            if (isAdjustingPin && !coordinatesValid) return@Surface
                                            isAdjustingPin = !isAdjustingPin
                                            if (isAdjustingPin) {
                                                focusMapOn(
                                                    current.latitude,
                                                    current.longitude,
                                                    Locations.MARKER_ZOOM_DELTA,
                                                )
                                            } else {
                                                isMapMoving = false
                                                coordinatesValid = true
                                            }
                                        },
                                        enabled = !submitting && !deleting && !(isAdjustingPin && !coordinatesValid),
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isAdjustingPin) palette.goGreen else palette.surfaceSecondary,
                                        border = if (isAdjustingPin) null else BorderStroke(1.dp, palette.borderSubtle),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 9.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = if (isAdjustingPin) Icons.Filled.Check else Icons.Filled.EditLocationAlt,
                                                contentDescription = null,
                                                tint = if (isAdjustingPin) palette.onGoGreen else palette.primary,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = if (isAdjustingPin) "Done Moving" else "Adjust Pin",
                                                color = if (isAdjustingPin) palette.onGoGreen else palette.primary,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                    }
                                }

                                if (isAdjustingPin) {
                                    Text(
                                        text = "Move the map above to position the pin, or enter coordinates below.",
                                        fontSize = 12.5.sp,
                                        lineHeight = 17.sp,
                                        color = palette.textSecondary,
                                    )
                                    CoordinateInputFields(
                                        latitude = current.latitude,
                                        longitude = current.longitude,
                                        enabled = !submitting && !deleting,
                                        onValidityChange = { coordinatesValid = it },
                                        onCoordinateChange = { newLat, newLng ->
                                            val latest = markerDto ?: current
                                            markerDto = latest.copy(
                                                latitude = newLat,
                                                longitude = newLng,
                                            )
                                            focusMapOn(newLat, newLng, Locations.MARKER_ZOOM_DELTA)
                                        },
                                    )
                                }
                            }
                        }

                        if (duplicateCandidates.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            DuplicateWarningCard(
                                candidates = duplicateCandidates,
                                photosBaseUrl = container.config.photosUrl,
                                expandedId = expandedDuplicateId,
                                onToggleExpand = { id ->
                                    expandedDuplicateId = if (expandedDuplicateId == id) null else id
                                },
                                verdicts = duplicateVerdicts,
                                judgingIds = judgingDuplicateIds,
                                llmAvailable = llmAvailable,
                                isModeratorMode = isModeratorMode,
                                isDismissing = isDismissingDuplicates,
                                onJudgeWithAi = { candidate ->
                                    scope.launch {
                                        judgingDuplicateIds = judgingDuplicateIds + candidate.marker.id
                                        val verdict = OnDeviceIntelligence.judgeDuplicate(
                                            nameA = current.name,
                                            descriptionA = current.description,
                                            ocrTextA = ocrResult?.rawText,
                                            nameB = candidate.marker.name,
                                            descriptionB = candidate.marker.description,
                                            distanceMeters = candidate.distanceMeters,
                                        )
                                        if (verdict != null) {
                                            duplicateVerdicts = duplicateVerdicts + (candidate.marker.id to verdict)
                                        } else {
                                            actionToast = "On-device AI isn't ready on this device right now."
                                        }
                                        judgingDuplicateIds = judgingDuplicateIds - candidate.marker.id
                                    }
                                },
                                onMergeWithCandidate = if (isModeratorMode && onMergeMarkers != null) {
                                    { candidate ->
                                        onMergeMarkers(candidate.marker, markerDto ?: current)
                                    }
                                } else {
                                    null
                                },
                                onDismissCandidates = if (isModeratorMode) {
                                    { otherIds ->
                                        scope.launch {
                                            isDismissingDuplicates = true
                                            runCatching {
                                                container.moderationApi.dismissDuplicates(
                                                    markerIds = otherIds,
                                                    anchorMarkerId = current.id,
                                                )
                                            }.onSuccess {
                                                dismissedCandidateIds = dismissedCandidateIds + otherIds
                                                if (expandedDuplicateId in otherIds) {
                                                    expandedDuplicateId = null
                                                }
                                                actionToast = if (otherIds.size == 1) {
                                                    "Marked as not a duplicate."
                                                } else {
                                                    "Marked ${otherIds.size} nearby markers as not duplicates."
                                                }
                                            }.onFailure { t ->
                                                error = t.message?.takeIf { it.isNotBlank() }
                                                    ?: "Failed to dismiss duplicate."
                                            }
                                            isDismissingDuplicates = false
                                        }
                                    }
                                } else {
                                    null
                                },
                            )
                        }

                        val photoUrls = current.displayPhotoUrls(container.config.photosUrl)
                        Spacer(modifier = Modifier.height(14.dp))
                        if (photoUrls.isEmpty()) {
                            NoPhotoSubmittedCallout()
                        } else {
                            PhotoCarousel(photoUrls = photoUrls, height = 210.dp)
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (photoUrls.isNotEmpty()) {
                                Surface(
                                    onClick = {
                                        scope.launch {
                                            ocrError = ""
                                            isScanningOcr = true
                                            ocrCleanedWithAi = false
                                            runCatching {
                                                OnDeviceIntelligence.extractPlaqueText(context, photoUrls.first())
                                            }.onSuccess { result ->
                                                if (result.rawText.isBlank()) {
                                                    ocrError = "No readable text found in this photo."
                                                    ocrResult = null
                                                } else {
                                                    ocrResult = result
                                                }
                                            }.onFailure { t ->
                                                ocrError = t.message?.takeIf { it.isNotBlank() }
                                                    ?: "Could not scan text from this photo."
                                            }
                                            isScanningOcr = false
                                        }
                                    },
                                    enabled = !isScanningOcr && !submitting && !deleting,
                                    shape = RoundedCornerShape(10.dp),
                                    color = palette.surfaceSecondary,
                                    border = BorderStroke(1.dp, palette.borderSubtle),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag(TestIds.ADMIN_SCAN_TEXT_BUTTON),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 9.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (isScanningOcr) {
                                            CircularProgressIndicator(
                                                color = palette.primary,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(14.dp),
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Filled.DocumentScanner,
                                                contentDescription = null,
                                                tint = palette.primary,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = if (isScanningOcr) "Scanning..." else "Scan Text",
                                            color = palette.primary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }

                            Surface(
                                onClick = {
                                    val query = "\"${current.name.trim()}\" louisiana historical marker"
                                    val encoded = runCatching { URLEncoder.encode(query, "UTF-8") }.getOrDefault(query)
                                    val url = "https://www.google.com/search?q=$encoded"
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                },
                                enabled = current.name.isNotBlank(),
                                shape = RoundedCornerShape(10.dp),
                                color = palette.surfaceSecondary,
                                border = BorderStroke(1.dp, palette.borderSubtle),
                                modifier = Modifier.weight(1f),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 9.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Search,
                                        contentDescription = null,
                                        tint = palette.primary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "Web Search",
                                        color = palette.primary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }

                        if (ocrError.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            LahmAlert(
                                alertText = ocrError,
                                onDismiss = { ocrError = "" },
                            )
                        }

                        ocrResult?.let { scanned ->
                            Spacer(modifier = Modifier.height(10.dp))
                            OcrResultCard(
                                result = scanned,
                                cleanedWithAi = ocrCleanedWithAi,
                                llmAvailable = llmAvailable,
                                isCleaningWithAi = isCleaningOcrWithAi,
                                onUseDescription = {
                                    val text = scanned.suggestedDescription.ifBlank { scanned.rawText }
                                    markerDto = (markerDto ?: current).copy(description = text)
                                    actionToast = "Applied scanned text to Description."
                                },
                                onUseTitle = {
                                    if (scanned.suggestedTitle.isNotBlank()) {
                                        markerDto = (markerDto ?: current).copy(name = scanned.suggestedTitle)
                                        actionToast = "Applied scanned title to Name."
                                    }
                                },
                                onCleanWithAi = {
                                    scope.launch {
                                        isCleaningOcrWithAi = true
                                        val cleaned = OnDeviceIntelligence.cleanPlaqueOcrText(scanned.rawText)
                                        if (cleaned != null) {
                                            ocrResult = PlaqueOcrResult(
                                                rawText = scanned.rawText,
                                                suggestedTitle = cleaned.first.ifBlank { scanned.suggestedTitle },
                                                suggestedDescription = cleaned.second,
                                            )
                                            ocrCleanedWithAi = true
                                        } else {
                                            actionToast = "On-device AI isn't ready on this device right now."
                                        }
                                        isCleaningOcrWithAi = false
                                    }
                                },
                                onCopy = {
                                    val text = scanned.suggestedDescription.ifBlank { scanned.rawText }
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    clipboard?.setPrimaryClip(ClipData.newPlainText("Scanned Plaque Text", text))
                                    actionToast = "Scanned text copied."
                                },
                                onDismiss = {
                                    ocrResult = null
                                    ocrCleanedWithAi = false
                                },
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = palette.surface,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            shadowElevation = 2.dp,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                            ) {
                                EditorialKicker(text = "MARKER DETAILS")
                                Spacer(modifier = Modifier.height(4.dp))

                                MarkerTypeSelector(
                                    selectedType = current.type,
                                    onSelect = { newType -> markerDto = current.copy(type = newType) },
                                    enabled = !submitting && !deleting,
                                )

                                FormGroup(
                                    label = "Name:",
                                    value = current.name,
                                    onValueChange = { newName -> markerDto = current.copy(name = newName) },
                                    inputTestTag = TestIds.MARKER_NAME_INPUT,
                                    enabled = !submitting && !deleting,
                                )

                                FormGroup(
                                    label = "Description:",
                                    value = current.description,
                                    onValueChange = { newDesc -> markerDto = current.copy(description = newDesc) },
                                    inputTestTag = TestIds.MARKER_DESCRIPTION_INPUT,
                                    multiline = true,
                                    minHeight = 120.dp,
                                    enabled = !submitting && !deleting,
                                )

                                Spacer(modifier = Modifier.height(16.dp))
                                LahmDivider()
                                Spacer(modifier = Modifier.height(12.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    FormLabel(text = "Approved:")
                                    Switch(
                                        checked = current.isApproved,
                                        onCheckedChange = { approved ->
                                            markerDto = current.copy(isApproved = approved)
                                        },
                                        enabled = !submitting && !deleting,
                                        modifier = Modifier.testTag(TestIds.ADMIN_APPROVED_SWITCH),
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = palette.onPrimary,
                                            checkedTrackColor = palette.primary,
                                            uncheckedThumbColor = palette.textSecondary,
                                            uncheckedTrackColor = palette.surfaceSecondary,
                                            uncheckedBorderColor = palette.borderSubtle,
                                        ),
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                        LahmButton(
                            text = if (submitting) "Submitting..." else "Submit",
                            color = palette.primary,
                            enabled = !submitting && !deleting && markerDto != null && coordinatesValid,
                            elevated = true,
                            onClick = { submitEdit() },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        if (isModeratorMode) {
                            Spacer(modifier = Modifier.height(16.dp))
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                color = palette.surface,
                                border = BorderStroke(1.dp, palette.alert.copy(alpha = 0.35f)),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(18.dp),
                                ) {
                                    EditorialKicker(text = "DANGER ZONE")
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "Permanently remove this marker and its associated review records from the archive.",
                                        fontSize = 13.sp,
                                        lineHeight = 19.sp,
                                        color = palette.textSecondary,
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    LahmButton(
                                        text = if (deleting) "Deleting..." else "Delete Marker",
                                        color = palette.alert,
                                        enabled = !submitting && !deleting,
                                        onClick = { showDeleteConfirm = true },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(24.dp))
                    }
                }
            }

            ToastBanner(
                message = actionToast,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 16.dp),
            )

            if (showDeleteConfirm && markerDto != null) {
                val target = markerDto!!
                if (target.hasSubmitter) {
                    DeleteMarkerReasonDialog(
                        markerId = target.id,
                        markerName = target.name.ifBlank { "this marker" },
                        submitterDisplayName = target.submittedByDisplayName,
                        onConfirmDelete = { reason ->
                            showDeleteConfirm = false
                            deleteMarker(reason)
                        },
                        onDismiss = { showDeleteConfirm = false },
                    )
                } else {
                    ConfirmDialog(
                        message = "Delete \"${target.name.ifBlank { "this marker" }}\" (#${target.id})? This action cannot be undone.",
                        onConfirm = { deleteMarker(null) },
                        onDismiss = { showDeleteConfirm = false },
                    )
                }
            }
        }
    }
}

@Composable
fun DeleteMarkerReasonDialog(
    markerId: Int,
    markerName: String,
    submitterDisplayName: String?,
    onConfirmDelete: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = lahmPalette
    var reasonText by remember { mutableStateOf("") }
    val quickReasons = remember {
        listOf(
            "Duplicate of an existing marker",
            "Not a historical marker",
            "Photo is unreadable or missing",
        )
    }
    val submitterLabel = submitterDisplayName?.trim()?.takeIf { it.isNotEmpty() } ?: "the submitter"

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textSecondary,
        title = {
            Text(
                text = "Delete Marker?",
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Permanently remove \"$markerName\" (#$markerId)?",
                    color = palette.textPrimary,
                    fontSize = 14.sp,
                )
                Text(
                    text = "Leave an optional note for $submitterLabel — it will appear under their Authored submissions.",
                    fontSize = 12.5.sp,
                    color = palette.textSecondary,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    quickReasons.forEach { chip ->
                        val selected = reasonText == chip
                        Surface(
                            onClick = { reasonText = chip },
                            shape = CircleShape,
                            color = if (selected) palette.primary else palette.surfaceSecondary,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                        ) {
                            Text(
                                text = chip,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) palette.onPrimary else palette.primary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
                androidx.compose.material3.OutlinedTextField(
                    value = reasonText,
                    onValueChange = { reasonText = it },
                    label = { Text("Note for submitter (optional)") },
                    placeholder = { Text("e.g. Already mapped nearby") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(
                onClick = {
                    val trimmed = reasonText.trim().ifBlank { null }
                    onConfirmDelete(trimmed)
                },
            ) {
                Text("Delete Marker", color = palette.alert, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text("Cancel", color = palette.textSecondary)
            }
        },
    )
}

@Composable
private fun NoPhotoSubmittedCallout() {
    val palette = lahmPalette
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = palette.warning.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, palette.warning.copy(alpha = 0.42f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.ImageNotSupported,
                contentDescription = null,
                tint = palette.warning,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(18.dp),
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "No Photo Submitted",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                )
                Text(
                    text = "Verify plaque location via Street View or Web Search before approving.",
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    color = palette.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun OcrResultCard(
    result: PlaqueOcrResult,
    cleanedWithAi: Boolean,
    llmAvailable: Boolean,
    isCleaningWithAi: Boolean,
    onUseDescription: () -> Unit,
    onUseTitle: () -> Unit,
    onCleanWithAi: () -> Unit,
    onCopy: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = lahmPalette
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.primary.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = if (cleanedWithAi) Icons.Filled.AutoAwesome else Icons.Filled.DocumentScanner,
                        contentDescription = null,
                        tint = palette.primary,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = if (cleanedWithAi) "SCANNED PLAQUE TEXT (AI CLEANED)" else "SCANNED PLAQUE TEXT",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        color = palette.textSecondary,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(28.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Dismiss scanned text",
                        tint = palette.textSecondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = palette.surfaceSecondary,
            ) {
                Text(
                    text = result.suggestedDescription.ifBlank { result.rawText },
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = palette.textPrimary,
                    modifier = Modifier.padding(10.dp),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    onClick = onUseDescription,
                    shape = CircleShape,
                    color = palette.primary,
                ) {
                    Text(
                        text = "Use Description",
                        color = palette.onPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }

                if (result.suggestedTitle.isNotBlank()) {
                    Surface(
                        onClick = onUseTitle,
                        shape = CircleShape,
                        color = palette.surfaceSecondary,
                        border = BorderStroke(1.dp, palette.borderSubtle),
                    ) {
                        Text(
                            text = "Use Title",
                            color = palette.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }

                if (llmAvailable && !cleanedWithAi) {
                    Surface(
                        onClick = onCleanWithAi,
                        enabled = !isCleaningWithAi,
                        shape = CircleShape,
                        color = palette.accent.copy(alpha = 0.22f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = palette.primary,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = if (isCleaningWithAi) "Cleaning..." else "Clean with AI",
                                color = palette.primary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                Surface(
                    onClick = onCopy,
                    shape = CircleShape,
                    color = palette.surfaceSecondary,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = null,
                            tint = palette.textSecondary,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = "Copy",
                            color = palette.textSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DuplicateWarningCard(
    candidates: List<DuplicateCandidate>,
    photosBaseUrl: String,
    expandedId: Int?,
    onToggleExpand: (Int) -> Unit,
    verdicts: Map<Int, SemanticDuplicateVerdict>,
    judgingIds: Set<Int>,
    llmAvailable: Boolean,
    isModeratorMode: Boolean,
    isDismissing: Boolean,
    onJudgeWithAi: (DuplicateCandidate) -> Unit,
    onMergeWithCandidate: ((DuplicateCandidate) -> Unit)?,
    onDismissCandidates: ((List<Int>) -> Unit)?,
) {
    val palette = lahmPalette
    val hasHigh = candidates.any { it.confidence == DuplicateConfidence.HIGH }
    val accentColor = if (hasHigh) palette.alert else palette.warning

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(TestIds.ADMIN_DUPLICATE_CARD),
        shape = RoundedCornerShape(14.dp),
        color = accentColor.copy(alpha = 0.10f),
        border = BorderStroke(1.2.dp, accentColor.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(18.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = if (hasHigh) "POSSIBLE DUPLICATE NEARBY" else "NEARBY APPROVED MARKERS",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        color = accentColor,
                    )
                    Text(
                        text = "${candidates.size} existing ${if (candidates.size == 1) "marker" else "markers"} found — tap to compare",
                        fontSize = 12.5.sp,
                        color = palette.textSecondary,
                    )
                }
            }

            candidates.forEach { candidate ->
                val isExpanded = expandedId == candidate.marker.id
                val verdict = verdicts[candidate.marker.id]
                val isJudging = candidate.marker.id in judgingIds
                val photoUrls = candidate.marker.displayPhotoUrls(photosBaseUrl)
                val confColor = when (candidate.confidence) {
                    DuplicateConfidence.HIGH -> palette.alert
                    DuplicateConfidence.MEDIUM -> palette.warning
                    DuplicateConfidence.LOW -> palette.textSecondary
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleExpand(candidate.marker.id) },
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.surfaceSecondary),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (photoUrls.isNotEmpty()) {
                                    AsyncImage(
                                        model = photoUrls.first(),
                                        contentDescription = candidate.marker.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                } else {
                                    MarkerIconPlaque(type = candidate.marker.type, size = 22.dp)
                                }
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = candidate.marker.name,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = confColor.copy(alpha = 0.15f),
                                    ) {
                                        Text(
                                            text = candidate.confidence.name,
                                            color = confColor,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }

                                Text(
                                    text = candidate.reason,
                                    fontSize = 12.sp,
                                    color = palette.textSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )

                                if (verdict != null) {
                                    val vColor = when (verdict.kind) {
                                        SemanticVerdictKind.LIKELY_DUPLICATE -> palette.alert
                                        SemanticVerdictKind.SAME_SITE_DIFFERENT_PLAQUE -> palette.goGreen
                                        SemanticVerdictKind.DISTINCT -> palette.textSecondary
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.AutoAwesome,
                                            contentDescription = null,
                                            tint = vColor,
                                            modifier = Modifier.size(12.dp),
                                        )
                                        Text(
                                            text = "${verdict.kind.label}: ${verdict.reason}",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = vColor,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }

                            Icon(
                                imageVector = if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = if (isExpanded) "Collapse" else "Expand",
                                tint = palette.textSecondary,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(18.dp),
                            )
                        }

                        if (isExpanded) {
                            if (photoUrls.isNotEmpty()) {
                                PhotoCarousel(photoUrls = photoUrls, height = 150.dp)
                            }
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp),
                                color = palette.surfaceSecondary,
                            ) {
                                Text(
                                    text = candidate.marker.description.ifBlank { "(No description)" },
                                    fontSize = 12.5.sp,
                                    lineHeight = 18.sp,
                                    color = palette.textPrimary,
                                    modifier = Modifier.padding(9.dp),
                                )
                            }
                            if (llmAvailable && verdict == null) {
                                Surface(
                                    onClick = { onJudgeWithAi(candidate) },
                                    enabled = !isJudging,
                                    shape = CircleShape,
                                    color = palette.accent.copy(alpha = 0.22f),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        if (isJudging) {
                                            CircularProgressIndicator(
                                                color = palette.primary,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(13.dp),
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Filled.AutoAwesome,
                                                contentDescription = null,
                                                tint = palette.primary,
                                                modifier = Modifier.size(13.dp),
                                            )
                                        }
                                        Text(
                                            text = if (isJudging) "Checking on-device..." else "Compare with On-Device AI",
                                            color = palette.primary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                            if (isModeratorMode && (onMergeWithCandidate != null || onDismissCandidates != null)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (onMergeWithCandidate != null) {
                                        Surface(
                                            onClick = { onMergeWithCandidate(candidate) },
                                            enabled = !isDismissing,
                                            shape = CircleShape,
                                            color = palette.primary,
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag(TestIds.DUPLICATE_MERGE_BUTTON),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(vertical = 7.dp),
                                                horizontalArrangement = Arrangement.Center,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Filled.CallMerge,
                                                    contentDescription = null,
                                                    tint = palette.onPrimary,
                                                    modifier = Modifier.size(14.dp),
                                                )
                                                Spacer(modifier = Modifier.width(5.dp))
                                                Text(
                                                    text = "Merge",
                                                    color = palette.onPrimary,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                            }
                                        }
                                    }
                                    if (onDismissCandidates != null) {
                                        Surface(
                                            onClick = { onDismissCandidates(listOf(candidate.marker.id)) },
                                            enabled = !isDismissing,
                                            shape = CircleShape,
                                            color = palette.surfaceSecondary,
                                            border = BorderStroke(1.dp, palette.borderSubtle),
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag(TestIds.DUPLICATE_NOT_DUPLICATES_BUTTON),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(vertical = 7.dp),
                                                horizontalArrangement = Arrangement.Center,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.ThumbUp,
                                                    contentDescription = null,
                                                    tint = palette.textSecondary,
                                                    modifier = Modifier.size(13.dp),
                                                )
                                                Spacer(modifier = Modifier.width(5.dp))
                                                Text(
                                                    text = "Not Duplicate",
                                                    color = palette.textSecondary,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (isModeratorMode && onDismissCandidates != null && candidates.size >= 2) {
                Surface(
                    onClick = { onDismissCandidates(candidates.map { it.marker.id }) },
                    enabled = !isDismissing,
                    shape = RoundedCornerShape(10.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ThumbUp,
                            contentDescription = null,
                            tint = palette.textSecondary,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isDismissing) "Saving..." else "Not a duplicate of any (${candidates.size})",
                            color = palette.textSecondary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

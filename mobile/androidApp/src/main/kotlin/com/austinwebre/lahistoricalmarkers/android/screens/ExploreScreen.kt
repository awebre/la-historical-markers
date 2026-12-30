package com.austinwebre.lahistoricalmarkers.android.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import com.austinwebre.lahistoricalmarkers.AppContainer
import com.austinwebre.lahistoricalmarkers.android.ExploreContextualAction
import com.austinwebre.lahistoricalmarkers.android.components.CenteredTargetMapPin
import com.austinwebre.lahistoricalmarkers.android.components.DetachedFloatingOrb
import com.austinwebre.lahistoricalmarkers.android.components.EdgeToEdgeDialogWindowEffect
import com.austinwebre.lahistoricalmarkers.android.components.EditorialKicker
import com.austinwebre.lahistoricalmarkers.android.components.FloatingActionBar
import com.austinwebre.lahistoricalmarkers.android.components.ImagePreviewPicker
import com.austinwebre.lahistoricalmarkers.android.components.LOCATION_PERMISSIONS
import com.austinwebre.lahistoricalmarkers.android.components.LahmAlert
import com.austinwebre.lahistoricalmarkers.android.components.LahmButton
import com.austinwebre.lahistoricalmarkers.android.components.LahmCardBadge
import com.austinwebre.lahistoricalmarkers.android.components.LahmDivider
import com.austinwebre.lahistoricalmarkers.android.components.LahmMapView
import com.austinwebre.lahistoricalmarkers.android.components.LocationWatcherEffect
import com.austinwebre.lahistoricalmarkers.android.components.MapPin
import com.austinwebre.lahistoricalmarkers.android.components.MarkerIconPlaque
import com.austinwebre.lahistoricalmarkers.android.components.PhotoCarousel
import com.austinwebre.lahistoricalmarkers.android.components.PhotoSelectionManager
import com.austinwebre.lahistoricalmarkers.android.components.ToastBanner
import com.austinwebre.lahistoricalmarkers.android.components.fetchCurrentLocation
import com.austinwebre.lahistoricalmarkers.android.components.hasLocationPermission
import com.austinwebre.lahistoricalmarkers.android.theme.lahmPalette
import com.austinwebre.lahistoricalmarkers.domain.DistanceFormatter
import com.austinwebre.lahistoricalmarkers.domain.Locations
import com.austinwebre.lahistoricalmarkers.domain.MarkerTypeHelpers
import com.austinwebre.lahistoricalmarkers.domain.TestIds
import com.austinwebre.lahistoricalmarkers.model.DraftMarker
import com.austinwebre.lahistoricalmarkers.model.MarkerDto
import com.austinwebre.lahistoricalmarkers.model.MarkerFilterOption
import com.austinwebre.lahistoricalmarkers.model.MarkerType
import com.austinwebre.lahistoricalmarkers.model.RegionDto
import com.austinwebre.lahistoricalmarkers.model.SavedMarker
import com.austinwebre.lahistoricalmarkers.model.UserLocationDto
import com.austinwebre.lahistoricalmarkers.photos.PhotoUploadStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class SheetDetent { PEEK, MEDIUM, EXPANDED }

@Composable
fun ExploreScreen(
    container: AppContainer,
    isTabVisible: Boolean = true,
    pendingResumeDraft: DraftMarker? = null,
    onResumeDraftConsumed: () -> Unit = {},
    deletedDraftId: String? = null,
    deletedDraftNonce: Int = 0,
    pendingOpenMarkerId: Int? = null,
    onOpenMarkerConsumed: () -> Unit = {},
    onOpenDraftsList: () -> Unit = {},
    onContextualActionChange: (ExploreContextualAction) -> Unit = {},
) {
    val context = LocalContext.current
    val palette = lahmPalette
    val exploreScope = rememberCoroutineScope()

    var region by remember { mutableStateOf(Locations.defaultRegion) }
    var targetRegion by remember { mutableStateOf(Locations.defaultRegion) }
    var mapRegionVersion by remember { mutableIntStateOf(0) }
    var lastRegion by remember { mutableStateOf(Locations.defaultRegion) }

    var debouncedRegion by remember { mutableStateOf(Locations.defaultRegion) }
    var userLocation by remember { mutableStateOf<UserLocationDto?>(null) }
    var debouncedUserLocation by remember { mutableStateOf<UserLocationDto?>(null) }
    var locationPermissionGranted by remember { mutableStateOf(hasLocationPermission(context)) }

    var filters by remember { mutableStateOf(MarkerTypeHelpers.defaultFilters()) }
    var cachedMarkers by remember { mutableStateOf<List<MarkerDto>?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var hasError by remember { mutableStateOf(false) }
    var fetchAttempt by remember { mutableIntStateOf(0) }

    var selectedMarker by remember { mutableStateOf<MarkerDto?>(null) }
    var isAdding by remember { mutableStateOf(false) }
    var activeDraft by remember { mutableStateOf<DraftMarker?>(null) }
    var confirmReplaceDraft by remember { mutableStateOf<DraftMarker?>(null) }
    var submitSessionKey by remember { mutableIntStateOf(0) }
    var newMarkerLocation by remember { mutableStateOf<UserLocationDto?>(null) }
    var submitSheetCompact by remember { mutableStateOf(true) }
    var isManualLocationStep by remember { mutableStateOf(false) }
    var showNewMarkerPin by remember { mutableStateOf(false) }

    var sheetDetent by remember { mutableStateOf(SheetDetent.MEDIUM) }
    var viewportHeightDp by remember { mutableStateOf(860f) }
    var searchModalVisible by remember { mutableStateOf(false) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val dockClearance = 86.dp + navBarBottom

    fun animateMapTo(newRegion: RegionDto) {
        targetRegion = newRegion
        region = newRegion
        mapRegionVersion++
    }

    fun estimatedSheetHeightDp(
        isAddingMode: Boolean,
        isCompactSubmit: Boolean,
        isDetailMode: Boolean,
        detent: SheetDetent,
    ): Float {
        val h = viewportHeightDp.coerceAtLeast(320f)
        val top = statusBarTop.value
        val peek = maxOf(dockClearance.value + 76f, h * 0.22f).coerceAtMost((h - top - 78f).coerceAtLeast(160f))
        val mediumMax = (h - top - 64f).coerceAtLeast(peek)
        val medium = when {
            isAddingMode && isCompactSubmit -> (h * 0.48f).coerceIn(peek, mediumMax)
            isAddingMode -> (h * 0.81f).coerceIn(peek, (h - top - 92f).coerceAtLeast(peek))
            isDetailMode -> (h * 0.67f).coerceIn(minOf(450f, mediumMax).coerceAtLeast(peek), mediumMax)
            else -> (h * 0.45f).coerceIn(minOf(330f, h * 0.50f).coerceAtLeast(peek), (h * 0.50f).coerceAtLeast(peek))
        }
        val expanded = if (isAddingMode || isDetailMode) {
            (h * 0.85f).coerceAtMost((h - top - 78f).coerceAtLeast(medium)).coerceAtLeast(medium)
        } else {
            (h * 0.78f).coerceAtMost((h - top - 88f).coerceAtLeast(medium)).coerceAtLeast(medium)
        }
        return when (detent) {
            SheetDetent.PEEK -> peek
            SheetDetent.MEDIUM -> medium
            SheetDetent.EXPANDED -> expanded
        }
    }

    var isManualPinMoving by remember { mutableStateOf(false) }

    fun navigateToLocation(
        loc: UserLocationDto?,
        zoomDelta: Double = Locations.MARKER_ZOOM_DELTA,
        compactOverride: Boolean? = null,
        detentOverride: SheetDetent? = null,
        saveLastRegion: Boolean = true,
    ) {
        if (loc != null) {
            if (saveLastRegion && selectedMarker == null && !isAdding) {
                lastRegion = region
            }
            val isCompact = compactOverride ?: submitSheetCompact
            val detent = detentOverride ?: sheetDetent
            val h = viewportHeightDp.coerceAtLeast(320f)
            val sheetH = estimatedSheetHeightDp(
                isAddingMode = isAdding,
                isCompactSubmit = isCompact,
                isDetailMode = isAdding || selectedMarker != null,
                detent = detent,
            )
            // Exact Web Mercator framing: center the bottom-anchored ~42dp pin cleanly inside
            // [statusBarTop + 6dp, screenHeight - sheetH]. Since regionToZoom(delta) maps delta
            // across 256dp, latDegPerDp = (delta / 256.0) * cos(lat).
            val visibleTop = statusBarTop.value + 6f
            val visibleBottom = maxOf(visibleTop + 56f, h - sheetH)
            val targetAnchorY = (visibleTop + visibleBottom) / 2f + 18f
            val shiftDp = (h / 2f - targetAnchorY).coerceAtLeast(0f)
            val cosLat = kotlin.math.cos(Math.toRadians(loc.latitude)).coerceAtLeast(0.2)
            val latShift = shiftDp * (zoomDelta / 256.0) * cosLat

            animateMapTo(
                RegionDto(
                    latitude = loc.latitude - latShift,
                    longitude = loc.longitude,
                    latitudeDelta = zoomDelta,
                    longitudeDelta = zoomDelta,
                ),
            )
        } else {
            animateMapTo(lastRegion)
        }
    }

    fun selectMarkerAndNavigate(marker: MarkerDto?) {
        if (marker != null) {
            if (selectedMarker == null) {
                lastRegion = region
            }
            selectedMarker = marker
            sheetDetent = SheetDetent.MEDIUM
            navigateToLocation(
                loc = UserLocationDto(marker.latitude, marker.longitude),
                zoomDelta = Locations.MARKER_ZOOM_DELTA,
                detentOverride = SheetDetent.MEDIUM,
                saveLastRegion = false,
            )
        } else {
            selectedMarker = null
            sheetDetent = SheetDetent.MEDIUM
            animateMapTo(lastRegion)
        }
    }

    LaunchedEffect(sheetDetent) {
        if (isAdding && showNewMarkerPin && newMarkerLocation != null) {
            navigateToLocation(
                loc = newMarkerLocation,
                zoomDelta = Locations.MARKER_ZOOM_DELTA,
                compactOverride = submitSheetCompact,
                detentOverride = sheetDetent,
                saveLastRegion = false,
            )
        } else if (selectedMarker != null) {
            val m = selectedMarker!!
            navigateToLocation(
                loc = UserLocationDto(m.latitude, m.longitude),
                zoomDelta = Locations.MARKER_ZOOM_DELTA,
                detentOverride = sheetDetent,
                saveLastRegion = false,
            )
        }
    }

    // Sync contextual FAB state with MainActivity's floating expressive dock
    LaunchedEffect(isTabVisible, isAdding, selectedMarker) {
        if (!isTabVisible) return@LaunchedEffect
        val action = when {
            isAdding -> ExploreContextualAction.None
            selectedMarker != null -> {
                val m = selectedMarker!!
                ExploreContextualAction.NavigateToMarker(m.latitude, m.longitude)
            }
            else -> ExploreContextualAction.AddMarker(
                onClick = {
                    lastRegion = region
                    activeDraft = null
                    submitSessionKey++
                    submitSheetCompact = true
                    isManualLocationStep = false
                    showNewMarkerPin = false
                    isAdding = true
                    sheetDetent = SheetDetent.MEDIUM
                    userLocation?.let { loc ->
                        navigateToLocation(
                            loc = loc,
                            zoomDelta = Locations.USER_ZOOM_DELTA,
                            compactOverride = true,
                            saveLastRegion = false,
                        )
                    }
                },
            )
        }
        onContextualActionChange(action)
    }

    fun startResumeDraft(draft: DraftMarker) {
        val draftLoc = if (draft.latitude != null && draft.longitude != null) {
            UserLocationDto(draft.latitude!!, draft.longitude!!)
        } else {
            null
        }
        selectedMarker = null
        lastRegion = region
        activeDraft = draft
        submitSessionKey++
        newMarkerLocation = draftLoc
        submitSheetCompact = false
        isManualLocationStep = false
        showNewMarkerPin = draftLoc != null
        isAdding = true
        sheetDetent = SheetDetent.MEDIUM
        if (draftLoc != null) {
            navigateToLocation(
                loc = draftLoc,
                zoomDelta = Locations.MARKER_ZOOM_DELTA,
                compactOverride = false,
                detentOverride = SheetDetent.MEDIUM,
                saveLastRegion = false,
            )
        }
    }

    LaunchedEffect(pendingResumeDraft?.id) {
        val draft = pendingResumeDraft ?: return@LaunchedEffect
        onResumeDraftConsumed()
        if (isAdding && activeDraft?.id != draft.id) {
            confirmReplaceDraft = draft
        } else {
            startResumeDraft(draft)
        }
    }

    LaunchedEffect(deletedDraftNonce) {
        if (deletedDraftNonce > 0 && isAdding && activeDraft?.id != null && activeDraft?.id == deletedDraftId) {
            isAdding = false
            activeDraft = null
            newMarkerLocation = null
            submitSheetCompact = true
            isManualLocationStep = false
            showNewMarkerPin = false
            sheetDetent = SheetDetent.MEDIUM
        }
    }

    LaunchedEffect(pendingOpenMarkerId) {
        val markerId = pendingOpenMarkerId ?: return@LaunchedEffect
        onOpenMarkerConsumed()
        exploreScope.launch {
            val fetched = runCatching { container.api.getMarkerById(markerId) }.getOrNull() ?: return@launch
            isAdding = false
            activeDraft = null
            newMarkerLocation = null
            submitSheetCompact = true
            isManualLocationStep = false
            showNewMarkerPin = false
            selectedMarker = fetched
            sheetDetent = SheetDetent.MEDIUM
            navigateToLocation(
                loc = UserLocationDto(fetched.latitude, fetched.longitude),
                zoomDelta = Locations.MARKER_ZOOM_DELTA,
                compactOverride = false,
                detentOverride = SheetDetent.MEDIUM,
                saveLastRegion = false,
            )
        }
    }

    fun visiblePinTargetYDp(
        isAddingMode: Boolean = isAdding,
        isCompactSubmit: Boolean = submitSheetCompact,
        detent: SheetDetent = sheetDetent,
    ): Float {
        val h = viewportHeightDp
        val sheetH = estimatedSheetHeightDp(
            isAddingMode = isAddingMode,
            isCompactSubmit = isCompactSubmit,
            isDetailMode = isAddingMode || selectedMarker != null,
            detent = detent,
        )
        val visibleTop = statusBarTop.value + 6f
        val visibleBottom = maxOf(visibleTop + 56f, h - sheetH)
        return (visibleTop + visibleBottom) / 2f + 18f
    }

    fun pinLocationForCameraRegion(updatedRegion: RegionDto): UserLocationDto {
        val h = viewportHeightDp
        val targetAnchorY = visiblePinTargetYDp()
        val shiftFraction = ((h / 2f - targetAnchorY) / h.coerceAtLeast(1f)).coerceAtLeast(0f)
        val pinLat = (updatedRegion.latitude + shiftFraction * updatedRegion.latitudeDelta)
            .coerceIn(-90.0, 90.0)
        return UserLocationDto(latitude = pinLat, longitude = updatedRegion.longitude)
    }

    // Request foreground location permission on mount and animate to user location
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val granted = results.values.any { it } || hasLocationPermission(context)
        locationPermissionGranted = granted
        if (granted) {
            fetchCurrentLocation(context) { loc ->
                userLocation = loc
                navigateToLocation(
                    loc = loc,
                    zoomDelta = Locations.USER_ZOOM_DELTA,
                    saveLastRegion = false,
                )
            }
        }
    }

    fun recenterOnUserLocation() {
        val applyRecenter: (UserLocationDto) -> Unit = { loc ->
            if (isAdding && isManualLocationStep) {
                newMarkerLocation = loc
            }
            navigateToLocation(
                loc = loc,
                zoomDelta = Locations.USER_ZOOM_DELTA,
                saveLastRegion = false,
            )
        }
        val existing = userLocation
        if (existing != null) {
            applyRecenter(existing)
        } else if (hasLocationPermission(context)) {
            fetchCurrentLocation(context) { loc ->
                userLocation = loc
                applyRecenter(loc)
            }
        } else {
            locationPermissionLauncher.launch(LOCATION_PERMISSIONS)
        }
    }

    LaunchedEffect(Unit) {
        if (hasLocationPermission(context)) {
            locationPermissionGranted = true
            fetchCurrentLocation(context) { loc ->
                userLocation = loc
                navigateToLocation(
                    loc = loc,
                    zoomDelta = Locations.USER_ZOOM_DELTA,
                    saveLastRegion = false,
                )
            }
        } else {
            locationPermissionLauncher.launch(LOCATION_PERMISSIONS)
        }
    }

    LocationWatcherEffect(
        enabled = isTabVisible && locationPermissionGranted,
        onLocationUpdate = { loc -> userLocation = loc },
    )

    // 500ms region debounce
    LaunchedEffect(region) {
        delay(500)
        debouncedRegion = region
    }

    // 1000ms userLocation debounce
    LaunchedEffect(userLocation) {
        delay(1000)
        debouncedUserLocation = userLocation
    }

    // Toast auto-dismiss after 3000ms
    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(3000)
            toastMessage = null
        }
    }

    // Fetch markers when debounced region, userLocation, filters, or manual retry change
    val activeTypeFilters = remember(filters) {
        filters.filter { it.isSelected }.map { it.type }
    }
    LaunchedEffect(debouncedRegion, debouncedUserLocation, activeTypeFilters, fetchAttempt) {
        isLoading = true
        hasError = false
        runCatching {
            container.api.getMarkersByRegion(
                region = debouncedRegion,
                userLocation = debouncedUserLocation,
                typeFilters = activeTypeFilters,
            )
        }.onSuccess { fetched ->
            cachedMarkers = fetched
            isLoading = false
        }.onFailure {
            hasError = true
            isLoading = false
        }
    }

    val mapPins = remember(cachedMarkers, isAdding) {
        if (isAdding) {
            emptyList()
        } else {
            cachedMarkers.orEmpty().map { m ->
                MapPin(
                    id = m.id,
                    title = m.name,
                    snippet = m.description,
                    latitude = m.latitude,
                    longitude = m.longitude,
                    type = m.type,
                )
            }
        }
    }

    val isDetailOrSubmit = isAdding || selectedMarker != null

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .imePadding(),
    ) {
        val screenHeight = maxHeight
        val isImeOpenNow = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        LaunchedEffect(screenHeight, isImeOpenNow) {
            if (!isImeOpenNow && screenHeight.value > 320f) {
                viewportHeightDp = screenHeight.value
            }
        }

        // 1. Full-bleed edge-to-edge Map (unmounted while hidden to avoid SurfaceView punch-through)
        if (isTabVisible) {
            LahmMapView(
                region = targetRegion,
                regionVersion = mapRegionVersion,
                pins = mapPins,
                singlePin = if (isAdding && showNewMarkerPin && !isManualLocationStep) newMarkerLocation else null,
                showsUserLocation = true,
                userLocation = userLocation,
                onCameraMovingChange = { moving ->
                    if (isAdding && isManualLocationStep) {
                        isManualPinMoving = moving
                    }
                },
                onCameraMove = { movingRegion ->
                    if (isAdding && isManualLocationStep) {
                        newMarkerLocation = pinLocationForCameraRegion(movingRegion)
                    }
                },
                onRegionChangeComplete = { updatedRegion ->
                    region = updatedRegion
                },
                onPinCalloutClick = { pin ->
                    val found = cachedMarkers?.firstOrNull { it.id == pin.id }
                    if (found != null) {
                        selectMarkerAndNavigate(found)
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .testTag(TestIds.EXPLORE_MAP),
            )
        }

        if (isAdding && isManualLocationStep) {
            val pinOffsetY = (visiblePinTargetYDp() - viewportHeightDp / 2f).dp
            CenteredTargetMapPin(
                type = MarkerType.OFFICIAL,
                isMoving = isManualPinMoving,
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(y = pinOffsetY)
                    .zIndex(8f),
            )
        }

        // 2. Top-right Floating Recenter Location Button
        Surface(
            onClick = { recenterOnUserLocation() },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 12.dp, end = 14.dp)
                .size(42.dp)
                .zIndex(15f),
            shape = CircleShape,
            color = palette.surface.copy(alpha = 0.95f),
            border = BorderStroke(1.dp, palette.borderSubtle),
            shadowElevation = 6.dp,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.MyLocation,
                    contentDescription = "Recenter on my location",
                    tint = palette.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        // 3 & 4. Isolated Draggable Bottom Overlay (Floating Search/Filter + Field Guide Sheet)
        ExploreBottomOverlay(
            screenHeight = screenHeight,
            statusBarTop = statusBarTop,
            dockClearance = dockClearance,
            isDetailOrSubmit = isDetailOrSubmit,
            isAdding = isAdding,
            submitSheetCompact = isAdding && submitSheetCompact,
            sheetDetent = sheetDetent,
            onSheetDetentChange = { sheetDetent = it },
            filters = filters,
            onToggleFilter = { type ->
                filters = MarkerTypeHelpers.toggleFilter(filters, type)
            },
            onSearchClick = { searchModalVisible = true },
            modifier = Modifier
                .fillMaxSize()
                .zIndex(10f),
        ) { sheetDragModifier ->
            when {
                isAdding -> androidx.compose.runtime.key(submitSessionKey) {
                    SubmitMarkerView(
                        container = container,
                        initialUserLocation = userLocation,
                        initialDraft = activeDraft,
                        isScreenActive = isTabVisible,
                        location = newMarkerLocation,
                        onCancel = {
                            isAdding = false
                            activeDraft = null
                            submitSheetCompact = true
                            isManualLocationStep = false
                            showNewMarkerPin = false
                            newMarkerLocation = null
                            sheetDetent = SheetDetent.MEDIUM
                            navigateToLocation(null, saveLastRegion = false)
                        },
                        onDraftSaved = { savedDraft ->
                            isAdding = false
                            activeDraft = null
                            submitSheetCompact = true
                            isManualLocationStep = false
                            showNewMarkerPin = false
                            newMarkerLocation = null
                            sheetDetent = SheetDetent.MEDIUM
                            navigateToLocation(null, saveLastRegion = false)
                            toastMessage = "Draft saved: ${savedDraft.displayTitle}"
                        },
                        onResumeExistingDraft = { draft ->
                            startResumeDraft(draft)
                        },
                        onOpenDraftsList = {
                            isAdding = false
                            activeDraft = null
                            submitSheetCompact = true
                            isManualLocationStep = false
                            showNewMarkerPin = false
                            newMarkerLocation = null
                            sheetDetent = SheetDetent.MEDIUM
                            onOpenDraftsList()
                        },
                        onSuccess = { submittedName ->
                            isAdding = false
                            activeDraft = null
                            submitSheetCompact = true
                            isManualLocationStep = false
                            showNewMarkerPin = false
                            newMarkerLocation = null
                            sheetDetent = SheetDetent.MEDIUM
                            navigateToLocation(null, saveLastRegion = false)
                            toastMessage = "We received your submission of $submittedName"
                            fetchAttempt++
                        },
                    onLocationChange = { loc, shouldFocus, zoomDelta ->
                        newMarkerLocation = loc
                        if (shouldFocus && loc != null) {
                            navigateToLocation(
                                loc = loc,
                                zoomDelta = zoomDelta ?: Locations.MARKER_ZOOM_DELTA,
                                compactOverride = submitSheetCompact,
                                saveLastRegion = false,
                            )
                        }
                    },
                    onStepPresentationChange = { isCompact, isManual, showPin, focusZoomDelta ->
                        val compactChanged = submitSheetCompact != isCompact
                        submitSheetCompact = isCompact
                        isManualLocationStep = isManual
                        showNewMarkerPin = showPin
                        if (compactChanged) {
                            sheetDetent = SheetDetent.MEDIUM
                        }
                        if (showPin) {
                            val loc = newMarkerLocation
                            if (loc != null && (compactChanged || focusZoomDelta != null)) {
                                navigateToLocation(
                                    loc = loc,
                                    zoomDelta = focusZoomDelta ?: Locations.MARKER_ZOOM_DELTA,
                                    compactOverride = isCompact,
                                    detentOverride = if (compactChanged) SheetDetent.MEDIUM else sheetDetent,
                                    saveLastRegion = false,
                                )
                            }
                        } else {
                            userLocation?.let { loc ->
                                navigateToLocation(
                                    loc = loc,
                                    zoomDelta = focusZoomDelta ?: Locations.USER_ZOOM_DELTA,
                                    compactOverride = isCompact,
                                    detentOverride = if (compactChanged) SheetDetent.MEDIUM else sheetDetent,
                                    saveLastRegion = false,
                                )
                            }
                        }
                    },
                    headerDragModifier = sheetDragModifier,
                    dockClearanceBottom = dockClearance,
                    modifier = Modifier.weight(1f),
                    )
                }

                selectedMarker != null -> ViewMarkerCard(
                    container = container,
                    marker = selectedMarker!!,
                    onMarkerUpdated = { updated ->
                        selectedMarker = updated
                        cachedMarkers = cachedMarkers?.map { if (it.id == updated.id) updated else it }
                    },
                    onToast = { toastMessage = it },
                    onDone = { selectMarkerAndNavigate(null) },
                    headerDragModifier = sheetDragModifier,
                    dockClearanceBottom = dockClearance,
                    modifier = Modifier.weight(1f),
                )

                else -> MarkersCard(
                    markers = cachedMarkers,
                    isLoading = isLoading,
                    hasError = hasError,
                    onRetry = { fetchAttempt++ },
                    onSelectMarker = { selectMarkerAndNavigate(it) },
                    headerDragModifier = sheetDragModifier,
                    dockClearanceBottom = dockClearance,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        if (searchModalVisible) {
            MarkerSearchModal(
                container = container,
                userLocation = userLocation,
                mapCenterFallback = UserLocationDto(region.latitude, region.longitude),
                onSelectMarker = { marker ->
                    searchModalVisible = false
                    selectMarkerAndNavigate(marker)
                },
                onDismiss = { searchModalVisible = false },
            )
        }

        ToastBanner(
            message = toastMessage,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = dockClearance + 4.dp)
                .zIndex(35f),
        )
    }

    val pendingReplace = confirmReplaceDraft
    if (pendingReplace != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmReplaceDraft = null },
            containerColor = palette.surface,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = {
                Text(
                    text = "Replace Current Submission?",
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Text(
                    "You have an active submission open. Resuming \"${pendingReplace.displayTitle}\" will discard your unsaved changes.",
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        confirmReplaceDraft = null
                        startResumeDraft(pendingReplace)
                    },
                ) {
                    Text("Replace", color = palette.alert, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirmReplaceDraft = null }) {
                    Text("Keep Current", color = palette.textSecondary)
                }
            },
        )
    }
}

@Composable
private fun ExploreBottomOverlay(
    screenHeight: Dp,
    statusBarTop: Dp,
    dockClearance: Dp,
    isDetailOrSubmit: Boolean,
    isAdding: Boolean,
    submitSheetCompact: Boolean,
    sheetDetent: SheetDetent,
    onSheetDetentChange: (SheetDetent) -> Unit,
    filters: List<MarkerFilterOption>,
    onToggleFilter: (MarkerType) -> Unit,
    onSearchClick: () -> Unit,
    modifier: Modifier = Modifier,
    sheetContent: @Composable androidx.compose.foundation.layout.ColumnScope.(sheetDragModifier: Modifier) -> Unit,
) {
    val palette = lahmPalette
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()

    val isImeVisible = WindowInsets.ime.getBottom(density) > 0
    val safeAvailableHeight = (screenHeight - statusBarTop - 44.dp).coerceAtLeast(160.dp)
    val effectiveDockClearance = if (isImeVisible) 0.dp else dockClearance
    val peekHeight = maxOf(effectiveDockClearance + 76.dp, screenHeight * 0.22f)
        .coerceAtMost(safeAvailableHeight)
    val mediumMax = (screenHeight - statusBarTop - 64.dp).coerceAtLeast(peekHeight)
    val mediumHeight = when {
        isAdding && submitSheetCompact && isImeVisible -> {
            (screenHeight * 0.80f).coerceIn(peekHeight, safeAvailableHeight)
        }
        isAdding && submitSheetCompact -> {
            (screenHeight * 0.48f).coerceIn(peekHeight, mediumMax)
        }
        isAdding -> {
            val tallMax = (screenHeight - statusBarTop - 92.dp).coerceAtLeast(peekHeight)
            (screenHeight * 0.81f).coerceIn(peekHeight, tallMax)
        }
        isDetailOrSubmit -> {
            (screenHeight * 0.67f).coerceIn(minOf(450.dp, mediumMax).coerceAtLeast(peekHeight), mediumMax)
        }
        else -> {
            val maxBrowse = (screenHeight * 0.50f).coerceAtLeast(peekHeight)
            (screenHeight * 0.45f).coerceIn(minOf(330.dp, maxBrowse).coerceAtLeast(peekHeight), maxBrowse)
        }
    }
    val expandedHeight = when {
        isAdding || isDetailOrSubmit -> (screenHeight * 0.85f).coerceAtMost((screenHeight - statusBarTop - 78.dp).coerceAtLeast(mediumHeight))
        else -> (screenHeight * 0.78f).coerceAtMost((screenHeight - statusBarTop - 88.dp).coerceAtLeast(mediumHeight))
    }.coerceAtLeast(mediumHeight)

    val targetSheetHeight = when (sheetDetent) {
        SheetDetent.PEEK -> peekHeight
        SheetDetent.MEDIUM -> mediumHeight
        SheetDetent.EXPANDED -> expandedHeight
    }

    val sheetHeightAnim = remember { Animatable(targetSheetHeight.value) }
    var isDragging by remember { mutableStateOf(false) }

    LaunchedEffect(targetSheetHeight) {
        if (!isDragging) {
            sheetHeightAnim.animateTo(
                targetValue = targetSheetHeight.value,
                animationSpec = spring(
                    dampingRatio = 0.86f,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            )
        }
    }

    val currentSheetHeight: Dp = sheetHeightAnim.value.dp

    val sheetDragModifier = Modifier.pointerInput(peekHeight, mediumHeight, expandedHeight, sheetDetent) {
        val velocityTracker = VelocityTracker()
        detectVerticalDragGestures(
            onDragStart = {
                isDragging = true
                velocityTracker.resetTracking()
            },
            onVerticalDrag = { change, dragAmount ->
                velocityTracker.addPosition(change.uptimeMillis, change.position)
                val deltaDp = with(density) { dragAmount.toDp().value }
                val raw = sheetHeightAnim.value - deltaDp
                val minH = peekHeight.value
                val maxH = expandedHeight.value
                val rubberBanded = when {
                    raw < minH -> minH - ((minH - raw) * 0.22f) / (1f + (minH - raw) / 140f)
                    raw > maxH -> maxH + ((raw - maxH) * 0.22f) / (1f + (raw - maxH) / 140f)
                    else -> raw
                }
                coroutineScope.launch {
                    sheetHeightAnim.snapTo(rubberBanded)
                }
            },
            onDragCancel = {
                isDragging = false
                coroutineScope.launch {
                    sheetHeightAnim.animateTo(
                        targetValue = targetSheetHeight.value,
                        animationSpec = spring(
                            dampingRatio = 0.86f,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    )
                }
            },
            onDragEnd = {
                val velocityPxPerSec = velocityTracker.calculateVelocity().y
                val velocityDpPerSec = with(density) { velocityPxPerSec.toDp().value }
                val settled = sheetHeightAnim.value.coerceIn(peekHeight.value, expandedHeight.value)

                val nextDetent = when {
                    velocityDpPerSec < -420f -> {
                        if (velocityDpPerSec < -1500f) {
                            SheetDetent.EXPANDED
                        } else {
                            when (sheetDetent) {
                                SheetDetent.PEEK -> if (settled > (mediumHeight.value + expandedHeight.value) / 2f) {
                                    SheetDetent.EXPANDED
                                } else {
                                    SheetDetent.MEDIUM
                                }
                                SheetDetent.MEDIUM, SheetDetent.EXPANDED -> SheetDetent.EXPANDED
                            }
                        }
                    }
                    velocityDpPerSec > 420f -> {
                        if (velocityDpPerSec > 1500f) {
                            SheetDetent.PEEK
                        } else {
                            when (sheetDetent) {
                                SheetDetent.EXPANDED -> if (settled < (peekHeight.value + mediumHeight.value) / 2f) {
                                    SheetDetent.PEEK
                                } else {
                                    SheetDetent.MEDIUM
                                }
                                SheetDetent.MEDIUM, SheetDetent.PEEK -> SheetDetent.PEEK
                            }
                        }
                    }
                    else -> {
                        val dPeek = kotlin.math.abs(settled - peekHeight.value)
                        val dMed = kotlin.math.abs(settled - mediumHeight.value)
                        val dExp = kotlin.math.abs(settled - expandedHeight.value)
                        when (minOf(dPeek, dMed, dExp)) {
                            dPeek -> SheetDetent.PEEK
                            dExp -> SheetDetent.EXPANDED
                            else -> SheetDetent.MEDIUM
                        }
                    }
                }

                if (nextDetent != sheetDetent) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
                isDragging = false
                onSheetDetentChange(nextDetent)
                val nextTarget = when (nextDetent) {
                    SheetDetent.PEEK -> peekHeight.value
                    SheetDetent.MEDIUM -> mediumHeight.value
                    SheetDetent.EXPANDED -> expandedHeight.value
                }
                coroutineScope.launch {
                    sheetHeightAnim.animateTo(
                        targetValue = nextTarget,
                        animationSpec = spring(
                            dampingRatio = 0.86f,
                            stiffness = Spring.StiffnessMediumLow,
                        ),
                    )
                }
            },
        )
    }

    Box(modifier = modifier) {
        if (!isDetailOrSubmit) {
            FloatingExploreControls(
                filters = filters,
                onToggleFilter = onToggleFilter,
                onSearchClick = onSearchClick,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = currentSheetHeight + 10.dp, start = 14.dp, end = 14.dp)
                    .zIndex(20f),
            )
        }

        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(currentSheetHeight)
                .zIndex(10f),
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.borderSubtle),
            shadowElevation = 12.dp,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(sheetDragModifier)
                        .clickable {
                            onSheetDetentChange(
                                when (sheetDetent) {
                                    SheetDetent.PEEK -> SheetDetent.MEDIUM
                                    SheetDetent.MEDIUM -> SheetDetent.EXPANDED
                                    SheetDetent.EXPANDED -> SheetDetent.MEDIUM
                                },
                            )
                        }
                        .padding(top = 10.dp, bottom = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.textSecondary.copy(alpha = 0.35f)),
                    )
                }

                sheetContent(sheetDragModifier)
            }
        }
    }
}

@Composable
private fun FloatingExploreControls(
    filters: List<MarkerFilterOption>,
    onToggleFilter: (MarkerType) -> Unit,
    onSearchClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = lahmPalette
    var showFilters by remember { mutableStateOf(false) }
    val hasFilteredSubset = filters.any { !it.isSelected }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.Start,
    ) {
        // Filter popover pops cleanly ABOVE the Filter pill
        AnimatedVisibility(
            visible = showFilters,
            enter = fadeIn() + expandVertically(expandFrom = Alignment.Bottom),
            exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Bottom),
        ) {
            Surface(
                modifier = Modifier
                    .padding(bottom = 8.dp)
                    .width(276.dp)
                    .testTag(TestIds.EXPLORE_FILTER_POPOVER),
                shape = RoundedCornerShape(20.dp),
                color = palette.surface.copy(alpha = 0.98f),
                border = BorderStroke(1.dp, palette.borderSubtle),
                shadowElevation = 10.dp,
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    EditorialKicker(text = "FIELD GUIDE FILTER")
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "Filter Signs by Type",
                        fontFamily = FontFamily.Serif,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LahmDivider()
                    Spacer(modifier = Modifier.height(6.dp))
                    filters.forEach { option ->
                        val rowTag = when (option.type) {
                            MarkerType.OFFICIAL -> TestIds.EXPLORE_FILTER_OFFICIAL
                            MarkerType.OTHER -> TestIds.EXPLORE_FILTER_OTHER
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (option.isSelected) {
                                        palette.badgeBg.copy(alpha = 0.55f)
                                    } else {
                                        palette.surface
                                    },
                                )
                                .clickable { onToggleFilter(option.type) }
                                .padding(horizontal = 10.dp, vertical = 10.dp)
                                .testTag(rowTag),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                MarkerIconPlaque(type = option.type, size = 24.dp)
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = option.name,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.textPrimary,
                                )
                            }
                            if (option.isSelected) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = "Selected",
                                    tint = palette.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                }
            }
        }

        // Floating Search & Filter Pill Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Left: Elevated warm pill Filter button
            Surface(
                onClick = { showFilters = !showFilters },
                modifier = Modifier
                    .height(46.dp)
                    .testTag(TestIds.EXPLORE_FILTER_BUTTON),
                shape = RoundedCornerShape(999.dp),
                color = if (showFilters) palette.primary else palette.surface.copy(alpha = 0.96f),
                border = BorderStroke(
                    1.dp,
                    if (showFilters || hasFilteredSubset) palette.accent else palette.borderSubtle,
                ),
                shadowElevation = 6.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Tune,
                        contentDescription = "Filter markers",
                        tint = if (showFilters) palette.onPrimary else palette.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Filter",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (showFilters) palette.onPrimary else palette.textPrimary,
                    )
                    if (hasFilteredSubset && !showFilters) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(palette.accent),
                        )
                    }
                }
            }

            // Right: Elevated warm pill Search markers... button
            Surface(
                onClick = onSearchClick,
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .testTag(TestIds.EXPLORE_SEARCH_BAR),
                shape = RoundedCornerShape(999.dp),
                color = palette.surface.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, palette.borderSubtle),
                shadowElevation = 6.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = "Search markers",
                        tint = palette.accent,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "Search markers...",
                        color = palette.textSecondary,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun MarkersCard(
    markers: List<MarkerDto>?,
    isLoading: Boolean,
    hasError: Boolean,
    onRetry: () -> Unit,
    onSelectMarker: (MarkerDto) -> Unit,
    headerDragModifier: Modifier,
    dockClearanceBottom: Dp,
    modifier: Modifier = Modifier,
) {
    val palette = lahmPalette

    Column(modifier = modifier.fillMaxWidth()) {
        // Editorial Field Guide Sheet Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(headerDragModifier)
                .padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                EditorialKicker(text = "EXPLORE LOUISIANA")
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Nearby Historical Markers",
                    fontFamily = FontFamily.Serif,
                    color = palette.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (markers != null) {
                Spacer(modifier = Modifier.width(10.dp))
                val label = "${markers.size} result${if (markers.size != 1) "s" else ""}"
                LahmCardBadge(
                    text = label,
                    modifier = Modifier.testTag(TestIds.EXPLORE_RESULTS_BADGE),
                )
            }
        }

        LahmDivider()

        MarkersList(
            markers = markers,
            isLoading = isLoading,
            hasError = hasError,
            onRetry = onRetry,
            onSelectMarker = onSelectMarker,
            bottomContentPadding = dockClearanceBottom,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        )
    }
}

@Composable
fun MarkersList(
    markers: List<MarkerDto>?,
    isLoading: Boolean,
    hasError: Boolean,
    onSelectMarker: (MarkerDto) -> Unit,
    modifier: Modifier = Modifier,
    showDistance: Boolean = true,
    onRetry: (() -> Unit)? = null,
    bottomContentPadding: Dp = 16.dp,
) {
    val palette = lahmPalette
    Column(modifier = modifier) {
        if (isLoading) {
            Text(
                text = "Looking for nearby markers...",
                fontSize = 14.sp,
                color = palette.textSecondary,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            )
        }
        if (hasError && !isLoading) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Unable to load markers.",
                    fontSize = 14.sp,
                    color = palette.alert,
                    modifier = Modifier.weight(1f),
                )
                if (onRetry != null) {
                    Spacer(modifier = Modifier.width(12.dp))
                    LahmButton(
                        text = "Retry",
                        color = palette.primary,
                        onClick = onRetry,
                    )
                }
            }
        } else if (!markers.isNullOrEmpty() && !hasError) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = bottomContentPadding),
            ) {
                itemsIndexed(markers, key = { _, item -> item.id }) { index, marker ->
                    if (index > 0) {
                        LahmDivider(modifier = Modifier.padding(horizontal = 18.dp))
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectMarker(marker) }
                            .padding(horizontal = 18.dp, vertical = 13.dp)
                            .testTag(TestIds.markerListItem(marker.id)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MarkerIconPlaque(type = marker.type, size = 26.dp)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = marker.name,
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                lineHeight = 20.sp,
                                color = palette.textPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = MarkerTypeHelpers.description(marker.type),
                                fontSize = 12.sp,
                                color = palette.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (showDistance) {
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = DistanceFormatter.humanizedDistance(marker.distance),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = palette.textSecondary,
                                textAlign = TextAlign.End,
                            )
                        }
                    }
                }
            }
        } else if (!isLoading) {
            Text(
                text = "No Markers Found",
                fontSize = 14.sp,
                color = palette.textSecondary,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            )
        }
    }
}

@Composable
private fun ViewMarkerCard(
    container: AppContainer,
    marker: MarkerDto,
    onMarkerUpdated: (MarkerDto) -> Unit,
    onToast: (String) -> Unit,
    onDone: () -> Unit,
    headerDragModifier: Modifier,
    dockClearanceBottom: Dp,
    modifier: Modifier = Modifier,
) {
    val palette = lahmPalette
    val authState by container.authSession.state.collectAsState()
    val savedMarkers by container.savedMarkersRepository.savedMarkers.collectAsState()
    val savedMarker = remember(savedMarkers, marker.id) {
        savedMarkers.firstOrNull { it.id == marker.id }
    }
    var reportVisible by remember { mutableStateOf(false) }
    var saveVisible by remember { mutableStateOf(false) }
    var addPhotoVisible by remember { mutableStateOf(false) }

    val photoUrls = remember(marker, container.config.photosUrl) {
        marker.displayPhotoUrls(container.config.photosUrl)
    }
    val canAddPhotos = (marker.isApproved || authState.isModerator) && photoUrls.size < 10

    val kickerText = when (marker.type) {
        MarkerType.OFFICIAL -> "OFFICIAL STATE MARKER"
        MarkerType.OTHER -> "OTHER HISTORICAL SITE"
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag(TestIds.VIEW_MARKER_CARD),
    ) {
        // Editorial Marker Header (draggable)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(headerDragModifier)
                .padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MarkerIconPlaque(type = marker.type, size = 18.dp)
                    EditorialKicker(text = kickerText)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = marker.name,
                    fontFamily = FontFamily.Serif,
                    color = palette.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 21.sp,
                    lineHeight = 26.sp,
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            LahmCardBadge(
                text = DistanceFormatter.humanizedDistance(marker.distance),
                modifier = Modifier.padding(top = 2.dp),
            )
        }

        LahmDivider()

        // Scrollable Detail Body
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            if (photoUrls.isNotEmpty()) {
                androidx.compose.runtime.key(photoUrls) {
                    PhotoCarousel(
                        photoUrls = photoUrls,
                        height = 190.dp,
                    )
                }
                if (canAddPhotos) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Surface(
                            onClick = { addPhotoVisible = true },
                            shape = RoundedCornerShape(999.dp),
                            color = palette.tonalButtonBg,
                            border = BorderStroke(1.dp, palette.borderSubtle),
                            modifier = Modifier.testTag(TestIds.VIEW_MARKER_ADD_PHOTO_BUTTON),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AddAPhoto,
                                    contentDescription = null,
                                    tint = palette.primary,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text(
                                    text = "+ Add Photo",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.tonalButtonText,
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            } else if (canAddPhotos) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surfaceSecondary,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.surface)
                                .border(1.dp, palette.borderSubtle, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AddAPhoto,
                                contentDescription = null,
                                tint = palette.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(1.dp),
                        ) {
                            Text(
                                text = "Add a Photo",
                                fontFamily = FontFamily.Serif,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = palette.textPrimary,
                            )
                            Text(
                                text = "No photos yet",
                                fontSize = 12.5.sp,
                                color = palette.textSecondary,
                            )
                        }
                        LahmButton(
                            text = "Add Photo",
                            color = palette.tonalButtonBg,
                            contentColor = palette.tonalButtonText,
                            onClick = { addPhotoVisible = true },
                            modifier = Modifier.testTag(TestIds.VIEW_MARKER_ADD_PHOTO_BUTTON),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }
            Text(
                text = marker.description,
                fontSize = 15.sp,
                lineHeight = 23.sp,
                color = palette.textPrimary,
            )
        }

        LahmDivider()

        // Clean 3-button action bar sitting directly above the floating dock clearance
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = dockClearanceBottom),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            // Report — terracotta text/ghost button
            TextButton(
                onClick = { reportVisible = true },
                colors = ButtonDefaults.textButtonColors(contentColor = palette.alert),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.testTag(TestIds.VIEW_MARKER_REPORT_BUTTON),
            ) {
                Text(
                    text = "Report",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Save / View Saved — warm tonal pill button
                Surface(
                    onClick = { saveVisible = true },
                    shape = RoundedCornerShape(999.dp),
                    color = palette.tonalButtonBg,
                    border = BorderStroke(
                        1.dp,
                        if (savedMarker != null) palette.accent else palette.borderSubtle,
                    ),
                    modifier = Modifier.testTag(TestIds.VIEW_MARKER_SAVE_BUTTON),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = if (savedMarker != null) {
                                Icons.Filled.Bookmark
                            } else {
                                Icons.Filled.BookmarkBorder
                            },
                            contentDescription = null,
                            tint = if (savedMarker != null) palette.accent else palette.tonalButtonText,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = if (savedMarker != null) "View Saved" else "Save",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.tonalButtonText,
                        )
                    }
                }

                // Done — cast-bronze solid pill button
                LahmButton(
                    text = "Done",
                    color = palette.primary,
                    onClick = onDone,
                    modifier = Modifier.testTag(TestIds.VIEW_MARKER_DONE_BUTTON),
                )
            }
        }
    }

    if (saveVisible) {
        SavedMarkerModal(
            marker = savedMarker ?: SavedMarker(
                id = marker.id,
                name = marker.name,
                type = marker.type,
                latitude = marker.latitude,
                longitude = marker.longitude,
                categories = emptyList(),
            ),
            repository = container.savedMarkersRepository,
            onDismiss = { saveVisible = false },
        )
    }

    if (reportVisible) {
        ReportMarkerModal(
            container = container,
            markerId = marker.id,
            onDismiss = { reportVisible = false },
        )
    }

    if (addPhotoVisible) {
        AddMarkerPhotosDialog(
            container = container,
            marker = marker,
            currentPhotoCount = photoUrls.size,
            onMarkerUpdated = onMarkerUpdated,
            onToast = onToast,
            onDismiss = { addPhotoVisible = false },
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun AddMarkerPhotosDialog(
    container: AppContainer,
    marker: MarkerDto,
    currentPhotoCount: Int,
    onMarkerUpdated: (MarkerDto) -> Unit,
    onToast: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = lahmPalette
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val authState by container.authSession.state.collectAsState()

    val maxAllowed = (10 - currentPhotoCount).coerceAtLeast(1)
    val photoManager = remember(marker.id, maxAllowed) {
        PhotoSelectionManager(
            context = context,
            api = container.api,
            maxPhotos = maxAllowed,
        )
    }
    val photos by photoManager.photosFlow.collectAsState()
    val isAnyUploading = photos.any { it.status == PhotoUploadStatus.UPLOADING }
    val hasFailedUploads = photos.any { it.status == PhotoUploadStatus.ERROR }
    val uploadedGuids = photos.mapNotNull { it.guid }

    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    DisposableEffect(photoManager) {
        onDispose { photoManager.close() }
    }

    fun cancelAndDismiss() {
        if (isSubmitting) return
        photoManager.discardSession()
        onDismiss()
    }

    Dialog(
        onDismissRequest = { cancelAndDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        EdgeToEdgeDialogWindowEffect()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .semantics { testTagsAsResourceId = true }
                .background(palette.background),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    shadowElevation = 8.dp,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        EditorialKicker(text = "ADD A PHOTO")
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = marker.name,
                            fontFamily = FontFamily.Serif,
                            fontSize = 22.sp,
                            lineHeight = 28.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (authState.isModerator) {
                                "Select up to $maxAllowed ${if (maxAllowed == 1) "photo" else "photos"}. Moderator uploads appear live immediately."
                            } else {
                                "Select up to $maxAllowed ${if (maxAllowed == 1) "photo" else "photos"}. Community photos are reviewed before appearing live."
                            },
                            fontSize = 13.5.sp,
                            lineHeight = 19.sp,
                            color = palette.textSecondary,
                            textAlign = TextAlign.Center,
                        )

                        if (!errorMessage.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            LahmAlert(
                                alertText = errorMessage.orEmpty(),
                                onDismiss = { errorMessage = null },
                            )
                        }

                        if (hasFailedUploads) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "One or more photos failed to upload. Tap the warning badge to retry or remove them.",
                                fontSize = 12.5.sp,
                                color = palette.alert,
                                textAlign = TextAlign.Center,
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        ImagePreviewPicker(
                            manager = photoManager,
                            disabled = isSubmitting,
                            buttonLabel = if (maxAllowed == 1) "Choose Photo" else "Choose Photos",
                        )
                    }
                }
            }

            FloatingActionBar(
                scrimColor = palette.background,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .imePadding()
                    .navigationBarsPadding(),
            ) {
                DetachedFloatingOrb(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Cancel",
                    tint = palette.primary,
                    enabled = !isSubmitting,
                    onClick = { cancelAndDismiss() },
                )
                val submitLabel = when {
                    isSubmitting -> "Submitting..."
                    isAnyUploading -> "Uploading..."
                    uploadedGuids.size > 1 -> "Submit ${uploadedGuids.size} Photos"
                    else -> "Submit Photo"
                }
                LahmButton(
                    text = submitLabel,
                    color = palette.primary,
                    enabled = !isSubmitting && !isAnyUploading && !hasFailedUploads && uploadedGuids.isNotEmpty(),
                    elevated = true,
                    onClick = {
                        errorMessage = null
                        isSubmitting = true
                        scope.launch {
                            val token = if (authState.isSignedIn) {
                                runCatching { container.authSession.getValidAccessToken(forceRefresh = false) }.getOrNull()
                            } else {
                                null
                            }
                            val result = runCatching {
                                container.api.addPhotosToMarker(
                                    markerId = marker.id,
                                    photoGuids = uploadedGuids,
                                    accessToken = token,
                                )
                            }
                            result
                                .onSuccess { response ->
                                    photoManager.preserveSessionOnClose = true
                                    if (response.approvedImmediately) {
                                        val refreshed = runCatching {
                                            container.api.getMarkerById(marker.id)
                                        }.getOrNull()
                                        if (refreshed != null) {
                                            onMarkerUpdated(
                                                if (refreshed.distance == 0.0 && marker.distance > 0.0) {
                                                    refreshed.copy(distance = marker.distance)
                                                } else {
                                                    refreshed
                                                },
                                            )
                                        }
                                        isSubmitting = false
                                        onDismiss()
                                        onToast("Photo added!")
                                    } else {
                                        isSubmitting = false
                                        onDismiss()
                                        onToast("Photo submitted for review!")
                                    }
                                }
                                .onFailure { t ->
                                    isSubmitting = false
                                    errorMessage = t.message?.takeIf { it.isNotBlank() }
                                        ?: "Failed to submit photos. Please try again."
                                }
                        }
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun MarkerSearchModal(
    container: AppContainer,
    userLocation: UserLocationDto?,
    mapCenterFallback: UserLocationDto,
    onSelectMarker: (MarkerDto) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = lahmPalette
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<MarkerDto>?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var hasError by remember { mutableStateOf(false) }
    var retryAttempt by remember { mutableIntStateOf(0) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    LaunchedEffect(query, userLocation, mapCenterFallback, retryAttempt) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            results = null
            isLoading = false
            hasError = false
            return@LaunchedEffect
        }
        isLoading = true
        hasError = false
        delay(250)
        runCatching {
            container.api.searchMarkers(
                search = trimmed,
                userLocation = userLocation ?: mapCenterFallback,
            )
        }.onSuccess { fetched ->
            results = fetched
            isLoading = false
        }.onFailure {
            hasError = true
            isLoading = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .semantics { testTagsAsResourceId = true }
                .background(palette.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(top = 16.dp, start = 18.dp, end = 18.dp, bottom = 16.dp),
        ) {
            EditorialKicker(text = "SEARCH ARCHIVE")
            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Find a Historical Marker",
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    color = palette.textPrimary,
                )
                LahmButton(
                    text = "Done",
                    color = palette.primary,
                    onClick = onDismiss,
                    modifier = Modifier.testTag(TestIds.EXPLORE_SEARCH_DONE),
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.surface)
                    .border(BorderStroke(1.5.dp, palette.borderSubtle), RoundedCornerShape(999.dp))
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = "Search",
                    tint = palette.accent,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Search by name or inscription...",
                            color = palette.textSecondary.copy(alpha = 0.75f),
                            fontSize = 15.sp,
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        cursorBrush = SolidColor(palette.primary),
                        textStyle = TextStyle(color = palette.textPrimary, fontSize = 16.sp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .testTag(TestIds.EXPLORE_SEARCH_INPUT),
                    )
                }
                if (query.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Clear search",
                        tint = palette.textSecondary,
                        modifier = Modifier
                            .size(20.dp)
                            .clickable { query = "" },
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (query.isNotBlank()) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    shape = RoundedCornerShape(20.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                ) {
                    MarkersList(
                        markers = results,
                        isLoading = isLoading,
                        hasError = hasError,
                        showDistance = userLocation != null,
                        onRetry = { retryAttempt++ },
                        onSelectMarker = onSelectMarker,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ReportMarkerModal(
    container: AppContainer,
    markerId: Int,
    onDismiss: () -> Unit,
) {
    val palette = lahmPalette
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf("") }
    var hasError by remember { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        EdgeToEdgeDialogWindowEffect()
        Box(
            modifier = Modifier
                .fillMaxSize()
                .semantics { testTagsAsResourceId = true }
                .background(palette.background),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 112.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    shadowElevation = 8.dp,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        EditorialKicker(text = "REPORT AN ISSUE")
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Something wrong with this marker?",
                            fontFamily = FontFamily.Serif,
                            fontSize = 23.sp,
                            lineHeight = 29.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Please describe what is wrong with this marker so that it can be addressed.",
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = palette.textSecondary,
                            textAlign = TextAlign.Center,
                        )

                        if (hasError) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "An error occurred with recording your report. Please try again.",
                                color = palette.alert,
                                fontSize = 14.sp,
                                textAlign = TextAlign.Center,
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(132.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.surfaceSecondary)
                                .border(1.5.dp, palette.borderSubtle, RoundedCornerShape(12.dp))
                                .padding(14.dp),
                        ) {
                            if (report.isEmpty()) {
                                Text(
                                    text = "Describe the inaccuracy, damage, or missing details...",
                                    color = palette.textSecondary.copy(alpha = 0.7f),
                                    fontSize = 14.sp,
                                )
                            }
                            BasicTextField(
                                value = report,
                                onValueChange = { report = it },
                                enabled = !isSubmitting,
                                cursorBrush = SolidColor(palette.primary),
                                textStyle = TextStyle(
                                    color = palette.textPrimary,
                                    fontSize = 15.sp,
                                    lineHeight = 22.sp,
                                ),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag(TestIds.REPORT_INPUT),
                            )
                        }
                    }
                }
            }

            FloatingActionBar(
                scrimColor = palette.background,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .imePadding()
                    .navigationBarsPadding(),
            ) {
                DetachedFloatingOrb(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Cancel",
                    tint = palette.primary,
                    enabled = !isSubmitting,
                    onClick = {
                        report = ""
                        onDismiss()
                    },
                    modifier = Modifier.testTag(TestIds.REPORT_CANCEL_BUTTON),
                )
                LahmButton(
                    text = if (isSubmitting) "Reporting..." else "Report Marker",
                    color = palette.alert,
                    enabled = report.isNotBlank() && !isSubmitting,
                    elevated = true,
                    onClick = {
                        hasError = false
                        isSubmitting = true
                        scope.launch {
                            val result = runCatching {
                                container.api.reportMarker(
                                    markerId = markerId,
                                    report = report.trim(),
                                )
                            }
                            isSubmitting = false
                            if (result.isSuccess) {
                                report = ""
                                onDismiss()
                            } else {
                                hasError = true
                            }
                        }
                    },
                    modifier = Modifier.testTag(TestIds.REPORT_SUBMIT_BUTTON),
                )
            }
        }
    }
}

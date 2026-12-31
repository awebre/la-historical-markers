package com.austinwebre.lahistoricalmarkers.android.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ImageNotSupported
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.WhereToVote
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.HistoryEdu
import androidx.compose.material.icons.outlined.LocalOffer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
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
import coil3.compose.AsyncImage
import com.austinwebre.lahistoricalmarkers.AppContainer
import com.austinwebre.lahistoricalmarkers.android.components.DetachedFloatingOrb
import com.austinwebre.lahistoricalmarkers.android.components.DraftPhotoStorage
import com.austinwebre.lahistoricalmarkers.android.components.EdgeToEdgeDialogWindowEffect
import com.austinwebre.lahistoricalmarkers.android.components.EditorialKicker
import com.austinwebre.lahistoricalmarkers.android.components.FloatingActionBar
import com.austinwebre.lahistoricalmarkers.android.components.LahmButton
import com.austinwebre.lahistoricalmarkers.android.components.LahmCardBadge
import com.austinwebre.lahistoricalmarkers.android.components.LahmDivider
import com.austinwebre.lahistoricalmarkers.android.components.LahmMapView
import com.austinwebre.lahistoricalmarkers.android.components.MapPin
import com.austinwebre.lahistoricalmarkers.android.components.MarkerIconPlaque
import com.austinwebre.lahistoricalmarkers.android.components.ToastBanner
import com.austinwebre.lahistoricalmarkers.android.theme.lahmPalette
import com.austinwebre.lahistoricalmarkers.domain.FuzzyMatcher
import com.austinwebre.lahistoricalmarkers.domain.Locations
import com.austinwebre.lahistoricalmarkers.domain.SavedMarkerStatsCalculator
import com.austinwebre.lahistoricalmarkers.domain.TestIds
import com.austinwebre.lahistoricalmarkers.model.MarkerDto
import com.austinwebre.lahistoricalmarkers.model.CategoryStat
import com.austinwebre.lahistoricalmarkers.model.DraftMarker
import com.austinwebre.lahistoricalmarkers.model.RegionDto
import com.austinwebre.lahistoricalmarkers.model.SavedMarker
import com.austinwebre.lahistoricalmarkers.model.SavedMarkerCategory
import com.austinwebre.lahistoricalmarkers.model.SubmissionOutcomeDto
import com.austinwebre.lahistoricalmarkers.storage.SavedMarkersRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

const val DRAFTS_CATEGORY_TYPE = "Drafts"
private const val DRAFTS_FILTER_KEY = "__DRAFTS__"

fun iconForCategoryType(type: String): ImageVector = when (type) {
    DRAFTS_CATEGORY_TYPE -> Icons.Outlined.EditNote
    SavedMarkerCategory.TYPE_VISITED -> Icons.Filled.WhereToVote
    SavedMarkerCategory.TYPE_AUTHORED -> Icons.Outlined.HistoryEdu
    SavedMarkerCategory.TYPE_FOR_LATER -> Icons.Filled.Bookmark
    else -> Icons.Outlined.LocalOffer
}

@Composable
fun inkColorForCategoryType(type: String): Color {
    val palette = lahmPalette
    return when (type) {
        DRAFTS_CATEGORY_TYPE -> Color(0xFFB56917)
        SavedMarkerCategory.TYPE_VISITED -> palette.goGreen
        SavedMarkerCategory.TYPE_AUTHORED -> palette.accent
        SavedMarkerCategory.TYPE_FOR_LATER -> palette.primary
        else -> palette.alert
    }
}

@Composable
fun PassportStampMedallion(
    type: String,
    label: String,
    count: Int? = null,
    isFilled: Boolean = false,
    isMuted: Boolean = false,
    isDimmed: Boolean = false,
    diameter: Dp = 58.dp,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val palette = lahmPalette
    val ink = inkColorForCategoryType(type)
    val activeStroke = if (isMuted) palette.textSecondary.copy(alpha = 0.45f) else ink
    val innerRingColor = when {
        isFilled -> Color(0xFFFAF6F0).copy(alpha = 0.42f)
        isMuted -> palette.textSecondary.copy(alpha = 0.22f)
        else -> ink.copy(alpha = 0.36f)
    }
    val fillColor = when {
        isFilled -> ink
        isMuted -> palette.surfaceSecondary.copy(alpha = 0.65f)
        else -> ink.copy(alpha = 0.10f)
    }
    val glyphColor = when {
        isFilled -> Color(0xFFFAF6F0)
        isMuted -> palette.textSecondary.copy(alpha = 0.8f)
        else -> ink
    }
    val labelColor = when {
        isFilled -> ink
        isMuted -> palette.textSecondary
        else -> palette.textPrimary
    }

    Column(
        modifier = modifier
            .alpha(if (isDimmed) 0.52f else 1f)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(diameter)
                .scale(if (isFilled) 1.04f else 1f),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(CircleShape)
                    .background(fillColor)
                    .border(if (isFilled) 2.dp else 1.5.dp, activeStroke, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(4.dp)
                        .border(1.dp, innerRingColor, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = iconForCategoryType(type),
                        contentDescription = label,
                        tint = glyphColor,
                        modifier = Modifier.size(diameter * 0.38f),
                    )
                }
            }

            if (count != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 3.dp, y = 3.dp)
                        .defaultMinSize(minWidth = 21.dp, minHeight = 21.dp)
                        .clip(CircleShape)
                        .background(if (isFilled) palette.surface else ink)
                        .border(2.dp, if (isFilled) ink else palette.surface, CircleShape)
                        .padding(horizontal = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = count.toString(),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isFilled) ink else Color(0xFFFAF6F0),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (isFilled) FontWeight.Bold else FontWeight.SemiBold,
            color = labelColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun MyMarkersScreen(
    container: AppContainer,
    openDraftsTrigger: Int = 0,
    onDraftsTriggerConsumed: () -> Unit = {},
    openAuthoredTrigger: Int = 0,
    onAuthoredTriggerConsumed: () -> Unit = {},
    onResubmit: (MarkerDto) -> Unit = {},
    onResumeDraft: (DraftMarker) -> Unit = {},
    onDraftDeleted: (String) -> Unit = {},
    onOpenTargetMarker: (Int) -> Unit = {},
) {
    val palette = lahmPalette
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val authState by container.authSession.state.collectAsState()
    val savedMarkers by container.savedMarkersRepository.savedMarkers.collectAsState()
    val draftMarkers by container.draftMarkersRepository.drafts.collectAsState()
    val authoredMarkers by container.savedMarkersRepository.authoredMarkers.collectAsState()
    val outcomes by container.savedMarkersRepository.submissionOutcomes.collectAsState()
    // Rejected markers already show feedback and editing controls in their authored row.
    val submissionOutcomes = remember(outcomes, authoredMarkers) {
        outcomes.filterNot { it.isRejected && it.originalMarkerId in authoredMarkers }
    }
    var selectedMarker by remember { mutableStateOf<SavedMarker?>(null) }
    var draftToDelete by remember { mutableStateOf<DraftMarker?>(null) }
    var toastMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(2500)
            toastMessage = null
        }
    }

    LaunchedEffect(authState.isSignedIn, authState.user?.id, openAuthoredTrigger) {
        if (authState.isSignedIn) {
            val response = runCatching { container.authSession.getAuthoredSubmissions() }.getOrNull()
            if (response != null) {
                container.savedMarkersRepository.syncAuthoredSubmissions(response)
            } else {
                runCatching { container.authSession.getAuthoredMarkers() }
                    .onSuccess { container.savedMarkersRepository.syncAuthoredMarkers(it) }
            }
        } else {
            container.savedMarkersRepository.clearAuthoredApprovalStatus()
        }
    }
    var modalVisible by remember { mutableStateOf(false) }
    var sheetDetent by remember { mutableStateOf(SheetDetent.MEDIUM) }
    var selectedCategoryKey by remember { mutableStateOf<String?>(null) }
    var mapRegion by remember {
        mutableStateOf(
            RegionDto(
                latitude = 30.15,
                longitude = Locations.center.longitude,
                latitudeDelta = 5.2,
                longitudeDelta = 5.2,
            ),
        )
    }
    var mapRegionVersion by remember { mutableIntStateOf(0) }

    val stats = remember(savedMarkers, draftMarkers, submissionOutcomes) {
        val base = SavedMarkerStatsCalculator.computeStats(savedMarkers).toMutableList()
        if (submissionOutcomes.isNotEmpty()) {
            val idx = base.indexOfFirst { it.type == SavedMarkerCategory.TYPE_AUTHORED }
            if (idx >= 0) {
                val existing = base[idx]
                base[idx] = existing.copy(markerCount = existing.markerCount + submissionOutcomes.size)
            } else {
                base.add(
                    CategoryStat(
                        key = SavedMarkerCategory.TYPE_AUTHORED,
                        type = SavedMarkerCategory.TYPE_AUTHORED,
                        label = SavedMarkerCategory.TYPE_AUTHORED,
                        markerCount = submissionOutcomes.size,
                        isCustom = false,
                    ),
                )
            }
        }
        if (draftMarkers.isNotEmpty()) {
            listOf(
                CategoryStat(
                    key = DRAFTS_FILTER_KEY,
                    type = DRAFTS_CATEGORY_TYPE,
                    label = "Drafts",
                    markerCount = draftMarkers.size,
                    isCustom = false,
                ),
            ) + base
        } else {
            base
        }
    }

    LaunchedEffect(stats, selectedCategoryKey) {
        if (selectedCategoryKey != null && stats.none { it.key == selectedCategoryKey }) {
            selectedCategoryKey = null
        }
    }

    LaunchedEffect(openDraftsTrigger) {
        if (openDraftsTrigger > 0) {
            if (draftMarkers.isNotEmpty()) {
                selectedCategoryKey = DRAFTS_FILTER_KEY
                sheetDetent = SheetDetent.EXPANDED
            }
            onDraftsTriggerConsumed()
        }
    }

    LaunchedEffect(openAuthoredTrigger) {
        if (openAuthoredTrigger > 0) {
            selectedCategoryKey = SavedMarkerCategory.TYPE_AUTHORED
            sheetDetent = SheetDetent.EXPANDED
            onAuthoredTriggerConsumed()
        }
    }

    val isDraftsOnly = selectedCategoryKey == DRAFTS_FILTER_KEY

    val selectedStat = remember(stats, selectedCategoryKey) {
        stats.firstOrNull { it.key == selectedCategoryKey }
    }

    val displayedMarkers = remember(savedMarkers, selectedStat, isDraftsOnly) {
        if (isDraftsOnly) {
            emptyList()
        } else if (selectedStat == null) {
            savedMarkers
        } else {
            savedMarkers.filter { marker ->
                marker.categories.any { cat ->
                    if (selectedStat.type == SavedMarkerCategory.TYPE_CUSTOM) {
                        cat.type == SavedMarkerCategory.TYPE_CUSTOM &&
                            cat.value.orEmpty().equals(selectedStat.label, ignoreCase = true)
                    } else {
                        cat.type == selectedStat.type
                    }
                }
            }
        }
    }

    val displayedDrafts = remember(draftMarkers, selectedCategoryKey, isDraftsOnly) {
        if (selectedCategoryKey == null || isDraftsOnly) draftMarkers else emptyList()
    }

    val displayedOutcomes = remember(submissionOutcomes, selectedCategoryKey) {
        if (selectedCategoryKey == null || selectedCategoryKey == SavedMarkerCategory.TYPE_AUTHORED) {
            submissionOutcomes
        } else {
            emptyList()
        }
    }

    val draftPinIdMap = remember(displayedDrafts) {
        displayedDrafts
            .filter { it.hasLocation }
            .mapIndexed { idx, draft -> (-(idx + 1000)) to draft }
            .toMap()
    }

    val pins = remember(displayedMarkers, draftPinIdMap) {
        val savedPins = displayedMarkers.map { m ->
            MapPin(
                id = m.id,
                title = m.name,
                latitude = m.latitude,
                longitude = m.longitude,
                type = m.type,
            )
        }
        val draftPins = draftPinIdMap.map { (pinId, draft) ->
            MapPin(
                id = pinId,
                title = "Draft: ${draft.displayTitle}",
                latitude = draft.latitude!!,
                longitude = draft.longitude!!,
                type = draft.type,
                isDraft = true,
            )
        }
        savedPins + draftPins
    }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val dockClearance = 86.dp + navBarBottom

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background),
    ) {
        val screenHeight = maxHeight

        // Full-bleed edge-to-edge Map (isolated from sheet drag recompositions)
        LahmMapView(
            region = mapRegion,
            regionVersion = mapRegionVersion,
            pins = pins,
            showsUserLocation = true,
            onPinCalloutClick = { pin ->
                val draftMatch = draftPinIdMap[pin.id]
                if (draftMatch != null) {
                    onResumeDraft(draftMatch)
                } else {
                    val found = displayedMarkers.firstOrNull { it.id == pin.id }
                    if (found != null) {
                        selectedMarker = found
                        modalVisible = true
                    }
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .testTag(TestIds.MY_MARKERS_MAP),
        )

        // Draggable Field Log drawer (matches Explore sheet feel)
        MyMarkersBottomOverlay(
            screenHeight = screenHeight,
            dockClearance = dockClearance,
            sheetDetent = sheetDetent,
            onSheetDetentChange = { sheetDetent = it },
            totalSavedCount = savedMarkers.size,
            totalDraftCount = draftMarkers.size,
            displayedMarkers = displayedMarkers,
            displayedDrafts = displayedDrafts,
            displayedOutcomes = displayedOutcomes,
            stats = stats,
            selectedCategoryKey = selectedCategoryKey,
            selectedStatLabel = selectedStat?.label,
            authoredMarkers = authoredMarkers,
            onToggleCategoryKey = { key ->
                selectedCategoryKey = if (selectedCategoryKey == key) null else key
            },
            onSelectMarker = { marker ->
                val delta = Locations.MARKER_ZOOM_DELTA * 2.5
                mapRegion = RegionDto(
                    latitude = marker.latitude - delta * 0.20,
                    longitude = marker.longitude,
                    latitudeDelta = delta,
                    longitudeDelta = delta,
                )
                mapRegionVersion++
                selectedMarker = marker
                modalVisible = true
            },
            onResubmit = onResubmit,
            onResumeDraft = onResumeDraft,
            onDeleteDraft = { draftToDelete = it },
            onOpenTargetMarker = onOpenTargetMarker,
            onDismissOutcome = { outcome ->
                container.savedMarkersRepository.removeLocalOutcome(outcome.id)
                scope.launch {
                    runCatching { container.authSession.dismissSubmissionOutcome(outcome.id) }
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        ToastBanner(
            message = toastMessage,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = dockClearance),
        )
    }

    val pendingDelete = draftToDelete
    if (pendingDelete != null) {
        AlertDialog(
            onDismissRequest = { draftToDelete = null },
            containerColor = palette.surface,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = {
                Text(
                    text = "Delete Draft?",
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Text("Delete \"${pendingDelete.displayTitle}\"? Any unsent photos stored with this draft will be removed.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        draftToDelete = null
                        val removed = container.draftMarkersRepository.removeDraft(pendingDelete.id)
                        if (removed != null) {
                            onDraftDeleted(removed.id)
                            toastMessage = "Draft deleted"
                            val appContext = context.applicationContext
                            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                                DraftPhotoStorage.deleteFiles(
                                    appContext,
                                    removed.photos.map { it.localFileName },
                                )
                                removed.photos
                                    .mapNotNull { it.uploadedGuid }
                                    .filter { it.isNotBlank() }
                                    .forEach { guid -> runCatching { container.api.deletePhoto(guid) } }
                            }
                        }
                    },
                ) {
                    Text("Delete", color = palette.alert, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { draftToDelete = null }) {
                    Text("Cancel", color = palette.textSecondary)
                }
            },
        )
    }

    val markerForModal = selectedMarker
    if (modalVisible && markerForModal != null) {
        SavedMarkerModal(
            marker = markerForModal,
            repository = container.savedMarkersRepository,
            onDismiss = { modalVisible = false },
        )
    }
}

@Composable
private fun MyMarkersBottomOverlay(
    screenHeight: Dp,
    dockClearance: Dp,
    sheetDetent: SheetDetent,
    onSheetDetentChange: (SheetDetent) -> Unit,
    totalSavedCount: Int,
    totalDraftCount: Int,
    displayedMarkers: List<SavedMarker>,
    displayedDrafts: List<DraftMarker>,
    displayedOutcomes: List<SubmissionOutcomeDto>,
    stats: List<CategoryStat>,
    selectedCategoryKey: String?,
    selectedStatLabel: String?,
    authoredMarkers: Map<Int, MarkerDto>,
    onToggleCategoryKey: (String?) -> Unit,
    onSelectMarker: (SavedMarker) -> Unit,
    onResubmit: (MarkerDto) -> Unit = {},
    onResumeDraft: (DraftMarker) -> Unit,
    onDeleteDraft: (DraftMarker) -> Unit,
    onOpenTargetMarker: (Int) -> Unit,
    onDismissOutcome: (SubmissionOutcomeDto) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = lahmPalette
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()

    val peekHeight = maxOf(dockClearance + 82.dp, screenHeight * 0.22f)
    val mediumHeight = maxOf(dockClearance + 250.dp, screenHeight * 0.45f)
    val expandedHeight = screenHeight * 0.78f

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
                        if (velocityDpPerSec < -1500f) SheetDetent.EXPANDED else when (sheetDetent) {
                            SheetDetent.PEEK -> if (settled > (mediumHeight.value + expandedHeight.value) / 2f) {
                                SheetDetent.EXPANDED
                            } else {
                                SheetDetent.MEDIUM
                            }
                            SheetDetent.MEDIUM, SheetDetent.EXPANDED -> SheetDetent.EXPANDED
                        }
                    }
                    velocityDpPerSec > 420f -> {
                        if (velocityDpPerSec > 1500f) SheetDetent.PEEK else when (sheetDetent) {
                            SheetDetent.EXPANDED -> if (settled < (peekHeight.value + mediumHeight.value) / 2f) {
                                SheetDetent.PEEK
                            } else {
                                SheetDetent.MEDIUM
                            }
                            SheetDetent.MEDIUM, SheetDetent.PEEK -> SheetDetent.PEEK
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
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(currentSheetHeight),
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.borderSubtle),
            shadowElevation = 12.dp,
        ) {
            SavedMarkerStats(
                totalSavedCount = totalSavedCount,
                totalDraftCount = totalDraftCount,
                displayedMarkers = displayedMarkers,
                displayedDrafts = displayedDrafts,
                displayedOutcomes = displayedOutcomes,
                stats = stats,
                selectedCategoryKey = selectedCategoryKey,
                selectedStatLabel = selectedStatLabel,
                authoredMarkers = authoredMarkers,
                onToggleCategoryKey = { key ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleCategoryKey(key)
                },
                bottomClearance = dockClearance,
                headerDragModifier = sheetDragModifier,
                onCycleDetent = {
                    onSheetDetentChange(
                        when (sheetDetent) {
                            SheetDetent.PEEK -> SheetDetent.MEDIUM
                            SheetDetent.MEDIUM -> SheetDetent.EXPANDED
                            SheetDetent.EXPANDED -> SheetDetent.MEDIUM
                        },
                    )
                },
                onSelectMarker = onSelectMarker,
                onResubmit = onResubmit,
                onResumeDraft = onResumeDraft,
                onDeleteDraft = onDeleteDraft,
                onOpenTargetMarker = onOpenTargetMarker,
                onDismissOutcome = onDismissOutcome,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
fun SavedMarkerStats(
    totalSavedCount: Int,
    totalDraftCount: Int = 0,
    displayedMarkers: List<SavedMarker>,
    displayedDrafts: List<DraftMarker> = emptyList(),
    displayedOutcomes: List<SubmissionOutcomeDto> = emptyList(),
    stats: List<CategoryStat>,
    selectedCategoryKey: String? = null,
    selectedStatLabel: String? = null,
    authoredMarkers: Map<Int, MarkerDto> = emptyMap(),
    onToggleCategoryKey: (String?) -> Unit = {},
    bottomClearance: Dp = 86.dp,
    headerDragModifier: Modifier = Modifier,
    onCycleDetent: () -> Unit = {},
    onSelectMarker: (SavedMarker) -> Unit = {},
    onResubmit: (MarkerDto) -> Unit = {},
    onResumeDraft: (DraftMarker) -> Unit = {},
    onDeleteDraft: (DraftMarker) -> Unit = {},
    onOpenTargetMarker: (Int) -> Unit = {},
    onDismissOutcome: (SubmissionOutcomeDto) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val palette = lahmPalette
    val headerBadgeText = when {
        totalDraftCount > 0 && totalSavedCount > 0 ->
            "$totalDraftCount ${if (totalDraftCount == 1) "draft" else "drafts"} · $totalSavedCount saved"
        totalDraftCount > 0 ->
            "$totalDraftCount ${if (totalDraftCount == 1) "draft" else "drafts"}"
        else -> "$totalSavedCount saved"
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Draggable Grabber + Header Zone
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(headerDragModifier)
                .clickable(onClick = onCycleDetent)
                .padding(top = 10.dp, bottom = 12.dp),
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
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

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    EditorialKicker(text = "MY FIELD LOG")
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Saved Markers",
                        fontFamily = FontFamily.Serif,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary,
                    )
                }
                LahmCardBadge(text = headerBadgeText)
            }
        }

        LahmDivider()

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = bottomClearance),
        ) {
            if (stats.isEmpty() && displayedDrafts.isEmpty() && displayedOutcomes.isEmpty()) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp),
                ) {
                    Text(
                        text = "Nothing to see here yet...",
                        fontFamily = FontFamily.Serif,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = palette.primary,
                        modifier = Modifier.testTag(TestIds.MY_MARKERS_EMPTY),
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Save markers from Explore, or save a draft when you're offline.",
                        fontSize = 13.sp,
                        color = palette.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                // Passport Ink Stamps Strip
                if (stats.size <= 4) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        stats.forEach { stat ->
                            val isSelected = selectedCategoryKey == stat.key
                            val isDimmed = selectedCategoryKey != null && !isSelected
                            PassportStampMedallion(
                                type = stat.type,
                                label = stat.label,
                                count = stat.markerCount,
                                isFilled = isSelected,
                                isDimmed = isDimmed,
                                diameter = 58.dp,
                                onClick = { onToggleCategoryKey(stat.key) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag(if (stat.key == DRAFTS_FILTER_KEY) TestIds.SAVED_CATEGORY_DRAFTS else stat.key),
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(top = 4.dp, start = 4.dp, end = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        stats.forEach { stat ->
                            val isSelected = selectedCategoryKey == stat.key
                            val isDimmed = selectedCategoryKey != null && !isSelected
                            PassportStampMedallion(
                                type = stat.type,
                                label = stat.label,
                                count = stat.markerCount,
                                isFilled = isSelected,
                                isDimmed = isDimmed,
                                diameter = 58.dp,
                                onClick = { onToggleCategoryKey(stat.key) },
                                modifier = Modifier
                                    .width(72.dp)
                                    .testTag(if (stat.key == DRAFTS_FILTER_KEY) TestIds.SAVED_CATEGORY_DRAFTS else stat.key),
                            )
                        }
                    }
                }

                // Prominent Unsent Drafts Section
                if (displayedDrafts.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(18.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        EditorialKicker(text = "UNSENT DRAFTS")
                        if (selectedCategoryKey == DRAFTS_FILTER_KEY && stats.size > 1) {
                            Text(
                                text = "Show All",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.primary,
                                modifier = Modifier.clickable { onToggleCategoryKey(null) },
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        displayedDrafts.forEach { draft ->
                            DraftMarkerRowCard(
                                draft = draft,
                                onResume = { onResumeDraft(draft) },
                                onDelete = { onDeleteDraft(draft) },
                            )
                        }
                    }
                }

                // Submission outcomes (Merged / Removed) inside Authored lifecycle
                if (displayedOutcomes.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(18.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        EditorialKicker(text = "SUBMISSION UPDATES")
                        if (selectedCategoryKey == SavedMarkerCategory.TYPE_AUTHORED && displayedMarkers.isEmpty()) {
                            Text(
                                text = "Show All",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.primary,
                                modifier = Modifier.clickable { onToggleCategoryKey(null) },
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        displayedOutcomes.forEach { outcome ->
                            SubmissionOutcomeRowCard(
                                outcome = outcome,
                                onOpenTarget = {
                                    val targetId = outcome.targetMarkerId
                                        ?: outcome.originalMarkerId.takeIf { outcome.isPhotoApproved && it > 0 }
                                    targetId?.let { onOpenTargetMarker(it) }
                                },
                                onDismiss = { onDismissOutcome(outcome) },
                            )
                        }
                    }
                }

                if (displayedMarkers.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(18.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        EditorialKicker(
                            text = if (selectedStatLabel != null) {
                                "SAVED LOCATIONS · ${selectedStatLabel.uppercase()}"
                            } else {
                                "SAVED LOCATIONS"
                            },
                        )
                        if (selectedCategoryKey != null) {
                            Text(
                                text = "Show All",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.primary,
                                modifier = Modifier.clickable { onToggleCategoryKey(null) },
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))

                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = palette.surfaceSecondary,
                        border = BorderStroke(1.dp, palette.borderSubtle),
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            displayedMarkers.forEachIndexed { index, marker ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onSelectMarker(marker) }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    MarkerIconPlaque(type = marker.type, size = 22.dp)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                text = marker.name,
                                                fontFamily = FontFamily.Serif,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = palette.textPrimary,
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                            val authored = authoredMarkers[marker.id]
                                            if (authored != null) {
                                                val approved = authored.isApproved
                                                val rejected = authored.isRejected
                                                Surface(
                                                    shape = CircleShape,
                                                    color = (when {
                                                        rejected -> palette.alert
                                                        approved -> palette.goGreen
                                                        else -> palette.accent
                                                    }).copy(alpha = 0.2f),
                                                ) {
                                                    Text(
                                                        text = if (rejected) "Needs Changes" else if (approved) "Live" else "Pending",
                                                        color = when {
                                                            rejected -> palette.alert
                                                            approved -> palette.goGreen
                                                            else -> palette.primary
                                                        },
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                    )
                                                }
                                            }
                                        }
                                        authoredMarkers[marker.id]?.takeIf { it.isRejected }?.let { rejected ->
                                            rejected.activeRejectionReason?.let { Text(it, color = palette.textSecondary, fontSize = 14.sp) }
                                            TextButton(
                                                onClick = { onResubmit(rejected) },
                                                modifier = Modifier.testTag(TestIds.MY_MARKERS_EDIT_RESUBMIT_BUTTON),
                                            ) { Text("Edit & Resubmit", color = palette.primary) }
                                        }
                                        val labels = marker.categories.map { it.displayLabel }.filter { it.isNotBlank() }
                                        if (labels.isNotEmpty()) {
                                            Text(
                                                text = labels.joinToString(" • "),
                                                fontSize = 12.sp,
                                                color = palette.textSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = palette.textSecondary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                if (index < displayedMarkers.lastIndex) {
                                    LahmDivider()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DraftMarkerRowCard(
    draft: DraftMarker,
    onResume: () -> Unit,
    onDelete: () -> Unit,
) {
    val palette = lahmPalette
    val context = LocalContext.current
    val accent = inkColorForCategoryType(DRAFTS_CATEGORY_TYPE)
    val thumbUri = remember(draft.photos.firstOrNull()?.localFileName) {
        draft.photos.firstOrNull()?.localFileName?.let { DraftPhotoStorage.uriFor(context, it) }
    }
    val subtitle = remember(draft.photos.size, draft.hasLocation, draft.updatedAtEpochMs) {
        buildList {
            if (draft.photos.isNotEmpty()) {
                add(if (draft.photos.size == 1) "1 photo" else "${draft.photos.size} photos")
            }
            if (!draft.hasLocation) {
                add("No location")
            }
            if (draft.updatedAtEpochMs > 0L) {
                val rel = android.text.format.DateUtils.getRelativeTimeSpanString(
                    draft.updatedAtEpochMs,
                    System.currentTimeMillis(),
                    android.text.format.DateUtils.MINUTE_IN_MILLIS,
                    android.text.format.DateUtils.FORMAT_ABBREV_RELATIVE,
                )
                add("Saved $rel")
            }
        }.joinToString(" • ")
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onResume),
        shape = RoundedCornerShape(14.dp),
        color = palette.surfaceSecondary,
        border = BorderStroke(1.2.dp, accent.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (thumbUri != null) {
                AsyncImage(
                    model = thumbUri,
                    contentDescription = draft.displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, palette.borderSubtle, RoundedCornerShape(10.dp)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.EditNote,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = draft.displayTitle,
                    fontFamily = FontFamily.Serif,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = accent.copy(alpha = 0.16f),
                    ) {
                        Text(
                            text = "Draft",
                            color = accent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    if (subtitle.isNotEmpty()) {
                        Text(
                            text = subtitle,
                            fontSize = 12.sp,
                            color = palette.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Surface(
                onClick = onResume,
                shape = CircleShape,
                color = palette.primary,
                modifier = Modifier.testTag(TestIds.DRAFT_CARD_RESUME_BUTTON),
            ) {
                Text(
                    text = "Resume",
                    color = palette.onPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                )
            }

            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(palette.alert.copy(alpha = 0.10f))
                    .clickable(onClick = onDelete)
                    .testTag(TestIds.DRAFT_CARD_DELETE_BUTTON),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Delete,
                    contentDescription = "Delete draft",
                    tint = palette.alert,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun SubmissionOutcomeRowCard(
    outcome: SubmissionOutcomeDto,
    onOpenTarget: () -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = lahmPalette
    val accent = when {
        outcome.isPhotoApproved -> palette.goGreen
        outcome.isMerged -> palette.primary
        else -> palette.alert
    }
    val leadingIcon = when {
        outcome.isPhotoApproved -> Icons.Filled.CheckCircle
        outcome.isPhotoRejected -> Icons.Filled.ImageNotSupported
        outcome.isMerged -> Icons.Filled.MergeType
        else -> Icons.Filled.Cancel
    }
    val badgeLabel = when {
        outcome.isPhotoApproved -> "Photo Live"
        outcome.isPhotoRejected -> "Photo Not Added"
        outcome.isRejected -> "Needs Changes"
        outcome.isMerged -> "Merged"
        else -> "Removed"
    }
    val liveMarkerId = outcome.targetMarkerId
        ?: outcome.originalMarkerId.takeIf { outcome.isPhotoApproved && it > 0 }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = palette.surfaceSecondary,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp),
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = outcome.markerName,
                        fontFamily = FontFamily.Serif,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Surface(
                        shape = CircleShape,
                        color = accent.copy(alpha = 0.16f),
                    ) {
                        Text(
                            text = badgeLabel,
                            color = accent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }

                when {
                    outcome.isPhotoApproved -> {
                        Text(
                            text = "Your photo for ${outcome.markerName} is now live",
                            fontSize = 12.5.sp,
                            color = palette.textSecondary,
                        )
                        if (liveMarkerId != null) {
                            Row(
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .clickable(onClick = onOpenTarget),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "View live marker",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.primary,
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    tint = palette.primary,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                    }

                    outcome.isPhotoRejected -> {
                        Text(
                            text = "Your photo for ${outcome.markerName} wasn't added",
                            fontSize = 12.5.sp,
                            color = palette.textSecondary,
                        )
                        val note = outcome.moderatorNote?.trim().orEmpty()
                        if (note.isNotEmpty()) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                shape = RoundedCornerShape(8.dp),
                                color = palette.surface,
                                border = BorderStroke(1.dp, palette.borderSubtle),
                            ) {
                                Text(
                                    text = note,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    color = palette.textPrimary,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }

                    outcome.isMerged -> {
                        val targetName = outcome.targetMarkerName?.trim().orEmpty()
                        Text(
                            text = if (targetName.isEmpty()) "Combined into an existing marker." else "Merged into \"$targetName\"",
                            fontSize = 12.5.sp,
                            color = palette.textSecondary,
                        )
                        if (outcome.targetMarkerId != null) {
                            Row(
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .clickable(onClick = onOpenTarget),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "View live marker",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.primary,
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    tint = palette.primary,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                    }

                    else -> {
                        val note = outcome.moderatorNote?.trim().orEmpty()
                        Text(
                            text = note.ifEmpty { if (outcome.isRejected) "Rejected by a moderator." else "Removed by a moderator." },
                            fontSize = 12.5.sp,
                            color = palette.textSecondary,
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(palette.surface)
                    .border(1.dp, palette.borderSubtle, CircleShape)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Dismiss update",
                    tint = palette.textSecondary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SavedMarkerModal(
    marker: SavedMarker,
    repository: SavedMarkersRepository,
    onDismiss: () -> Unit,
) {
    val palette = lahmPalette
    val allSaved by repository.savedMarkers.collectAsState()
    val existingCustomCategories = remember(allSaved) { repository.getAllCustomCategories() }

    val initialCustom = remember(marker) {
        marker.categories.firstOrNull { it.type == SavedMarkerCategory.TYPE_CUSTOM }
            ?: SavedMarkerCategory.custom("")
    }

    var savedMarker by remember(marker) { mutableStateOf(marker) }
    var customCategory by remember(marker) { mutableStateOf(initialCustom) }

    fun isActive(type: String): Boolean =
        savedMarker.categories.any { it.type == type }

    fun toggleCategory(category: SavedMarkerCategory) {
        if (isActive(category.type)) {
            val remaining = savedMarker.categories.filter { it.type != category.type }
            if (category.type == SavedMarkerCategory.TYPE_CUSTOM) {
                customCategory = SavedMarkerCategory.custom("")
            }
            savedMarker = savedMarker.copy(categories = remaining)
        } else {
            savedMarker = savedMarker.copy(categories = savedMarker.categories + category)
        }
    }

    LaunchedEffect(customCategory) {
        if (isActive(SavedMarkerCategory.TYPE_CUSTOM)) {
            val others = savedMarker.categories.filter { it.type != SavedMarkerCategory.TYPE_CUSTOM }
            savedMarker = savedMarker.copy(categories = others + customCategory)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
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
                    .padding(start = 18.dp, end = 18.dp, top = 28.dp, bottom = 112.dp),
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
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        EditorialKicker(text = "SAVE TO FIELD LOG")
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = marker.name,
                            fontFamily = FontFamily.Serif,
                            fontSize = 23.sp,
                            lineHeight = 29.sp,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "You have saved this marker to your map. Select one or more of the categories below.",
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = palette.textSecondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 8.dp, bottom = 20.dp, start = 4.dp, end = 4.dp),
                        )

                        // Passport Ink Stamp Selector Row (Visited, Authored, For Later, Custom)
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = palette.surfaceSecondary.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, palette.borderSubtle),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                PassportStampMedallion(
                                    type = SavedMarkerCategory.TYPE_VISITED,
                                    label = "Visited",
                                    isFilled = isActive(SavedMarkerCategory.TYPE_VISITED),
                                    isMuted = !isActive(SavedMarkerCategory.TYPE_VISITED),
                                    diameter = 54.dp,
                                    onClick = { toggleCategory(SavedMarkerCategory.VISITED) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag(TestIds.SAVED_CATEGORY_VISITED),
                                )
                                PassportStampMedallion(
                                    type = SavedMarkerCategory.TYPE_AUTHORED,
                                    label = "Authored",
                                    isFilled = isActive(SavedMarkerCategory.TYPE_AUTHORED),
                                    isMuted = !isActive(SavedMarkerCategory.TYPE_AUTHORED),
                                    diameter = 54.dp,
                                    onClick = { toggleCategory(SavedMarkerCategory.AUTHORED) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag(TestIds.SAVED_CATEGORY_AUTHORED),
                                )
                                PassportStampMedallion(
                                    type = SavedMarkerCategory.TYPE_FOR_LATER,
                                    label = "For Later",
                                    isFilled = isActive(SavedMarkerCategory.TYPE_FOR_LATER),
                                    isMuted = !isActive(SavedMarkerCategory.TYPE_FOR_LATER),
                                    diameter = 54.dp,
                                    onClick = { toggleCategory(SavedMarkerCategory.FOR_LATER) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag(TestIds.SAVED_CATEGORY_FOR_LATER),
                                )
                                PassportStampMedallion(
                                    type = SavedMarkerCategory.TYPE_CUSTOM,
                                    label = customCategory.value?.takeIf { it.isNotBlank() } ?: SavedMarkerCategory.TYPE_CUSTOM,
                                    isFilled = isActive(SavedMarkerCategory.TYPE_CUSTOM),
                                    isMuted = !isActive(SavedMarkerCategory.TYPE_CUSTOM),
                                    diameter = 54.dp,
                                    onClick = { toggleCategory(customCategory) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag(TestIds.SAVED_CATEGORY_CUSTOM),
                                )
                            }
                        }

                        if (isActive(SavedMarkerCategory.TYPE_CUSTOM)) {
                            Spacer(modifier = Modifier.height(12.dp))
                            CustomCategoryTypeahead(
                                query = customCategory.value.orEmpty(),
                                options = existingCustomCategories,
                                onQueryChange = { value ->
                                    customCategory = SavedMarkerCategory.custom(value)
                                },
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
                    icon = Icons.Outlined.Delete,
                    contentDescription = "Delete",
                    tint = palette.alert,
                    onClick = {
                        repository.removeMarker(savedMarker.id)
                        onDismiss()
                    },
                    modifier = Modifier.testTag(TestIds.SAVED_DELETE_BUTTON),
                )
                LahmButton(
                    text = "Done",
                    color = palette.primary,
                    enabled = savedMarker.categories.isNotEmpty(),
                    elevated = true,
                    onClick = {
                        repository.updateMarker(savedMarker)
                        onDismiss()
                    },
                    modifier = Modifier.testTag(TestIds.SAVED_DONE_BUTTON),
                )
            }
        }
    }
}

@Composable
private fun CustomCategoryTypeahead(
    query: String,
    options: List<String>,
    onQueryChange: (String) -> Unit,
) {
    val palette = lahmPalette
    var showSuggestions by remember { mutableStateOf(false) }
    val matches = remember(query, options) {
        FuzzyMatcher.search(query, options)
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(palette.surfaceSecondary)
                .border(1.5.dp, palette.accent.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            if (query.isEmpty()) {
                Text(
                    text = "Find or Add Custom Category",
                    color = palette.textSecondary.copy(alpha = 0.75f),
                    fontSize = 15.sp,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = {
                    onQueryChange(it)
                    showSuggestions = true
                },
                singleLine = true,
                cursorBrush = SolidColor(palette.primary),
                textStyle = TextStyle(color = palette.textPrimary, fontSize = 15.sp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(TestIds.SAVED_CUSTOM_INPUT),
            )
        }

        if (showSuggestions && matches.isNotEmpty() && !(matches.size == 1 && matches[0].equals(query, ignoreCase = true))) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                shape = RoundedCornerShape(14.dp),
                color = palette.surface,
                shadowElevation = 4.dp,
                border = BorderStroke(1.dp, palette.borderSubtle),
            ) {
                Column {
                    matches.forEachIndexed { idx, suggestion ->
                        if (idx > 0) LahmDivider()
                        Text(
                            text = suggestion,
                            fontSize = 15.sp,
                            color = palette.textPrimary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onQueryChange(suggestion)
                                    showSuggestions = false
                                }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                        )
                    }
                }
            }
        }
    }
}

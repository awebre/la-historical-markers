package com.austinwebre.lahistoricalmarkers.android.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.location.Location
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Streetview
import androidx.compose.material.icons.outlined.StarBorder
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
import com.austinwebre.lahistoricalmarkers.android.components.MapPin
import com.austinwebre.lahistoricalmarkers.android.components.MapWithBorder
import com.austinwebre.lahistoricalmarkers.android.components.MarkerTypeSelector
import com.austinwebre.lahistoricalmarkers.android.components.hasGoogleMapsApiKey
import com.austinwebre.lahistoricalmarkers.android.components.openGoogleStreetView
import com.austinwebre.lahistoricalmarkers.android.theme.lahmPalette
import com.austinwebre.lahistoricalmarkers.domain.Locations
import com.austinwebre.lahistoricalmarkers.domain.TestIds
import com.austinwebre.lahistoricalmarkers.model.MarkerDto
import com.austinwebre.lahistoricalmarkers.model.MarkerPhotoEntry
import com.austinwebre.lahistoricalmarkers.model.MergeMarkersRequestDto
import com.austinwebre.lahistoricalmarkers.model.RegionDto
import com.austinwebre.lahistoricalmarkers.model.UserLocationDto
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val MergeTopBarLight = Color(0xFF432812)
private val MergeTopBarDark = Color(0xFF17120D)
private val MergeTopBarText = Color(0xFFFAF6F0)

private enum class MergeLocationMode {
    FIRST,
    SECOND,
    CUSTOM,
}

private data class MergePhotoItem(
    val entry: MarkerPhotoEntry,
    val sourceLabel: String,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MergeMarkersScreen(
    container: AppContainer,
    firstMarker: MarkerDto,
    secondMarker: MarkerDto,
    onMerged: (MarkerDto) -> Unit,
    onNavigateBack: () -> Unit,
) {
    val palette = lahmPalette
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val photosBaseUrl = container.config.photosUrl
    val supportsSatelliteToggle = remember(context) { hasGoogleMapsApiKey(context) }

    val defaultKeepFirst = remember(firstMarker.id, secondMarker.id, firstMarker.isApproved, secondMarker.isApproved) {
        when {
            firstMarker.isApproved && !secondMarker.isApproved -> true
            !firstMarker.isApproved && secondMarker.isApproved -> false
            else -> firstMarker.id <= secondMarker.id
        }
    }

    val allPhotos = remember(firstMarker, secondMarker, photosBaseUrl) {
        val seen = linkedSetOf<String>()
        buildList {
            for (entry in firstMarker.displayPhotoEntries(photosBaseUrl)) {
                if (seen.add(entry.guid)) add(MergePhotoItem(entry, "#${firstMarker.id}"))
            }
            for (entry in secondMarker.displayPhotoEntries(photosBaseUrl)) {
                if (seen.add(entry.guid)) add(MergePhotoItem(entry, "#${secondMarker.id}"))
            }
        }
    }

    val initialPrimary = remember(defaultKeepFirst, firstMarker, secondMarker) {
        if (defaultKeepFirst) firstMarker else secondMarker
    }
    val initialSecondary = remember(defaultKeepFirst, firstMarker, secondMarker) {
        if (defaultKeepFirst) secondMarker else firstMarker
    }

    var keepFirst by remember { mutableStateOf(defaultKeepFirst) }
    var locationMode by remember {
        mutableStateOf(if (defaultKeepFirst) MergeLocationMode.FIRST else MergeLocationMode.SECOND)
    }
    var customLat by remember { mutableStateOf(initialPrimary.latitude) }
    var customLng by remember { mutableStateOf(initialPrimary.longitude) }
    var coordinatesValid by remember { mutableStateOf(true) }
    var isHybridMap by remember { mutableStateOf(false) }
    var isMapMoving by remember { mutableStateOf(false) }
    var copiedCoordinates by remember { mutableStateOf(false) }
    var expandedPhoto by remember { mutableStateOf<MergePhotoItem?>(null) }
    var name by remember {
        mutableStateOf(initialPrimary.name.ifBlank { initialSecondary.name })
    }
    var description by remember {
        mutableStateOf(initialPrimary.description.ifBlank { initialSecondary.description })
    }
    var markerType by remember { mutableStateOf(initialPrimary.type) }
    var isApproved by remember { mutableStateOf(firstMarker.isApproved || secondMarker.isApproved) }
    var selectedPhotoGuids by remember { mutableStateOf(allPhotos.map { it.entry.guid }.toSet()) }
    var primaryPhotoGuid by remember {
        mutableStateOf(
            initialPrimary.displayPhotoEntries(photosBaseUrl).firstOrNull()?.guid
                ?: allPhotos.firstOrNull()?.entry?.guid,
        )
    }
    var isMerging by remember { mutableStateOf(false) }
    var showConfirm by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    val survivingMarker = if (keepFirst) firstMarker else secondMarker
    val deletedMarker = if (keepFirst) secondMarker else firstMarker
    val chosenLat = when (locationMode) {
        MergeLocationMode.FIRST -> firstMarker.latitude
        MergeLocationMode.SECOND -> secondMarker.latitude
        MergeLocationMode.CUSTOM -> customLat
    }
    val chosenLng = when (locationMode) {
        MergeLocationMode.FIRST -> firstMarker.longitude
        MergeLocationMode.SECOND -> secondMarker.longitude
        MergeLocationMode.CUSTOM -> customLng
    }
    val selectedPinLabel = when (locationMode) {
        MergeLocationMode.FIRST -> "Pin A (#${firstMarker.id})"
        MergeLocationMode.SECOND -> "Pin B (#${secondMarker.id})"
        MergeLocationMode.CUSTOM -> "Custom Pin"
    }
    val distanceBetweenPinsText = remember(firstMarker, secondMarker) {
        val results = FloatArray(1)
        Location.distanceBetween(
            firstMarker.latitude,
            firstMarker.longitude,
            secondMarker.latitude,
            secondMarker.longitude,
            results,
        )
        val meters = results[0].toDouble()
        val feet = meters * 3.28084
        if (feet < 1000.0) {
            "${feet.roundToInt()} ft apart"
        } else {
            String.format(Locale.US, "%.2f mi apart", meters / 1609.344)
        }
    }
    val canSubmit = !isMerging &&
        name.trim().isNotEmpty() &&
        (locationMode != MergeLocationMode.CUSTOM || coordinatesValid)

    val bothPinsRegion = remember(firstMarker, secondMarker) {
        val midLat = (firstMarker.latitude + secondMarker.latitude) / 2.0
        val midLng = (firstMarker.longitude + secondMarker.longitude) / 2.0
        val spanLat = maxOf(0.004, abs(firstMarker.latitude - secondMarker.latitude) * 2.4)
        val spanLng = maxOf(0.004, abs(firstMarker.longitude - secondMarker.longitude) * 2.4)
        RegionDto(
            latitude = midLat,
            longitude = midLng,
            latitudeDelta = spanLat,
            longitudeDelta = spanLng,
        )
    }
    var mapRegion by remember(bothPinsRegion) { mutableStateOf(bothPinsRegion) }
    var regionVersion by remember { mutableIntStateOf(0) }

    fun focusMapOn(latitude: Double, longitude: Double, delta: Double) {
        mapRegion = RegionDto(
            latitude = latitude,
            longitude = longitude,
            latitudeDelta = delta,
            longitudeDelta = delta,
        )
        regionVersion++
    }

    fun focusMapOnBothPins() {
        mapRegion = bothPinsRegion
        regionVersion++
    }

    val mapPins = remember(firstMarker, secondMarker) {
        listOf(
            MapPin(
                id = firstMarker.id,
                title = "A • #${firstMarker.id}: ${firstMarker.name}",
                latitude = firstMarker.latitude,
                longitude = firstMarker.longitude,
                type = firstMarker.type,
            ),
            MapPin(
                id = secondMarker.id,
                title = "B • #${secondMarker.id}: ${secondMarker.name}",
                latitude = secondMarker.latitude,
                longitude = secondMarker.longitude,
                type = secondMarker.type,
            ),
        )
    }

    fun togglePhoto(guid: String) {
        if (guid in selectedPhotoGuids) {
            val next = selectedPhotoGuids - guid
            selectedPhotoGuids = next
            if (primaryPhotoGuid == guid) {
                primaryPhotoGuid = allPhotos.firstOrNull { it.entry.guid in next }?.entry?.guid
            }
        } else {
            selectedPhotoGuids = selectedPhotoGuids + guid
            if (primaryPhotoGuid == null) {
                primaryPhotoGuid = guid
            }
        }
    }

    fun executeMerge() {
        scope.launch {
            error = ""
            isMerging = true
            val orderedKept = allPhotos
                .map { it.entry.guid }
                .filter { it in selectedPhotoGuids }
            val request = MergeMarkersRequestDto(
                sourceMarkerId = deletedMarker.id,
                name = name.trim(),
                description = description.trim(),
                latitude = chosenLat,
                longitude = chosenLng,
                type = markerType,
                isApproved = isApproved,
                keepPhotoGuids = orderedKept,
                primaryPhotoGuid = primaryPhotoGuid,
            )
            runCatching {
                container.moderationApi.mergeMarkers(
                    targetMarkerId = survivingMarker.id,
                    request = request,
                )
            }.onSuccess { merged ->
                isMerging = false
                onMerged(merged)
            }.onFailure { t ->
                isMerging = false
                error = t.message?.takeIf { it.isNotBlank() }
                    ?: "Failed to merge markers. Please try again."
            }
        }
    }

    BackHandler(enabled = isMerging) {
        // Prevent cancelling an in-flight merge request
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "DUPLICATE MERGE",
                            color = palette.accent,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.4.sp,
                        )
                        Text(
                            text = "Merge Markers",
                            fontFamily = FontFamily.Serif,
                            color = MergeTopBarText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack, enabled = !isMerging) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Cancel",
                            tint = MergeTopBarText,
                        )
                    }
                },
                actions = {
                    Surface(
                        onClick = { showConfirm = true },
                        enabled = canSubmit,
                        shape = CircleShape,
                        color = if (canSubmit) palette.accent else MergeTopBarText.copy(alpha = 0.16f),
                        modifier = Modifier
                            .padding(end = 10.dp)
                            .testTag(TestIds.MERGE_MARKERS_SUBMIT_BUTTON),
                    ) {
                        Text(
                            text = if (isMerging) "Merging..." else "Merge",
                            color = if (canSubmit) MergeTopBarDark else MergeTopBarText.copy(alpha = 0.45f),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = if (palette.isDark) MergeTopBarDark else MergeTopBarLight,
                    titleContentColor = MergeTopBarText,
                    navigationIconContentColor = MergeTopBarText,
                ),
            )
        },
        containerColor = palette.background,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .imePadding()
                .background(palette.background),
        ) {
            if (palette.isDark) {
                LahmDivider()
            }

            if (error.isNotEmpty()) {
                Box(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
                    LahmAlert(alertText = error, onDismiss = { error = "" })
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // 1. Surviving marker selector
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        EditorialKicker(text = "1. CHOOSE SURVIVING MARKER")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            SurvivingOptionCard(
                                marker = firstMarker,
                                label = "A",
                                selected = keepFirst,
                                enabled = !isMerging,
                                onClick = { keepFirst = true },
                                modifier = Modifier.weight(1f),
                            )
                            SurvivingOptionCard(
                                marker = secondMarker,
                                label = "B",
                                selected = !keepFirst,
                                enabled = !isMerging,
                                onClick = { keepFirst = false },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Text(
                            text = "Marker #${deletedMarker.id} will be deleted after transferring selected photos and reports to #${survivingMarker.id}.",
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = palette.textSecondary,
                        )
                    }
                }

                // 2. Photos picker
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            EditorialKicker(text = "2. PHOTOS TO KEEP (${selectedPhotoGuids.size}/${allPhotos.size})")
                            if (allPhotos.isNotEmpty()) {
                                Text(
                                    text = if (selectedPhotoGuids.size == allPhotos.size) "Deselect All" else "Select All",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.primary,
                                    modifier = Modifier.clickable {
                                        if (selectedPhotoGuids.size == allPhotos.size) {
                                            selectedPhotoGuids = emptySet()
                                            primaryPhotoGuid = null
                                        } else {
                                            selectedPhotoGuids = allPhotos.map { it.entry.guid }.toSet()
                                            if (primaryPhotoGuid == null) {
                                                primaryPhotoGuid = allPhotos.firstOrNull()?.entry?.guid
                                            }
                                        }
                                    },
                                )
                            }
                        }

                        if (allPhotos.isEmpty()) {
                            Text(
                                text = "Neither marker has photos attached.",
                                fontSize = 13.sp,
                                color = palette.textSecondary,
                            )
                        } else {
                            allPhotos.chunked(2).forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    rowItems.forEach { item ->
                                        val isKept = item.entry.guid in selectedPhotoGuids
                                        val isPrimary = isKept && primaryPhotoGuid == item.entry.guid
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(112.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(palette.surfaceSecondary)
                                                    .border(
                                                        width = if (isPrimary) 2.5.dp else if (isKept) 1.5.dp else 1.dp,
                                                        color = if (isPrimary) palette.accent else if (isKept) palette.primary else palette.borderSubtle,
                                                        shape = RoundedCornerShape(10.dp),
                                                    )
                                                    .clickable { togglePhoto(item.entry.guid) },
                                            ) {
                                                AsyncImage(
                                                    model = item.entry.url,
                                                    contentDescription = "Photo from ${item.sourceLabel}",
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .alpha(if (isKept) 1f else 0.35f),
                                                )
                                                Text(
                                                    text = item.sourceLabel,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White,
                                                    modifier = Modifier
                                                        .align(Alignment.TopStart)
                                                        .padding(6.dp)
                                                        .clip(CircleShape)
                                                        .background(Color.Black.copy(alpha = 0.68f))
                                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                                )
                                                Icon(
                                                    imageVector = if (isKept) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                                                    contentDescription = if (isKept) "Selected" else "Not selected",
                                                    tint = if (isKept) palette.goGreen else Color.White,
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(6.dp)
                                                        .size(22.dp)
                                                        .clip(CircleShape)
                                                        .background(Color.Black.copy(alpha = 0.45f)),
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomEnd)
                                                        .padding(6.dp)
                                                        .size(26.dp)
                                                        .clip(CircleShape)
                                                        .background(Color.Black.copy(alpha = 0.62f))
                                                        .clickable { expandedPhoto = item },
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Filled.OpenInFull,
                                                        contentDescription = "Expand photo from ${item.sourceLabel}",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(14.dp),
                                                    )
                                                }
                                            }

                                            if (isKept) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                    modifier = Modifier.clickable { primaryPhotoGuid = item.entry.guid },
                                                ) {
                                                    Icon(
                                                        imageVector = if (isPrimary) Icons.Filled.Star else Icons.Outlined.StarBorder,
                                                        contentDescription = null,
                                                        tint = if (isPrimary) palette.primary else palette.textSecondary,
                                                        modifier = Modifier.size(14.dp),
                                                    )
                                                    Text(
                                                        text = if (isPrimary) "Primary Photo" else "Make Primary",
                                                        fontSize = 11.5.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = if (isPrimary) palette.primary else palette.textSecondary,
                                                    )
                                                }
                                            } else {
                                                Text(
                                                    text = "Will be removed",
                                                    fontSize = 11.sp,
                                                    color = palette.alert,
                                                )
                                            }
                                        }
                                    }
                                    if (rowItems.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }

                // 3. Location picker & placement verification tools
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            EditorialKicker(text = "3. PIN LOCATION")
                            Surface(
                                shape = CircleShape,
                                color = palette.accent.copy(alpha = 0.22f),
                            ) {
                                Text(
                                    text = distanceBetweenPinsText,
                                    color = palette.primary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                )
                            }
                        }

                        val isAdjustingPin = locationMode == MergeLocationMode.CUSTOM
                        Box(modifier = Modifier.fillMaxWidth()) {
                            MapWithBorder(
                                region = mapRegion,
                                regionVersion = regionVersion,
                                pins = mapPins,
                                singlePin = if (isAdjustingPin) {
                                    null
                                } else {
                                    UserLocationDto(latitude = chosenLat, longitude = chosenLng)
                                },
                                isHybrid = isHybridMap,
                                onCameraMovingChange = { moving ->
                                    if (isAdjustingPin) {
                                        isMapMoving = moving
                                    }
                                },
                                onCameraMove = { movingRegion ->
                                    if (isAdjustingPin) {
                                        if (abs(movingRegion.latitude - customLat) > 1e-6 ||
                                            abs(movingRegion.longitude - customLng) > 1e-6
                                        ) {
                                            customLat = movingRegion.latitude
                                            customLng = movingRegion.longitude
                                            coordinatesValid = true
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(if (isAdjustingPin) 220.dp else 190.dp),
                            )

                            if (isAdjustingPin) {
                                CenteredTargetMapPin(
                                    type = markerType,
                                    isMoving = isMapMoving,
                                    modifier = Modifier.align(Alignment.Center),
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = palette.primary.copy(alpha = 0.94f),
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(8.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.OpenWith,
                                            contentDescription = null,
                                            tint = palette.onPrimary,
                                            modifier = Modifier.size(13.dp),
                                        )
                                        Text(
                                            text = "Pan map to position pin",
                                            color = palette.onPrimary,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            } else {
                                Surface(
                                    shape = CircleShape,
                                    color = palette.primary.copy(alpha = 0.92f),
                                    modifier = Modifier
                                        .align(Alignment.TopStart)
                                        .padding(8.dp),
                                ) {
                                    Text(
                                        text = "Using $selectedPinLabel",
                                        color = palette.onPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                    )
                                }
                            }

                            if (supportsSatelliteToggle) {
                                Surface(
                                    onClick = { isHybridMap = !isHybridMap },
                                    shape = CircleShape,
                                    color = (if (palette.isDark) MergeTopBarDark else MergeTopBarLight).copy(alpha = 0.88f),
                                    border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.55f)),
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(8.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            imageVector = if (isHybridMap) Icons.Filled.Map else Icons.Filled.SatelliteAlt,
                                            contentDescription = if (isHybridMap) "Standard map" else "Satellite map",
                                            tint = MergeTopBarText,
                                            modifier = Modifier.size(13.dp),
                                        )
                                        Text(
                                            text = if (isHybridMap) "Map" else "Satellite",
                                            color = MergeTopBarText,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }

                        // Zoom / snap controls
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (locationMode == MergeLocationMode.CUSTOM) {
                                Text(
                                    text = "Snap to:",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textSecondary,
                                )
                                MergeZoomPill(label = "Pin A") {
                                    customLat = firstMarker.latitude
                                    customLng = firstMarker.longitude
                                    coordinatesValid = true
                                    focusMapOn(firstMarker.latitude, firstMarker.longitude, Locations.MARKER_ZOOM_DELTA)
                                }
                                MergeZoomPill(label = "Pin B") {
                                    customLat = secondMarker.latitude
                                    customLng = secondMarker.longitude
                                    coordinatesValid = true
                                    focusMapOn(secondMarker.latitude, secondMarker.longitude, Locations.MARKER_ZOOM_DELTA)
                                }
                            } else {
                                Text(
                                    text = "Zoom:",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textSecondary,
                                )
                                MergeZoomPill(label = "Both") { focusMapOnBothPins() }
                                MergeZoomPill(label = "Pin A") {
                                    focusMapOn(firstMarker.latitude, firstMarker.longitude, Locations.MARKER_ZOOM_DELTA)
                                }
                                MergeZoomPill(label = "Pin B") {
                                    focusMapOn(secondMarker.latitude, secondMarker.longitude, Locations.MARKER_ZOOM_DELTA)
                                }
                            }
                        }

                        // 3-way placement selector
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MergeQuickChip(
                                label = "Use A (#${firstMarker.id})",
                                selected = locationMode == MergeLocationMode.FIRST,
                                onClick = {
                                    locationMode = MergeLocationMode.FIRST
                                    coordinatesValid = true
                                    focusMapOn(firstMarker.latitude, firstMarker.longitude, Locations.MARKER_ZOOM_DELTA)
                                },
                            )
                            MergeQuickChip(
                                label = "Use B (#${secondMarker.id})",
                                selected = locationMode == MergeLocationMode.SECOND,
                                onClick = {
                                    locationMode = MergeLocationMode.SECOND
                                    coordinatesValid = true
                                    focusMapOn(secondMarker.latitude, secondMarker.longitude, Locations.MARKER_ZOOM_DELTA)
                                },
                            )
                            MergeQuickChip(
                                label = "Adjust Pin",
                                selected = locationMode == MergeLocationMode.CUSTOM,
                                onClick = {
                                    if (locationMode != MergeLocationMode.CUSTOM) {
                                        customLat = chosenLat
                                        customLng = chosenLng
                                        coordinatesValid = true
                                        locationMode = MergeLocationMode.CUSTOM
                                        focusMapOn(chosenLat, chosenLng, Locations.MARKER_ZOOM_DELTA)
                                    }
                                },
                            )
                        }

                        // Coordinates + Copy
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = String.format(Locale.US, "%s: %.5f, %.5f", selectedPinLabel, chosenLat, chosenLng),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.5.sp,
                                color = palette.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                onClick = {
                                    val coords = String.format(Locale.US, "%.6f, %.6f", chosenLat, chosenLng)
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
                                border = BorderStroke(1.dp, palette.borderSubtle),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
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

                        if (isAdjustingPin) {
                            CoordinateInputFields(
                                latitude = customLat,
                                longitude = customLng,
                                enabled = !isMerging,
                                onValidityChange = { coordinatesValid = it },
                                onCoordinateChange = { newLat, newLng ->
                                    customLat = newLat
                                    customLng = newLng
                                    focusMapOn(newLat, newLng, Locations.MARKER_ZOOM_DELTA)
                                },
                            )
                        }

                        // One-tap Google Street View comparison buttons
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MergeStreetViewButton(
                                label = "Street View A",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    openGoogleStreetView(context, firstMarker.latitude, firstMarker.longitude)
                                },
                            )
                            MergeStreetViewButton(
                                label = "Street View B",
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    openGoogleStreetView(context, secondMarker.latitude, secondMarker.longitude)
                                },
                            )
                            if (isAdjustingPin) {
                                MergeStreetViewButton(
                                    label = "Custom",
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        openGoogleStreetView(context, customLat, customLng)
                                    },
                                )
                            }
                        }
                    }
                }

                // 4. Merged content
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surface,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        EditorialKicker(text = "4. MERGED CONTENT")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MergeQuickChip(
                                label = "Name A",
                                selected = name == firstMarker.name,
                                onClick = { name = firstMarker.name },
                            )
                            MergeQuickChip(
                                label = "Name B",
                                selected = name == secondMarker.name,
                                onClick = { name = secondMarker.name },
                            )
                        }

                        FormGroup(
                            label = "Name:",
                            value = name,
                            onValueChange = { name = it },
                            enabled = !isMerging,
                        )

                        MarkerTypeSelector(
                            selectedType = markerType,
                            onSelect = { markerType = it },
                            enabled = !isMerging,
                        )

                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MergeQuickChip(
                                label = "Desc A",
                                selected = description == firstMarker.description,
                                onClick = { description = firstMarker.description },
                            )
                            MergeQuickChip(
                                label = "Desc B",
                                selected = description == secondMarker.description,
                                onClick = { description = secondMarker.description },
                            )
                            MergeQuickChip(
                                label = "Combine Both",
                                selected = false,
                                onClick = {
                                    val a = firstMarker.description.trim()
                                    val b = secondMarker.description.trim()
                                    description = when {
                                        a.isEmpty() -> b
                                        b.isEmpty() || a == b -> a
                                        else -> "$a\n\n$b"
                                    }
                                },
                            )
                        }

                        FormGroup(
                            label = "Description:",
                            value = description,
                            onValueChange = { description = it },
                            multiline = true,
                            minHeight = 120.dp,
                            enabled = !isMerging,
                        )

                        Spacer(modifier = Modifier.height(6.dp))
                        LahmDivider()
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FormLabel(text = "Approved:")
                            Switch(
                                checked = isApproved,
                                onCheckedChange = { isApproved = it },
                                enabled = !isMerging,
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

                LahmButton(
                    text = if (isMerging) "Merging Markers..." else "Merge Markers",
                    color = palette.primary,
                    enabled = canSubmit,
                    elevated = true,
                    onClick = { showConfirm = true },
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    if (showConfirm) {
        ConfirmDialog(
            message = "Keep marker #${survivingMarker.id} with ${selectedPhotoGuids.size} ${if (selectedPhotoGuids.size == 1) "photo" else "photos"} and permanently delete marker #${deletedMarker.id}? Any reports and photo references will transfer to #${survivingMarker.id}.",
            onConfirm = { executeMerge() },
            onDismiss = { showConfirm = false },
        )
    }

    expandedPhoto?.let { preview ->
        Dialog(
            onDismissRequest = { expandedPhoto = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .semantics { testTagsAsResourceId = true },
            ) {
                AsyncImage(
                    model = preview.entry.url,
                    contentDescription = "Photo from ${preview.sourceLabel}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 56.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Photo from ${preview.sourceLabel}",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    IconButton(
                        onClick = { expandedPhoto = null },
                        modifier = Modifier.testTag(TestIds.PHOTO_FULLSCREEN_CLOSE),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close",
                            tint = Color.White,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SurvivingOptionCard(
    marker: MarkerDto,
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = lahmPalette
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) palette.primary else palette.surfaceSecondary,
        border = BorderStroke(1.2.dp, if (selected) palette.primary else palette.borderSubtle),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Keep $label • #${marker.id}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) palette.onPrimary else palette.primary,
                )
                Icon(
                    imageVector = if (selected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = if (selected) palette.onPrimary else palette.textSecondary,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = marker.name.ifBlank { "Untitled" },
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) palette.onPrimary else palette.textPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (marker.isApproved) "Approved" else "Pending",
                fontSize = 11.sp,
                color = if (selected) palette.onPrimary.copy(alpha = 0.85f) else palette.textSecondary,
            )
        }
    }
}

@Composable
private fun MergeQuickChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = lahmPalette
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) palette.primary else palette.surfaceSecondary,
        border = BorderStroke(1.dp, if (selected) palette.primary else palette.borderSubtle),
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) palette.onPrimary else palette.primary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun MergeZoomPill(
    label: String,
    onClick: () -> Unit,
) {
    val palette = lahmPalette
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = palette.surfaceSecondary,
        border = BorderStroke(1.dp, palette.borderSubtle),
    ) {
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = palette.primary,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun MergeStreetViewButton(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = lahmPalette
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = palette.primary,
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Filled.Streetview,
                contentDescription = null,
                tint = palette.onPrimary,
                modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                color = palette.onPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

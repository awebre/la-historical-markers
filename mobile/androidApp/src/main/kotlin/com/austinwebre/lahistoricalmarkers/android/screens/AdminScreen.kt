package com.austinwebre.lahistoricalmarkers.android.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EditLocationAlt
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.material.icons.filled.Streetview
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.austinwebre.lahistoricalmarkers.AppContainer
import com.austinwebre.lahistoricalmarkers.android.components.CenteredTargetMapPin
import com.austinwebre.lahistoricalmarkers.android.components.ConfirmDialog
import com.austinwebre.lahistoricalmarkers.android.components.CoordinateInputFields
import com.austinwebre.lahistoricalmarkers.android.components.EditorialKicker
import com.austinwebre.lahistoricalmarkers.android.components.FloatingActionBar
import com.austinwebre.lahistoricalmarkers.android.components.FormGroup
import com.austinwebre.lahistoricalmarkers.android.components.FormLabel
import com.austinwebre.lahistoricalmarkers.android.components.LahmAlert
import com.austinwebre.lahistoricalmarkers.android.components.LahmButton
import com.austinwebre.lahistoricalmarkers.android.components.LahmDivider
import com.austinwebre.lahistoricalmarkers.android.components.LocationNavigationButton
import com.austinwebre.lahistoricalmarkers.android.components.MapWithBorder
import com.austinwebre.lahistoricalmarkers.android.components.MarkerTypeSelector
import com.austinwebre.lahistoricalmarkers.android.components.PhotoCarousel
import com.austinwebre.lahistoricalmarkers.android.components.hasGoogleMapsApiKey
import com.austinwebre.lahistoricalmarkers.android.components.openGoogleStreetView
import com.austinwebre.lahistoricalmarkers.android.theme.lahmPalette
import com.austinwebre.lahistoricalmarkers.domain.Locations
import com.austinwebre.lahistoricalmarkers.domain.TestIds
import com.austinwebre.lahistoricalmarkers.model.EditMarkerOutcome
import com.austinwebre.lahistoricalmarkers.model.EditMarkerRequestDto
import com.austinwebre.lahistoricalmarkers.model.MarkerDto
import com.austinwebre.lahistoricalmarkers.model.RegionDto
import com.austinwebre.lahistoricalmarkers.model.UserLocationDto
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

private val AdminTopBarBronze = Color(0xFF432812)
private val AdminTopBarText = Color(0xFFFAF6F0)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminScreen(
    container: AppContainer,
    markerId: Int,
    otp: String? = null,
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
        runCatching { container.api.getMarkerById(markerId) }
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

    fun deleteMarker() {
        val current = markerDto ?: return
        scope.launch {
            error = ""
            deleting = true
            val result = runCatching {
                container.moderationApi.deleteMarker(current.id)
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
                    containerColor = AdminTopBarBronze,
                    titleContentColor = AdminTopBarText,
                    navigationIconContentColor = AdminTopBarText,
                ),
            )
        },
        containerColor = palette.background,
    ) { innerPadding ->
        val isImeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(palette.background),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding(),
            ) {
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
                            bottom = if (isImeVisible) 96.dp else 104.dp,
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

                        // Map preview with plaque pin, satellite toggle, centered-pin adjustment & navigation FAB
                        Box(modifier = Modifier.fillMaxWidth()) {
                            MapWithBorder(
                                region = mapRegion,
                                regionVersion = regionVersion,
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
                                    color = AdminTopBarBronze.copy(alpha = 0.88f),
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
                                        val resetTarget = orig!!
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

                        val photoUrls = current.displayPhotoUrls(container.config.photosUrl)
                        if (photoUrls.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(14.dp))
                            PhotoCarousel(photoUrls = photoUrls, height = 210.dp)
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

                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            }

            if (!isImeVisible) {
                FloatingActionBar(
                    scrimColor = palette.background,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding(),
                ) {
                    LahmButton(
                        text = if (submitting) "Submitting..." else "Submit",
                        color = palette.primary,
                        enabled = !submitting && !deleting && markerDto != null && coordinatesValid,
                        elevated = true,
                        onClick = { submitEdit() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(TestIds.ADMIN_SUBMIT_BUTTON),
                    )
                }
            }

            if (showDeleteConfirm && markerDto != null) {
                ConfirmDialog(
                    message = "Delete \"${markerDto?.name?.ifBlank { "this marker" }}\"? This action cannot be undone.",
                    onConfirm = { deleteMarker() },
                    onDismiss = { showDeleteConfirm = false },
                )
            }
        }
    }
}

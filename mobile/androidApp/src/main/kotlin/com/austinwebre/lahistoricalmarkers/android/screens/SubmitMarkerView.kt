package com.austinwebre.lahistoricalmarkers.android.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.austinwebre.lahistoricalmarkers.AppContainer
import com.austinwebre.lahistoricalmarkers.android.components.ConfirmDialog
import com.austinwebre.lahistoricalmarkers.android.components.DetachedFloatingCluster
import com.austinwebre.lahistoricalmarkers.android.components.DetachedFloatingOrb
import com.austinwebre.lahistoricalmarkers.android.components.EditorialKicker
import com.austinwebre.lahistoricalmarkers.android.components.FloatingActionBar
import com.austinwebre.lahistoricalmarkers.android.components.FormGroup
import com.austinwebre.lahistoricalmarkers.android.components.ImagePreviewPicker
import com.austinwebre.lahistoricalmarkers.android.components.LOCATION_PERMISSIONS
import com.austinwebre.lahistoricalmarkers.android.components.LahmAlert
import com.austinwebre.lahistoricalmarkers.android.components.LahmButton
import com.austinwebre.lahistoricalmarkers.android.components.LahmDivider
import com.austinwebre.lahistoricalmarkers.android.components.LocationEntrySwitch
import com.austinwebre.lahistoricalmarkers.android.components.MarkerTypeSelector
import com.austinwebre.lahistoricalmarkers.android.components.PhotoSelectionManager
import com.austinwebre.lahistoricalmarkers.android.components.fetchCurrentLocation
import com.austinwebre.lahistoricalmarkers.android.components.hasLocationPermission
import com.austinwebre.lahistoricalmarkers.android.theme.lahmPalette
import com.austinwebre.lahistoricalmarkers.domain.Locations
import com.austinwebre.lahistoricalmarkers.domain.TestIds
import com.austinwebre.lahistoricalmarkers.model.MarkerType
import com.austinwebre.lahistoricalmarkers.model.SavedMarker
import com.austinwebre.lahistoricalmarkers.model.SavedMarkerCategory
import com.austinwebre.lahistoricalmarkers.model.SubmitMarkerRequestDto
import com.austinwebre.lahistoricalmarkers.model.UserLocationDto
import com.austinwebre.lahistoricalmarkers.photos.PhotoUploadStatus
import kotlinx.coroutines.launch
import java.util.Locale

private const val CONFIRM_ZOOM_DELTA = 0.003

private enum class SubmitStep {
    START,
    CONFIRM_LOCATION,
    MANUAL_LOCATION,
    PHOTOS,
    DESCRIPTION,
    REVIEW;

    val isCompact: Boolean
        get() = this == START || this == CONFIRM_LOCATION || this == MANUAL_LOCATION

    val showsPin: Boolean
        get() = this != START

    fun kicker(): String = when (this) {
        START -> "SUBMIT A MARKER"
        CONFIRM_LOCATION, MANUAL_LOCATION -> "SET LOCATION"
        PHOTOS -> "ADD PHOTOS"
        DESCRIPTION -> "MARKER DETAILS"
        REVIEW -> "NEW SUBMISSION"
    }

    fun heading(isEditingFromReview: Boolean): String = when (this) {
        START -> "Start Submitting a Marker"
        CONFIRM_LOCATION -> "Check and Set the Location"
        MANUAL_LOCATION -> if (isEditingFromReview) {
            "Update the Marker's Location"
        } else {
            "Set Marker Location"
        }
        PHOTOS -> "Add Photos"
        DESCRIPTION -> "Name and Description"
        REVIEW -> "Review and Submit Your Submission"
    }
}

private fun formatCoordinate(value: Double): String {
    var formatted = String.format(Locale.US, "%.6f", value)
    if (formatted.contains('.')) {
        formatted = formatted.trimEnd('0').trimEnd('.')
    }
    return formatted
}

@Composable
fun SubmitMarkerView(
    container: AppContainer,
    initialUserLocation: UserLocationDto?,
    location: UserLocationDto?,
    onCancel: () -> Unit,
    onSuccess: (String) -> Unit,
    onLocationChange: (location: UserLocationDto?, shouldFocus: Boolean, zoomDelta: Double?) -> Unit,
    onStepPresentationChange: (isCompact: Boolean, isManual: Boolean, showPin: Boolean, focusZoomDelta: Double?) -> Unit,
    modifier: Modifier = Modifier,
    headerDragModifier: Modifier = Modifier,
    dockClearanceBottom: Dp = 92.dp,
) {
    val context = LocalContext.current
    val palette = lahmPalette
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    val photoManager = remember(container) {
        PhotoSelectionManager(context = context, api = container.api)
    }
    val uploadedPhotos by photoManager.photosFlow.collectAsState()
    DisposableEffect(photoManager) {
        onDispose { photoManager.close() }
    }

    var step by remember { mutableStateOf(SubmitStep.START) }
    var isEditingLocationFromReview by remember { mutableStateOf(false) }
    var locationBeforeReviewEdit by remember { mutableStateOf<UserLocationDto?>(null) }
    var useDeviceLocation by remember { mutableStateOf(true) }
    var latText by remember { mutableStateOf(location?.latitude?.let(::formatCoordinate).orEmpty()) }
    var lngText by remember { mutableStateOf(location?.longitude?.let(::formatCoordinate).orEmpty()) }
    var isSubmitting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(MarkerType.OFFICIAL) }
    var cancelConfirmVisible by remember { mutableStateOf(false) }
    var permissionGranted by remember { mutableStateOf(hasLocationPermission(context)) }

    fun syncCoordinateFields(coords: UserLocationDto) {
        if (latText.trim().toDoubleOrNull() != coords.latitude) {
            latText = formatCoordinate(coords.latitude)
        }
        if (lngText.trim().toDoubleOrNull() != coords.longitude) {
            lngText = formatCoordinate(coords.longitude)
        }
    }

    fun transitionToStep(
        next: SubmitStep,
        editingFromReview: Boolean = false,
        focusZoomDelta: Double? = null,
    ) {
        focusManager.clearFocus()
        isEditingLocationFromReview = editingFromReview
        step = next
        if (next == SubmitStep.MANUAL_LOCATION) {
            val effective = location ?: initialUserLocation ?: Locations.center
            if (location == null) {
                onLocationChange(effective, false, null)
            }
            syncCoordinateFields(effective)
        }
        onStepPresentationChange(
            next.isCompact,
            next == SubmitStep.MANUAL_LOCATION,
            next.showsPin,
            focusZoomDelta,
        )
    }

    val requestLocationNow: (Boolean) -> Unit = { focusAfterFetch ->
        if (hasLocationPermission(context)) {
            permissionGranted = true
            fetchCurrentLocation(context) { loc ->
                if (useDeviceLocation) {
                    syncCoordinateFields(loc)
                    val delta = if (step == SubmitStep.CONFIRM_LOCATION) {
                        CONFIRM_ZOOM_DELTA
                    } else {
                        Locations.MARKER_ZOOM_DELTA
                    }
                    onLocationChange(loc, focusAfterFetch, delta)
                }
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val granted = results.values.any { it }
        permissionGranted = granted || hasLocationPermission(context)
        if (permissionGranted) {
            requestLocationNow(step != SubmitStep.START)
        }
    }

    fun requestLocationWithPermission(focusAfterFetch: Boolean) {
        if (hasLocationPermission(context)) {
            requestLocationNow(focusAfterFetch)
        } else {
            permissionLauncher.launch(LOCATION_PERMISSIONS)
        }
    }

    // Seed initial presentation and device location on mount
    LaunchedEffect(Unit) {
        onStepPresentationChange(true, false, false, null)
        val initial = location ?: initialUserLocation
        if (initial != null) {
            onLocationChange(initial, false, null)
            syncCoordinateFields(initial)
        }
        if (useDeviceLocation) {
            requestLocationWithPermission(focusAfterFetch = false)
        }
    }

    // Keep Lat/Lng fields in sync whenever map tap/drag or GPS updates location
    LaunchedEffect(location) {
        location?.let(::syncCoordinateFields)
    }

    LaunchedEffect(useDeviceLocation) {
        if (useDeviceLocation) {
            requestLocationWithPermission(focusAfterFetch = step != SubmitStep.START)
        } else if (location == null) {
            val fallback = initialUserLocation ?: Locations.center
            onLocationChange(fallback, false, null)
            syncCoordinateFields(fallback)
        }
    }

    fun goBackWizardStep() {
        when (step) {
            SubmitStep.CONFIRM_LOCATION, SubmitStep.MANUAL_LOCATION -> {
                transitionToStep(
                    next = SubmitStep.START,
                    editingFromReview = false,
                    focusZoomDelta = Locations.USER_ZOOM_DELTA,
                )
            }
            SubmitStep.PHOTOS -> {
                if (useDeviceLocation) {
                    transitionToStep(
                        next = SubmitStep.CONFIRM_LOCATION,
                        editingFromReview = false,
                        focusZoomDelta = CONFIRM_ZOOM_DELTA,
                    )
                } else {
                    transitionToStep(
                        next = SubmitStep.MANUAL_LOCATION,
                        editingFromReview = false,
                        focusZoomDelta = Locations.MARKER_ZOOM_DELTA,
                    )
                }
            }
            SubmitStep.DESCRIPTION -> {
                transitionToStep(next = SubmitStep.PHOTOS, editingFromReview = false)
            }
            SubmitStep.START, SubmitStep.REVIEW -> Unit
        }
    }

    BackHandler(enabled = !isSubmitting) {
        if (step == SubmitStep.MANUAL_LOCATION && isEditingLocationFromReview) {
            locationBeforeReviewEdit?.let { prev ->
                onLocationChange(prev, false, null)
            }
            transitionToStep(
                next = SubmitStep.REVIEW,
                editingFromReview = false,
                focusZoomDelta = Locations.MARKER_ZOOM_DELTA,
            )
        } else if (step != SubmitStep.START && step != SubmitStep.REVIEW) {
            goBackWizardStep()
        } else {
            cancelConfirmVisible = true
        }
    }

    fun advanceWizardStep() {
        when (step) {
            SubmitStep.START -> {
                if (useDeviceLocation) {
                    if (location == null && initialUserLocation != null) {
                        onLocationChange(initialUserLocation, false, null)
                    }
                    transitionToStep(
                        next = SubmitStep.CONFIRM_LOCATION,
                        editingFromReview = false,
                        focusZoomDelta = CONFIRM_ZOOM_DELTA,
                    )
                    requestLocationWithPermission(focusAfterFetch = true)
                } else {
                    val initial = location ?: initialUserLocation ?: Locations.center
                    onLocationChange(initial, false, null)
                    syncCoordinateFields(initial)
                    transitionToStep(
                        next = SubmitStep.MANUAL_LOCATION,
                        editingFromReview = false,
                        focusZoomDelta = Locations.MARKER_ZOOM_DELTA,
                    )
                }
            }
            SubmitStep.CONFIRM_LOCATION, SubmitStep.MANUAL_LOCATION -> {
                transitionToStep(
                    next = SubmitStep.PHOTOS,
                    editingFromReview = false,
                    focusZoomDelta = Locations.MARKER_ZOOM_DELTA,
                )
            }
            SubmitStep.PHOTOS -> {
                transitionToStep(next = SubmitStep.DESCRIPTION, editingFromReview = false)
            }
            SubmitStep.DESCRIPTION -> {
                transitionToStep(next = SubmitStep.REVIEW, editingFromReview = false)
            }
            SubmitStep.REVIEW -> Unit
        }
    }

    fun skipToReview() {
        if (location == null) {
            val fallback = initialUserLocation ?: if (!useDeviceLocation) Locations.center else null
            if (fallback != null) {
                onLocationChange(fallback, false, null)
                syncCoordinateFields(fallback)
            }
        }
        transitionToStep(
            next = SubmitStep.REVIEW,
            editingFromReview = false,
            focusZoomDelta = Locations.MARKER_ZOOM_DELTA,
        )
        if (useDeviceLocation && location == null) {
            requestLocationWithPermission(focusAfterFetch = true)
        }
    }

    fun submitMarker() {
        val loc = location ?: return
        if (name.isBlank() || description.isBlank() || isSubmitting) return

        focusManager.clearFocus()
        isSubmitting = true
        error = ""
        scope.launch {
            runCatching {
                container.api.submitMarker(
                    SubmitMarkerRequestDto(
                        name = name.trim(),
                        description = description.trim(),
                        latitude = loc.latitude,
                        longitude = loc.longitude,
                        type = type,
                        imageGuids = photoManager.uploadedGuids,
                        deepLinkBaseUrl = container.config.deepLinkBaseUrl,
                    ),
                )
            }.onSuccess { pending ->
                isSubmitting = false
                val created = pending.toMarkerDto()
                container.savedMarkersRepository.addMarker(
                    SavedMarker(
                        id = created.id,
                        name = created.name,
                        type = created.type,
                        latitude = created.latitude,
                        longitude = created.longitude,
                        categories = listOf(
                            SavedMarkerCategory.AUTHORED,
                            SavedMarkerCategory.VISITED,
                        ),
                    ),
                )
                onSuccess(name.trim())
            }.onFailure { ex ->
                isSubmitting = false
                error = if (ex is com.austinwebre.lahistoricalmarkers.network.ApiException) {
                    "Your submission was not accepted. Please check that the Name and Description are both entered and that the location of the marker looks correct on the map above."
                } else {
                    "Looks like your submission couldn't be completed. Please try again."
                }
            }
        }
    }

    val hasPendingPhotoUpload = uploadedPhotos.any { it.status == PhotoUploadStatus.UPLOADING }
    val hasNameAndDescription = name.isNotBlank() && description.isNotBlank()
    val canSubmit = location != null &&
        hasNameAndDescription &&
        !isSubmitting &&
        !hasPendingPhotoUpload

    val density = LocalDensity.current
    val isImeVisible = WindowInsets.ime.getBottom(density) > 0
    val floatingBottomPadding = if (isImeVisible) 12.dp else dockClearanceBottom

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Editorial Sheet Header (draggable)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(headerDragModifier)
                    .padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 10.dp),
            ) {
                EditorialKicker(text = step.kicker())
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = step.heading(isEditingLocationFromReview),
                    fontFamily = FontFamily.Serif,
                    color = palette.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    lineHeight = 25.sp,
                )
            }

            LahmDivider()

            // Scrollable Step Content
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = 18.dp,
                        end = 18.dp,
                        top = 12.dp,
                        bottom = floatingBottomPadding + 88.dp,
                    ),
            ) {
                when (step) {
                    SubmitStep.START -> {
                        Text(
                            text = "How would you like to enter the location of the marker?",
                            fontFamily = FontFamily.Serif,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                        LocationEntrySwitch(
                            useDeviceLocation = useDeviceLocation,
                            onToggle = { useDeviceLocation = it },
                        )
                        Text(
                            text = if (useDeviceLocation) {
                                "Let's start by getting as close to the marker as possible. Once you're next to the marker, click Next."
                            } else {
                                "Your location will be used as a starting point. Click Next to continue setting the location."
                            },
                            fontSize = 14.5.sp,
                            lineHeight = 20.sp,
                            color = palette.textSecondary,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }

                    SubmitStep.CONFIRM_LOCATION -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            if (location != null) {
                                Text(
                                    text = "Does this location look correct?",
                                    fontFamily = FontFamily.Serif,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.textPrimary,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Text(
                                    text = "If so, hit Next to set the location. If not, hit Update Marker Location, then Next.",
                                    fontSize = 14.5.sp,
                                    lineHeight = 20.sp,
                                    color = palette.textSecondary,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp, bottom = 12.dp),
                                )
                            } else {
                                Text(
                                    text = "Click the button below to load your location.",
                                    fontSize = 15.5.sp,
                                    color = palette.textPrimary,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(bottom = 12.dp),
                                )
                            }

                            LahmButton(
                                text = "Update Marker Location",
                                color = palette.tonalButtonBg,
                                contentColor = palette.tonalButtonText,
                                onClick = { requestLocationWithPermission(focusAfterFetch = true) },
                            )
                        }
                    }

                    SubmitStep.MANUAL_LOCATION -> {
                        Text(
                            text = "Tap the map or drag the pin, or enter coordinates below.",
                            fontSize = 14.5.sp,
                            lineHeight = 20.sp,
                            color = palette.textSecondary,
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            FormGroup(
                                label = "Latitude:",
                                value = latText,
                                onValueChange = { input ->
                                    latText = input
                                    val parsed = input.trim().toDoubleOrNull()
                                    if (parsed != null && parsed in -90.0..90.0) {
                                        val updated = UserLocationDto(
                                            latitude = parsed,
                                            longitude = (location ?: Locations.center).longitude,
                                        )
                                        onLocationChange(updated, true, Locations.MARKER_ZOOM_DELTA)
                                    }
                                },
                                inputTestTag = TestIds.MANUAL_LAT_INPUT,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                            )

                            FormGroup(
                                label = "Longitude:",
                                value = lngText,
                                onValueChange = { input ->
                                    lngText = input
                                    val parsed = input.trim().toDoubleOrNull()
                                    if (parsed != null && parsed in -180.0..180.0) {
                                        val updated = UserLocationDto(
                                            latitude = (location ?: Locations.center).latitude,
                                            longitude = parsed,
                                        )
                                        onLocationChange(updated, true, Locations.MARKER_ZOOM_DELTA)
                                    }
                                },
                                inputTestTag = TestIds.MANUAL_LNG_INPUT,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    SubmitStep.PHOTOS -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "Click \"Add Images\" to select an image or take a photo of the marker.",
                                fontSize = 14.5.sp,
                                lineHeight = 20.sp,
                                color = palette.textSecondary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                            ImagePreviewPicker(manager = photoManager)
                            Text(
                                text = "If you don't have an image or can't safely take a photo of the marker, that's okay! Just hit Next.",
                                fontSize = 14.5.sp,
                                lineHeight = 20.sp,
                                color = palette.textSecondary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(top = 10.dp),
                            )
                            SkipHintText()
                        }
                    }

                    SubmitStep.DESCRIPTION -> {
                        Text(
                            text = "Enter the name and description as they appear on the marker.",
                            fontFamily = FontFamily.Serif,
                            fontSize = 16.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary,
                        )
                        Text(
                            text = "When you're done, hit Review to finish up your submission.",
                            fontSize = 14.sp,
                            color = palette.textSecondary,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        MarkerFormFields(
                            type = type,
                            onTypeChange = { type = it },
                            name = name,
                            onNameChange = { name = it },
                            description = description,
                            onDescriptionChange = { description = it },
                        )
                        SkipHintText()
                    }

                    SubmitStep.REVIEW -> {
                        if (error.isEmpty()) {
                            Text(
                                text = if (!permissionGranted && useDeviceLocation) {
                                    "You must allow location services in order to submit a new Marker. We use your location to report an approximate location of the marker."
                                } else {
                                    "Check that the above location and the information you entered is correct, then hit Submit."
                                },
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = palette.textSecondary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                            )
                        } else {
                            LahmAlert(alertText = error, onDismiss = { error = "" })
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "How would you like to set the marker's location?",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = palette.textPrimary,
                            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                        )

                        LocationEntrySwitch(
                            useDeviceLocation = useDeviceLocation,
                            onToggle = { useDeviceLocation = it },
                        )

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            if (useDeviceLocation) {
                                LahmButton(
                                    text = "Update Marker Location",
                                    color = palette.tonalButtonBg,
                                    contentColor = palette.tonalButtonText,
                                    enabled = !isSubmitting,
                                    onClick = { requestLocationWithPermission(focusAfterFetch = true) },
                                )
                            } else {
                                LahmButton(
                                    text = "Change Marker Location",
                                    color = palette.tonalButtonBg,
                                    contentColor = palette.tonalButtonText,
                                    enabled = !isSubmitting,
                                    onClick = {
                                        locationBeforeReviewEdit = location
                                        transitionToStep(
                                            next = SubmitStep.MANUAL_LOCATION,
                                            editingFromReview = true,
                                            focusZoomDelta = Locations.MARKER_ZOOM_DELTA,
                                        )
                                    },
                                )
                            }

                            ImagePreviewPicker(
                                manager = photoManager,
                                disabled = isSubmitting,
                            )
                        }

                        if (location != null) {
                            MarkerFormFields(
                                type = type,
                                onTypeChange = { type = it },
                                name = name,
                                onNameChange = { name = it },
                                description = description,
                                onDescriptionChange = { description = it },
                                enabled = !isSubmitting,
                            )
                        } else {
                            Text(
                                text = "Please update the marker location in order to enter the name and description.",
                                fontSize = 14.sp,
                                color = palette.textSecondary,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )
                        }

                        if (isSubmitting) {
                            Text(
                                text = "Saving your submission...",
                                color = palette.primary,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 10.dp),
                            )
                        }
                    }
                }
            }
        }

        // Detached Floating Action Bar sitting cleanly above dock or IME
        FloatingActionBar(
            scrimColor = palette.surface,
            bottomPadding = floatingBottomPadding,
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            when {
                step == SubmitStep.REVIEW -> {
                    DetachedFloatingOrb(
                        icon = Icons.Rounded.Close,
                        contentDescription = "Cancel",
                        tint = palette.alert,
                        enabled = !isSubmitting,
                        onClick = { cancelConfirmVisible = true },
                        modifier = Modifier.testTag(TestIds.SUBMIT_CANCEL_BUTTON),
                    )
                    LahmButton(
                        text = if (isSubmitting) "Submitting..." else "Submit",
                        color = palette.primary,
                        enabled = canSubmit,
                        elevated = true,
                        onClick = { submitMarker() },
                        modifier = Modifier.testTag(TestIds.SUBMIT_MARKER_BUTTON),
                    )
                }

                step == SubmitStep.MANUAL_LOCATION && isEditingLocationFromReview -> {
                    DetachedFloatingOrb(
                        icon = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = palette.alert,
                        onClick = {
                            locationBeforeReviewEdit?.let { prev ->
                                onLocationChange(prev, false, null)
                            }
                            transitionToStep(
                                next = SubmitStep.REVIEW,
                                editingFromReview = false,
                                focusZoomDelta = Locations.MARKER_ZOOM_DELTA,
                            )
                        },
                    )
                    LahmButton(
                        text = "Save",
                        color = palette.primary,
                        enabled = !hasPendingPhotoUpload,
                        elevated = true,
                        onClick = {
                            transitionToStep(
                                next = SubmitStep.REVIEW,
                                editingFromReview = false,
                                focusZoomDelta = Locations.MARKER_ZOOM_DELTA,
                            )
                        },
                    )
                }

                else -> {
                    DetachedFloatingCluster {
                        Box(
                            modifier = Modifier
                                .size(width = 46.dp, height = 48.dp)
                                .clickable { cancelConfirmVisible = true }
                                .testTag(TestIds.TUTORIAL_CANCEL_BUTTON),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Cancel",
                                tint = palette.alert,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(22.dp)
                                .background(palette.divider),
                        )
                        if (step != SubmitStep.START) {
                            Box(
                                modifier = Modifier
                                    .size(width = 44.dp, height = 48.dp)
                                    .clickable { goBackWizardStep() }
                                    .testTag("tutorial_back_button"),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Back",
                                    tint = palette.primary,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(22.dp)
                                    .background(palette.divider),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clickable { skipToReview() }
                                .padding(horizontal = 16.dp)
                                .testTag(TestIds.TUTORIAL_SKIP_BUTTON),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Skip",
                                color = palette.primary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }

                    val isDescriptionStep = step == SubmitStep.DESCRIPTION
                    LahmButton(
                        text = if (isDescriptionStep) "Review" else "Next",
                        color = palette.primary,
                        enabled = !isDescriptionStep || hasNameAndDescription,
                        elevated = true,
                        onClick = { advanceWizardStep() },
                        modifier = Modifier.testTag(TestIds.TUTORIAL_NEXT_BUTTON),
                    )
                }
            }
        }
    }

    if (cancelConfirmVisible) {
        ConfirmDialog(
            message = "Are you sure you want to cancel this submission?",
            onConfirm = onCancel,
            onDismiss = { cancelConfirmVisible = false },
        )
    }
}

@Composable
private fun SkipHintText() {
    val palette = lahmPalette
    Text(
        text = "Click Skip to jump to the end and complete the submission manually.",
        fontSize = 12.5.sp,
        color = palette.textSecondary,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
    )
}

@Composable
private fun MarkerFormFields(
    type: MarkerType,
    onTypeChange: (MarkerType) -> Unit,
    name: String,
    onNameChange: (String) -> Unit,
    description: String,
    onDescriptionChange: (String) -> Unit,
    enabled: Boolean = true,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        MarkerTypeSelector(
            selectedType = type,
            onSelect = onTypeChange,
            enabled = enabled,
        )
        FormGroup(
            label = "Name:",
            value = name,
            onValueChange = onNameChange,
            inputTestTag = TestIds.MARKER_NAME_INPUT,
            placeholder = "Skirmish of Boutte Station",
            enabled = enabled,
        )
        FormGroup(
            label = "Description:",
            value = description,
            onValueChange = onDescriptionChange,
            inputTestTag = TestIds.MARKER_DESCRIPTION_INPUT,
            placeholder = "Union train with sixty men...",
            multiline = true,
            minHeight = 96.dp,
            enabled = enabled,
        )
    }
}

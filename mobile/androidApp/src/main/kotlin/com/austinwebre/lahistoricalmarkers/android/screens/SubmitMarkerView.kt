package com.austinwebre.lahistoricalmarkers.android.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.austinwebre.lahistoricalmarkers.AppContainer
import com.austinwebre.lahistoricalmarkers.android.auth.AndroidPasskeyProvider
import com.austinwebre.lahistoricalmarkers.android.auth.PasskeyCancelledException
import com.austinwebre.lahistoricalmarkers.android.auth.currentAndroidDeviceLabel
import com.austinwebre.lahistoricalmarkers.android.components.ConfirmDialog
import com.austinwebre.lahistoricalmarkers.android.components.CoordinateInputFields
import com.austinwebre.lahistoricalmarkers.android.components.DetachedFloatingCluster
import com.austinwebre.lahistoricalmarkers.android.components.DetachedFloatingOrb
import com.austinwebre.lahistoricalmarkers.android.components.DraftPhotoStorage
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
import com.austinwebre.lahistoricalmarkers.android.ml.OnDeviceIntelligence
import com.austinwebre.lahistoricalmarkers.android.notifications.PushNotificationManager
import com.austinwebre.lahistoricalmarkers.android.theme.lahmPalette
import com.austinwebre.lahistoricalmarkers.domain.Locations
import com.austinwebre.lahistoricalmarkers.domain.TestIds
import com.austinwebre.lahistoricalmarkers.model.DraftMarker
import com.austinwebre.lahistoricalmarkers.model.MarkerType
import com.austinwebre.lahistoricalmarkers.model.SavedMarker
import com.austinwebre.lahistoricalmarkers.model.SavedMarkerCategory
import com.austinwebre.lahistoricalmarkers.model.SubmitMarkerRequestDto
import com.austinwebre.lahistoricalmarkers.model.UserLocationDto
import com.austinwebre.lahistoricalmarkers.photos.PhotoUploadStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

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
    initialDraft: DraftMarker? = null,
    isScreenActive: Boolean = true,
    onDraftSaved: (DraftMarker) -> Unit = {},
    onResumeExistingDraft: (DraftMarker) -> Unit = {},
    onOpenDraftsList: () -> Unit = {},
    headerDragModifier: Modifier = Modifier,
    dockClearanceBottom: Dp = 92.dp,
) {
    val context = LocalContext.current
    val palette = lahmPalette
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val allDrafts by container.draftMarkersRepository.drafts.collectAsState()

    val photoManager = remember(container) {
        PhotoSelectionManager(context = context, api = container.api)
    }
    val uploadedPhotos by photoManager.photosFlow.collectAsState()
    DisposableEffect(photoManager) {
        onDispose { photoManager.close() }
    }

    var draftId by remember { mutableStateOf(initialDraft?.id) }
    var draftCreatedAtEpochMs by remember { mutableStateOf(initialDraft?.createdAtEpochMs ?: 0L) }
    var draftPhotosRestored by remember { mutableStateOf(initialDraft == null) }
    var locationRequestSeq by remember { mutableStateOf(0) }
    var step by remember { mutableStateOf(if (initialDraft != null) SubmitStep.REVIEW else SubmitStep.START) }
    var isEditingLocationFromReview by remember { mutableStateOf(false) }
    var locationBeforeReviewEdit by remember { mutableStateOf<UserLocationDto?>(null) }
    var useDeviceLocation by remember { mutableStateOf(initialDraft == null) }
    var coordinatesValid by remember { mutableStateOf(true) }
    var isSubmitting by remember { mutableStateOf(false) }
    var isSavingDraft by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var name by remember { mutableStateOf(initialDraft?.name.orEmpty()) }
    var description by remember { mutableStateOf(initialDraft?.description.orEmpty()) }
    var type by remember { mutableStateOf(initialDraft?.type ?: MarkerType.OFFICIAL) }
    var cancelConfirmVisible by remember { mutableStateOf(false) }
    var permissionGranted by remember { mutableStateOf(hasLocationPermission(context)) }

    // On-device photo auto-fill state (runs on full-res local photo)
    var scannedPhotoId by remember {
        mutableStateOf(
            if (initialDraft != null && (initialDraft.name.isNotBlank() || initialDraft.description.isNotBlank())) {
                initialDraft.photos.firstOrNull()?.id
            } else {
                null
            },
        )
    }
    var isReadingPhoto by remember { mutableStateOf(false) }
    var photoAutoFillSkipped by remember { mutableStateOf(false) }
    var filledFromPhoto by remember { mutableStateOf(false) }
    var photoSuggestion by remember { mutableStateOf<Pair<String, String>?>(null) }
    var preFillSnapshot by remember { mutableStateOf("" to "") }
    var lastAutoFilledValues by remember { mutableStateOf<Pair<String, String>?>(null) }

    val firstPhoto = uploadedPhotos.firstOrNull()
    LaunchedEffect(firstPhoto?.id, draftPhotosRestored) {
        if (!draftPhotosRestored) return@LaunchedEffect
        val target = firstPhoto
        if (target?.id != scannedPhotoId) {
            isReadingPhoto = false
            photoSuggestion = null
            photoAutoFillSkipped = false
            if (filledFromPhoto) {
                lastAutoFilledValues?.let { (filledName, filledDesc) ->
                    if (name == filledName) name = preFillSnapshot.first
                    if (description == filledDesc) description = preFillSnapshot.second
                }
            }
            filledFromPhoto = false
            lastAutoFilledValues = null
            scannedPhotoId = null
        } else if (target != null) {
            // Already scanned (or restored from a resumed draft that already has text)
            return@LaunchedEffect
        }
        if (target == null) return@LaunchedEffect
        val uri = photoManager.uriFor(target) ?: return@LaunchedEffect
        scannedPhotoId = target.id
        isReadingPhoto = true
        try {
            val ocr = OnDeviceIntelligence.extractPlaqueText(context, uri)
            if (ocr.rawText.isBlank()) {
                photoSuggestion = null
                return@LaunchedEffect
            }
            val cleaned = withTimeoutOrNull(5_000L) {
                OnDeviceIntelligence.cleanPlaqueOcrText(ocr.rawText)
            }
            val suggestedTitle = cleaned?.first?.takeIf { it.isNotBlank() } ?: ocr.suggestedTitle
            val suggestedDesc = cleaned?.second?.takeIf { it.isNotBlank() }
                ?: ocr.suggestedDescription.ifBlank { ocr.rawText }
            photoSuggestion = suggestedTitle to suggestedDesc

            if (!photoAutoFillSkipped && name.isBlank() && description.isBlank()) {
                preFillSnapshot = name to description
                name = suggestedTitle
                description = suggestedDesc
                lastAutoFilledValues = suggestedTitle to suggestedDesc
                filledFromPhoto = true
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            // Non-fatal: user can type normally
        } finally {
            if (scannedPhotoId == target.id) {
                isReadingPhoto = false
            }
        }
    }

    fun undoPhotoAutoFill() {
        val filled = lastAutoFilledValues
        if (filled != null) {
            if (name == filled.first) name = preFillSnapshot.first
            if (description == filled.second) description = preFillSnapshot.second
        } else {
            name = preFillSnapshot.first
            description = preFillSnapshot.second
        }
        lastAutoFilledValues = null
        filledFromPhoto = false
    }

    fun applyPhotoSuggestion() {
        photoSuggestion?.let { (t, d) ->
            preFillSnapshot = name to description
            val appliedName = t.ifBlank { name }
            val appliedDesc = d.ifBlank { description }
            name = appliedName
            description = appliedDesc
            lastAutoFilledValues = appliedName to appliedDesc
            filledFromPhoto = true
        }
    }

    fun transitionToStep(
        next: SubmitStep,
        editingFromReview: Boolean = false,
        focusZoomDelta: Double? = null,
        showPinOverride: Boolean? = null,
    ) {
        focusManager.clearFocus()
        coordinatesValid = true
        isEditingLocationFromReview = editingFromReview
        step = next
        if (next == SubmitStep.MANUAL_LOCATION) {
            locationRequestSeq++
            val effective = location ?: initialUserLocation ?: Locations.center
            if (location == null) {
                onLocationChange(effective, false, null)
            }
        }
        val showsPin = showPinOverride ?: if (next == SubmitStep.REVIEW) {
            location != null
        } else {
            next.showsPin
        }
        onStepPresentationChange(
            next.isCompact,
            next == SubmitStep.MANUAL_LOCATION,
            showsPin,
            focusZoomDelta,
        )
    }

    var pendingExplicitLocationRequest by remember { mutableStateOf(false) }

    val requestLocationNow: (Boolean, Boolean) -> Unit = { focusAfterFetch, explicit ->
        if (hasLocationPermission(context)) {
            permissionGranted = true
            val seq = ++locationRequestSeq
            fetchCurrentLocation(context, forceFresh = explicit) { loc ->
                if (seq == locationRequestSeq) {
                    val allowed = explicit || (useDeviceLocation && draftId == null && step != SubmitStep.REVIEW)
                    if (allowed) {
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
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val granted = results.values.any { it }
        permissionGranted = granted || hasLocationPermission(context)
        val wasExplicit = pendingExplicitLocationRequest
        pendingExplicitLocationRequest = false
        if (permissionGranted) {
            requestLocationNow(step != SubmitStep.START || wasExplicit, wasExplicit)
        }
    }

    fun requestLocationWithPermission(focusAfterFetch: Boolean, explicit: Boolean = false) {
        if (hasLocationPermission(context)) {
            requestLocationNow(focusAfterFetch, explicit)
        } else {
            pendingExplicitLocationRequest = explicit
            permissionLauncher.launch(LOCATION_PERMISSIONS)
        }
    }

    DisposableEffect(Unit) {
        onDispose { locationRequestSeq++ }
    }

    // Seed initial presentation, resumed draft photos, and device location on mount
    LaunchedEffect(Unit) {
        val draft = initialDraft
        if (draft != null) {
            locationRequestSeq++
            photoManager.restoreFromDraft(draft)
            draftPhotosRestored = true
            val draftLoc = if (draft.latitude != null && draft.longitude != null) {
                UserLocationDto(draft.latitude!!, draft.longitude!!)
            } else {
                null
            }
            if (draftLoc != null && location == null) {
                onLocationChange(draftLoc, false, null)
            }
            onStepPresentationChange(
                false,
                false,
                draft.hasLocation,
                if (draft.hasLocation) Locations.MARKER_ZOOM_DELTA else null,
            )
        } else {
            onStepPresentationChange(true, false, false, null)
            val initial = location ?: initialUserLocation
            if (initial != null) {
                onLocationChange(initial, false, null)
            }
            if (useDeviceLocation) {
                requestLocationWithPermission(focusAfterFetch = false)
            }
        }
    }

    LaunchedEffect(useDeviceLocation) {
        if (draftId != null || step == SubmitStep.REVIEW) return@LaunchedEffect
        if (useDeviceLocation) {
            requestLocationWithPermission(focusAfterFetch = step != SubmitStep.START)
        } else if (location == null) {
            val fallback = initialUserLocation ?: Locations.center
            onLocationChange(fallback, false, null)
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

    BackHandler(enabled = isScreenActive && !isSubmitting) {
        if (step == SubmitStep.MANUAL_LOCATION && isEditingLocationFromReview) {
            val prev = locationBeforeReviewEdit
            onLocationChange(prev, false, null)
            transitionToStep(
                next = SubmitStep.REVIEW,
                editingFromReview = false,
                focusZoomDelta = if (prev != null) Locations.MARKER_ZOOM_DELTA else null,
                showPinOverride = prev != null,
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
        if (step == SubmitStep.MANUAL_LOCATION && !coordinatesValid) return
        if (location == null) {
            val fallback = initialUserLocation ?: if (!useDeviceLocation) Locations.center else null
            if (fallback != null) {
                onLocationChange(fallback, false, null)
            }
        }
        transitionToStep(
            next = SubmitStep.REVIEW,
            editingFromReview = false,
            focusZoomDelta = Locations.MARKER_ZOOM_DELTA,
        )
        if (useDeviceLocation && location == null) {
            requestLocationWithPermission(focusAfterFetch = true, explicit = true)
        }
    }

    val authState by container.authSession.state.collectAsState()
    val submissionPushEnabled by container.pushPreferencesRepository.submissionUpdatesEnabled.collectAsState()
    val isFirebaseConfigured = remember(context) { PushNotificationManager.isFirebaseConfigured(context) }
    var isUpdatingPush by remember { mutableStateOf(false) }
    val passkeyProvider = remember { AndroidPasskeyProvider() }
    var isCreatingAccount by remember { mutableStateOf(false) }

    val submissionPushPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            isUpdatingPush = true
            scope.launch {
                PushNotificationManager.setSubmissionUpdatesEnabled(context, container, true)
                isUpdatingPush = false
            }
        }
    }

    fun createAnonymousAccountInline() {
        if (isCreatingAccount || isSubmitting) return
        isCreatingAccount = true
        error = ""
        scope.launch {
            try {
                val options = container.authApi.requestAnonymousPasskeyRegisterOptions()
                val credentialJson = passkeyProvider.register(
                    activityContext = context,
                    optionsJson = options.optionsJson,
                )
                container.authSession.completeAnonymousPasskeyRegistration(
                    challengeId = options.challengeId,
                    credentialJson = credentialJson,
                    deviceLabel = currentAndroidDeviceLabel(),
                )
            } catch (_: PasskeyCancelledException) {
                // Cancelled cleanly.
            } catch (t: Throwable) {
                error = t.message?.takeIf { it.isNotBlank() }
                    ?: "Passkeys require a device screen lock and passkey provider. You can still submit without an account."
            } finally {
                isCreatingAccount = false
            }
        }
    }

    fun saveCurrentDraft() {
        if (isSavingDraft || isSubmitting) return
        focusManager.clearFocus()
        isSavingDraft = true
        error = ""
        scope.launch {
            try {
                val nowMs = System.currentTimeMillis()
                val id = draftId ?: UUID.randomUUID().toString()
                val createdAt = if (draftCreatedAtEpochMs > 0L) draftCreatedAtEpochMs else nowMs
                val snapshot = withContext(Dispatchers.IO) {
                    photoManager.snapshotDraftPhotos()
                }
                if (snapshot.failedCount > 0) {
                    error = "Could not save ${snapshot.failedCount} ${if (snapshot.failedCount == 1) "photo" else "photos"} locally. Please try again."
                    return@launch
                }
                val existing = container.draftMarkersRepository.findById(id)
                val draft = DraftMarker(
                    id = id,
                    name = name.trim(),
                    description = description.trim(),
                    type = type,
                    latitude = location?.latitude,
                    longitude = location?.longitude,
                    photos = snapshot.photos,
                    createdAtEpochMs = createdAt,
                    updatedAtEpochMs = nowMs,
                )
                container.draftMarkersRepository.saveDraft(draft)
                if (existing != null) {
                    val keptFiles = draft.photos.map { it.localFileName }.toSet()
                    val staleFiles = existing.photos
                        .map { it.localFileName }
                        .filterNot { it in keptFiles }
                    withContext(Dispatchers.IO) {
                        DraftPhotoStorage.deleteFiles(context, staleFiles)
                    }
                }
                photoManager.preserveSessionOnClose = true
                photoManager.flushDeferredRemoteDeletes()
                draftId = id
                draftCreatedAtEpochMs = createdAt
                onDraftSaved(draft)
            } finally {
                isSavingDraft = false
            }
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
                val accessToken = if (authState.isSignedIn) {
                    runCatching { container.authSession.getValidAccessToken(forceRefresh = false) }.getOrNull()
                } else {
                    null
                }
                container.api.submitMarker(
                    request = SubmitMarkerRequestDto(
                        name = name.trim(),
                        description = description.trim(),
                        latitude = loc.latitude,
                        longitude = loc.longitude,
                        type = type,
                        imageGuids = photoManager.uploadedGuids,
                        deepLinkBaseUrl = container.config.deepLinkBaseUrl,
                    ),
                    accessToken = accessToken,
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
                val existingDraftId = draftId
                photoManager.preserveSessionOnClose = true
                photoManager.flushDeferredRemoteDeletes()
                if (existingDraftId != null) {
                    val removedDraft = container.draftMarkersRepository.removeDraft(existingDraftId)
                    if (removedDraft != null) {
                        scope.launch(Dispatchers.IO) {
                            DraftPhotoStorage.deleteFiles(
                                context,
                                removedDraft.photos.map { it.localFileName },
                            )
                        }
                    }
                }
                if (container.authSession.currentSnapshot.isSignedIn) {
                    scope.launch {
                        runCatching { container.authSession.getAuthoredMarkers() }
                            .onSuccess { container.savedMarkersRepository.syncAuthoredMarkers(it) }
                    }
                }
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
    val hasFailedPhotoUpload = uploadedPhotos.any { it.status == PhotoUploadStatus.ERROR }
    val hasDraftableProgress = draftId != null ||
        step != SubmitStep.START ||
        name.isNotBlank() ||
        description.isNotBlank() ||
        uploadedPhotos.isNotEmpty()
    val hasNameAndDescription = name.isNotBlank() && description.isNotBlank()
    val canSubmit = location != null &&
        hasNameAndDescription &&
        !isSubmitting &&
        !hasPendingPhotoUpload &&
        !hasFailedPhotoUpload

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
                        bottom = floatingBottomPadding + if (step == SubmitStep.MANUAL_LOCATION) 128.dp else 88.dp,
                    ),
            ) {
                when (step) {
                    SubmitStep.START -> {
                        if (draftId == null && allDrafts.isNotEmpty()) {
                            val latestDraft = allDrafts.first()
                            val count = allDrafts.size
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 12.dp),
                                shape = RoundedCornerShape(12.dp),
                                color = palette.surfaceSecondary,
                                border = BorderStroke(1.dp, inkColorForCategoryType(DRAFTS_CATEGORY_TYPE).copy(alpha = 0.45f)),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.EditNote,
                                        contentDescription = null,
                                        tint = inkColorForCategoryType(DRAFTS_CATEGORY_TYPE),
                                        modifier = Modifier.size(22.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (count == 1) "You have 1 saved draft" else "You have $count saved drafts",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = palette.textPrimary,
                                        )
                                        Text(
                                            text = latestDraft.displayTitle,
                                            fontSize = 12.sp,
                                            color = palette.textSecondary,
                                            maxLines = 1,
                                        )
                                    }
                                    Surface(
                                        onClick = {
                                            locationRequestSeq++
                                            if (count == 1) {
                                                onResumeExistingDraft(latestDraft)
                                            } else {
                                                onOpenDraftsList()
                                            }
                                        },
                                        shape = CircleShape,
                                        color = palette.primary,
                                        modifier = Modifier.testTag(TestIds.SUBMIT_RESUME_DRAFT_BANNER),
                                    ) {
                                        Text(
                                            text = if (count == 1) "Resume" else "View Drafts",
                                            color = palette.onPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                            }
                        }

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
                            text = "Move the map above to position the pin, or enter coordinates below.",
                            fontSize = 14.5.sp,
                            lineHeight = 20.sp,
                            color = palette.textSecondary,
                        )

                        val activeLocation = location ?: initialUserLocation ?: Locations.center
                        CoordinateInputFields(
                            latitude = activeLocation.latitude,
                            longitude = activeLocation.longitude,
                            onValidityChange = { coordinatesValid = it },
                            onCoordinateChange = { newLat, newLng ->
                                onLocationChange(
                                    UserLocationDto(newLat, newLng),
                                    true,
                                    Locations.MARKER_ZOOM_DELTA,
                                )
                            },
                        )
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
                        PhotoAutoFillBanner(
                            isReading = isReadingPhoto && !photoAutoFillSkipped,
                            filledFromPhoto = filledFromPhoto,
                            hasSuggestion = photoSuggestion != null,
                            onSkip = { photoAutoFillSkipped = true },
                            onUndo = { undoPhotoAutoFill() },
                            onApply = { applyPhotoSuggestion() },
                        )
                        MarkerFormFields(
                            type = type,
                            onTypeChange = { type = it },
                            name = name,
                            onNameChange = {
                                if (isReadingPhoto) photoAutoFillSkipped = true
                                name = it
                                val filled = lastAutoFilledValues
                                if (filledFromPhoto && filled != null && it != filled.first && description != filled.second) {
                                    filledFromPhoto = false
                                }
                            },
                            description = description,
                            onDescriptionChange = {
                                if (isReadingPhoto) photoAutoFillSkipped = true
                                description = it
                                val filled = lastAutoFilledValues
                                if (filledFromPhoto && filled != null && name != filled.first && it != filled.second) {
                                    filledFromPhoto = false
                                }
                            },
                        )
                        SkipHintText()
                    }

                    SubmitStep.REVIEW -> {
                        if (error.isNotEmpty()) {
                            LahmAlert(alertText = error, onDismiss = { error = "" })
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Weak signal? Save as a draft and submit later.",
                                    fontSize = 12.5.sp,
                                    color = palette.textSecondary,
                                    modifier = Modifier.weight(1f),
                                )
                                Surface(
                                    onClick = { saveCurrentDraft() },
                                    shape = CircleShape,
                                    color = palette.surfaceSecondary,
                                    border = BorderStroke(1.dp, palette.borderSubtle),
                                ) {
                                    Text(
                                        text = "Save Draft",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.primary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    )
                                }
                            }
                        } else if (hasFailedPhotoUpload) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                shape = RoundedCornerShape(12.dp),
                                color = palette.surfaceSecondary,
                                border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.55f)),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.WifiOff,
                                        contentDescription = null,
                                        tint = palette.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = "Some photos couldn't upload yet. Retry when back in service, or save as a draft.",
                                        fontSize = 12.5.sp,
                                        color = palette.textSecondary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Surface(
                                        onClick = { photoManager.retryAllFailed() },
                                        shape = CircleShape,
                                        color = palette.primary,
                                    ) {
                                        Text(
                                            text = "Retry",
                                            color = palette.onPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        )
                                    }
                                }
                            }
                        } else {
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
                                    onClick = { requestLocationWithPermission(focusAfterFetch = true, explicit = true) },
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
                            PhotoAutoFillBanner(
                                isReading = isReadingPhoto && !photoAutoFillSkipped,
                                filledFromPhoto = filledFromPhoto,
                                hasSuggestion = photoSuggestion != null,
                                onSkip = { photoAutoFillSkipped = true },
                                onUndo = { undoPhotoAutoFill() },
                                onApply = { applyPhotoSuggestion() },
                            )
                            MarkerFormFields(
                                type = type,
                                onTypeChange = { type = it },
                                name = name,
                                onNameChange = {
                                    if (isReadingPhoto) photoAutoFillSkipped = true
                                    name = it
                                    val filled = lastAutoFilledValues
                                    if (filledFromPhoto && filled != null && it != filled.first && description != filled.second) {
                                        filledFromPhoto = false
                                    }
                                },
                                description = description,
                                onDescriptionChange = {
                                    if (isReadingPhoto) photoAutoFillSkipped = true
                                    description = it
                                    val filled = lastAutoFilledValues
                                    if (filledFromPhoto && filled != null && name != filled.first && it != filled.second) {
                                        filledFromPhoto = false
                                    }
                                },
                                enabled = !isSubmitting,
                            )

                            if (!authState.isSignedIn) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    color = palette.surfaceSecondary,
                                    border = BorderStroke(1.dp, palette.borderSubtle),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Key,
                                            contentDescription = null,
                                            tint = palette.primary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Track this submission?",
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = palette.textPrimary,
                                            )
                                            Text(
                                                text = "Optional anonymous passkey — no email needed.",
                                                fontSize = 12.sp,
                                                color = palette.textSecondary,
                                            )
                                        }
                                        Surface(
                                            onClick = { createAnonymousAccountInline() },
                                            enabled = !isCreatingAccount && !isSubmitting,
                                            shape = CircleShape,
                                            color = palette.primary,
                                        ) {
                                            Text(
                                                text = if (isCreatingAccount) "Saving..." else "Set Up",
                                                color = palette.onPrimary,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                            )
                                        }
                                    }
                                }
                            } else if (!submissionPushEnabled && isFirebaseConfigured) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    color = palette.surfaceSecondary,
                                    border = BorderStroke(1.dp, palette.borderSubtle),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.NotificationsActive,
                                            contentDescription = null,
                                            tint = palette.goGreen,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Get notified when reviewed?",
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = palette.textPrimary,
                                            )
                                            Text(
                                                text = "Know when it's approved, merged, or removed.",
                                                fontSize = 12.sp,
                                                color = palette.textSecondary,
                                            )
                                        }
                                        Surface(
                                            onClick = {
                                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                                    !PushNotificationManager.hasNotificationPermission(context)
                                                ) {
                                                    submissionPushPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                                } else {
                                                    isUpdatingPush = true
                                                    scope.launch {
                                                        PushNotificationManager.setSubmissionUpdatesEnabled(context, container, true)
                                                        isUpdatingPush = false
                                                    }
                                                }
                                            },
                                            enabled = !isUpdatingPush && !isSubmitting,
                                            shape = CircleShape,
                                            color = palette.goGreen,
                                        ) {
                                            Text(
                                                text = if (isUpdatingPush) "Saving..." else "Notify Me",
                                                color = palette.onPrimary,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                            )
                                        }
                                    }
                                }
                            }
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
                    DetachedFloatingCluster {
                        Box(
                            modifier = Modifier
                                .size(width = 40.dp, height = 48.dp)
                                .clickable(enabled = !isSubmitting) { cancelConfirmVisible = true }
                                .testTag(TestIds.SUBMIT_CANCEL_BUTTON),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Cancel",
                                tint = palette.alert,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(22.dp)
                                .background(palette.divider),
                        )
                        Row(
                            modifier = Modifier
                                .height(48.dp)
                                .clickable(enabled = !isSubmitting && !isSavingDraft) { saveCurrentDraft() }
                                .padding(horizontal = 10.dp)
                                .testTag(TestIds.SUBMIT_SAVE_DRAFT_BUTTON),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Save,
                                contentDescription = null,
                                tint = palette.primary,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = "Save Draft",
                                color = palette.primary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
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
                            val prev = locationBeforeReviewEdit
                            onLocationChange(prev, false, null)
                            transitionToStep(
                                next = SubmitStep.REVIEW,
                                editingFromReview = false,
                                focusZoomDelta = if (prev != null) Locations.MARKER_ZOOM_DELTA else null,
                                showPinOverride = prev != null,
                            )
                        },
                    )
                    LahmButton(
                        text = "Save",
                        color = palette.primary,
                        enabled = !hasPendingPhotoUpload && coordinatesValid,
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
                        val skipEnabled = !(step == SubmitStep.MANUAL_LOCATION && !coordinatesValid)
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clickable(enabled = skipEnabled) { skipToReview() }
                                .padding(horizontal = 16.dp)
                                .testTag(TestIds.TUTORIAL_SKIP_BUTTON),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Skip",
                                color = if (skipEnabled) palette.primary else palette.textSecondary.copy(alpha = 0.45f),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }

                    val isDescriptionStep = step == SubmitStep.DESCRIPTION
                    val isManualStep = step == SubmitStep.MANUAL_LOCATION
                    LahmButton(
                        text = if (isDescriptionStep) "Review" else "Next",
                        color = palette.primary,
                        enabled = (!isDescriptionStep || hasNameAndDescription) &&
                            (!isManualStep || coordinatesValid),
                        elevated = true,
                        onClick = { advanceWizardStep() },
                        modifier = Modifier.testTag(TestIds.TUTORIAL_NEXT_BUTTON),
                    )
                }
            }
        }
    }

    if (cancelConfirmVisible) {
        if (hasDraftableProgress) {
            AlertDialog(
                onDismissRequest = { cancelConfirmVisible = false },
                containerColor = palette.surface,
                titleContentColor = palette.textPrimary,
                textContentColor = palette.textSecondary,
                title = {
                    Text(
                        text = "Save this marker as a draft?",
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Bold,
                    )
                },
                text = {
                    Text("You can finish and submit this marker later from My Markers when you have better service.")
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            cancelConfirmVisible = false
                            saveCurrentDraft()
                        },
                    ) {
                        Text("Save Draft", color = palette.primary, fontWeight = FontWeight.SemiBold)
                    }
                },
                dismissButton = {
                    Row {
                        TextButton(
                            onClick = {
                                cancelConfirmVisible = false
                                locationRequestSeq++
                                photoManager.discardSession()
                                onCancel()
                            },
                        ) {
                            Text("Discard", color = palette.alert, fontWeight = FontWeight.SemiBold)
                        }
                        TextButton(onClick = { cancelConfirmVisible = false }) {
                            Text("Keep Editing", color = palette.textSecondary)
                        }
                    }
                },
            )
        } else {
            ConfirmDialog(
                message = "Are you sure you want to cancel this submission?",
                onConfirm = {
                    locationRequestSeq++
                    photoManager.discardSession()
                    onCancel()
                },
                onDismiss = { cancelConfirmVisible = false },
            )
        }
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
private fun PhotoAutoFillBanner(
    isReading: Boolean,
    filledFromPhoto: Boolean,
    hasSuggestion: Boolean,
    onSkip: () -> Unit,
    onUndo: () -> Unit,
    onApply: () -> Unit,
) {
    val palette = lahmPalette
    when {
        isReading -> {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                shape = RoundedCornerShape(12.dp),
                color = palette.surfaceSecondary,
                border = BorderStroke(1.dp, palette.borderSubtle),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(
                            color = palette.primary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = "Reading photo...",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = palette.textPrimary,
                        )
                    }
                    Surface(
                        onClick = onSkip,
                        shape = CircleShape,
                        color = palette.surface,
                        border = BorderStroke(1.dp, palette.borderSubtle),
                    ) {
                        Text(
                            text = "Skip",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textSecondary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        filledFromPhoto -> {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                shape = RoundedCornerShape(12.dp),
                color = palette.accent.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.45f)),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = palette.primary,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "Filled from photo",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.primary,
                        )
                    }
                    Surface(
                        onClick = onUndo,
                        shape = CircleShape,
                        color = palette.surface,
                        border = BorderStroke(1.dp, palette.borderSubtle),
                    ) {
                        Text(
                            text = "Undo",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textSecondary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        hasSuggestion -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                horizontalArrangement = Arrangement.Start,
            ) {
                Surface(
                    onClick = onApply,
                    shape = CircleShape,
                    color = palette.surfaceSecondary,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = palette.primary,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = "Fill from photo",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.primary,
                        )
                    }
                }
            }
        }
    }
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

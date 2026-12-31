package com.austinwebre.lahistoricalmarkers.android.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import com.austinwebre.lahistoricalmarkers.android.components.ImagePreviewBox
import com.austinwebre.lahistoricalmarkers.domain.CoordinateUtils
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
import com.austinwebre.lahistoricalmarkers.android.components.DetachedFloatingCluster
import com.austinwebre.lahistoricalmarkers.android.components.DetachedFloatingOrb
import com.austinwebre.lahistoricalmarkers.android.components.DraftPhotoStorage
import com.austinwebre.lahistoricalmarkers.android.components.EditorialKicker
import com.austinwebre.lahistoricalmarkers.android.components.FloatingActionBar
import com.austinwebre.lahistoricalmarkers.android.components.FormGroup
import com.austinwebre.lahistoricalmarkers.android.components.ImagePreviewPicker
import com.austinwebre.lahistoricalmarkers.android.components.LOCATION_PERMISSIONS
import com.austinwebre.lahistoricalmarkers.android.components.LahmAlert
import com.austinwebre.lahistoricalmarkers.android.components.LahmDivider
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
import com.austinwebre.lahistoricalmarkers.model.MarkerDto
import com.austinwebre.lahistoricalmarkers.model.ResubmitMarkerRequestDto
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

private enum class SubmitStep(val kicker: String, val heading: String) {
    LOCATION("STEP 1 OF 4 · SET LOCATION", "Set Location"),
    PHOTOS("STEP 2 OF 4 · ADD PHOTOS", "Add Photos"),
    DETAILS("STEP 3 OF 4 · MARKER DETAILS", "Marker Details"),
    REVIEW("STEP 4 OF 4 · REVIEW", "Review & Submit"),
    NOTIFICATIONS("OPTIONAL UPDATES", "Get Notified?"),
}

private data class DetailsSnapshot(
    val type: MarkerType,
    val name: String,
    val description: String,
    val filled: Boolean,
    val previous: Pair<String, String>,
    val applied: Pair<String, String>?,
)

@Composable
fun SubmitMarkerView(
    container: AppContainer,
    locationRequest: Int,
    initialUserLocation: UserLocationDto?,
    location: UserLocationDto?,
    onCancel: () -> Unit,
    onSuccess: (String) -> Unit,
    onLocationChange: (location: UserLocationDto?, shouldFocus: Boolean, zoomDelta: Double?) -> Unit,
    onStepPresentationChange: (isCompact: Boolean, isManual: Boolean, showPin: Boolean, focusZoomDelta: Double?) -> Unit,
    modifier: Modifier = Modifier,
    initialDraft: DraftMarker? = null,
    resubmittingMarker: MarkerDto? = null,
    panSequence: Int = 0,
    isScreenActive: Boolean = true,
    onDraftSaved: (DraftMarker) -> Unit = {},
    onResumeExistingDraft: (DraftMarker) -> Unit = {},
    onOpenDraftsList: () -> Unit = {},
    headerDragModifier: Modifier = Modifier,
    dockClearanceBottom: Dp = 86.dp,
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

    val resubmitting = resubmittingMarker != null
    val originalPhotos = remember { resubmittingMarker?.displayPhotoEntries(container.config.photosUrl).orEmpty() }
    var retainedPhotos by remember { mutableStateOf(originalPhotos) }
    var hasUserEdited by remember { mutableStateOf(initialDraft != null) }
    val initialPan = remember { panSequence }
    LaunchedEffect(panSequence, uploadedPhotos.isNotEmpty()) {
        if (panSequence != initialPan || uploadedPhotos.isNotEmpty()) hasUserEdited = true
    }

    var draftId by remember { mutableStateOf(initialDraft?.id) }
    var draftCreatedAtEpochMs by remember { mutableStateOf(initialDraft?.createdAtEpochMs ?: 0L) }
    var draftPhotosRestored by remember { mutableStateOf(initialDraft == null) }
    var locationRequestSeq by remember { mutableStateOf(0) }
    var step by remember { mutableStateOf(if (initialDraft != null || resubmitting) SubmitStep.REVIEW else SubmitStep.LOCATION) }
    var isEditingFromReview by remember { mutableStateOf(false) }
    var locationBeforeReviewEdit by remember { mutableStateOf<UserLocationDto?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }
    var isSavingDraft by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var name by remember { mutableStateOf(resubmittingMarker?.name ?: initialDraft?.name.orEmpty()) }
    var description by remember { mutableStateOf(resubmittingMarker?.description ?: initialDraft?.description.orEmpty()) }
    var type by remember { mutableStateOf(resubmittingMarker?.type ?: initialDraft?.type ?: MarkerType.OFFICIAL) }
    var cancelConfirmVisible by remember { mutableStateOf(false) }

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

    var beforeDetails by remember { mutableStateOf<DetailsSnapshot?>(null) }
    var expanded by remember { mutableStateOf(false) }
    var latitude by remember(panSequence) { mutableStateOf(location?.latitude?.let(CoordinateUtils::format).orEmpty()) }
    var longitude by remember(panSequence) { mutableStateOf(location?.longitude?.let(CoordinateUtils::format).orEmpty()) }
    var typed by remember(panSequence) { mutableStateOf(false) }
    // Debounced map previews must never become the rollback point for the same edit.
    var beforeTyping by remember(panSequence) { mutableStateOf(location) }
    fun beginCoordinateEdit() {
        locationRequestSeq++
        hasUserEdited = true
        if (!typed) beforeTyping = location
        typed = true
    }
    val parsedLat = CoordinateUtils.parseLatitude(latitude)
    val parsedLng = CoordinateUtils.parseLongitude(longitude)
    // Keep incomplete keystrokes out of the map and persisted draft.
    val candidate = when {
        !typed -> location
        parsedLat != null && parsedLng != null -> UserLocationDto(parsedLat, parsedLng)
        else -> null
    }
    val coordinatesValid = !typed || candidate != null
    val focusLocation by androidx.compose.runtime.rememberUpdatedState(onLocationChange)
    LaunchedEffect(typed, latitude, longitude, step) {
        if (!typed || step != SubmitStep.LOCATION) return@LaunchedEffect
        val target = candidate ?: beforeTyping
        if (target == location) return@LaunchedEffect
        if (candidate != null) kotlinx.coroutines.delay(400)
        focusLocation(target, true, Locations.MARKER_ZOOM_DELTA)
    }
    val pushPrefs = container.pushPreferencesRepository
    val authState by container.authSession.state.collectAsState()
    val isSignedIn = authState.isSignedIn
    val isFirebaseAvailable = remember(context) { PushNotificationManager.isFirebaseConfigured(context) }
    var dontAskAgain by remember { mutableStateOf(false) }
    var settingUp by remember { mutableStateOf(false) }
    val busy = isSubmitting || isSavingDraft || settingUp || !draftPhotosRestored
    fun go(next: SubmitStep, edit: Boolean = false, target: UserLocationDto? = location) {
        focusManager.clearFocus()
        locationRequestSeq++
        error = ""
        expanded = false
        typed = false
        if (edit && next == SubmitStep.LOCATION) locationBeforeReviewEdit = location
        if (edit && next == SubmitStep.DETAILS) {
            beforeDetails = DetailsSnapshot(type, name, description, filledFromPhoto, preFillSnapshot, lastAutoFilledValues)
        }
        isEditingFromReview = edit
        step = next
        val compact = next == SubmitStep.LOCATION
        val pin = if (compact) target ?: initialUserLocation ?: Locations.center else target
        beforeTyping = pin
        latitude = pin?.latitude?.let(CoordinateUtils::format).orEmpty()
        longitude = pin?.longitude?.let(CoordinateUtils::format).orEmpty()
        if (pin != location) onLocationChange(pin, false, null)
        onStepPresentationChange(compact, compact, pin != null, if (compact || pin != location) Locations.MARKER_ZOOM_DELTA else null)
    }

    fun back() {
        if (busy) return
        when {
            step == SubmitStep.NOTIFICATIONS -> go(SubmitStep.REVIEW)
            isEditingFromReview -> {
                if (step == SubmitStep.DETAILS) beforeDetails?.let {
                    type = it.type
                    name = it.name
                    description = it.description
                    filledFromPhoto = it.filled
                    preFillSnapshot = it.previous
                    lastAutoFilledValues = it.applied
                }
                go(SubmitStep.REVIEW, target = if (step == SubmitStep.LOCATION) locationBeforeReviewEdit else location)
            }
            step == SubmitStep.DETAILS -> go(SubmitStep.PHOTOS)
            step == SubmitStep.PHOTOS -> go(SubmitStep.LOCATION)
            hasUserEdited -> cancelConfirmVisible = true
            else -> onCancel()
        }
    }
    BackHandler(enabled = isScreenActive) { back() }

    val currentLocation by androidx.compose.runtime.rememberUpdatedState(location)
    fun requestFix(explicit: Boolean) {
        val seq = ++locationRequestSeq
        val original = currentLocation
        fetchCurrentLocation(context, forceFresh = explicit) { fix ->
            if (seq == locationRequestSeq && step == SubmitStep.LOCATION && currentLocation == original) {
                typed = false
                beforeTyping = fix
                latitude = CoordinateUtils.format(fix.latitude)
                longitude = CoordinateUtils.format(fix.longitude)
                onLocationChange(fix, true, Locations.MARKER_ZOOM_DELTA)
            }
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (step == SubmitStep.LOCATION) {
            if (hasLocationPermission(context)) requestFix(explicit = true)
            else error = "Location permission is off — move the map or edit coordinates below."
        }
    }
    DisposableEffect(Unit) { onDispose { locationRequestSeq++ } }
    LaunchedEffect(Unit) {
        if (resubmitting) return@LaunchedEffect
        if (initialDraft != null) {
            photoManager.restoreFromDraft(initialDraft)
            draftPhotosRestored = true
        } else {
            go(SubmitStep.LOCATION)
            if (hasLocationPermission(context)) requestFix(explicit = false)
        }
    }
    var lastRequest by remember { mutableStateOf(locationRequest) }
    LaunchedEffect(locationRequest) {
        if (lastRequest != locationRequest && step == SubmitStep.LOCATION && !busy) {
            hasUserEdited = true
            lastRequest = locationRequest
            error = ""
            if (hasLocationPermission(context)) requestFix(explicit = true)
            else permissionLauncher.launch(LOCATION_PERMISSIONS)
        }
    }

    fun saveCurrentDraft() {
        if (isSavingDraft || isSubmitting || settingUp || !draftPhotosRestored || !coordinatesValid) return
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
                    latitude = candidate?.latitude,
                    longitude = candidate?.longitude,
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
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                error = "Couldn’t save your draft. Please try again."
            } finally {
                isSavingDraft = false
            }
        }
    }

    fun submitMarker() {
        val loc = location ?: return
        if (name.isBlank() || description.isBlank() || isSubmitting || isSavingDraft ||
            photoManager.isAnyUploading || photoManager.hasFailedUploads) return

        focusManager.clearFocus()
        isSubmitting = true
        error = ""
        scope.launch {
            runCatching {
                val accessToken = if (container.authSession.currentSnapshot.isSignedIn) {
                    container.authSession.getValidAccessToken(forceRefresh = false)
                } else {
                    null
                }
                if (resubmittingMarker != null) {
                    val updated = container.authApi.resubmitMarker(
                        requireNotNull(accessToken) { "Sign in again to resubmit." },
                        resubmittingMarker.id,
                        ResubmitMarkerRequestDto(
                            name.trim(), description.trim(), loc.latitude, loc.longitude, type.rawValue,
                            photoGuids = if (retainedPhotos == originalPhotos && uploadedPhotos.isEmpty()) null
                                else retainedPhotos.map { it.guid } + photoManager.uploadedGuids,
                        ),
                    )
                    photoManager.preserveSessionOnClose = true
                    val repository = container.savedMarkersRepository
                    repository.syncAuthoredMarkers((repository.authoredMarkers.value + (updated.id to updated)).values.toList())
                    onSuccess(updated.name)
                    return@launch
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
                go(SubmitStep.REVIEW)
                isSubmitting = false
                error = if (resubmitting) ex.message ?: "Couldn’t resubmit. Please try again."
                else if (ex is com.austinwebre.lahistoricalmarkers.network.ApiException) {
                    "Your submission was not accepted. Please check that the Name and Description are both entered and that the location of the marker looks correct on the map above."
                } else {
                    "Looks like your submission couldn't be completed. Please try again."
                }
            }
        }
    }

    fun finishAlerts(granted: Boolean) {
        scope.launch {
            try {
                if (granted) PushNotificationManager.setSubmissionUpdatesEnabled(context, container, true)
                submitMarker()
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                error = "Couldn’t enable alerts. Try again or submit without alerts."
            } finally {
                settingUp = false
            }
        }
    }
    val pushPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        finishAlerts(it)
    }
    fun enableAlerts() {
        settingUp = true
        when {
            !isFirebaseAvailable -> finishAlerts(false)
            Build.VERSION.SDK_INT >= 33 && !PushNotificationManager.hasNotificationPermission(context) ->
                pushPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            else -> finishAlerts(true)
        }
    }

    fun authenticate(signIn: Boolean) {
        if (settingUp || isSubmitting) return
        settingUp = true
        error = ""
        scope.launch {
            try {
                val provider = AndroidPasskeyProvider()
                if (signIn) {
                    val options = container.authApi.requestPasskeyLoginOptions()
                    container.authSession.completePasskeyLogin(
                        challengeId = options.challengeId,
                        credentialJson = provider.authenticate(context, options.optionsJson),
                        deviceLabel = currentAndroidDeviceLabel(),
                    )
                    settingUp = false
                    if (pushPrefs.currentSubmissionUpdatesEnabled || !isFirebaseAvailable) submitMarker()
                } else {
                    val options = container.authApi.requestAnonymousPasskeyRegisterOptions()
                    container.authSession.completeAnonymousPasskeyRegistration(
                        challengeId = options.challengeId,
                        credentialJson = provider.register(context, options.optionsJson),
                        deviceLabel = currentAndroidDeviceLabel(),
                    )
                    enableAlerts()
                }
            } catch (_: PasskeyCancelledException) {
                settingUp = false
                error = "Account setup cancelled. Try again or submit without tracking."
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                settingUp = false
                error = "Couldn’t access your account. Try again or submit without tracking."
            }
        }
    }

    val uploading = uploadedPhotos.any { it.status == PhotoUploadStatus.UPLOADING }
    val failed = uploadedPhotos.any { it.status == PhotoUploadStatus.ERROR }
    val canSubmit = location != null && name.isNotBlank() && description.isNotBlank() && !busy && !uploading && !failed
    val keyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val bottom = if (keyboardOpen) 12.dp else dockClearanceBottom
    val updates = "Get a push alert when your marker is approved, merged, rejected, or removed."
    val scroll = androidx.compose.runtime.key(step) { rememberScrollState() }
    LaunchedEffect(keyboardOpen) {
        if (!keyboardOpen && step == SubmitStep.DETAILS) scroll.scrollTo(0)
    }
    LaunchedEffect(error) { if (error.isNotEmpty()) scroll.scrollTo(0) }

    Column(modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(scroll)
                .padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (resubmittingMarker != null) {
                Column(Modifier.fillMaxWidth().background(palette.tonalButtonBg)
                    .padding(horizontal = 18.dp, vertical = 8.dp)) {
                    EditorialKicker("Moderator Feedback")
                    Note(resubmittingMarker.activeRejectionReason ?: "Review the marker details before resubmitting.")
                }
            }
            Row(Modifier.fillMaxWidth().then(headerDragModifier), verticalAlignment = Alignment.CenterVertically) {
                if (step == SubmitStep.NOTIFICATIONS) {
                    DetachedFloatingOrb(Icons.AutoMirrored.Rounded.ArrowBack, "Back", palette.primary, ::back,
                        !busy, Modifier.testTag("tutorial_back_button"))
                    Spacer(Modifier.width(10.dp))
                }
                Column(Modifier.weight(1f)) {
                    EditorialKicker(if (resubmitting) "EDIT & RESUBMIT" else if (isEditingFromReview) "EDIT ${step.name}" else step.kicker)
                    Text(if (resubmitting && step == SubmitStep.REVIEW) "Fix & Resubmit" else step.heading, fontFamily = FontFamily.Serif, color = palette.textPrimary,
                        fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 25.sp)
                }
                if (!resubmitting && hasUserEdited && !isEditingFromReview && step != SubmitStep.REVIEW && step != SubmitStep.NOTIFICATIONS) {
                    SubmitPill("Save Draft", TestIds.SUBMIT_HEADER_SAVE_DRAFT_BUTTON, !busy && coordinatesValid,
                        tonal = true, compact = true, onClick = ::saveCurrentDraft)
                }
            }
            if (error.isNotEmpty()) {
                LahmAlert(alertText = error, onDismiss = { error = "" })
                if (!resubmitting && step == SubmitStep.REVIEW) {
                    TextButton(onClick = ::saveCurrentDraft, enabled = !busy) {
                        Text("Save Draft to try again later", color = palette.primary)
                    }
                }
            }
            if (step == SubmitStep.REVIEW && failed) RetryPhotos(photoManager)
            when (step) {
                SubmitStep.LOCATION -> {
                    if (!isEditingFromReview && draftId == null && allDrafts.isNotEmpty()) {
                        val latest = allDrafts.first()
                        GroupCard {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    EditorialKicker("Saved drafts · ${allDrafts.size}")
                                    Note(latest.displayTitle)
                                }
                                TextButton(
                                    onClick = { if (allDrafts.size == 1) onResumeExistingDraft(latest) else onOpenDraftsList() },
                                    modifier = Modifier.testTag(TestIds.SUBMIT_RESUME_DRAFT_BANNER),
                                    enabled = !busy,
                                ) { Text(if (allDrafts.size == 1) "Resume" else "View Drafts", color = palette.primary) }
                            }
                        }
                    }
                    Note("Move the map to place the pin on the marker, use your current location, or edit exact coordinates below.")
                    GroupCard {
                        Row(Modifier.fillMaxWidth().testTag(TestIds.SUBMIT_COORDINATES_TOGGLE)
                            .clickable {
                                expanded = !expanded
                                val compact = step == SubmitStep.LOCATION && !expanded
                                onStepPresentationChange(compact, true, location != null, null)
                            }.heightIn(min = 40.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("Coordinates", Modifier.weight(1f), color = palette.textPrimary, fontWeight = FontWeight.SemiBold)
                            Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                if (expanded) "Collapse" else "Expand", tint = palette.primary)
                        }
                        if (expanded) {
                            LahmDivider()
                            FormGroup("Latitude", latitude, {
                                beginCoordinateEdit()
                                latitude = it
                            }, inputTestTag = TestIds.MANUAL_LAT_INPUT, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                            FormGroup("Longitude", longitude, {
                                beginCoordinateEdit()
                                longitude = it
                            }, inputTestTag = TestIds.MANUAL_LNG_INPUT, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                        }
                        if (!coordinatesValid) Text("To continue, enter latitude −90 to 90 and longitude −180 to 180.", color = palette.alert)
                    }
                }
                SubmitStep.PHOTOS -> {
                    EditorialKicker("Optional photos")
                    Note("Photos help moderators verify the sign and can pre-fill the text for you.")
                    GroupCard {
                        retainedPhotos.forEach { photo ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ImagePreviewBox(photo.url, Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)))
                                TextButton(enabled = !busy, onClick = {
                                    retainedPhotos = retainedPhotos - photo
                                    hasUserEdited = true
                                }) { Text("Remove", color = palette.alert) }
                            }
                        }
                        ImagePreviewPicker(
                            photoManager, disabled = busy, buttonLabel = "+ Add Photo",
                            retainedPhotoCount = retainedPhotos.size,
                        )
                        if (failed) RetryPhotos(photoManager)
                        if (photoSuggestion != null) {
                            Text("Text detected — ready to pre-fill",
                                Modifier.background(palette.goGreen.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                color = palette.goGreen, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (!isEditingFromReview) Note("Don't have a photo or can't safely take one? That's okay — tap Skip or Next.")
                }
                SubmitStep.DETAILS -> {
                    Note("Enter the title and inscription as they appear on the marker.")
                    GroupCard {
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
                            onTypeChange = { hasUserEdited = true; type = it },
                            name = name,
                            onNameChange = {
                                hasUserEdited = true
                                if (isReadingPhoto) photoAutoFillSkipped = true
                                name = it
                                val filled = lastAutoFilledValues
                                if (filledFromPhoto && filled != null && it != filled.first && description != filled.second) {
                                    filledFromPhoto = false
                                }
                            },
                            description = description,
                            onDescriptionChange = {
                                hasUserEdited = true
                                if (isReadingPhoto) photoAutoFillSkipped = true
                                description = it
                                val filled = lastAutoFilledValues
                                if (filledFromPhoto && filled != null && name != filled.first && it != filled.second) {
                                    filledFromPhoto = false
                                }
                            },
                        )
                    }
                }
                SubmitStep.REVIEW -> {
                    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                        ReviewCard(TestIds.SUBMIT_REVIEW_EDIT_LOCATION, !busy, { go(SubmitStep.LOCATION, edit = true) }) {
                            BadgeRow(Icons.Rounded.LocationOn,
                                if (location == null) "No location set yet" else "Pin placed on map above",
                                location?.let { String.format(java.util.Locale.US, "%.4f, %.4f", it.latitude, it.longitude) },
                                warning = location == null)
                        }
                        ReviewCard(TestIds.SUBMIT_REVIEW_EDIT_PHOTOS, !busy, { go(SubmitStep.PHOTOS, edit = true) }) {
                            if (uploadedPhotos.isEmpty() && retainedPhotos.isEmpty()) Note("No photos added")
                            else {
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    retainedPhotos.forEach { photo ->
                                        ImagePreviewBox(photo.url, Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)))
                                    }
                                    uploadedPhotos.forEach { photo ->
                                        photoManager.uriFor(photo)?.let {
                                            ImagePreviewBox(model = it, modifier = Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)))
                                        }
                                    }
                                }
                                if (uploading) Note("Uploading photos…")
                                if (failed) Text("Upload failed", color = palette.alert)
                            }
                        }
                        ReviewCard(TestIds.SUBMIT_REVIEW_EDIT_DETAILS, !busy, { go(SubmitStep.DETAILS, edit = true) }) {
                            Text(if (type == MarkerType.OFFICIAL) "OFFICIAL STATE MARKER" else "OTHER HISTORICAL SITE",
                                Modifier.background(palette.tonalButtonBg, RoundedCornerShape(8.dp)).padding(6.dp),
                                color = palette.tonalButtonText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            Text(name.ifBlank { "Untitled marker" }, color = palette.textPrimary, fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            Text(description.ifBlank { "No description added" }, color = palette.textSecondary,
                                fontSize = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                SubmitStep.NOTIFICATIONS -> {
                    Note(updates)
                    GroupCard {
                        if (!isSignedIn) {
                            BadgeRow(Icons.Filled.Key, "Create an anonymous account",
                                "Track your submissions in My Markers. No email or password needed.")
                            if (isFirebaseAvailable) LahmDivider(Modifier.padding(start = 42.dp))
                        }
                        if (isFirebaseAvailable) {
                            BadgeRow(Icons.Filled.NotificationsActive, "Allow notifications",
                                "Your phone will ask permission to send review updates.")
                        }
                    }
                    if (!isSignedIn) {
                        TextButton(onClick = { authenticate(true) }, enabled = !busy) {
                            Text("Already have an account? Sign in", color = palette.primary)
                        }
                    }
                    Row(Modifier.fillMaxWidth().testTag(TestIds.SUBMIT_NOTIFICATIONS_DONT_ASK_TOGGLE)
                        .toggleable(dontAskAgain, enabled = !busy, role = androidx.compose.ui.semantics.Role.Checkbox,
                            onValueChange = { dontAskAgain = it }).heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(dontAskAgain, null, colors = CheckboxDefaults.colors(checkedColor = palette.primary,
                            uncheckedColor = palette.textSecondary, checkmarkColor = palette.onPrimary))
                        Text("Don't ask me again", Modifier.padding(start = 10.dp), color = palette.textPrimary)
                    }
                    SubmitPill(if (isSignedIn) "Turn on alerts & submit" else "Set up alerts & submit",
                        TestIds.SUBMIT_NOTIFICATIONS_ENABLE_BUTTON, canSubmit, Modifier.fillMaxWidth()) {
                        if (!settingUp && !isSubmitting) {
                            if (isSignedIn) enableAlerts() else authenticate(false)
                        }
                    }
                    TextButton(
                        modifier = Modifier.fillMaxWidth().testTag(TestIds.SUBMIT_NOTIFICATIONS_SKIP_BUTTON),
                        enabled = canSubmit,
                        onClick = {
                            if (dontAskAgain) pushPrefs.setDismissedSubmissionAlertsPrompt(true)
                            submitMarker()
                        },
                    ) {
                        Text(if (isSignedIn) "Submit without alerts" else "Submit without tracking", color = palette.primary)
                    }
                }
            }
        }
        if (step == SubmitStep.NOTIFICATIONS) Spacer(Modifier.height(bottom))
        else FloatingActionBar(scrimColor = palette.surface, bottomPadding = bottom) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (isEditingFromReview) {
                    if (step != SubmitStep.PHOTOS) {
                        SubmitPill("× Cancel edit", TestIds.SUBMIT_CANCEL_BUTTON, !busy, tonal = true, onClick = ::back)
                    }
                } else {
                    DetachedFloatingCluster {
                        Box(Modifier.size(48.dp).testTag(TestIds.SUBMIT_CANCEL_BUTTON)
                            .clickable(enabled = !busy) { if (hasUserEdited) cancelConfirmVisible = true else onCancel() },
                            contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Close, "Close", tint = palette.alert)
                        }
                        if (step == SubmitStep.PHOTOS || step == SubmitStep.DETAILS) {
                            ClusterDivider()
                            Box(Modifier.size(48.dp).testTag("tutorial_back_button").clickable(enabled = !busy, onClick = ::back),
                                contentAlignment = Alignment.Center) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = palette.primary)
                            }
                        }
                        if (step == SubmitStep.PHOTOS) {
                            ClusterDivider()
                            TextButton(onClick = { go(SubmitStep.DETAILS) }, enabled = !busy,
                                modifier = Modifier.testTag(TestIds.TUTORIAL_SKIP_BUTTON)) { Text("Skip", color = palette.primary) }
                        }
                        if (!resubmitting && step == SubmitStep.REVIEW) {
                            ClusterDivider()
                            SubmitPill("Save Draft", TestIds.SUBMIT_SAVE_DRAFT_BUTTON, !busy, tonal = true,
                                compact = true, onClick = ::saveCurrentDraft)
                        }
                    }
                }
                if (step == SubmitStep.REVIEW) {
                    SubmitPill(
                        if (isSubmitting) "Submitting…" else if (resubmitting) "Resubmit" else "Submit",
                        if (resubmitting) TestIds.SUBMIT_RESUBMIT_BUTTON else TestIds.SUBMIT_MARKER_BUTTON, canSubmit,
                    ) {
                        if (!resubmitting && !pushPrefs.currentDismissedSubmissionAlertsPrompt &&
                            (!isSignedIn || (!pushPrefs.currentSubmissionUpdatesEnabled && isFirebaseAvailable))) {
                            go(SubmitStep.NOTIFICATIONS)
                        } else submitMarker()
                    }
                } else {
                    val label = when {
                        isEditingFromReview -> "Done"
                        step == SubmitStep.DETAILS -> "Review"
                        else -> "Next"
                    }
                    SubmitPill(
                        label, TestIds.TUTORIAL_NEXT_BUTTON,
                        enabled = !busy && (step != SubmitStep.LOCATION || candidate != null),
                        modifier = if (isEditingFromReview && step == SubmitStep.PHOTOS) Modifier.fillMaxWidth() else Modifier,
                    ) {
                        val next = when {
                            isEditingFromReview -> SubmitStep.REVIEW
                            step == SubmitStep.LOCATION -> SubmitStep.PHOTOS
                            step == SubmitStep.PHOTOS -> SubmitStep.DETAILS
                            else -> SubmitStep.REVIEW
                        }
                        go(next, target = candidate)
                    }
                }
            }
        }
    }

    if (cancelConfirmVisible) {
        AlertDialog(
            onDismissRequest = { cancelConfirmVisible = false },
            containerColor = palette.surface,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = {
                Text(
                    text = if (resubmitting) "Discard your edits?" else "Save this marker as a draft?",
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Text(if (resubmitting) "Your original submission will stay in My Markers." else "You can finish and submit this marker later from My Markers when you have better service.")
            },
            confirmButton = {
                if (!resubmitting) TextButton(
                    enabled = coordinatesValid && !busy,
                    onClick = {
                        cancelConfirmVisible = false
                        saveCurrentDraft()
                    },
                ) {
                    Text("Save Draft", color = palette.primary, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                Column {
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
    }
}

@Composable
private fun ClusterDivider() {
    Spacer(Modifier.width(1.dp).height(22.dp).background(lahmPalette.borderSubtle))
}

@Composable
private fun SubmitPill(
    label: String,
    tag: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    tonal: Boolean = false,
    compact: Boolean = false,
    onClick: () -> Unit,
) {
    val palette = lahmPalette
    Surface(
        onClick = onClick, enabled = enabled, modifier = modifier.testTag(tag),
        shape = RoundedCornerShape(999.dp),
        color = when {
            !enabled -> palette.disabledBg
            tonal -> palette.tonalButtonBg
            else -> palette.primary
        },
    ) {
        Box(Modifier.heightIn(min = if (compact) 36.dp else 48.dp)
            .padding(horizontal = if (compact) 10.dp else 16.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
            Text(label, fontSize = if (compact) 13.sp else 14.sp, fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center, color = when {
                    !enabled -> palette.disabledText
                    tonal -> palette.tonalButtonText
                    else -> palette.onPrimary
                })
        }
    }
}

@Composable
private fun GroupCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = lahmPalette.surface,
        border = BorderStroke(1.dp, lahmPalette.borderSubtle), shadowElevation = 1.dp) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 11.5.dp),
            verticalArrangement = Arrangement.spacedBy(11.5.dp), content = content)
    }
}

@Composable
private fun ReviewCard(tag: String, enabled: Boolean, edit: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    GroupCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
            TextButton(onClick = edit, modifier = Modifier.testTag(tag), enabled = enabled) {
                Text("Edit", color = lahmPalette.primary)
            }
        }
    }
}

@Composable
private fun BadgeRow(icon: ImageVector, title: String, subtitle: String?, warning: Boolean = false) {
    val palette = lahmPalette
    val tint = if (warning) palette.warning else palette.primary
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(30.dp).background(tint.copy(alpha = 0.12f), RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(17.dp), tint = tint)
        }
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp,
                color = if (warning) tint else palette.textPrimary)
            if (subtitle != null) Note(subtitle)
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, color = lahmPalette.textSecondary, fontSize = 14.sp, lineHeight = 20.sp)
}

@Composable
private fun RetryPhotos(manager: PhotoSelectionManager) {
    Column(Modifier.fillMaxWidth().background(lahmPalette.warning.copy(alpha = 0.12f), RoundedCornerShape(12.dp)).padding(12.dp)) {
        Note("Some photos couldn’t upload. Retry when back online or save a draft.")
        TextButton(onClick = manager::retryAllFailed) { Text("Retry", color = lahmPalette.primary) }
    }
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
                            text = "Pre-filled from photo",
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

package com.austinwebre.lahistoricalmarkers.android.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.filled.CallMerge
import androidx.compose.material.icons.filled.AddAPhoto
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
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Streetview
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.core.content.ContextCompat
import coil3.compose.AsyncImage
import com.austinwebre.lahistoricalmarkers.AppContainer
import com.austinwebre.lahistoricalmarkers.android.components.CenteredTargetMapPin
import com.austinwebre.lahistoricalmarkers.android.components.ConfirmDialog
import com.austinwebre.lahistoricalmarkers.android.components.CoordinateInputFields
import com.austinwebre.lahistoricalmarkers.android.components.EditorialKicker
import com.austinwebre.lahistoricalmarkers.android.components.FormGroup
import com.austinwebre.lahistoricalmarkers.android.components.FormLabel
import com.austinwebre.lahistoricalmarkers.android.components.FullscreenPhotoLightboxDialog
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
import com.austinwebre.lahistoricalmarkers.android.components.createTempCameraUri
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
import com.austinwebre.lahistoricalmarkers.network.ApiException
import com.austinwebre.lahistoricalmarkers.model.EditMarkerOutcome
import com.austinwebre.lahistoricalmarkers.model.EditMarkerRequestDto
import com.austinwebre.lahistoricalmarkers.model.PriorRejectionMatchDto
import com.austinwebre.lahistoricalmarkers.model.MarkerDto
import com.austinwebre.lahistoricalmarkers.model.MarkerDuplicateCheckRequestDto
import com.austinwebre.lahistoricalmarkers.model.MarkerPhotoEntry
import com.austinwebre.lahistoricalmarkers.model.MarkerType
import com.austinwebre.lahistoricalmarkers.model.PendingPhotoDto
import com.austinwebre.lahistoricalmarkers.model.RegionDto
import com.austinwebre.lahistoricalmarkers.model.UserLocationDto
import com.austinwebre.lahistoricalmarkers.photos.normalizeImageToPng
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID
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
    val authState by container.authSession.state.collectAsState()
    val isAdmin = authState.user?.isAdmin == true
    val supportsSatelliteToggle = remember(context) { hasGoogleMapsApiKey(context) }
    var isLoading by remember { mutableStateOf(true) }
    var hasLoadError by remember { mutableStateOf(false) }
    var persistedApproval by remember(markerId) { mutableStateOf<Boolean?>(null) }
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
    var showRejectConfirm by remember { mutableStateOf(false) }
    var priorRejections by remember(markerId) { mutableStateOf<List<PriorRejectionMatchDto>>(emptyList()) }
    var inspecting by remember(markerId) { mutableStateOf<PriorRejectionMatchDto?>(null) }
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

    // Inline photo manager + pending community photos state
    var editablePhotos by remember { mutableStateOf<List<MarkerPhotoEntry>>(emptyList()) }
    var initialApprovedPhotoGuids by remember { mutableStateOf<List<String>>(emptyList()) }
    var newlyUploadedGuids by remember { mutableStateOf<Set<String>>(emptySet()) }
    var isUploadingPhoto by remember { mutableStateOf(false) }
    var showPhotoSourceChooser by remember { mutableStateOf(false) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var pendingPhotos by remember { mutableStateOf<List<PendingPhotoDto>>(emptyList()) }
    var busyPendingPhotoIds by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var pendingPhotoToReject by remember { mutableStateOf<PendingPhotoDto?>(null) }
    var lightboxPhotoUrl by remember { mutableStateOf<String?>(null) }
    var savedSuccessfully by remember { mutableStateOf(false) }
    val cleanedUpOrphansRef = remember { mutableStateOf(false) }

    fun deleteOrphanGuidsBestEffort(guids: Collection<String>) {
        val clean = guids.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (clean.isEmpty()) return
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            clean.forEach { guid -> runCatching { container.api.deletePhoto(guid) } }
        }
    }

    val latestUnsavedOrphans by rememberUpdatedState(
        if (savedSuccessfully || submitting) emptySet() else newlyUploadedGuids,
    )
    BackHandler(enabled = submitting || deleting) {
        // Block back navigation while a save or delete request is in flight
    }
    DisposableEffect(Unit) {
        onDispose {
            if (!cleanedUpOrphansRef.value && latestUnsavedOrphans.isNotEmpty()) {
                cleanedUpOrphansRef.value = true
                deleteOrphanGuidsBestEffort(latestUnsavedOrphans)
            }
        }
    }

    fun uploadSelectedUris(uris: List<Uri>) {
        val remaining = (10 - editablePhotos.size).coerceAtLeast(0)
        if (remaining <= 0 || uris.isEmpty()) return
        val toUpload = uris.take(remaining)
        val appContext = context.applicationContext
        val photosBaseUrl = container.config.photosUrl.trimEnd('/')
        scope.launch {
            isUploadingPhoto = true
            var uploadedCount = 0
            var failedCount = 0
            for (uri in toUpload) {
                runCatching {
                    val pngBytes = withContext(Dispatchers.IO) {
                        val rawBytes = if (uri.scheme == "file") {
                            File(uri.path ?: error("Missing file path")).readBytes()
                        } else {
                            appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                ?: error("Unable to open image stream")
                        }
                        normalizeImageToPng(rawBytes)
                    }
                    val guid = container.api.uploadPhoto(
                        pngBytes = pngBytes,
                        fileName = "${UUID.randomUUID()}.png",
                    )
                    guid.trim().lowercase().removeSuffix(".png")
                }.onSuccess { cleanGuid ->
                    if (cleanGuid.isNotEmpty() && editablePhotos.none { it.guid == cleanGuid }) {
                        editablePhotos = editablePhotos + MarkerPhotoEntry(
                            guid = cleanGuid,
                            url = "$photosBaseUrl/$cleanGuid.png",
                        )
                        newlyUploadedGuids = newlyUploadedGuids + cleanGuid
                        uploadedCount++
                    }
                }.onFailure {
                    failedCount++
                }
            }
            isUploadingPhoto = false
            when {
                failedCount > 0 && uploadedCount > 0 ->
                    actionToast = "Added $uploadedCount photo${if (uploadedCount == 1) "" else "s"} ($failedCount failed)."
                failedCount > 0 ->
                    error = "Failed to upload photo. Please try again."
                uploadedCount > 0 ->
                    actionToast = if (uploadedCount == 1) "Photo added. Tap Save to apply." else "$uploadedCount photos added. Tap Save to apply."
            }
        }
    }

    val multiGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(10),
    ) { uris ->
        if (uris.isNotEmpty()) uploadSelectedUris(uris)
    }

    val singleGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) uploadSelectedUris(listOf(uri))
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (success && uri != null) {
            uploadSelectedUris(listOf(uri))
        }
    }

    val launchCamera = {
        val uri = createTempCameraUri(context)
        pendingCameraUri = uri
        cameraLauncher.launch(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) launchCamera()
    }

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
        editablePhotos = emptyList()
        initialApprovedPhotoGuids = emptyList()
        newlyUploadedGuids = emptySet()
        pendingPhotos = emptyList()
        busyPendingPhotoIds = emptySet()
        pendingPhotoToReject = null
        savedSuccessfully = false
        cleanedUpOrphansRef.value = false
        runCatching {
            if (isModeratorMode) {
                container.moderationApi.getMarkerById(markerId)
            } else {
                container.api.getMarkerById(markerId, otp)
            }
        }
            .onSuccess { fetched ->
                persistedApproval = fetched.isApproved
                markerDto = fetched
                if (isModeratorMode && fetched.effectiveModerationStatus.equals("Pending", true)) {
                    launch {
                        runCatching {
                            container.moderationApi.getPriorRejections(container.authSession.getValidAccessToken(), fetched.id)
                        }.onSuccess { priorRejections = it }
                            .onFailure { error = "Couldn’t check previous rejections." }
                    }
                }
                val loadedPhotos = fetched.displayPhotoEntries(container.config.photosUrl)
                editablePhotos = loadedPhotos
                initialApprovedPhotoGuids = loadedPhotos.map { it.guid }
                originalLocation = UserLocationDto(fetched.latitude, fetched.longitude)
                focusMapOn(fetched.latitude, fetched.longitude, Locations.USER_ZOOM_DELTA)
                isLoading = false
                if (isModeratorMode) {
                    runCatching { container.moderationApi.getPendingPhotos(markerId = fetched.id) }
                        .onSuccess { pendingPhotos = it }
                }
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
        if (!coordinatesValid || submitting || deleting || isUploadingPhoto || busyPendingPhotoIds.isNotEmpty()) return
        val currentPhotoGuids = editablePhotos.map { it.guid }
        val photosModified = currentPhotoGuids != initialApprovedPhotoGuids
        val request = if (isModeratorMode && photosModified) {
            EditMarkerRequestDto(
                name = current.name,
                description = current.description,
                latitude = current.latitude,
                longitude = current.longitude,
                isApproved = current.isApproved || (isModeratorMode && current.isRejected),
                type = current.type,
                photoGuids = currentPhotoGuids,
                primaryPhotoGuid = editablePhotos.firstOrNull()?.guid,
            )
        } else {
            EditMarkerRequestDto(
                name = current.name,
                description = current.description,
                latitude = current.latitude,
                longitude = current.longitude,
                isApproved = current.isApproved || (isModeratorMode && current.isRejected),
                type = current.type,
            )
        }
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
                    is EditMarkerOutcome.Success -> {
                        savedSuccessfully = true
                        onNavigateBack()
                    }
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
                    .onSuccess {
                        savedSuccessfully = true
                        val kept = editablePhotos.map { it.guid }.toSet()
                        val removedNewUploads = newlyUploadedGuids.filter { it !in kept }
                        cleanedUpOrphansRef.value = true
                        deleteOrphanGuidsBestEffort(removedNewUploads)
                        onNavigateBack()
                    }
                    .onFailure {
                        error = it.message?.takeIf { msg -> msg.isNotBlank() }
                            ?: "Failed to save marker changes. Please try again."
                    }
            }
        }
    }

    fun removeMarker(reason: String?, reject: Boolean = false) {
        val current = markerDto ?: return
        scope.launch {
            error = ""
            deleting = true
            val result = runCatching {
                if (reject) {
                    container.moderationApi.rejectMarker(container.authSession.getValidAccessToken(), current.id, reason)
                } else {
                    container.moderationApi.deleteMarker(current.id, reason = reason)
                }
            }
            deleting = false
            result
                .onSuccess { onNavigateBack() }
                .onFailure {
                    val message = it.message?.trim()?.takeIf { msg -> msg.isNotBlank() }
                        ?: "Couldn’t update marker. Please try again."
                    if (reject && it is ApiException && it.statusCode == 409) {
                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                        onNavigateBack()
                    } else {
                        error = message
                    }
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
                    IconButton(
                        enabled = !submitting && !deleting,
                        onClick = {
                            if (!savedSuccessfully && !submitting && !cleanedUpOrphansRef.value) {
                                cleanedUpOrphansRef.value = true
                                deleteOrphanGuidsBestEffort(newlyUploadedGuids)
                            }
                            onNavigateBack()
                        },
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = AdminTopBarText.copy(alpha = if (submitting || deleting) 0.45f else 1f),
                        )
                    }
                },
                actions = {
                    val canSave = !submitting && !deleting && !isUploadingPhoto && busyPendingPhotoIds.isEmpty() && markerDto != null && coordinatesValid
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
                            text = if (submitting) "Saving..." else if (markerDto?.isRejected == true && isModeratorMode) "Approve" else "Save",
                            color = if (canSave) AdminTopBarDark else AdminTopBarText.copy(alpha = 0.45f),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                    }
                    if (isModeratorMode && isAdmin && markerDto?.isApproved == true && markerDto?.isRejected == false) {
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
                        val pending = current.effectiveModerationStatus.equals("Pending", true)
                        if (isModeratorMode && (current.isRejected || (pending && current.resubmittedAt != null))) {
                            Column(Modifier.fillMaxWidth().background(palette.tonalButtonBg, RoundedCornerShape(14.dp)).padding(14.dp)) {
                                Text(if (current.isRejected) "Rejected" else "Resubmitted for review",
                                    color = palette.textPrimary, fontWeight = FontWeight.Bold)
                                current.rejectionReason?.let { Text(it, color = palette.textSecondary) }
                            }
                            Spacer(Modifier.height(12.dp))
                        }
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

                        val photoUrls = remember(editablePhotos) { editablePhotos.map { it.url } }

                        if (editablePhotos.isEmpty() || duplicateCandidates.isNotEmpty() || priorRejections.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            AdminWarningsCard(
                                priorRejections = priorRejections,
                                onInspect = { inspecting = it },
                                hasNoPhoto = editablePhotos.isEmpty(),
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

                        if (photoUrls.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(14.dp))
                            key(editablePhotos.map { it.guid }) {
                                PhotoCarousel(photoUrls = photoUrls, height = 210.dp)
                            }
                        }

                        if (isModeratorMode) {
                            Spacer(modifier = Modifier.height(12.dp))
                            AdminPhotoManagerCard(
                                photos = editablePhotos,
                                isUploading = isUploadingPhoto,
                                enabled = !submitting && !deleting,
                                onAddPhotoClick = { showPhotoSourceChooser = true },
                                onSetCover = { selected ->
                                    if (editablePhotos.firstOrNull()?.guid != selected.guid) {
                                        editablePhotos = listOf(selected) + editablePhotos.filterNot { it.guid == selected.guid }
                                        actionToast = "Cover photo updated. Tap Save to apply."
                                    }
                                },
                                onRemovePhoto = { removed ->
                                    editablePhotos = editablePhotos.filterNot { it.guid == removed.guid }
                                },
                            )

                            if (pendingPhotos.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(12.dp))
                                AdminPendingCommunityPhotosCard(
                                    pendingPhotos = pendingPhotos,
                                    photosBaseUrl = container.config.photosUrl,
                                    busyIds = busyPendingPhotoIds,
                                    enabled = !submitting && !deleting,
                                    onZoomPhoto = { url -> lightboxPhotoUrl = url },
                                    onApprove = { photo ->
                                        scope.launch {
                                            busyPendingPhotoIds = busyPendingPhotoIds + photo.id
                                            runCatching { container.moderationApi.approvePendingPhoto(photo.id) }
                                                .onSuccess {
                                                    pendingPhotos = pendingPhotos.filterNot { it.id == photo.id }
                                                    val cleanGuid = photo.fileGuid.trim().lowercase().removeSuffix(".png")
                                                    if (cleanGuid.isNotEmpty() && editablePhotos.none { it.guid == cleanGuid }) {
                                                        editablePhotos = editablePhotos + MarkerPhotoEntry(
                                                            guid = cleanGuid,
                                                            url = photo.photoUrl(container.config.photosUrl),
                                                        )
                                                        if (cleanGuid !in initialApprovedPhotoGuids) {
                                                            initialApprovedPhotoGuids = initialApprovedPhotoGuids + cleanGuid
                                                        }
                                                    }
                                                    actionToast = "Community photo approved."
                                                }
                                                .onFailure { t ->
                                                    error = t.message?.takeIf { it.isNotBlank() }
                                                        ?: "Failed to approve photo."
                                                }
                                            busyPendingPhotoIds = busyPendingPhotoIds - photo.id
                                        }
                                    },
                                    onReject = { photo -> pendingPhotoToReject = photo },
                                )
                            }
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

                                if (!isModeratorMode || !current.isRejected) {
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
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                        LahmButton(
                            text = if (submitting) "Submitting..." else if (isModeratorMode && current.isRejected) "Save & Approve" else "Submit",
                            color = palette.primary,
                            enabled = !submitting && !deleting && !isUploadingPhoto && markerDto != null && coordinatesValid,
                            elevated = true,
                            onClick = { submitEdit() },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        if (isModeratorMode && (persistedApproval == false || isAdmin)) {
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
                                    val enabled = !submitting && !deleting && !isUploadingPhoto && busyPendingPhotoIds.isEmpty()
                                    if (pending) {
                                        LahmButton(
                                            text = "Reject",
                                            color = palette.alert,
                                            enabled = enabled,
                                            onClick = { showRejectConfirm = true },
                                            modifier = Modifier.fillMaxWidth().testTag(TestIds.MODERATION_REJECT_BUTTON),
                                        )
                                    }
                                    TextButton(
                                        enabled = enabled,
                                        onClick = { showDeleteConfirm = true },
                                        modifier = Modifier.fillMaxWidth().testTag(TestIds.MODERATION_DELETE_PERMANENTLY_BUTTON),
                                    ) { Text("Delete Permanently", color = palette.alert) }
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

            inspecting?.let { match ->
                var detail by remember(match.id) { mutableStateOf<MarkerDto?>(null) }
                var failed by remember(match.id) { mutableStateOf(false) }
                LaunchedEffect(match.id) {
                    runCatching { container.moderationApi.getMarkerById(match.id) }
                        .onSuccess { detail = it }.onFailure { failed = true }
                }
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = { inspecting = null },
                    containerColor = palette.surface,
                    titleContentColor = palette.textPrimary,
                    textContentColor = palette.textSecondary,
                    title = { Text(match.name, fontFamily = FontFamily.Serif) },
                    text = {
                        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            match.rejectionReason?.let { Text(it, fontWeight = FontWeight.Bold) }
                            detail?.let { marker ->
                                val urls = marker.displayPhotoUrls(container.config.photosUrl)
                                if (urls.isNotEmpty()) PhotoCarousel(photoUrls = urls, height = 180.dp)
                                Text(marker.description)
                                Text("${marker.latitude}, ${marker.longitude}")
                            } ?: Text(if (failed) "Couldn’t load marker." else "Loading…")
                        }
                    },
                    confirmButton = { TextButton(onClick = { inspecting = null }) { Text("Close") } },
                )
            }
            if ((showDeleteConfirm || showRejectConfirm) && markerDto != null) {
                val target = markerDto!!
                if (showRejectConfirm || (target.hasSubmitter && !target.isRejected)) {
                    DeleteMarkerReasonDialog(
                        rejecting = showRejectConfirm,
                        markerId = target.id,
                        markerName = target.name.ifBlank { "this marker" },
                        submitterDisplayName = target.submittedByDisplayName,
                        onConfirmDelete = { reason ->
                            showDeleteConfirm = false
                            removeMarker(reason, reject = showRejectConfirm)
                            showRejectConfirm = false
                        },
                        onDismiss = { showDeleteConfirm = false; showRejectConfirm = false },
                    )
                } else {
                    ConfirmDialog(
                        message = "Delete \"${target.name.ifBlank { "this marker" }}\" (#${target.id})? This action cannot be undone.",
                        onConfirm = { showDeleteConfirm = false; removeMarker(null) },
                        onDismiss = { showDeleteConfirm = false; showRejectConfirm = false },
                    )
                }
            }

            if (showPhotoSourceChooser) {
                AlertDialog(
                    onDismissRequest = { showPhotoSourceChooser = false },
                    containerColor = palette.surface,
                    titleContentColor = palette.textPrimary,
                    textContentColor = palette.textSecondary,
                    title = {
                        Text(
                            text = "Add Photo",
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Bold,
                        )
                    },
                    text = { Text("Choose how you would like to add photos to this marker.") },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                showPhotoSourceChooser = false
                                val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                if (10 - editablePhotos.size <= 1) {
                                    singleGalleryLauncher.launch(request)
                                } else {
                                    multiGalleryLauncher.launch(request)
                                }
                            },
                        ) {
                            Text("Camera Roll", color = palette.primary, fontWeight = FontWeight.SemiBold)
                        }
                    },
                    dismissButton = {
                        Row {
                            TextButton(
                                onClick = {
                                    showPhotoSourceChooser = false
                                    val hasCamera = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.CAMERA,
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (hasCamera) {
                                        launchCamera()
                                    } else {
                                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                    }
                                },
                            ) {
                                Text("Take Photo", color = palette.primary, fontWeight = FontWeight.SemiBold)
                            }
                            TextButton(onClick = { showPhotoSourceChooser = false }) {
                                Text("Cancel", color = palette.textSecondary)
                            }
                        }
                    },
                )
            }

            pendingPhotoToReject?.let { photo ->
                fun executeReject(reason: String?) {
                    pendingPhotoToReject = null
                    scope.launch {
                        busyPendingPhotoIds = busyPendingPhotoIds + photo.id
                        runCatching { container.moderationApi.rejectPendingPhoto(photo.id, reason = reason) }
                            .onSuccess {
                                pendingPhotos = pendingPhotos.filterNot { it.id == photo.id }
                                actionToast = "Community photo rejected."
                            }
                            .onFailure { t ->
                                error = t.message?.takeIf { it.isNotBlank() }
                                    ?: "Failed to reject photo."
                            }
                        busyPendingPhotoIds = busyPendingPhotoIds - photo.id
                    }
                }
                if (photo.hasSubmitter) {
                    RejectPendingPhotoReasonDialog(
                        markerName = photo.markerName.ifBlank { markerDto?.name.orEmpty().ifBlank { "Marker #${photo.markerId}" } },
                        submitterDisplayName = photo.submittedByDisplayName,
                        onConfirmReject = { reason -> executeReject(reason) },
                        onDismiss = { pendingPhotoToReject = null },
                    )
                } else {
                    ConfirmDialog(
                        message = "Reject this anonymous community photo? It will be permanently deleted.",
                        onConfirm = { executeReject(null) },
                        onDismiss = { pendingPhotoToReject = null },
                    )
                }
            }

            lightboxPhotoUrl?.let { url ->
                FullscreenPhotoLightboxDialog(
                    model = url,
                    onDismiss = { lightboxPhotoUrl = null },
                )
            }
        }
    }
}

@Composable
fun DeleteMarkerReasonDialog(
    markerId: Int,
    markerName: String,
    submitterDisplayName: String?,
    rejecting: Boolean = false,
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
                text = if (rejecting) "Reject Marker?" else "Delete Marker?",
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (rejecting) "Reject $markerName (#$markerId)?" else "Permanently remove \"$markerName\" (#$markerId)?",
                    color = palette.textPrimary,
                    fontSize = 14.sp,
                )
                Text(
                    text = if (rejecting) "Moderators can see this note on future matches. Signed-in submitters can also see it." else "Leave an optional note for $submitterLabel — it will appear under their Authored submissions.",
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
                    label = { Text(if (rejecting) "Reason (optional)" else "Note for submitter (optional)") },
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
                Text(if (rejecting) "Reject" else "Delete Permanently", color = palette.alert, fontWeight = FontWeight.SemiBold)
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
fun RejectPendingPhotoReasonDialog(
    markerName: String,
    submitterDisplayName: String?,
    onConfirmReject: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = lahmPalette
    var reasonText by remember { mutableStateOf("") }
    val quickReasons = remember {
        listOf(
            "Photo is blurry or unreadable",
            "Not a photo of this marker",
            "Duplicate of an existing photo",
        )
    }
    val submitterLabel = submitterDisplayName?.trim()?.takeIf { it.isNotEmpty() } ?: "the submitter"

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        titleContentColor = palette.textPrimary,
        textContentColor = palette.textSecondary,
        title = {
            Text(
                text = "Reject Photo?",
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Reject this photo submission for \"$markerName\"?",
                    color = palette.textPrimary,
                    fontSize = 14.sp,
                )
                Text(
                    text = "Leave an optional note for $submitterLabel — it will appear under their Authored updates.",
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
                    placeholder = { Text("e.g. Plaque text is unreadable") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val trimmed = reasonText.trim().ifBlank { null }
                    onConfirmReject(trimmed)
                },
            ) {
                Text("Reject Photo", color = palette.alert, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = palette.textSecondary)
            }
        },
    )
}

@Composable
private fun AdminPhotoManagerCard(
    photos: List<MarkerPhotoEntry>,
    isUploading: Boolean,
    enabled: Boolean,
    onAddPhotoClick: () -> Unit,
    onSetCover: (MarkerPhotoEntry) -> Unit,
    onRemovePhoto: (MarkerPhotoEntry) -> Unit,
) {
    val palette = lahmPalette
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.borderSubtle),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    EditorialKicker(text = "PHOTOS · ${photos.size} / 10")
                    if (photos.size > 1) {
                        Text(
                            text = "Tap a thumbnail to set as cover",
                            fontSize = 11.5.sp,
                            color = palette.textSecondary,
                        )
                    }
                }
                Surface(
                    onClick = onAddPhotoClick,
                    enabled = enabled && !isUploading && photos.size < 10,
                    shape = CircleShape,
                    color = palette.tonalButtonBg,
                    border = BorderStroke(1.dp, palette.borderSubtle),
                    modifier = Modifier.testTag(TestIds.ADMIN_ADD_PHOTO_BUTTON),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (isUploading) {
                            CircularProgressIndicator(
                                color = palette.primary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(13.dp),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.AddAPhoto,
                                contentDescription = null,
                                tint = palette.primary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        Text(
                            text = if (isUploading) "Uploading..." else "+ Add Photo",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.tonalButtonText,
                        )
                    }
                }
            }

            if (photos.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    photos.forEachIndexed { index, entry ->
                        val isCover = index == 0
                        Box(
                            modifier = Modifier
                                .size(80.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.surfaceSecondary)
                                .border(
                                    width = if (isCover) 2.dp else 1.dp,
                                    color = if (isCover) palette.accent else palette.borderSubtle,
                                    shape = RoundedCornerShape(12.dp),
                                )
                                .clickable(enabled = enabled) { onSetCover(entry) },
                        ) {
                            AsyncImage(
                                model = entry.url,
                                contentDescription = if (isCover) "Cover photo" else "Marker photo ${index + 1}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )

                            if (isCover) {
                                Surface(
                                    shape = RoundedCornerShape(topEnd = 8.dp),
                                    color = palette.primary.copy(alpha = 0.92f),
                                    modifier = Modifier.align(Alignment.BottomStart),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Star,
                                            contentDescription = null,
                                            tint = palette.accent,
                                            modifier = Modifier.size(10.dp),
                                        )
                                        Text(
                                            text = "Cover",
                                            color = palette.onPrimary,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xC717120D))
                                    .clickable(enabled = enabled) { onRemovePhoto(entry) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Remove photo",
                                    tint = Color(0xFFFAF6F0),
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminPendingCommunityPhotosCard(
    pendingPhotos: List<PendingPhotoDto>,
    photosBaseUrl: String,
    busyIds: Set<Int>,
    enabled: Boolean,
    onZoomPhoto: (String) -> Unit,
    onApprove: (PendingPhotoDto) -> Unit,
    onReject: (PendingPhotoDto) -> Unit,
) {
    val palette = lahmPalette
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.accent.copy(alpha = 0.45f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            EditorialKicker(
                text = "PENDING COMMUNITY PHOTOS (${pendingPhotos.size})",
            )

            pendingPhotos.forEachIndexed { index, photo ->
                if (index > 0) {
                    LahmDivider()
                }
                val photoUrl = photo.photoUrl(photosBaseUrl)
                val busy = photo.id in busyIds
                val submitterText = when {
                    !photo.submittedByDisplayName.isNullOrBlank() -> "From ${photo.submittedByDisplayName!!.trim()}"
                    photo.hasSubmitter -> "Signed-in explorer"
                    else -> "Anonymous upload"
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.surfaceSecondary)
                            .border(1.dp, palette.borderSubtle, RoundedCornerShape(10.dp))
                            .clickable { onZoomPhoto(photoUrl) },
                    ) {
                        AsyncImage(
                            model = photoUrl,
                            contentDescription = "Pending community photo",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(3.dp)
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(Color(0xB317120D)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.OpenInFull,
                                contentDescription = "Zoom photo",
                                tint = Color(0xFFFAF6F0),
                                modifier = Modifier.size(11.dp),
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = submitterText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Surface(
                                onClick = { onApprove(photo) },
                                enabled = enabled && !busy,
                                shape = CircleShape,
                                color = palette.goGreen,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = if (busy) "..." else "Approve",
                                    color = palette.onGoGreen,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                )
                            }
                            Surface(
                                onClick = { onReject(photo) },
                                enabled = enabled && !busy,
                                shape = CircleShape,
                                color = palette.alert.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, palette.alert.copy(alpha = 0.35f)),
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = "Reject",
                                    color = palette.alert,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                )
                            }
                        }
                    }
                }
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
private fun AdminWarningsCard(
    priorRejections: List<PriorRejectionMatchDto>,
    onInspect: (PriorRejectionMatchDto) -> Unit,
    hasNoPhoto: Boolean,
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
    val warningCount = (if (hasNoPhoto) 1 else 0) + candidates.size + priorRejections.size

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(TestIds.ADMIN_WARNINGS_CARD),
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
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "WARNINGS",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.1.sp,
                    color = accentColor,
                )
                Surface(
                    shape = CircleShape,
                    color = accentColor.copy(alpha = 0.18f),
                ) {
                    Text(
                        text = warningCount.toString(),
                        color = accentColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp),
                    )
                }
            }

            if (priorRejections.isNotEmpty()) {
                Column(Modifier.fillMaxWidth().testTag(TestIds.ADMIN_PRIOR_REJECTIONS_WARNING)) {
                    Text("Previously rejected nearby", fontWeight = FontWeight.Bold, color = palette.textPrimary)
                    priorRejections.forEach { match ->
                        Column(Modifier.fillMaxWidth().clickable { onInspect(match) }.padding(vertical = 8.dp)) {
                            Text("${match.name} →", color = palette.primary, fontWeight = FontWeight.SemiBold)
                            Text("${match.distanceMeters.toInt()} m · ${match.matchReason}", color = palette.textSecondary)
                            match.rejectionReason?.let { Text(it, color = palette.textPrimary) }
                        }
                    }
                }
            }
            if (hasNoPhoto) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ImageNotSupported,
                        contentDescription = null,
                        tint = palette.warning,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "No photo attached",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                    )
                }
            }

            if (hasNoPhoto && candidates.isNotEmpty()) {
                LahmDivider()
            }

            if (candidates.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(TestIds.ADMIN_DUPLICATE_CARD),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "${candidates.size} nearby approved ${if (candidates.size == 1) "marker" else "markers"}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary,
                    )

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
    }
}

package com.austinwebre.lahistoricalmarkers.android.components

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.austinwebre.lahistoricalmarkers.android.theme.lahmPalette
import com.austinwebre.lahistoricalmarkers.domain.TestIds
import com.austinwebre.lahistoricalmarkers.model.DraftMarker
import com.austinwebre.lahistoricalmarkers.model.DraftPhoto
import com.austinwebre.lahistoricalmarkers.network.MarkersApiClient
import com.austinwebre.lahistoricalmarkers.photos.PhotoUploadManager
import com.austinwebre.lahistoricalmarkers.photos.PhotoUploadStatus
import com.austinwebre.lahistoricalmarkers.photos.UploadPhotoItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

const val MAX_UPLOAD_PHOTOS = PhotoUploadManager.MAX_PHOTOS

data class DraftPhotoSnapshot(
    val photos: List<DraftPhoto>,
    val failedCount: Int,
)

@Stable
class PhotoSelectionManager(
    private val context: Context,
    private val api: MarkersApiClient,
    maxPhotos: Int = MAX_UPLOAD_PHOTOS,
) {
    val maxPhotos: Int = maxPhotos.coerceIn(1, MAX_UPLOAD_PHOTOS)

    private val sharedManager = PhotoUploadManager(
        api = api,
        workerDispatcher = Dispatchers.IO,
    )

    private val localUris = mutableStateMapOf<String, Uri>()
    private val persistedFileNames = mutableMapOf<String, String>()
    private val draftPreservedGuids = mutableSetOf<String>()
    private val deferredDeleteGuids = mutableListOf<String>()
    var preserveSessionOnClose: Boolean = false

    val photosFlow = sharedManager.photos

    val uploadedGuids: List<String>
        get() = sharedManager.uploadedGuids

    val isAnyUploading: Boolean
        get() = sharedManager.isAnyUploading

    val hasFailedUploads: Boolean
        get() = photosFlow.value.any { it.status == PhotoUploadStatus.ERROR }

    val remainingSlots: Int
        get() = (maxPhotos - photosFlow.value.size)
            .coerceAtLeast(0)
            .coerceAtMost(sharedManager.remainingSlots)

    fun uriFor(item: UploadPhotoItem): Uri? =
        localUris[item.id] ?: runCatching { Uri.parse(item.localIdentifier) }.getOrNull()

    fun addUris(uris: List<Uri>) {
        val slots = remainingSlots
        if (slots <= 0) return
        val appContext = context.applicationContext
        uris.take(slots).forEach { uri ->
            val id = UUID.randomUUID().toString()
            localUris[id] = uri
            sharedManager.addPhoto(
                id = id,
                localIdentifier = uri.toString(),
                rawBytesProvider = {
                    if (uri.scheme == "file") {
                        File(uri.path ?: error("Missing file path")).readBytes()
                    } else {
                        appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: error("Unable to open image stream for $uri")
                    }
                },
            )
        }
    }

    fun retryPhoto(photo: UploadPhotoItem) {
        sharedManager.retryPhoto(photo.id)
    }

    fun retryAllFailed() {
        photosFlow.value
            .filter { it.status == PhotoUploadStatus.ERROR }
            .forEach { sharedManager.retryPhoto(it.id) }
    }

    fun deletePhoto(photo: UploadPhotoItem) {
        val guid = photo.guid?.trim()
        localUris.remove(photo.id)
        persistedFileNames.remove(photo.id)
        if (!guid.isNullOrEmpty() && guid in draftPreservedGuids) {
            // Defer remote deletion until Save Draft or Submit so Discard never breaks
            // a photo still referenced by the saved draft.
            if (guid !in deferredDeleteGuids) {
                deferredDeleteGuids.add(guid)
            }
            sharedManager.deletePhoto(photo.id, deleteRemote = false)
        } else {
            sharedManager.deletePhoto(photo.id, deleteRemote = true)
        }
    }

    /**
     * Hands over finished uploads in picked order, stopping at the first unfinished one.
     * The caller then owns remote cleanup.
     */
    fun takeFinishedUploads(): List<String> {
        val finished = photosFlow.value.takeWhile { it.status == PhotoUploadStatus.UPLOADED && it.guid != null }
        finished.forEach { photo ->
            localUris.remove(photo.id)
            persistedFileNames.remove(photo.id)
            sharedManager.deletePhoto(photo.id, deleteRemote = false)
        }
        return finished.mapNotNull { it.guid }
    }

    fun flushDeferredRemoteDeletes() {
        val remaining = uploadedGuids.toSet()
        val toDelete = deferredDeleteGuids.filter { it.isNotBlank() && it !in remaining }
        deferredDeleteGuids.clear()
        draftPreservedGuids.clear()
        draftPreservedGuids.addAll(remaining)
        if (toDelete.isEmpty()) return
        val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        cleanupScope.launch {
            toDelete.forEach { guid -> runCatching { api.deletePhoto(guid) } }
        }
    }

    fun discardSession() {
        preserveSessionOnClose = true
        deferredDeleteGuids.clear()
        val orphanGuids = uploadedGuids.filter { it !in draftPreservedGuids }
        sharedManager.clear()
        localUris.clear()
        persistedFileNames.clear()
        if (orphanGuids.isEmpty()) return
        val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        cleanupScope.launch {
            orphanGuids.forEach { guid -> runCatching { api.deletePhoto(guid) } }
        }
    }

    fun snapshotDraftPhotos(): DraftPhotoSnapshot {
        val result = mutableListOf<DraftPhoto>()
        var failedCount = 0
        for (item in photosFlow.value) {
            val existingFile = persistedFileNames[item.id]
            val fileName = if (!existingFile.isNullOrBlank()) {
                existingFile
            } else {
                val uri = uriFor(item)
                if (uri == null) {
                    failedCount++
                    continue
                }
                val copied = DraftPhotoStorage.copyFromUri(context, uri, item.id)
                if (copied == null) {
                    failedCount++
                    continue
                }
                persistedFileNames[item.id] = copied
                copied
            }
            result.add(
                DraftPhoto(
                    id = item.id,
                    localFileName = fileName,
                    uploadedGuid = item.guid,
                ),
            )
        }
        return DraftPhotoSnapshot(photos = result, failedCount = failedCount)
    }

    fun restoreFromDraft(draft: DraftMarker) {
        sharedManager.clear()
        localUris.clear()
        persistedFileNames.clear()
        deferredDeleteGuids.clear()
        draftPreservedGuids.clear()
        draft.photos
            .mapNotNull { it.uploadedGuid?.trim() }
            .filter { it.isNotEmpty() }
            .forEach { draftPreservedGuids.add(it) }
        val appContext = context.applicationContext

        for (draftPhoto in draft.photos) {
            val file = DraftPhotoStorage.fileFor(appContext, draftPhoto.localFileName)
            val fileUri = if (file.exists()) Uri.fromFile(file) else null
            if (fileUri != null) {
                localUris[draftPhoto.id] = fileUri
            }
            persistedFileNames[draftPhoto.id] = draftPhoto.localFileName

            val guid = draftPhoto.uploadedGuid?.trim()
            if (!guid.isNullOrEmpty()) {
                sharedManager.addPreUploadedPhoto(
                    id = draftPhoto.id,
                    localIdentifier = fileUri?.toString() ?: draftPhoto.localFileName,
                    guid = guid,
                )
            } else if (file.exists()) {
                sharedManager.addPhoto(
                    id = draftPhoto.id,
                    localIdentifier = fileUri.toString(),
                    rawBytesProvider = { file.readBytes() },
                )
            }
        }
    }

    fun close() {
        if (!preserveSessionOnClose) {
            val orphanGuids = uploadedGuids.filter { it !in draftPreservedGuids }
            if (orphanGuids.isNotEmpty()) {
                val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                cleanupScope.launch {
                    orphanGuids.forEach { guid -> runCatching { api.deletePhoto(guid) } }
                }
            }
        }
        sharedManager.close()
    }
}

internal fun createTempCameraUri(context: Context): Uri {
    val dir = File(context.cacheDir, "camera_photos").apply { mkdirs() }
    val file = File(dir, "marker_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        file,
    )
}

internal class PhotoPickerActions(
    val takePhoto: () -> Unit,
    val chooseFromLibrary: () -> Unit,
)

@Composable
internal fun rememberPhotoPickerActions(
    remainingSlots: Int,
    onSelected: (List<Uri>) -> Unit,
): PhotoPickerActions {
    val context = LocalContext.current
    var pendingCameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(remainingSlots.coerceAtLeast(2)),
    ) { uris ->
        if (uris.isNotEmpty()) {
            onSelected(uris)
        }
    }

    val singleGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            onSelected(listOf(uri))
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (uri != null && success) {
            onSelected(listOf(uri))
        } else if (uri != null) {
            context.contentResolver.delete(uri, null, null)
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
        if (granted) {
            launchCamera()
        }
    }

    return PhotoPickerActions(
        takePhoto = {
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
        chooseFromLibrary = {
            val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            if (remainingSlots <= 1) {
                singleGalleryLauncher.launch(request)
            } else {
                galleryLauncher.launch(request)
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ImagePreviewPicker(
    manager: PhotoSelectionManager,
    disabled: Boolean = false,
    buttonLabel: String = "Add Images",
    modifier: Modifier = Modifier,
    retainedPhotoCount: Int = 0,
    testTag: String = TestIds.ADD_IMAGES_BUTTON,
    leadingTiles: (@Composable () -> Unit)? = null,
) {
    val palette = lahmPalette
    val photos by manager.photosFlow.collectAsState()
    var showSourceChooser by remember { mutableStateOf(false) }
    val available = (manager.maxPhotos - photos.size - retainedPhotoCount).coerceAtLeast(0)
    val picker = rememberPhotoPickerActions(available) { manager.addUris(it.take(available)) }
    var photoToRetry by remember { mutableStateOf<UploadPhotoItem?>(null) }
    var photoToDelete by remember { mutableStateOf<UploadPhotoItem?>(null) }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (photos.isNotEmpty() || leadingTiles != null) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                leadingTiles?.invoke()
                photos.forEach { photo ->
                    val uri = manager.uriFor(photo)
                    if (uri != null) {
                        PhotoUploadThumbnail(
                            photo = photo,
                            localUri = uri,
                            onErrorClick = { photoToRetry = photo },
                            onDeleteClick = { photoToDelete = photo },
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
        ) {
            LahmButton(
                text = buttonLabel,
                color = palette.tonalButtonBg,
                contentColor = palette.tonalButtonText,
                enabled = !disabled && available > 0,
                onClick = { showSourceChooser = true },
                modifier = Modifier.testTag(testTag),
            )
        }
    }

    if (showSourceChooser) {
        AlertDialog(
            onDismissRequest = { showSourceChooser = false },
            containerColor = palette.surface,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = {
                Text(
                    text = buttonLabel,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = { Text("Choose how you would like to add photos of this marker.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSourceChooser = false
                        picker.chooseFromLibrary()
                    },
                ) {
                    Text("Choose from Library", color = palette.primary, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            showSourceChooser = false
                            picker.takePhoto()
                        },
                    ) {
                        Text("Take Photo", color = palette.primary, fontWeight = FontWeight.SemiBold)
                    }
                    TextButton(onClick = { showSourceChooser = false }) {
                        Text("Cancel", color = palette.textSecondary)
                    }
                }
            },
        )
    }

    photoToRetry?.let { photo ->
        AlertDialog(
            onDismissRequest = { photoToRetry = null },
            containerColor = palette.surface,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = {
                Text(
                    text = "Photo Upload Issue",
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = { Text("We were unable to successfully upload your photo. Would you like to try again?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        photoToRetry = null
                        manager.retryPhoto(photo)
                    },
                ) {
                    Text("Retry", color = palette.primary, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { photoToRetry = null }) {
                    Text("Cancel", color = palette.textSecondary)
                }
            },
        )
    }

    photoToDelete?.let { photo ->
        AlertDialog(
            onDismissRequest = { photoToDelete = null },
            containerColor = palette.surface,
            titleContentColor = palette.textPrimary,
            textContentColor = palette.textSecondary,
            title = {
                Text(
                    text = "Remove Photo",
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = { Text("Are you sure you would like to delete this photo?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        photoToDelete = null
                        manager.deletePhoto(photo)
                    },
                ) {
                    Text("Delete", color = palette.alert, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { photoToDelete = null }) {
                    Text("Cancel", color = palette.textSecondary)
                }
            },
        )
    }
}

@Composable
private fun PhotoUploadThumbnail(
    photo: UploadPhotoItem,
    localUri: Uri,
    onErrorClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    val palette = lahmPalette
    Box(
        modifier = Modifier
            .size(140.dp)
            .padding(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.surfaceSecondary),
        ) {
            ImagePreviewBox(
                model = localUri,
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (photo.status == PhotoUploadStatus.UPLOADING) {
            val animatedProgress by animateFloatAsState(
                targetValue = photo.progress.coerceIn(0.14f, 1f),
                label = "photoUploadProgress",
            )
            val infiniteTransition = rememberInfiniteTransition(label = "uploadShimmer")
            val shimmerX by infiniteTransition.animateFloat(
                initialValue = -100f,
                targetValue = 280f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1050, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "uploadShimmerX",
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.32f)),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .width(108.dp)
                        .height(22.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.Black.copy(alpha = 0.68f))
                        .border(BorderStroke(0.8.dp, Color.White.copy(alpha = 0.24f)), RoundedCornerShape(999.dp))
                        .padding(horizontal = 7.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.28f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(animatedProgress)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(
                                            palette.plaqueBrass,
                                            Color(0xFFFFF3DC),
                                            palette.plaqueBrass,
                                        ),
                                        start = Offset(shimmerX - 55f, 0f),
                                        end = Offset(shimmerX + 55f, 0f),
                                    ),
                                ),
                        )
                    }
                }
            }
        }

        if (photo.status == PhotoUploadStatus.UPLOADED) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .clip(CircleShape)
                    .background(palette.surface),
            ) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Uploaded",
                    tint = palette.goGreen,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        if (photo.status == PhotoUploadStatus.ERROR) {
            IconBadge(
                kind = IconBadgeKind.WARNING,
                onClick = onErrorClick,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(x = (-8).dp, y = (-8).dp),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.alert.copy(alpha = 0.92f))
                    .clickable(onClick = onErrorClick)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "Failed · Retry",
                    color = Color(0xFFFAF6F0),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        IconBadge(
            kind = IconBadgeKind.TRASH,
            onClick = onDeleteClick,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 8.dp, y = (-8).dp),
        )
    }
}

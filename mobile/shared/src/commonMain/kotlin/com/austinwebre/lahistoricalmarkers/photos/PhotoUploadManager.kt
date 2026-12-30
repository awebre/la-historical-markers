package com.austinwebre.lahistoricalmarkers.photos

import com.austinwebre.lahistoricalmarkers.network.MarkersApiClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class PhotoUploadStatus {
    UPLOADING,
    UPLOADED,
    ERROR,
}

data class UploadPhotoItem(
    val id: String,
    val localIdentifier: String,
    val guid: String? = null,
    val status: PhotoUploadStatus = PhotoUploadStatus.UPLOADING,
    val progress: Float = 0.08f,
)

/**
 * Shared cross-platform photo upload manager.
 *
 * Handles slot limits, off-main-thread PNG normalization (including orientation baking),
 * uploading, retry, and server-side cleanup on deletion.
 */
class PhotoUploadManager(
    private val api: MarkersApiClient,
    private val normalizer: (ByteArray) -> ByteArray = { normalizeImageToPng(it) },
    private val workerDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + workerDispatcher),
) {
    constructor(api: MarkersApiClient) : this(
        api = api,
        normalizer = { normalizeImageToPng(it) },
    )

    companion object {
        const val MAX_PHOTOS = 10
    }

    private data class InternalEntry(
        val item: UploadPhotoItem,
        val rawProvider: (() -> ByteArray)?,
        val job: Job? = null,
    )

    private val entries = MutableStateFlow<List<InternalEntry>>(emptyList())
    private val _photos = MutableStateFlow<List<UploadPhotoItem>>(emptyList())
    val photos: StateFlow<List<UploadPhotoItem>> = _photos.asStateFlow()

    val remainingSlots: Int
        get() = (MAX_PHOTOS - _photos.value.size).coerceAtLeast(0)

    val isAnyUploading: Boolean
        get() = _photos.value.any { it.status == PhotoUploadStatus.UPLOADING }

    val uploadedGuids: List<String>
        get() = _photos.value.mapNotNull { it.guid }

    fun addPhoto(
        id: String,
        localIdentifier: String,
        rawBytesProvider: () -> ByteArray,
    ) {
        var added = false
        entries.update { current ->
            if (current.size >= MAX_PHOTOS || current.any { it.item.id == id }) {
                added = false
                current
            } else {
                added = true
                current + InternalEntry(
                    item = UploadPhotoItem(
                        id = id,
                        localIdentifier = localIdentifier,
                        status = PhotoUploadStatus.UPLOADING,
                    ),
                    rawProvider = rawBytesProvider,
                )
            }
        }
        if (added) {
            publishPhotos()
            startUploadJob(id, rawBytesProvider)
        }
    }

    fun addPreUploadedPhoto(
        id: String,
        localIdentifier: String,
        guid: String,
    ) {
        val cleanGuid = guid.trim()
        if (cleanGuid.isEmpty()) return
        var added = false
        entries.update { current ->
            if (current.size >= MAX_PHOTOS || current.any { it.item.id == id }) {
                added = false
                current
            } else {
                added = true
                current + InternalEntry(
                    item = UploadPhotoItem(
                        id = id,
                        localIdentifier = localIdentifier,
                        guid = cleanGuid,
                        status = PhotoUploadStatus.UPLOADED,
                        progress = 1f,
                    ),
                    rawProvider = null,
                    job = null,
                )
            }
        }
        if (added) {
            publishPhotos()
        }
    }

    fun retryPhoto(id: String) {
        var providerToRetry: (() -> ByteArray)? = null
        var previousJob: Job? = null
        entries.update { current ->
            val idx = current.indexOfFirst { it.item.id == id }
            if (idx < 0) {
                providerToRetry = null
                previousJob = null
                current
            } else {
                val existing = current[idx]
                val provider = existing.rawProvider
                if (provider == null) {
                    providerToRetry = null
                    previousJob = null
                    current
                } else {
                    providerToRetry = provider
                    previousJob = existing.job
                    current.toMutableList().apply {
                        this[idx] = existing.copy(
                            item = existing.item.copy(
                                status = PhotoUploadStatus.UPLOADING,
                                progress = 0.08f,
                            ),
                            job = null,
                        )
                    }
                }
            }
        }
        previousJob?.cancel()
        val provider = providerToRetry ?: return
        publishPhotos()
        startUploadJob(id, provider)
    }

    fun deletePhoto(id: String, deleteRemote: Boolean = true) {
        var removedEntry: InternalEntry? = null
        entries.update { current ->
            removedEntry = current.firstOrNull { it.item.id == id }
            current.filterNot { it.item.id == id }
        }
        val removed = removedEntry ?: return
        removed.job?.cancel()
        publishPhotos()
        val guid = removed.item.guid
        if (deleteRemote && !guid.isNullOrBlank()) {
            scope.launch(workerDispatcher) {
                runCatching { api.deletePhoto(guid) }
            }
        }
    }

    /**
     * Cancels all in-flight uploads, clears the photo list, and deletes remote blobs
     * uploaded during this session EXCEPT any GUIDs in [preserveGuids] (e.g. photos still
     * referenced by an existing saved draft when the user discards edits).
     */
    fun discardSession(preserveGuids: Set<String> = emptySet()) {
        var oldEntries: List<InternalEntry> = emptyList()
        entries.update { current ->
            oldEntries = current
            emptyList()
        }
        oldEntries.forEach { it.job?.cancel() }
        publishPhotos()
        val guidsToDelete = oldEntries
            .mapNotNull { it.item.guid?.trim() }
            .filter { it.isNotEmpty() && it !in preserveGuids }
        if (guidsToDelete.isNotEmpty()) {
            scope.launch(workerDispatcher) {
                guidsToDelete.forEach { guid ->
                    runCatching { api.deletePhoto(guid) }
                }
            }
        }
    }

    fun clear() {
        var oldEntries: List<InternalEntry> = emptyList()
        entries.update { current ->
            oldEntries = current
            emptyList()
        }
        oldEntries.forEach { it.job?.cancel() }
        publishPhotos()
    }

    fun close() {
        scope.cancel()
    }

    private fun publishPhotos() {
        _photos.value = entries.value.map { it.item }
    }

    private fun updateProgress(id: String, progress: Float) {
        val clamped = progress.coerceIn(0f, 1f)
        var changed = false
        entries.update { current ->
            val idx = current.indexOfFirst { it.item.id == id }
            if (idx < 0 || current[idx].item.status != PhotoUploadStatus.UPLOADING) {
                changed = false
                current
            } else {
                val prev = current[idx].item.progress
                if (clamped - prev < 0.02f && clamped < 0.92f) {
                    changed = false
                    current
                } else {
                    changed = true
                    current.toMutableList().apply {
                        this[idx] = this[idx].copy(
                            item = this[idx].item.copy(progress = clamped),
                        )
                    }
                }
            }
        }
        if (changed) {
            publishPhotos()
        }
    }

    private fun startUploadJob(id: String, rawBytesProvider: () -> ByteArray) {
        val job = scope.launch(workerDispatcher) {
            try {
                updateProgress(id, 0.12f)
                val pngBytes = normalizer(rawBytesProvider())
                updateProgress(id, 0.22f)
                val guid = api.uploadPhoto(
                    pngBytes = pngBytes,
                    fileName = "${id.lowercase()}.png",
                ) { uploadFraction ->
                    // Map network stream progress into 0.22..0.92 (leaving 0.92..1.0 for server optimization/save)
                    updateProgress(id, 0.22f + uploadFraction * 0.70f)
                }
                var stillPresent = false
                entries.update { current ->
                    val idx = current.indexOfFirst { it.item.id == id }
                    if (idx < 0) {
                        stillPresent = false
                        current
                    } else {
                        stillPresent = true
                        current.toMutableList().apply {
                            this[idx] = this[idx].copy(
                                item = this[idx].item.copy(
                                    guid = guid,
                                    status = PhotoUploadStatus.UPLOADED,
                                    progress = 1f,
                                ),
                                rawProvider = null,
                                job = null,
                            )
                        }
                    }
                }
                if (stillPresent) {
                    publishPhotos()
                } else {
                    // Photo was deleted while upload was in flight; clean up remote blob.
                    runCatching { api.deletePhoto(guid) }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                entries.update { current ->
                    val idx = current.indexOfFirst { it.item.id == id }
                    if (idx < 0) {
                        current
                    } else {
                        current.toMutableList().apply {
                            this[idx] = this[idx].copy(
                                item = this[idx].item.copy(
                                    status = PhotoUploadStatus.ERROR,
                                    progress = 0f,
                                ),
                                job = null,
                            )
                        }
                    }
                }
                publishPhotos()
            }
        }

        var attached = false
        entries.update { current ->
            val idx = current.indexOfFirst { it.item.id == id }
            if (idx < 0) {
                attached = false
                current
            } else {
                attached = true
                current.toMutableList().apply {
                    this[idx] = this[idx].copy(job = job)
                }
            }
        }
        if (!attached) {
            job.cancel()
        }
    }
}

package com.austinwebre.lahistoricalmarkers.photos

import com.austinwebre.lahistoricalmarkers.config.AppConfig
import com.austinwebre.lahistoricalmarkers.network.MarkersApiClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PhotoUploadManagerTest {
    private val config = AppConfig(
        apiUrl = "http://localhost:5295",
        photosUrl = "http://localhost:10000/devstoreaccount1/marker-photos",
    )

    private suspend fun awaitCondition(timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        withTimeout(timeoutMs) {
            while (!predicate()) {
                delay(10)
            }
        }
    }

    @Test
    fun uploadsNormalizesRetriesAndDeletesPhotos() = runBlocking {
        var uploadAttempts = 0
        val deletedGuids = mutableListOf<String>()
        var normalizerCalls = 0

        val engine = MockEngine { request ->
            when {
                request.method == HttpMethod.Post && request.url.encodedPath == "/api/marker-photos" -> {
                    uploadAttempts++
                    if (uploadAttempts == 1) {
                        respond(content = "Temporary error", status = HttpStatusCode.InternalServerError)
                    } else {
                        respond(
                            content = """{"photoGuid":"guid-1234"}""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                        )
                    }
                }
                request.method == HttpMethod.Delete && request.url.encodedPath.startsWith("/api/marker-photos/") -> {
                    deletedGuids.add(request.url.encodedPath.removePrefix("/api/marker-photos/"))
                    respond(content = "", status = HttpStatusCode.OK)
                }
                else -> respond(content = "", status = HttpStatusCode.NotFound)
            }
        }

        val api = MarkersApiClient(config, engine, getRetryDelayMillis = 0L)
        val manager = PhotoUploadManager(
            api = api,
            normalizer = { bytes ->
                normalizerCalls++
                bytes
            },
            workerDispatcher = Dispatchers.Default,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        )

        try {
            manager.addPhoto(id = "p1", localIdentifier = "uri://1") { byteArrayOf(1, 2, 3) }
            awaitCondition { manager.photos.value.firstOrNull()?.status == PhotoUploadStatus.ERROR }

            assertEquals(1, normalizerCalls)
            assertEquals(1, manager.photos.value.size)
            assertEquals(PhotoUploadStatus.ERROR, manager.photos.value.first().status)
            assertTrue(manager.uploadedGuids.isEmpty())

            manager.retryPhoto("p1")
            awaitCondition { manager.photos.value.firstOrNull()?.status == PhotoUploadStatus.UPLOADED }

            assertEquals(2, normalizerCalls)
            assertEquals(PhotoUploadStatus.UPLOADED, manager.photos.value.first().status)
            assertEquals(listOf("guid-1234"), manager.uploadedGuids)
            assertFalse(manager.isAnyUploading)

            manager.deletePhoto("p1")
            awaitCondition { deletedGuids.isNotEmpty() }

            assertTrue(manager.photos.value.isEmpty())
            assertEquals(listOf("guid-1234"), deletedGuids)
        } finally {
            manager.close()
        }
    }

    @Test
    fun enforcesMaxPhotoSlotLimit() = runBlocking {
        val engine = MockEngine { _ ->
            respond(
                content = """{"photoGuid":"guid-ok"}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }
        val api = MarkersApiClient(config, engine, getRetryDelayMillis = 0L)
        val manager = PhotoUploadManager(
            api = api,
            normalizer = { it },
            workerDispatcher = Dispatchers.Default,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        )

        try {
            repeat(PhotoUploadManager.MAX_PHOTOS + 3) { i ->
                manager.addPhoto(id = "p$i", localIdentifier = "uri://$i") { byteArrayOf(i.toByte()) }
            }
            assertEquals(PhotoUploadManager.MAX_PHOTOS, manager.photos.value.size)
            assertEquals(0, manager.remainingSlots)

            awaitCondition { manager.photos.value.all { it.status == PhotoUploadStatus.UPLOADED } }
            assertEquals(PhotoUploadManager.MAX_PHOTOS, manager.uploadedGuids.size)
        } finally {
            manager.close()
        }
    }

    @Test
    fun restoresPreUploadedPhotosWithoutReuploading() = runBlocking {
        var uploadCalls = 0
        val engine = MockEngine { _ ->
            uploadCalls++
            respond(content = "", status = HttpStatusCode.InternalServerError)
        }
        val api = MarkersApiClient(config, engine, getRetryDelayMillis = 0L)
        val manager = PhotoUploadManager(
            api = api,
            normalizer = { it },
            workerDispatcher = Dispatchers.Default,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        )

        try {
            manager.addPreUploadedPhoto(
                id = "p-existing",
                localIdentifier = "file:///draft/p-existing.jpg",
                guid = "existing-guid-99",
            )
            assertEquals(0, uploadCalls)
            assertEquals(1, manager.photos.value.size)
            assertEquals(PhotoUploadStatus.UPLOADED, manager.photos.value.first().status)
            assertEquals(listOf("existing-guid-99"), manager.uploadedGuids)
            assertFalse(manager.isAnyUploading)
        } finally {
            manager.close()
        }
    }

    @Test
    fun deferredDeleteAndDiscardPreserveDraftGuids() = runBlocking {
        val deletedGuids = mutableListOf<String>()
        var uploadCounter = 0

        val engine = MockEngine { request ->
            when {
                request.method == HttpMethod.Post && request.url.encodedPath == "/api/marker-photos" -> {
                    uploadCounter++
                    respond(
                        content = """{"photoGuid":"new-guid-$uploadCounter"}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
                request.method == HttpMethod.Delete && request.url.encodedPath.startsWith("/api/marker-photos/") -> {
                    deletedGuids.add(request.url.encodedPath.removePrefix("/api/marker-photos/"))
                    respond(content = "", status = HttpStatusCode.OK)
                }
                else -> respond(content = "", status = HttpStatusCode.NotFound)
            }
        }

        val api = MarkersApiClient(config, engine, getRetryDelayMillis = 0L)
        val manager = PhotoUploadManager(
            api = api,
            normalizer = { it },
            workerDispatcher = Dispatchers.Default,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        )

        try {
            manager.addPreUploadedPhoto(id = "draft-1", localIdentifier = "draft-1.img", guid = "draft-guid-1")
            manager.addPreUploadedPhoto(id = "draft-2", localIdentifier = "draft-2.img", guid = "draft-guid-2")
            manager.addPhoto(id = "fresh-1", localIdentifier = "uri://fresh") { byteArrayOf(7, 8, 9) }
            awaitCondition { manager.uploadedGuids.contains("new-guid-1") }

            // Removing draft-1 with deleteRemote = false must NOT delete its remote blob
            manager.deletePhoto("draft-1", deleteRemote = false)
            delay(50)
            assertTrue(deletedGuids.isEmpty())
            assertEquals(listOf("draft-guid-2", "new-guid-1"), manager.uploadedGuids)

            // Discarding the session while preserving draft GUIDs deletes ONLY newly uploaded blobs
            manager.discardSession(preserveGuids = setOf("draft-guid-1", "draft-guid-2"))
            awaitCondition { deletedGuids.contains("new-guid-1") }
            delay(50)
            assertEquals(listOf("new-guid-1"), deletedGuids)
            assertTrue(manager.photos.value.isEmpty())
        } finally {
            manager.close()
        }
    }
}

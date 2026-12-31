package com.austinwebre.lahistoricalmarkers.network

import com.austinwebre.lahistoricalmarkers.config.AppConfig
import com.austinwebre.lahistoricalmarkers.model.AddMarkerPhotosRequestDto
import com.austinwebre.lahistoricalmarkers.model.AddMarkerPhotosResponseDto
import com.austinwebre.lahistoricalmarkers.model.EditMarkerOutcome
import com.austinwebre.lahistoricalmarkers.model.EditMarkerRequestDto
import com.austinwebre.lahistoricalmarkers.model.FeedbackRequestDto
import com.austinwebre.lahistoricalmarkers.model.MarkerDto
import com.austinwebre.lahistoricalmarkers.model.MarkerType
import com.austinwebre.lahistoricalmarkers.model.PendingSubmissionDto
import com.austinwebre.lahistoricalmarkers.model.PostPhotoResponseDto
import com.austinwebre.lahistoricalmarkers.model.RegionDto
import com.austinwebre.lahistoricalmarkers.model.ReportMarkerRequestDto
import com.austinwebre.lahistoricalmarkers.model.SubmitMarkerRequestDto
import com.austinwebre.lahistoricalmarkers.model.UserLocationDto
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.onUpload
import io.ktor.client.plugins.timeout
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class MarkersApiClient(
    private val config: AppConfig,
    engine: HttpClientEngine? = null,
    private val getRetryDelayMillis: Long = 500L,
) {
    companion object {
        const val CONNECT_TIMEOUT_MILLIS = 30_000L
        const val REQUEST_TIMEOUT_MILLIS = 60_000L
        const val SOCKET_TIMEOUT_MILLIS = 60_000L
    }

    private val json: Json = sharedApiJson

    private val client: HttpClient = createApiHttpClient(engine, json)

    internal val httpClient: HttpClient
        get() = client

    private val apiBaseUrl: String
        get() = resolveApiBaseUrl(config.apiUrl)

    private suspend fun <T> executeGetWithRetry(block: suspend () -> T): T {
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: ApiException) {
                val isTransient = e.statusCode >= 500 || e.statusCode == 408 || e.statusCode == 429
                if (!isTransient || attempt >= 1) throw e
            } catch (e: Exception) {
                if (attempt >= 1) throw e
            }
            attempt++
            if (getRetryDelayMillis > 0L) {
                delay(getRetryDelayMillis)
            }
        }
    }

    @Throws(Throwable::class)
    suspend fun getMarkersByRegion(
        region: RegionDto,
        userLocation: UserLocationDto?,
        typeFilters: List<MarkerType>,
    ): List<MarkerDto> = executeGetWithRetry {
        val response = client.get("$apiBaseUrl/markers") {
            parameter("region", json.encodeToString(region))
            if (userLocation != null) {
                parameter("userLocation", json.encodeToString(userLocation))
            }
            if (typeFilters.isNotEmpty()) {
                parameter("typeFilters", json.encodeToString(typeFilters.map { it.rawValue }))
            }
        }
        if (!response.status.isSuccess()) {
            throw ApiException(response.status.value, "Failed to load markers by region")
        }
        response.body()
    }

    @Throws(Throwable::class)
    suspend fun searchMarkers(
        search: String,
        userLocation: UserLocationDto?,
    ): List<MarkerDto> = executeGetWithRetry {
        val encodedSearch = search.encodeURLPathPart()
        val response = client.get("$apiBaseUrl/markers/search/$encodedSearch") {
            if (userLocation != null) {
                parameter("userLocation", json.encodeToString(userLocation))
            }
        }
        if (!response.status.isSuccess()) {
            throw ApiException(response.status.value, "Failed to search markers")
        }
        response.body()
    }

    @Throws(Throwable::class)
    suspend fun getMarkerById(id: Int): MarkerDto = getMarkerById(id, null)

    @Throws(Throwable::class)
    suspend fun getMarkerById(id: Int, otp: String?): MarkerDto = executeGetWithRetry {
        val response = client.get("$apiBaseUrl/markers/$id") {
            if (!otp.isNullOrBlank()) {
                parameter("otp", otp)
            }
        }
        if (!response.status.isSuccess()) {
            throw ApiException(response.status.value, "Failed to fetch marker $id")
        }
        response.body()
    }

    @Throws(Throwable::class)
    suspend fun submitMarker(
        request: SubmitMarkerRequestDto,
        accessToken: String? = null,
    ): PendingSubmissionDto {
        val response = client.post("$apiBaseUrl/markers") {
            if (!accessToken.isNullOrBlank()) {
                bearerAuth(accessToken)
            }
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(response.status.value, "Submission was not accepted")
        }
        return response.body()
    }

    @Throws(Throwable::class)
    suspend fun uploadPhoto(
        pngBytes: ByteArray,
        fileName: String = "photo.png",
        onProgress: ((Float) -> Unit)? = null,
    ): String {
        val response = client.submitFormWithBinaryData(
            url = "$apiBaseUrl/marker-photos",
            formData = formData {
                append(
                    key = "file",
                    value = pngBytes,
                    headers = Headers.build {
                        append(HttpHeaders.ContentType, "image/png")
                        append(HttpHeaders.ContentDisposition, "filename=\"$fileName\"")
                    },
                )
            },
        ) {
            timeout {
                requestTimeoutMillis = 120_000L
                socketTimeoutMillis = 120_000L
            }
            if (onProgress != null) {
                onUpload { bytesSentTotal, contentLength ->
                    val total = (contentLength ?: pngBytes.size.toLong()).coerceAtLeast(1L)
                    val fraction = (bytesSentTotal.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    onProgress(fraction)
                }
            }
        }
        if (!response.status.isSuccess()) {
            throw ApiException(response.status.value, "Photo upload failed")
        }
        return response.body<PostPhotoResponseDto>().photoGuid
    }

    @Throws(Throwable::class)
    suspend fun deletePhoto(photoGuid: String) {
        val response = client.delete("$apiBaseUrl/marker-photos/$photoGuid")
        if (!response.status.isSuccess()) {
            throw ApiException(response.status.value, "Failed to delete photo $photoGuid")
        }
    }

    @Throws(Throwable::class)
    suspend fun addPhotosToMarker(
        markerId: Int,
        photoGuids: List<String>,
        accessToken: String? = null,
    ): AddMarkerPhotosResponseDto {
        val response = client.post("$apiBaseUrl/markers/$markerId/photos") {
            if (!accessToken.isNullOrBlank()) {
                bearerAuth(accessToken)
            }
            contentType(ContentType.Application.Json)
            setBody(AddMarkerPhotosRequestDto(photoGuids = photoGuids))
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to attach photos to marker"),
            )
        }
        return response.body()
    }

    @Throws(Throwable::class)
    suspend fun reportMarker(markerId: Int, report: String) {
        val response = client.post("$apiBaseUrl/markers/report") {
            contentType(ContentType.Application.Json)
            setBody(ReportMarkerRequestDto(markerId = markerId, report = report))
        }
        if (!response.status.isSuccess()) {
            throw ApiException(response.status.value, "Failed to report marker")
        }
    }

    @Throws(Throwable::class)
    suspend fun submitFeedback(email: String?, feedback: String) {
        val response = client.post("$apiBaseUrl/feedback") {
            contentType(ContentType.Application.Json)
            setBody(FeedbackRequestDto(email = email, feedback = feedback))
        }
        if (!response.status.isSuccess()) {
            throw ApiException(response.status.value, "Failed to submit feedback")
        }
    }

    @Throws(Throwable::class)
    suspend fun editMarker(
        markerId: Int,
        otp: String,
        request: EditMarkerRequestDto,
    ): EditMarkerOutcome {
        return try {
            val response = client.put("$apiBaseUrl/markers/$markerId") {
                parameter("otp", otp)
                contentType(ContentType.Application.Json)
                setBody(request)
            }
            when {
                response.status.isSuccess() -> EditMarkerOutcome.Success
                response.status == HttpStatusCode.Unauthorized -> EditMarkerOutcome.Unauthorized
                else -> EditMarkerOutcome.Error("An error occurred. Please try again.")
            }
        } catch (_: Exception) {
            EditMarkerOutcome.Error("An error occurred. Please try again.")
        }
    }

    fun close() {
        client.close()
    }
}

class ApiException(
    val statusCode: Int,
    override val message: String,
) : Exception(message)

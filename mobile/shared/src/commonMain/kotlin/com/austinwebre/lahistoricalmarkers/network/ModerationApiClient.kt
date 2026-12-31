package com.austinwebre.lahistoricalmarkers.network

import com.austinwebre.lahistoricalmarkers.auth.AuthSessionManager
import com.austinwebre.lahistoricalmarkers.config.AppConfig
import com.austinwebre.lahistoricalmarkers.model.DismissDuplicatesRequestDto
import com.austinwebre.lahistoricalmarkers.model.DismissDuplicatesResponseDto
import com.austinwebre.lahistoricalmarkers.model.DuplicateAuditResponseDto
import com.austinwebre.lahistoricalmarkers.model.EditMarkerRequestDto
import com.austinwebre.lahistoricalmarkers.model.FeedbackItemDto
import com.austinwebre.lahistoricalmarkers.model.MarkerDto
import com.austinwebre.lahistoricalmarkers.model.MarkerDuplicateCheckRequestDto
import com.austinwebre.lahistoricalmarkers.model.MarkerDuplicateCheckResponseDto
import com.austinwebre.lahistoricalmarkers.model.MarkerReportDto
import com.austinwebre.lahistoricalmarkers.model.MergeMarkersRequestDto
import com.austinwebre.lahistoricalmarkers.model.PendingPhotoDto
import com.austinwebre.lahistoricalmarkers.model.PushTokenStatusDto
import com.austinwebre.lahistoricalmarkers.model.RegisterPushTokenRequestDto
import com.austinwebre.lahistoricalmarkers.model.PriorRejectionMatchDto
import com.austinwebre.lahistoricalmarkers.model.RejectMarkerRequestDto
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess

class ModerationApiClient internal constructor(
    private val config: AppConfig,
    private val tokenProvider: suspend (forceRefresh: Boolean, failedToken: String?) -> String,
    private val client: HttpClient,
    private val ownsClient: Boolean,
) {
    constructor(
        config: AppConfig,
        authSession: AuthSessionManager,
        engine: HttpClientEngine? = null,
    ) : this(
        config = config,
        tokenProvider = { forceRefresh, failedToken ->
            if (forceRefresh && failedToken != null) {
                authSession.refreshAccessTokenAfterUnauthorized(failedToken)
            } else {
                authSession.getValidAccessToken(forceRefresh = forceRefresh)
            }
        },
        client = createApiHttpClient(engine),
        ownsClient = true,
    )

    internal constructor(
        config: AppConfig,
        authSession: AuthSessionManager,
        client: HttpClient,
        ownsClient: Boolean,
    ) : this(
        config = config,
        tokenProvider = { forceRefresh, failedToken ->
            if (forceRefresh && failedToken != null) {
                authSession.refreshAccessTokenAfterUnauthorized(failedToken)
            } else {
                authSession.getValidAccessToken(forceRefresh = forceRefresh)
            }
        },
        client = client,
        ownsClient = ownsClient,
    )

    constructor(
        config: AppConfig,
        getValidAccessToken: suspend (forceRefresh: Boolean) -> String,
        engine: HttpClientEngine? = null,
    ) : this(
        config = config,
        tokenProvider = { forceRefresh, _ -> getValidAccessToken(forceRefresh) },
        client = createApiHttpClient(engine),
        ownsClient = true,
    )

    private val apiBaseUrl: String
        get() = resolveApiBaseUrl(config.apiUrl)

    private suspend fun <T> withAuthenticatedRequest(block: suspend (accessToken: String) -> T): T {
        val token = tokenProvider(false, null)
        return try {
            block(token)
        } catch (e: ApiException) {
            if (e.statusCode == HttpStatusCode.Unauthorized.value) {
                val refreshed = tokenProvider(true, token)
                block(refreshed)
            } else {
                throw e
            }
        }
    }

    @Throws(Throwable::class)
    suspend fun rejectMarker(accessToken: String, markerId: Int, moderatorNote: String? = null): MarkerDto {
        val response = client.post("$apiBaseUrl/moderation/markers/$markerId/reject") {
            bearerAuth(accessToken)
            contentType(ContentType.Application.Json)
            setBody(RejectMarkerRequestDto(moderatorNote))
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to reject marker"),
            )
        }
        return response.body()
    }

    @Throws(Throwable::class)
    suspend fun getRejectedMarkers(accessToken: String): List<MarkerDto> {
        val response = client.get("$apiBaseUrl/moderation/rejected") {
            bearerAuth(accessToken)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to load rejected markers"),
            )
        }
        return response.body()
    }

    @Throws(Throwable::class)
    suspend fun getPriorRejections(accessToken: String, markerId: Int): List<PriorRejectionMatchDto> {
        val response = client.get("$apiBaseUrl/moderation/markers/$markerId/prior-rejections") {
            bearerAuth(accessToken)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to load prior rejections"),
            )
        }
        return response.body()
    }

    @Throws(Throwable::class)
    suspend fun getPendingMarkers(): List<MarkerDto> = withAuthenticatedRequest { token ->
        val response = client.get("$apiBaseUrl/moderation/markers/pending") {
            bearerAuth(token)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to load pending markers"),
            )
        }
        response.body()
    }

    @Throws(Throwable::class)
    suspend fun getPendingPhotos(markerId: Int? = null): List<PendingPhotoDto> = withAuthenticatedRequest { token ->
        val response = client.get("$apiBaseUrl/moderation/photos/pending") {
            bearerAuth(token)
            if (markerId != null) {
                parameter("markerId", markerId)
            }
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to load pending photos"),
            )
        }
        response.body()
    }

    @Throws(Throwable::class)
    suspend fun approvePendingPhoto(photoId: Int) = withAuthenticatedRequest { token ->
        val response = client.post("$apiBaseUrl/moderation/photos/$photoId/approve") {
            bearerAuth(token)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to approve photo"),
            )
        }
    }

    @Throws(Throwable::class)
    suspend fun rejectPendingPhoto(
        photoId: Int,
        reason: String? = null,
    ) = withAuthenticatedRequest { token ->
        val response = client.delete("$apiBaseUrl/moderation/photos/$photoId") {
            bearerAuth(token)
            val clean = reason?.trim()?.takeIf { it.isNotEmpty() }
            if (clean != null) {
                parameter("reason", clean)
            }
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to reject photo"),
            )
        }
    }

    @Throws(Throwable::class)
    suspend fun editMarkerAsModerator(
        markerId: Int,
        request: EditMarkerRequestDto,
    ) = withAuthenticatedRequest { token ->
        val response = client.put("$apiBaseUrl/markers/$markerId") {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to update marker $markerId"),
            )
        }
    }

    @Throws(Throwable::class)
    suspend fun approveOrRejectMarkerAsModerator(
        markerId: Int,
        isApproved: Boolean,
    ): String = withAuthenticatedRequest { token ->
        val response = client.get("$apiBaseUrl/markers/$markerId/approval/$isApproved") {
            bearerAuth(token)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to update marker approval"),
            )
        }
        val raw = response.bodyAsText().trim()
        if (raw.startsWith("\"") && raw.endsWith("\"")) {
            runCatching { sharedApiJson.decodeFromString<String>(raw) }.getOrDefault(raw.trim('"'))
        } else {
            raw
        }
    }

    @Throws(Throwable::class)
    suspend fun getMarkerById(markerId: Int): MarkerDto = withAuthenticatedRequest { token ->
        val response = client.get("$apiBaseUrl/markers/$markerId") {
            bearerAuth(token)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to load marker $markerId"),
            )
        }
        response.body()
    }

    @Throws(Throwable::class)
    suspend fun deleteMarker(markerId: Int, reason: String? = null) = withAuthenticatedRequest { token ->
        val cleanReason = reason?.trim()?.takeIf { it.isNotEmpty() }
        val response = client.delete("$apiBaseUrl/moderation/markers/$markerId") {
            bearerAuth(token)
            if (cleanReason != null) {
                parameter("reason", cleanReason)
            }
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to delete marker $markerId"),
            )
        }
    }

    @Throws(Throwable::class)
    suspend fun getReports(includeResolved: Boolean = false): List<MarkerReportDto> =
        withAuthenticatedRequest { token ->
            val response = client.get("$apiBaseUrl/moderation/reports") {
                bearerAuth(token)
                parameter("includeResolved", includeResolved)
            }
            if (!response.status.isSuccess()) {
                throw ApiException(
                    response.status.value,
                    extractApiErrorMessage(response, "Failed to load marker reports"),
                )
            }
            response.body()
        }

    @Throws(Throwable::class)
    suspend fun resolveReport(reportId: Int) = withAuthenticatedRequest { token ->
        val response = client.post("$apiBaseUrl/moderation/reports/$reportId/resolve") {
            bearerAuth(token)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to resolve report $reportId"),
            )
        }
    }

    @Throws(Throwable::class)
    suspend fun getFeedback(includeReviewed: Boolean = false): List<FeedbackItemDto> =
        withAuthenticatedRequest { token ->
            val response = client.get("$apiBaseUrl/moderation/feedback") {
                bearerAuth(token)
                parameter("includeReviewed", includeReviewed)
            }
            if (!response.status.isSuccess()) {
                throw ApiException(
                    response.status.value,
                    extractApiErrorMessage(response, "Failed to load feedback"),
                )
            }
            response.body()
        }

    @Throws(Throwable::class)
    suspend fun markFeedbackReviewed(feedbackId: Int) = withAuthenticatedRequest { token ->
        val response = client.post("$apiBaseUrl/moderation/feedback/$feedbackId/review") {
            bearerAuth(token)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to mark feedback $feedbackId as reviewed"),
            )
        }
    }

    @Throws(Throwable::class)
    suspend fun getDuplicatePairs(includeDismissed: Boolean = false): DuplicateAuditResponseDto =
        withAuthenticatedRequest { token ->
            val response = client.get("$apiBaseUrl/moderation/duplicates") {
                bearerAuth(token)
                parameter("includeDismissed", includeDismissed)
            }
            if (!response.status.isSuccess()) {
                throw ApiException(
                    response.status.value,
                    extractApiErrorMessage(response, "Failed to load duplicate markers"),
                )
            }
            response.body()
        }

    @Throws(Throwable::class)
    suspend fun checkMarkerDuplicates(
        markerId: Int,
        request: MarkerDuplicateCheckRequestDto,
    ): MarkerDuplicateCheckResponseDto = withAuthenticatedRequest { token ->
        val response = client.post("$apiBaseUrl/moderation/markers/$markerId/duplicates") {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to check marker duplicates"),
            )
        }
        response.body()
    }

    @Throws(Throwable::class)
    suspend fun dismissDuplicates(
        markerIds: List<Int>,
        anchorMarkerId: Int? = null,
    ): Int =
        withAuthenticatedRequest { token ->
            val response = client.post("$apiBaseUrl/moderation/duplicates/dismissals") {
                bearerAuth(token)
                contentType(ContentType.Application.Json)
                setBody(DismissDuplicatesRequestDto(markerIds = markerIds, anchorMarkerId = anchorMarkerId))
            }
            if (!response.status.isSuccess()) {
                throw ApiException(
                    response.status.value,
                    extractApiErrorMessage(response, "Failed to dismiss duplicate markers"),
                )
            }
            response.body<DismissDuplicatesResponseDto>().dismissedPairsCount
        }

    @Throws(Throwable::class)
    suspend fun restoreDismissedDuplicate(markerIdA: Int, markerIdB: Int) =
        withAuthenticatedRequest { token ->
            val response = client.delete("$apiBaseUrl/moderation/duplicates/dismissals") {
                bearerAuth(token)
                parameter("markerIdA", markerIdA)
                parameter("markerIdB", markerIdB)
            }
            if (!response.status.isSuccess()) {
                throw ApiException(
                    response.status.value,
                    extractApiErrorMessage(response, "Failed to restore duplicate pair"),
                )
            }
        }

    @Throws(Throwable::class)
    suspend fun mergeMarkers(
        targetMarkerId: Int,
        request: MergeMarkersRequestDto,
    ): MarkerDto = withAuthenticatedRequest { token ->
        val response = client.post("$apiBaseUrl/moderation/markers/$targetMarkerId/merge") {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to merge markers"),
            )
        }
        response.body()
    }

    @Throws(Throwable::class)
    suspend fun registerPushToken(
        request: RegisterPushTokenRequestDto,
    ): PushTokenStatusDto = withAuthenticatedRequest { token ->
        val response = client.put("$apiBaseUrl/push-tokens") {
            bearerAuth(token)
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to register push notifications"),
            )
        }
        response.body()
    }

    @Throws(Throwable::class)
    suspend fun getPushTokenStatus(deviceToken: String): PushTokenStatusDto =
        withAuthenticatedRequest { token ->
            val response = client.get("$apiBaseUrl/push-tokens/status") {
                bearerAuth(token)
                parameter("token", deviceToken)
            }
            if (!response.status.isSuccess()) {
                throw ApiException(
                    response.status.value,
                    extractApiErrorMessage(response, "Failed to check push notification status"),
                )
            }
            response.body()
        }

    @Throws(Throwable::class)
    suspend fun unregisterPushToken(deviceToken: String) =
        withAuthenticatedRequest { token ->
            val response = client.delete("$apiBaseUrl/push-tokens") {
                bearerAuth(token)
                parameter("token", deviceToken)
            }
            if (!response.status.isSuccess()) {
                throw ApiException(
                    response.status.value,
                    extractApiErrorMessage(response, "Failed to unregister push notifications"),
                )
            }
        }

    fun close() {
        if (ownsClient) {
            client.close()
        }
    }
}

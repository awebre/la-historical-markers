package com.austinwebre.lahistoricalmarkers.network

import com.austinwebre.lahistoricalmarkers.config.AppConfig
import com.austinwebre.lahistoricalmarkers.model.AccountDeletionResponseDto
import com.austinwebre.lahistoricalmarkers.model.AccountDeletionSummaryDto
import com.austinwebre.lahistoricalmarkers.model.AnonymousPasskeyRegisterOptionsRequest
import com.austinwebre.lahistoricalmarkers.model.AuthTokenResponse
import com.austinwebre.lahistoricalmarkers.model.AuthUserDto
import com.austinwebre.lahistoricalmarkers.model.AuthoredSubmissionsResponse
import com.austinwebre.lahistoricalmarkers.model.CreateInviteRequest
import com.austinwebre.lahistoricalmarkers.model.DevLoginRequest
import com.austinwebre.lahistoricalmarkers.model.DeviceLinkCodeResponse
import com.austinwebre.lahistoricalmarkers.model.InviteSummaryDto
import com.austinwebre.lahistoricalmarkers.model.LogoutSessionRequest
import com.austinwebre.lahistoricalmarkers.model.MarkerDto
import com.austinwebre.lahistoricalmarkers.model.PasskeyLoginOptionsRequest
import com.austinwebre.lahistoricalmarkers.model.PasskeyOptionsResponse
import com.austinwebre.lahistoricalmarkers.model.PasskeyRegisterOptionsRequest
import com.austinwebre.lahistoricalmarkers.model.PasskeySummaryDto
import com.austinwebre.lahistoricalmarkers.model.PasskeyVerifyRequest
import com.austinwebre.lahistoricalmarkers.model.RefreshSessionRequest
import com.austinwebre.lahistoricalmarkers.model.UpdateCurrentUserRequest
import com.austinwebre.lahistoricalmarkers.model.ResubmitMarkerRequestDto
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import io.ktor.http.isSuccess

class AuthApiClient internal constructor(
    private val config: AppConfig,
    private val client: HttpClient,
    private val ownsClient: Boolean,
) {
    constructor(
        config: AppConfig,
        engine: HttpClientEngine? = null,
    ) : this(
        config = config,
        client = createApiHttpClient(engine),
        ownsClient = true,
    )

    private val apiBaseUrl: String
        get() = resolveApiBaseUrl(config.apiUrl)

    @Throws(Throwable::class)
    suspend fun requestPasskeyRegisterOptions(
        inviteCode: String? = null,
        userName: String? = null,
        displayName: String? = null,
        accessToken: String? = null,
    ): PasskeyOptionsResponse {
        val response = client.post("$apiBaseUrl/auth/passkeys/register/options") {
            contentType(ContentType.Application.Json)
            if (!accessToken.isNullOrBlank()) {
                bearerAuth(accessToken)
            }
            setBody(
                PasskeyRegisterOptionsRequest(
                    inviteCode = inviteCode,
                    userName = userName,
                    displayName = displayName,
                ),
            )
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to start passkey registration"),
            )
        }
        return response.body()
    }

    @Throws(Throwable::class)
    suspend fun verifyPasskeyRegister(
        challengeId: String,
        credentialJson: String,
        deviceLabel: String? = null,
    ): AuthTokenResponse {
        val response = client.post("$apiBaseUrl/auth/passkeys/register/verify") {
            contentType(ContentType.Application.Json)
            setBody(
                PasskeyVerifyRequest(
                    challengeId = challengeId,
                    credentialJson = credentialJson,
                    deviceLabel = deviceLabel,
                ),
            )
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to verify passkey registration"),
            )
        }
        return response.body()
    }

    @Throws(Throwable::class)
    suspend fun requestAnonymousPasskeyRegisterOptions(
        displayName: String? = null,
    ): PasskeyOptionsResponse {
        val response = client.post("$apiBaseUrl/auth/passkeys/register/anonymous/options") {
            contentType(ContentType.Application.Json)
            setBody(AnonymousPasskeyRegisterOptionsRequest(displayName = displayName))
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to start anonymous passkey registration"),
            )
        }
        return response.body()
    }

    @Throws(Throwable::class)
    suspend fun verifyAnonymousPasskeyRegister(
        challengeId: String,
        credentialJson: String,
        deviceLabel: String? = null,
    ): AuthTokenResponse {
        val response = client.post("$apiBaseUrl/auth/passkeys/register/anonymous/verify") {
            contentType(ContentType.Application.Json)
            setBody(
                PasskeyVerifyRequest(
                    challengeId = challengeId,
                    credentialJson = credentialJson,
                    deviceLabel = deviceLabel,
                ),
            )
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to complete anonymous passkey registration"),
            )
        }
        return response.body()
    }

    @Throws(Throwable::class)
    suspend fun getAuthoredMarkers(accessToken: String): List<MarkerDto> {
        val response = client.get("$apiBaseUrl/auth/authored-markers") {
            bearerAuth(accessToken)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to load authored markers"),
            )
        }
        return response.body()
    }

    @Throws(Throwable::class)
    suspend fun getAuthoredSubmissions(accessToken: String): AuthoredSubmissionsResponse {
        val response = client.get("$apiBaseUrl/auth/submissions") {
            bearerAuth(accessToken)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to load authored submissions"),
            )
        }
        return response.body()
    }

    @Throws(Throwable::class)
    suspend fun resubmitMarker(accessToken: String, markerId: Int, request: ResubmitMarkerRequestDto): MarkerDto {
        val response = client.put("$apiBaseUrl/auth/submissions/$markerId") {
            bearerAuth(accessToken)
            contentType(ContentType.Application.Json)
            setBody(request)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to resubmit marker"),
            )
        }
        return response.body()
    }

    @Throws(Throwable::class)
    suspend fun dismissSubmissionOutcome(accessToken: String, outcomeId: Long) {
        val response = client.post("$apiBaseUrl/auth/submissions/outcomes/$outcomeId/dismiss") {
            bearerAuth(accessToken)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to dismiss submission update"),
            )
        }
    }

    @Throws(Throwable::class)
    suspend fun updateDisplayName(accessToken: String, displayName: String?): AuthUserDto {
        val response = client.patch("$apiBaseUrl/auth/me") {
            bearerAuth(accessToken)
            contentType(ContentType.Application.Json)
            setBody(UpdateCurrentUserRequest(displayName = displayName))
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to update display name"),
            )
        }
        return response.body()
    }

    @Throws(Throwable::class)
    suspend fun requestPasskeyLoginOptions(
        userName: String? = null,
    ): PasskeyOptionsResponse {
        val response = client.post("$apiBaseUrl/auth/passkeys/login/options") {
            contentType(ContentType.Application.Json)
            setBody(PasskeyLoginOptionsRequest(userName = userName))
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to start passkey sign-in"),
            )
        }
        return response.body()
    }

    @Throws(Throwable::class)
    suspend fun verifyPasskeyLogin(
        challengeId: String,
        credentialJson: String,
        deviceLabel: String? = null,
    ): AuthTokenResponse {
        val response = client.post("$apiBaseUrl/auth/passkeys/login/verify") {
            contentType(ContentType.Application.Json)
            setBody(
                PasskeyVerifyRequest(
                    challengeId = challengeId,
                    credentialJson = credentialJson,
                    deviceLabel = deviceLabel,
                ),
            )
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to verify passkey sign-in"),
            )
        }
        return response.body()
    }

    @Throws(Throwable::class)
    suspend fun refreshSession(refreshToken: String): AuthTokenResponse {
        val response = client.post("$apiBaseUrl/auth/sessions/refresh") {
            contentType(ContentType.Application.Json)
            setBody(RefreshSessionRequest(refreshToken = refreshToken))
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to refresh session"),
            )
        }
        return response.body()
    }

    @Throws(Throwable::class)
    suspend fun logout(refreshToken: String) {
        val response = client.post("$apiBaseUrl/auth/sessions/logout") {
            contentType(ContentType.Application.Json)
            setBody(LogoutSessionRequest(refreshToken = refreshToken))
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to log out"),
            )
        }
    }

    @Throws(Throwable::class)
    suspend fun revokeAllSessions(accessToken: String) {
        val response = client.post("$apiBaseUrl/auth/sessions/revoke-all") {
            bearerAuth(accessToken)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to sign out of all devices"),
            )
        }
    }

    @Throws(Throwable::class)
    suspend fun getMe(accessToken: String): AuthUserDto {
        val response = client.get("$apiBaseUrl/auth/me") {
            bearerAuth(accessToken)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to load current user"),
            )
        }
        return response.body()
    }

    @Throws(Throwable::class)
    suspend fun getAccountDeletionSummary(accessToken: String): AccountDeletionSummaryDto {
        val response = client.get("$apiBaseUrl/auth/me/deletion-summary") {
            bearerAuth(accessToken)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to load account deletion summary"),
            )
        }
        return response.body()
    }

    @Throws(Throwable::class)
    suspend fun deleteAccount(
        accessToken: String,
        deletePendingSubmissions: Boolean = false,
    ): AccountDeletionResponseDto {
        val response = client.delete("$apiBaseUrl/auth/me") {
            bearerAuth(accessToken)
            parameter("deletePendingSubmissions", deletePendingSubmissions)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to delete account"),
            )
        }
        return response.body()
    }

    @Throws(Throwable::class)
    suspend fun getPasskeys(accessToken: String): List<PasskeySummaryDto> {
        val response = client.get("$apiBaseUrl/auth/passkeys") {
            bearerAuth(accessToken)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to load passkeys"),
            )
        }
        return response.body()
    }

    @Throws(Throwable::class)
    suspend fun deletePasskey(accessToken: String, credentialIdBase64Url: String) {
        val encodedId = credentialIdBase64Url.encodeURLPathPart()
        val response = client.delete("$apiBaseUrl/auth/passkeys/$encodedId") {
            bearerAuth(accessToken)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to delete passkey"),
            )
        }
    }

    @Throws(Throwable::class)
    suspend fun createDeviceLinkCode(accessToken: String): DeviceLinkCodeResponse {
        val response = client.post("$apiBaseUrl/auth/passkeys/device-link-code") {
            bearerAuth(accessToken)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to create device link code"),
            )
        }
        return response.body()
    }

    @Throws(Throwable::class)
    suspend fun getInvites(accessToken: String): List<InviteSummaryDto> {
        val response = client.get("$apiBaseUrl/auth/invites") {
            bearerAuth(accessToken)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to load invites"),
            )
        }
        return response.body()
    }

    @Throws(Throwable::class)
    suspend fun createInvite(
        accessToken: String,
        email: String,
        role: String,
    ): InviteSummaryDto {
        val response = client.post("$apiBaseUrl/auth/invites") {
            bearerAuth(accessToken)
            contentType(ContentType.Application.Json)
            setBody(CreateInviteRequest(email = email, role = role))
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to create invite"),
            )
        }
        return response.body()
    }

    @Throws(Throwable::class)
    suspend fun resendInvite(
        accessToken: String,
        inviteId: String,
    ): InviteSummaryDto {
        val encodedId = inviteId.encodeURLPathPart()
        val response = client.post("$apiBaseUrl/auth/invites/$encodedId/resend") {
            bearerAuth(accessToken)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to resend invite"),
            )
        }
        return response.body()
    }

    @Throws(Throwable::class)
    suspend fun revokeInvite(
        accessToken: String,
        inviteId: String,
    ) {
        val encodedId = inviteId.encodeURLPathPart()
        val response = client.delete("$apiBaseUrl/auth/invites/$encodedId") {
            bearerAuth(accessToken)
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Failed to revoke invite"),
            )
        }
    }

    @Throws(Throwable::class)
    suspend fun devLogin(
        userName: String? = null,
        displayName: String? = null,
        role: String = "Admin",
    ): AuthTokenResponse {
        val response = client.post("$apiBaseUrl/auth/dev-login") {
            contentType(ContentType.Application.Json)
            setBody(
                DevLoginRequest(
                    userName = userName,
                    displayName = displayName,
                    role = role,
                ),
            )
        }
        if (!response.status.isSuccess()) {
            throw ApiException(
                response.status.value,
                extractApiErrorMessage(response, "Local dev sign-in failed"),
            )
        }
        return response.body()
    }

    fun close() {
        if (ownsClient) {
            client.close()
        }
    }
}

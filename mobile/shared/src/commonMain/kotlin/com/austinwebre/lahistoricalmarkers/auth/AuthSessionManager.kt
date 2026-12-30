package com.austinwebre.lahistoricalmarkers.auth

import com.austinwebre.lahistoricalmarkers.model.AccountDeletionResponseDto
import com.austinwebre.lahistoricalmarkers.model.AccountDeletionSummaryDto
import com.austinwebre.lahistoricalmarkers.model.AuthSessionSnapshot
import com.austinwebre.lahistoricalmarkers.model.AuthTokenResponse
import com.austinwebre.lahistoricalmarkers.model.AuthUserDto
import com.austinwebre.lahistoricalmarkers.model.AuthoredSubmissionsResponse
import com.austinwebre.lahistoricalmarkers.model.DeviceLinkCodeResponse
import com.austinwebre.lahistoricalmarkers.model.InviteSummaryDto
import com.austinwebre.lahistoricalmarkers.model.MarkerDto
import com.austinwebre.lahistoricalmarkers.model.PasskeyOptionsResponse
import com.austinwebre.lahistoricalmarkers.model.PasskeySummaryDto
import com.austinwebre.lahistoricalmarkers.network.ApiException
import com.austinwebre.lahistoricalmarkers.network.AuthApiClient
import com.austinwebre.lahistoricalmarkers.network.sharedApiJson
import com.austinwebre.lahistoricalmarkers.storage.SecureTokenStorage
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlin.time.TimeSource

private val monotonicOrigin = TimeSource.Monotonic.markNow()

class AuthSessionManager(
    private val authApi: AuthApiClient,
    private val storage: SecureTokenStorage,
    private val nowMs: () -> Long = { monotonicOrigin.elapsedNow().inWholeMilliseconds },
) {
    constructor(
        authApi: AuthApiClient,
        storage: SecureTokenStorage,
    ) : this(
        authApi = authApi,
        storage = storage,
        nowMs = { monotonicOrigin.elapsedNow().inWholeMilliseconds },
    )

    companion object {
        const val KEY_REFRESH_TOKEN = "auth_refresh_token"
        const val KEY_CACHED_USER = "auth_cached_user"
        const val REFRESH_BUFFER_MS = 60_000L
    }

    private val mutex = Mutex()

    private var accessToken: String? = null
    private var accessTokenExpiresAtMs: Long = 0L
    private var currentUser: AuthUserDto? = loadCachedUser()

    private val _state = MutableStateFlow(
        AuthSessionSnapshot(
            isRestoring = hasStoredRefreshToken(),
            user = currentUser,
            accessToken = null,
        ),
    )
    val state: StateFlow<AuthSessionSnapshot> = _state.asStateFlow()

    val currentSnapshot: AuthSessionSnapshot
        get() = _state.value

    private fun hasStoredRefreshToken(): Boolean =
        !storage.read(KEY_REFRESH_TOKEN).isNullOrBlank()

    private fun loadCachedUser(): AuthUserDto? {
        val raw = storage.read(KEY_CACHED_USER) ?: return null
        return runCatching { sharedApiJson.decodeFromString<AuthUserDto>(raw) }.getOrNull()
    }

    @Throws(Throwable::class)
    suspend fun restoreSession() {
        mutex.withLock {
            val currentToken = accessToken
            if (currentToken != null && nowMs() + REFRESH_BUFFER_MS < accessTokenExpiresAtMs && currentUser != null) {
                _state.value = AuthSessionSnapshot(
                    isRestoring = false,
                    user = currentUser,
                    accessToken = currentToken,
                )
                return
            }

            val storedRefreshToken = storage.read(KEY_REFRESH_TOKEN)?.takeIf { it.isNotBlank() }
            if (storedRefreshToken == null) {
                clearSessionLocked()
                return
            }

            _state.value = AuthSessionSnapshot(
                isRestoring = true,
                user = currentUser,
                accessToken = null,
            )

            try {
                // Run token rotation + persistence non-cancellably so a rotated token from the
                // server is never dropped before being written to secure storage (H1 / M8).
                withContext(NonCancellable) {
                    val response = authApi.refreshSession(storedRefreshToken)
                    applyTokenResponseLocked(response)
                }
            } catch (ce: CancellationException) {
                _state.value = _state.value.copy(isRestoring = false)
                throw ce
            } catch (apiEx: ApiException) {
                if (apiEx.statusCode == HttpStatusCode.Unauthorized.value ||
                    apiEx.statusCode == HttpStatusCode.Forbidden.value
                ) {
                    clearSessionIfTokenMatchesLocked(storedRefreshToken)
                } else {
                    _state.value = _state.value.copy(isRestoring = false)
                }
            } catch (_: Throwable) {
                // Transient offline/network error: keep stored refresh token intact for later retry (M7).
                _state.value = _state.value.copy(isRestoring = false)
            }
        }
    }

    @Throws(Throwable::class)
    suspend fun applyTokenResponse(response: AuthTokenResponse) {
        mutex.withLock {
            applyTokenResponseLocked(response)
        }
    }

    @Throws(Throwable::class)
    suspend fun getValidAccessToken(forceRefresh: Boolean = false): String =
        getValidAccessTokenInternal(forceRefresh = forceRefresh, failedAccessToken = null)

    internal suspend fun refreshAccessTokenAfterUnauthorized(failedAccessToken: String): String =
        getValidAccessTokenInternal(forceRefresh = true, failedAccessToken = failedAccessToken)

    private suspend fun getValidAccessTokenInternal(
        forceRefresh: Boolean,
        failedAccessToken: String?,
    ): String = mutex.withLock {
        getValidAccessTokenLocked(forceRefresh, failedAccessToken)
    }

    private suspend fun getValidAccessTokenLocked(forceRefresh: Boolean, failedAccessToken: String?): String {
        val existing = accessToken
        val hasValidCachedToken = existing != null && nowMs() + REFRESH_BUFFER_MS < accessTokenExpiresAtMs
        if (hasValidCachedToken && (!forceRefresh || (failedAccessToken != null && existing != failedAccessToken))) {
            return existing
        }

        val storedRefreshToken = storage.read(KEY_REFRESH_TOKEN)?.takeIf { it.isNotBlank() }
        if (storedRefreshToken == null) {
            clearSessionLocked()
            throw ApiException(
                HttpStatusCode.Unauthorized.value,
                "Session expired. Please sign in again.",
            )
        }

        try {
            val response = withContext(NonCancellable) {
                val refreshed = authApi.refreshSession(storedRefreshToken)
                applyTokenResponseLocked(refreshed)
                refreshed
            }
            return response.accessToken
        } catch (ce: CancellationException) {
            throw ce
        } catch (apiEx: ApiException) {
            if (apiEx.statusCode == HttpStatusCode.Unauthorized.value ||
                apiEx.statusCode == HttpStatusCode.Forbidden.value
            ) {
                clearSessionIfTokenMatchesLocked(storedRefreshToken)
            }
            throw apiEx
        }
    }

    @Throws(Throwable::class)
    suspend fun signOut() {
        val tokenToRevoke = mutex.withLock {
            val existingRefresh = storage.read(KEY_REFRESH_TOKEN)?.takeIf { it.isNotBlank() }
            clearSessionLocked()
            existingRefresh
        }
        if (tokenToRevoke != null) {
            runCatching { authApi.logout(tokenToRevoke) }
        }
    }

    @Throws(Throwable::class)
    suspend fun signOutAllDevices() {
        val token = runCatching { getValidAccessToken(forceRefresh = false) }.getOrNull()
        val refreshToRevoke = mutex.withLock {
            storage.read(KEY_REFRESH_TOKEN)?.takeIf { it.isNotBlank() }
        }
        if (token != null) {
            authApi.revokeAllSessions(token)
        } else if (refreshToRevoke != null) {
            runCatching { authApi.logout(refreshToRevoke) }
        }
        mutex.withLock {
            clearSessionLocked()
        }
    }

    @Throws(Throwable::class)
    suspend fun devSignIn(
        role: String = "Admin",
        userName: String? = null,
        displayName: String? = null,
    ): AuthTokenResponse {
        val response = authApi.devLogin(
            userName = userName,
            displayName = displayName,
            role = role,
        )
        applyTokenResponseReplacingPrevious(response)
        return response
    }

    @Throws(Throwable::class)
    suspend fun completePasskeyRegistration(
        challengeId: String,
        credentialJson: String,
        deviceLabel: String? = null,
    ): AuthTokenResponse {
        val response = authApi.verifyPasskeyRegister(
            challengeId = challengeId,
            credentialJson = credentialJson,
            deviceLabel = deviceLabel,
        )
        applyTokenResponseReplacingPrevious(response)
        return response
    }

    @Throws(Throwable::class)
    suspend fun completePasskeyLogin(
        challengeId: String,
        credentialJson: String,
        deviceLabel: String? = null,
    ): AuthTokenResponse {
        val response = authApi.verifyPasskeyLogin(
            challengeId = challengeId,
            credentialJson = credentialJson,
            deviceLabel = deviceLabel,
        )
        applyTokenResponseReplacingPrevious(response)
        return response
    }

    /**
     * Persists a newly issued session and revokes any previously stored refresh token on the
     * server so step-up re-authentication does not leave an orphaned active session behind.
     */
    private suspend fun applyTokenResponseReplacingPrevious(response: AuthTokenResponse) {
        val previousRefreshToken = mutex.withLock {
            val existing = storage.read(KEY_REFRESH_TOKEN)?.takeIf { it.isNotBlank() }
            applyTokenResponseLocked(response)
            existing
        }
        if (previousRefreshToken != null && previousRefreshToken != response.refreshToken) {
            runCatching { authApi.logout(previousRefreshToken) }
        }
    }

    @Throws(Throwable::class)
    suspend fun <T> withValidToken(block: suspend (accessToken: String) -> T): T {
        val token = getValidAccessToken(forceRefresh = false)
        return try {
            block(token)
        } catch (e: ApiException) {
            if (e.statusCode == HttpStatusCode.Unauthorized.value) {
                val refreshed = refreshAccessTokenAfterUnauthorized(token)
                block(refreshed)
            } else {
                throw e
            }
        }
    }

    @Throws(Throwable::class)
    suspend fun getMe(): AuthUserDto {
        val user = withValidToken { authApi.getMe(it) }
        mutex.withLock {
            currentUser = user
            storage.write(KEY_CACHED_USER, sharedApiJson.encodeToString(user))
            _state.value = _state.value.copy(user = user)
        }
        return user
    }

    @Throws(Throwable::class)
    suspend fun requestPasskeyRegisterOptionsForCurrentUser(): PasskeyOptionsResponse =
        withValidToken { token ->
            authApi.requestPasskeyRegisterOptions(accessToken = token)
        }

    @Throws(Throwable::class)
    suspend fun completeAnonymousPasskeyRegistration(
        challengeId: String,
        credentialJson: String,
        deviceLabel: String? = null,
    ): AuthTokenResponse {
        val response = withContext(NonCancellable) {
            authApi.verifyAnonymousPasskeyRegister(
                challengeId = challengeId,
                credentialJson = credentialJson,
                deviceLabel = deviceLabel,
            )
        }
        applyTokenResponseReplacingPrevious(response)
        return response
    }

    @Throws(Throwable::class)
    suspend fun getAuthoredMarkers(): List<MarkerDto> =
        withValidToken { authApi.getAuthoredMarkers(it) }

    @Throws(Throwable::class)
    suspend fun getAuthoredSubmissions(): AuthoredSubmissionsResponse =
        withValidToken { authApi.getAuthoredSubmissions(it) }

    @Throws(Throwable::class)
    suspend fun dismissSubmissionOutcome(outcomeId: Long) {
        withValidToken { authApi.dismissSubmissionOutcome(it, outcomeId) }
    }

    @Throws(Throwable::class)
    suspend fun updateDisplayName(displayName: String?): AuthUserDto {
        val user = withValidToken { authApi.updateDisplayName(it, displayName) }
        mutex.withLock {
            currentUser = user
            storage.write(KEY_CACHED_USER, sharedApiJson.encodeToString(user))
            _state.value = _state.value.copy(user = user)
        }
        return user
    }

    @Throws(Throwable::class)
    suspend fun getAccountDeletionSummary(): AccountDeletionSummaryDto =
        withValidToken { authApi.getAccountDeletionSummary(it) }

    @Throws(Throwable::class)
    suspend fun deleteAccount(deletePendingSubmissions: Boolean = false): AccountDeletionResponseDto =
        mutex.withLock {
            // Keep a 401 retry and local cleanup bound to the same account.
            val token = getValidAccessTokenLocked(forceRefresh = false, failedAccessToken = null)
            val response = try {
                authApi.deleteAccount(token, deletePendingSubmissions)
            } catch (e: ApiException) {
                if (e.statusCode != HttpStatusCode.Unauthorized.value) throw e
                val refreshed = getValidAccessTokenLocked(forceRefresh = true, failedAccessToken = token)
                authApi.deleteAccount(refreshed, deletePendingSubmissions)
            }
            if (response.deleted) clearSessionLocked()
            response
        }

    @Throws(Throwable::class)
    suspend fun getPasskeys(): List<PasskeySummaryDto> =
        withValidToken { authApi.getPasskeys(it) }

    @Throws(Throwable::class)
    suspend fun deletePasskey(credentialIdBase64Url: String) =
        withValidToken { authApi.deletePasskey(it, credentialIdBase64Url) }

    @Throws(Throwable::class)
    suspend fun createDeviceLinkCode(): DeviceLinkCodeResponse =
        withValidToken { authApi.createDeviceLinkCode(it) }

    @Throws(Throwable::class)
    suspend fun getInvites(): List<InviteSummaryDto> =
        withValidToken { authApi.getInvites(it) }

    @Throws(Throwable::class)
    suspend fun createInvite(email: String, role: String): InviteSummaryDto =
        withValidToken { authApi.createInvite(it, email, role) }

    @Throws(Throwable::class)
    suspend fun resendInvite(inviteId: String): InviteSummaryDto =
        withValidToken { authApi.resendInvite(it, inviteId) }

    @Throws(Throwable::class)
    suspend fun revokeInvite(inviteId: String) =
        withValidToken { authApi.revokeInvite(it, inviteId) }

    private fun applyTokenResponseLocked(response: AuthTokenResponse) {
        storage.write(KEY_REFRESH_TOKEN, response.refreshToken)
        storage.write(KEY_CACHED_USER, sharedApiJson.encodeToString(response.user))
        accessToken = response.accessToken
        accessTokenExpiresAtMs = nowMs() + response.expiresInSeconds.coerceAtLeast(0).toLong() * 1000L
        currentUser = response.user
        _state.value = AuthSessionSnapshot(
            isRestoring = false,
            user = response.user,
            accessToken = response.accessToken,
        )
    }

    private fun clearSessionIfTokenMatchesLocked(expectedRefreshToken: String) {
        val currentStored = storage.read(KEY_REFRESH_TOKEN)?.takeIf { it.isNotBlank() }
        if (currentStored == null || currentStored == expectedRefreshToken) {
            clearSessionLocked()
        } else {
            _state.value = _state.value.copy(isRestoring = false)
        }
    }

    private fun clearSessionLocked() {
        storage.delete(KEY_REFRESH_TOKEN)
        storage.delete(KEY_CACHED_USER)
        accessToken = null
        accessTokenExpiresAtMs = 0L
        currentUser = null
        _state.value = AuthSessionSnapshot(
            isRestoring = false,
            user = null,
            accessToken = null,
        )
    }
}

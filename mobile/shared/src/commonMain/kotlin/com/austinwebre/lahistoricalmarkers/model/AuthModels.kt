package com.austinwebre.lahistoricalmarkers.model

import kotlinx.serialization.Serializable

@Serializable
data class AuthUserDto(
    val id: String,
    val userName: String,
    val displayName: String,
    val roles: List<String> = emptyList(),
) {
    val isAdmin: Boolean
        get() = roles.any { it.equals("Admin", ignoreCase = true) }

    val isModerator: Boolean
        get() = roles.any {
            it.equals("Admin", ignoreCase = true) || it.equals("Moderator", ignoreCase = true)
        }
}

@Serializable
data class AuthTokenResponse(
    val accessToken: String,
    val refreshToken: String,
    val expiresInSeconds: Int,
    val user: AuthUserDto,
)

@Serializable
data class AccountDeletionSummaryDto(
    val displayName: String = "",
    val pendingMarkersCount: Int = 0,
    val pendingPhotosCount: Int = 0,
    val approvedMarkersCount: Int = 0,
    val approvedPhotosCount: Int = 0,
    val isSoleActiveAdmin: Boolean = false,
) {
    val totalPendingCount: Int get() = pendingMarkersCount + pendingPhotosCount
    val totalApprovedCount: Int get() = approvedMarkersCount + approvedPhotosCount
}

@Serializable
data class AccountDeletionResponseDto(
    val deleted: Boolean = true,
    val deletedPendingMarkersCount: Int = 0,
    val deletedPendingPhotosCount: Int = 0,
    val anonymizedApprovedMarkersCount: Int = 0,
    val anonymizedApprovedPhotosCount: Int = 0,
)

@Serializable
data class PasskeyOptionsResponse(
    val challengeId: String,
    val optionsJson: String,
)

@Serializable
data class PasskeySummaryDto(
    val credentialIdBase64Url: String,
    val name: String? = null,
    val createdAt: String,
    val lastUsedAt: String? = null,
    val isBackedUp: Boolean = false,
    val transports: List<String> = emptyList(),
)

@Serializable
data class DeviceLinkCodeResponse(
    val code: String,
    val expiresAt: String,
)

@Serializable
data class InviteSummaryDto(
    val id: String,
    val email: String,
    val targetRole: String,
    val targetUserId: String? = null,
    val resendCount: Int = 0,
    val sentAt: String? = null,
    val expiresAt: String? = null,
    val usedAt: String? = null,
    val revokedAt: String? = null,
    val createdAt: String,
    val status: String,
)

/**
 * Simple Swift-friendly snapshot of authentication session state.
 */
data class AuthSessionSnapshot(
    val isRestoring: Boolean = false,
    val user: AuthUserDto? = null,
    val accessToken: String? = null,
) {
    val isSignedIn: Boolean
        get() = user != null && accessToken != null

    val isAdmin: Boolean
        get() = user?.isAdmin == true

    val isModerator: Boolean
        get() = user?.isModerator == true
}

@Serializable
internal data class PasskeyRegisterOptionsRequest(
    val inviteCode: String? = null,
    val userName: String? = null,
    val displayName: String? = null,
)

@Serializable
internal data class AnonymousPasskeyRegisterOptionsRequest(
    val displayName: String? = null,
)

@Serializable
internal data class PasskeyVerifyRequest(
    val challengeId: String,
    val credentialJson: String,
    val deviceLabel: String? = null,
)

@Serializable
internal data class PasskeyLoginOptionsRequest(
    val userName: String? = null,
)

@Serializable
internal data class RefreshSessionRequest(
    val refreshToken: String,
)

@Serializable
internal data class LogoutSessionRequest(
    val refreshToken: String,
)

@Serializable
internal data class CreateInviteRequest(
    val email: String,
    val role: String,
)

@Serializable
data class SubmissionOutcomeDto(
    val id: Long,
    val originalMarkerId: Int,
    val markerName: String,
    val outcome: String,
    val targetMarkerId: Int? = null,
    val targetMarkerName: String? = null,
    val moderatorNote: String? = null,
    val createdAt: String = "",
) {
    val isMerged: Boolean
        get() = outcome.equals("merged", ignoreCase = true)

    val isRejected: Boolean
        get() = outcome.equals("rejected", ignoreCase = true)

    val isRemoved: Boolean
        get() = outcome.equals("removed", ignoreCase = true)

    val isPhotoApproved: Boolean
        get() = outcome.equals("photo_approved", ignoreCase = true)

    val isPhotoRejected: Boolean
        get() = outcome.equals("photo_rejected", ignoreCase = true)
}

@Serializable
data class AuthoredSubmissionsResponse(
    val markers: List<MarkerDto> = emptyList(),
    val outcomes: List<SubmissionOutcomeDto> = emptyList(),
)

@Serializable
internal data class UpdateCurrentUserRequest(
    val displayName: String? = null,
)

@Serializable
internal data class DevLoginRequest(
    val userName: String? = null,
    val displayName: String? = null,
    val role: String? = null,
)

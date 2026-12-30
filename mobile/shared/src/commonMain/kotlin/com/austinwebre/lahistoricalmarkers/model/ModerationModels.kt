package com.austinwebre.lahistoricalmarkers.model

import com.austinwebre.lahistoricalmarkers.domain.DuplicateCandidate
import com.austinwebre.lahistoricalmarkers.domain.DuplicateConfidence
import kotlinx.serialization.Serializable

typealias EditMarkerDto = EditMarkerRequestDto

@Serializable
data class MarkerReportDto(
    val id: Int,
    val markerId: Int,
    val markerName: String,
    val reportText: String,
    val createdAt: String,
    val resolvedAt: String? = null,
    val resolvedByUserId: String? = null,
) {
    val isResolved: Boolean
        get() = resolvedAt != null
}

@Serializable
data class FeedbackItemDto(
    val id: Int,
    val email: String? = null,
    val feedbackText: String,
    val createdAt: String,
    val isReviewed: Boolean = false,
    val reviewedAt: String? = null,
    val reviewedByUserId: String? = null,
)

@Serializable
data class ServerDuplicatePairDto(
    val first: MarkerDto,
    val second: MarkerDto,
    val distanceMeters: Double = 0.0,
    val nameSimilarity: Double = 0.0,
    val descriptionSimilarity: Double = 0.0,
    val confidence: String = "LOW",
    val reason: String = "",
    val isDismissed: Boolean = false,
) {
    val parsedConfidence: DuplicateConfidence
        get() = when (confidence.uppercase()) {
            "HIGH" -> DuplicateConfidence.HIGH
            "MEDIUM" -> DuplicateConfidence.MEDIUM
            else -> DuplicateConfidence.LOW
        }

    val pairKey: String
        get() = "${first.id}-${second.id}"
}

@Serializable
data class DuplicateAuditResponseDto(
    val scannedCount: Int = 0,
    val pairs: List<ServerDuplicatePairDto> = emptyList(),
)

@Serializable
data class ServerDuplicateCandidateDto(
    val marker: MarkerDto,
    val distanceMeters: Double = 0.0,
    val nameSimilarity: Double = 0.0,
    val textSimilarity: Double = 0.0,
    val confidence: String = "LOW",
    val reason: String = "",
) {
    fun toDuplicateCandidate(): DuplicateCandidate {
        val conf = when (confidence.uppercase()) {
            "HIGH" -> DuplicateConfidence.HIGH
            "MEDIUM" -> DuplicateConfidence.MEDIUM
            else -> DuplicateConfidence.LOW
        }
        return DuplicateCandidate(
            marker = marker,
            distanceMeters = distanceMeters,
            nameSimilarity = nameSimilarity,
            textSimilarity = textSimilarity,
            confidence = conf,
            reason = reason,
        )
    }
}

@Serializable
data class MarkerDuplicateCheckRequestDto(
    val latitude: Double,
    val longitude: Double,
    val name: String,
    val description: String,
    val ocrText: String? = null,
)

@Serializable
data class MarkerDuplicateCheckResponseDto(
    val candidates: List<ServerDuplicateCandidateDto> = emptyList(),
    val nearbyMarkers: List<MarkerDto> = emptyList(),
)

@Serializable
data class DismissDuplicatesRequestDto(
    val markerIds: List<Int>,
    val anchorMarkerId: Int? = null,
)

@Serializable
data class DismissDuplicatesResponseDto(
    val dismissedPairsCount: Int = 0,
)

@Serializable
data class MergeMarkersRequestDto(
    val sourceMarkerId: Int,
    val name: String,
    val description: String,
    val latitude: Double,
    val longitude: Double,
    val type: MarkerType,
    val isApproved: Boolean,
    val keepPhotoGuids: List<String>,
    val primaryPhotoGuid: String? = null,
)

@Serializable
data class RegisterPushTokenRequestDto(
    val token: String,
    val platform: String,
    val deviceLabel: String? = null,
    val notifyPendingMarkers: Boolean = true,
    val notifyReports: Boolean = true,
    val notifyFeedback: Boolean = true,
    val notifySubmissionUpdates: Boolean = true,
)

@Serializable
data class PushTokenStatusDto(
    val registered: Boolean = false,
    val notifyPendingMarkers: Boolean = true,
    val notifyReports: Boolean = true,
    val notifyFeedback: Boolean = true,
    val notifySubmissionUpdates: Boolean = true,
)

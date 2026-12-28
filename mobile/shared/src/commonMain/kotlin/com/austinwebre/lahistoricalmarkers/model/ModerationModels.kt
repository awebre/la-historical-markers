package com.austinwebre.lahistoricalmarkers.model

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

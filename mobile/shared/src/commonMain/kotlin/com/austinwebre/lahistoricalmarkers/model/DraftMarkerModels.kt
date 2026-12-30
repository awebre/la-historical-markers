package com.austinwebre.lahistoricalmarkers.model

import kotlinx.serialization.Serializable

@Serializable
data class DraftPhoto(
    val id: String,
    val localFileName: String,
    val uploadedGuid: String? = null,
)

@Serializable
data class DraftMarker(
    val id: String,
    val name: String = "",
    val description: String = "",
    val type: MarkerType = MarkerType.OFFICIAL,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val photos: List<DraftPhoto> = emptyList(),
    val createdAtEpochMs: Long = 0L,
    val updatedAtEpochMs: Long = 0L,
) {
    val displayTitle: String
        get() = name.trim().ifEmpty { "Untitled Draft" }

    val hasLocation: Boolean
        get() = latitude != null && longitude != null
}

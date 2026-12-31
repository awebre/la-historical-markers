package com.austinwebre.lahistoricalmarkers.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

@Serializable(with = MarkerTypeSerializer::class)
enum class MarkerType(val rawValue: Int) {
    OFFICIAL(0),
    OTHER(1);

    companion object {
        fun fromRawValue(value: Int): MarkerType =
            entries.firstOrNull { it.rawValue == value } ?: OFFICIAL

        fun fromString(value: String): MarkerType = when (value.lowercase()) {
            "other", "1" -> OTHER
            else -> OFFICIAL
        }
    }
}

object MarkerTypeSerializer : KSerializer<MarkerType> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("MarkerType", PrimitiveKind.INT)

    override fun serialize(encoder: Encoder, value: MarkerType) {
        encoder.encodeInt(value.rawValue)
    }

    override fun deserialize(decoder: Decoder): MarkerType {
        if (decoder is JsonDecoder) {
            val element = decoder.decodeJsonElement()
            if (element is JsonPrimitive) {
                element.intOrNull?.let { return MarkerType.fromRawValue(it) }
                return MarkerType.fromString(element.content)
            }
        }
        return MarkerType.fromRawValue(decoder.decodeInt())
    }
}

@Serializable
data class MarkerPhotoDto(
    val fileGuid: String,
    val markerId: Int = 0,
    val fileName: String = "",
) {
    fun resolvedFileName(): String =
        fileName.ifBlank { "${fileGuid.lowercase()}.png" }
}

data class MarkerPhotoEntry(
    val guid: String,
    val url: String,
)

@Serializable
data class MarkerDto(
    val id: Int,
    val name: String,
    val description: String,
    val latitude: Double,
    val longitude: Double,
    val imageFileName: String? = null,
    val isApproved: Boolean = true,
    val createdTimestamp: String = "",
    val distance: Double = 0.0,
    val type: MarkerType = MarkerType.OFFICIAL,
    val hasSubmitter: Boolean = false,
    val submittedByDisplayName: String? = null,
    val photos: List<MarkerPhotoDto> = emptyList(),
    val moderationStatus: String? = null,
    val rejectionReason: String? = null,
    val rejectedAt: String? = null,
    val resubmittedAt: String? = null,
) {
    // Keep the original initializer available to Swift, which cannot omit Kotlin defaults.
    constructor(
        id: Int, name: String, description: String, latitude: Double, longitude: Double,
        imageFileName: String?, isApproved: Boolean, createdTimestamp: String, distance: Double,
        type: MarkerType, hasSubmitter: Boolean, submittedByDisplayName: String?, photos: List<MarkerPhotoDto>,
    ) : this(
        id, name, description, latitude, longitude, imageFileName, isApproved, createdTimestamp,
        distance, type, hasSubmitter, submittedByDisplayName, photos, moderationStatus = null,
    )

    val effectiveModerationStatus: String
        get() = moderationStatus ?: if (isApproved) "Approved" else "Pending"

    val isRejected: Boolean
        get() = effectiveModerationStatus.equals("Rejected", ignoreCase = true)

    // The server retains historical feedback after resubmission.
    val activeRejectionReason: String?
        get() = rejectionReason.takeIf { isRejected }

    val isPendingReview: Boolean
        get() = effectiveModerationStatus.equals("Pending", ignoreCase = true)

    fun displayPhotoUrls(photosBaseUrl: String): List<String> {
        val base = photosBaseUrl.trimEnd('/')
        if (photos.isNotEmpty()) {
            return photos.map { "$base/${it.resolvedFileName()}" }
        }
        if (!imageFileName.isNullOrBlank()) {
            return listOf("$base/$imageFileName")
        }
        return emptyList()
    }

    fun displayPhotoEntries(photosBaseUrl: String): List<MarkerPhotoEntry> {
        val base = photosBaseUrl.trimEnd('/')
        val seen = linkedSetOf<String>()
        val result = mutableListOf<MarkerPhotoEntry>()
        for (photo in photos) {
            val clean = photo.fileGuid.trim().lowercase().removeSuffix(".png")
            if (clean.isNotEmpty() && seen.add(clean)) {
                result.add(MarkerPhotoEntry(guid = clean, url = "$base/${photo.resolvedFileName()}"))
            }
        }
        if (result.isEmpty() && !imageFileName.isNullOrBlank()) {
            val raw = imageFileName.trim()
            val clean = raw.lowercase().removeSuffix(".png")
            if (clean.isNotEmpty()) {
                result.add(MarkerPhotoEntry(guid = clean, url = "$base/$raw"))
            }
        }
        return result
    }
}

@Serializable
data class RegionDto(
    val latitude: Double,
    val longitude: Double,
    val latitudeDelta: Double,
    val longitudeDelta: Double,
)

@Serializable
data class UserLocationDto(
    val latitude: Double,
    val longitude: Double,
)

@Serializable
data class SubmitMarkerRequestDto(
    val name: String,
    val description: String,
    val latitude: Double,
    val longitude: Double,
    val type: MarkerType,
    val imageGuids: List<String> = emptyList(),
    val deepLinkBaseUrl: String,
)

@Serializable
data class PendingSubmissionDto(
    val id: Int,
    val name: String,
    val description: String,
    val latitude: Double,
    val longitude: Double,
    val imageFileName: String? = null,
    val type: String = "Official",
    val deepLinkBaseUrl: String? = null,
) {
    fun toMarkerDto(): MarkerDto = MarkerDto(
        id = id,
        name = name,
        description = description,
        latitude = latitude,
        longitude = longitude,
        imageFileName = imageFileName,
        isApproved = false,
        type = MarkerType.fromString(type),
    )
}

@Serializable
data class PostPhotoResponseDto(
    val photoGuid: String,
)

@Serializable
data class ReportMarkerRequestDto(
    val markerId: Int,
    val report: String,
)

@Serializable
data class FeedbackRequestDto(
    val email: String? = null,
    val feedback: String,
)

@Serializable
data class EditMarkerRequestDto(
    val name: String,
    val description: String,
    val latitude: Double,
    val longitude: Double,
    val isApproved: Boolean,
    val type: MarkerType,
    val photoGuids: List<String>? = null,
    val primaryPhotoGuid: String? = null,
)

@Serializable
data class AddMarkerPhotosRequestDto(
    val photoGuids: List<String>,
)

@Serializable
data class AddMarkerPhotosResponseDto(
    val approvedImmediately: Boolean = false,
    val addedCount: Int = 0,
)

sealed interface EditMarkerOutcome {
    data object Success : EditMarkerOutcome
    data object Unauthorized : EditMarkerOutcome
    data class Error(val message: String) : EditMarkerOutcome
}

package com.austinwebre.lahistoricalmarkers.model

import kotlinx.serialization.Serializable

@Serializable
data class SavedMarkerCategory(
    val type: String,
    val value: String? = null,
) {
    val isCustom: Boolean
        get() = type == TYPE_CUSTOM

    val statKey: String
        get() = if (isCustom) "$type-${value.orEmpty()}" else type

    val displayLabel: String
        get() = if (isCustom && !value.isNullOrBlank()) value else type

    companion object {
        const val TYPE_VISITED = "Visited"
        const val TYPE_AUTHORED = "Authored"
        const val TYPE_FOR_LATER = "For Later"
        const val TYPE_CUSTOM = "Custom"

        val VISITED = SavedMarkerCategory(type = TYPE_VISITED)
        val AUTHORED = SavedMarkerCategory(type = TYPE_AUTHORED)
        val FOR_LATER = SavedMarkerCategory(type = TYPE_FOR_LATER)

        fun custom(value: String): SavedMarkerCategory =
            SavedMarkerCategory(type = TYPE_CUSTOM, value = value)
    }
}

@Serializable
data class SavedMarker(
    val id: Int,
    val name: String,
    val type: MarkerType = MarkerType.OFFICIAL,
    val latitude: Double,
    val longitude: Double,
    val categories: List<SavedMarkerCategory> = emptyList(),
)

data class CategoryStat(
    val key: String,
    val type: String,
    val label: String,
    val markerCount: Int,
    val isCustom: Boolean,
)

data class MarkerFilterOption(
    val type: MarkerType,
    val name: String,
    val isSelected: Boolean = true,
)

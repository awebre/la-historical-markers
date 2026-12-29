package com.austinwebre.lahistoricalmarkers.storage

import com.austinwebre.lahistoricalmarkers.model.SavedMarker
import com.austinwebre.lahistoricalmarkers.model.SavedMarkerCategory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

interface KeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun remove(key: String)
}

class InMemoryKeyValueStore : KeyValueStore {
    private val map = mutableMapOf<String, String>()
    override fun getString(key: String): String? = map[key]
    override fun putString(key: String, value: String) {
        map[key] = value
    }

    override fun remove(key: String) {
        map.remove(key)
    }
}

class TermsRepository(private val store: KeyValueStore) {
    companion object {
        const val KEY_TERMS_ACCEPTED = "TERMS_ACCEPTED"
    }

    private val _isAccepted = MutableStateFlow(store.getString(KEY_TERMS_ACCEPTED) == "true")
    val isAccepted: StateFlow<Boolean> = _isAccepted.asStateFlow()

    fun acceptTerms() {
        store.putString(KEY_TERMS_ACCEPTED, "true")
        _isAccepted.value = true
    }

    fun reset() {
        store.remove(KEY_TERMS_ACCEPTED)
        _isAccepted.value = false
    }
}

class SavedMarkersRepository(
    private val store: KeyValueStore,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    },
) {
    companion object {
        const val KEY_SAVED_MARKERS = "SAVED_MARKERS"
    }

    private val _savedMarkers = MutableStateFlow(loadFromStore())
    val savedMarkers: StateFlow<List<SavedMarker>> = _savedMarkers.asStateFlow()

    private fun loadFromStore(): List<SavedMarker> {
        val raw = store.getString(KEY_SAVED_MARKERS) ?: return emptyList()
        return runCatching {
            val array = json.parseToJsonElement(raw) as? JsonArray ?: return emptyList()
            array.mapNotNull { element ->
                if (element !is JsonObject) return@mapNotNull null
                runCatching { json.decodeFromJsonElement<SavedMarker>(element) }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    private fun persist(markers: List<SavedMarker>) {
        _savedMarkers.value = markers
        store.putString(KEY_SAVED_MARKERS, json.encodeToString(markers))
    }

    fun addMarker(marker: SavedMarker) {
        val current = _savedMarkers.value
        if (current.any { it.id == marker.id }) return
        persist(listOf(marker) + current)
    }

    fun updateMarker(marker: SavedMarker) {
        val others = _savedMarkers.value.filter { it.id != marker.id }
        persist(others + marker)
    }

    fun removeMarker(markerId: Int) {
        persist(_savedMarkers.value.filter { it.id != markerId })
    }

    fun findById(markerId: Int): SavedMarker? =
        _savedMarkers.value.firstOrNull { it.id == markerId }

    fun getAllCustomCategories(): List<String> =
        _savedMarkers.value
            .flatMap { it.categories }
            .filter { it.type == SavedMarkerCategory.TYPE_CUSTOM && !it.value.isNullOrBlank() }
            .mapNotNull { it.value }
            .distinct()
}

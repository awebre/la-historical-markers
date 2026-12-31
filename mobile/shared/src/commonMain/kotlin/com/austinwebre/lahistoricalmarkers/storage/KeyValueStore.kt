package com.austinwebre.lahistoricalmarkers.storage

import com.austinwebre.lahistoricalmarkers.model.AuthoredSubmissionsResponse
import com.austinwebre.lahistoricalmarkers.model.MarkerDto
import com.austinwebre.lahistoricalmarkers.model.SavedMarker
import com.austinwebre.lahistoricalmarkers.model.SavedMarkerCategory
import com.austinwebre.lahistoricalmarkers.model.SubmissionOutcomeDto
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
        private const val KEY_AUTHORED_MARKERS = "AUTHORED_MARKERS"
        const val KEY_SUBMISSION_OUTCOMES = "SUBMISSION_OUTCOMES"
    }

    private val _savedMarkers = MutableStateFlow(loadFromStore())
    val savedMarkers: StateFlow<List<SavedMarker>> = _savedMarkers.asStateFlow()

    private val _authoredMarkers = MutableStateFlow(loadAuthoredMarkers())
    val authoredMarkers: StateFlow<Map<Int, MarkerDto>> = _authoredMarkers.asStateFlow()

    fun findAuthoredMarker(markerId: Int): MarkerDto? = _authoredMarkers.value[markerId]

    private fun loadAuthoredMarkers(): Map<Int, MarkerDto> {
        val raw = store.getString(KEY_AUTHORED_MARKERS) ?: return emptyMap()
        return runCatching { json.decodeFromString<List<MarkerDto>>(raw).associateBy { it.id } }
            .getOrDefault(emptyMap())
    }

    private val _authoredApprovalStatus = MutableStateFlow(_authoredMarkers.value.mapValues { it.value.isApproved })
    val authoredApprovalStatus: StateFlow<Map<Int, Boolean>> = _authoredApprovalStatus.asStateFlow()

    private val _submissionOutcomes = MutableStateFlow(loadOutcomesFromStore())
    val submissionOutcomes: StateFlow<List<SubmissionOutcomeDto>> = _submissionOutcomes.asStateFlow()

    private fun loadOutcomesFromStore(): List<SubmissionOutcomeDto> {
        val raw = store.getString(KEY_SUBMISSION_OUTCOMES) ?: return emptyList()
        return runCatching {
            val array = json.parseToJsonElement(raw) as? JsonArray ?: return emptyList()
            array.mapNotNull { element ->
                if (element !is JsonObject) return@mapNotNull null
                runCatching { json.decodeFromJsonElement<SubmissionOutcomeDto>(element) }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }

    private fun persistOutcomes(outcomes: List<SubmissionOutcomeDto>) {
        _submissionOutcomes.value = outcomes
        if (outcomes.isEmpty()) {
            store.remove(KEY_SUBMISSION_OUTCOMES)
        } else {
            store.putString(KEY_SUBMISSION_OUTCOMES, json.encodeToString(outcomes))
        }
    }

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

    /**
     * Merges markers created by the signed-in account from the server into local My Markers
     * under the built-in "Authored" category, updating metadata (name/coordinates/type) while
     * preserving any local categories (Visited, For Later, custom tags) and non-authored bookmarks.
     */
    fun syncAuthoredMarkers(serverAuthored: List<MarkerDto>) {
        if (serverAuthored.isEmpty()) {
            clearAuthoredCache()
            return
        }

        val serverById = serverAuthored.associateBy { it.id }
        store.putString(KEY_AUTHORED_MARKERS, json.encodeToString(serverAuthored))
        _authoredMarkers.value = serverById
        _authoredApprovalStatus.value = serverById.mapValues { it.value.isApproved }
        val existingById = _savedMarkers.value.associateBy { it.id }

        val updatedExisting = _savedMarkers.value.map { local ->
            val remote = serverById[local.id] ?: return@map local
            val hasAuthored = local.categories.any { it.type == SavedMarkerCategory.TYPE_AUTHORED }
            val mergedCategories = if (hasAuthored) {
                local.categories
            } else {
                listOf(SavedMarkerCategory.AUTHORED) + local.categories
            }
            local.copy(
                name = remote.name.ifBlank { local.name },
                type = remote.type,
                latitude = remote.latitude,
                longitude = remote.longitude,
                categories = mergedCategories,
            )
        }

        val newlyAdded = serverAuthored
            .filter { it.id !in existingById }
            .map { remote ->
                SavedMarker(
                    id = remote.id,
                    name = remote.name.ifBlank { "Marker #${remote.id}" },
                    type = remote.type,
                    latitude = remote.latitude,
                    longitude = remote.longitude,
                    categories = listOf(SavedMarkerCategory.AUTHORED),
                )
            }

        persist(newlyAdded + updatedExisting)
    }

    fun syncAuthoredSubmissions(response: AuthoredSubmissionsResponse) {
        persistOutcomes(response.outcomes)
        syncAuthoredMarkers(response.markers)

        // Prune stale local saved entries for markers that were merged or removed on the server
        // so the user doesn't see a dead marker next to the Merged/Removed outcome card.
        val removedOrMergedIds = response.outcomes.filter { it.isMerged || it.isRemoved }.map { it.originalMarkerId }.toSet()
        if (removedOrMergedIds.isNotEmpty()) {
            val pruned = _savedMarkers.value.filterNot { it.id in removedOrMergedIds }
            if (pruned.size != _savedMarkers.value.size) {
                persist(pruned)
            }
        }
    }

    fun removeLocalOutcome(outcomeId: Long) {
        persistOutcomes(_submissionOutcomes.value.filterNot { it.id == outcomeId })
    }

    fun clearAuthoredMarkers() {
        val remaining = _savedMarkers.value.mapNotNull { marker ->
            val categories = marker.categories.filterNot { it.type == SavedMarkerCategory.TYPE_AUTHORED }
            when {
                categories.size == marker.categories.size -> marker
                categories.isEmpty() -> null
                else -> marker.copy(categories = categories)
            }
        }
        persist(remaining)
        clearAuthoredApprovalStatus()
    }

    private fun clearAuthoredCache() {
        store.remove(KEY_AUTHORED_MARKERS)
        _authoredMarkers.value = emptyMap()
        _authoredApprovalStatus.value = emptyMap()
    }

    fun clearAuthoredApprovalStatus() {
        clearAuthoredCache()
        persistOutcomes(emptyList())
    }
}

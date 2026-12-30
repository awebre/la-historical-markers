package com.austinwebre.lahistoricalmarkers.storage

import com.austinwebre.lahistoricalmarkers.model.DraftMarker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

/**
 * Local-only storage for unsent marker submission drafts so users can capture signs
 * in low or no cell service areas and resume/submit them later.
 */
class DraftMarkersRepository(
    private val store: KeyValueStore,
    private val json: Json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    },
) {
    companion object {
        const val KEY_DRAFT_MARKERS = "DRAFT_MARKERS"
    }

    private val _drafts = MutableStateFlow(loadFromStore())
    val drafts: StateFlow<List<DraftMarker>> = _drafts.asStateFlow()

    val currentDrafts: List<DraftMarker>
        get() = _drafts.value

    private fun loadFromStore(): List<DraftMarker> {
        val raw = store.getString(KEY_DRAFT_MARKERS) ?: return emptyList()
        return runCatching {
            val array = json.parseToJsonElement(raw) as? JsonArray ?: return emptyList()
            array.mapNotNull { element ->
                if (element !is JsonObject) return@mapNotNull null
                runCatching { json.decodeFromJsonElement<DraftMarker>(element) }.getOrNull()
            }.sortedByDescending { it.updatedAtEpochMs }
        }.getOrDefault(emptyList())
    }

    private fun persist(drafts: List<DraftMarker>) {
        val sorted = drafts.sortedByDescending { it.updatedAtEpochMs }
        _drafts.value = sorted
        store.putString(KEY_DRAFT_MARKERS, json.encodeToString(sorted))
    }

    fun saveDraft(draft: DraftMarker) {
        val existing = _drafts.value.firstOrNull { it.id == draft.id }
        val normalized = if (existing != null && draft.createdAtEpochMs <= 0L) {
            draft.copy(createdAtEpochMs = existing.createdAtEpochMs)
        } else {
            draft
        }
        val others = _drafts.value.filterNot { it.id == normalized.id }
        persist(listOf(normalized) + others)
    }

    fun removeDraft(draftId: String): DraftMarker? {
        val removed = _drafts.value.firstOrNull { it.id == draftId } ?: return null
        persist(_drafts.value.filterNot { it.id == draftId })
        return removed
    }

    fun findById(draftId: String): DraftMarker? =
        _drafts.value.firstOrNull { it.id == draftId }
}

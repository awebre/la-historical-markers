package com.austinwebre.lahistoricalmarkers.storage

import com.austinwebre.lahistoricalmarkers.model.MarkerType
import com.austinwebre.lahistoricalmarkers.model.SavedMarker
import com.austinwebre.lahistoricalmarkers.model.SavedMarkerCategory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RepositoriesTest {
    @Test
    fun termsRepositoryPersistsAcceptance() {
        val store = InMemoryKeyValueStore()
        val repo = TermsRepository(store)
        assertFalse(repo.isAccepted.value)

        repo.acceptTerms()
        assertTrue(repo.isAccepted.value)
        assertEquals("true", store.getString(TermsRepository.KEY_TERMS_ACCEPTED))

        val reloaded = TermsRepository(store)
        assertTrue(reloaded.isAccepted.value)
    }

    @Test
    fun savedMarkersRepositoryAddUpdateRemoveAndCustomCategories() {
        val store = InMemoryKeyValueStore()
        val repo = SavedMarkersRepository(store)

        val m1 = SavedMarker(
            id = 1,
            name = "Old State Capitol",
            type = MarkerType.OFFICIAL,
            latitude = 30.4474,
            longitude = -91.189,
            categories = listOf(SavedMarkerCategory.VISITED),
        )
        val m2 = SavedMarker(
            id = 2,
            name = "USS Kidd",
            type = MarkerType.OTHER,
            latitude = 30.4443,
            longitude = -91.1917,
            categories = listOf(SavedMarkerCategory.custom("Baton Rouge")),
        )

        repo.addMarker(m1)
        repo.addMarker(m1) // duplicate ignored
        repo.updateMarker(m2) // upsert
        assertEquals(2, repo.savedMarkers.value.size)
        assertEquals(listOf("Baton Rouge"), repo.getAllCustomCategories())

        repo.removeMarker(1)
        assertEquals(1, repo.savedMarkers.value.size)
        assertNull(repo.findById(1))
        assertEquals("USS Kidd", repo.findById(2)?.name)

        // Survives reload from KeyValueStore
        val reloaded = SavedMarkersRepository(store)
        assertEquals(1, reloaded.savedMarkers.value.size)
        assertEquals(2, reloaded.savedMarkers.value.first().id)
    }

    @Test
    fun savedMarkersRepositoryResilientlyParsesLegacyReactNativeJson() {
        val store = InMemoryKeyValueStore()
        store.putString(
            SavedMarkersRepository.KEY_SAVED_MARKERS,
            """
            [
              null,
              {"id": 10, "name": "Legacy Without Type", "latitude": 30.45, "longitude": -91.18, "categories": [{"type": "Visited"}]},
              {"id": 11, "name": "With Extra Field", "type": 1, "latitude": 29.95, "longitude": -90.06, "extraField": "ignored", "categories": [{"type": "Custom", "value": "Favorites"}]},
              {"broken": true}
            ]
            """.trimIndent(),
        )
        val repo = SavedMarkersRepository(store)
        assertEquals(2, repo.savedMarkers.value.size)
        assertEquals(MarkerType.OFFICIAL, repo.findById(10)?.type)
        assertEquals(MarkerType.OTHER, repo.findById(11)?.type)
        assertEquals(listOf("Favorites"), repo.getAllCustomCategories())
    }
}

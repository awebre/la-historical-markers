package com.austinwebre.lahistoricalmarkers.storage

import com.austinwebre.lahistoricalmarkers.model.AuthoredSubmissionsResponse
import com.austinwebre.lahistoricalmarkers.model.MarkerDto
import com.austinwebre.lahistoricalmarkers.model.MarkerType
import com.austinwebre.lahistoricalmarkers.model.SavedMarker
import com.austinwebre.lahistoricalmarkers.model.SavedMarkerCategory
import com.austinwebre.lahistoricalmarkers.model.SubmissionOutcomeDto
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RepositoriesTest {
    @Test
    fun markerStatusFallsBackToLegacyApprovalAndHonorsExplicitRejection() {
        val legacy = Json.decodeFromString<MarkerDto>(
            """{"id":7,"name":"Oak","description":"Tree","latitude":30,"longitude":-91,"isApproved":false}""",
        )
        assertTrue(legacy.isPendingReview)
        assertFalse(legacy.isRejected)
        assertEquals("Approved", legacy.copy(isApproved = true).effectiveModerationStatus)
        val rejected = legacy.copy(moderationStatus = "Rejected")
        assertTrue(rejected.isRejected)
        assertFalse(rejected.isPendingReview)
    }

    @Test
    fun rejectedSubmissionSurvivesReloadAndReturnsToPendingAfterResubmission() {
        val store = InMemoryKeyValueStore()
        val rejected = MarkerDto(
            7, "Oak", "Tree", 30.0, -91.0, isApproved = false,
            moderationStatus = "Rejected", rejectionReason = "Fix location", rejectedAt = "2026-01-01T00:00:00Z",
        )
        val outcome = SubmissionOutcomeDto(1, 7, "Oak", "rejected", moderatorNote = "Fix location")
        SavedMarkersRepository(store).syncAuthoredSubmissions(AuthoredSubmissionsResponse(listOf(rejected), listOf(outcome)))
        val offline = SavedMarkersRepository(store)
        assertTrue(offline.submissionOutcomes.value.single().isRejected)
        assertEquals(listOf(SavedMarkerCategory.AUTHORED), offline.findById(7)?.categories)
        assertEquals(rejected, offline.findAuthoredMarker(7))
        assertEquals("Fix location", offline.findAuthoredMarker(7)?.activeRejectionReason)

        val pending = rejected.copy(moderationStatus = "Pending", resubmittedAt = "2026-01-02T00:00:00Z")
        offline.syncAuthoredSubmissions(AuthoredSubmissionsResponse(listOf(pending)))
        val reloaded = SavedMarkersRepository(store)
        assertTrue(reloaded.authoredMarkers.value.getValue(7).isPendingReview)
        assertNull(reloaded.findAuthoredMarker(7)?.activeRejectionReason)
        assertTrue(reloaded.submissionOutcomes.value.isEmpty())
    }

    @Test
    fun clearAuthoredMarkersWipesRejectedFeedbackAcrossReloads() {
        val store = InMemoryKeyValueStore()
        val repo = SavedMarkersRepository(store)
        val marker = MarkerDto(
            7, "Oak", "Tree", 30.0, -91.0, isApproved = false,
            moderationStatus = "Rejected", rejectionReason = "Fix location",
        )
        val outcome = SubmissionOutcomeDto(1, 7, "Oak", "rejected", moderatorNote = "Fix location")
        repo.syncAuthoredSubmissions(AuthoredSubmissionsResponse(listOf(marker), listOf(outcome)))
        repo.clearAuthoredMarkers()
        for (repository in listOf(repo, SavedMarkersRepository(store))) {
            assertNull(repository.findAuthoredMarker(7))
            assertNull(repository.findById(7))
            assertTrue(repository.authoredApprovalStatus.value.isEmpty())
            assertTrue(repository.submissionOutcomes.value.isEmpty())
        }
    }

    @Test
    fun clearAuthoredMarkersPreservesLocalCategoriesAndOrderAcrossReloads() {
        val store = InMemoryKeyValueStore()
        val repo = SavedMarkersRepository(store)
        val visited = SavedMarkerCategory.VISITED
        val later = SavedMarkerCategory.FOR_LATER
        val authored = SavedMarkerCategory.AUTHORED
        fun marker(id: Int, vararg categories: SavedMarkerCategory) = SavedMarker(
            id, "Marker $id", latitude = 30.0, longitude = -91.0, categories = categories.toList(),
        )
        repo.addMarker(marker(1, visited))
        repo.addMarker(marker(2, later))
        repo.addMarker(marker(3, authored, visited))
        repo.addMarker(marker(4, later, authored, SavedMarkerCategory.custom("Trip")))
        repo.addMarker(marker(5, authored))

        repo.clearAuthoredMarkers()

        val expected = listOf(
            marker(4, later, SavedMarkerCategory.custom("Trip")), marker(3, visited),
            marker(2, later), marker(1, visited),
        )
        assertEquals(expected, repo.savedMarkers.value)
        assertEquals(expected, SavedMarkersRepository(store).savedMarkers.value)
    }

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

    @Test
    fun syncAuthoredMarkersMergesMetadataAndPreservesLocalCategories() {
        val store = InMemoryKeyValueStore()
        val repo = SavedMarkersRepository(store)

        // Existing local bookmark (Visited + custom tag, old title before moderator edit)
        repo.addMarker(
            SavedMarker(
                id = 50,
                name = "Old Draft Title",
                type = MarkerType.OFFICIAL,
                latitude = 30.40,
                longitude = -91.10,
                categories = listOf(SavedMarkerCategory.VISITED, SavedMarkerCategory.custom("Roadtrip")),
            ),
        )
        // Non-authored local bookmark should remain untouched
        repo.addMarker(
            SavedMarker(
                id = 99,
                name = "Visited Elsewhere",
                type = MarkerType.OTHER,
                latitude = 29.95,
                longitude = -90.06,
                categories = listOf(SavedMarkerCategory.FOR_LATER),
            ),
        )

        repo.syncAuthoredMarkers(
            listOf(
                MarkerDto(
                    id = 50,
                    name = "Cleaned Official Title",
                    description = "Updated by moderator",
                    latitude = 30.41,
                    longitude = -91.11,
                    isApproved = true,
                    type = MarkerType.OFFICIAL,
                ),
                MarkerDto(
                    id = 51,
                    name = "Submitted From Other Phone",
                    description = "Pending review",
                    latitude = 30.22,
                    longitude = -92.02,
                    isApproved = false,
                    type = MarkerType.OTHER,
                ),
            ),
        )

        assertEquals(3, repo.savedMarkers.value.size)

        val updated = repo.findById(50)!!
        assertEquals("Cleaned Official Title", updated.name)
        assertEquals(30.41, updated.latitude)
        assertTrue(updated.categories.any { it.type == SavedMarkerCategory.TYPE_AUTHORED })
        assertTrue(updated.categories.any { it.type == SavedMarkerCategory.TYPE_VISITED })
        assertTrue(updated.categories.any { it.value == "Roadtrip" })

        val added = repo.findById(51)!!
        assertEquals("Submitted From Other Phone", added.name)
        assertEquals(listOf(SavedMarkerCategory.AUTHORED), added.categories)

        assertEquals(mapOf(50 to true, 51 to false), repo.authoredApprovalStatus.value)
        assertEquals("Visited Elsewhere", repo.findById(99)?.name)
    }

    @Test
    fun syncAuthoredSubmissionsUpdatesOutcomesPrunesResolvedLocalMarkersAndDismisses() {
        val store = InMemoryKeyValueStore()
        val repo = SavedMarkersRepository(store)

        // Local authored-only marker that gets removed by a moderator
        repo.addMarker(
            SavedMarker(
                id = 70,
                name = "Duplicate Submission",
                type = MarkerType.OFFICIAL,
                latitude = 30.45,
                longitude = -91.18,
                categories = listOf(SavedMarkerCategory.AUTHORED),
            ),
        )
        // Local marker that is both Authored and Visited, later merged into another marker
        repo.addMarker(
            SavedMarker(
                id = 71,
                name = "Merged Submission",
                type = MarkerType.OTHER,
                latitude = 29.95,
                longitude = -90.06,
                categories = listOf(SavedMarkerCategory.AUTHORED, SavedMarkerCategory.VISITED),
            ),
        )

        val response = AuthoredSubmissionsResponse(
            markers = listOf(
                MarkerDto(
                    id = 72,
                    name = "Approved Live Marker",
                    description = "Verified sign",
                    latitude = 30.22,
                    longitude = -92.02,
                    isApproved = true,
                    type = MarkerType.OFFICIAL,
                ),
            ),
            outcomes = listOf(
                SubmissionOutcomeDto(
                    id = 1001L,
                    originalMarkerId = 70,
                    markerName = "Duplicate Submission",
                    outcome = "removed",
                    moderatorNote = "Duplicate of an existing marker",
                    createdAt = "2026-12-29T18:00:00Z",
                ),
                SubmissionOutcomeDto(
                    id = 1002L,
                    originalMarkerId = 71,
                    markerName = "Merged Submission",
                    outcome = "merged",
                    targetMarkerId = 88,
                    targetMarkerName = "Existing Marker",
                    createdAt = "2026-12-29T18:05:00Z",
                ),
            ),
        )

        repo.syncAuthoredSubmissions(response)

        // Both resolved markers are pruned from local saved list so no dead rows remain beside outcome cards
        assertNull(repo.findById(70))
        assertNull(repo.findById(71))
        assertEquals("Approved Live Marker", repo.findById(72)?.name)
        assertEquals(mapOf(72 to true), repo.authoredApprovalStatus.value)
        assertEquals(2, repo.submissionOutcomes.value.size)

        // Outcomes persist across reloads
        val reloaded = SavedMarkersRepository(store)
        assertEquals(2, reloaded.submissionOutcomes.value.size)
        assertEquals("Duplicate of an existing marker", reloaded.submissionOutcomes.value.first().moderatorNote)

        // Dismissing removes locally and persists
        repo.removeLocalOutcome(1001L)
        assertEquals(listOf(1002L), repo.submissionOutcomes.value.map { it.id })
        val afterDismiss = SavedMarkersRepository(store)
        assertEquals(listOf(1002L), afterDismiss.submissionOutcomes.value.map { it.id })

        repo.clearAuthoredMarkers()
        assertTrue(repo.authoredApprovalStatus.value.isEmpty())
        assertTrue(repo.submissionOutcomes.value.isEmpty())
        assertTrue(SavedMarkersRepository(store).submissionOutcomes.value.isEmpty())
    }
}

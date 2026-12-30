package com.austinwebre.lahistoricalmarkers.storage

import com.austinwebre.lahistoricalmarkers.model.DraftMarker
import com.austinwebre.lahistoricalmarkers.model.DraftPhoto
import com.austinwebre.lahistoricalmarkers.model.MarkerType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DraftMarkersRepositoryTest {
    @Test
    fun savesUpsertsOrdersAndPersistsDrafts() {
        val store = InMemoryKeyValueStore()
        val repo = DraftMarkersRepository(store)

        assertTrue(repo.currentDrafts.isEmpty())

        val older = DraftMarker(
            id = "draft-1",
            name = "Bayou Teche",
            description = "Historic waterway",
            type = MarkerType.OFFICIAL,
            latitude = 30.001,
            longitude = -91.812,
            photos = listOf(DraftPhoto(id = "p1", localFileName = "p1.jpg", uploadedGuid = null)),
            createdAtEpochMs = 1_000L,
            updatedAtEpochMs = 1_000L,
        )
        val newer = DraftMarker(
            id = "draft-2",
            name = "",
            description = "",
            type = MarkerType.OTHER,
            latitude = 30.451,
            longitude = -91.187,
            photos = emptyList(),
            createdAtEpochMs = 2_000L,
            updatedAtEpochMs = 2_000L,
        )

        repo.saveDraft(older)
        repo.saveDraft(newer)

        assertEquals(listOf("draft-2", "draft-1"), repo.currentDrafts.map { it.id })
        assertEquals("Untitled Draft", repo.findById("draft-2")?.displayTitle)

        // Updating an existing draft preserves createdAt when omitted and bumps it to top.
        repo.saveDraft(
            older.copy(
                name = "Bayou Teche Updated",
                createdAtEpochMs = 0L,
                updatedAtEpochMs = 5_000L,
            ),
        )

        assertEquals(listOf("draft-1", "draft-2"), repo.currentDrafts.map { it.id })
        val updated = repo.findById("draft-1")
        assertNotNull(updated)
        assertEquals("Bayou Teche Updated", updated.name)
        assertEquals(1_000L, updated.createdAtEpochMs)

        // Reloading from backing KeyValueStore restores persisted drafts cleanly.
        val reloaded = DraftMarkersRepository(store)
        assertEquals(2, reloaded.currentDrafts.size)
        assertEquals("Bayou Teche Updated", reloaded.currentDrafts.first().name)
        assertEquals("p1.jpg", reloaded.currentDrafts.first().photos.first().localFileName)

        // Deleting removes from both state and storage.
        val removed = reloaded.removeDraft("draft-1")
        assertNotNull(removed)
        assertNull(reloaded.findById("draft-1"))
        assertEquals(listOf("draft-2"), DraftMarkersRepository(store).currentDrafts.map { it.id })
    }

    @Test
    fun toleratesCorruptStorageGracefully() {
        val store = InMemoryKeyValueStore()
        store.putString(DraftMarkersRepository.KEY_DRAFT_MARKERS, "not-valid-json")
        val repo = DraftMarkersRepository(store)
        assertTrue(repo.currentDrafts.isEmpty())
    }
}

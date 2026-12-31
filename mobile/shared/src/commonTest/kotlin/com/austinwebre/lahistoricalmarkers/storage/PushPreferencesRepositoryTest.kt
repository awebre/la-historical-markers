package com.austinwebre.lahistoricalmarkers.storage

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PushPreferencesRepositoryTest {
    private val store = InMemoryKeyValueStore()
    private val repository = PushPreferencesRepository(store)

    @Test
    fun submissionAlertsPromptDefaultsToUndismissed() {
        assertFalse(repository.currentDismissedSubmissionAlertsPrompt)
        assertFalse(repository.dismissedSubmissionAlertsPrompt.value)
    }

    @Test
    fun dismissalPersistsAcrossInstancesAndCanBeReset() {
        repository.setDismissedSubmissionAlertsPrompt(true)
        assertTrue(repository.dismissedSubmissionAlertsPrompt.value)
        assertEquals("true", store.getString(PushPreferencesRepository.KEY_DISMISSED_SUBMISSION_ALERTS_PROMPT))

        val restored = PushPreferencesRepository(store)
        assertTrue(restored.currentDismissedSubmissionAlertsPrompt)
        restored.setDismissedSubmissionAlertsPrompt(false)
        assertFalse(restored.dismissedSubmissionAlertsPrompt.value)
        assertEquals("false", store.getString(PushPreferencesRepository.KEY_DISMISSED_SUBMISSION_ALERTS_PROMPT))
    }

    @Test
    fun clearingRegistrationPreservesPromptDismissal() {
        repository.setDismissedSubmissionAlertsPrompt(true)
        repository.clearRegistration()

        assertTrue(repository.currentDismissedSubmissionAlertsPrompt)
        assertTrue(PushPreferencesRepository(store).dismissedSubmissionAlertsPrompt.value)
    }
}

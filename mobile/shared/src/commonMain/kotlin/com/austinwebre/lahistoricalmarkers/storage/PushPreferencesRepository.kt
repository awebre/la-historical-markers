package com.austinwebre.lahistoricalmarkers.storage

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class PushPreferencesRepository(
    private val store: KeyValueStore,
) {
    companion object {
        const val KEY_MODERATOR_PUSH_ENABLED = "MODERATOR_PUSH_ENABLED"
        const val KEY_SUBMISSION_PUSH_ENABLED = "SUBMISSION_PUSH_ENABLED"
        const val KEY_DISMISSED_SUBMISSION_ALERTS_PROMPT = "DISMISSED_SUBMISSION_ALERTS_PROMPT"
        const val KEY_LAST_FCM_TOKEN = "LAST_REGISTERED_FCM_TOKEN"
    }

    private val _isEnabled = MutableStateFlow(store.getString(KEY_MODERATOR_PUSH_ENABLED) == "true")
    val isEnabled: StateFlow<Boolean> = _isEnabled.asStateFlow()

    private val _submissionUpdatesEnabled = MutableStateFlow(store.getString(KEY_SUBMISSION_PUSH_ENABLED) == "true")
    val submissionUpdatesEnabled: StateFlow<Boolean> = _submissionUpdatesEnabled.asStateFlow()

    private val _dismissedSubmissionAlertsPrompt =
        MutableStateFlow(store.getString(KEY_DISMISSED_SUBMISSION_ALERTS_PROMPT) == "true")
    val dismissedSubmissionAlertsPrompt: StateFlow<Boolean> = _dismissedSubmissionAlertsPrompt.asStateFlow()

    val currentDismissedSubmissionAlertsPrompt: Boolean
        get() = _dismissedSubmissionAlertsPrompt.value

    val currentEnabled: Boolean
        get() = _isEnabled.value

    val currentSubmissionUpdatesEnabled: Boolean
        get() = _submissionUpdatesEnabled.value

    val anyPushEnabled: Boolean
        get() = _isEnabled.value || _submissionUpdatesEnabled.value

    fun setEnabled(enabled: Boolean) {
        store.putString(KEY_MODERATOR_PUSH_ENABLED, if (enabled) "true" else "false")
        _isEnabled.value = enabled
    }

    fun setSubmissionUpdatesEnabled(enabled: Boolean) {
        store.putString(KEY_SUBMISSION_PUSH_ENABLED, if (enabled) "true" else "false")
        _submissionUpdatesEnabled.value = enabled
    }

    fun setDismissedSubmissionAlertsPrompt(dismissed: Boolean) {
        store.putString(KEY_DISMISSED_SUBMISSION_ALERTS_PROMPT, dismissed.toString())
        _dismissedSubmissionAlertsPrompt.value = dismissed
    }

    fun getLastRegisteredToken(): String? =
        store.getString(KEY_LAST_FCM_TOKEN)?.takeIf { it.isNotBlank() }

    fun setLastRegisteredToken(token: String?) {
        val clean = token?.trim().orEmpty()
        if (clean.isEmpty()) {
            store.remove(KEY_LAST_FCM_TOKEN)
        } else {
            store.putString(KEY_LAST_FCM_TOKEN, clean)
        }
    }

    fun clearRegistration() {
        store.remove(KEY_LAST_FCM_TOKEN)
        store.putString(KEY_MODERATOR_PUSH_ENABLED, "false")
        store.putString(KEY_SUBMISSION_PUSH_ENABLED, "false")
        _isEnabled.value = false
        _submissionUpdatesEnabled.value = false
    }
}

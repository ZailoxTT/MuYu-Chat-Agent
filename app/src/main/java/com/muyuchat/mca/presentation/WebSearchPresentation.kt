package com.muyuchat.mca.presentation

import com.muyuchat.feature.settings.WebSearchBackupProviderDraft
import com.muyuchat.mca.MainUiState
import com.muyuchat.mca.WebSearchBackupProviderConfig
import com.muyuchat.mca.WebSearchProviderType
import com.muyuchat.mca.WebSearchTriggerMode
import com.muyuchat.mca.WebSearchTurnMode

// Web search mapping for the UI, moved verbatim from MainActivity during P2.
// No label, fallback or ordering was edited.

internal fun List<WebSearchBackupProviderDraft>.toWebSearchBackupConfigs(): List<WebSearchBackupProviderConfig> =
    take(3).map { draft ->
        WebSearchBackupProviderConfig(
            enabled = draft.enabled,
            provider = WebSearchProviderType.from(draft.provider),
            endpoint = draft.endpoint.trim(),
            apiKey = draft.apiKey.trim()
        )
    }

internal fun MainUiState.toWebSearchTurnModeLabel(): String {
    if (!webSearchConfig.enabled) return "Not enabled"
    val assistantDefault = assistants.firstOrNull { it.id == selectedAssistantId }?.webSearchEnabled == true
    return when (webSearchTurnMode) {
        WebSearchTurnMode.ON -> "This round is open."
        WebSearchTurnMode.OFF -> "Close this round"
        WebSearchTurnMode.FOLLOW -> when {
            assistantDefault -> "Assistant default"
            webSearchConfig.triggerMode == WebSearchTriggerMode.ALWAYS -> "Always"
            webSearchConfig.triggerMode == WebSearchTriggerMode.SMART -> "Smart"
            else -> "Manual"
        }
    }

}

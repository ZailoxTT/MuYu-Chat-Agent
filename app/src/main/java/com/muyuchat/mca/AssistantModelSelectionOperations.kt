package com.muyuchat.mca

import android.app.Application
import com.muyuchat.core.modelstore.ModelManifest
import com.muyuchat.core.engine.GenerationParams
import java.util.concurrent.atomic.AtomicLong


internal fun applyAssistantDefaultModelFor(
    store: UiStateReadPort,
    showStatus: (String) -> Unit,
    selectCloudChatModel: (String) -> Unit,
    loadModel: (ModelManifest) -> Unit,
    assistant: AssistantRecord
) {
    val modelId = assistant.defaultModelId?.trim().orEmpty()
    val state = store.state.value
    when (assistant.defaultModelMode.normalizedAssistantModelMode()) {
        ASSISTANT_MODEL_MODE_CLOUD -> {
            if (modelId.isBlank()) {
                showStatus("Switched assistant: ${assistant.name}, but the assistant did not bind the cloud-end model.")
                return
            }
            val model = state.cloudModels.firstOrNull { it.id == modelId && it.kind == CloudModelKind.CHAT }
            if (model == null) {
                showStatus("Switched assistant: ${assistant.name}, but bound cloud-end models are no longer available.")
                return
            }
            selectCloudChatModel(model.id)
        }
        ASSISTANT_MODEL_MODE_LOCAL -> {
            if (modelId.isBlank()) {
                showStatus("Switched assistant: ${assistant.name}, but the assistant did not bind the local model.")
                return
            }
            val model = state.models.firstOrNull { it.id == modelId }
            if (model == null) {
                showStatus("Switched assistant: ${assistant.name}, but bound local models are no longer available.")
                return
            }
            if (state.selectedChatBackend != ChatBackend.LOCAL || state.loadedModelId != model.id) {
                loadModel(model)
            }
        }
    }
}

internal fun finishSelectingNewAssistantFor(
    store: UiStateWriter<AssistantProfileFields>,
    assistantStore: AssistantStore,
    modelGenerationProfileStore: ModelGenerationProfileStore,
    application: Application,
    invalidatePendingChatImagePreparation: () -> Unit,
    contentImportSelectionRevision: AtomicLong,
    markLocalConversationContextInvalid: () -> Unit,
    applyAssistantDefaultModel: (AssistantRecord) -> Unit,
    currentModelGenerationProfileKey: () -> String?,
    assistant: AssistantRecord
) {
    invalidatePendingChatImagePreparation()
    contentImportSelectionRevision.incrementAndGet()
    assistantStore.saveSelectedAssistantId(assistant.id)
    val current = store.state.value
    val modelPreset = currentModelGenerationProfileKey()
        ?.let { key -> modelGenerationProfileStore.loadOrCreate(key, current.params) }
        ?: current.params
    val updatedParams = assistant.toGenerationParams(modelPreset)
    GenerationPreferences.persistGenerationParams(application, updatedParams)
    store.update {
        it.copy(
            selectedAssistantId = assistant.id,
            params = updatedParams,
            statusMessage = "Switched assistant: ${assistant.name}"
        )
    }
    markLocalConversationContextInvalid()
    applyAssistantDefaultModel(assistant)
}

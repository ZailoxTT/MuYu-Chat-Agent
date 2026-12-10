package com.muyuchat.mca

import android.app.Application
import com.muyuchat.mca.composition.settingsParameterWriter
import com.muyuchat.core.engine.GenerationParams

fun MainViewModel.updateParams(params: GenerationParams) {
    val state = uiStateStore.current
    val previous = state.params
    val scopedParams = params.copy(systemPrompt = state.selectedAssistant()?.systemPrompt ?: previous.systemPrompt)
    val changedRuntimeFields = runtimeParameterChanges(previous, scopedParams)
    if (changedRuntimeFields.isNotEmpty()) {
        container.runtimeAdmission.runtimeUserOverrideFields += changedRuntimeFields
        GenerationPreferences.persistRuntimeUserOverrideFields(getApplication(), container.runtimeAdmission.runtimeUserOverrideFields)
    }
    val modelPreset = loadModelGenerationParams(
        state.selectedChatBackend,
        state.currentChatModelId(),
        previous
    )
    val updatedModelPreset = modelPreset.withChangedFieldsFrom(previous, scopedParams)
    persistModelGenerationParams(state.selectedChatBackend, state.currentChatModelId(), updatedModelPreset)
    val selectedAssistant = state.selectedAssistant()
    val effectiveParams = selectedAssistant?.toGenerationParams(updatedModelPreset) ?: updatedModelPreset
    GenerationPreferences.persistGenerationParams(getApplication(), effectiveParams)
    val hasLoadedModel = uiStateStore.current.loadedModelId != null
    val reloadRequired = hasLoadedModel && profileDiffersFrom(effectiveParams, runtimeAssembly.activeExecutionProfile())
    val roleCardOverrides = selectedAssistant
        ?.let { assistant ->
            assistantGenerationOverrideFieldsOrNull(assistant.paramsJson)
                ?: com.muyuchat.core.engine.GenerationParamOverrideFields.legacyFields
        }
        .orEmpty()
    uiStateStore.settingsParameterWriter().update { value ->
        value.copy(
            params = effectiveParams,
            reloadRequired = reloadRequired,
            statusMessage = when {
                effectiveParams != scopedParams && roleCardOverrides.isNotEmpty() ->
                    "Model presets are saved; the current rolecard covers some parameters and the rolecard setting is preferred."
                reloadRequired ->
                    "Operational parameters have been modified and roll-back-ready applications configurations are being created; the current model continues with the original configuration."
                changedRuntimeFields.isNotEmpty() && value.loadedModelId == null ->
                    "Run parameters have been saved; the next load of the model will take effect on a custom value."
                else -> value.statusMessage
            }
        )
    }
    if (reloadRequired && changedRuntimeFields.isNotEmpty()) {
        stageDirectParameterProfile(effectiveParams)
    } else if (!reloadRequired && changedRuntimeFields.isNotEmpty()) {
        container.runtimeAdmission.directParameterStageGeneration.incrementAndGet()
        container.runtimeAdmission.directParameterStageJob?.cancel()
        if (container.runtimeAdmission.pendingProfileTransactionId != null) discardPendingAgentProfile()
    }
}

internal fun MainViewModel.stageDirectParameterProfile(params: GenerationParams) =
    assistantProfileCoordinator.stageDirectParameterProfile(params)

internal fun MainViewModel.loadModelGenerationParams(backend: ChatBackend, modelId: String?, defaults: GenerationParams): GenerationParams =
    loadModelGenerationParamsFor(modelGenerationProfileStore, backend, modelId, defaults)

/** Pure model preset for the selected model; role-card overrides are applied separately. */
fun MainViewModel.currentModelGenerationPreset(): GenerationParams {
    val state = uiStateStore.current
    val key = GenerationPreferences.modelGenerationProfileKey(
        state.selectedChatBackend,
        state.currentChatModelId()
    ) ?: return state.params
    return modelGenerationProfileStore.load(key, state.params)
}

internal fun MainViewModel.persistModelGenerationParams(state: MainUiState, params: GenerationParams) =
    persistModelGenerationParams(backend = state.selectedChatBackend, modelId = state.currentChatModelId(), params = params)

internal fun MainViewModel.persistModelGenerationParams(backend: ChatBackend, modelId: String?, params: GenerationParams) =
    GenerationPreferences.persistModelGenerationParams(modelGenerationProfileStore, backend, modelId, params)

internal fun MainViewModel.loadGenerationParams(application: Application): GenerationParams =
    GenerationPreferences.loadGenerationParams(application)

internal fun MainViewModel.schedulePersistentPrefixCacheClear(
    operation: Long,
    successMessage: String,
    failureMessage: String
) = cacheManagementCoordinator.schedulePersistentPrefixCacheClear(operation, successMessage, failureMessage)

internal fun MainViewModel.refreshPersistentPrefixCacheSummary() =
    mainPostStartupCoordinator.refreshPersistentPrefixCacheSummary()


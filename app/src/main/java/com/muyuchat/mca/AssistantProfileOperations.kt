package com.muyuchat.mca

import android.app.Application
import android.net.Uri
import com.muyuchat.core.modelstore.ModelManifest
import com.muyuchat.core.engine.ChatMessage
import com.muyuchat.core.engine.GenerationParams
import com.muyuchat.core.engine.LocalChatExecutionContext
import com.muyuchat.core.engine.McaInferenceService
import com.muyuchat.core.engine.ModelRuntimeIdentity
import com.muyuchat.core.engine.ReasoningMode
import com.muyuchat.core.engine.Role
import com.muyuchat.feature.agent.AgentPendingProfile
import com.muyuchat.feature.agent.AgentTuningJobState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

internal const val ASSISTANT_MODEL_MODE_FOLLOW_CURRENT = "follow_current"
internal const val ASSISTANT_MODEL_MODE_LOCAL = "local"
internal const val ASSISTANT_MODEL_MODE_CLOUD = "cloud"

internal fun String.normalizedAssistantModelMode(): String =
    when (trim().lowercase()) {
        ASSISTANT_MODEL_MODE_LOCAL -> ASSISTANT_MODEL_MODE_LOCAL
        ASSISTANT_MODEL_MODE_CLOUD -> ASSISTANT_MODEL_MODE_CLOUD
        else -> ASSISTANT_MODEL_MODE_FOLLOW_CURRENT
    }

internal fun AssistantRecord.toGenerationParams(defaults: GenerationParams): GenerationParams =
    assistantGenerationParamsResolved(paramsJson, defaults, systemPrompt)

internal fun saveAssistantProfileFor(
    store: UiStateWriter<AssistantProfileFields>,
    assistantStore: AssistantStore,
    application: Application,
    modelGenerationProfileStore: ModelGenerationProfileStore,
    rejectWhileConversationMutationInProgress: () -> Boolean,
    hasActiveAssistantImageExecution: (String?) -> Boolean,
    showStatus: (String) -> Unit,
    persistAssistantsAsync: () -> Unit,
    persistChatSessions: (List<ChatSessionRecord>?) -> Unit,
    markLocalConversationContextInvalid: () -> Unit,
    selectAssistant: (String) -> Unit,
    applyAssistantDefaultModel: (AssistantRecord) -> Unit,
    id: String?,
    name: String,
    avatar: String,
    tag: String,
    systemPrompt: String,
    defaultModelMode: String,
    defaultModelId: String?,
    temperature: Float,
    topP: Float,
    nPredict: Int,
    topK: Int,
    minP: Float,
    repeatPenalty: Float,
    presencePenalty: Float,
    frequencyPenalty: Float,
    stopWords: List<String>,
    reasoningMode: ReasoningMode,
    memoryEnabled: Boolean,
    memorySummaryInterval: Int,
    webSearchEnabled: Boolean,
    fileContextEnabled: Boolean,
    generationOverrideFields: Set<String> = emptySet()
): Boolean {
    val cleanName = name.trim().take(36).ifBlank { "Unnamed Assistant" }
    val cleanAvatar = avatar.trim().take(4)
    val cleanTag = tag.trim().take(24)
    val cleanPrompt = boundedManualAssistantSystemPrompt(systemPrompt)
    val cleanDefaultModelMode = defaultModelMode.normalizedAssistantModelMode()
    val cleanDefaultModelId = defaultModelId
        ?.trim()
        ?.takeIf { it.isNotBlank() && cleanDefaultModelMode != ASSISTANT_MODEL_MODE_FOLLOW_CURRENT }
    val state = store.state.value
    if (rejectWhileConversationMutationInProgress() || state.isGenerating ||
        hasActiveAssistantImageExecution(state.activeChatSessionId)) {
        showStatus("Please close the current role request and save the role card.")
        return false
    }
    val currentModelKey = GenerationPreferences.modelGenerationProfileKey(
        state.selectedChatBackend,
        state.currentChatModelId()
    )
    val modelPreset = currentModelKey
        ?.let { key -> modelGenerationProfileStore.loadOrCreate(key, state.params) }
        ?: state.params
    val now = System.currentTimeMillis()
    val existing = id?.let { assistantId -> state.assistants.firstOrNull { it.id == assistantId } }
    val assistant = (existing ?: AssistantRecord(name = cleanName, createdAt = now)).copy(
        name = cleanName,
        avatar = cleanAvatar,
        tag = cleanTag,
        systemPrompt = cleanPrompt,
        defaultModelMode = cleanDefaultModelMode,
        defaultModelId = cleanDefaultModelId,
        characterCardJson = existing?.characterCardJson,
        paramsJson = modelPreset.copy(
            systemPrompt = cleanPrompt,
            temperature = temperature.coerceIn(0f, 2f),
            topP = topP.coerceIn(0f, 1f),
            nPredict = nPredict.coerceIn(16, 65_536),
            topK = topK.coerceIn(0, 1000),
            minP = minP.coerceIn(0f, 1f),
            repeatPenalty = repeatPenalty.coerceIn(0.5f, 2f),
            presencePenalty = presencePenalty.coerceIn(-2f, 2f),
            frequencyPenalty = frequencyPenalty.coerceIn(-2f, 2f),
            stopWords = stopWords.asSequence()
                .map(String::trim)
                .filter { it.isNotEmpty() && it.length <= 128 }
                .distinct()
                .take(32)
                .toList(),
            reasoningMode = reasoningMode,
            hideReasoning = reasoningMode == ReasoningMode.OFF
        ).toAssistantGenerationJsonWithOverrides(generationOverrideFields)
            .withAssistantPromptProvenance(AssistantPromptProvenance.USER_AUTHORED),
        memoryEnabled = memoryEnabled,
        memorySummaryInterval = memorySummaryInterval.coerceIn(2, 100),
        webSearchEnabled = webSearchEnabled,
        fileContextEnabled = fileContextEnabled,
        updatedAt = now
    )
    val updatedAssistants = if (existing == null) {
        (state.assistants + assistant).distinctBy { it.id }
    } else {
        state.assistants.map { if (it.id == assistant.id) assistant else it }
    }
    val shouldSelectAssistant = existing == null || existing.id == state.selectedAssistantId
    if (shouldSelectAssistant && existing != null) assistantStore.saveSelectedAssistantId(assistant.id)
    val updatedParams = assistant.toGenerationParams(modelPreset)
    if (shouldSelectAssistant && existing != null) {
        GenerationPreferences.persistGenerationParams(application, updatedParams)
    }
    // An explicit edit applies to this role's active conversation only. Other
    // conversations keep the prompt version they captured when created.
    val activeSession = state.chatSessions.firstOrNull { it.id == state.activeChatSessionId }
    val applyToActiveConversation = existing != null && shouldSelectAssistant &&
        activeSession?.assistantId == assistant.id &&
        activeSession?.assistantSnapshot?.assistantId == assistant.id &&
        activeSession?.mixedAssistantHistory == false
    val updatedSessions = if (applyToActiveConversation) state.chatSessions.map { session ->
        val previousSnapshot = session.assistantSnapshot
        if (session.id != state.activeChatSessionId || session.mixedAssistantHistory ||
            session.assistantId != assistant.id ||
            previousSnapshot?.assistantId != assistant.id) session else {
            val revisedSnapshot = assistant.toConversationSnapshot(previousSnapshot.capturedAt).copy(
                priorSystemPromptHashes = (
                    previousSnapshot.priorSystemPromptHashes +
                        com.muyuchat.core.engine.PrefixCacheKey.sha256Utf8(previousSnapshot.systemPrompt)
                    ).distinct().takeLast(32)
            )
            session.copy(assistantSnapshot = revisedSnapshot)
        }
    } else state.chatSessions
    store.update {
        it.copy(
            assistants = updatedAssistants,
            selectedAssistantId = if (shouldSelectAssistant && existing != null) assistant.id else state.selectedAssistantId,
            params = if (shouldSelectAssistant && existing != null) updatedParams else state.params,
            chatSessions = updatedSessions,
            statusMessage = when {
                existing == null -> "Created assistant: ${assistant.name}"
                applyToActiveConversation ->
                    "Updated Assistant: ${assistant.name} ;The current dialogue has already used a new rolecard."
                else -> "Updated Assistant: ${assistant.name}"
            }
        )
    }
    persistAssistantsAsync()
    if (existing != null) persistChatSessions(updatedSessions)
    if (applyToActiveConversation) {
        // The persona prefix changed. Do not allow a local runner to continue from the
        // previous role's KV cache, regardless of whether the assistant was newly created.
        markLocalConversationContextInvalid()
    }
    if (existing == null) {
        selectAssistant(assistant.id)
        persistChatSessions(null)
        showStatus("Created assistant: ${assistant.name}")
    } else if (shouldSelectAssistant) {
        applyAssistantDefaultModel(assistant)
    }
    return true
}

internal fun deleteAssistantFor(
    store: UiStateWriter<AssistantProfileFields>,
    assistantStore: AssistantStore,
    modelGenerationProfileStore: ModelGenerationProfileStore,
    chatSessionStore: ChatSessionStore,
    application: Application,
    scope: CoroutineScope,
    rejectWhileConversationMutationInProgress: () -> Boolean,
    hasActiveAssistantImageExecution: (String?) -> Boolean,
    showStatus: (String) -> Unit,
    queueWorldBookCleanup: (WorldBookScope, Set<String>) -> Unit,
    cleanupPendingWorldBooksAfterOwnerCommit: (WorldBookScope, Set<String>) -> Unit,
    selectAssistant: (String) -> Unit,
    persistChatSessions: (List<ChatSessionRecord>?) -> Unit,
    chatAppearanceMutex: Mutex,
    cleanupUnusedChatBackgrounds: suspend () -> Unit,
    currentModelGenerationProfileKey: () -> String?,
    assistantId: String
) {
    val state = store.state.value
    if (rejectWhileConversationMutationInProgress()) return
    if (state.isGenerating || hasActiveAssistantImageExecution(state.activeChatSessionId)) {
        showStatus("Please close the current role request and then delete the assistant.")
        return
    }
    if (assistantId == AssistantRecord.DEFAULT_ID || state.assistants.size <= 1) {
        showStatus("Default Assistant cannot delete")
        return
    }
    val removed = state.assistants.firstOrNull { it.id == assistantId } ?: return
    val remaining = state.assistants.filterNot { it.id == assistantId }
    val next = if (state.selectedAssistantId == assistantId) {
        remaining.firstOrNull { it.id == AssistantRecord.DEFAULT_ID } ?: remaining.first()
    } else {
        remaining.firstOrNull { it.id == state.selectedAssistantId } ?: remaining.first()
    }
    try {
        assistantStore.saveAssistants(remaining)
    } catch (error: Throwable) {
        store.update {
            it.copy(
                statusMessage = "The deletion of the assistant failed, and neither the assistant nor the association world book was changed: ${error.message?: "Storage Error"}"
            )
        }
        return
    }
    val deletingSelectedAssistant = state.selectedAssistantId == assistantId
    if (deletingSelectedAssistant) assistantStore.saveSelectedAssistantId(next.id)
    val nextModelPreset = currentModelGenerationProfileKey()
        ?.let { key -> modelGenerationProfileStore.loadOrCreate(key, state.params) }
        ?: state.params
    val updatedParams = if (deletingSelectedAssistant) {
        next.toGenerationParams(nextModelPreset)
    } else {
        state.params
    }
    if (deletingSelectedAssistant) GenerationPreferences.persistGenerationParams(application, updatedParams)
    val updatedSessions = state.chatSessions
    store.update {
        it.copy(
            assistants = remaining,
            assistantMemories = it.assistantMemories.filterNot { memory ->
                memory.assistantId == assistantId
            },
            selectedAssistantId = if (deletingSelectedAssistant) next.id else it.selectedAssistantId,
            params = updatedParams,
            chatSessions = updatedSessions,
            statusMessage = "${removed.name}Z"
        )
    }
    scope.launch(Dispatchers.IO) {
        runCatching { chatSessionStore.deleteAssistantMemoryData(assistantId) }
            .onFailure { error ->
                store.update {
                    it.copy(statusMessage = "The assistant was deleted, but the connection memory cleanup failed: ${error.message?: "Storage Error"}")
                }
            }
    }
    queueWorldBookCleanup(WorldBookScope.ASSISTANT, setOf(assistantId))
    // AssistantStore's canonical Room transaction has already committed.
    // The file-backed world-book cleanup is therefore safe to run now.
    cleanupPendingWorldBooksAfterOwnerCommit(
        WorldBookScope.ASSISTANT,
        remaining.mapTo(hashSetOf()) { it.id }
    )
    if (deletingSelectedAssistant) {
        selectAssistant(next.id)
        persistChatSessions(null)
    } else {
        persistChatSessions(updatedSessions)
    }
    scope.launch { chatAppearanceMutex.withLock { cleanupUnusedChatBackgrounds() } }
}

internal suspend fun finishCharacterCardImportFor(
    store: UiStateWriter<AssistantProfileFields>,
    assistantStore: AssistantStore,
    worldBookStore: WorldBookStore,
    chatSessionStore: ChatSessionStore,
    chatSessionPersistenceMutex: Mutex,
    chatSessionPersistenceSequence: AtomicLong,
    getPendingKnowledgeBindings: () -> Map<String, Set<String>>,
    setDurableChatSessions: (List<ChatSessionRecord>) -> Unit,
    chatSessionPersistenceStateLock: Any,
    stageContentImportPreview: suspend (ContentImportPreview) -> Unit,
    conversationMutationBarrierIsActive: () -> Boolean,
    hasActiveAssistantImageExecution: (String?) -> Boolean,
    currentOwnerIsCurrent: () -> Boolean,
    selectAssistant: (String) -> Unit,
    result: CharacterCardParseResult,
    owner: ContentImportOwner,
    commitId: String? = null
): Boolean {
    val success = result as? CharacterCardParseResult.Success ?: run {
        val failure = result as CharacterCardParseResult.Failure
        val nextStep = when (failure.error.code) {
            CharacterCardParseErrorCode.MISSING_CARD_METADATA ->
                "Please confirm that you have selected PNG with chara/ccv3 role card metadata instead of normal pictures."
            CharacterCardParseErrorCode.INVALID_PNG,
            CharacterCardParseErrorCode.PNG_TOO_LARGE ->
                "Please re-export the PNG card or use the JSON file for the same card."
            CharacterCardParseErrorCode.INVALID_CARD_METADATA,
            CharacterCardParseErrorCode.CARD_METADATA_TOO_LARGE ->
                "Use standard Charactor Card v2/v3 to export files; re-export if you come from other applications."
            CharacterCardParseErrorCode.INVALID_JSON,
            CharacterCardParseErrorCode.UNSUPPORTED_CARD,
            CharacterCardParseErrorCode.MISSING_CARD_DATA ->
                "Please import the standard role card JSON (chara_card_v2/chara_card_v3) and try again."
            CharacterCardParseErrorCode.IO_ERROR ->
                "Please re-select the file and allow access to the file."
            else -> "Please try again after using the standard PNG/JSON role card."
        }
        store.update {
            it.copy(statusMessage = "Could not close temporary folder: %s ${failure.error.message} Next steps: ${nextStep}")
        }
        return false
    }
    if (commitId == null) {
        stageContentImportPreview(characterCardPreview(success, owner))
        return true
    }
    val state = store.state.value
    val imported = success.card.toAssistantRecord()
    val now = System.currentTimeMillis()
    val assistant = imported.copy(
        id = commitId,
        name = imported.name.ifBlank { "Import Assistant" }.take(36),
        systemPrompt = imported.systemPrompt.ifBlank { characterCardFallbackSystemPrompt(imported.name) },
        createdAt = now,
        updatedAt = now
    )
    val embeddedWorldBookImport = parseEmbeddedCharacterBook(success.card, assistant.id).let { parsed ->
        parsed.copy(book = parsed.book?.copy(id = "$commitId:world-book"))
    }
    val updatedAssistants = state.assistants.filterNot { it.id == assistant.id } + assistant
    try {
        withContext(Dispatchers.IO) { assistantStore.saveAssistants(updatedAssistants) }
    } catch (error: Throwable) {
        if (error is CancellationException) throw error
        store.update {
            it.copy(statusMessage = "Could not close temporary folder: %s ${error.message?: "Could not Save Role"}")
        }
        return false
    }
    var updatedWorldBooks = state.worldBooks
    var embeddedWorldBookSaveError: String? = null
    embeddedWorldBookImport.book?.let { book ->
        try {
            updatedWorldBooks = withContext(Dispatchers.IO) { worldBookStore.upsert(book) }
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            embeddedWorldBookSaveError = error.message?.trim()?.takeIf(String::isNotBlank)
                ?: "Cannot save to current"
        }
    }
    val currentState = store.state.value
    val selectImportedAssistant = currentOwnerIsCurrent() &&
        !currentState.isGenerating && !conversationMutationBarrierIsActive() &&
        !hasActiveAssistantImageExecution(currentState.activeChatSessionId)
    val updatedSessions = currentState.chatSessions
    store.update {
        it.copy(
            assistants = it.assistants.filterNot { record -> record.id == assistant.id } + assistant,
            chatSessions = updatedSessions,
            worldBooks = updatedWorldBooks,
            statusMessage = buildString {
                append("Imported")
                append(if (success.source == CharacterCardSource.JSON) " JSON " else " PNG ")
                append("Role card:")
                append(assistant.name)
                if (!selectImportedAssistant) {
                    append(";current conversations do not change roles")
                }
                append(embeddedCharacterBookStatusSuffix(embeddedWorldBookImport, embeddedWorldBookSaveError))
            }
        )
    }
    if (selectImportedAssistant) {
        val importStatus = store.state.value.statusMessage
        try {
            selectAssistant(assistant.id)
            if (store.state.value.selectedAssistantId == assistant.id &&
                store.state.value.activeChatSessionId != currentState.activeChatSessionId) {
                store.update { it.copy(statusMessage = importStatus) }
            }
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            store.update {
                it.copy(statusMessage = "${importStatus} ;card saved, automatically switching session failed: ${error.message?: "Please select a role card manually."}")
            }
        }
    }
    val createdSessionId = store.state.value.activeChatSessionId?.takeIf { activeId ->
        currentState.chatSessions.none { it.id == activeId }
    }
    if (createdSessionId != null) {
        try {
            chatSessionPersistenceSequence.incrementAndGet()
            withContext(Dispatchers.IO) {
                chatSessionPersistenceMutex.withLock {
                    val snapshot = store.state.value.chatSessions
                    val liveIds = snapshot.mapTo(hashSetOf()) { it.id }
                    val bindings = synchronized(chatSessionPersistenceStateLock) {
                        getPendingKnowledgeBindings().filterKeys { it in liveIds }.mapValues { (_, ids) -> ids.toSet() }
                    }
                    chatSessionStore.save(snapshot, bindings)
                    setDurableChatSessions(snapshot)
                }
            }
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            store.update {
                it.copy(statusMessage = "${it.statusMessage.orEmpty()} ;card saved but new session saved failed: ${error.message?: "Storage Error"}")
            }
        }
    }
    // Import success depends on the role and its book, not on optional chat navigation.
    return embeddedWorldBookSaveError == null
}

package com.muyuchat.mca

import android.app.Application
import android.net.Uri
import com.muyuchat.core.engine.ChatGeneratedImageRequest
import com.muyuchat.core.engine.ChatMessage
import com.muyuchat.core.engine.Role
import com.muyuchat.feature.chat.ChatMessageIdentity
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private data class MessageDeleteCommit(
    val sessions: List<ChatSessionRecord>,
    val removedRequest: ChatGeneratedImageRequest?
)

internal fun deleteMessageFor(
    store: UiStateWriter<ConversationSessionFields>,
    rejectWhileConversationMutationInProgress: () -> Boolean,
    showStatus: (String) -> Unit,
    isChatImageRequestActive: (ChatGeneratedImageRequest) -> Boolean,
    pendingAssistantImageToolTurns: MutableMap<String, PendingAssistantImageToolTurn>,
    persistConversationMutation: (List<ChatSessionRecord>, ConversationMutationRollbackState) -> Job?,
    target: ChatMessageIdentity
) {
    val state = store.state.value
    if (rejectWhileConversationMutationInProgress()) return
    if (target.conversationId != state.activeChatSessionId) return
    if (!state.canWriteToActiveAssistantSession()) return
    if (state.isGenerating) {
        showStatus("Please stop the current generation and then delete the message")
        return
    }
    val initialIndex = target.resolveIndex(state.messages, state.activeChatSessionId) ?: return
    val removedRequest = state.messages[initialIndex].generatedImageRequest
    if (removedRequest?.let(isChatImageRequestActive) == true) {
        showStatus("This message is still associated with an active photo job, please delete it after the job has ended.")
        return
    }
    val rollback = state.conversationMutationRollbackState()
    // Preserve the legacy unsaved-conversation path: a message list may exist before its
    // durable session id is assigned. The identity then uses null for both sides, and the
    // write below allocates the session id once before the retryable authoritative update.
    val sessionId = target.conversationId ?: UUID.randomUUID().toString()
    val occurredAt = System.currentTimeMillis()
    val applied = store.updateWithResult {
        if (target.conversationId != it.activeChatSessionId ||
            !it.snapshot.canWriteToActiveAssistantSession() ||
            it.isGenerating
        ) return@updateWithResult it to null
        val currentIndex = target.resolveIndex(it.messages, it.activeChatSessionId)
            ?: return@updateWithResult it to null
        val currentRequest = it.messages[currentIndex].generatedImageRequest
        if (currentRequest?.let(isChatImageRequestActive) == true) return@updateWithResult it to null
        val nextMessages = it.messages.filterIndexed { messageIndex, _ -> messageIndex != currentIndex }
        val nextSessions = if (nextMessages.isEmpty()) {
            it.chatSessions.map { session ->
                if (session.id == sessionId) session.copy(
                    messages = emptyList(), contextSummaries = emptyList(),
                    updatedAt = occurredAt
                ) else session
            }
        } else {
            it.chatSessions.upsertSessionFor(
                state = it.snapshot,
                sessionId = sessionId,
                messages = nextMessages,
                assistantId = it.selectedAssistantId,
                modelMode = it.selectedChatBackend.bindingValue(),
                modelId = it.snapshot.currentChatModelId(),
                occurredAt = occurredAt
            )
        }
        it.copy(
            messages = nextMessages,
            activeChatSessionId = sessionId,
            chatSessions = nextSessions,
            promptContextUsage = null,
            statusMessage = "Can not open message"
        ) to MessageDeleteCommit(nextSessions, currentRequest)
    } ?: return
    applied.removedRequest?.let { pendingAssistantImageToolTurns.remove(it.id) }
    persistConversationMutation(applied.sessions, rollback)
}

/**
 * Compatibility entry point for callers that still address a row by index. The index is resolved
 * to a message identity first; all deletion work then goes through [deleteMessageFor].
 */
internal fun deleteMessageAtFor(
    store: UiStateWriter<ConversationSessionFields>,
    rejectWhileConversationMutationInProgress: () -> Boolean,
    showStatus: (String) -> Unit,
    isChatImageRequestActive: (ChatGeneratedImageRequest) -> Boolean,
    pendingAssistantImageToolTurns: MutableMap<String, PendingAssistantImageToolTurn>,
    persistConversationMutation: (List<ChatSessionRecord>, ConversationMutationRollbackState) -> Job?,
    index: Int
) {
    val state = store.state.value
    val target = ChatMessageIdentity.atIndex(
        messages = state.messages,
        conversationId = state.activeChatSessionId,
        index = index
    ) ?: return
    deleteMessageFor(
        store = store,
        rejectWhileConversationMutationInProgress = rejectWhileConversationMutationInProgress,
        showStatus = showStatus,
        isChatImageRequestActive = isChatImageRequestActive,
        pendingAssistantImageToolTurns = pendingAssistantImageToolTurns,
        persistConversationMutation = persistConversationMutation,
        target = target
    )
}

internal fun deleteLastConversationTurnFor(
    store: UiStateWriter<ConversationWorkflowFields>,
    rejectWhileConversationMutationInProgress: () -> Boolean,
    showStatus: (String) -> Unit,
    isChatImageRequestActive: (ChatGeneratedImageRequest) -> Boolean,
    pendingAssistantImageToolTurns: MutableMap<String, PendingAssistantImageToolTurn>,
    persistConversationMutation: (List<ChatSessionRecord>, ConversationMutationRollbackState, Boolean) -> Job?
) {
    ChatWorkflowCoordinator(
        store = store,
        rejectWhileConversationMutationInProgress = rejectWhileConversationMutationInProgress,
        showStatus = showStatus,
        isChatImageRequestActive = isChatImageRequestActive,
        pendingAssistantImageToolTurns = pendingAssistantImageToolTurns,
        persistConversationMutation = persistConversationMutation
    ).deleteLastConversationTurn()
}

internal fun newChatForAssistantFor(
    store: UiStateWriter<ConversationSessionFields>,
    rejectWhileConversationMutationInProgress: () -> Boolean,
    hasActiveAssistantImageExecution: (String?) -> Boolean,
    showStatus: (String) -> Unit,
    invalidatePendingChatImagePreparation: () -> Unit,
    cancelActiveWebSearch: () -> Unit,
    bumpContentImportSelectionRevision: () -> Unit,
    markLocalConversationContextInvalid: () -> Unit,
    persistChatSessions: (List<ChatSessionRecord>) -> Job?,
    assistant: AssistantRecord?,
    bindDefaultModel: Boolean = false
): Boolean {
    val state = store.state.value
    if (rejectWhileConversationMutationInProgress()) return false
    if (hasActiveAssistantImageExecution(state.activeChatSessionId)) {
        showStatus("The role picture request has not been completed and please confirm, cancel or wait for the end of the task.")
        return false
    }
    if (state.isGenerating) {
        showStatus("Please stop the current generation and create a new dialogue")
        return false
    }
    invalidatePendingChatImagePreparation()
    cancelActiveWebSearch()
    bumpContentImportSelectionRevision()
    val defaultModelMode = assistant
        ?.takeIf { bindDefaultModel && !it.defaultModelId.isNullOrBlank() }
        ?.defaultModelMode
        ?.normalizedAssistantModelMode()
    val targetAssistant = assistant ?: state.selectedAssistant() ?: return false
    val modelMode = defaultModelMode?.takeUnless { it == ASSISTANT_MODEL_MODE_FOLLOW_CURRENT }
        ?: state.selectedChatBackend.bindingValue()
    val modelId = if (defaultModelMode != null && defaultModelMode != ASSISTANT_MODEL_MODE_FOLLOW_CURRENT) {
        targetAssistant.defaultModelId
    } else {
        state.currentChatModelId()
    }
    val greetingSession = targetAssistant.newConversationSession(
        modelMode = modelMode,
        modelId = modelId
    )
    val committed = store.updateAndGet {
        val sessionsToPersist = (listOf(greetingSession) + it.chatSessions).sortedForHistory()
        it.copy(
            messages = greetingSession.messages,
            input = "",
            activeChatSessionId = greetingSession.id,
            selectedAssistantId = targetAssistant.id,
            chatSessions = sessionsToPersist,
            browserTask = it.browserTask?.let { task ->
                com.muyuchat.feature.chat.BrowserTaskStateMachine.cancel(task, "Conversation owner changed")
            },
            contextCompressionPending = false,
            selectedKnowledgeBaseIds = emptySet(),
            promptContextUsage = null,
            statusMessage = "New Dialogue"
        )
    }
    persistChatSessions(committed.chatSessions)
    markLocalConversationContextInvalid()
    return true
}

internal fun branchMixedChatSessionFor(
    store: UiStateWriter<ConversationSessionFields>,
    rejectWhileConversationMutationInProgress: () -> Boolean,
    hasActiveAssistantImageExecution: (String?) -> Boolean,
    persistChatSessions: (List<ChatSessionRecord>) -> Job?,
    selectChatSession: (String) -> Unit,
    sessionId: String,
    assistantId: String
) {
    val state = store.state.value
    if (rejectWhileConversationMutationInProgress() || state.isGenerating) return
    val source = state.chatSessions.firstOrNull { it.id == sessionId && it.mixedAssistantHistory } ?: return
    val assistant = state.assistants.firstOrNull { it.id == assistantId } ?: return
    if (hasActiveAssistantImageExecution(state.activeChatSessionId)) return
    val now = System.currentTimeMillis()
    val branch = ChatSessionRecord(
        id = UUID.randomUUID().toString(),
        title = "${source.title.take(48)} • Branches",
        messages = emptyList(),
        manualTitle = true,
        updatedAt = now,
        assistantId = assistant.id,
        assistantSnapshot = assistant.toConversationSnapshot(now),
        modelMode = state.selectedChatBackend.bindingValue(),
        modelId = state.currentChatModelId()
    )
    val sessions = (listOf(branch) + state.chatSessions).sortedForHistory()
    store.update { current -> current.copy(chatSessions = sessions) }
    persistChatSessions(sessions)
    selectChatSession(branch.id)
}

internal fun deleteChatSessionFor(
    store: UiStateWriter<ConversationSessionFields>,
    scope: CoroutineScope,
    rejectWhileConversationMutationInProgress: () -> Boolean,
    showStatus: (String) -> Unit,
    hasActiveAssistantImageExecution: (String?) -> Boolean,
    manualContextCompressionRequests: ContextCompressionRequestStore,
    pendingAssistantImageToolTurns: MutableMap<String, PendingAssistantImageToolTurn>,
    queueWorldBookCleanup: (WorldBookScope, Set<String>) -> Unit,
    persistConversationMutation: (List<ChatSessionRecord>, ConversationMutationRollbackState) -> Job?,
    chatImageToolAuthorizationStore: ChatImageToolAuthorizationStore,
    cleanupUnusedChatBackgrounds: suspend () -> Unit,
    sessionId: String
) {
    val state = store.state.value
    if (rejectWhileConversationMutationInProgress()) return
    if (state.isGenerating) {
        showStatus("Stop the current generation before deleting chat history.")
        return
    }
    val session = state.chatSessions.firstOrNull { it.id == sessionId } ?: return
    if (hasActiveAssistantImageExecution(sessionId) || state.imageJobs.any { job ->
            job.spec?.chatSessionId == sessionId && !job.status.terminal
        }
    ) {
        showStatus("The dialogue still has photographic tasks in progress, and please wait until the end of the mission to delete them.")
        return
    }
    val rollback = state.conversationMutationRollbackState()
    val isActive = state.activeChatSessionId == sessionId
    val replacement = if (isActive) state.selectedAssistant()?.newConversationSession(
        modelMode = state.selectedChatBackend.bindingValue(),
        modelId = state.currentChatModelId()
    ) else null
    val remaining = (state.chatSessions.filterNot { it.id == sessionId } + listOfNotNull(replacement))
        .sortedForHistory()
    manualContextCompressionRequests.clear(sessionId)
    store.update {
        it.copy(
            chatSessions = remaining,
            messages = if (isActive) replacement?.messages.orEmpty() else it.messages,
            input = if (isActive) "" else it.input,
            activeChatSessionId = if (isActive) replacement?.id else it.activeChatSessionId,
            browserTask = it.browserTask?.let { task ->
                if (task.sessionId == sessionId) {
                    com.muyuchat.feature.chat.BrowserTaskStateMachine.cancel(task, "Conversation deleted")
                } else task
            },
            selectedKnowledgeBaseIds = if (isActive) emptySet() else it.selectedKnowledgeBaseIds,
            promptContextUsage = if (isActive) null else it.promptContextUsage,
            contextCompressionPending = if (isActive) false else it.contextCompressionPending,
            statusMessage = "Deleting Dialogue Record"
        )
    }
    pendingAssistantImageToolTurns.entries.removeIf { entry ->
        entry.value.chatSessionId == sessionId
    }
    queueWorldBookCleanup(WorldBookScope.CHAT, setOf(sessionId))
    persistConversationMutation(remaining, rollback)
    scope.launch(Dispatchers.IO) {
        chatImageToolAuthorizationStore.remove(sessionId)
    }
    scope.launch { cleanupUnusedChatBackgrounds() }
}

internal fun renameChatSessionFor(
    store: UiStateWriter<ConversationSessionFields>,
    rejectWhileConversationMutationInProgress: () -> Boolean,
    showStatus: (String) -> Unit,
    persistChatSessions: (List<ChatSessionRecord>) -> Job?,
    sessionId: String,
    title: String
) {
    if (rejectWhileConversationMutationInProgress()) return
    val cleanTitle = title.trim().take(48)
    if (cleanTitle.isBlank()) {
        showStatus("Title cannot be empty")
        return
    }
    val occurredAt = System.currentTimeMillis()
    val committed = store.updateAndGet { state ->
        val updatedSessions = state.chatSessions.map { session ->
            if (session.id == sessionId) {
                session.copy(
                    title = cleanTitle,
                    manualTitle = true,
                    updatedAt = occurredAt
                )
            } else {
                session
            }
        }.sortedForHistory()
        state.copy(
            chatSessions = updatedSessions,
            statusMessage = "Renamed Dialogue"
        )
    }
    persistChatSessions(committed.chatSessions)
}

internal fun toggleChatSessionPinnedFor(
    store: UiStateWriter<ConversationSessionFields>,
    rejectWhileConversationMutationInProgress: () -> Boolean,
    persistChatSessions: (List<ChatSessionRecord>) -> Job?,
    sessionId: String
) {
    if (rejectWhileConversationMutationInProgress()) return
    val occurredAt = System.currentTimeMillis()
    val committed = store.updateAndGet { state ->
        val pinned = state.chatSessions.firstOrNull { it.id == sessionId }?.let { !it.pinned } ?: false
        val updatedSessions = state.chatSessions.map { session ->
            if (session.id == sessionId) {
                session.copy(
                    pinned = pinned,
                    updatedAt = occurredAt
                )
            } else {
                session
            }
        }.sortedForHistory()
        state.copy(
            chatSessions = updatedSessions,
            statusMessage = if (pinned) "_Other Organiser" else "Untopted"
        )
    }
    persistChatSessions(committed.chatSessions)
}

internal fun clearChatHistoryFor(
    store: UiStateWriter<ConversationSessionFields>,
    scope: CoroutineScope,
    rejectWhileConversationMutationInProgress: () -> Boolean,
    showStatus: (String) -> Unit,
    hasActiveAssistantImageExecution: (String?) -> Boolean,
    manualContextCompressionRequests: ContextCompressionRequestStore,
    queueWorldBookCleanup: (WorldBookScope, Set<String>) -> Unit,
    pendingAssistantImageToolTurns: MutableMap<String, PendingAssistantImageToolTurn>,
    persistConversationMutation: (
        List<ChatSessionRecord>,
        ConversationMutationRollbackState,
        (() -> Unit)?,
        (() -> Unit)?
    ) -> Job?,
    chatImageToolAuthorizationStore: ChatImageToolAuthorizationStore
): Job? {
    val state = store.state.value
    if (rejectWhileConversationMutationInProgress()) return null
    if (state.isGenerating) {
        showStatus("Please stop the current generation and clear the history.")
        return null
    }
    if (state.chatSessions.any { session -> hasActiveAssistantImageExecution(session.id) } ||
        state.imageJobs.any { job -> job.spec?.chatSessionId != null && !job.status.terminal }
    ) {
        showStatus("There are still role picture missions in progress, and please wait until the end of the mission to clear the history.")
        return null
    }
    val rollback = state.conversationMutationRollbackState()
    val freshSession = state.selectedAssistant()?.newConversationSession(
        modelMode = state.selectedChatBackend.bindingValue(),
        modelId = state.currentChatModelId()
    )
    manualContextCompressionRequests.clearAll()
    store.update {
        it.copy(
            chatSessions = listOfNotNull(freshSession),
            messages = freshSession?.messages.orEmpty(),
            input = "",
            activeChatSessionId = freshSession?.id,
            browserTask = it.browserTask?.let { task ->
                com.muyuchat.feature.chat.BrowserTaskStateMachine.cancel(task, "Conversation history cleared")
            },
            selectedKnowledgeBaseIds = emptySet(),
            promptContextUsage = null,
            contextCompressionPending = false
        )
    }
    queueWorldBookCleanup(
        WorldBookScope.CHAT,
        state.chatSessions.mapTo(hashSetOf()) { it.id }
    )
    pendingAssistantImageToolTurns.clear()
    val persistenceJob = persistConversationMutation(
        listOfNotNull(freshSession),
        rollback,
        {
            store.update { current -> current.copy(statusMessage = "Cleared Chat Record") }
        },
        null
    )
    scope.launch(Dispatchers.IO) {
        chatImageToolAuthorizationStore.prune(emptyList())
    }
    return persistenceJob
}

internal fun chatSessionExportFileNameFor(
    store: UiStateReadPort,
    sessionId: String
): String {
    val session = store.state.value.chatSessions.firstOrNull { it.id == sessionId }
    val title = safeChatExportTitle(session?.title)
    return "mca-$title-${System.currentTimeMillis()}.md"
}

internal fun exportChatSessionFor(
    store: UiStatusWriter,
    scope: CoroutineScope,
    application: Application,
    fail: (String) -> Unit,
    sessionId: String,
    uri: Uri
) {
    scope.launch(Dispatchers.IO) {
        runCatching {
            val session = store.state.value.chatSessions.firstOrNull { it.id == sessionId }
                ?: error("No dialogue found for export")
            val markdown = session.toMarkdown()
            application.contentResolver.openOutputStream(uri)?.use { stream ->
                stream.write(markdown.toByteArray(Charsets.UTF_8))
            } ?: error("Could not write to the selected location.")
            session
        }.onSuccess { session ->
            store.showStatus("_Other Organiser ${session.title}")
        }.onFailure { error ->
            fail("Dialogue export failed: ${error.message}")
        }
    }
}

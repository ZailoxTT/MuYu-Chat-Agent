package com.muyuchat.mca

import android.app.Application
import androidx.lifecycle.viewModelScope
import com.muyuchat.core.engine.ChatGeneratedImageRequest
import com.muyuchat.core.engine.ChatMessage
import com.muyuchat.core.engine.ChatRequest
import com.muyuchat.core.engine.ContextCompressionSettings
import com.muyuchat.core.engine.ContextCompressionTrigger
import com.muyuchat.core.engine.Role
import com.muyuchat.core.engine.compressChatRequestContext
import com.muyuchat.core.engine.localContextWindowAdmission
import com.muyuchat.feature.chat.ChatMessageIdentity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Coordinates chat conversation workflow mutations, including turn deletion and rollbacks.
 */
internal class ChatWorkflowCoordinator(
    private val store: UiStateWriter<ConversationWorkflowFields>,
    private val rejectWhileConversationMutationInProgress: () -> Boolean,
    private val showStatus: (String) -> Unit,
    private val isChatImageRequestActive: (ChatGeneratedImageRequest) -> Boolean = ::isChatImageRequestActive,
    private val pendingAssistantImageToolTurns: MutableMap<String, PendingAssistantImageToolTurn>,
    private val persistConversationMutation: (List<ChatSessionRecord>, ConversationMutationRollbackState, Boolean) -> Job?
) {
    private val chatImageSubmissionPreflight = AtomicBoolean(false)

    /**
     * Deletes the last conversation turn (user prompt and corresponding assistant response).
     *
     * Calculates message indices for the last turn, updates UI state, cancels/removes pending
     * image tasks, updates session summaries, and commits durable mutation preserving reusable native prefix.
     */
    fun deleteLastConversationTurn(
        chatSessionId: String? = null,
        expectedTarget: ChatMessageIdentity? = null
    ): Boolean {
        val state = store.state.value
        if (rejectWhileConversationMutationInProgress()) return false
        if (expectedTarget != null) {
            val targetIndex = expectedTarget.resolveIndex(state.messages, state.activeChatSessionId)
            val lastAssistant = state.messages.indexOfLast { it.role == Role.ASSISTANT }
            if (targetIndex == null || targetIndex != lastAssistant) return false
        }
        if (!state.canWriteToActiveAssistantSession()) return false
        if (state.isGenerating) {
            showStatus("Please stop the current generation and delete this round")
            return false
        }
        val prune = state.messages.pruneLastConversationTurn()
        if (prune == null) {
            showStatus("No current round of dialogue to delete")
            return false
        }
        val lastUserIndex = state.messages.indexOfLast { it.role == Role.USER }
        val lastAssistantIndex = state.messages.indexOfLast { it.role == Role.ASSISTANT }
        val removedEndIndex = if (lastAssistantIndex > lastUserIndex) lastAssistantIndex else lastUserIndex
        val removedRequests = if (lastUserIndex >= 0 && removedEndIndex >= lastUserIndex) {
            state.messages.subList(lastUserIndex, removedEndIndex + 1)
                .mapNotNull { it.generatedImageRequest }
        } else emptyList()
        if (removedRequests.any(isChatImageRequestActive)) {
            showStatus("This round is still associated with an active photo job, and please delete it after the task has ended.")
            return false
        }
        val rollback = state.conversationMutationRollbackState()
        val sessionId = chatSessionId ?: state.activeChatSessionId ?: UUID.randomUUID().toString()
        val occurredAt = System.currentTimeMillis()
        val committed = store.updateAndGet {
            val updatedSessions = if (prune.messages.isEmpty()) {
                it.chatSessions.map { session ->
                    if (session.id == sessionId) session.copy(
                        messages = emptyList(),
                        contextSummaries = emptyList(),
                        updatedAt = occurredAt
                    ) else session
                }
            } else {
                it.chatSessions.upsertSessionFor(
                    state = it.snapshot,
                    sessionId = sessionId,
                    messages = prune.messages,
                    assistantId = it.selectedAssistantId,
                    modelMode = it.selectedChatBackend.bindingValue(),
                    modelId = it.snapshot.currentChatModelId(),
                    occurredAt = occurredAt
                )
            }
            it.copy(
                messages = prune.messages,
                activeChatSessionId = sessionId,
                chatSessions = updatedSessions,
                promptContextUsage = null,
                statusMessage = "_Other Organiser"
            )
        }
        removedRequests.forEach { pendingAssistantImageToolTurns.remove(it.id) }
        persistConversationMutation(
            committed.chatSessions,
            rollback,
            true // preserveReusableNativePrefix = true
        )
        return true
    }

    fun sendMessage(viewModel: MainViewModel): Boolean {
        val state = store.current
        if (rejectWhileConversationMutationInProgress()) return false
        if (viewModel.assistantImageContinuationCoordinator.hasUnresolvedAssistantImageToolTurn(state.activeChatSessionId)) {
            showStatus("Please confirm, cancel or wait for the last image requested.")
            return false
        }
        val preparedInput = viewModel.prepareChatInput(state)
        if ((preparedInput.text.isBlank() && preparedInput.imageAttachments.isEmpty()) || state.isGenerating) return false
        if (preparedInput.imageAttachments.size > 1) {
            if (!chatImageSubmissionPreflight.compareAndSet(false, true)) return false
            viewModel.viewModelScope.launch(Dispatchers.IO) {
                // The composer already performs an asynchronous dedup pass, but keep a final
                // model-boundary check here as well. This protects message persistence and the
                // actual runner input if a picker/import callback races that UI preflight.
                val uniqueAttachments = preparedInput.imageAttachments
                    .deduplicatedVisionAttachmentsForSend(viewModel.getApplication<Application>())
                withContext(Dispatchers.Main.immediate) {
                    val current = store.current
                    if (current.input != state.input || current.isGenerating) return@withContext
                    sendPreparedMessageAsync(viewModel, current, preparedInput.copy(imageAttachments = uniqueAttachments))
                }
            }.invokeOnCompletion {
                chatImageSubmissionPreflight.set(false)
            }
            return true
        }
        return sendPreparedMessage(viewModel, state, preparedInput)
    }

    internal fun sendPreparedMessage(
        viewModel: MainViewModel,
        state: MainUiState,
        preparedInput: PreparedChatInput
    ): Boolean {
        if (!chatImageSubmissionPreflight.compareAndSet(false, true)) return false
        viewModel.viewModelScope.launch {
            try {
                sendPreparedMessageAsync(viewModel, state, preparedInput)
            } finally {
                chatImageSubmissionPreflight.set(false)
            }
        }
        return true
    }

    internal suspend fun sendPreparedMessageAsync(
        viewModel: MainViewModel,
        state: MainUiState,
        preparedInput: PreparedChatInput
    ) {
        if (rejectWhileConversationMutationInProgress()) return
        if (!state.canWriteToActiveAssistantSession()) {
            showStatus("The role of this dialogue is unclear or has been removed, and please view and branch manually in history.")
            return
        }
        if (viewModel.assistantImageContinuationCoordinator.hasUnresolvedAssistantImageToolTurn(state.activeChatSessionId)) {
            showStatus("Please confirm, cancel or wait for the last image requested.")
            return
        }
        if ((preparedInput.text.isBlank() && preparedInput.imageAttachments.isEmpty()) || state.isGenerating) return
        // Reject unsupported image input before creating/persisting a chat turn.
        // Previously the request was first saved and marked as generating, then
        // failed deeper in startGeneration. Besides confusing users, that sent
        // stale/unsupported image state closer to native runtimes and made a
        // repeated tap look like a duplicate-image submission.
        if (preparedInput.imageAttachments.isNotEmpty()) {
            if (state.selectedChatBackend == ChatBackend.CLOUD) {
                val cloud = state.selectedChatCloudConfig()?.normalized()
                val unavailable = when {
                    cloud == null || !cloud.configured -> "Please configure and select cloud chat models before sending pictures."
                    !cloud.supportsVision -> "The current cloud model does not open the image input. Please enter the picture for this model in the model management and try again."
                    else -> null
                }
                if (unavailable != null) {
                    showStatus(unavailable)
                    return
                }
            } else if (!isLocalVisionRunnerAvailable(viewModel.visionAttachmentPort)) {
                val unavailable = localVisionUnavailableReason(
                    state, runCatching { viewModel.runtimeAssembly.nativeStatsJson() }.getOrNull()
                )
                store.showStatus(unavailable)
                return
            }
        }
        if (hasExplicitChatImageCommand(preparedInput.text)) {
            if (preparedInput.imageAttachments.isNotEmpty() ||
                preparedInput.text.containsFileAttachmentMarker()
            ) {
                store.update {
                    it.copy(statusMessage = "A chat chart does not support an attached picture or file as a reference. Please remove the attachment and send the /image image description.")
                }
                return
            }
            val imageIntent = parseExplicitChatImageIntent(preparedInput.text)
            if (imageIntent == null) {
                showStatus("Please enter a description of the picture after /image, and send it again.")
                return
            }
            viewModel.hostSendChatImageRequestWithPromptBridge(
                visibleUserText = preparedInput.text,
                prompt = imageIntent.sourceText,
                requestedOutputCount = classifyChatImageIntent(preparedInput.text).requestedOutputCount
            )
            return
        }
        if (preparedInput.imageAttachments.isEmpty() &&
            !preparedInput.text.containsFileAttachmentMarker()
        ) {
            val lastImageRequest = state.messages.asReversed().firstNotNullOfOrNull {
                it.generatedImageRequest
            }
            val imageDecision = classifyChatImageIntent(
                preparedInput.text,
                ChatImageIntentContext(
                    sessionId = state.activeChatSessionId,
                    lastImageRequestId = lastImageRequest?.id,
                    lastImageSessionId = state.activeChatSessionId,
                    recentText = state.messages.takeLast(8).map { it.content },
                    characterName = state.activeAssistantSnapshot()?.name ?: state.selectedAssistant()?.name
                )
            )
            when (imageDecision.route) {
                ChatImageIntentRoute.GENERATE -> {
                    imageDecision.intent?.let { intent ->
                        viewModel.hostSendChatImageRequestWithPromptBridge(
                            visibleUserText = preparedInput.text,
                            prompt = intent.sourceText,
                            requestedOutputCount = imageDecision.requestedOutputCount
                        )
                        return
                    }
                }
                ChatImageIntentRoute.AMBIGUOUS -> {
                    val actionId = UUID.randomUUID().toString()
                    viewModel.container.runtimeAdmission.pendingChatImageAction = PendingChatImageAction(
                        id = actionId,
                        kind = com.muyuchat.feature.chat.ChatImageActionKind.AMBIGUOUS,
                        visibleUserText = preparedInput.text,
                        requestedOutputCount = imageDecision.requestedOutputCount,
                        stillOwned = {
                            val current = store.current
                            current.activeChatSessionId == state.activeChatSessionId &&
                                current.messages == state.messages &&
                                current.input == state.input &&
                                current.selectedChatBackend == state.selectedChatBackend &&
                                current.selectedImageBackend == state.selectedImageBackend
                        }
                    )
                    store.update {
                        it.copy(
                            pendingChatImageActionDraft = com.muyuchat.feature.chat.ChatImageActionDraftUi(
                                id = actionId,
                                sourceText = preparedInput.text,
                                kind = com.muyuchat.feature.chat.ChatImageActionKind.AMBIGUOUS,
                                reason = "This sentence may be a photo request. Select the current round operation or edit the description first."
                            ),
                            statusMessage = null
                        )
                    }
                    return
                }
                ChatImageIntentRoute.CHAT -> Unit
            }
        }
        if (viewModel.activeImageGenerationBackend == ImageBackend.LOCAL &&
            viewModel.activeImageGenerationJobId != null &&
            state.selectedChatBackend == ChatBackend.LOCAL
        ) {
            store.update {
                it.copy(statusMessage = "Local drawings are running, please wait for the picture to be finished or stopped before starting local chats to avoid equipment memory conflicts.")
            }
            return
        }
        val assistantSnapshot = state.activeAssistantSnapshot()
            ?: state.selectedAssistant()?.toConversationSnapshot()
        val conversationParams = assistantSnapshot?.applyTo(state.params) ?: state.params
        val conversationAssistantId = assistantSnapshot?.assistantId ?: state.selectedAssistantId
        val characterMemoryContext = if (state.assistants.any {
                it.id == conversationAssistantId && it.memoryEnabled
            }) {
            withContext(Dispatchers.IO) {
                buildCharacterMemoryContext(
                    assistantId = conversationAssistantId,
                    memories = viewModel.chatSessionStore.loadMemories(conversationAssistantId),
                    pendingTurns = viewModel.chatSessionStore.loadMemoryTurns(conversationAssistantId),
                    currentSessionId = state.activeChatSessionId
                )
            }
        } else ""
        val user = ChatMessage(
            role = Role.USER,
            content = preparedInput.text.ifBlank {
                if (preparedInput.imageAttachments.isNotEmpty()) "Please describe this picture." else ""
            },
            imageAttachments = preparedInput.imageAttachments
        )
        // Context compression must run before the first admission decision.  The
        // old ordering rejected an over-budget request (or let a trimmed
        // request proceed without using that trimmed list) before the automatic
        // compression policy could fold historical turns.  Build a logical
        // request first, compress it in memory, then rebuild runtime context
        // and perform the final safety admission.  The persisted conversation
        // remains untouched; only the request crossing the runtime boundary is
        // compressed/trimmed.
        val preflightMessages = state.messages + user
        val preflightContext = withContext(Dispatchers.IO) { viewModel.chatContextComposer.compose(
            messages = preflightMessages,
            params = conversationParams,
            assistantId = conversationAssistantId,
            chatSessionId = state.activeChatSessionId,
            knowledgeBaseIds = state.selectedKnowledgeBaseIds,
            fileContextEnabled = assistantSnapshot?.fileContextEnabled
                ?: state.selectedAssistant()?.fileContextEnabled
                ?: true
        ) }
        val preflightRequest = ChatRequest(
            messages = preflightMessages,
            params = conversationParams,
            protectedMessageIds = preflightMessages.filter(ChatMessage::pinned).mapTo(hashSetOf()) { it.id },
            runtimeSystemContext = listOf(preflightContext.runtimeSystemContext, characterMemoryContext)
                .filter(String::isNotBlank).joinToString("\n\n")
        )
        val initialAdmission = localContextWindowAdmission(preflightRequest)
        val preflightCompression = compressChatRequestContext(
            request = preflightRequest,
            settings = ContextCompressionSettings(
                threshold = viewModel.contextCompressionCoordinator.loadContextCompressionThreshold(),
                keepRecentMessages = 8
            ),
            // Force a compression attempt when the first safety decision is a
            // rejection.  This matters when the conservative token estimate is
            // below the configured threshold but runtime bytes/code points are
            // already over the window.
            trigger = if (initialAdmission.isAccepted) {
                ContextCompressionTrigger.AUTOMATIC
            } else {
                ContextCompressionTrigger.MANUAL
            }
        )
        val compressedPreflightMessages = preflightCompression.request.messages
        val rebuiltPreflightContext = withContext(Dispatchers.IO) { viewModel.chatContextComposer.compose(
            messages = compressedPreflightMessages,
            params = conversationParams,
            assistantId = conversationAssistantId,
            chatSessionId = state.activeChatSessionId,
            knowledgeBaseIds = state.selectedKnowledgeBaseIds,
            fileContextEnabled = assistantSnapshot?.fileContextEnabled
                ?: state.selectedAssistant()?.fileContextEnabled
                ?: true
        ) }
        val finalPreflightRequest = preflightCompression.request.copy(
            runtimeSystemContext = listOf(rebuiltPreflightContext.runtimeSystemContext, characterMemoryContext)
                .filter(String::isNotBlank).joinToString("\n\n")
        )
        val admission = localContextWindowAdmission(finalPreflightRequest)
        if (!admission.isAccepted) {
            store.update {
                it.copy(
                    statusMessage = if (state.input.containsFileAttachmentMarker()) {
                        "The current document contains more than the context of the model, and the message is not sent. Please import the long file into the knowledge base before asking questions."
                    } else {
                        admission.userMessage
                            ?: "The current input cannot be placed in the safety context of the machine. Please shorten and try again."
                    }
                )
            }
            return
        }
        val currentOwner = store.current
        if (currentOwner.activeChatSessionId != state.activeChatSessionId ||
            !currentOwner.canWriteToActiveAssistantSession() ||
            currentOwner.input != state.input || currentOwner.messages != state.messages ||
            currentOwner.selectedAssistantId != state.selectedAssistantId ||
            currentOwner.assistants != state.assistants ||
            currentOwner.assistantMemories != state.assistantMemories ||
            currentOwner.selectedKnowledgeBaseIds != state.selectedKnowledgeBaseIds ||
            currentOwner.worldBooks != state.worldBooks || currentOwner.params != state.params ||
            currentOwner.selectedChatBackend != state.selectedChatBackend ||
            currentOwner.loadedModelId != state.loadedModelId ||
            currentOwner.selectedCloudChatModelId != state.selectedCloudChatModelId || currentOwner.isGenerating
        ) return
        viewModel.discardPendingAssistantOutput()
        val assistant = ChatMessage(Role.ASSISTANT, "")
        val fallbackSessionId = UUID.randomUUID().toString()
        val occurredAt = System.currentTimeMillis()
        val promptContextUsage = viewModel.contextCompressionCoordinator.promptContextUsageFor(
            plan = rebuiltPreflightContext,
            admission = admission,
            params = conversationParams
        )
        val (sessionsToPersist, chatSessionIdForKnowledgeBinding, selectedKnowledgeBaseIdsForBinding) = store.updateWithResult {
            val sessionId = it.activeChatSessionId ?: fallbackSessionId
            val messages = it.messages + user + assistant
            val sessionsToPersist = it.chatSessions.upsertSessionFor(
                state = it.snapshot,
                sessionId = sessionId,
                messages = messages,
                assistantId = conversationAssistantId,
                assistantSnapshot = assistantSnapshot,
                modelMode = it.selectedChatBackend.bindingValue(),
                modelId = it.snapshot.currentChatModelId(),
                occurredAt = occurredAt
            )
            it.copy(
                input = "",
                messages = messages,
                activeChatSessionId = sessionId,
                chatSessions = sessionsToPersist,
                isGenerating = true,
                promptContextUsage = promptContextUsage,
                statusMessage = null,
                generationPhase = null,
                generationTokenProgress = null,
                generationPersistProgress = null,
                generationStats = null
            ) to Triple(sessionsToPersist, sessionId, it.selectedKnowledgeBaseIds)
        }
        viewModel.hostPersistChatSessions(
            sessions = sessionsToPersist,
            knowledgeBinding = chatSessionIdForKnowledgeBinding?.let { sessionId ->
                sessionId to selectedKnowledgeBaseIdsForBinding
            }
        )

        // Retain originals for source IDs while carrying the exact admitted preflight snapshot.
        viewModel.startGenerationFromCoordinator(
            preflightMessages,
            preflightCompression = preflightCompression.copy(request = finalPreflightRequest)
        )
    }
}

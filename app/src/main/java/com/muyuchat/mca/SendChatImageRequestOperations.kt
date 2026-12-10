package com.muyuchat.mca

import com.muyuchat.core.engine.ChatGeneratedImageRequest
import com.muyuchat.core.engine.ChatGeneratedImageStatus
import com.muyuchat.core.engine.ChatMessage
import com.muyuchat.core.engine.Role
import java.io.File
import java.util.UUID

/**
 * The chat-image send path: one turn of "the user asked for an image" from the composer to the
 * admitted image job.
 *
 * ## Where this comes from
 *
 * This is `MainViewModel.sendChatImageRequest` moved out whole. The body below is the original body
 * verbatim; the only edits are the sixteen ViewModel members it reached for, each replaced by the
 * matching [SendChatImageRequestPort] call (`_uiState`, one member, becomes the read/transaction
 * pair above). No condition, no ordering, no wording and no exception
 * type was touched -- the four early returns and their exact status strings, the single
 * `_uiState.update` transaction that appends the user turn and the assistant placeholder together,
 * the `upsertSession`/`persistChatSessions` pair and the admit/reject fan-out all stay where they
 * were and run in the same order.
 *
 * ## Why it is synchronous
 *
 * The original was a plain `fun` with no `withContext` and no `.launch` of its own; the caller that
 * runs it on `Dispatchers.IO` keeps doing that. Making this `suspend` would move a dispatcher choice
 * in here and re-time the publish, which is the change this refactor must not make.
 *
 * ## What the port is for
 *
 * The member is an orchestrator, so the port is exactly the set of collaborators and state
 * derivations it actually used -- one member each, nothing else:
 *
 * * `_uiState` becomes [SendChatImageRequestPort.uiState] + [SendChatImageRequestPort.updateUiState]
 *   (two members, because reading the state and applying the one atomic transaction are different
 *   operations and `update` must keep `MutableStateFlow.update` semantics);
 * * the six decisions the member asked the ViewModel for -- writability, the assistant snapshot,
 *   the selected assistant, the selected local image model, the selected cloud image config, the
 *   current chat model id -- are passed the state they are asked about, so the port stays a
 *   function of its argument instead of a second copy of shell state;
 * * the nine collaborators it drove -- `showStatus`, `rejectWhileConversationMutationInProgress`,
 *   `chatImageSubmissionBlockMessage`, `chatImageOptionsForCurrentSelection`, `List.upsertSession`,
 *   `persistChatSessions`, `enqueueImageGeneration`, `updateChatGeneratedImageRequest`,
 *   `updateChatImageRequestFromJob` -- keep their original signatures, including the optional
 *   parameters the original call site relied on.
 *
 * ## Failure semantics, preserved exactly
 *
 * The original let three different things happen, and so does this:
 *
 * * a failure from [SendChatImageRequestPort.chatImageOptionsForCurrentSelection] is caught by the
 *   same `runCatching`/`getOrElse`, which restores the composer draft and publishes
 *   `error.message.orEmpty()` -- including the empty string for a null message;
 * * a failure from [SendChatImageRequestPort.enqueueImageGeneration] is *not* caught here, exactly
 *   as before: it propagates to the caller, which owns the try boundary;
 * * a rejected admission (`false`) is not an exception: the request is rewritten to `FAILED` with
 *   whatever status the port published while admitting, the fallback wording
 *   `"无法开始图片生成，请检查已选模型。"` when it published none, and the composer draft is restored
 *   only when the session is still the active one and the draft is still blank.
 */
internal interface SendChatImageRequestPort {

    /** The current shell state, always read fresh at the moment of the call. */
    fun uiState(): MainUiState

    /**
     * Applies one atomic state transaction.
     *
     * Must keep `MutableStateFlow.update` semantics: the transform may run more than once under
     * contention, and the returned state is what gets published.
     */
    fun <Result> updateUiStateWithResult(transform: (SendChatImageFields) -> Pair<SendChatImageFields, Result>): Result

    fun updateUiState(transform: (SendChatImageFields) -> SendChatImageFields) {
        updateUiStateWithResult { transform(it) to Unit }
    }

    /** The single-writer funnel for the transient status line. */
    fun showStatus(message: String)

    /** True while a previous conversation mutation is still committing. */
    fun rejectWhileConversationMutationInProgress(): Boolean

    /** Why this send must not start, or null when it may. */
    fun chatImageSubmissionBlockMessage(state: MainUiState): String?

    /** Whether the active session belongs to the selected assistant and is not read-only. */
    fun canWriteToActiveAssistantSession(state: MainUiState): Boolean

    /** The active session's frozen assistant snapshot, when it has one. */
    fun activeAssistantSnapshot(state: MainUiState): AssistantConversationSnapshot?

    /** The selected assistant, falling back to the first one. */
    fun selectedAssistant(state: MainUiState): AssistantRecord?

    /** The selected local image model, when it exists and is configured. */
    fun selectedLocalImageModel(state: MainUiState): LocalImageModelRecord?

    /** The selected cloud image model config, when it exists and is an image model. */
    fun selectedImageCloudConfig(state: MainUiState): CloudApiConfig?

    /** The chat model id the turn is attributed to. */
    fun currentChatModelId(state: MainUiState): String?

    /** The selected image model's default conditioning for a chat-triggered image. */
    fun chatImageOptionsForCurrentSelection(state: MainUiState): LocalImageGenerationOptions

    /** Inserts or replaces the session and returns the resulting list. */
    fun upsertSession(
        state: MainUiState,
        occurredAt: Long,
        sessions: List<ChatSessionRecord>,
        sessionId: String,
        messages: List<ChatMessage>,
        assistantId: String?,
        assistantSnapshot: AssistantConversationSnapshot?,
        modelMode: String?,
        modelId: String?
    ): List<ChatSessionRecord>

    /** Persists the sessions and binds the knowledge bases in the same transaction. */
    fun persistChatSessions(
        sessions: List<ChatSessionRecord>? = null,
        knowledgeBinding: Pair<String, Set<String>>? = null
    )

    /** Admits the image job. False means "not admitted", not "failed"; it never throws for that. */
    fun enqueueImageGeneration(
        prompt: String,
        inputDraft: LocalImageInputDraft,
        options: LocalImageGenerationOptions,
        jobSnapshot: ImageGenerationJobSpec?,
        requestedJobId: String? = null,
        requestedChatSessionId: String? = null,
        requestedChatMessageId: String? = null
    ): Boolean

    /** Rewrites the queued request in the chat timeline. */
    fun updateChatGeneratedImageRequest(
        chatSessionId: String,
        requestId: String,
        request: ChatGeneratedImageRequest
    )

    /** Copies the admitted job's identity back onto the queued request. */
    fun updateChatImageRequestFromJob(chatSessionId: String, requestId: String, jobId: String)
}

internal object SendChatImageRequestOperations {

    /**
     * Sends one chat image request: appends the user turn and the assistant placeholder in a single
     * transaction, persists them, admits the job, and fan-outs on the admission result.
     *
     * `visibleUserText` is what stays in the timeline; `prompt` is what the image backend receives.
     * `optionsOverride` skips the live selection read (the translated-prompt path already resolved
     * it), and `promptEnvelope` is only accepted when it still matches `prompt` and the resolved
     * negative prompt -- a stale envelope stops the send instead of generating from stale text.
     */
    fun sendChatImageRequest(
        port: SendChatImageRequestPort,
        visibleUserText: String,
        prompt: String,
        optionsOverride: LocalImageGenerationOptions? = null,
        promptEnvelope: PromptEnvelope? = null,
        contextTraceJson: String? = null
    ) {
        val initialState = port.uiState()
        if (!port.canWriteToActiveAssistantSession(initialState)) {
            port.showStatus("This session is available for viewing only. Please create a role branch first.")
            return
        }
        if (initialState.isGenerating) {
            port.showStatus("The chat is still being generated and please wait for the photo request to be sent after the end of this round.")
            return
        }
        if (port.rejectWhileConversationMutationInProgress()) return
        port.chatImageSubmissionBlockMessage(initialState)?.let { message ->
            port.showStatus(message)
            return
        }

        val assistantSnapshot = port.activeAssistantSnapshot(initialState)
            ?: port.selectedAssistant(initialState)?.toConversationSnapshot()
        val assistantId = assistantSnapshot?.assistantId ?: initialState.selectedAssistantId
        val requestId = UUID.randomUUID().toString()
        val jobId = "ui-img-${UUID.randomUUID()}"
        val initialImageModelId = if (initialState.selectedImageBackend == ImageBackend.LOCAL) {
            initialState.selectedLocalImageModelId
        } else {
            initialState.selectedCloudImageModelId
        }
        val initialImageModelName = if (initialState.selectedImageBackend == ImageBackend.LOCAL) {
            port.selectedLocalImageModel(initialState)?.displayName
        } else {
            port.selectedImageCloudConfig(initialState)?.let { config ->
                config.displayName.takeIf(String::isNotBlank) ?: config.imageModel
            }
        }
        val imageFingerprint = when (initialState.selectedImageBackend) {
            ImageBackend.LOCAL -> port.selectedLocalImageModel(initialState)?.chatImageRetryFingerprint()
            ImageBackend.CLOUD -> port.selectedImageCloudConfig(initialState)?.chatImageRetryFingerprint()
        }
        val imageOptions = optionsOverride ?: runCatching {
            port.chatImageOptionsForCurrentSelection(initialState)
        }.getOrElse { error ->
            port.updateUiState { it.copy(input = visibleUserText, statusMessage = error.message.orEmpty()) }
            return
        }
        promptEnvelope?.let { envelope ->
            if (envelope.positive != prompt || envelope.negative != imageOptions.negativePrompt) {
                port.updateUiState {
                    it.copy(
                        input = visibleUserText,
                        statusMessage = "The image description is out of date and no living drawing has been started. Please try again."
                    )
                }
                return
            }
        }
        val request = ChatGeneratedImageRequest(
            id = requestId,
            prompt = prompt,
            status = ChatGeneratedImageStatus.QUEUED,
            message = "Preparing pictures for generation.",
            currentJobId = jobId,
            backendId = initialState.selectedImageBackend.name,
            modelId = initialImageModelId,
            modelName = initialImageModelName,
            modelFingerprint = imageFingerprint,
            generationOptionsJson = imageOptions.toJson().toString(),
            promptEnvelopeJson = promptEnvelope?.let { envelope ->
                ChatImagePromptBridge.run { envelope.toAuditJsonString() }
            }
        )
        val user = ChatMessage(Role.USER, visibleUserText)
        val assistant = ChatMessage(
            role = Role.ASSISTANT,
            content = "Preparing pictures for generation.",
            generatedImageRequest = request,
            contextAssemblyTraceJson = contextTraceJson
        )
        val candidateSessionId = UUID.randomUUID().toString()
        val occurredAt = System.currentTimeMillis()
        val committed = port.updateUiStateWithResult { state ->
            val sessionId = state.activeChatSessionId ?: candidateSessionId
            val knowledgeBaseIdsForBinding = state.selectedKnowledgeBaseIds
            val messages = state.messages + user + assistant
            val sessionsToPersist = port.upsertSession(
                state = state.snapshot,
                occurredAt = occurredAt,
                sessions = state.chatSessions,
                sessionId = sessionId,
                messages = messages,
                assistantId = assistantId,
                assistantSnapshot = assistantSnapshot,
                modelMode = state.selectedChatBackend.bindingValue(),
                modelId = port.currentChatModelId(state.snapshot)
            )
            state.copy(
                input = "",
                messages = messages,
                activeChatSessionId = sessionId,
                chatSessions = sessionsToPersist,
                statusMessage = null
            ) to Triple(sessionId, sessionsToPersist, knowledgeBaseIdsForBinding)
        }
        val (chatSessionId, sessionsToPersist, knowledgeBaseIdsForBinding) = committed
        port.persistChatSessions(
            sessions = sessionsToPersist,
            knowledgeBinding = chatSessionId to knowledgeBaseIdsForBinding
        )
        val admitted = port.enqueueImageGeneration(
            prompt = prompt,
            inputDraft = LocalImageInputDraft(),
            options = imageOptions,
            jobSnapshot = null,
            requestedJobId = jobId,
            requestedChatSessionId = chatSessionId,
            requestedChatMessageId = requestId
        )
        if (!admitted) {
            port.updateChatGeneratedImageRequest(
                chatSessionId = chatSessionId,
                requestId = requestId,
                request = request.copy(
                    status = ChatGeneratedImageStatus.FAILED,
                    message = port.uiState().statusMessage ?: "Could not start image generation. Check the selected model."
                )
            )
            port.updateUiState { state ->
                if (state.activeChatSessionId == chatSessionId && state.input.isBlank()) {
                    state.copy(input = visibleUserText)
                } else {
                    state
                }
            }
        } else {
            port.updateChatImageRequestFromJob(chatSessionId, requestId, jobId)
        }
    }
}

/**
 * R3/C3-S14：发送族三个顶层助手（自 MainViewModel 迁出；体逐字，仅依赖替换为参数/顶层函数）。
 *
 * [resolveCurrentLocalImageLorasFor] 是原 VM `resolveCurrentLocalImageLoras` 的实现体（records 默认值
 * 留在 VM 薄委托上，保持原调用点语义）；[chatImageOptionsForCurrentSelectionFor]与
 * [chatImageSubmissionBlockMessageFor] 同理。目的：图片发送/重试两个具名适配器不再需要 VM。
 */
internal fun resolveCurrentLocalImageLorasFor(
    selections: List<Pair<String, Double>>,
    records: List<LocalImageLoraRecord>
): List<LocalImagePreparedLora> {
    require(selections.size <= LocalImagePreparedLora.MAX_COUNT) {
        "The most important thing is to use ${LocalImagePreparedLora.MAX_COUNT} as a single-time basis."
    }
    require(selections.map { it.first }.distinct().size == selections.size) {
        "The same LoRA cannot repeat the selection."
    }
    val recordsById = records.associateBy(LocalImageLoraRecord::id)
    return selections.map { (id, multiplier) ->
        val record = recordsById[id]
            ?: throw LocalImageProductContractException(
                "image_lora_not_found",
                "Selected LoRA deleted or not available: ${id}"
            )
        record.toPrepared(multiplier)
    }
}

/** Captures the selected image model's default conditioning for chat-triggered images. */
internal fun chatImageOptionsForCurrentSelectionFor(state: MainUiState): LocalImageGenerationOptions {
    val base = LocalImageGenerationOptions(batchCount = 1)
    if (state.selectedImageBackend != ImageBackend.LOCAL) return base
    // A null selection is a state the writers produce on purpose:
    // `reportMissingLocalImageLoraSelection()` and `updateChatImageLoraSelection()` both store
    // null to mean "the stored LoRA selection is no longer usable, ask the user to re-select".
    // Treating it as impossible crashed the app during composition (McaApp -> chatImageToolPermissionUiState).
    // Fall back to `base` (no LoRA conditioning) instead; the user-facing prompt lives in
    // `localImageLoraMessage` and is unaffected by this path.
    val selections = state.usableChatImageLoraSelections() ?: return base
    val resolvedLoras = resolveCurrentLocalImageLorasFor(selections, state.localImageLoras)
    val model = state.selectedLocalImageModel() ?: return base
    val bundleRoot = model.bundleRoot
        ?.takeIf(String::isNotBlank)
        ?.let(::File)
        ?.takeIf(File::isDirectory)
        ?: File(model.path).parentFile?.takeIf(File::isDirectory)
    val defaultNegative = runCatching {
        val profile = resolveLocalImageExecutionProfile(
            model = model,
            options = base.normalizedForPromptExecutionProfile(model.runtime),
            bundleRoot = bundleRoot
        ).profile
        chatImageDefaultNegativePromptForProfile(profile)
    }.getOrElse {
        chatImageFallbackNegativePromptForModel(model.family, model.runtime)
    }
    return base.copy(negativePrompt = defaultNegative, loras = resolvedLoras)
}

internal fun chatImageSubmissionBlockMessageFor(
    state: MainUiState,
    admission: RuntimeAdmissionState,
    coordinator: LocalImageGenerationCoordinator
): String? {
    val modelMessage = when (state.selectedImageBackend) {
        ImageBackend.LOCAL -> {
            val model = state.selectedLocalImageModel()
                ?: return "No available local image model has been selected, please go to the model management selection and configure a model."
            model.localImageStructuralReadinessMessage()?.let { "Local image models are not available for the time being: ${it}" }
        }
        ImageBackend.CLOUD -> {
            val config = state.selectedImageCloudConfig()
                ?: return "No cloud-mapping models have been selected. Please add a model to the model management and configure it."
            if (!config.imageConfigured) {
                "The current cloud map model is not fully configured. Please check the interface address, model name and authentication information."
            } else null
        }
    }
    if (modelMessage != null) return modelMessage
    if (admission.imageGenerationJob?.isActive == true || admission.activeImageGenerationJobId != null ||
        admission.activeLocalApiImageModelId != null || coordinator.activeRequestId() != null
    ) {
        return "A photo job is already running and please wait for it to be completed or cancelled before sending a new graphic request."
    }
    return null
}

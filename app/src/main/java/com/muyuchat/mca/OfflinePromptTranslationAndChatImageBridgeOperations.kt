package com.muyuchat.mca

import android.net.Uri
import com.muyuchat.feature.chat.ChatImageActionKind
import kotlinx.coroutines.CoroutineScope

/**
 * R4-S18: 离线提示词翻译、生图准备与助手生图工具权限桥接整族下沉。
 */
internal class OfflinePromptTranslationAndChatImageCoordinator(
    private val store: UiStateWriter<OfflineTranslationFields>,
    private val promptDraftStore: UiStateWriter<ChatPromptDraftFields>,
    private val admission: RuntimeAdmissionState,
    private val scope: CoroutineScope,
    private val imagePromptTranslationPreviewPort: ImagePromptTranslationPreviewPort,
    private val installer: OfflinePromptTranslationBundleInstaller,
    private val downloader: OfflinePromptTranslationBundleDownloader,
    private val chatImageToolAuthorizationStore: ChatImageToolAuthorizationStore,
    private val prepareChatInput: (MainUiState) -> PreparedChatInput,
    private val showStatus: (String) -> Unit,
    private val rejectWhileConversationMutationInProgress: () -> Boolean,
    private val hasUnresolvedAssistantImageToolTurn: (String?) -> Boolean,
    private val sendChatImageRequestWithPromptBridge: (visibleUserText: String, prompt: String, requestedOutputCount: Int?, allowCloudTranslationFallback: Boolean) -> Unit,
    private val sendPreparedMessage: (currentState: MainUiState, preparedInput: PreparedChatInput) -> Unit
) {
    private val permissionStore = store.restrict(
        project = { ConversationStatusFields(it.snapshot, statusMessage = it.statusMessage) },
        merge = { parent, child -> parent.copy(statusMessage = child.statusMessage) },
    )

    suspend fun translateImagePromptPreview(prompt: String): String =
        com.muyuchat.mca.translateImagePromptPreview(port = imagePromptTranslationPreviewPort, prompt = prompt)

    suspend fun translateImageNegativePromptPreview(prompt: String): String =
        com.muyuchat.mca.translateImageNegativePromptPreview(port = imagePromptTranslationPreviewPort, prompt = prompt)

    fun importOfflinePromptTranslationBundle(uri: Uri) {
        importOfflinePromptTranslationBundleFor(
            store = store,
            admission = admission,
            scope = scope,
            installer = installer,
            uri = uri
        )
    }

    fun cancelOfflinePromptTranslationInstall() {
        cancelOfflinePromptTranslationInstallFor(admission)
    }

    fun downloadOfflinePromptTranslationBundle() {
        downloadOfflinePromptTranslationBundleFor(
            store = store,
            admission = admission,
            scope = scope,
            downloader = downloader
        )
    }

    fun cancelOfflinePromptTranslationDownload() {
        cancelOfflinePromptTranslationDownloadFor(admission)
    }

    suspend fun verifiedOfflineTranslationBundle(): VerifiedOfflinePromptTranslationBundle? =
        verifiedOfflineTranslationBundleFor(
            store = store,
            admission = admission,
            downloader = downloader
        )

    suspend fun cacheVerifiedOfflineTranslationBundle(bundle: VerifiedOfflinePromptTranslationBundle) {
        cacheVerifiedOfflineTranslationBundleFor(admission, bundle)
    }

    fun offlineTranslationBundleReadyStatus(bundle: VerifiedOfflinePromptTranslationBundle): String =
        com.muyuchat.mca.offlineTranslationBundleReadyStatus(bundle)

    fun invalidatePendingChatImagePreparation() {
        invalidatePendingChatImagePreparationInto(promptDraftStore, admission)
    }

    fun cancelChatImageTranslationDraft(id: String) {
        if (admission.pendingImageTranslation?.id != id) return
        invalidatePendingChatImagePreparation()
        showStatus("The draft translation has been cancelled and the original text has been retained.")
    }

    fun resolveChatImageActionDraft(id: String, primary: Boolean, editedText: String) {
        val pending = admission.pendingChatImageAction?.takeIf { it.id == id } ?: return
        if (!pending.stillOwned()) {
            invalidatePendingChatImagePreparation()
            showStatus("The session, model or original draft has changed, and please retransmit.")
            return
        }
        val text = editedText.takeUtf8Prefix(MainViewModel.MAX_DIRECT_COMPOSER_UTF8_BYTES).text
        invalidatePendingChatImagePreparation()
        promptDraftStore.update { it.copy(input = text) }
        when (pending.kind) {
            ChatImageActionKind.AMBIGUOUS -> {
                if (primary) {
                    val prompt = parseExplicitChatImageIntent(text)?.sourceText ?: text
                    sendChatImageRequestWithPromptBridge(
                        text,
                        prompt,
                        classifyChatImageIntent(text).requestedOutputCount ?: pending.requestedOutputCount,
                        false
                    )
                } else {
                    val current = store.current
                    sendPreparedMessage(current, prepareChatInput(current))
                }
            }
            ChatImageActionKind.CLOUD_TRANSLATION -> {
                if (primary) {
                    sendChatImageRequestWithPromptBridge(
                        text,
                        parseExplicitChatImageIntent(text)?.sourceText ?: text,
                        classifyChatImageIntent(text).requestedOutputCount ?: pending.requestedOutputCount,
                        true
                    )
                } else {
                    showStatus("The cloud organized has been cancelled, and the original description is still entered in the box.")
                }
            }
        }
    }

    fun sendChatImagePrompt() {
        val state = store.current
        invalidatePendingChatImagePreparation()
        if (rejectWhileConversationMutationInProgress()) return
        if (hasUnresolvedAssistantImageToolTurn(state.activeChatSessionId)) {
            showStatus("Please process a picture of the last character request before you start a new chat.")
            return
        }
        if (state.isGenerating) {
            store.update {
                it.copy(statusMessage = "The current dialogue is still being generated, and the request for the circulation of the map is closed or discontinued after the current round.")
            }
            return
        }
        val preparedInput = prepareChatInput(state)
        if (preparedInput.imageAttachments.isNotEmpty() ||
            preparedInput.text.containsFileAttachmentMarker()
        ) {
            store.update {
                it.copy(statusMessage = "The chat's internal graphics are not available as an upload attachment for reference. Please try again after removing the attachments or use the graphics on the photo page.")
            }
            return
        }
        val prompt = preparedInput.text.trim()
        if (prompt.isBlank()) {
            showStatus("Write the picture description, then click to generate the picture.")
            return
        }
        val imagePrompt = parseExplicitChatImageIntent(prompt)?.sourceText ?: prompt
        val requestedOutputCount = classifyChatImageIntent(
            prompt,
            ChatImageIntentContext(imageSkillSelected = true)
        ).requestedOutputCount
        sendChatImageRequestWithPromptBridge(
            preparedInput.text,
            imagePrompt,
            requestedOutputCount,
            false
        )
    }

    fun chatImageToolPermissionUiState(): ChatImageToolPermissionUiState {
        return chatImageToolPermissionUiStateFor(store.current, chatImageToolAuthorizationStore)
    }

    fun setAssistantImageToolAutoApproval(enabled: Boolean) {
        setAssistantImageToolAutoApprovalFor(
            store = permissionStore,
            scope = scope,
            chatImageToolAuthorizationStore = chatImageToolAuthorizationStore,
            chatImageToolPermissionUiState = ::chatImageToolPermissionUiState,
            showStatus = showStatus,
            enabled = enabled
        )
    }
}

internal fun chatImageToolPermissionUiStateFor(
    state: MainUiState,
    chatImageToolAuthorizationStore: ChatImageToolAuthorizationStore
): ChatImageToolPermissionUiState {
    val cloudModelId = state.selectedCloudChatModelId
    val config = state.selectedChatCloudConfig()?.normalized()
    val imageModelBinding = state.chatImageModelBinding()
    val chatModelIdentity = chatImageToolChatModelIdentity(cloudModelId, config)
    val imageModelIdentity = imageModelBinding?.authorizationIdentity()
    val unavailableReason = when {
        state.selectedChatBackend != ChatBackend.CLOUD ->
            "The role autonomy map currently only supports OpenAI Responses cloud chats; local models can be used to input box chat inner maps."
        cloudModelId.isNullOrBlank() || config == null || !config.configured ->
            "Please configure and select a cloud chat model first."
        config.apiFormat != CloudApiFormat.OPENAI_RESPONSES ->
            "The current chat protocol does not support a call for the rolechart tool, switch to OpenAI Responses."
        !config.supportsTools ->
            "The current Reponses model has not yet enabled a tool to call. Go to the Model Management > Cloud to edit the model and open the Support Tool Call."
        imageModelBinding == null ->
            "Please select a local or cloud image model that is available first."
        else -> ""
    }
    val sessionId = state.activeChatSessionId
    val authorizationMode = chatImageToolAuthorizationStore.getMode(
        sessionId,
        chatModelIdentity,
        imageModelIdentity
    )
    return ChatImageToolPermissionUiState(
        available = unavailableReason.isBlank(),
        unavailableReason = unavailableReason,
        autoApproval = unavailableReason.isBlank() &&
            authorizationMode == ChatImageToolAuthorizationMode.AUTO_APPROVE,
        canChange = unavailableReason.isBlank() && !sessionId.isNullOrBlank()
    )
}

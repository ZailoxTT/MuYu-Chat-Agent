package com.muyuchat.mca

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * What translating an image prompt offline needs from its owner.
 *
 * Four members: the published state and its two routes, the translation service, and the verified
 * bundle lookup that the service is fed. The three user-visible strings this uses
 * (`LOCAL_IMAGE_PROMPT_TRANSLATION_*`) are top-level declarations in this package, so they stay
 * direct references and no port member is needed for them.
 */
internal interface ImagePromptTranslationPreviewPort {

    fun uiState(): MainUiState

    fun updateUiState(transform: (ImageTranslationFields) -> ImageTranslationFields)

    /** The offline translation service, lazily owned by the ViewModel. */
    val offlinePromptTranslationService: OfflinePromptTranslationService

    /** Resolves (and verifies) the installed offline translation bundle, or null when unusable. */
    suspend fun verifiedOfflineTranslationBundle(): VerifiedOfflinePromptTranslationBundle?
}

/** Positive-prompt preview. Same wording, same worker, same status messages as before the move. */
internal suspend fun translateImagePromptPreview(
    port: ImagePromptTranslationPreviewPort,
    prompt: String
): String = translateImagePromptTextPreview(port, prompt, "Inverted")

/** Negative-prompt preview. */
internal suspend fun translateImageNegativePromptPreview(
    port: ImagePromptTranslationPreviewPort,
    prompt: String
): String = translateImagePromptTextPreview(port, prompt, "Negative hints")

/**
 * Translates one prompt field through the offline Hy-MT2 bundle and publishes the draft.
 *
 * Moved out of `MainViewModel` whole (59 lines). The body is the original, line for line: the same
 * `withContext(Dispatchers.IO)` hop, the same three `require` guards and their exact wording, the
 * same cleanup/cancellation handling (including rethrowing `CancellationException`), the same
 * translated/fallback branches and the same five status publications. Only the owner interactions
 * became [port] calls.
 */
internal suspend fun translateImagePromptTextPreview(
    port: ImagePromptTranslationPreviewPort,
    prompt: String,
    fieldLabel: String
): String = withContext(Dispatchers.IO) {
        val source = prompt.trim()
        require(source.isNotBlank()) { "Please enter a graphic reminder first." }
        require(source.containsHanScript()) { "The current hint does not contain Chinese." }
        require(source.length <= OfflinePromptTranslationContract.MAX_SOURCE_TEXT_CHARS) {
            "Please try again with a streamlining when the hint exceeds the length limit for offline translation."
        }
        val request = try {
            offlineImagePromptTranslationRequest(prompt = source, finalNegativePrompt = "")
        } catch (error: IllegalArgumentException) {
            throw IllegalArgumentException("The hint format is not supported. Please check the contents and try again.", error)
        }
        port.updateUiState {
            it.copy(offlineTranslationStatus = "Hy-MT2 is being translated ${fieldLabel}")
        }
        val translationResolution = try {
            port.offlinePromptTranslationService.translate(
                port.verifiedOfflineTranslationBundle(),
                request
            )
        } catch (error: OfflinePromptTranslationCleanupException) {
            port.updateUiState {
                it.copy(
                    offlineTranslationStatus = LOCAL_IMAGE_PROMPT_TRANSLATION_RELEASE_UNCONFIRMED_STATUS,
                    statusMessage = LOCAL_IMAGE_PROMPT_TRANSLATION_RELEASE_UNCONFIRMED_MESSAGE
                )
            }
            throw IllegalStateException(LOCAL_IMAGE_PROMPT_TRANSLATION_RELEASE_UNCONFIRMED_MESSAGE, error)
        } catch (error: CancellationException) {
            port.updateUiState {
                it.copy(
                    offlineTranslationStatus = LOCAL_IMAGE_PROMPT_TRANSLATION_CANCELLED_STATUS,
                    statusMessage = LOCAL_IMAGE_PROMPT_TRANSLATION_CANCELLED_STATUS
                )
            }
            throw error
        }
        when (val resolution = translationResolution) {
            is OfflinePromptTranslationResolution.Translated -> {
                val translated = resolution.translatedPrompt
                val preview = translated.replace('\n', ' ').replace('\r', ' ').trim().take(96)
                port.updateUiState {
                    it.copy(
                        offlineTranslationStatus = "${fieldLabel} English translation: ${preview} ${if (translated.length > 96) "..." else ""}",
                        statusMessage = "Hy-MT2 finished ${fieldLabel} Offline translation; English drafts have been generated, can be edited and confirmed for use."
                    )
                }
                translated
            }
            is OfflinePromptTranslationResolution.Fallback -> {
                val failureMessage = "Could not close temporary folder: %s ${resolution.message} ;the original hint was retained."
                port.updateUiState {
                    it.copy(
                        offlineTranslationStatus = failureMessage,
                        statusMessage = failureMessage
                    )
                }
                throw IllegalStateException(failureMessage)
            }
        }
}

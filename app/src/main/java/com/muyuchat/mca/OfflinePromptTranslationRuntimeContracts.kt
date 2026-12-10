package com.muyuchat.mca

/**
 * Offline prompt-translation runtime contracts (P7/S19), moved verbatim from
 * OfflinePromptTranslation.kt: the isolated native boundary (`OfflinePromptTranslationRuntime`),
 * the provider hook, unavailable/fallback reasons, resolution outcomes and fallback messages.
 */

/**
 * Isolated native boundary. Each adapter must match the verified bundle's explicit model family
 * and runtime kind. It cannot borrow an active chat context or implicitly use cloud translation.
 */
internal interface OfflinePromptTranslationRuntime {
    val nativeLibraryFileName: String

    suspend fun translate(
        bundle: VerifiedOfflinePromptTranslationBundle,
        request: OfflinePromptTranslationRequest
    ): OfflinePromptTranslationRuntimeOutcome
}

internal enum class OfflinePromptTranslationUnavailableReason {
    NATIVE_LIBRARY_NOT_PACKAGED,
    NATIVE_RUNTIME_NOT_INITIALIZED,
    NATIVE_RUNTIME_UNSUPPORTED
}

internal sealed interface OfflinePromptTranslationRuntimeOutcome {
    data class Translated(val result: OfflinePromptTranslationResult) :
        OfflinePromptTranslationRuntimeOutcome

    data class Unavailable(
        val reason: OfflinePromptTranslationUnavailableReason,
        val message: String
    ) : OfflinePromptTranslationRuntimeOutcome

    data class Failed(
        val message: String,
        val stage: String? = null,
        val errorCode: String? = null,
        val nativeCode: Int? = null
    ) : OfflinePromptTranslationRuntimeOutcome
}

/**
 * Runtime lookup is deliberately injected. The contract file does not load a .so by itself and
 * therefore cannot accidentally claim that Hy-MT2, M2M100, or any other package is executable.
 */
internal fun interface OfflinePromptTranslationRuntimeProvider {
    fun runtimeFor(bundle: VerifiedOfflinePromptTranslationBundle): OfflinePromptTranslationRuntime
}

internal object DefaultOfflinePromptTranslationRuntimeProvider : OfflinePromptTranslationRuntimeProvider {
    override fun runtimeFor(bundle: VerifiedOfflinePromptTranslationBundle): OfflinePromptTranslationRuntime =
        UnavailableOfflinePromptTranslationRuntime
}

internal enum class OfflinePromptTranslationFallbackReason {
    BUNDLE_UNAVAILABLE,
    NATIVE_LIBRARY_NOT_PACKAGED,
    NATIVE_RUNTIME_NOT_INITIALIZED,
    NATIVE_RUNTIME_UNSUPPORTED,
    RUNTIME_BUSY,
    TIMEOUT,
    RUNTIME_FAILED,
    INVALID_OUTPUT,
    PROTECTED_SYNTAX_LOST
}

/**
 * Result consumed by the image prompt layer. A fallback is intentionally not represented as a
 * translated result: callers can then decide whether to invoke the existing chat-model bridge
 * or ask the user to edit the prompt, while retaining the exact original positive and negative
 * text. No fallback silently submits Chinese to an English-only encoder.
 */
internal sealed interface OfflinePromptTranslationResolution {
    data class Translated(
        val originalPrompt: String,
        val translatedPrompt: String,
        val originalNegativePrompt: String,
        val effectiveNegativePrompt: String,
        val result: OfflinePromptTranslationResult,
        val protectedTokens: List<String>
    ) : OfflinePromptTranslationResolution

    data class Fallback(
        val originalPrompt: String,
        val originalNegativePrompt: String,
        val protectedTokens: List<String>,
        val reason: OfflinePromptTranslationFallbackReason,
        /** Stable summary plus bounded, prompt/path/secret-redacted runtime diagnostics. */
        val message: String,
        val stage: String? = null,
        val errorCode: String? = null,
        val nativeCode: Int? = null
    ) : OfflinePromptTranslationResolution
}

internal object OfflinePromptTranslationFallbackMessages {
    const val BUNDLE_UNAVAILABLE = "There is no validated local translation model and the original hint is retained."
    const val NATIVE_LIBRARY_NOT_PACKAGED = "The local offline translation is running without the installation, and the original hint is retained."
    const val NATIVE_RUNTIME_NOT_INITIALIZED = "Offline translation is not initialized. The original prompt was kept."
    const val NATIVE_RUNTIME_UNSUPPORTED = "This model is not supported when the current local translation is running and the original hint is retained."
    const val NATIVE_RUNTIME_BUSY = "Local offline translation is processing another request and the original hint has been retained."
    /** Kept for callers that only need a generic label. */
    const val NATIVE_UNAVAILABLE = "The local offline translation is not available when running, the original hint is retained."
    const val TIMEOUT = "Chinese hints are converted over time, the original hint is retained."
    const val FAILED = "The Chinese hint conversion failed, and the original hint was retained."
    const val INVALID_OUTPUT = "The translation results were not verified in format and the original hint was retained."
    const val PROTECTED_SYNTAX_LOST = "The translation results do not fully preserve the control syntax, weight or number, and the original hint is retained."
}

package com.muyuchat.mca

import java.io.File
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

// Job update commit and the user-visible failure text for local image generation.
//
// Moved here verbatim from MainViewModel during P2.
//
// The sentences here are what a user reads when local image generation fails or is
// cancelled, and they are the app's error semantics rather than decoration. Each one names a
// concrete condition and a next step -- not enough free memory, verify the model package and
// retry, wait a second and retry -- instead of a generic failure. A cancelleation caused only
// by prompt preparation is distinguished from a real native request. The task requires that
// cancellation and error semantics be preserved, and this file is where most of them live.
//
// withCommittedImageJobUpdate is here for the same reason: preview publication does file I/O
// before reaching this pure boundary, so callbacks may arrive after a newer revision or a
// terminal transition has already won. Keep the compare-and-commit in the same image-jobs map
// operation: stale or duplicate revisions preserve every committed preview field, while every
// terminal state clears the transient preview and cannot be revived by a late callback.
//
// Kept in com.muyuchat.mca: no import changes anywhere. The one private function here,
// imageExecutionContractFailureMessage, is used only inside this file and stays private.
//
// No message text, code, status or branch was edited.

/**
 * Commits a validated preview together with the surrounding job update.
 *
 * Preview publication does file I/O before reaching this pure boundary, so callbacks may arrive
 * after a newer revision or a terminal transition has already won. Keep the compare-and-commit in
 * the same image-jobs map operation: stale/duplicate revisions preserve every committed preview
 * field, while every terminal state clears the transient preview and cannot be revived by a late
 * non-terminal callback.
 */
internal fun ImageGenerationJobRecord.withCommittedImageJobUpdate(
    status: ImageGenerationStatusRecord,
    message: String,
    imageAssetId: String? = null,
    preview: PublishedLocalImagePreview? = null,
    imageAssetIds: List<String> = emptyList()
): ImageGenerationJobRecord {
    val lateNonTerminalAfterTerminal = this.status.terminal && !status.terminal
    // A cancellation request is deliberately non-terminal while the worker unwinds, but it must
    // be a one-way UI transition. A delayed progress callback must not revive its preview or
    // change it back to GENERATING.
    val lateProgressAfterCancellation =
        this.status == ImageGenerationStatusRecord.CANCEL_REQUESTED &&
            status == ImageGenerationStatusRecord.GENERATING
    val ignoredLateUpdate = lateNonTerminalAfterTerminal || lateProgressAfterCancellation
    val committedStatus = if (ignoredLateUpdate) {
        this.status
    } else {
        status
    }
    val committedMessage = if (ignoredLateUpdate) this.message else message
    val committedImageAssetId = if (ignoredLateUpdate) {
        this.imageAssetId
    } else {
        imageAssetId ?: this.imageAssetId
    }
    val committedImageAssetIds = if (ignoredLateUpdate) {
        this.imageAssetIds
    } else if (imageAssetIds.isNotEmpty()) {
        imageAssetIds
    } else if (imageAssetId != null) {
        listOf(imageAssetId)
    } else {
        this.imageAssetIds
    }
    val previewVisible = committedStatus == ImageGenerationStatusRecord.GENERATING
    val committedPreview = preview?.takeIf { candidate ->
        previewVisible && candidate.revision > previewRevision
    }
    return copy(
        status = committedStatus,
        message = committedMessage,
        imageAssetId = committedImageAssetId,
        imageAssetIds = committedImageAssetIds,
        previewUriString = if (!previewVisible) null else {
            committedPreview?.uriString ?: previewUriString
        },
        previewMode = if (!previewVisible) "" else {
            committedPreview?.mode ?: previewMode
        },
        previewStep = if (!previewVisible) 0 else {
            committedPreview?.step ?: previewStep
        },
        previewRevision = if (!previewVisible) 0L else {
            committedPreview?.revision ?: previewRevision
        },
        previewWidth = if (!previewVisible) 0 else {
            committedPreview?.width ?: previewWidth
        },
        previewHeight = if (!previewVisible) 0 else {
            committedPreview?.height ?: previewHeight
        }
    )
}

internal const val LOCAL_IMAGE_PREVIEW_DEGRADED_MESSAGE =
    "Live preview is unavailable. The final image is still generating."

internal fun appendLocalImagePreviewDegradationMessage(
    message: String,
    previewFailureCode: String
): String = if (previewFailureCode.isBlank()) {
    message
} else {
    "$message · $LOCAL_IMAGE_PREVIEW_DEGRADED_MESSAGE"
}

internal const val LOCAL_IMAGE_PROMPT_PREPARATION_FALLBACK_MESSAGE =
    "Could not prepare the prompt. Try again."
internal const val LOCAL_IMAGE_PROMPT_TRANSLATION_RELEASE_UNCONFIRMED_CODE =
    "image_prompt_translation_cleanup_unconfirmed"
internal const val LOCAL_IMAGE_PROMPT_TRANSLATION_RELEASE_UNCONFIRMED_MESSAGE =
    "The Hy-MT2 worker is still shutting down. Wait until it exits and retry translation before generating an image."
internal const val LOCAL_IMAGE_PROMPT_TRANSLATION_RELEASE_UNCONFIRMED_STATUS =
    "The Hy-MT2 worker is shutting down."
internal const val LOCAL_IMAGE_PROMPT_TRANSLATION_CANCELLED_STATUS =
    "Translation was cancelled. The Hy-MT2 worker has stopped."

internal fun localImagePromptPreparationFailureMessage(error: Exception): String =
    when ((error as? LocalImageProductContractException)?.code) {
        "image_textual_inversion_trigger_missing" ->
            error.message.orEmpty().ifBlank {
                "The selected Textual Inversion is missing its trigger word."
            }
        "invalid_image_prompt" ->
            "The image prompt length or content is invalid."
        "invalid_image_profile_prompt_language" ->
            "The model's default negative prompt uses an unsupported language."
        "invalid_image_prompt_language_evidence" ->
            "Native Chinese text encoder files failed verification."
        "image_prompt_unsupported_native_language" ->
            "This multilingual text encoder accepts Chinese characters, supported Chinese punctuation, and safe ASCII prompt syntax."
        "image_prompt_requires_canonical_english_tags" ->
            "This model only accepts English prompts. Rewrite both prompts in English and try again."
        "execution_contract_unsupported" ->
            "The generation settings are incompatible with this model."
        "image_prompt_translation_input_too_large" ->
            "The text is too long for offline Chinese-to-English translation."
        "image_prompt_translation_input_too_complex" ->
            "The prompt is too complex for offline Chinese-to-English translation."
        "image_prompt_translation_busy" ->
            "Offline translation is busy. Try again shortly."
        "image_prompt_translation_unavailable" ->
            "No verified local translation model is available."
        "image_prompt_translation_timeout" ->
            "Chinese prompt translation timed out."
        "image_prompt_translation_invalid" ->
            "The translation failed a format or meaning check."
        "image_prompt_translation_failed" ->
            "Could not translate the Chinese prompt."
        LOCAL_IMAGE_PROMPT_TRANSLATION_RELEASE_UNCONFIRMED_CODE ->
            LOCAL_IMAGE_PROMPT_TRANSLATION_RELEASE_UNCONFIRMED_MESSAGE
        else -> LOCAL_IMAGE_PROMPT_PREPARATION_FALLBACK_MESSAGE
    }

/**
 * Converts worker transport failures into an actionable product message. The low-level Binder
 * message is still kept in the worker journal/logs, but showing it verbatim leaves users with no
 * way to tell whether a model is incomplete or the previous disposable worker is still retiring.
 */
internal fun localImageGenerationFailureMessage(error: Throwable): String = when (error) {
    is LocalImageWorkerDisconnectedException -> {
        val detail = error.message.orEmpty()
        if (detail.contains("binding", ignoreCase = true) ||
            detail.contains("disconnected", ignoreCase = true) ||
            detail.contains("null binding", ignoreCase = true)
        ) {
            "The local image worker is shutting down or reconnecting. Wait a second and try again. " +
                "If it still fails, verify the model package in Models and check that all components are present."
        } else {
            "The local image worker exited unexpectedly. The model package may be incomplete, or available memory may be too low. " +
                "Unload other models, close background apps, and verify this model package in Models before retrying. " +
                "If verification fails, reimport the complete model package."
        }
    }
    is ImageNativeExecutionContractException -> imageExecutionContractFailureMessage(error.message)
    is LocalImageWorkerRemoteException -> when (error.code.lowercase()) {
        IMAGE_NATIVE_EXECUTION_CONTRACT_INVALID.lowercase(),
        EXECUTION_CONTRACT_MISMATCH.lowercase(),
        "execution_evidence_invalid", "execution_contract_invalid" ->
            imageExecutionContractFailureMessage(error.message)
        else -> {
            val detail = error.message.orEmpty().ifBlank { "Unknown error" }
            "The local image engine returned an error: $detail" + localImageNativeFailureNextStep(detail)
        }
    }
    is LocalImageWorkerException ->
        "The local image worker returned an invalid result. Verify the model package and check that its components are readable. " +
            "Retry, or reimport the complete model package if it still fails."
    else -> error.message ?: "The model could not generate an image. Check the model package and try again."
}

private fun imageExecutionContractFailureMessage(detail: String?): String =
    "The generated image failed verification because the model returned a result that differs from the app settings. " +
        "Update the app and try again. If it still fails, report the model name and error details. " +
        "Details: ${detail.orEmpty().ifBlank { "Execution settings failed verification" }}"

/**
 * Actionable Chinese next step for recognisable QNN native failures (QNN context binary not
 * matching this device, CLIP tokenizer returning zero token ids).  The original English message
 * and its error code stay verbatim in the text above this suffix.  Display text only: this never
 * changes an error code, the worker journal, or a download/import/load/run decision.
 */
private fun localImageNativeFailureNextStep(detail: String): String {
    val normalized = detail.lowercase()
    return when {
        "contextcreatefrombinary failed" in normalized ->
            "This QNN package was likely built for another Snapdragon platform. " +
                "MCA could not load it on this device. " +
                "Choose a QNN package built for your device in Models, or download a compatible package. " +
                "You can also try another local image engine such as stable-diffusion.cpp or MNN. " +
                "If the error persists, report the model name, app version, and native error details."
        "qnn clip tokenizer returned 0 ids" in normalized ->
            "The QNN text encoder received no prompt tokens. The model package may be incompatible with your device, " +
                "or its text encoder components may be incomplete. " +
                "Verify or reimport the package in Models, or try a package built for your device. " +
                "If the error persists, report the model name, app version, and error details."
        else ->
            "Retry once. If it still fails, report the model name, app version, and error details."
    }
}

internal fun List<ImageGenerationJobRecord>.withLocalImagePromptPreparationFailureIfActive(
    activeJobId: String?,
    jobId: String,
    message: String
): List<ImageGenerationJobRecord> {
    val currentJob = firstOrNull { job -> job.id == jobId }
    if (activeJobId != jobId || currentJob?.status != ImageGenerationStatusRecord.GENERATING) {
        return this
    }
    return map { job ->
        if (job.id == jobId) {
            job.withCommittedImageJobUpdate(
                status = ImageGenerationStatusRecord.FAILED,
                message = message
            )
        } else {
            job
        }
    }
}

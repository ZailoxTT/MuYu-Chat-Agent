package com.muyuchat.mca

import com.muyuchat.api.local.ImageGenerationProviderException
import kotlinx.coroutines.CancellationException

// Textual inversion library state and embedded character book import.
//
// Moved here verbatim from MainViewModel during P2.
//
// The status and failure sentences here are user-visible, including the ones that explain a
// character book import that succeeded only in part: the card imported and the book did not,
// or the book imported and could not be saved. Each says which half worked, so a partial
// import is never presented as a total failure or a total success. No sentence was edited.
//
// Kept in com.muyuchat.mca; no import changes anywhere.

internal data class InitialTextualInversionLibraryState(
    val records: List<TextualInversionArtifact>,
    val message: String
)

internal suspend fun loadInitialTextualInversionLibraryState(
    store: TextualInversionStore
): InitialTextualInversionLibraryState = try {
    InitialTextualInversionLibraryState(store.load(), "")
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Exception) {
    val detail = error.message?.trim()?.take(240).orEmpty()
        .ifBlank { "List corrupted or documents not readable" }
    InitialTextualInversionLibraryState(
        records = emptyList(),
        message = "Textual Inversion library read: ${detail}. The original document is retained, please try again after repair."
    )
}

internal fun requireTextualInversionPromptTriggers(
    prompt: String,
    negativePrompt: String?,
    ids: List<String>,
    records: List<TextualInversionArtifact>
) {
    if (ids.isEmpty()) return
    val recordsById = records.associateBy(TextualInversionArtifact::id)
    val selected = ids.map { id ->
        recordsById[id] ?: throw LocalImageProductContractException(
            "image_textual_inversion_not_found",
            "Selected Input deleted or not available: ${id}"
        )
    }
    val missing = TextualInversionContract.missingPromptTriggers(
        prompts = listOf(prompt, negativePrompt.orEmpty()),
        artifacts = selected
    )
    if (missing.isNotEmpty()) {
        throw LocalImageProductContractException(
            "image_textual_inversion_trigger_missing",
            "The trigger for the selected Textual Investment does not appear in the hint: ${missing.take(3).joinToString()}"
        )
    }
}

internal fun localImageExtensionResolutionFailure(
    error: Exception,
    fallbackCode: String,
    fallbackMessage: String
): ImageGenerationProviderException {
    val code = (error as? LocalImageProductContractException)?.code ?: fallbackCode
    val httpStatus = when {
        code == "image_textual_inversion_trigger_missing" -> 422
        code.endsWith("_not_found") -> 404
        else -> 422
    }
    return ImageGenerationProviderException(
        code = code,
        httpStatus = httpStatus,
        message = error.message ?: fallbackMessage
    )
}

internal data class EmbeddedCharacterBookImportResult(
    val present: Boolean,
    val book: WorldBookRecord? = null,
    val error: String? = null,
    val warnings: List<String> = emptyList()
)

internal fun parseEmbeddedCharacterBook(
    card: CharacterCard,
    assistantId: String
): EmbeddedCharacterBookImportResult {
    val root = card.toJson()
    val data = root.optJSONObject("data") ?: root
    if (!data.has("character_book") || data.isNull("character_book")) {
        return EmbeddedCharacterBookImportResult(present = false)
    }
    val embedded = data.optJSONObject("character_book")
        ?: return EmbeddedCharacterBookImportResult(
            present = true,
            error = "The character card's character_book is not a valid object."
        )
    return runCatching {
        WorldBookCodec.parseDetailed(
            root = embedded,
            scope = WorldBookScope.ASSISTANT,
            assistantId = assistantId,
            fallbackName = "${card.name.ifBlank { "Import Role" }} World Book"
        )
    }.fold(
        onSuccess = { result ->
            if (result.book != null) {
                EmbeddedCharacterBookImportResult(
                    present = true,
                    book = result.book,
                    warnings = result.warnings
                )
            } else {
                EmbeddedCharacterBookImportResult(
                    present = true,
                    error = result.error ?: "No entries are available for the World Books contained in the rolecard."
                )
            }
        },
        onFailure = { error ->
            EmbeddedCharacterBookImportResult(
                present = true,
                error = error.message?.trim()?.takeIf(String::isNotBlank)
                    ?: "The role card contains a world book format that is invalid."
            )
        }
    )
}

internal fun embeddedCharacterBookStatusSuffix(
    result: EmbeddedCharacterBookImportResult,
    saveError: String? = null
): String {
    if (!result.present) return ""
    val book = result.book
    val status = when {
        result.error != null -> "Inline world book import failed: ${result.error} (playcard successfully imported)"
        book == null -> "Inline world book import failed: no entry available (playcard successfully imported)"
        !saveError.isNullOrBlank() -> "Internal world book saving failed: ${saveError.trim().take(240)} (playcard successfully imported)"
        else -> "Inline World Book Imported ${book.entries.size} Article"
    }
    val warnings = result.warnings.takeIf { book != null && saveError.isNullOrBlank() && it.isNotEmpty() }
        ?.joinToString("；")
    return if (warnings.isNullOrBlank()) "；$status" else "； ${status} ;tips: ${warnings}"
}

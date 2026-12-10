package com.muyuchat.mca

import android.app.Application
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun importAssistantCardFor(
    store: UiStateReadPort,
    scope: CoroutineScope,
    showStatus: (String) -> Unit,
    captureContentImportOwner: () -> ContentImportOwner,
    finishCharacterCardImport: suspend (CharacterCardParseResult, ContentImportOwner) -> Boolean,
    rawJson: String
) {
    if (store.state.value.isGenerating) {
        showStatus("Please stop the current generation before importing a rolecard")
        return
    }
    val owner = captureContentImportOwner()
    scope.launch {
        val result = withContext(Dispatchers.Default) {
            CharacterCardCodec.parseJson(rawJson)
        }
        finishCharacterCardImport(result, owner)
    }
}

internal fun importAssistantCardFileFor(
    store: UiStateReadPort,
    scope: CoroutineScope,
    application: Application,
    showStatus: (String) -> Unit,
    captureContentImportOwner: () -> ContentImportOwner,
    finishCharacterCardImport: suspend (CharacterCardParseResult, ContentImportOwner) -> Boolean,
    uriString: String,
    importOwner: ContentImportOwner? = null
) {
    if (store.state.value.isGenerating) {
        showStatus("Please stop the current generation before importing a rolecard")
        return
    }
    val owner = importOwner ?: captureContentImportOwner()
    scope.launch {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val uri = Uri.parse(uriString)
                val stream = application.contentResolver.openInputStream(uri)
                    ?: error("Could not open selected file")
                stream.use(CharacterCardCodec::parse)
            }.getOrElse { error ->
                CharacterCardParseResult.Failure(
                    CharacterCardParseError(
                        code = CharacterCardParseErrorCode.IO_ERROR,
                        message = error.message ?: "Could not read selected file",
                        cause = error
                    )
                )
            }
        }
        finishCharacterCardImport(result, owner)
    }
}

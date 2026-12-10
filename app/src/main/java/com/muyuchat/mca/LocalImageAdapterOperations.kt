package com.muyuchat.mca

import android.net.Uri
import kotlinx.coroutines.CancellationException

import android.app.Application
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * The owner seam for the local LoRA and Textual-Inversion catalogues: importing an artifact and
 * deleting one.
 *
 * Six members. **The two lifecycle locks stay in the ViewModel** -- the generation paths take them in
 * seven places for LoRA and four for Textual Inversion -- so this interface exposes a *locked section*
 * instead of the locks: [withLoraLifecycleLock] and [withTextualInversionLifecycleLock] run a block
 * while holding them. That keeps both the lock objects and the existing nesting order out of reach,
 * while the delete paths keep the guarantee they had: the "is this artifact in use?" check and the
 * store write happen under the same lock.
 *
 * The coroutine scope is a parameter on the two import/delete entry points, because a scope belongs to
 * the caller.
 */
internal interface LocalImageAdapterPort {

    fun uiState(): MainUiState

    fun updateUiState(transform: (LocalImageAdapterFields) -> LocalImageAdapterFields)

    val loraStore: LocalImageLoraStore

    val textualInversionStore: TextualInversionStore

    fun <T> withLoraLifecycleLock(block: () -> T): T

    fun <T> withTextualInversionLifecycleLock(block: () -> T): T
}

internal fun importLocalImageLoraAdapter(
    port: LocalImageAdapterPort,
    scope: CoroutineScope,
uriString: String) {
        val uri = runCatching { Uri.parse(uriString.trim()) }.getOrNull()
        if (uri == null || !uri.scheme.equals("content", ignoreCase = true)) {
            port.updateUiState {
                it.copy(localImageLoraMessage = "Please select a readable LoRA document.")
            }
            return
        }
        if (port.uiState().localImageLoraImporting) return
        val existingIds = port.uiState().localImageLoras.mapTo(mutableSetOf(), LocalImageLoraRecord::id)
        port.updateUiState {
            it.copy(
                localImageLoraImporting = true,
                localImageLoraMessage = "Importing LoRA..."
            )
        }
        scope.launch(Dispatchers.IO) {
            runCatching { port.loraStore.import(uri) }
                .onSuccess { record ->
                    val records = port.loraStore.load()
                    port.updateUiState {
                        it.copy(
                            localImageLoras = records,
                            localImageLoraImporting = false,
                            localImageLoraMessage = if (record.id in existingIds) {
                                "Same LoRA already exists: ${record.name}"
                            } else {
                                "Imported LoRA: ${record.name}"
                            }
                        )
                    }
                }
                .onFailure { error ->
                    port.updateUiState {
                        it.copy(
                            localImageLoraImporting = false,
                            localImageLoraMessage = "LoRA import failed: ${error.message?: "File Invalid"}"
                        )
                    }
                }
        }
    }

internal fun deleteLocalImageLoraAdapter(
    port: LocalImageAdapterPort,
    scope: CoroutineScope,
id: String) {
        val adapterId = id.trim()
        if (adapterId.isEmpty()) return
        scope.launch(Dispatchers.IO) {
            val deletion = port.withLoraLifecycleLock {
                if (adapterId in port.uiState().activeLocalImageLoraIds) {
                    false to "This LoRA is in use. Wait for the image task to finish before deleting it."
                } else {
                    val record = port.uiState().localImageLoras.firstOrNull { it.id == adapterId }
                    when {
                        record == null -> false to "LoRA no longer exists."
                        port.loraStore.delete(adapterId) -> true to "_Other Organiser ${record.name}"
                        else -> false to "The LoRA file failed to be deleted, and the index and file were kept."
                    }
                }
            }
            val records = port.loraStore.load()
            port.updateUiState {
                it.copy(
                    localImageLoras = records,
                    localImageLoraMessage = deletion.second
                )
            }
        }
    }

internal fun importLocalImageTextualInversionArtifact(
    port: LocalImageAdapterPort,
    scope: CoroutineScope,
uriString: String, trigger: String) {
        if (port.uiState().localImageTextualInversionLoading) {
            port.updateUiState {
                it.copy(localImageTextualInversionMessage = "Textual Inversion Library is still loaded, please try again later.")
            }
            return
        }
        val uri = runCatching { Uri.parse(uriString.trim()) }.getOrNull()
        val normalizedTrigger = trigger.trim()
        if (uri == null || !uri.scheme.equals("content", ignoreCase = true)) {
            port.updateUiState {
                it.copy(localImageTextualInversionMessage = "Select a readable Textual Investment document.")
            }
            return
        }
        if (!TextualInversionContract.TRIGGER_PATTERN.matches(normalizedTrigger)) {
            port.updateUiState {
                it.copy(localImageTextualInversionMessage = "Textual Inversion trigger word format is invalid.")
            }
            return
        }
        if (port.uiState().localImageTextualInversionImporting) return
        port.updateUiState {
            it.copy(
                localImageTextualInversionImporting = true,
                localImageTextualInversionMessage = "Importing Textual Inversion..."
            )
        }
        scope.launch(Dispatchers.IO) {
            try {
                val imported = port.textualInversionStore.importFromContentUri(
                    uri = uri,
                    trigger = normalizedTrigger
                )
                val records = port.textualInversionStore.load()
                port.updateUiState {
                    it.copy(
                        localImageTextualInversions = records,
                        localImageTextualInversionImporting = false,
                        localImageTextualInversionMessage = if (imported.duplicate) {
                            "Same Textual Inversion already exists: ${imported.artifact.name}"
                        } else {
                            "Imported Textual Inversion: ${imported.artifact.name}"
                        }
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                port.updateUiState {
                    it.copy(
                        localImageTextualInversionImporting = false,
                        localImageTextualInversionMessage =
                            "Textual Inversion import failed: ${error.message?: "File Invalid"}"
                    )
                }
            }
        }
    }

internal fun deleteLocalImageTextualInversionArtifact(
    port: LocalImageAdapterPort,
    scope: CoroutineScope,
id: String) {
        if (port.uiState().localImageTextualInversionLoading) {
            port.updateUiState {
                it.copy(localImageTextualInversionMessage = "Textual Inversion Library is still loaded, please try again later.")
            }
            return
        }
        val artifactId = runCatching { UUID.fromString(id.trim()).toString() }.getOrNull() ?: return
        scope.launch(Dispatchers.IO) {
            val reserved = port.withTextualInversionLifecycleLock {
                val state = port.uiState()
                when {
                    artifactId in state.activeLocalImageTextualInversionIds -> false
                    artifactId in state.deletingLocalImageTextualInversionIds -> false
                    else -> {
                        port.updateUiState {
                            it.copy(
                                deletingLocalImageTextualInversionIds =
                                    it.deletingLocalImageTextualInversionIds + artifactId
                            )
                        }
                        true
                    }
                }
            }
            if (!reserved) {
                port.updateUiState {
                    it.copy(
                        localImageTextualInversionMessage =
                            "The Textual Inversion is being used or deleted by the task."
                    )
                }
                return@launch
            }
            try {
                val record = port.uiState().localImageTextualInversions
                    .firstOrNull { it.id == artifactId }
                val deleted = port.textualInversionStore.clear(artifactId)
                val records = port.textualInversionStore.load()
                port.updateUiState {
                    it.copy(
                        localImageTextualInversions = records,
                        localImageTextualInversionMessage = when {
                            record == null || !deleted -> "Textual Inversion no longer exists."
                            else -> "Textual Inversion: ${record.name}"
                        }
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                port.updateUiState {
                    it.copy(
                        localImageTextualInversionMessage =
                            "Textual Inversion deleted: ${error.message?: "File Reserved"}"
                    )
                }
            } finally {
                port.withTextualInversionLifecycleLock {
                    port.updateUiState {
                        it.copy(
                            deletingLocalImageTextualInversionIds =
                                it.deletingLocalImageTextualInversionIds - artifactId
                        )
                    }
                }
            }
        }
    }

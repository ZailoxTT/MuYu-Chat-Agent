package com.muyuchat.mca

import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers

import android.app.Application
import kotlinx.coroutines.launch

/**
 * The owner seam for the local image-upscaler catalogue: importing a model, selecting one, and
 * deleting one.
 *
 * Five members. The upscale lifecycle lock is **not** handed out: [withUpscaleLifecycleLock] runs a
 * block while holding it and reports whether an upscale job is running, so the delete path keeps the
 * exact lock ordering it had (`imageLibraryMutationMutex` outside, this lock inside) without any
 * caller being able to hold or nest the lock itself.
 *
 * The selection id is persisted through [persistSelectedUpscalerId] because its **boolean result is
 * part of the user-visible contract**: the original used `commit()` and distinguished a successful
 * selection from one that could not be persisted, and that distinction drives two different messages.
 */
internal const val IMAGE_UPSCALER_SELECTED_ID = "selected_id"

internal interface LocalImageUpscalerPort {

    fun uiState(): MainUiState

    fun updateUiState(transform: (ImageUpscalerCatalogFields) -> ImageUpscalerCatalogFields)

    val upscalerStore: LocalImageUpscalerStore

    /** Persists the selected upscaler id and reports whether the write was committed. */
    fun persistSelectedUpscalerId(id: String?): Boolean

    /**
     * Runs [block] while holding the upscale lifecycle lock, passing whether an upscale job is
     * currently running. Used to answer "is this model in use" without exposing the lock.
     */
    fun <T> withUpscaleLifecycleLock(block: (upscaleRunning: Boolean) -> T): T
}

internal fun importLocalImageUpscalerModel(
    port: LocalImageUpscalerPort,
    scope: CoroutineScope,
uriString: String) {
        val uri = runCatching { Uri.parse(uriString.trim()) }.getOrNull()
        if (uri == null || !uri.scheme.equals("content", ignoreCase = true)) {
            port.updateUiState {
                it.copy(localImageUpscalerMessage = "Select the readable ESRGAN model document.")
            }
            return
        }
        if (port.uiState().localImageUpscalerImporting) return
        port.updateUiState {
            it.copy(
                localImageUpscalerImporting = true,
                localImageUpscalerMessage = "Importing magnification models..."
            )
        }
        scope.launch(Dispatchers.IO) {
            runCatching { port.upscalerStore.import(uri) }
                .onSuccess { imported ->
                    val records = port.upscalerStore.load()
                    val selectedId = imported.id.takeIf { id -> records.any { it.id == id } }
                        ?: records.firstOrNull()?.id
                    val selectionSaved = port.persistSelectedUpscalerId(selectedId)
                    if (!selectionSaved) {
                        port.updateUiState {
                            it.copy(
                                localImageUpscalers = records,
                                localImageUpscalerImporting = false,
                                localImageUpscalerMessage = "The magnification model has been imported, but the selected model has not been sustained."
                            )
                        }
                        return@onSuccess
                    }
                    port.updateUiState {
                        it.copy(
                            localImageUpscalers = records,
                            selectedLocalImageUpscalerId = selectedId,
                            localImageUpscalerImporting = false,
                            localImageUpscalerMessage = "Imported and selected magnification model: ${imported.name}"
                        )
                    }
                }
                .onFailure { error ->
                    port.updateUiState {
                        it.copy(
                            localImageUpscalerImporting = false,
                            localImageUpscalerMessage =
                                "Zooming model import failed: ${error.message?: "File Invalid"}"
                        )
                    }
                }
        }
    }

internal fun selectLocalImageUpscalerModel(
    port: LocalImageUpscalerPort,
id: String) {
        val upscalerId = id.trim()
        val record = port.uiState().localImageUpscalers.firstOrNull { it.id == upscalerId }
        if (record == null) {
            port.updateUiState {
                it.copy(localImageUpscalerMessage = "The selected magnification model does not exist, please re-select.")
            }
            return
        }
        val selectionSaved = port.persistSelectedUpscalerId(record.id)
        if (!selectionSaved) {
            port.updateUiState {
                it.copy(localImageUpscalerMessage = "The selected magnification model has not been sustained. Please try again.")
            }
            return
        }
        port.updateUiState {
            it.copy(
                selectedLocalImageUpscalerId = record.id,
                localImageUpscalerMessage = "A magnification model has been selected: ${record.name}"
            )
        }
    }

internal fun deleteLocalImageUpscalerModel(
    port: LocalImageUpscalerPort,
    scope: CoroutineScope,
id: String) {
        val upscalerId = id.trim()
        if (upscalerId.isEmpty()) return
        port.updateUiState { it.copy(localImageUpscalerDeletingId = upscalerId) }
        scope.launch(Dispatchers.IO) {
            val message = port.withUpscaleLifecycleLock { upscaleRunning ->
                if (upscaleRunning &&
                    port.uiState().activeLocalImageUpscalerId == upscalerId
                ) {
                    "The magnification model is being used for the current mission and will not be removed until after the end of the mission."
                } else {
                    val record = port.upscalerStore.load().firstOrNull { it.id == upscalerId }
                    when {
                        record == null -> "The magnification model no longer exists."
                        !port.upscalerStore.delete(upscalerId) ->
                            "The magnification model failed to delete and the index and file were kept."
                        else -> "Zooming model deleted: ${record.name}"
                    }
                }
            }
            val records = port.upscalerStore.load()
            val previousSelectedId = port.uiState().selectedLocalImageUpscalerId
            val selectedId = previousSelectedId?.takeIf { id -> records.any { it.id == id } }
                ?: records.firstOrNull()?.id
            val selectionSaved = port.persistSelectedUpscalerId(selectedId)
            port.updateUiState {
                it.copy(
                    localImageUpscalers = records,
                    selectedLocalImageUpscalerId = selectedId,
                    localImageUpscalerDeletingId = null,
                    localImageUpscalerMessage = if (selectionSaved) {
                        message
                    } else {
                        "${message} ; follow-up options are not sustainable."
                    }
                )
            }
        }
    }

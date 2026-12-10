package com.muyuchat.mca

import android.app.Application
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job

/**
 * Result of settling the active local image model selection against installed models.
 */
data class LocalImageSelection(
    val models: List<LocalImageModelRecord>,
    val selectedId: String?,
    val selectedBackend: ImageBackend,
    val qnnVerificationCurrentByModelId: Map<String, Boolean>
)

private fun LocalImageModelRecord.isReadyForManagedSelection(
    qnnVerificationCurrentByModelId: Map<String, Boolean>
): Boolean = localImageReadinessForUi(qnnVerificationCurrentByModelId[id]) == null

/**
 * Coordinates local image model management (import, verification, catalog settlement, removal),
 * image and file asset insertion/clearing, LoRAs, Textual Inversions, upscalers, and image asset deletion.
 */
internal class LocalImageLibraryAndModelCoordinator(
    private val store: UiStateWriter<ImageWorkspaceFields>,
    private val attachmentStore: UiStateWriter<ChatAttachmentFields>,
    private val modelSelectionStore: UiStateWriter<ImageModelSelectionFields>,
    private val modelCatalogStore: UiStateWriter<ModelCatalogFields>,
    private val adapterStore: UiStateWriter<LocalImageAdapterFields>,
    private val localImageAdapterPort: LocalImageAdapterPort,
    private val localImageUpscalerPort: LocalImageUpscalerPort,
    private val scope: CoroutineScope,
    private val application: Application,
    private val chatSessionStore: ChatSessionStore,
    private val localImageModelStore: LocalImageModelStore,
    private val localImageWorkerClient: LocalImageWorkerClient,
    private val localImageLoraStore: LocalImageLoraStore,
    private val managedRuntimeReadinessRefreshGate: ManagedRuntimeReadinessRefreshGate,
    private val launchModelOperation: (String, suspend CoroutineScope.() -> Unit) -> Unit,
    private val tryAcquireObservedImageGenerationLease: (String) -> LocalImageGenerationCoordinator.Lease?,
    private val releaseObservedImageGenerationLease: (LocalImageGenerationCoordinator.Lease) -> Boolean,
    private val showStatus: (String?) -> Unit,
    private val busy: (String) -> Unit,
    private val fail: (String) -> Unit,
    private val persistFiles: (List<FileAssetRecord>) -> Unit,
    private val activeImageGenerationModelId: () -> String?,
    private val activeLocalApiImageModelId: () -> String?
) {
    fun useImageAsset(imageId: String) {
        val image = store.state.value.images.firstOrNull { it.id == imageId } ?: return
        store.update { state ->
            val alreadyAttached = imageAttachmentRegex.findAll(state.input).any { match ->
                match.groupValues.getOrNull(2)?.trim() == image.uriString.trim()
            }
            if (alreadyAttached) {
                return@update state.copy(statusMessage = "This image is already in the current message: ${image.name}")
            }
            val separator = if (state.input.isBlank()) "" else "\n\n"
            state.copy(
                input = state.input + separator + image.toInputAttachment(),
                statusMessage = "Inserted picture: ${image.name}"
            )
        }
    }

    fun useFileAsset(fileId: String) {
        val file = store.state.value.files.firstOrNull { it.id == fileId } ?: return
        store.update { state ->
            val separator = if (state.input.isBlank()) "" else "\n\n"
            state.copy(
                input = state.input + separator + file.toInputAttachment(),
                statusMessage = "Inserted file: ${file.name}"
            )
        }
    }

    fun deleteFileAsset(fileId: String) {
        deleteFileAssetFor(
            store = attachmentStore,
            persistFiles = persistFiles,
            fileId = fileId
        )
    }

    fun clearFileLibrary(): Job? {
        return clearFileLibraryFor(
            store = attachmentStore,
            scope = scope,
            showStatus = showStatus,
            persistFiles = { files ->
                persistFilesFor(chatSessionStore, store, scope, files).await()
            }
        )
    }

    fun importLocalImageLora(uriString: String) =
        importLocalImageLoraAdapter(localImageAdapterPort, scope, uriString)

    fun deleteLocalImageLora(id: String) =
        deleteLocalImageLoraAdapter(localImageAdapterPort, scope, id)

    fun importLocalImageTextualInversion(uriString: String, trigger: String) =
        importLocalImageTextualInversionArtifact(localImageAdapterPort, scope, uriString, trigger)

    fun deleteLocalImageTextualInversion(id: String) =
        deleteLocalImageTextualInversionArtifact(localImageAdapterPort, scope, id)

    fun downloadOfficialViggleLora() =
        downloadOfficialViggleLoraFor(adapterStore, scope, localImageLoraStore)

    fun reportMissingLocalImageTextualInversionSelection() {
        store.update {
            it.copy(
                localImageTextualInversionMessage =
                    "The selected Textual Inversion has been deleted, please recheck.",
                statusMessage = "The selected Textual Inversion has been deleted, please recheck."
            )
        }
    }

    fun importLocalImageUpscaler(uriString: String) =
        importLocalImageUpscalerModel(localImageUpscalerPort, scope, uriString)

    fun selectLocalImageUpscaler(id: String) =
        selectLocalImageUpscalerModel(localImageUpscalerPort, id)

    fun deleteLocalImageUpscaler(id: String) =
        deleteLocalImageUpscalerModel(localImageUpscalerPort, scope, id)


    fun importLocalImageModel(uri: Uri) {
        launchModelOperation("Model operation not completed") {
            busy("Importing local image generation engine...")
            runCatching {
                localImageModelStore.importFromUri(uri)
            }
                .onSuccess { model ->
                    val selection = settleLocalImageSelection(model)
                    val readiness = model.localImageReadinessForUi(
                        selection.qnnVerificationCurrentByModelId[model.id]
                    )
                    val diagnostic = model.localImageVerificationDiagnosticMessage()
                    managedRuntimeReadinessRefreshGate.invalidate()
                    store.update {
                        it.copy(
                            localImageModels = selection.models,
                            qnnImageVerificationCurrentByModelId = selection.qnnVerificationCurrentByModelId,
                            selectedLocalImageModelId = selection.selectedId,
                            selectedImageBackend = selection.selectedBackend,
                            busy = false,
                            statusMessage = if (readiness != null) {
                                "Imported ${model.displayName}, but not yet: ${readiness}"
                            } else if (diagnostic != null) {
                                "Imported local image generation engine: ${model.displayName} ； ${diagnostic}"
                            } else {
                                "Imported local image generation engine: ${model.displayName}"
                            }
                        )
                    }
                }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    fail(error.message ?: "Local image generation engine import failed")
                }
        }
    }

    fun verifyLocalImageModel(modelId: String) {
        verifyLocalImageModelFor(
            store = modelCatalogStore,
            scope = scope,
            application = application,
            localImageModelStore = localImageModelStore,
            localImageWorkerClient = localImageWorkerClient,
            tryAcquireObservedImageGenerationLease = tryAcquireObservedImageGenerationLease,
            releaseObservedImageGenerationLease = releaseObservedImageGenerationLease,
            managedRuntimeReadinessRefreshGate = managedRuntimeReadinessRefreshGate,
            showStatus = showStatus,
            busy = busy,
            modelId = modelId
        )
    }

    fun removeLocalImageModelRecord(modelId: String) {
        launchModelOperation("Model log operation not completed") {
            if (activeImageGenerationModelId() == modelId || activeLocalApiImageModelId() == modelId) {
                showStatus("The model is currently being used for the photo job, please remove the record after you have finished.")
                return@launchModelOperation
            }
            val removed = store.state.value.localImageModels.firstOrNull { it.matchesCatalogId(modelId) }
            val success = localImageModelStore.removeModelRecord(modelId)
            settleAndApplyLocalImageModelCatalogUpdate(
                store = modelSelectionStore,
                localImageModelStore = localImageModelStore,
                context = application,
                managedRuntimeReadinessRefreshGate = managedRuntimeReadinessRefreshGate,
                statusMessage = if (success) "Removed directory record: ${removed?.displayName?: "Model"} ; documents remain in place."
                    else "No local image model records found."
            )
        }
    }

    /** Must be called from an IO coroutine. */
    fun settleLocalImageSelection(
        preferred: LocalImageModelRecord
    ): LocalImageSelection {
        val models = localImageModelStore.loadModels()
        val preferredModel = models.firstOrNull { it.matchesCatalogId(preferred.id) } ?: preferred
        val qnnVerificationCurrentByModelId = currentQnnImageVerificationByModelId(application, models)
        val currentSelectedId = localImageModelStore.loadSelectedModelId()
        val currentBackend = localImageModelStore.loadSelectedBackend()
        val currentReadyId = currentSelectedId?.takeIf { id ->
            models.any {
                it.id == id && it.isReadyForManagedSelection(qnnVerificationCurrentByModelId)
            }
        }
        val preferredReady = preferredModel.isReadyForManagedSelection(qnnVerificationCurrentByModelId)
        val selectedId = when {
            preferredReady -> preferredModel.id
            currentReadyId != null -> currentReadyId
            else -> models.firstOrNull {
                it.isReadyForManagedSelection(qnnVerificationCurrentByModelId)
            }?.id
        }
        localImageModelStore.saveSelectedModelId(selectedId)
        val selectedBackend = when {
            preferredReady -> ImageBackend.LOCAL
            selectedId == null && currentBackend == ImageBackend.LOCAL -> ImageBackend.CLOUD
            else -> currentBackend
        }
        localImageModelStore.saveSelectedBackend(selectedBackend)
        return LocalImageSelection(
            models = models,
            selectedId = selectedId,
            selectedBackend = selectedBackend,
            qnnVerificationCurrentByModelId = qnnVerificationCurrentByModelId
        )
    }
}

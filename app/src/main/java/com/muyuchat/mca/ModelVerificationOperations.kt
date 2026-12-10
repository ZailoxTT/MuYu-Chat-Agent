package com.muyuchat.mca

import android.app.Application
import com.muyuchat.core.modelstore.ChatModelRuntime
import com.muyuchat.core.modelstore.ModelManifest
import com.muyuchat.core.modelstore.ModelStoreRepository
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal fun Pair<Boolean, String>.toLocalImageVerificationStatus(
    runtime: LocalImageRuntime,
    family: LocalImageModelFamily
): LocalImageVerificationStatus =
    when {
        !first -> LocalImageVerificationStatus.FAILED
        runtime == LocalImageRuntime.MNN_DIFFUSION -> LocalImageVerificationStatus.MNN_SMOKE_PASSED
        runtime == LocalImageRuntime.QNN_HTP && family == LocalImageModelFamily.SDXL ->
            LocalImageVerificationStatus.QNN_IMAGE_SMOKE_PASSED
        else -> LocalImageVerificationStatus.PASSED
    }

internal data class QnnVerificationPersistence(
    val verification: Pair<Boolean, String>,
    val stamp: String
)

internal fun qnnVerificationPersistence(
    application: Application,
    model: LocalImageModelRecord,
    verification: Pair<Boolean, String>,
    execution: QnnImageExecutionEvidence? = null
): QnnVerificationPersistence {
    if (model.runtime != LocalImageRuntime.QNN_HTP || !verification.first) {
        return QnnVerificationPersistence(verification, "")
    }
    return runCatching {
        val bundleRoot = model.bundleRoot
            ?.takeIf { it.isNotBlank() }
            ?.let(::File)
            ?: File(model.path).parentFile
            ?: error("The QNN image engine lacks a complete catalogue of components.")
        QnnVerificationPersistence(
            verification = verification,
            stamp = qnnImageVerificationStampFor(
                application, bundleRoot,
                execution = requireNotNull(execution) { "QNN execution evidence is missing." }
            )
        )
    }.getOrElse { error ->
        QnnVerificationPersistence(
            verification = false to "QNN pass check complete, but cannot save current device/time check stamp: ${error.message?: "Unknown error"}",
            stamp = ""
        )
    }
}

internal fun verifyLocalImageModelFor(
    store: UiStateWriter<ModelCatalogFields>,
    scope: CoroutineScope,
    application: Application,
    localImageModelStore: LocalImageModelStore,
    localImageWorkerClient: LocalImageWorkerClient,
    tryAcquireObservedImageGenerationLease: (String) -> LocalImageGenerationCoordinator.Lease?,
    releaseObservedImageGenerationLease: (LocalImageGenerationCoordinator.Lease) -> Boolean,
    managedRuntimeReadinessRefreshGate: ManagedRuntimeReadinessRefreshGate,
    showStatus: (String) -> Unit,
    busy: (String) -> Unit,
    modelId: String
) {
    scope.launch(Dispatchers.IO) {
        val model = store.state.value.localImageModels.firstOrNull { it.matchesCatalogId(modelId) }
        if (model == null) {
            showStatus("No local image generation engine found")
            return@launch
        }
        val verificationRequestId = "verify-image-${System.currentTimeMillis()}-${UUID.randomUUID()}"
        val generationLease = tryAcquireObservedImageGenerationLease(verificationRequestId)
        if (generationLease == null) {
            store.update {
                it.copy(statusMessage = "A photo job is already running. Please wait for the model to be validated.")
            }
            return@launch
        }
        try {
            model.localImageStructuralReadinessMessage()?.let { readiness ->
                store.update {
                    it.copy(statusMessage = "Image engine validation not started: ${readiness}")
                }
                return@launch
            }
            busy("Validation ${model.displayName}...")
            val primary = File(model.path)
            val readiness = model.localImageReadinessMessage()
            val structuralReadiness = model.localImageStructuralReadinessMessage()
            val readable = model.configured && primary.isFile && primary.canRead()
            var qnnExecution: QnnImageExecutionEvidence? = null
            var verification = when {
                !readable -> false to "The main model file is not readable. Please re-import or redownload."
                model.runtime == LocalImageRuntime.MNN_DIFFUSION && structuralReadiness != null ->
                    false to structuralReadiness
                model.runtime == LocalImageRuntime.MNN_DIFFUSION ->
                    verifyMnnDiffusionImageRuntime(localImageWorkerClient, model)
                model.runtime == LocalImageRuntime.QNN_HTP && structuralReadiness != null ->
                    false to structuralReadiness
                model.runtime == LocalImageRuntime.QNN_HTP ->
                    verifyQnnImageRuntime(localImageWorkerClient, model).also { qnnExecution = it.execution }.verification
                readiness != null -> false to readiness
                else -> {
                    val componentText = if (model.componentCount > 1) ",Part ${model.componentCount} individual" else ""
                    true to "Main model readable ${componentText}, which can be used for the local graphics of the picture page."
                }
            }
            val qnnPersistence = qnnVerificationPersistence(application, model, verification, qnnExecution)
            verification = qnnPersistence.verification
            val verifiedModel = model.copy(
                verificationStatus = verification.toLocalImageVerificationStatus(model.runtime, model.family),
                verificationMessage = verification.second,
                verifiedAt = System.currentTimeMillis(),
                qnnVerificationStamp = qnnPersistence.stamp
            )
            val models = localImageModelStore.updateModel(verifiedModel)
            val qnnVerificationCurrentByModelId = currentQnnImageVerificationByModelId(application, models)
            val selectedId = selectedReadyLocalImageModelId(
                models = models,
                qnnVerificationCurrentByModelId = qnnVerificationCurrentByModelId,
                preferredId = localImageModelStore.loadSelectedModelId()
            )
            if (selectedId != localImageModelStore.loadSelectedModelId()) {
                localImageModelStore.saveSelectedModelId(selectedId)
            }
            val message = if (verification.first) {
                "Image engine verified: ${verification.second}"
            } else {
                "Image engine verification failed: ${verification.second}"
            }
            managedRuntimeReadinessRefreshGate.invalidate()
            store.update {
                it.copy(
                    localImageModels = models,
                    qnnImageVerificationCurrentByModelId = qnnVerificationCurrentByModelId,
                    selectedLocalImageModelId = selectedId,
                    selectedImageBackend = if (selectedId == null && it.selectedImageBackend == ImageBackend.LOCAL) {
                        ImageBackend.CLOUD
                    } else {
                        it.selectedImageBackend
                    },
                    busy = false,
                    statusMessage = message
                )
            }
        } finally {
            check(releaseObservedImageGenerationLease(generationLease)) {
                "Image verification lease was replaced before request completion."
            }
        }
    }
}

internal fun verifyModelFor(
    store: UiStateWriter<ModelCatalogFields>,
    application: Application,
    modelStore: ModelStoreRepository,
    managedRuntimeReadinessRefreshGate: ManagedRuntimeReadinessRefreshGate,
    publishManagedChatCatalogAfterValidation: () -> ManagedChatCatalogSnapshot,
    busy: (String) -> Unit,
    launchModelOperation: (String, suspend CoroutineScope.() -> Unit) -> Job,
    model: ModelManifest
) {
    launchModelOperation("Model operation not completed") {
        busy("Validation ${model.displayName}...")
        val result = modelStore.validateForLoad(model.id)
        val validatedCatalog = publishManagedChatCatalogAfterValidation()
        val validatedModel = validatedCatalog.models.firstOrNull { it.id == model.id } ?: model
        val qairtDryRun = if (
            result.canLoad &&
            validatedModel.runtime == ChatModelRuntime.GENIEX_QAIRT &&
            validatedModel.id !in validatedCatalog.qairtVerifiedLocalModelIds
        ) {
            store.update {
                it.copy(statusMessage = "Model package verified, QAIRT profile/generate/destroy diagnostics being performed in an independent process...")
            }
            runCatching {
                val params = store.state.value.params
                QairtDryRunWorkerClient(application).certify(
                    modelId = validatedModel.id,
                    nCtx = params.nCtx,
                    nThreads = params.nThreads
                ) { progress ->
                    store.update { state ->
                        if (state.busy) state.copy(statusMessage = progress.message) else state
                    }
                }
            }
        } else {
            null
        }
        val localModels = modelStore.listModels()
        val qairtVerifiedIds = currentQairtVerifiedLocalModelIds(application, localModels)
        val qairtVerified = validatedModel.id in qairtVerifiedIds
        managedRuntimeReadinessRefreshGate.invalidate()
        store.update {
            it.copy(
                busy = false,
                models = localModels,
                qairtVerifiedLocalModelIds = qairtVerifiedIds,
                qairtVerifiedRecommendationIds = verifiedQairtRecommendationIds(
                    models = localModels,
                    verifiedLocalModelIds = qairtVerifiedIds,
                    recommendations = it.recommendedRemoteModels
                ),
                statusMessage = when {
                    !result.canLoad -> "Model verification failed: ${result.message}"
                    qairtDryRun?.isFailure == true ->
                        "QAIRT running diagnosis failed: ${qairtDryRun.exceptionOrNull()?.message.orEmpty()}. Still can attempt to load it directly. The actual native result determines compatibility."
                    qairtDryRun?.isSuccess == true && !qairtVerified ->
                        "QAIRT runs a completed diagnosis but does not write to the evidence record; this does not prevent the model from loading."
                    validatedModel.runtime == ChatModelRuntime.GENIEX_QAIRT && !qairtVerified ->
                        "Model package completeness verified; can be directly loaded in isolation."
                    qairtDryRun?.isSuccess == true ->
                        "QAIRT runs a diagnostic pass: Quillon NPU confirmed, fixed answer and clean unloaded."
                    validatedModel.runtime == ChatModelRuntime.GENIEX_QAIRT ->
                        "The complete validation of the model package has been completed and the diagnostic evidence of current equipment operation is available."
                    else -> "Model validation is made: ${result.message}"
                }
            )
        }
    }
}

package com.muyuchat.mca

import android.content.Context
import com.muyuchat.core.download.*
import com.muyuchat.core.modelstore.ModelManifest
import com.muyuchat.core.modelstore.ModelStoreRepository
import com.muyuchat.core.deviceprofile.DeviceProfile
import com.muyuchat.core.deviceprofile.DeviceProfileReader
import com.muyuchat.core.deviceprofile.DeviceAccelerationAnalyzer
import com.muyuchat.core.deviceprofile.QnnRuntimeProfileSelector
import com.muyuchat.core.nativebridge.NativeQnnBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.zip.ZipInputStream
import org.json.JSONObject

internal class ManagedModelDownloadInstaller(internal val context: Context, private val projectorTargetId: String?) {
    internal val modelStore = ModelStoreRepository(context)
    internal val localImageModelStore = LocalImageModelStore(context)
    internal val modelScopeClient = ModelScopeClient()
    internal val downloader = ResumableDownloader()
    internal val device by lazy { DeviceProfileReader(context).read() }
    internal val _uiState = MutableStateFlow(ManagedDownloadProgress())
    val progress get() = _uiState
    internal fun busy(message: String) { _uiState.update { it.copy(
        downloadSpeedBytesPerSecond = 0L, downloadRemainingSeconds = null,
        statusMessage = message,
        phase = com.muyuchat.feature.modelhub.ModelHubDownloadPhase.INSTALLING
    ) } }
    internal fun integrityPassed(message: String = "The size of all download components and SHA-256 are consistent with the catalogue statement.") {
        _uiState.update { it.copy(
            phase = com.muyuchat.feature.modelhub.ModelHubDownloadPhase.INTEGRITY_CHECK,
            downloadSpeedBytesPerSecond = 0L, downloadRemainingSeconds = null,
            integrityStatus = "PASSED", integrityMessage = message
        ) }
    }
    internal fun executionResult(status: String, message: String) {
        _uiState.update { it.copy(
            phase = com.muyuchat.feature.modelhub.ModelHubDownloadPhase.EXECUTION_CHECK,
            downloadSpeedBytesPerSecond = 0L, downloadRemainingSeconds = null,
            executionStatus = status, executionMessage = message
        ) }
    }
    /** Publish a terminal installer failure without hiding a previously proven file check. */
    internal fun markFailure(error: Throwable) {
        val message = error.message?.takeIf(String::isNotBlank) ?: "Failed to download or install."
        _uiState.update {
            val source = when (it.phase) {
                com.muyuchat.feature.modelhub.ModelHubDownloadPhase.QUEUED,
                com.muyuchat.feature.modelhub.ModelHubDownloadPhase.DOWNLOADING ->
                    com.muyuchat.feature.modelhub.ModelHubDownloadFailureSource.DOWNLOAD
                com.muyuchat.feature.modelhub.ModelHubDownloadPhase.INSTALLING ->
                    com.muyuchat.feature.modelhub.ModelHubDownloadFailureSource.INSTALL
                com.muyuchat.feature.modelhub.ModelHubDownloadPhase.INTEGRITY_CHECK ->
                    com.muyuchat.feature.modelhub.ModelHubDownloadFailureSource.INTEGRITY
                else -> com.muyuchat.feature.modelhub.ModelHubDownloadFailureSource.EXECUTION
            }
            it.copy(
                failureSource = source,
                integrityStatus = if (source == com.muyuchat.feature.modelhub.ModelHubDownloadFailureSource.INTEGRITY) "FAILED" else it.integrityStatus,
                integrityMessage = if (source == com.muyuchat.feature.modelhub.ModelHubDownloadFailureSource.INTEGRITY) message else it.integrityMessage,
                executionStatus = if (source == com.muyuchat.feature.modelhub.ModelHubDownloadFailureSource.EXECUTION) "FAILED" else it.executionStatus,
                executionMessage = if (source == com.muyuchat.feature.modelhub.ModelHubDownloadFailureSource.EXECUTION) message else it.executionMessage,
                statusMessage = "Download or installation failed: ${message}"
            )
        }
    }
    internal fun logCommittedCleanupFailure(error: Throwable) {
        android.util.Log.w("McaModelDownload", "Installation completed. MCA will retry cleaning up the leftover files later.", error)
    }

    internal fun cleanupCommittedDownloadArtifact(file: File) {
        runCatching {
            check(!file.exists() || file.delete()) { "Downloading of the installed model pending file cleanup failed: ${file}" }
        }.exceptionOrNull()?.let(::logCommittedCleanupFailure)
    }

    private fun formatBytes(bytes: Long) = "%.1f MB".format(bytes / 1048576.0)

    internal fun inspectQnnBundleCompatibility(
        bundleDir: File,
        installedBundle: ImageEngineBundleSpec
    ): QnnBundlePreflight =
        inspectQnnBundleCompatibility(bundleDir, installedBundle, device) { root ->
            org.json.JSONArray(qnnRuntimeDirectoriesFor(context, root)).toString()
        }
    suspend fun install(request: ManagedDownloadRequest): InstalledManagedDownload {
        _uiState.value = ManagedDownloadProgress(
            downloadStatus = DownloadStatus.RUNNING,
            phase = com.muyuchat.feature.modelhub.ModelHubDownloadPhase.DOWNLOADING,
            statusMessage = "Preparing downloads...",
            integrityStatus = "RUNNING",
            executionStatus = "PENDING"
        )
        val recommendation = request.recommendationId?.let { id ->
            modelScopeClient.recommendedModels().firstOrNull { it.id == id }
                ?: error("The recommended model has been updated, and please update the recommendation page and redownload it.")
        }
        if (recommendation != null) {
            check(request.catalogFingerprint == managedCatalogFingerprint(recommendation)) {
                "The component configuration of the recommended model has been updated and the old progress has been maintained. Please redownend the recommendation page after it has been updated."
            }
            when {
                recommendation.mnnModelBundle != null -> {
                    val model = downloadRecommendedMnnBundle(recommendation)
                    integrityPassed("MNN completed all components size, SHA-256 and installed audit verification.")
                    executionResult("PREFLIGHT_PASSED", "MNN component structure and configuration have been pre-checked; the backend compatibility of the machine is confirmed at first loading.")
                    val checks = _uiState.value
                    return InstalledManagedDownload(modelId = model.id, message = "Downloaded and imported: ${model.displayName}",
                        integrityStatus = checks.integrityStatus, integrityMessage = checks.integrityMessage,
                        executionStatus = checks.executionStatus, executionMessage = checks.executionMessage)
                }
                recommendation.chatRuntime == RecommendedChatRuntime.GENIEX_QAIRT -> {
                    val model = downloadRecommendedQairtChatBundle(recommendation)
                    integrityPassed("The contents of the QNN chat engine compressor and installation have been fully verified.")
                    executionResult("PREFLIGHT_PASSED", "The QNN Chat Engine has completed the structural pre-check; it is verified that it is compatible when first loaded.")
                    val checks = _uiState.value
                    return InstalledManagedDownload(modelId = model.id, message = "Downloaded and imported: ${model.displayName}",
                        integrityStatus = checks.integrityStatus, integrityMessage = checks.integrityMessage,
                        executionStatus = checks.executionStatus, executionMessage = checks.executionMessage)
                }
                recommendation.visionModelBundle != null -> {
                    return when (val result = downloadRecommendedVisionBundle(recommendation)) {
                        is VisionBundleDownloadResult.ChatModel -> InstalledManagedDownload(modelId = result.model.id,
                            message = "Imported multimodular models and bound visual projector: ${result.model.displayName}",
                            integrityStatus = _uiState.value.integrityStatus,
                            integrityMessage = _uiState.value.integrityMessage,
                            executionStatus = "PREFLIGHT_PASSED",
                            executionMessage = "Model and visual projector completed structural pre-screening; confirmation of incompatibility at first loading")
                        is VisionBundleDownloadResult.EngineBundle -> InstalledManagedDownload(
                            message = "Imported: ${result.displayName} 。 ${result.report.message}",
                            integrityStatus = _uiState.value.integrityStatus,
                            integrityMessage = _uiState.value.integrityMessage,
                            executionStatus = _uiState.value.executionStatus,
                            executionMessage = _uiState.value.executionMessage)
                    }
                }
                recommendation.remoteImageBundle != null -> {
                    val image = downloadRecommendedRemoteImageBundle(
                        recommendation,
                        request.imageBundleVariantId
                    )
                    val checks = _uiState.value
                    return InstalledManagedDownload(
                        imageId = image.id,
                        message = "Downloaded and imported raw image models: ${image.displayName}",
                        integrityStatus = checks.integrityStatus,
                        integrityMessage = checks.integrityMessage,
                        executionStatus = checks.executionStatus,
                        executionMessage = checks.executionMessage
                    )
                }
                recommendation.imageEngineBundle != null -> {
                    val image = downloadRecommendedImageBundle(recommendation)
                    val checks = _uiState.value
                    return InstalledManagedDownload(
                        imageId = image.id,
                        message = "Downloaded and imported raw image models: ${image.displayName}",
                        integrityStatus = checks.integrityStatus,
                        integrityMessage = checks.integrityMessage,
                        executionStatus = checks.executionStatus,
                        executionMessage = checks.executionMessage
                    )
                }
            }
        }
        val remote = request.remote ?: modelScopeClient.recommendedFile(requireNotNull(recommendation))
        return when (val result = download(remote, recommendation?.chatRuntime)) {
            is DownloadedModelRegistration.Chat -> InstalledManagedDownload(modelId = result.model.id, message = "Downloaded and imported: ${result.model.displayName}",
                integrityStatus = _uiState.value.integrityStatus, integrityMessage = _uiState.value.integrityMessage,
                executionStatus = _uiState.value.executionStatus, executionMessage = _uiState.value.executionMessage)
            is DownloadedModelRegistration.Image -> InstalledManagedDownload(imageId = result.model.id, message = "Downloaded and imported raw image models: ${result.model.displayName}",
                integrityStatus = _uiState.value.integrityStatus, integrityMessage = _uiState.value.integrityMessage,
                executionStatus = _uiState.value.executionStatus, executionMessage = _uiState.value.executionMessage)
            is DownloadedModelRegistration.VisionProjector -> InstalledManagedDownload(modelId = result.model.id, projector = true, message = "Downloaded and bound visual projector",
                integrityStatus = _uiState.value.integrityStatus, integrityMessage = _uiState.value.integrityMessage,
                executionStatus = _uiState.value.executionStatus, executionMessage = _uiState.value.executionMessage)
        }
    }
    internal suspend fun downloadVerifiedOrResume(remote: RemoteModelFile, part: File, final: File,
        progress: (DownloadTaskSnapshot) -> Unit) {
        val receipt = CompletedDownloadReceipt(final, managedRemoteIdentity(remote))
        if (receipt.matches(remote)) return
        downloader.download(remote, part, final, progress)
        receipt.record()
    }

    private suspend fun download(
        remote: RemoteModelFile,
        chatRuntime: RecommendedChatRuntime? = null
    ): DownloadedModelRegistration {
        return run {
                val remoteKind = remote.fileKind()
                if (remoteKind == RemoteModelFileKind.MNN_COMPONENT) {
                    error("MNN components need to be downloaded or imported as a complete high speed engine package. Please return to the recommended card to click \" Download MNN \", or select a full component at a time.")
                }
                val imageModel = remote.isImageModelCandidate()
                val targetVisionModel = if (remoteKind == RemoteModelFileKind.PROJECTOR) {
                    modelStore.getModel(requireNotNull(projectorTargetId) { "Please select the main model of the visual projector that you want to bind." })
                        ?: error("The main model of the projector that you want to bind to is no longer available, re-select.")
                } else {
                    null
                }
                val downloadRoot = if (imageModel) localImageModelStore.managedBundleDirFor("single-${managedRemoteIdentity(remote)}")
                    else modelStore.managedBundleDirFor("single-${managedRemoteIdentity(remote)}")
                val finalFile = if (imageModel) localImageModelStore.managedBundleFileFor(downloadRoot, remote.name)
                    else modelStore.managedBundleFileFor(downloadRoot, remote.name)
                val tempFile = File(finalFile.parentFile, ".${managedRemoteIdentity(remote)}.part")
                downloadVerifiedOrResume(remote, tempFile, finalFile) { snapshot ->
                    _uiState.update {
                        it.copy(
                            phase = com.muyuchat.feature.modelhub.ModelHubDownloadPhase.DOWNLOADING,
                            downloadFileName = snapshot.fileName,
                            downloadedBytes = snapshot.downloadedBytes,
                            downloadTotalBytes = snapshot.expectedLength,
                            downloadSpeedBytesPerSecond = snapshot.speedBytesPerSecond,
                            downloadRemainingSeconds = snapshot.remainingSeconds,
                            downloadStatus = if (snapshot.status == DownloadStatus.DONE) DownloadStatus.RUNNING else snapshot.status,
                            statusMessage = snapshot.errorMessage ?: "Downloading ${snapshot.fileName}"
                        )
                    }
                }
                busy("Download completed, checking and auto-importing local models...")
                integrityPassed("The file has been verified by size and SHA-256.")
                val registration = if (imageModel) {
                    DownloadedModelRegistration.Image(localImageModelStore.registerDownloadedModel(finalFile, remote))
                } else if (remoteKind == RemoteModelFileKind.PROJECTOR && targetVisionModel != null) {
                    DownloadedModelRegistration.VisionProjector(
                        model = modelStore.attachVisionProjectorFile(targetVisionModel.id, finalFile, remote.name),
                        // The observer reloads the active model when this target is
                        // currently loaded.  Keep the registration explicit so a
                        // future worker/UI path cannot silently leave a stale text
                        // session after binding the projector.
                        shouldReload = true
                    )
                } else {
                    DownloadedModelRegistration.Chat(
                        modelStore.registerDownloadedModel(
                            file = finalFile,
                            repoId = remote.repoId,
                            revision = remote.revision,
                            license = remote.license,
                            source = remote.provider.toModelSource(),
                            runtime = if (chatRuntime == RecommendedChatRuntime.GENIEX_LLAMA_CPP) {
                                com.muyuchat.core.modelstore.ChatModelRuntime.GENIEX_LLAMA_CPP
                            } else {
                                com.muyuchat.core.modelstore.ChatModelRuntime.LLAMA_CPP
                            }
                        )
                    )
                }
                executionResult("PENDING", "The file is imported; compatibility with this machine will be confirmed at the first loading or validation of the model page.")
                registration
        }
    }
}

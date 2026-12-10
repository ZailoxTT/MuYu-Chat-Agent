package com.muyuchat.mca

import android.app.Application
import android.content.Intent
import android.net.Uri
import com.muyuchat.core.deviceprofile.DeviceProfile
import com.muyuchat.core.download.ModelScopeClient
import com.muyuchat.core.download.ModelScopeHubModel
import com.muyuchat.core.download.ModelScopeRecommendedModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Coordinator for ModelScope Hub exploration, search, recommendation inspection,
 * and external page navigation.
 */
internal class ModelScopeHubCoordinator(
    private val scope: CoroutineScope,
    private val store: UiStateWriter<ModelHubFields>,
    private val client: ModelScopeClient,
    private val application: Application,
    private val currentDeviceProfile: () -> DeviceProfile,
    private val busy: (String) -> Unit,
    private val fail: (String) -> Unit,
    private val showStatus: (String) -> Unit,
    private val enqueueManagedDownload: (ManagedDownloadRequest, Boolean) -> Unit
) {
    fun fetchRemoteFiles() =
        fetchRemoteFilesFor(scope, store, client, busy, fail, store.current.repoInput)

    fun fetchRecommendedFiles(model: ModelScopeRecommendedModel) =
        fetchRecommendedFilesFor(
            scope,
            store,
            client,
            busy,
            fail,
            showStatus,
            currentDeviceProfile(),
            model
        )

    fun downloadRecommended(
        model: ModelScopeRecommendedModel,
        useAfterDownload: Boolean = false,
        imageBundleVariantId: String? = null
    ) = downloadRecommendedFor(model, useAfterDownload, imageBundleVariantId, fail, enqueueManagedDownload)

    fun searchHubModels(reset: Boolean = true) =
        searchHubModelsFor(
            scope,
            store,
            client,
            busy,
            fail,
            store.current.hubQuery,
            store.current.hubPage,
            store.current.hubModels,
            reset
        )

    fun fetchHubModelFiles(model: ModelScopeHubModel) =
        fetchHubModelFilesFor(scope, store, client, busy, fail, model)

    fun openModelScopePage(url: String) =
        openModelScopePageFor(application, fail, url)
}

/**
 * Operations for ModelScope Hub exploration, search, recommendation inspection,
 * and external page navigation.
 */
internal fun fetchRemoteFilesFor(
    scope: CoroutineScope,
    store: UiStateWriter<ModelHubFields>,
    client: ModelScopeClient,
    busy: (String) -> Unit,
    fail: (String) -> Unit,
    repoInput: String
) {
    scope.launch(Dispatchers.IO) {
        busy("Querying ModelScope local reasoning file...")
        runCatching {
            client.listEngineFiles(repoInput)
        }.onSuccess { files ->
            store.update {
                it.copy(remoteFiles = files, busy = false, statusMessage = "Found it. ${files.size} A local reasoning file")
            }
        }.onFailure { error ->
            fail("_Other Organiser ${error.message}")
        }
    }
}

internal fun fetchRecommendedFilesFor(
    scope: CoroutineScope,
    store: UiStateWriter<ModelHubFields>,
    client: ModelScopeClient,
    busy: (String) -> Unit,
    fail: (String) -> Unit,
    showStatus: (String) -> Unit,
    deviceProfile: DeviceProfile,
    model: ModelScopeRecommendedModel
) {
    recommendedDownloadBlockReason(model)?.let { reason ->
        showStatus(reason)
        return
    }
    scope.launch(Dispatchers.IO) {
        busy("Reading recommended models: ${model.title}...")
        runCatching {
            client.listRecommendedFiles(
                model = model,
                preferredQairtChipsets = preferredQairtChipsets(deviceProfile)
            )
        }.onSuccess { files ->
            store.update {
                it.copy(
                    repoInput = model.repoId,
                    remoteFiles = files,
                    busy = false,
                    statusMessage = "Listed ${model.title} It's... ${files.size} Model component"
                )
            }
        }.onFailure { error ->
            fail("Suggested model reading failure: ${error.message}")
        }
    }
}

internal fun downloadRecommendedFor(
    model: ModelScopeRecommendedModel,
    useAfterDownload: Boolean,
    imageBundleVariantId: String? = null,
    fail: (String) -> Unit,
    enqueueManagedDownload: (ManagedDownloadRequest, Boolean) -> Unit
) {
    val blocked = recommendedDownloadBlockReason(model)
    if (blocked != null) {
        fail(blocked)
        return
    }
    enqueueManagedDownload(ManagedDownloadRequest.recommended(model, imageBundleVariantId), useAfterDownload)
}

internal fun recommendedDownloadBlockReason(model: ModelScopeRecommendedModel): String? {
    return if (model.downloadable) null else model.downloadBlockReason ?: "The model is not available for download."
}

internal fun searchHubModelsFor(
    scope: CoroutineScope,
    store: UiStateWriter<ModelHubFields>,
    client: ModelScopeClient,
    busy: (String) -> Unit,
    fail: (String) -> Unit,
    hubQuery: String,
    hubPage: Int,
    currentHubModels: List<ModelScopeHubModel>,
    reset: Boolean
) {
    val query = hubQuery.ifBlank { "MNN Qwen3.5" }
    val nextPage = if (reset) 1 else hubPage + 1
    scope.launch(Dispatchers.IO) {
        busy("Pulling the model list from Marta API...")
        runCatching {
            client.searchModels(query = query, pageNumber = nextPage)
        }.onSuccess { result ->
            store.update {
                it.copy(
                    hubModels = if (reset) result.models else currentHubModels + result.models,
                    hubPage = result.pageNumber,
                    hubTotalCount = result.totalCount,
                    busy = false,
                    statusMessage = "Mortar model: No. ${result.pageNumber} Pages shown ${if (reset) result.models.size else currentHubModels.size + result.models.size} / ${result.totalCount}"
                )
            }
        }.onFailure { error ->
            fail("The mortuary model failed: ${error.message}")
        }
    }
}

internal fun fetchHubModelFilesFor(
    scope: CoroutineScope,
    store: UiStateWriter<ModelHubFields>,
    client: ModelScopeClient,
    busy: (String) -> Unit,
    fail: (String) -> Unit,
    model: ModelScopeHubModel
) {
    store.update { it.copy(repoInput = model.id) }
    scope.launch(Dispatchers.IO) {
        busy("Reading ${model.displayName} Local reasoning file...")
        runCatching {
            client.listEngineFiles(model.id)
        }.onSuccess { files ->
            store.update {
                it.copy(
                    repoInput = model.id,
                    remoteFiles = files,
                    busy = false,
                    statusMessage = "Listed ${model.displayName} It's... ${files.size} A local reasoning file"
                )
            }
        }.onFailure { error ->
            fail("Failed to read model file: ${error.message}")
        }
    }
}

internal fun openModelScopePageFor(
    application: Application,
    fail: (String) -> Unit,
    url: String
) {
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        application.startActivity(intent)
    }.onFailure { error ->
        fail("Could not close temporary folder: %s ${error.message}")
    }
}

package com.muyuchat.mca

import java.io.File
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The image-library mutation owner (P5). deleteImageAssets moved here verbatim in P5 step 4 with
 * the deletion-lease helpers (top-level internals, asset directory explicit). P5 step 5 moved
 * setImageAssetFavorite and clearImageLibrary here as well, so every chatSessionStore image write
 * in this family lives in one file; the port gained imageFavoriteMutationSequence. Lease staging /
 * rollback / commit ordering, the favourite latest-wins sequence guard and the upscale
 * lifecycle-lock protocol are unchanged.
 */
internal interface ImageAssetDeletionPort {
    // R3/S25: 契约收敛——端口只暴露只读 StateFlow 与具名写入方法。
    val uiState: StateFlow<MainUiState>
    fun updateUiState(transform: (ImageAssetDeletionFields) -> ImageAssetDeletionFields)
    val scope: CoroutineScope
    val imageLibraryMutationMutex: Mutex
    val imageUpscaleOwner: ImageUpscaleOwner
    val chatSessionStore: ChatSessionStore
    val latestImageFavoriteMutations: MutableMap<String, Pair<Long, Boolean>>
    val imageFavoriteMutationSequence: AtomicLong
    val imageAssetDirectory: File

    suspend fun awaitImageLibraryStartupReconciliation()

    fun showStatus(message: String?)
}

internal data class ImageAssetDeletionStaging(
    val leases: List<ImageAssetDeletionLease>?,
    val rollbackFailures: Int = 0
)

internal fun stageImageAssetDeletionLeases(
images: List<ImageAssetRecord>,
retainedImages: List<ImageAssetRecord>,
imageAssetDirectory: File
): ImageAssetDeletionStaging {
    val retainedPaths = retainedImages.mapNotNullTo(mutableSetOf()) { image ->
        image.ownedLocalImageFileOrNull(imageAssetDirectory)?.path
    }
    val leases = ArrayList<ImageAssetDeletionLease>(images.size)
    for (image in images) {
        val ownedPath = image.ownedLocalImageFileOrNull(imageAssetDirectory)?.path
        val lease = if (ownedPath != null && ownedPath in retainedPaths) {
            ImageAssetDeletionLease(original = null, staged = null)
        } else {
            image.stageLocalCopyDeletion(imageAssetDirectory)
        }
        if (lease == null) {
            val rollbackFailures = leases.asReversed().count { staged -> !staged.rollback() }
            return ImageAssetDeletionStaging(leases = null, rollbackFailures = rollbackFailures)
        }
        leases += lease
    }
    return ImageAssetDeletionStaging(leases = leases)
}

internal fun rollbackImageAssetDeletionLeases(
    leases: List<ImageAssetDeletionLease>
): Int = leases.asReversed().count { lease -> !lease.rollback() }

internal fun commitImageAssetDeletionLeases(
    leases: List<ImageAssetDeletionLease>
): Int = leases.count { lease -> !lease.commit() }

internal fun deleteImageAssetsOperation(
    port: ImageAssetDeletionPort,
    imageIds: List<String>
) {
    val uiState = port.uiState
    val imageLibraryMutationMutex = port.imageLibraryMutationMutex
    val imageUpscaleOwner = port.imageUpscaleOwner
    val chatSessionStore = port.chatSessionStore
    val latestImageFavoriteMutations = port.latestImageFavoriteMutations
    val imageAssetDirectory = port.imageAssetDirectory
    val requestedIds = imageIds.asSequence()
        .map { it.trim() }
        .filter(String::isNotEmpty)
        .distinct()
        .toSet()
    if (requestedIds.isEmpty()) return
    port.scope.launch(Dispatchers.IO) {
        port.awaitImageLibraryStartupReconciliation()
        val (removed, cleanupFailures) = imageLibraryMutationMutex.withLock {
            imageUpscaleOwner.withUpscaleLifecycleLock { _ ->
                val activeSourceId = imageUpscaleOwner.activeSourceImageId()
                if (activeSourceId != null && activeSourceId in requestedIds) {
                    port.updateUiState {
                        it.copy(statusMessage = "The source picture is being expanded to be used until the task has ended.")
                    }
                    return@withUpscaleLifecycleLock emptyList<ImageAssetRecord>() to 0
                }
                val candidates = uiState.value.images.filter { it.id in requestedIds }
                if (candidates.isEmpty()) {
                    port.showStatus("No pictures found to delete")
                    return@withUpscaleLifecycleLock emptyList<ImageAssetRecord>() to 0
                }
                val staging = stageImageAssetDeletionLeases(
                    images = candidates,
                    retainedImages = uiState.value.images.filterNot { image ->
                        image.id in requestedIds
                    },
                    imageAssetDirectory = imageAssetDirectory
                )
                val leases = staging.leases
                if (leases == null) {
                    port.updateUiState {
                        it.copy(
                            statusMessage = buildString {
                                append("Can not get message: %s %s")
                                if (staging.rollbackFailures > 0) {
                                    append("；")
                                    append(staging.rollbackFailures)
                                    append(" One file awaiting recovery from startup")
                                }
                            }
                        )
                    }
                    return@withUpscaleLifecycleLock emptyList<ImageAssetRecord>() to 0
                }
                val removedIds = candidates.map(ImageAssetRecord::id)
                val error = runCatching { chatSessionStore.deleteImages(removedIds) }.exceptionOrNull()
                if (error != null) {
                    val rollbackFailures = rollbackImageAssetDeletionLeases(leases)
                    port.updateUiState {
                        it.copy(
                            statusMessage = buildString {
                                append("Can not get message: %s %s")
                                append(error.message ?: "Database submission failed")
                                if (rollbackFailures > 0) {
                                    append("；")
                                    append(rollbackFailures)
                                    append(" One file awaiting recovery from startup")
                                }
                            }
                        )
                    }
                    return@withUpscaleLifecycleLock emptyList<ImageAssetRecord>() to 0
                }
                removedIds.forEach(latestImageFavoriteMutations::remove)
                port.updateUiState { state ->
                    state.copy(images = state.images.filterNot { it.id in removedIds })
                }
                candidates to commitImageAssetDeletionLeases(leases)
            }
        }
        if (removed.isEmpty()) return@launch
        port.updateUiState { state ->
            val successMessage = if (removed.size == 1) {
                "Removed from Gallery: ${removed.single().name}"
            } else {
                "Removed from Gallery ${removed.size} Picture"
            }
            state.copy(
                statusMessage = if (cleanupFailures == 0) {
                    successMessage
                } else {
                    "${successMessage} ； ${cleanupFailures} Local file could not be cleaned"
                }
            )
        }
    }
}

internal fun setImageAssetFavoriteOperation(
    port: ImageAssetDeletionPort,
    imageId: String,
    favorite: Boolean
) {
    val uiState = port.uiState
    val imageLibraryMutationMutex = port.imageLibraryMutationMutex
    val latestImageFavoriteMutations = port.latestImageFavoriteMutations
    val imageFavoriteMutationSequence = port.imageFavoriteMutationSequence
    val chatSessionStore = port.chatSessionStore
    val image = uiState.value.images.firstOrNull { it.id == imageId }
    if (image == null) {
        port.showStatus("No pictures found for collection")
        return
    }
    val mutation = imageFavoriteMutationSequence.incrementAndGet() to favorite
    latestImageFavoriteMutations[imageId] = mutation
    port.scope.launch(Dispatchers.IO) {
        imageLibraryMutationMutex.withLock {
            if (latestImageFavoriteMutations[imageId] != mutation) return@withLock
            val updateResult = runCatching {
                chatSessionStore.setImageFavorite(imageId, favorite)
            }
            if (latestImageFavoriteMutations[imageId] != mutation) return@withLock
            updateResult
                .onSuccess { updateCount ->
                    if (updateCount == 1) {
                        port.updateUiState { state ->
                            state.copy(
                                images = state.images.map { current ->
                                    if (current.id == imageId) current.copy(favorite = favorite) else current
                                },
                                statusMessage = if (favorite) {
                                    "Collection: ${image.name}"
                                } else {
                                    "_Other Organiser ${image.name}"
                                }
                            )
                        }
                    } else {
                        port.updateUiState {
                            it.copy(statusMessage = "Collection status update failed: photo records no longer exist")
                        }
                    }
                }
                .onFailure { error ->
                    port.updateUiState {
                        it.copy(statusMessage = "Collection status update failed: ${error.message?: "Database submission failed"}")
                    }
                }
            latestImageFavoriteMutations.remove(imageId, mutation)
        }
    }
}

internal fun clearImageLibraryOperation(
    port: ImageAssetDeletionPort
): Job? {
    val uiState = port.uiState
    val imageLibraryMutationMutex = port.imageLibraryMutationMutex
    val imageUpscaleOwner = port.imageUpscaleOwner
    val chatSessionStore = port.chatSessionStore
    val latestImageFavoriteMutations = port.latestImageFavoriteMutations
    val imageAssetDirectory = port.imageAssetDirectory
    if (uiState.value.images.isEmpty()) {
        port.showStatus("Gallery is empty")
        return null
    }
    return port.scope.launch(Dispatchers.IO) {
        port.awaitImageLibraryStartupReconciliation()
        val (removed, cleanupFailures) = imageLibraryMutationMutex.withLock {
            imageUpscaleOwner.withUpscaleLifecycleLock { _ ->
                if (imageUpscaleOwner.activeSourceImageId() != null) {
                    port.updateUiState {
                        it.copy(statusMessage = "The source picture is being used for the zooming up of the mission to empty the gallery after the mission has ended.")
                    }
                    return@withUpscaleLifecycleLock emptyList<ImageAssetRecord>() to 0
                }
                val currentImages = uiState.value.images
                if (currentImages.isEmpty()) {
                    port.showStatus("Gallery is empty")
                    return@withUpscaleLifecycleLock emptyList<ImageAssetRecord>() to 0
                }
                val staging = stageImageAssetDeletionLeases(
                    images = currentImages,
                    retainedImages = emptyList(),
                    imageAssetDirectory = imageAssetDirectory
                )
                val leases = staging.leases
                if (leases == null) {
                    port.updateUiState {
                        it.copy(
                            statusMessage = buildString {
                                append("Image library emptied failed: Local files could not be saved safely")
                                if (staging.rollbackFailures > 0) {
                                    append("；")
                                    append(staging.rollbackFailures)
                                    append(" One file awaiting recovery from startup")
                                }
                            }
                        )
                    }
                    return@withUpscaleLifecycleLock emptyList<ImageAssetRecord>() to 0
                }
                val error = runCatching { chatSessionStore.clearImages() }.exceptionOrNull()
                if (error != null) {
                    val rollbackFailures = rollbackImageAssetDeletionLeases(leases)
                    port.updateUiState {
                        it.copy(
                            statusMessage = buildString {
                                append("Can not get folder: %s: %s")
                                append(error.message ?: "Database submission failed")
                                if (rollbackFailures > 0) {
                                    append("；")
                                    append(rollbackFailures)
                                    append(" One file awaiting recovery from startup")
                                }
                            }
                        )
                    }
                    return@withUpscaleLifecycleLock emptyList<ImageAssetRecord>() to 0
                }
                latestImageFavoriteMutations.clear()
                port.updateUiState {
                    it.copy(
                        images = emptyList(),
                        imageJobs = it.imageJobs.filter { job -> !job.status.terminal }
                    )
                }
                currentImages to commitImageAssetDeletionLeases(leases)
            }
        }
        if (removed.isEmpty()) return@launch
        port.updateUiState {
            it.copy(
                statusMessage = buildString {
                    append("Cleared Gallery:")
                    append(removed.size)
                    append(" Picture")
                    if (cleanupFailures > 0) {
                        append("；")
                        append(cleanupFailures)
                        append(" Local file could not be cleaned")
                    }
                }
            )
        }
    }
}

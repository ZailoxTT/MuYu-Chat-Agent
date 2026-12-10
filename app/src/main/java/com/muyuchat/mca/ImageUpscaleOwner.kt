package com.muyuchat.mca

import android.app.Application
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive


/**
 * The owner seam for the image-upscale execution.
 *
 * The four pieces of ownership -- the job, the lifecycle lock and the two active-identity fields --
 * live in [ImageUpscaleOwner], **not** here: this interface is what the owner needs from the app, and
 * it deliberately contains no lock, no job and no scope. The coroutine scope is a parameter on the
 * owner's entry points because a scope belongs to the caller.
 */
internal interface ImageUpscalePort {

    val context: Application

    fun uiState(): MainUiState

    fun updateUiState(transform: (ImageUpscaleFields) -> ImageUpscaleFields)

    val imageAssetDirectory: File

    val localImageWorkerClient: LocalImageWorkerClient

    val chatSessionStore: ChatSessionStore

    val localImageUpscalerStore: LocalImageUpscalerStore

    suspend fun <T> withImageLibraryMutationLock(block: suspend () -> T): T

    fun showStatus(message: String?)

    suspend fun awaitImageLibraryStartupReconciliation()

    suspend fun createUpscaledImageAsset(
        spec: ImageUpscaleJobSpec,
        result: LocalImageResult,
        requestId: String
    ): ImageAssetRecord

    fun tryAcquireObservedImageGenerationLease(
        requestId: String
    ): LocalImageGenerationCoordinator.Lease?

    fun releaseObservedImageGenerationLease(
        lease: LocalImageGenerationCoordinator.Lease
    ): Boolean
}

/**
 * Owns the single image-upscale execution: its job, its lifecycle lock and the identity of the
 * upscale that is currently running.
 *
 * **This is the point of the class.** The ViewModel used to hold the lock and the job directly, so any
 * code with a `MainViewModel` reference could read or nest them. Here they are private, and the only
 * ways in are:
 *
 *  * [upscaleImageAsset] / [cancelImageUpscale] -- the two user-visible actions;
 *  * [withUpscaleLifecycleLock] -- runs a block while holding the lock and reports whether a job is
 *    running, which is what the "is this upscaler in use?" check needs;
 *  * [activeSourceImageId] / [hasActiveUpscale] -- plain reads of the `@Volatile` fields, matching
 *    exactly what the previous code did (the readiness refresh never took the lock to ask whether an
 *    upscale was active, and it still does not).
 */
/** Tile edge for the ESRGAN worker; moved here with its only consumer. */
internal const val IMAGE_UPSCALE_TILE_SIZE = 128

internal class ImageUpscaleOwner(private val port: ImageUpscalePort) {

    private val localImageUpscaleLifecycleLock = Any()

    private var imageUpscaleJob: Job? = null

    @Volatile
    private var activeImageUpscaleJobId: String? = null

    @Volatile
    private var activeImageUpscaleSourceImageId: String? = null

    /** Runs [block] under the lifecycle lock, reporting whether an upscale job is running. */
    fun <T> withUpscaleLifecycleLock(block: (upscaleRunning: Boolean) -> T): T =
        synchronized(localImageUpscaleLifecycleLock) { block(activeImageUpscaleJobId != null) }

    /** The source image of the running upscale. Read this while holding [withUpscaleLifecycleLock]. */
    fun activeSourceImageId(): String? = activeImageUpscaleSourceImageId

    /** Whether an upscale is running. A plain volatile read, exactly as before. */
    fun hasActiveUpscale(): Boolean = activeImageUpscaleJobId != null


private fun LocalImageProgress.toImageUpscaleMessage(): String {
        val elapsedSeconds = (elapsedMs / 1_000L).coerceAtLeast(0L)
        val size = if (width > 0 && height > 0) " · ${width}x$height" else ""
        return when {
            cancelRequested || phase == "cancelling" -> "Stopping image zooming. ${elapsedSeconds} s"
            phase == "loading" || phase == "loading_upscaler" ->
                "Loading ESRgan magnification model ${elapsedSeconds} s"
            phase == "upscaling" || phase == "sampling" ->
                "I'm trying to zoom in on the picture. ${elapsedSeconds} s ${size}"
            phase == "writing" -> "Writing magnification. ${elapsedSeconds} s ${size}"
            phase == "completed" -> "Image zoomed out. ${elapsedSeconds} s ${size}"
            phase == "failed" -> message.ifBlank { "Image Zooming Failed" }
            else -> "We're preparing a zooming up of the picture. ${elapsedSeconds} s ${size}"
        }
    }

    fun upscaleImageAsset(imageId: String, targetScale: Int, scope: CoroutineScope) {        if (targetScale !in setOf(2, 3, 4)) {
            port.showStatus("Picture magnification only supports 2x, 3x or 4x.")
            return
        }
        val requestId = "ui-upscale-${UUID.randomUUID()}"
        val lease = port.tryAcquireObservedImageGenerationLease(requestId)
        if (lease == null) {
            port.updateUiState {
                it.copy(statusMessage = "A UI or Local API picture job is running, please wait or stop the current job")
            }
            return
        }
        val spec = synchronized(localImageUpscaleLifecycleLock) {
            val state = port.uiState()
            val source = state.images.firstOrNull { it.id == imageId }
            val selectedUpscalerId = state.selectedLocalImageUpscalerId
            val upscaler = port.localImageUpscalerStore.load()
                .firstOrNull { it.id == selectedUpscalerId }
            if (source == null || upscaler == null) {
                check(port.releaseObservedImageGenerationLease(lease)) {
                    "Upscale lease was replaced during request admission."
                }
                port.updateUiState {
                    it.copy(
                        localImageUpscalers = port.localImageUpscalerStore.load(),
                        selectedLocalImageUpscalerId = upscaler?.id,
                        localImageUpscalerMessage = if (source == null) {
                            "Can not get message: %s %s"
                        } else {
                            "Please import and select an ESRGAN magnification model first."
                        }
                    )
                }
                return
            }
            ImageUpscaleJobSpec(
                sourceImageSnapshot = source,
                upscalerSnapshot = upscaler.toPrepared(),
                targetScale = targetScale,
                tileSize = IMAGE_UPSCALE_TILE_SIZE,
                threads = Runtime.getRuntime().availableProcessors().coerceIn(1, 5)
            ).also { snapshot ->
                activeImageUpscaleJobId = requestId
                activeImageUpscaleSourceImageId = source.id
                port.updateUiState {
                    it.copy(
                        localImageUpscalers = port.localImageUpscalerStore.load(),
                        activeLocalImageUpscalerId = upscaler.id,
                        imageUpscaleJob = ImageUpscaleJobRecord(
                            id = requestId,
                            spec = snapshot,
                            status = ImageUpscaleStatusRecord.QUEUED,
                            message = "Picture Zooming Queue"
                        ),
                        localImageUpscalerMessage = "Picture Zooming Queue"
                    )
                }
            }
        }
        val foregroundLease = McaGenerationForegroundService.acquire(
            port.context,
            McaGenerationForegroundService.KIND_IMAGE
        )
        // The lease is acquired outside the coroutine, so the body's finally block is not
        // sufficient: `launch` never runs the body of a job that is already cancelled (scope
        // cancelled, or cancelled between launch and dispatch). Without this handler the lease
        // stays in the registry, the last-owner stopService is never dispatched and the ongoing
        // generation notification is pinned forever. `release` is idempotent and identity-checked,
        // so the normal path releasing here as well cannot double-stop or stop another owner.
        val releaseForegroundLease = { McaGenerationForegroundService.release(port.context, foregroundLease) }
        val executionJob = scope.launch(Dispatchers.IO) {
            var unpublishedImage: ImageAssetRecord? = null
            try {
                port.awaitImageLibraryStartupReconciliation()
                port.updateUiState { state ->
                    val job = state.imageUpscaleJob
                    if (job?.id == requestId) {
                        state.copy(
                            imageUpscaleJob = job.copy(
                                status = ImageUpscaleStatusRecord.RUNNING,
                                message = "Running local ESRgan Zooming"
                            )
                        )
                    } else {
                        state
                    }
                }
                val result = port.localImageWorkerClient.upscale(
                    inputImageReference = spec.sourceImageSnapshot.uriString,
                    upscaler = spec.upscalerSnapshot,
                    targetScale = spec.targetScale,
                    tileSize = spec.tileSize,
                    threads = spec.threads,
                    requestId = requestId,
                    onProgress = { progress ->
                        port.updateUiState { state ->
                            val job = state.imageUpscaleJob
                            if (job?.id == requestId && !job.status.terminal) {
                                state.copy(
                                    imageUpscaleJob = job.copy(
                                        message = progress.toImageUpscaleMessage()
                                    )
                                )
                            } else {
                                state
                            }
                        }
                    }
                )
                currentCoroutineContext().ensureActive()
                if (port.uiState().imageUpscaleJob?.status == ImageUpscaleStatusRecord.CANCEL_REQUESTED) {
                    throw CancellationException("Image upscale was cancelled before publication.")
                }
                val generated = port.createUpscaledImageAsset(spec, result, requestId)
                unpublishedImage = generated
                val commitError = runCatching {
                    port.withImageLibraryMutationLock {
                        currentCoroutineContext().ensureActive()
                        val admittedJob = port.uiState().imageUpscaleJob
                        if (activeImageUpscaleJobId != requestId ||
                            admittedJob == null ||
                            admittedJob.id != requestId ||
                            admittedJob.status == ImageUpscaleStatusRecord.CANCEL_REQUESTED ||
                            admittedJob.status.terminal
                        ) {
                            throw CancellationException(
                                "Image upscale lost ownership before library commit."
                            )
                        }
                        port.chatSessionStore.upsertImages(listOf(generated))
                        port.updateUiState { state ->
                            val job = state.imageUpscaleJob
                            if (activeImageUpscaleJobId != requestId ||
                                job == null ||
                                job.id != requestId ||
                                job.status == ImageUpscaleStatusRecord.CANCEL_REQUESTED ||
                                job.status.terminal
                            ) {
                                state
                            } else {
                                state.copy(
                                    images = (
                                        listOf(generated) + state.images.filterNot {
                                            it.id == generated.id
                                        }
                                    ).sortedImagesForLibrary(),
                                    imageUpscaleJob = job.copy(
                                        status = ImageUpscaleStatusRecord.DONE,
                                        resultImageAssetId = generated.id,
                                        message = "The magnification results were saved in the Gallery"
                                    ),
                                    localImageUpscalerMessage = "The magnification result was saved: ${generated.name}",
                                    statusMessage = "Picture zoomed and saved to Gallery"
                                )
                            }
                        }
                        val published = port.uiState().imageUpscaleJob?.let { job ->
                            job.id == requestId &&
                                job.status == ImageUpscaleStatusRecord.DONE &&
                                job.resultImageAssetId == generated.id
                        } == true
                        if (!published) {
                            val rolledBack = runCatching {
                                port.chatSessionStore.deleteImages(listOf(generated.id))
                            }.isSuccess
                            if (rolledBack) {
                                throw CancellationException(
                                    "Image upscale was cancelled during library commit."
                                )
                            }
                            // The database owns the file now. Reflect that durable state instead of
                            // deleting the bytes and leaving a hidden row with a broken URI.
                            port.updateUiState { state ->
                                val job = state.imageUpscaleJob
                                if (job?.id != requestId) {
                                    state
                                } else {
                                    state.copy(
                                        images = (
                                            listOf(generated) + state.images.filterNot {
                                                it.id == generated.id
                                            }
                                        ).sortedImagesForLibrary(),
                                        imageUpscaleJob = job.copy(
                                            status = ImageUpscaleStatusRecord.DONE,
                                            resultImageAssetId = generated.id,
                                            message = "The magnification results were saved in the Gallery"
                                        ),
                                        localImageUpscalerMessage =
                                            "The magnification result was saved: ${generated.name}",
                                        statusMessage = "Picture zoomed and saved to Gallery"
                                    )
                                }
                            }
                        }
                    }
                }.exceptionOrNull()
                if (commitError != null) {
                    generated.deleteLocalCopy(port.imageAssetDirectory)
                    unpublishedImage = null
                    throw commitError
                }
                unpublishedImage = null
            } catch (error: Throwable) {
                unpublishedImage?.deleteLocalCopy(port.imageAssetDirectory)
                unpublishedImage = null
                val cancelled = error is CancellationException ||
                    error is LocalImageWorkerCancelledException
                val message = if (cancelled) {
                    "Canceled Image Zooming"
                } else {
                    error.message ?: "Image Zooming Failed"
                }
                port.updateUiState { state ->
                    val job = state.imageUpscaleJob
                    if (job?.id != requestId) return@updateUiState state
                    state.copy(
                        imageUpscaleJob = job.copy(
                            status = if (cancelled) {
                                ImageUpscaleStatusRecord.CANCELLED
                            } else {
                                ImageUpscaleStatusRecord.FAILED
                            },
                            message = message
                        ),
                        localImageUpscalerMessage = message,
                        statusMessage = if (cancelled) message else "Image zooming failed: ${message}"
                    )
                }
            }
        }
        imageUpscaleJob = executionJob
        executionJob.invokeOnCompletion { completion ->
            try {
                synchronized(localImageUpscaleLifecycleLock) {
                    val ownsActiveUpscale = activeImageUpscaleJobId == requestId
                    if (ownsActiveUpscale) {
                        activeImageUpscaleJobId = null
                        activeImageUpscaleSourceImageId = null
                    }
                    val released = port.releaseObservedImageGenerationLease(lease)
                    port.updateUiState { state ->
                        val job = state.imageUpscaleJob
                        val terminalJob = if (completion is CancellationException &&
                            job?.id == requestId && !job.status.terminal
                        ) {
                            job.copy(
                                status = ImageUpscaleStatusRecord.CANCELLED,
                                message = "Canceled Image Zooming"
                            )
                        } else {
                            job
                        }
                        state.copy(
                            activeLocalImageUpscalerId = if (ownsActiveUpscale) {
                                null
                            } else {
                                state.activeLocalImageUpscalerId
                            },
                            imageUpscaleJob = terminalJob,
                            localImageUpscalerMessage = if (terminalJob?.status ==
                                ImageUpscaleStatusRecord.CANCELLED
                            ) {
                                "Canceled Image Zooming"
                            } else {
                                state.localImageUpscalerMessage
                            },
                            statusMessage = if (!released) {
                                "The zooming up of the picture is over, but the coordonator case is not in a consistent state."
                            } else {
                                state.statusMessage
                            }
                        )
                    }
                }
                if (imageUpscaleJob === executionJob) imageUpscaleJob = null
            } finally {
                releaseForegroundLease()
            }
        }
        // Compensating release for the case where the coroutine body never started. Idempotent:
        // a normal run already released above, so this only fires when the body was skipped.
        executionJob.invokeOnCompletion { releaseForegroundLease() }
    }

    fun cancelImageUpscale(scope: CoroutineScope) {
        scope.launch(Dispatchers.IO) {
            val requestId = activeImageUpscaleJobId
            if (requestId == null) {
                port.updateUiState { it.copy(localImageUpscalerMessage = "There are currently no active photo zooming tasks.") }
                return@launch
            }
            port.updateUiState { state ->
                val job = state.imageUpscaleJob
                if (job?.id == requestId && !job.status.terminal) {
                    state.copy(
                        imageUpscaleJob = job.copy(
                            status = ImageUpscaleStatusRecord.CANCEL_REQUESTED,
                            message = "Stopping image zooming, waiting for workr to release this execution"
                        ),
                        localImageUpscalerMessage = "Stopping image zooming..."
                    )
                } else {
                    state
                }
            }
            val nativeCancelRequested = port.localImageWorkerClient.cancel(requestId)
            if (!nativeCancelRequested) {
                imageUpscaleJob
                    ?.takeIf { activeImageUpscaleJobId == requestId }
                    ?.cancel(CancellationException("Image upscale cancelled by user."))
            }
        }
    }
}

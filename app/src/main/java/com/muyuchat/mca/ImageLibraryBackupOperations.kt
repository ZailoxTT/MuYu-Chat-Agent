package com.muyuchat.mca

import android.app.Application
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

data class ImageLibraryBackupState(
    val running: Boolean = false,
    val importing: Boolean = false,
    val done: Int = 0,
    val total: Int = 0,
    val message: String = "",
    val failed: Boolean = false
)

internal fun Throwable.imageLibraryBackupFailureMessage(): String = when (this) {
    is ImageLibraryBackupFormatException ->
        "Backup file format invalid: ${message?: "Failed to verify list or file"}"
    else -> "Synchronising \"%s\" ${message?: "Unknown error"}"
}

internal fun deleteIncompleteImageLibraryBackup(
    application: Application,
    destination: Uri
): Boolean =
    runCatching {
        DocumentsContract.deleteDocument(
            application.contentResolver,
            destination
        )
    }.getOrDefault(false)

internal fun startImageLibraryBackupJobFor(
    store: UiStateWriter<ImageLibraryBackupFields>,
    scope: CoroutineScope,
    lifecycleLock: Any,
    sequence: AtomicLong,
    getActiveJob: () -> Job?,
    setActiveJob: (Job?) -> Unit,
    reservation: ImageLibraryBackupState,
    operation: suspend () -> Unit
): Boolean =
    synchronized(lifecycleLock) {
        val imageLibraryBackupJob = getActiveJob()
        if (imageLibraryBackupJob?.isCompleted == false) return@synchronized false
        val epoch = sequence.incrementAndGet()
        lateinit var launchedJob: Job
        launchedJob = scope.launch(
            context = Dispatchers.IO,
            start = CoroutineStart.LAZY
        ) {
            try {
                operation()
            } finally {
                synchronized(lifecycleLock) {
                    if (sequence.get() == epoch &&
                        getActiveJob() === launchedJob
                    ) {
                        setActiveJob(null)
                    }
                }
            }
        }
        setActiveJob(launchedJob)
        store.update { state -> state.copy(imageLibraryBackup = reservation) }
        launchedJob.start()
        true
    }

internal fun exportImageLibraryBackupFor(
    store: UiStateWriter<ImageLibraryBackupFields>,
    scope: CoroutineScope,
    application: Application,
    imageLibraryBackup: ImageLibraryBackup,
    imageLibraryMutationMutex: Mutex,
    awaitStartupReconciliation: suspend () -> Unit,
    lifecycleLock: Any,
    sequence: AtomicLong,
    getActiveJob: () -> Job?,
    setActiveJob: (Job?) -> Unit,
    showStatus: (String) -> Unit,
    uriString: String,
    favoritesOnly: Boolean
) {
    val destination = runCatching { Uri.parse(uriString) }
        .getOrNull()
        ?.takeIf { !it.scheme.isNullOrBlank() }
    if (destination == null) {
        store.update {
            it.copy(
                imageLibraryBackup = ImageLibraryBackupState(
                    message = "Backup Target Invalid",
                    failed = true
                )
            )
        }
        return
    }
    fun deleteIncompleteImageLibraryBackup(destination: Uri): Boolean =
        deleteIncompleteImageLibraryBackup(application, destination)

    val started = startImageLibraryBackupJobFor(
        store = store,
        scope = scope,
        lifecycleLock = lifecycleLock,
        sequence = sequence,
        getActiveJob = getActiveJob,
        setActiveJob = setActiveJob,
        reservation = ImageLibraryBackupState(
            running = true,
            importing = false,
            total = 0
        )
    ) {
        try {
            awaitStartupReconciliation()
            val result = imageLibraryMutationMutex.withLock {
                val snapshot = store.state.value.images
                val total = snapshot.count { !favoritesOnly || it.favorite }
                store.update { state ->
                    state.copy(
                        imageLibraryBackup = state.imageLibraryBackup.copy(total = total)
                    )
                }
                imageLibraryBackup.export(
                    destination = destination,
                    images = snapshot,
                    favoritesOnly = favoritesOnly
                ) { done, progressTotal ->
                    store.update { state ->
                        state.copy(
                            imageLibraryBackup = state.imageLibraryBackup.copy(
                                done = done,
                                total = progressTotal
                            )
                        )
                    }
                }
            }
            val message = buildString {
                append("Exported ")
                append(result.exported)
                append(" Picture")
                if (result.skipped > 0) {
                    append("; Skipping ")
                    append(result.skipped)
                    append(" Missing or invalid file")
                }
            }
            store.update {
                it.copy(
                    imageLibraryBackup = ImageLibraryBackupState(message = message),
                    statusMessage = message
                )
            }
        } catch (error: CancellationException) {
            val deleted = withContext(NonCancellable + Dispatchers.IO) {
                deleteIncompleteImageLibraryBackup(destination)
            }
            store.update {
                it.copy(
                    imageLibraryBackup = ImageLibraryBackupState(
                        message = if (deleted) {
                            "Cancelled Export"
                        } else {
                            "canceled export; incomplete backup file could not be deleted"
                        },
                        failed = !deleted
                    )
                )
            }
            throw error
        } catch (error: Throwable) {
            val deleted = withContext(Dispatchers.IO) {
                deleteIncompleteImageLibraryBackup(destination)
            }
            val message = buildString {
                append(error.imageLibraryBackupFailureMessage())
                if (!deleted) append(";failed to remove incomplete backup files")
            }
            store.update {
                it.copy(
                    imageLibraryBackup = ImageLibraryBackupState(message = message, failed = true),
                    statusMessage = message
                )
            }
        }
    }
    if (!started) {
        showStatus("Backup to Gallery is in progress")
    }
}

internal fun importImageLibraryBackupFor(
    store: UiStateWriter<ImageLibraryBackupFields>,
    scope: CoroutineScope,
    application: Application,
    imageLibraryBackup: ImageLibraryBackup,
    chatSessionStore: ChatSessionStore,
    imageAssetWriteMutex: Mutex,
    imageLibraryMutationMutex: Mutex,
    awaitStartupReconciliation: suspend () -> Unit,
    lifecycleLock: Any,
    sequence: AtomicLong,
    getActiveJob: () -> Job?,
    setActiveJob: (Job?) -> Unit,
    showStatus: (String) -> Unit,
    uriString: String
) {
    val source = runCatching { Uri.parse(uriString) }
        .getOrNull()
        ?.takeIf { !it.scheme.isNullOrBlank() }
    if (source == null) {
        store.update {
            it.copy(
                imageLibraryBackup = ImageLibraryBackupState(
                    message = "Backup file invalid",
                    failed = true
                )
            )
        }
        return
    }
    val started = startImageLibraryBackupJobFor(
        store = store,
        scope = scope,
        lifecycleLock = lifecycleLock,
        sequence = sequence,
        getActiveJob = getActiveJob,
        setActiveJob = setActiveJob,
        reservation = ImageLibraryBackupState(
            running = true,
            importing = true
        )
    ) {
        try {
            awaitStartupReconciliation()
            val installedModelIds = store.state.value.localImageModels.mapTo(mutableSetOf()) { it.id }
                .apply {
                    addAll(
                        store.state.value.cloudModels
                            .filter { it.kind == CloudModelKind.IMAGE }
                            .map { it.id }
                    )
                }
            val result = imageAssetWriteMutex.withLock {
                imageLibraryMutationMutex.withLock {
                    val imported = imageLibraryBackup.import(
                        source = source,
                        existingImages = store.state.value.images,
                        installedModelIds = installedModelIds
                    ) { done, total ->
                        store.update { state ->
                            state.copy(
                                imageLibraryBackup = state.imageLibraryBackup.copy(
                                    done = done,
                                    total = total
                                )
                            )
                        }
                    }
                    val restoredImages = chatSessionStore.loadImages().sortedImagesForLibrary()
                    store.update { it.copy(images = restoredImages) }
                    imported
                }
            }
            val message = buildString {
                append("Restored ")
                append(result.imported)
                append(" Picture")
                if (result.duplicates > 0) {
                    append(";jumping repetitions ")
                    append(result.duplicates)
                    append(" Chang!")
                }
                if (result.failed > 0) {
                    append(";failures ")
                    append(result.failed)
                    append(" Chang!")
                }
                if (result.missingModelIds.isNotEmpty()) {
                    append("；")
                    append(result.missingModelIds.size)
                    append(" The original model is not currently installed and history is still maintained")
                }
            }
            store.update {
                it.copy(
                    imageLibraryBackup = ImageLibraryBackupState(message = message),
                    statusMessage = message
                )
            }
        } catch (error: CancellationException) {
            withContext(NonCancellable + Dispatchers.IO) {
                val restoredImages = chatSessionStore.loadImages().sortedImagesForLibrary()
                store.update {
                    it.copy(
                        images = restoredImages,
                        imageLibraryBackup = ImageLibraryBackupState(
                            message = "Resumed; completed images will remain"
                        )
                    )
                }
            }
            throw error
        } catch (error: Throwable) {
            val message = error.imageLibraryBackupFailureMessage()
            store.update {
                it.copy(
                    imageLibraryBackup = ImageLibraryBackupState(message = message, failed = true),
                    statusMessage = message
                )
            }
        }
    }
    if (!started) {
        showStatus("Backup to Gallery is in progress")
    }
}

internal fun cancelImageLibraryBackupFor(
    lifecycleLock: Any,
    getActiveJob: () -> Job?
) {
    synchronized(lifecycleLock) { getActiveJob() }?.cancel()
}

internal class ImageLibraryBackupCoordinator(
    private val sequence: AtomicLong = AtomicLong(0L),
    private val lifecycleLock: Any = Any()
) {
    fun exportBackup(
        store: UiStateWriter<ImageLibraryBackupFields>,
        scope: CoroutineScope,
        application: Application,
        imageLibraryBackup: ImageLibraryBackup,
        imageLibraryMutationMutex: Mutex,
        awaitStartupReconciliation: suspend () -> Unit,
        getActiveJob: () -> Job?,
        setActiveJob: (Job?) -> Unit,
        showStatus: (String) -> Unit,
        uriString: String,
        favoritesOnly: Boolean
    ) = exportImageLibraryBackupFor(
        store = store,
        scope = scope,
        application = application,
        imageLibraryBackup = imageLibraryBackup,
        imageLibraryMutationMutex = imageLibraryMutationMutex,
        awaitStartupReconciliation = awaitStartupReconciliation,
        lifecycleLock = lifecycleLock,
        sequence = sequence,
        getActiveJob = getActiveJob,
        setActiveJob = setActiveJob,
        showStatus = showStatus,
        uriString = uriString,
        favoritesOnly = favoritesOnly
    )

    fun importBackup(
        store: UiStateWriter<ImageLibraryBackupFields>,
        scope: CoroutineScope,
        application: Application,
        imageLibraryBackup: ImageLibraryBackup,
        chatSessionStore: ChatSessionStore,
        imageAssetWriteMutex: Mutex,
        imageLibraryMutationMutex: Mutex,
        awaitStartupReconciliation: suspend () -> Unit,
        getActiveJob: () -> Job?,
        setActiveJob: (Job?) -> Unit,
        showStatus: (String) -> Unit,
        uriString: String
    ) = importImageLibraryBackupFor(
        store = store,
        scope = scope,
        application = application,
        imageLibraryBackup = imageLibraryBackup,
        chatSessionStore = chatSessionStore,
        imageAssetWriteMutex = imageAssetWriteMutex,
        imageLibraryMutationMutex = imageLibraryMutationMutex,
        awaitStartupReconciliation = awaitStartupReconciliation,
        lifecycleLock = lifecycleLock,
        sequence = sequence,
        getActiveJob = getActiveJob,
        setActiveJob = setActiveJob,
        showStatus = showStatus,
        uriString = uriString
    )

    fun cancelBackup(getActiveJob: () -> Job?) =
        cancelImageLibraryBackupFor(lifecycleLock, getActiveJob)
}


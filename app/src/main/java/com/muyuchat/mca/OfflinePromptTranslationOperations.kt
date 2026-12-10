package com.muyuchat.mca

import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * R3-S31：离线提示词翻译族体自 MainViewModel 迁出（体逐字；状态/下载器/安装器参数化）。
 */

internal fun offlineTranslationBundleReadyStatus(bundle: VerifiedOfflinePromptTranslationBundle): String =
    if (bundle.identity.translatorFamily == OfflineTranslatorFamily.HY_MT2) {
        "Hy-MT2 installed; preview of English translation, English model automatically translated"
    } else {
        "The translation package is installed, but the current runtime has not yet accessed the model; it can be downloaded from Hy-MT2."
    }

internal suspend fun cacheVerifiedOfflineTranslationBundleFor(
    admission: RuntimeAdmissionState,
    bundle: VerifiedOfflinePromptTranslationBundle
) {
    admission.offlineTranslationBundleMutex.withLock {
        admission.offlinePromptTranslationBundle = bundle
    }
}

internal suspend fun verifiedOfflineTranslationBundleFor(
    store: UiStateWriter<OfflineTranslationFields>,
    admission: RuntimeAdmissionState,
    downloader: OfflinePromptTranslationBundleDownloader
): VerifiedOfflinePromptTranslationBundle? = withContext(Dispatchers.IO) {
    admission.offlineTranslationBundleMutex.withLock {
        val cached = admission.offlinePromptTranslationBundle
        if (cached?.matchesVerifiedFiles() == true) return@withLock cached
        admission.offlinePromptTranslationBundle = null
        val verification = try {
            downloader.verifyInstalledOrRecoverCompleteDownload()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            OfflinePromptTranslationBundleVerification.Rejected(
                OfflinePromptTranslationBundleRejectionCode.ROOT_UNAVAILABLE,
                error.message ?: "Offline translation package cannot be verified or enabled"
            )
        }
        val bundle = (verification as? OfflinePromptTranslationBundleVerification.Verified)?.bundle
        admission.offlinePromptTranslationBundle = bundle
        store.update { state ->
            val wasInstalled = cached != null || state.offlineTranslationInstalled
            state.copy(
                offlineTranslationInstalled = bundle?.identity?.translatorFamily == OfflineTranslatorFamily.HY_MT2,
                offlineTranslationStatus = when {
                    bundle != null -> offlineTranslationBundleReadyStatus(bundle)
                    wasInstalled -> {
                        val reason = (verification as? OfflinePromptTranslationBundleVerification.Rejected)?.message
                            ?: "Model file or list lost"
                        "Hy-MT2 installation is invalid: ${reason}. Please re-import or download."
                    }
                    else -> state.offlineTranslationStatus
                }
            )
        }
        bundle
    }
}

internal fun importOfflinePromptTranslationBundleFor(
    store: UiStateWriter<OfflineTranslationFields>,
    admission: RuntimeAdmissionState,
    scope: CoroutineScope,
    installer: OfflinePromptTranslationBundleInstaller,
    uri: Uri
) {
    if (admission.offlineTranslationInstallJob?.isActive == true ||
        admission.offlineTranslationDownloadJob?.isActive == true
    ) return
    admission.offlineTranslationInstallJob = scope.launch {
        store.update { it.copy(offlineTranslationInstalling = true, offlineTranslationStatus = "Importing and verifying Hy-MT2") }
        try {
            val bundle = installer.install(uri)
            cacheVerifiedOfflineTranslationBundleFor(admission, bundle)
            store.update { it.copy(
                offlineTranslationInstalled = bundle.identity.translatorFamily == OfflineTranslatorFamily.HY_MT2,
                offlineTranslationStatus = offlineTranslationBundleReadyStatus(bundle),
                statusMessage = "Offline translation package imported."
            ) }
        } catch (cancelled: CancellationException) {
            store.update { it.copy(offlineTranslationStatus = "Import canceled") }
            throw cancelled
        } catch (error: Exception) {
            store.update { it.copy(offlineTranslationStatus = error.message ?: "Offline translation package import failed") }
        } finally {
            store.update { it.copy(offlineTranslationInstalling = false) }
        }
    }
}

internal fun cancelOfflinePromptTranslationInstallFor(admission: RuntimeAdmissionState) {
    admission.offlineTranslationInstallJob?.cancel()
}

internal fun downloadOfflinePromptTranslationBundleFor(
    store: UiStateWriter<OfflineTranslationFields>,
    admission: RuntimeAdmissionState,
    scope: CoroutineScope,
    downloader: OfflinePromptTranslationBundleDownloader
) {
    if (admission.offlineTranslationDownloadJob?.isActive == true ||
        admission.offlineTranslationInstallJob?.isActive == true
    ) return
    admission.offlineTranslationDownloadJob = scope.launch {
        store.update { it.copy(
            offlineTranslationDownloading = true,
            offlineTranslationDownloadBytes = 0L,
            offlineTranslationDownloadTotalBytes = 0L,
            offlineTranslationDownloadProgress = null,
            offlineTranslationStatus = "Preparing downloading Hy-MT2"
        ) }
        try {
            val bundle = downloader.download { progress ->
                store.update { state -> state.copy(
                    offlineTranslationDownloadBytes = progress.downloadedBytes,
                    offlineTranslationDownloadTotalBytes = progress.totalBytes,
                    offlineTranslationDownloadProgress =
                        (progress.downloadedBytes.toDouble() / progress.totalBytes.coerceAtLeast(1L)).toFloat().coerceIn(0f, 1f),
                    offlineTranslationStatus = progress.detail?.takeIf { it != "LICENSE" && it != "LICENSE.txt" && it != HyMt2PromptTranslationContract.MODEL_FILE }
                        ?: "Downloading and verifying Hy-MT2: ${progress.downloadedBytes / 1_000_000} / ${progress.totalBytes / 1_000_000} MB"
                ) }
            }
            cacheVerifiedOfflineTranslationBundleFor(admission, bundle)
            store.update { it.copy(
                offlineTranslationInstalled = bundle.identity.translatorFamily == OfflineTranslatorFamily.HY_MT2,
                offlineTranslationStatus = offlineTranslationBundleReadyStatus(bundle),
                statusMessage = "Hy-MT2 is downloaded and installed."
            ) }
        } catch (cancelled: CancellationException) {
            store.update { it.copy(offlineTranslationStatus = "Download has been suspended and can continue downloading") }
            throw cancelled
        } catch (error: Exception) {
            store.update { it.copy(
                offlineTranslationStatus = "Could not close temporary folder: %s ${error.message?: "Please try again."}"
            ) }
        } finally {
            store.update { it.copy(offlineTranslationDownloading = false) }
        }
    }
}

internal fun cancelOfflinePromptTranslationDownloadFor(admission: RuntimeAdmissionState) {
    admission.offlineTranslationDownloadJob?.cancel()
}

package com.muyuchat.mca

import com.muyuchat.core.download.*
import java.io.File
import kotlinx.coroutines.flow.update
import org.json.JSONObject

/**
 * Downloads the pinned v4 bundle from the public MediaTek Anima derivative repo.
 *
 * The small download.json descriptor is verified against the app's embedded
 * SHA-256, every variant is cross-checked against the pinned spec, and only
 * then is the single bundle ZIP downloaded, verified and imported through the
 * existing local image bundle importer.
 */
internal suspend fun ManagedModelDownloadInstaller.downloadRecommendedRemoteImageBundle(
    model: ModelScopeRecommendedModel,
    imageBundleVariantId: String? = null
): LocalImageModelRecord {
    val spec = requireNotNull(model.remoteImageBundle)

    val descriptorRemote = RemoteModelFile(
        repoId = model.repoId,
        revision = model.revision,
        path = "download.json",
        name = "download.json",
        sizeBytes = spec.descriptorBytes,
        sha256 = spec.descriptorSha256,
        license = spec.license,
        downloadUrl = spec.descriptorUrl,
        provider = ModelRepositoryProvider.MODELSCOPE
    )
    val descriptorFinal = File(context.cacheDir, "anima-${managedRemoteIdentity(descriptorRemote)}.download.json")
    val descriptorPart = File(descriptorFinal.parentFile, ".${descriptorFinal.name}.part")
    busy("Reading v4 download list and non-commercial licence statements...")
    downloadVerifiedOrResume(descriptorRemote, descriptorPart, descriptorFinal) { snapshot ->
        _uiState.update {
            it.copy(
                phase = com.muyuchat.feature.modelhub.ModelHubDownloadPhase.DOWNLOADING,
                downloadFileName = "download.json",
                downloadedBytes = snapshot.downloadedBytes,
                downloadTotalBytes = spec.descriptorBytes,
                downloadSpeedBytesPerSecond = 0L,
                downloadRemainingSeconds = null,
                downloadStatus = DownloadStatus.RUNNING,
                statusMessage = "Verifying v4 download list..."
            )
        }
    }

    val descriptor = runCatching { JSONObject(descriptorFinal.readText()) }
        .getOrElse { error ->
            descriptorFinal.delete()
            throw IllegalStateException("V4 download list cannot be parsed: ${error.message}", error)
        }
    require(descriptor.optString("schema") == "mca.anima.npug-dla.download/1") {
        "v4 download list is not supported."
    }
    require(descriptor.optString("repository") == model.repoId) {
        "v4 Download list warehouse does not match the recommended card."
    }
    val descriptorVariants = descriptor.optJSONArray("variants") ?: error("The v4 download list is missing varians.")
    val remoteById = buildMap {
        for (index in 0 until descriptorVariants.length()) {
            val item = descriptorVariants.getJSONObject(index)
            put(item.getString("id"), item)
        }
    }
    spec.variants.forEach { expected ->
        val remote = remoteById[expected.id] ?: error("V4 Download List Missing Variables ${expected.id} 。")
        require(remote.getString("url") == expected.url) { "v4 Download List ${expected.id} URL does not match the application pin." }
        require(remote.getLong("bytes") == expected.sizeBytes) { "v4 Download List ${expected.id} Size does not match the application pin." }
        require(remote.getString("sha256") == expected.sha256) { "v4 Download List ${expected.id} SHA-256 does not match the pin in the application." }
        require(remote.optString("file") == expected.file) { "v4 Download List ${expected.id} The file does not match the application pin." }
    }
    descriptorFinal.delete()

    val selected = spec.variant(imageBundleVariantId ?: spec.defaultVariantId)
    val bundleRemote = RemoteModelFile(
        repoId = model.repoId,
        revision = model.revision,
        path = selected.file,
        name = selected.file.substringAfterLast('/'),
        sizeBytes = selected.sizeBytes,
        sha256 = selected.sha256,
        license = spec.license,
        downloadUrl = selected.url,
        provider = ModelRepositoryProvider.MODELSCOPE
    )
    val bundleDir = localImageModelStore.managedBundleDirFor("remote-${managedRemoteIdentity(bundleRemote)}")
    val finalFile = localImageModelStore.managedBundleFileFor(bundleDir, bundleRemote.name)
    val partFile = File(finalFile.parentFile, ".${managedRemoteIdentity(bundleRemote)}.part")
    val totalBytes = selected.sizeBytes
    busy("Downloading ${model.title} （ ${selected.id} ）…")
    downloadVerifiedOrResume(bundleRemote, partFile, finalFile) { snapshot ->
        _uiState.update {
            it.copy(
                phase = com.muyuchat.feature.modelhub.ModelHubDownloadPhase.DOWNLOADING,
                downloadFileName = snapshot.fileName,
                downloadedBytes = snapshot.downloadedBytes,
                downloadTotalBytes = totalBytes,
                downloadSpeedBytesPerSecond = snapshot.speedBytesPerSecond,
                downloadRemainingSeconds = snapshot.remainingSeconds,
                downloadStatus = if (snapshot.status == DownloadStatus.DONE) DownloadStatus.RUNNING else snapshot.status,
                statusMessage = snapshot.errorMessage ?: "Downloading v4 bookle (%1) ${selected.id} ）"
            )
        }
    }
    busy("Download complete. Validating and importing local drawing models...")
    integrityPassed("v4 bookle ${selected.id} has been verified by size and SHA-256.")
    val installed = localImageModelStore.registerDownloadedModel(finalFile, bundleRemote)
    executionResult("PENDING", "Imported; this is confirmed when first loaded by Neuron running.")
    return installed
}

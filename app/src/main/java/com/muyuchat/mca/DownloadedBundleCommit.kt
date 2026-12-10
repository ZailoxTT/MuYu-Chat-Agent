package com.muyuchat.mca

import java.io.File
import java.io.IOException
import java.util.UUID

internal fun imageBundleCandidateDirectory(bundleDir: File): File {
    val destination = bundleDir.canonicalFile
    val parent = requireNotNull(destination.parentFile) { "Model directory must have a parent directory." }
    return File(parent, ".${destination.name}.candidate")
}

internal fun promoteImageBundleCandidate(candidateDir: File, bundleDir: File): File? {
    val candidate = candidateDir.canonicalFile
    val destination = bundleDir.canonicalFile
    val parent = requireNotNull(destination.parentFile)
    require(candidate.isDirectory && candidate == imageBundleCandidateDirectory(destination).canonicalFile) {
        "The model candidate directory does not exist or is not next to the target directory."
    }
    val backup = File(parent, ".${destination.name}.backup")
    if (backup.exists()) {
        if (!destination.exists()) {
            check(backup.renameTo(destination)) { "Could not restore the model from the interrupted update: ${backup}" }
        } else {
            // An interrupted older transaction may own this backup. Keep it until
            // the user can inspect it; never destroy the only known previous copy.
            val retained = File(parent, ".${destination.name}.recovery-${UUID.randomUUID()}")
            check(backup.renameTo(retained)) { "Could not retain the previous model backup: ${backup}" }
        }
    }
    val hadDestination = destination.exists()
    if (hadDestination && !destination.renameTo(backup)) throw IOException("Could not back up the existing model: ${destination}")
    if (!candidate.renameTo(destination)) {
        if (hadDestination && !backup.renameTo(destination)) throw IOException("None of the submissions and reinstatements were completed, and the original model was retained at: ${backup}")
        throw IOException("Could not commit the staged model folder: ${candidate}")
    }
    return backup.takeIf { hadDestination }
}

internal fun restoreImageBundleBackup(bundleDir: File, backup: File?) {
    val destination = bundleDir.canonicalFile
    val candidate = imageBundleCandidateDirectory(destination)
    if (destination.exists()) {
        val retained = if (!candidate.exists()) candidate
            else File(destination.parentFile, ".${destination.name}.recovery-${UUID.randomUUID()}")
        check(destination.renameTo(retained)) { "Could not keep the model files for retry: ${destination}" }
    }
    if (backup != null && backup.exists() && !backup.renameTo(destination)) {
        throw IOException("Could not restore old models, the file remains: ${backup}")
    }
}

/**
 * Publish validated files and their catalog entry as one recoverable operation.
 * Call inside the owning store's catalog transaction. Once publish returns, cleanup
 * must never turn a committed install into a rollback or discard its previous copy.
 */
internal fun <T> publishDownloadedBundleCandidate(
    candidateDir: File,
    bundleDir: File,
    onCleanupFailure: (Throwable) -> Unit = {},
    publish: () -> T
): T {
    val backup = promoteImageBundleCandidate(candidateDir, bundleDir)
    val result = try {
        publish()
    } catch (error: Throwable) {
        runCatching { restoreImageBundleBackup(bundleDir, backup) }
            .exceptionOrNull()?.let(error::addSuppressed)
        throw error
    }
    if (backup != null) {
        runCatching {
            check(backup.deleteRecursively()) { "Installation has been submitted, but the old model backup clean-up failed: ${backup}" }
        }.exceptionOrNull()?.let { error -> runCatching { onCleanupFailure(error) } }
    }
    return result
}

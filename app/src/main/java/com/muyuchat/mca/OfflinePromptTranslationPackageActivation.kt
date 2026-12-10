package com.muyuchat.mca

import java.io.File
import java.util.UUID
import kotlinx.coroutines.sync.Mutex

/** Import, download and recovery must never promote different packages concurrently. */
internal object OfflinePromptTranslationPackageActivation {
    val gate = Mutex()
}

/**
 * Stage and destination are sibling directories on app-private storage. Only a fully verified
 * stage is renamed into the active path; any failure restores the previous active package.
 * The caller owns [OfflinePromptTranslationPackageActivation.gate].
 */
internal fun <T> activateOfflinePromptTranslationPackage(
    stageRoot: File,
    activeRoot: File,
    verify: (File) -> T
): T {
    require(stageRoot.canonicalFile.parentFile == activeRoot.canonicalFile.parentFile) {
        "Offline translation hold-up packages are not stored in the same location as the installation directory."
    }
    require(stageRoot.canonicalFile != activeRoot.canonicalFile) { "The offline translation temporary directory cannot be an installed directory." }
    verify(stageRoot)
    val parent = requireNotNull(activeRoot.parentFile)
    val preserved = if (activeRoot.exists()) {
        File(parent, "${activeRoot.name}.invalid-${UUID.randomUUID()}").also {
            check(activeRoot.renameTo(it)) { "Could not keep the previous offline translation bundle." }
        }
    } else null
    try {
        check(stageRoot.renameTo(activeRoot)) { "Could not activate the verified offline translation bundle." }
        return verify(activeRoot)
    } catch (error: Throwable) {
        if (activeRoot.exists()) {
            val recoverable = File(parent, "${activeRoot.name}.recovery-${UUID.randomUUID()}")
            check(activeRoot.renameTo(recoverable)) { "Offline translation installation failed; candidate packages remain in the installation directory." }
        }
        if (preserved != null) check(preserved.renameTo(activeRoot)) {
            "Offline translation installation failed; the original model file was kept in the backup directory."
        }
        throw error
    }
}

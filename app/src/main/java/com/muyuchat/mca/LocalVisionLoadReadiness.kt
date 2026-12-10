package com.muyuchat.mca

import com.muyuchat.core.modelstore.ChatModelRuntime
import org.json.JSONObject
import java.io.File
import java.net.URI

/**
 * Reports a bound GGUF projector that did not activate in native. This is a
 * vision-capability warning only: the text runner remains usable when native
 * successfully loaded the base model.
 */
internal fun llamaCppVisionReadinessWarning(
    runtime: ChatModelRuntime,
    configuredProjectorPath: String?,
    nativeStatsJson: String
): String? {
    if (runtime != ChatModelRuntime.LLAMA_CPP || configuredProjectorPath.isNullOrBlank()) return null
    val stats = runCatching { JSONObject(nativeStatsJson) }.getOrNull()
        ?: return "The mmproj is bound, but the visual capability is not returned when running. Check that the model is loaded with the log and try again."
    if (!stats.optBoolean("loaded", false)) {
        return "The main model is not loaded, so mmproj is not enabled. Please reload the main model and see the loading error."
    }
    val expectedPath = canonicalVisionPath(configuredProjectorPath)
    val actualPath = stats.optString("mmprojPath")
        .takeIf(String::isNotBlank)
        ?.let(::canonicalVisionPath)
    if (actualPath == null || actualPath != expectedPath) {
        return "Mmproj has been bound, but the projector currently in use is not consistent with the binder. Please re-lock the projector and reload."
    }
    if (!stats.optBoolean("visionReady", false)) {
        val reason = stats.optString("visionFailureReason")
            .takeIf { it.isNotBlank() && it != "null" }
        val detail = when (reason) {
            "native_capability_reports_no_vision" -> "Native runtime rejected the main model/ projector combination"
            "mmproj_not_bound", "mmproj_file_missing", "mmproj_file_empty", "mmproj_file_unreadable" ->
                "native runtime unable to read bound mmproj"
            "model_type_is_text_only" -> "The main GGUF is a text-only model."
            else -> "Native runtime failed to create visual runner"
        }
        return "The visual model is not complete: ${detail}. Please confirm that the main model and mmproj are from the same model repository, the same version of the architecture, and then reset and load."
    }
    return null
}

private fun canonicalVisionPath(path: String): String =
    runCatching {
        val file = if (path.startsWith("file:", ignoreCase = true)) File(URI(path)) else File(path)
        file.canonicalPath
    }.getOrDefault(path)

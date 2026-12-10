package com.muyuchat.mca

/** Failure classification and diagnostics for [RemoteLocalChatRunner] (T2B22-T3 split). */

internal fun RemoteLocalChatRunner.markWorkerSessionLostLocked(error: Throwable) {
        if (modelLoadedInWorker) workerSessionLost = true
        modelLoadedInWorker = false
        failure = error
    }

internal fun RemoteLocalChatRunner.workerFailureCodeLocked(): String? =
        (failure as? RemoteLocalChatRunnerException)
            ?.workerStageDiagnostic
            ?.failureCode

internal fun requiresExplicitAcceleratorReload(code: String?): Boolean =
        code.orEmpty().lowercase().let { it.startsWith("litert_gpu_") || it.startsWith("mnn_opencl_") }

internal fun explicitAcceleratorReloadMessage(code: String?): String? = when {
        code.orEmpty().lowercase().startsWith("litert_gpu_") ->
            "The LiteRT-LM GPU is not completed within the time limit and the quarantine session has been recovered. The current request does not automatically retreat to the CPU; please reload the GPU visiblely or try again after selecting the CPU in the model settings."
        code.orEmpty().lowercase().startsWith("mnn_opencl_") ->
            "MNN OpenCL is not completed within the time limit and the quarantine session has been recovered. The current request does not automatically retreat to CPU; please reload OpenCL visiblely or try again after selecting CPU in the model settings."
        else -> null
    }

internal fun RemoteLocalChatRunner.disconnectedFailure(stage: String, cause: Throwable): RemoteLocalChatRunnerException =
        workerFailure(stage, cause)

    /** Reads only the bounded, prompt-free worker sidecar after a Binder failure. */
internal fun RemoteLocalChatRunner.workerFailure(summary: String, cause: Throwable? = null): RemoteLocalChatRunnerException {
        val diagnostic = runCatching { stageJournal.read() }.getOrNull()
        val safeCause = LocalDiagnosticRedactor.sanitize(cause?.message)
        val message = buildString {
            append("The isolated local text worker ").append(summary.trim())
            if (safeCause.isNotBlank()) append(": ").append(safeCause)
            diagnostic?.let {
                append(". Last durable worker diagnostic: ").append(it.compactDescription())
                explicitAcceleratorReloadMessage(it.failureCode)?.let { hint ->
                    append(". ").append(hint)
                }
            }
        }
        return RemoteLocalChatRunnerException(message, cause, diagnostic)
    }

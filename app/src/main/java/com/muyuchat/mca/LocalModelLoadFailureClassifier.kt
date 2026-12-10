package com.muyuchat.mca

import org.json.JSONObject

private fun JSONObject.optBooleanOrNull(name: String): Boolean? =
    if (!has(name) || isNull(name)) null else optBoolean(name)

private fun JSONObject.optIntOrNull(name: String): Int? =
    if (!has(name) || isNull(name)) null else optInt(name)

internal enum class LocalModelLoadFailureKind {
    UNSUPPORTED_RUNTIME_CONFIG,
    LOAD_SIGNATURE_MISMATCH,
    BACKEND_UNAVAILABLE,
    MEMORY_PRESSURE,
    FILE_UNREADABLE,
    FILE_INTEGRITY,
    GGUF_METADATA_OR_ARCHITECTURE_INVALID,
    NON_AUTOREGRESSIVE_CHAT,
    UNSUPPORTED_QUANTIZATION_OR_OPERATION,
    CONTEXT_CREATION_FAILED,
    SMOKE_EXECUTION_FAILED,
    TOKENIZER_OR_TEMPLATE_INVALID,
    WORKER_TIMEOUT,
    WORKER_PROCESS_CRASH,
    BUNDLE_INCOMPLETE,
    NATIVE_LOAD_FAILURE
}

internal data class LocalModelLoadFailure(
    val kind: LocalModelLoadFailureKind,
    val userMessage: String,
    val diagnosticDetail: String
)

internal object LocalModelLoadFailureClassifier {
    private data class NativeLoadStatus(
        val lastError: String = "",
        val failureCode: String = "",
        val backendLoadDiagnostic: String = "",
        val backendReady: Boolean? = null,
        val gpuOffloadSupported: Boolean? = null,
        val gpuDeviceCount: Int? = null
    )

    fun classify(message: String?, nativeStatsJson: String): LocalModelLoadFailure {
        val nativeStatus = nativeLoadStatus(nativeStatsJson)
        val structuredCode = canonicalFailureCode(
            nativeStatus.failureCode.ifBlank {
                stableCodeFrom(message.orEmpty())
                    ?: stableCodeFrom(nativeStatus.lastError)
                    .orEmpty()
            }
        )
        val detail = LocalDiagnosticRedactor.sanitize(listOfNotNull(
            message?.trim(),
            nativeStatus.lastError.trim().takeIf { it.isNotBlank() },
            nativeStatus.backendLoadDiagnostic.trim().takeIf { it.isNotBlank() },
            structuredCode.takeIf { it.isNotBlank() }?.let { "loadFailureCode=$it" }
        ).distinct().joinToString(" · "))
            .ifBlank { "unknown native load failure" }

        structuredFailure(structuredCode, detail, nativeStatus)?.let { return it }

        val lower = detail.lowercase()

        return when {
            lower.contains("completion config changes load-bound") ||
                lower.contains("load signature mismatch") ||
                lower.contains("reload the model before generating") -> failure(
                LocalModelLoadFailureKind.LOAD_SIGNATURE_MISMATCH,
                "Model loading period parameters have changed. Use the model's own configuration through Application and Reloading; Assistant, Session and Normal API requests do not directly recast the loading parameters.",
                detail
            )

            lower.contains("not an autoregressive chat model") ||
                lower.contains("not autoregressive") ||
                lower.contains("not a chat model gguf") -> failure(
                LocalModelLoadFailureKind.NON_AUTOREGRESSIVE_CHAT,
                "The selected GGUF is not an implementable self-return chat model for the current text generation path. Select the main chat model instead of embedding, encoder, diffusion or mmproj files.",
                detail
            )

            lower.contains("tokenizer mismatch") ||
                lower.contains("tokenizer is incompatible") ||
                lower.contains("vocabulary mismatch") ||
                lower.contains("vocab size mismatch") ||
                lower.contains("chat template") && (
                    lower.contains("invalid") ||
                        lower.contains("unsupported") ||
                        lower.contains("parse") ||
                        lower.contains("mismatch")
                    ) -> failure(
                LocalModelLoadFailureKind.TOKENIZER_OR_TEMPLATE_INVALID,
                "Models tokenizer or chattemple do not match the current GGUF. Use the same model tokenizer/config and re-import the full file.",
                detail
            )

            lower.contains("invalid metadata") ||
                lower.contains("metadata key") ||
                lower.contains("metadata value") ||
                lower.contains("unknown model architecture") ||
                lower.contains("invalid architecture") ||
                lower.contains("unsupported model architecture") -> failure(
                LocalModelLoadFailureKind.GGUF_METADATA_OR_ARCHITECTURE_INVALID,
                "GGUF metadata or model structure is not valid. Please re-import the complete master model and confirm that the file is not a damaged conversion product.",
                detail
            )

            lower.contains("unsupported quantization") ||
                lower.contains("unsupported tensor type") ||
                lower.contains("unsupported ggml type") ||
                lower.contains("unsupported operation") ||
                lower.contains("no kernel implementation") ||
                lower.contains("unsupported type") -> failure(
                LocalModelLoadFailureKind.UNSUPPORTED_QUANTIZATION_OR_OPERATION,
                "The current construction does not support the quantification or execution required for this GGF. You can try other quantitative or universal compatible configurations.",
                detail
            )

            lower.contains("llama_init_from_model returned null") ||
                lower.contains("context creation failed") ||
                lower.contains("failed to create llama_context") ||
                lower.contains("llama_new_context_with_model") ||
                lower.contains("context/k v") ||
                lower.contains("context/kv") ||
                lower.contains("kv cache") && lower.contains("failed") -> failure(
                LocalModelLoadFailureKind.CONTEXT_CREATION_FAILED,
                "The model has been read, but the context cannot be created by the current context/KV configuration. Please lower the context or try again after batch processing.",
                detail
            )

            lower.contains("n_cpu_moe requires") ||
                lower.contains("main_gpu must be 0") ||
            lower.contains("n_gpu_layers requests gpu") ||
                lower.contains("main_gpu exceeds") ||
                lower.contains("unsupported runtime config") ||
                lower.contains("outside llama_max_devices") -> failure(
                LocalModelLoadFailureKind.UNSUPPORTED_RUNTIME_CONFIG,
                runtimeConfigMessage(nativeStatus, lower),
                detail
            )

            lower.contains("no backends are loaded") ||
                lower.contains("no llama.cpp ggml backend devices") ||
                lower.contains("no usable non-cpu") ||
                lower.contains("backend unavailable") -> failure(
                LocalModelLoadFailureKind.BACKEND_UNAVAILABLE,
                "Local reasoning backend is not ready. Please confirm that complete APK is installed and check backready and registered back.",
                detail
            )

            lower.contains("out of memory") ||
                lower.contains("std::bad_alloc") ||
                lower.contains("low memory") ||
                lower.contains("cannot allocate memory") ||
                lower.contains("failed to allocate") -> failure(
                LocalModelLoadFailureKind.MEMORY_PRESSURE,
                "The memory of the equipment is not sufficient to load the model with the current configuration. Please close the backstage application, lower the context/ batch processing of the model, or try again using a smaller quantitative model.",
                detail
            )

            lower.contains("mnn") && (
                lower.contains("bundle") && lower.contains("incomplete") ||
                    lower.contains("missing required") ||
                    lower.contains("llm.mnn.weight") ||
                    lower.contains("ple_embeddings_int4.bin")
                ) -> failure(
                LocalModelLoadFailureKind.BUNDLE_INCOMPLETE,
                "MNN model package is incomplete. Please import a complete ZIP/component directory; a single llm.mnn cannot run, and missing components are listed on the details page.",
                detail
            )

            lower.contains("not readable") ||
                lower.contains("permission denied") ||
                lower.contains("no such file") ||
                lower.contains("file not found") -> failure(
                LocalModelLoadFailureKind.FILE_UNREADABLE,
                "Model file is unreadable or moved. Reauthorize/import and confirm that the file is still in the App management directory.",
                detail
            )

            lower.contains("invalid magic") ||
                lower.contains("not a gguf") ||
                lower.contains("truncated gguf") ||
                lower.contains("gguf header") && lower.contains("invalid") ||
                lower.contains("sha-256 mismatch") ||
                lower.contains("size mismatch") -> failure(
                LocalModelLoadFailureKind.FILE_INTEGRITY,
                "Model header, size or SHA-256 verification is not valid. Revalidate the file to confirm that the main model is selected instead of mmproj; delete it and redownload it if necessary.",
                detail
            )

            (lower.contains("smoke") && (
                lower.contains("failed") ||
                    lower.contains("failure") ||
                    lower.contains("未通过")
                )) ||
                lower.contains("安全基线正确性校准失败") ||
                lower.contains("correctness canary failed") -> failure(
                LocalModelLoadFailureKind.SMOKE_EXECUTION_FAILED,
                "The actual execution verification did not pass after the model was loaded. See the native diagnosis and process it with a specific run error; this is not a device authentication restriction.",
                detail
            )

            lower.contains("worker_watchdog_timeout") ||
                lower.contains("native_load_timeout") ||
                lower.contains("context_creation_timeout") ||
                lower.contains("smoke_execution_timeout") ||
                lower.contains("native_worker_timeout") ||
                lower.contains("timed out") ||
                lower.contains("timeout") -> failure(
                LocalModelLoadFailureKind.WORKER_TIMEOUT,
                "Separates a native worker from timeout without complete evidence of execution. Please lower the context/ batch and try again.",
                detail
            )

            lower.contains("worker_process_crashed") ||
                lower.contains("worker crashed") ||
                lower.contains("process crashed") ||
                lower.contains("binder died") ||
                lower.contains("fatal signal") ||
                lower.contains("sigsegv") ||
                lower.contains("sigabrt") -> failure(
                LocalModelLoadFailureKind.WORKER_PROCESS_CRASH,
                "The isolated native worker exited before verification completed. MCA did not apply the candidate settings.",
                detail
            )

            else -> failure(
                LocalModelLoadFailureKind.NATIVE_LOAD_FAILURE,
                "The model has failed to load. Please perform a diagnostic to see the structured native error and effective configuration.",
                detail
            )
        }
    }

    private fun nativeLoadStatus(nativeStatsJson: String): NativeLoadStatus = runCatching {
        val stats = JSONObject(nativeStatsJson)
        val lastError = stats.optString("lastError").trim()
        val failureCode = sequenceOf("loadFailureCode", "lastErrorCode", "errorCode")
            .map(stats::optString)
            .map(String::trim)
            .firstOrNull(String::isNotBlank)
            ?: stableCodeFrom(lastError).orEmpty()
        val capabilities = stats.optJSONObject("backendCapabilities")
        NativeLoadStatus(
            lastError = lastError,
            failureCode = failureCode,
            backendLoadDiagnostic = stats.optString("backendLoadDiagnostic").trim(),
            backendReady = stats.optBooleanOrNull("backendReady"),
            gpuOffloadSupported = capabilities?.optBooleanOrNull("gpuOffloadSupported"),
            gpuDeviceCount = capabilities?.optIntOrNull("gpuDeviceCount")
        )
    }.getOrDefault(NativeLoadStatus())

    /** Explains a GPU request using the native backend probe instead of assuming CPU-only build. */
    private fun runtimeConfigMessage(status: NativeLoadStatus, lowerDetail: String): String {
        val diagnostic = LocalDiagnosticRedactor.sanitize(status.backendLoadDiagnostic.trim())
        val diagnosticLower = diagnostic.lowercase()
        val gpuCount = status.gpuDeviceCount
        return when {
            diagnosticLower.contains("libopencl.so") &&
                (diagnosticLower.contains("unavailable") ||
                    diagnosticLower.contains("dlopen") ||
                    diagnosticLower.contains("failed")) ->
                "The current APK contains GPU interfaces, but libOpenCL.so of the device cannot be loaded, and the GPU reasoning is not available." +
                    "Please confirm that the system GPU driver is complete or reload with CPU configuration; details: ${diagnostic}"

            diagnosticLower.contains("opencl backend failed") ||
                diagnosticLower.contains("failed to register") ->
                "The GPU backend has been packed with APK, but the OpenCL backend has failed to register and the current request cannot be used for GPU." +
                    "Please initiate diagnostic confirmation driver/ABI and retest with CPU configuration; details: ${diagnostic}"

            status.gpuOffloadSupported == false || gpuCount == 0 ||
                (status.backendReady == true && diagnosticLower.contains("no usable non-cpu")) ->
                "The current device does not have a llama.cpp GPU backend and cannot execute GPU/MoE offload." +
                    "Please reload with the CPU configuration first; this is not a corrupt model file." +
                    diagnostic.takeIf(String::isNotBlank)?.let { "Details: ${it}" }.orEmpty()

            lowerDetail.contains("main_gpu") || lowerDetail.contains("outside llama_max_devices") ->
                "GPU parameters exceed the current backend support range (the device numbering or distribution method is invalid)." +
                    "Please set the GPU device to automatic/0 and lower the number of GPU layers and reload it."

            else ->
                "The current model 's GPU/MoE parameters are not compatible with the registered backend. Select either the automatic GPU configuration or the CPU configuration reloading;" +
                    "The detailed page shows the actual back-end diagnosis." +
                    diagnostic.takeIf(String::isNotBlank)?.let { "Diagnosis: ${it}" }.orEmpty()
        }
    }

    private fun structuredFailure(
        code: String,
        detail: String,
        nativeStatus: NativeLoadStatus
    ): LocalModelLoadFailure? = when (code) {
        "FILE_UNREADABLE" -> failure(
            LocalModelLoadFailureKind.FILE_UNREADABLE,
            "Model file is unreadable or moved. Reauthorize/import and confirm that the file is still in the App management directory.",
            detail
        )

        "GGUF_CORRUPT_OR_TRUNCATED" -> failure(
            LocalModelLoadFailureKind.FILE_INTEGRITY,
            "The GGF file has been corrupted, formatted incorrectly or stopped. Please recheck the file and confirm that the main model is selected instead of mmproj.",
            detail
        )

        "GGUF_METADATA_OR_ARCHITECTURE_INVALID" -> failure(
            LocalModelLoadFailureKind.GGUF_METADATA_OR_ARCHITECTURE_INVALID,
            "GGUF metadata or model structure is not valid. Please re-import the complete master model and confirm that the file is not a damaged conversion product.",
            detail
        )

        "GGUF_NOT_AUTOREGRESSIVE_CHAT", "NON_AUTOREGRESSIVE_CHAT" -> failure(
            LocalModelLoadFailureKind.NON_AUTOREGRESSIVE_CHAT,
            "The selected GGUF is not an implementable self-return chat model for the current text generation path. Select the main chat model instead of embedding, encoder, diffusion or mmproj files.",
            detail
        )

        "TOKENIZER_OR_TEMPLATE_INVALID", "GGUF_TOKENIZER_OR_TEMPLATE_INVALID" -> failure(
            LocalModelLoadFailureKind.TOKENIZER_OR_TEMPLATE_INVALID,
            "Models tokenizer or chattemple do not match the current GGUF. Use the same model tokenizer/config and re-import the full file.",
            detail
        )

        "BUILD_UNSUPPORTED_QUANTIZATION_OR_OPERATION", "UNSUPPORTED_QUANTIZATION_OR_OPERATION" -> failure(
            LocalModelLoadFailureKind.UNSUPPORTED_QUANTIZATION_OR_OPERATION,
            "The current construction does not support the quantification or execution required for this GGF. You can try other quantitative or universal compatible configurations.",
            detail
        )

        "CONTEXT_CREATION_FAILED" -> failure(
            LocalModelLoadFailureKind.CONTEXT_CREATION_FAILED,
            "The model has been read, but the context cannot be created by the current context/KV configuration. Please lower the context or try again after batch processing.",
            detail
        )

        "OUT_OF_MEMORY" -> failure(
            LocalModelLoadFailureKind.MEMORY_PRESSURE,
            "The memory of the equipment is not sufficient to load the model with the current configuration. Please close the backstage application, lower the context/ batch processing of the model, or try again using a smaller quantitative model.",
            detail
        )

        "SMOKE_EXECUTION_FAILED" -> failure(
            LocalModelLoadFailureKind.SMOKE_EXECUTION_FAILED,
            "The actual execution verification did not pass after the model was loaded. See the native diagnosis and process it with a specific run error; this is not a device authentication restriction.",
            detail
        )

        "WORKER_TIMEOUT", "NATIVE_LOAD_TIMEOUT", "CONTEXT_CREATION_TIMEOUT", "SMOKE_EXECUTION_TIMEOUT",
        "NATIVE_WORKER_TIMEOUT", "WORKER_WATCHDOG_TIMEOUT" -> failure(
            LocalModelLoadFailureKind.WORKER_TIMEOUT,
            "Separates a native worker from timeout without complete evidence of execution. Please lower the context/ batch and try again.",
            detail
        )

        "WORKER_PROCESS_CRASHED", "WORKER_PROCESS_CRASH", "NATIVE_FATAL_SIGNAL" -> failure(
            LocalModelLoadFailureKind.WORKER_PROCESS_CRASH,
            "Segregating native worker exits before returning the full evidence; the main process does not use this candidate configuration.",
            detail
        )

        "BACKEND_UNAVAILABLE" -> failure(
            LocalModelLoadFailureKind.BACKEND_UNAVAILABLE,
            "Local reasoning backend is not ready. Please confirm that complete APK is installed and check backready and registered back.",
            detail
        )

        "RUNTIME_CONFIG_INVALID", "RUNTIME_CONFIG_UNSUPPORTED" -> failure(
            LocalModelLoadFailureKind.UNSUPPORTED_RUNTIME_CONFIG,
            runtimeConfigMessage(nativeStatus, detail.lowercase()),
            detail
        )

        "BUNDLE_INCOMPLETE" -> failure(
            LocalModelLoadFailureKind.BUNDLE_INCOMPLETE,
            "Model packages are incomplete. Please import a complete ZIP/component directory and complete the file according to the missing components listed on the detailed page.",
            detail
        )

        "GGUF_MODEL_LOAD_FAILED", "NATIVE_LOAD_EXCEPTION" -> failure(
            LocalModelLoadFailureKind.NATIVE_LOAD_FAILURE,
            "GGUF original loading failed. Please perform a diagnostic to see the stabilization error code and the native details.",
            detail
        )

        else -> null
    }

    private fun canonicalFailureCode(rawCode: String): String = rawCode.trim()
        .uppercase()
        .removePrefix("MCA_LOAD:")
        .removePrefix("MCA_LOAD_")

    private fun stableCodeFrom(value: String): String? {
        val upper = value.uppercase()
        return Regex("""\[MCA_LOAD:([A-Z0-9_]+)]""")
            .find(upper)
            ?.groupValues
            ?.getOrNull(1)
            ?: Regex("""\bMCA_LOAD_([A-Z0-9_]+)\b""")
                .find(upper)
                ?.groupValues
                ?.getOrNull(1)
    }

    private fun failure(
        kind: LocalModelLoadFailureKind,
        message: String,
        detail: String
    ): LocalModelLoadFailure = LocalModelLoadFailure(kind, message, detail.take(2_000))
}

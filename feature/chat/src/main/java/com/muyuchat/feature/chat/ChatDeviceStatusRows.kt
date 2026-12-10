package com.muyuchat.feature.chat

import org.json.JSONObject

/** Normalizes a user/native backend label to the accelerator family it names. */
internal fun normalizeChatAcceleratorBackend(raw: String?): String? {
    val value = raw?.trim()?.lowercase().orEmpty()
    if (value.isBlank() || value == "unknown" || value == "unavailable" || value == "none") return null
    return when {
        value == "cpu" || value.contains("cpu") -> "cpu"
        value == "gpu" || value.contains("gpu") || value.contains("opencl") ||
            value.contains("adreno") -> "gpu"
        value == "npu" || value.contains("npu") || value.contains("htp") ||
            value.contains("qnn") || value.contains("qairt") || value.contains("qualcomm") -> "npu"
        else -> value
    }
}

/**
 * Pure projection for one accelerator row.  `supported`, `selectedBackend`,
 * and `actualBackend` are intentionally independent so a configured delegate
 * cannot be presented as an executing delegate without native proof.
 */
internal fun chatAcceleratorStatusItem(
    key: String,
    label: String,
    accelerator: String,
    cloud: Boolean,
    supported: Boolean?,
    selectedBackend: String?,
    actualBackend: String?,
    executionObserved: Boolean,
    unavailableValue: String = "Unavailable",
    unknownValue: String = "Pending",
    idleValue: String = "Unused",
    extraDetail: String? = null
): ChatDeviceStatusItem {
    val selected = normalizeChatAcceleratorBackend(selectedBackend)
    val actual = normalizeChatAcceleratorBackend(actualBackend)
    val running = !cloud && executionObserved && actual == accelerator
    val selectedHere = !cloud && selected == accelerator
    val value = when {
        cloud -> idleValue
        running -> "Running"
        supported == false -> unavailableValue
        selectedHere -> "Selected"
        supported == true -> "Available"
        else -> unknownValue
    }
    val supportLabel = when (supported) {
        true -> "Support: Available"
        false -> "Support: Not available"
        null -> "Support: Not detected"
    }
    val selectedLabel = when {
        cloud -> "Selected: Clouds"
        selectedHere -> "Selected: ${selectedBackend?.trim().orEmpty().ifBlank { accelerator }}"
        selected != null -> "Selected: ${selectedBackend?.trim().orEmpty()}"
        else -> "Selected: not specified"
    }
    val actualLabel = when {
        cloud -> "Actual: not used on-site"
        running -> "Actual: ${actualBackend?.trim().orEmpty().ifBlank { accelerator }}(Preliminary evidence)"
        actual != null -> "Actual: ${actualBackend?.trim().orEmpty()}(not confirmed)"
        else -> "Actual: Not confirmed"
    }
    // Proof first.  This line is the narrowest thing in the panel, so whichever fragment
    // survives must be the one that says whether execution was actually proven.
    val details = buildList {
        add(actualLabel)
        add(supportLabel)
        add(selectedLabel)
        extraDetail?.takeIf(String::isNotBlank)?.let(::add)
    }.joinToString(" · ")
    val known = cloud || supported != null || selected != null || actual != null || executionObserved
    return ChatDeviceStatusItem(
        key = key,
        label = label,
        value = value,
        detail = details,
        active = running,
        known = known,
        tone = when {
            running -> ChatDeviceStatusTone.ACTIVE
            !known -> ChatDeviceStatusTone.UNKNOWN
            else -> ChatDeviceStatusTone.NEUTRAL
        }
    )
}

/**
 * Converts the native runtime evidence already present in [ChatUiState] into
 * concise status rows. Unknown GPU/NPU evidence stays visibly unknown; it is
 * never presented as a device rejection.
 */
internal fun ChatUiState.deviceStatusItems(
    memorySample: ChatDeviceMemorySample? = null,
    temperatureSample: ChatDeviceTemperatureSample? = null
): List<ChatDeviceStatusItem> {
    val backend = stats.backend.trim().lowercase()
    val selectedLocalModel = localModels.firstOrNull { it.id == selectedModelId }
    val selectedBackend = if (selectedModelIsCloud) {
        null
    } else {
        selectedLocalModel?.selectedBackendId
            ?: runCatching { JSONObject(generationParams.advancedJson.ifBlank { "{}" }) }
                .getOrNull()
                ?.let { root ->
                    root.optString("backend")
                        .ifBlank { root.optString("backend_type") }
                        .takeIf(String::isNotBlank)
                }
    }
    val nativeActualBackend = stats.actualBackend
    val gpuExecutionObserved = stats.hasVerifiedGpuExecution ||
        (stats.backendExecutionObserved &&
            normalizeChatAcceleratorBackend(nativeActualBackend) == "gpu")
    val npuExecutionObserved = stats.npuExecutionObserved ||
        (stats.backendExecutionObserved &&
            normalizeChatAcceleratorBackend(nativeActualBackend) == "npu")
    val gpuActualBackend = if (gpuExecutionObserved) {
        nativeActualBackend?.takeIf(String::isNotBlank) ?: "gpu"
    } else {
        nativeActualBackend
    }
    val npuActualBackend = if (npuExecutionObserved) {
        nativeActualBackend?.takeIf(String::isNotBlank) ?: "npu"
    } else {
        nativeActualBackend
    }
    val gpuExtraDetail = when {
        stats.hasVerifiedGpuExecution && stats.gpuOffloadLayersKnown ->
            "${stats.gpuOffloadLayers} Layer verified"
        stats.hasVerifiedGpuExecution -> "Validation of original execution completed"
        stats.backendExecutionEvidence?.isNotBlank() == true -> stats.backendExecutionEvidence
        else -> null
    }
    val gpuItem = chatAcceleratorStatusItem(
        key = "gpu",
        label = "GPU",
        accelerator = "gpu",
        cloud = selectedModelIsCloud,
        supported = stats.gpuOffloadSupported,
        selectedBackend = selectedBackend,
        actualBackend = gpuActualBackend,
        executionObserved = gpuExecutionObserved,
        extraDetail = gpuExtraDetail
    )
    val npuItem = chatAcceleratorStatusItem(
        key = "npu",
        label = "NPU",
        accelerator = "npu",
        cloud = selectedModelIsCloud,
        supported = stats.npuSupported,
        selectedBackend = selectedBackend,
        actualBackend = npuActualBackend,
        executionObserved = npuExecutionObserved,
        // Without an explicit capability probe or execution proof, NPU is
        // idle/unknown.  A configured LiteRT NPU delegate is not execution.
        unknownValue = "Unused",
        extraDetail = stats.backendExecutionEvidence
    )
    val freshMemory = memorySample?.takeIf { it.totalKb > 0L }
    val memoryTotal = freshMemory?.totalKb ?: stats.totalMemKb
    val memoryAvailable = (freshMemory?.availableKb ?: stats.availMemKb)
        .coerceIn(0L, memoryTotal.coerceAtLeast(0L))
    val memoryUsed = (memoryTotal - memoryAvailable).coerceAtLeast(0L)
    val memoryValue = if (memoryTotal > 0L) {
        "${formatMemoryMb(memoryUsed)} / ${formatMemoryMb(memoryTotal)}"
    } else {
        "Pending"
    }
    val memoryDetail = if (memoryTotal > 0L) {
        "Available ${formatMemoryMb(memoryAvailable)}"
    } else {
        "Data stored in the system is not returned"
    }
    return listOf(
        ChatDeviceStatusItem(
            key = "cpu",
            label = "CPU",
            value = if (!selectedModelIsCloud && stats.loaded && backend.contains("cpu")) "Running" else "Online",
            // CPU previously carried an unconditional "系统线程与回退执行" blurb, so the one
            // backend that is always available was the only one with no proof statement.
            detail = when {
                selectedModelIsCloud -> "Actual: not used · Support: available"
                !selectedModelIsCloud && stats.loaded && backend.contains("cpu") ->
                    "Actual: live CPU execution (original evidence) • Support: available"
                else -> "Support: Available. Actual: Not confirmed"
            },
            active = !selectedModelIsCloud && stats.loaded && backend.contains("cpu"),
            tone = if (!selectedModelIsCloud && stats.loaded && backend.contains("cpu")) {
                ChatDeviceStatusTone.ACTIVE
            } else {
                ChatDeviceStatusTone.NEUTRAL
            }
        ),
        gpuItem,
        npuItem,
        ChatDeviceStatusItem(
            key = "memory",
            label = "Memory",
            value = memoryValue,
            detail = memoryDetail,
            active = freshMemory?.lowMemory ?: stats.isLowMemory,
            known = memoryTotal > 0L,
            tone = when {
                memoryTotal <= 0L -> ChatDeviceStatusTone.UNKNOWN
                freshMemory?.lowMemory ?: stats.isLowMemory -> ChatDeviceStatusTone.CRITICAL
                else -> ChatDeviceStatusTone.NEUTRAL
            }
        ),
        ChatDeviceStatusItem(
            key = "temperature",
            label = "Temperature",
            value = temperatureSample?.let { "%.1f°C".format(java.util.Locale.US, it.celsius) } ?: "Unavailable",
            detail = temperatureSample?.let {
                "Sensors: ${it.source} · ${chatTemperatureBandLabel(it.celsius)}"
            } ?: "No readable system temperature sensors detected",
            active = temperatureSample?.celsius?.let { it >= 45f } ?: false,
            known = temperatureSample != null,
            tone = temperatureSample?.let { chatTemperatureTone(it.celsius) }
                ?: ChatDeviceStatusTone.UNKNOWN
        )
    )
}

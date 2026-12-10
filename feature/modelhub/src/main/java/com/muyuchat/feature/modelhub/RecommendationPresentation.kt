package com.muyuchat.feature.modelhub

import com.muyuchat.core.download.ImageEngineAccelerator
import com.muyuchat.core.download.ImageEngineBundleRuntime
import com.muyuchat.core.download.MnnModelBundleInstallProfile
import com.muyuchat.core.download.ModelScopeRecommendedKind
import com.muyuchat.core.download.ModelScopeRecommendedModel
import com.muyuchat.core.download.RecommendedChatRuntime
import com.muyuchat.core.download.RecommendedModelStatus
import java.util.Locale

private const val QWEN_IMAGE_21_RECOMMENDATION_ID = "qwen_image_21_mnn_opencl"
private const val QWEN_IMAGE_21_SIZE_LINE =
    "Dimensions: MNN 21 combinations verified. Standard (7 ratios): 512 x 512, 576 x 448, 448 x 576, 640 x 416, 416 x 640, 672 x 384, 384 x 672; Fast: 384 x 384, 448 x 320, 320 x 448, 480 x 320, 320 x 480, 512 x 288, 288 x 512; Tiny: 320 x 320, 384 x 288, 288, 288 x 288, 288 x 384, 384 x 256, 256 x 384, 416 x 256, 256 x 416. Default 512 x 512; another high resolution operational package is required for the official original model 2K."

internal fun recommendationSpecificationLine(model: ModelScopeRecommendedModel): String {
    val format = when {
        model.plannedImageAccelerator == ImageEngineAccelerator.MEDIATEK_NPU -> "MCA Anima v4"
        model.plannedImageAccelerator != null -> "MCA Anima v3"
        model.imageEngineBundle?.runtime == ImageEngineBundleRuntime.QNN_HTP -> "QNN"
        model.imageEngineBundle?.runtime == ImageEngineBundleRuntime.MNN_DIFFUSION -> "MNN"
        model.mnnModelBundle != null || model.chatRuntime == RecommendedChatRuntime.MNN -> "MNN"
        model.chatRuntime == RecommendedChatRuntime.GENIEX_LLAMA_CPP -> "QNN"
        model.chatRuntime == RecommendedChatRuntime.GENIEX_QAIRT -> "QNN"
        model.chatRuntime == RecommendedChatRuntime.LITERT_LM -> "LiteRT-LM"
        model.recommendedFileName.endsWith(".safetensors", ignoreCase = true) -> "Safetensors"
        else -> "GGUF"
    }
    return "Format: " + listOf(format, model.parameterScale, model.quant)
        .filter { it.isNotBlank() }.distinct().joinToString(" · ")
}

internal fun recommendationCapabilityLine(model: ModelScopeRecommendedModel): String {
    if (model.status == RecommendedModelStatus.IN_DEVELOPMENT ||
        model.plannedImageAccelerator == ImageEngineAccelerator.MEDIATEK_NPU
    ) {
        return "Anima & Vincent"
    }
    if (model.status == RecommendedModelStatus.PENDING_INTEGRATION) {
        return "MCA does not support this model for the time being"
    }
    model.imageEngineBundle?.let { bundle ->
        val profile = bundle.executionProfile
        return listOfNotNull(
            bundle.task.label,
            profile?.defaults?.let { "${it.width}×${it.height}" },
            "LoRA".takeIf { profile?.capabilities?.supportsLora == true }
        ).joinToString(" · ")
    }
    val textOnly = model.mnnModelBundle?.installProfile == MnnModelBundleInstallProfile.TEXT_ONLY
    val hasVision = !textOnly && (
        model.kind == ModelScopeRecommendedKind.VISION || model.visionModelBundle != null ||
            model.mnnModelBundle?.components?.any {
                it.required && it.fileName.substringAfterLast('/') == "visual.mnn"
            } == true ||
            "Image and text chat" in model.tags
        )
    return when {
        hasVision && model.visionModelBundle?.downloadProjectorByDefault == false ->
            "Text chat. Picture understanding requires a visual component"
        hasVision -> "Text chats. Picture understanding"
        else -> "Text Chat"
    }
}

/**
 * Explain the distinction between upstream model examples and the exact
 * executable bundle published in MCA. This is intentionally a separate line
 * from the generic capability summary so other image models keep their compact
 * card presentation.
 */
internal fun recommendationImageSizeLine(model: ModelScopeRecommendedModel): String? =
    QWEN_IMAGE_21_SIZE_LINE.takeIf { model.id == QWEN_IMAGE_21_RECOMMENDATION_ID }

internal fun recommendationDownloadSizeLine(
    model: ModelScopeRecommendedModel,
    sizeBytes: Long?
): String = when {
    model.status == RecommendedModelStatus.IN_DEVELOPMENT -> "Download size: provided after model package release"
    model.remoteImageBundle != null -> "Download size: Fixed around 1.8 GB/ Dynamic about 3.3 GB (default dynamic package)"
    model.manualImportRequired -> "Download size: Manual import about 1.8–3.3 GB"
    sizeBytes != null -> "Download size: about ${formatBytes(sizeBytes)}"
    else -> "Download size: see list of files"
}

/**
 * Explain native-runtime ABI limits before a user starts a large download.
 * Download remains available by product policy, but a known mismatch must be
 * explicit so an x86_64 user does not mistake a successful download for an
 * executable model.
 */
internal fun recommendationRuntimeCompatibilityLine(
    model: ModelScopeRecommendedModel,
    deviceSupportedAbis: List<String>
): String? {
    val required = model.requiredAbis
        .map { it.trim().lowercase(Locale.ROOT) }
        .filter { it.isNotBlank() }
        .toSet()
    if (required.isEmpty()) return null
    val device = deviceSupportedAbis
        .map { it.trim().lowercase(Locale.ROOT) }
        .filter { it.isNotBlank() }
        .toSet()
    if (device.isEmpty() || required.intersect(device).isNotEmpty()) return null
    val requiredLabel = required.joinToString(" / ")
    val deviceLabel = device.joinToString(" / ")
    return "Run library only supported $requiredLabel;this device supports $deviceLabel, cannot run on this device."
}

/** Plain-language copy for an unavailable backend variant. */
internal fun recommendationDownloadBlockLine(reason: String?): String {
    val value = reason?.trim().orEmpty()
    if (value.isBlank()) return "No downloadable model file is available at this time."
    return when {
        value.contains("没有可确认的 E4B LiteRT-LM Qualcomm") ||
            value.contains("E4B LiteRT-LM Qualcomm", ignoreCase = true) ->
            "There is no Qualcomm NPU version of this model. Choose a CPU or GPU version."
        value.contains("没有可确认的 Qualcomm LiteRT-LM") ||
            value.contains("Qualcomm LiteRT-LM", ignoreCase = true) ->
            "There is no Qualcomm NPU version of this model. Choose a CPU or GPU version."
        else -> value
    }
}

internal fun recommendationNpuImageSectionDescription(): String =
    "Snapdragon QNN/HTP image generation models and upcoming Dimensity Anima model packages."

/** Only files in the default download plan count; optional add-ons must not inflate the card. */
internal fun recommendationDownloadSizeBytes(model: ModelScopeRecommendedModel): Long? {
    val components = model.imageEngineBundle?.components?.takeIf { it.isNotEmpty() } ?: return null
    val uniqueComponents = components
        .filter { it.downloadByDefault }
        .distinctBy { listOf(it.provider, it.repoId, it.revision, it.fileName) }
        .takeIf { it.isNotEmpty() }
        ?: return null
    if (uniqueComponents.any { it.expectedSizeBytes?.let { size -> size > 0L } != true }) return null
    return uniqueComponents.fold(0L) { total, component ->
        val size = requireNotNull(component.expectedSizeBytes)
        if (Long.MAX_VALUE - total < size) return null
        total + size
    }
}

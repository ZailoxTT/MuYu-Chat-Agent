package com.muyuchat.mca.presentation

// Vision capability wording for the chat screen, moved verbatim from MainActivity during P2.
//
// This is where the app says whether a local model can accept an image. Note what it says
// about devices: "所有兼容 ARM64 机型默认开放图片输入". Local vision is opened for every
// compatible device and the answer depends on the loaded model, not on which chip the device
// has. The chipset never appears in these branches, which is the point.


import com.muyuchat.core.modelstore.ChatModelRuntime
import com.muyuchat.mca.ChatBackend
import com.muyuchat.mca.CloudModelKind
import com.muyuchat.mca.MainUiState
import com.muyuchat.core.engine.liteRtVisionInputAvailable

internal data class VisionCapabilityUi(
    val label: String,
    val detail: String,
    val ready: Boolean
)

internal fun liteRtVisionInputReadyForUi(nativeStats: org.json.JSONObject?): Boolean =
    nativeStats?.let { liteRtVisionInputAvailable(it.toString()) } == true

internal fun liteRtVisionVerifiedReadyForUi(nativeStats: org.json.JSONObject?): Boolean =
    liteRtVisionInputReadyForUi(nativeStats) &&
        nativeStats?.optBoolean("visionReady", false) == true

internal fun MainUiState.chatVisionCapability(): VisionCapabilityUi {
    if (selectedChatBackend == ChatBackend.CLOUD) {
        val cloudModel = cloudModels.firstOrNull {
            it.id == selectedCloudChatModelId && it.kind == CloudModelKind.CHAT && it.configured
        }
        return if (cloudModel != null) {
            if (cloudModel.supportsVision) {
                VisionCapabilityUi(
                    label = "Cloud Multimodulate",
                    detail = "Pictures will be sent to the current cloud-end model, and mapping capabilities will be determined by service providers and models.",
                    ready = true
                )
            } else {
                VisionCapabilityUi(
                    label = "Cloud Awareness Map Not Enabled",
                    detail = "Please edit the cloud reasoning engine and open the support photo input.",
                    ready = false
                )
            }
        } else {
            VisionCapabilityUi(
                label = "Unmounted cloud-end model",
                detail = "Please load a cloud reasoning engine in the model management that supports the entry of pictures.",
                ready = false
            )
        }
    }

    val loadedModel = models.firstOrNull { it.id == loadedModelId }
    val nativeStats = runCatching { org.json.JSONObject(nativeStatsJson) }.getOrNull()
    val nativeVisionReady = nativeStats?.optBoolean("visionReady", false) == true
    // Use the same admission predicate as the actual send path. Transport
    // readiness alone only proves that the SDK can serialize ImageFile; a
    // LiteRT package whose metadata explicitly says it has no visual encoder
    // must not appear ready in the chat UI.
    val liteRtImageTransportReady = liteRtVisionInputReadyForUi(nativeStats)
    val visionReadyForUi = if (loadedModel?.runtime == ChatModelRuntime.LITERT_LM) {
        liteRtVisionVerifiedReadyForUi(nativeStats)
    } else {
        nativeVisionReady
    }
    val liteRtKnownTextOnly = nativeStats?.optBoolean("visionModelKnownTextOnly", false) == true
    return when {
        loadedModel == null -> VisionCapabilityUi(
            label = "Local models not loaded",
            detail = "Please load MNN multi-modular packages, or load multi-modular GGUF and bind to match mmproj.",
            ready = false
        )
        loadedModel.runtime == ChatModelRuntime.LITERT_LM && liteRtKnownTextOnly -> VisionCapabilityUi(
            label = "Current model does not support visual maps",
            detail = "This is a plain text LiteRT-LM package, which does not contain image visual weights. Please replace the visual version model or replace it with a complete MNN/GGUF multimodular model.",
            ready = false
        )
        loadedModel.acceptsImageInput(visionReadyForUi) -> VisionCapabilityUi(
            label = "Local map is ready.",
            detail = if (loadedModel.runtime == ChatModelRuntime.MNN) {
                "MNN visual components are loaded; all ARM64 compatible default open photo input."
            } else {
                "The visual module has been enabled by the current local model."
            },
            ready = true
        )
        loadedModel.runtime == ChatModelRuntime.LITERT_LM && liteRtImageTransportReady -> VisionCapabilityUi(
            label = "LitRT image transfer available",
            detail = "Photo input is connected; the current model has not yet been validated by a true picture and, for the first time, a request is made to check the visual capability of the model.",
            ready = true
        )
        loadedModel.runtime == ChatModelRuntime.LITERT_LM -> VisionCapabilityUi(
            label = "LiteRT image channel is not ready",
            detail = "Please reload the model and try to re-enter the piece; if it fails, switch to GGUF/MNN/QNN, which supports the visual.",
            ready = false
        )
        loadedModel.runtime == ChatModelRuntime.MNN -> VisionCapabilityUi(
            label = "MNN visual component not ready",
            detail = "Please load a complete multi-modular package containing readable visual.mnn; you can send pictures when you are ready.",
            ready = false
        )
        !loadedModel.visionProjectorPath.isNullOrBlank() -> VisionCapabilityUi(
            label = "Visual projector to be activated.",
            detail = "Mmproj has been bound, please reload the model and then send the map.",
            ready = false
        )
        else -> VisionCapabilityUi(
            label = "Local figure is not enabled",
            detail = "Pure text models are not visible. Use MNN multi-modular packages or bindings to match mmproj.",
            ready = false
        )
    }
}

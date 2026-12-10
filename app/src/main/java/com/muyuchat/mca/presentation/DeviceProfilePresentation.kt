package com.muyuchat.mca.presentation

import com.muyuchat.core.deviceprofile.AccelerationCapabilityStatus
import com.muyuchat.core.deviceprofile.DeviceProfile

/**
 * Turns a device profile into the sentences the UI shows about acceleration.
 *
 * Moved here verbatim from MainActivity during P2, whose mapping functions now live in this
 * package. The move is the whole change: no sentence, condition, order or label was edited.
 *
 * The text these produce is the app's answer to "what will this device do", and it is the
 * place where the admission policy is visible in words. Note what every branch says: an entry
 * is never described as closed. "入口不封禁", "入口仍开放", "入口保持可见",
 * "下载后可直接加载验证" -- a missing or unmatched runtime is reported as something to try and
 * verify, never as a refusal. That is the hard rule in AGENTS.md, and it is worth being able to
 * read it in one place rather than inside a 2236-line activity.
 *
 * deviceImageTierKey is a key rather than a sentence: it selects which image package to
 * suggest, and is advisory. It does not gate anything.
 */
internal fun DeviceProfile.deviceAccelerationSummary(): String {
    val acceleration = accelerationProfile
    val runtime = if (acceleration.qnnRuntime.usableForSmoke) {
        "QNN runtime ready"
    } else if (acceleration.qnnRuntime.transportDependencyBlocked) {
        "NPU operating environment restricted"
    } else if (acceleration.qnnRuntime.ready) {
        "QNN runtime detection failed"
    } else {
        "QNN runtime to pack"
    }
    return "${acceleration.snapdragonTier.label} · ${acceleration.localChat.label} · $runtime"
}

internal fun DeviceProfile.deviceImagePolicy(): String {
    val acceleration = accelerationProfile
    val image = acceleration.localImage
    val runtimeText = when {
        acceleration.qnnRuntime.ready && !acceleration.qnnRuntime.exactArchMatch ->
            "Found HTP V ${acceleration.qnnRuntime.htpArchVersion} Runtime, but equipment requires HTP V ${acceleration.qnnRuntime.preferredHtpArchVersion} ;does not mark it as NPU available."
        else -> when (image.status) {
            AccelerationCapabilityStatus.EXPERIMENTAL_READY ->
                "The QNN living map running package is ready; success is based on actual implementation results of the current model."
            AccelerationCapabilityStatus.DEVICE_CAPABLE_RUNTIME_MISSING ->
                "QNN biographs need to match runtime and model files; downloading can be directly loaded for validation."
            AccelerationCapabilityStatus.DEVICE_CAPABLE_RUNTIME_UNVERIFIED ->
                "QNN runtime file found; direct attempt can be made that the result of the original load with graph smoke will be shown as it is."
            AccelerationCapabilityStatus.DEVICE_CAPABLE_RUNTIME_LOAD_FAILED ->
                "QNN runtime primary load detection failed; access is not closed and the package can be repaired for another direct attempt."
            AccelerationCapabilityStatus.DEVICE_CAPABLE_HTP_TRANSPORT_BLOCKED ->
                "Equipment communications are dependent on current limitations; the QNN vital map entrance remains visible and reports on the true graph implementation results."
            AccelerationCapabilityStatus.READY ->
                "The current stable path is stable-diffusion.cpp / MNN CPU, NPU biographies are not promoted as enabled."
            AccelerationCapabilityStatus.UNSUPPORTED ->
                "No known QNN capability files have been identified; the portal remains open and the CPU compatible living maps are maintained by default."
        }
    }
    val visionText = when {
        acceleration.qnnRuntime.ready && !acceleration.qnnRuntime.exactArchMatch ->
            "The QNN HTP V ${acceleration.qnnRuntime.htpArchVersion} that was identified does not match the equipment requirements for HTP V Z${acceleration.qnnRuntime.preferredHtpArchVersion}Z; please install the corresponding runtime."
        else -> when (acceleration.localVision.status) {
            AccelerationCapabilityStatus.EXPERIMENTAL_READY ->
                "Local mapping can use the LiteRT-LM/QNN NPU package; the results are based on actual models."
            AccelerationCapabilityStatus.DEVICE_CAPABLE_RUNTIME_MISSING ->
                "Local graphics need to match LiteRT-LM/ QNN runtime and model files; downloading can be directly loaded for validation."
            AccelerationCapabilityStatus.DEVICE_CAPABLE_RUNTIME_UNVERIFIED ->
                "Local mapping found QNN runtime files; entrance is open and is based on real NPU smoke."
            AccelerationCapabilityStatus.DEVICE_CAPABLE_RUNTIME_LOAD_FAILED ->
                "Local mapping QNN runtime primary load detection failed; access is not closed and can be retested after repairing the package."
            AccelerationCapabilityStatus.DEVICE_CAPABLE_HTP_TRANSPORT_BLOCKED ->
                "Limited reliance on local mapping equipment for communications; access remained open and reported on real NPU implementation results."
            AccelerationCapabilityStatus.READY ->
                "Local figure uses the GGUF mmploj / MNN compatible path."
            AccelerationCapabilityStatus.UNSUPPORTED ->
                "No known NPU files have been identified; the local mapping entrance remains open."
        }
    }
    return "$visionText $runtimeText"
}

internal fun DeviceProfile.deviceImageTierKey(): String {
    val acceleration = accelerationProfile
    return when {
        acceleration.qnnRuntime.usableForSmoke && acceleration.sdxlNpuCandidate -> "qnn_sdxl_ready"
        acceleration.qnnRuntime.usableForSmoke && acceleration.stableDiffusion15NpuCandidate -> "qnn_sd15_ready"
        acceleration.sdxlNpuCandidate -> "qnn_sdxl_candidate"
        acceleration.stableDiffusion15NpuCandidate -> "qnn_sd15_candidate"
        else -> "cpu"
    }
}

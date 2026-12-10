package com.muyuchat.core.deviceprofile

import com.muyuchat.core.telemetry.SocFamily
import com.muyuchat.core.telemetry.SocInfo
import java.util.Locale

object DeviceAccelerationAnalyzer {
    fun assess(
        soc: SocInfo,
        totalRamBytes: Long,
        qnnRuntime: QnnRuntimeStatus = QnnRuntimeStatus.Missing
    ): DeviceAccelerationProfile {
        val isSnapdragon = soc.family == SocFamily.Snapdragon
        val code = normalizeChipsetCode("${soc.manufacturer} ${soc.model}")
        val tier = if (isSnapdragon) snapdragonTierFor(code) else SnapdragonAccelerationTier.NONE
        val htp = qnnHtpGenerationFor(tier)
        // The exact Snapdragon tier is a recommendation and transport hint,
        // never an admission list. A non-Snapdragon/unknown family keeps any
        // coherent QNN runtime that was actually discovered and may proceed to
        // native load/graph smoke; the candidate flags below remain advisory.
        val sd15Candidate = isSnapdragon
        val sdxlCandidate = isSnapdragon
        val runtimeStatus = when {
            !qnnRuntime.ready -> AccelerationCapabilityStatus.DEVICE_CAPABLE_RUNTIME_MISSING
            !qnnRuntime.exactArchMatch -> AccelerationCapabilityStatus.DEVICE_CAPABLE_RUNTIME_UNVERIFIED
            qnnRuntime.probeState == QnnRuntimeProbeState.LOAD_FAILED ->
                AccelerationCapabilityStatus.DEVICE_CAPABLE_RUNTIME_LOAD_FAILED
            !qnnRuntime.loadable -> AccelerationCapabilityStatus.DEVICE_CAPABLE_RUNTIME_UNVERIFIED
            qnnRuntime.transportDependencyBlocked ->
                AccelerationCapabilityStatus.DEVICE_CAPABLE_HTP_TRANSPORT_BLOCKED
            else -> AccelerationCapabilityStatus.EXPERIMENTAL_READY
        }

        return DeviceAccelerationProfile(
            snapdragonTier = tier,
            chipsetCode = code,
            qnnHtpGeneration = htp,
            qnnRuntime = qnnRuntime,
            localChat = AccelerationCapability(
                label = "MNN CPU + GGUF compatibility",
                backend = "mnn_cpu,llama.cpp",
                status = AccelerationCapabilityStatus.READY,
                reason = "MNN CPU is the primary backend for local chat, with GGUF available for compatibility."
            ),
            localVision = AccelerationCapability(
                label = if (isSnapdragon) "Experimental LiteRT-LM / QNN vision" else "Experimental QNN / NPU vision",
                backend = "litert_qualcomm_npu,qnn_htp",
                status = runtimeStatus,
                reason = when {
                    !qnnRuntime.ready ->
                        "QNN vision is enabled. Compatibility is determined by running the model with the complete runtime and model bundle."
                    !qnnRuntime.exactArchMatch ->
                        "Found QNN HTP V${qnnRuntime.htpArchVersion}, but this device requires V${qnnRuntime.preferredHtpArchVersion}. The runtime is unavailable."
                    qnnRuntime.probeState == QnnRuntimeProbeState.LOAD_FAILED ->
                        "QNN runtime files were found, but native load probe failed: ${qnnRuntime.probeMessage}"
                    !qnnRuntime.loadable ->
                        "QNN runtime files were found, but native load probe has not passed yet."
                    qnnRuntime.transportDependencyBlocked ->
                        "The NPU runtime loads, but its device transport is blocked: ${qnnRuntime.cdspRpcMessage}"
                    else ->
                        "QNN vision is enabled. Compatibility depends on the model bundle's graph smoke test."
                },
                minRamGb = 8
            ),
            localImage = when {
                !qnnRuntime.ready -> AccelerationCapability(
                    label = if (sdxlCandidate) "SD 1.5 / SDXL image generation with QNN" else "SD 1.5 image generation with QNN",
                    backend = "qnn_htp",
                    status = AccelerationCapabilityStatus.DEVICE_CAPABLE_RUNTIME_MISSING,
                    reason = "This device is a candidate for QNN image generation. Enable it by verifying a complete image generation bundle and packaging the QNN runtime.",
                    minRamGb = if (sdxlCandidate) 12 else 8
                )
                qnnRuntime.probeState == QnnRuntimeProbeState.LOAD_FAILED -> AccelerationCapability(
                    label = if (sdxlCandidate) "SD1.5 / SDXL QNN image" else "SD1.5 QNN image",
                    backend = "qnn_htp",
                    status = AccelerationCapabilityStatus.DEVICE_CAPABLE_RUNTIME_LOAD_FAILED,
                    reason = "QNN runtime files were found, but native load probe failed: ${qnnRuntime.probeMessage}",
                    minRamGb = if (sdxlCandidate) 12 else 8
                )
                !qnnRuntime.exactArchMatch -> AccelerationCapability(
                    label = if (sdxlCandidate) "SD1.5 / SDXL QNN image" else "SD1.5 QNN image",
                    backend = "qnn_htp",
                    status = AccelerationCapabilityStatus.DEVICE_CAPABLE_RUNTIME_UNVERIFIED,
                    reason = "Found the HTP V${qnnRuntime.htpArchVersion} runtime, but this device requires V${qnnRuntime.preferredHtpArchVersion}. Install the matching QNN/HTP bundle and retry.",
                    minRamGb = if (sdxlCandidate) 12 else 8
                )
                !qnnRuntime.loadable -> AccelerationCapability(
                    label = if (sdxlCandidate) "SD1.5 / SDXL QNN image" else "SD1.5 QNN image",
                    backend = "qnn_htp",
                    status = AccelerationCapabilityStatus.DEVICE_CAPABLE_RUNTIME_UNVERIFIED,
                    reason = "QNN runtime files were found, but native load probe has not passed yet.",
                    minRamGb = if (sdxlCandidate) 12 else 8
                )
                qnnRuntime.transportDependencyBlocked -> AccelerationCapability(
                    label = if (sdxlCandidate) "SD1.5 / SDXL QNN image" else "SD1.5 QNN image",
                    backend = "qnn_htp",
                    status = AccelerationCapabilityStatus.DEVICE_CAPABLE_HTP_TRANSPORT_BLOCKED,
                    reason = "The NPU runtime loads, but its device transport is blocked: ${qnnRuntime.cdspRpcMessage}",
                    minRamGb = if (sdxlCandidate) 12 else 8
                )
                else -> AccelerationCapability(
                    label = if (sdxlCandidate) "SD 1.5 / SDXL image generation with QNN" else "SD 1.5 image generation with QNN",
                    backend = "qnn_htp",
                    status = AccelerationCapabilityStatus.EXPERIMENTAL_READY,
                    reason = "QNN image generation is enabled. Compatibility depends on the current model bundle's one-step graph smoke test.",
                    minRamGb = if (sdxlCandidate) 12 else 8
                )
            },
            stableDiffusion15NpuCandidate = sd15Candidate,
            sdxlNpuCandidate = sdxlCandidate,
            notes = buildList {
                if (code.isNotBlank()) add("SoC: ${publicChipsetDisplayName(code, SocFamily.Snapdragon)}")
                if (htp.isNotBlank()) add("NPU：${publicChipsetDisplayName(code, SocFamily.Snapdragon)}")
                if (!isSnapdragon) add("The device family informs recommendations. With a complete QNN runtime, the native graph smoke test determines compatibility.")
                if (!qnnRuntime.ready) add("QNN runtime is not packaged yet; do not claim active NPU execution.")
                if (qnnRuntime.ready && !qnnRuntime.loadable) add("QNN runtime is not load-verified yet; do not enter NPU smoke.")
                if (qnnRuntime.transportDependencyBlocked) add("Snapdragon NPU device transport is blocked; keep the entry visible and report the real graph smoke result.")
                if (qnnRuntime.ready && !qnnRuntime.exactArchMatch) {
                    add("QNN HTP V${qnnRuntime.htpArchVersion} does not match the device-required HTP V${qnnRuntime.preferredHtpArchVersion}; do not advertise NPU execution.")
                }
            }
        )
    }

    fun normalizeChipsetCode(value: String): String {
        val upper = value.uppercase(Locale.US)
        return Regex("""\b(SM|QCS|QCM|SDM|MSM)\d{3,4}P?\b""")
            .find(upper)
            ?.value
            .orEmpty()
    }

    /**
     * Converts Qualcomm internal part numbers into the product names shown in the UI.
     * The raw code remains the compatibility key for QNN assets and must not be used
     * as a user-facing device name.
     */
    fun userFacingChipsetName(chipsetCode: String): String? {
        val upper = chipsetCode.trim().uppercase(Locale.US)
        val normalized = normalizeChipsetCode(upper).ifBlank { upper }
        return when (normalized) {
            "SM6115" -> "Snapdragon 662"
            "SM6125" -> "Snapdragon 665"
            "SM6225" -> "Snapdragon 680"
            "SM6375" -> "Snapdragon 695"
            "SM6450" -> "Snapdragon 6 Gen 1"
            "SM6475" -> "Snapdragon 6 Gen 3"
            "SM7325" -> "Snapdragon 778G"
            "SM7350" -> "Snapdragon 780G"
            "SM7435" -> "Snapdragon 7s Gen 2"
            "SM7450" -> "Snapdragon 7 Gen 1"
            "SM7475" -> "Snapdragon 7+ Gen 2"
            "SM7550" -> "Snapdragon 7 Gen 3"
            "SM7635" -> "Snapdragon 7s Gen 3"
            "SM7675" -> "Snapdragon 7+ Gen 3"
            "SM7750" -> "Snapdragon 7 Gen 4"
            "SM8150" -> "Snapdragon 855"
            "SM8250" -> "Snapdragon 865"
            "SM8350" -> "Snapdragon 888"
            "SM8450" -> "Snapdragon 8 Gen 1"
            "SM8475" -> "Snapdragon 8+ Gen 1"
            "SM8550", "SM8550P", "QCS8550", "QCM8550" -> "Snapdragon 8 Gen 2"
            "SM8635" -> "Snapdragon 8s Gen 3"
            "SM8650", "SM8650P" -> "Snapdragon 8 Gen 3"
            "SM8735" -> "Snapdragon 8s Gen 4"
            "SM8750", "SM8750P" -> "Snapdragon 8 Elite"
            "SM8850", "SM8850P" -> "Snapdragon 8 Elite Gen 5"
            else -> if (normalized.matches(Regex("""(SM|QCS|QCM|SDM|MSM)\d{3,4}P?"""))) {
                "Snapdragon chip"
            } else {
                null
            }
        }
    }

    /**
     * The only chipset formatter intended for user-visible surfaces. Internal
     * part numbers remain available in [DeviceAccelerationProfile.chipsetCode]
     * for compatibility matching and diagnostics, but never pass through here.
     */
    fun publicChipsetDisplayName(
        chipsetIdentity: String,
        family: SocFamily? = null
    ): String {
        userFacingChipsetName(chipsetIdentity)?.let { return it }

        val upper = chipsetIdentity.trim().uppercase(Locale.US)
        val mediatekCode = Regex("""\bMT\d{4}[A-Z]?\b""")
            .find(upper)
            ?.value
            ?.take(6)
            .orEmpty()
        val mediatekName = when (mediatekCode) {
            "MT6878" -> "Dimensity 7300 series"
            "MT6879" -> "Dimensity 7400 series"
            "MT6893" -> "Dimensity 1100 / 1200 series"
            "MT6895" -> "Dimensity 8000 series"
            "MT6896" -> "Dimensity 8200"
            "MT6897" -> "Dimensity 8300 series"
            "MT6899" -> "Dimensity 8400 series"
            "MT6983" -> "Dimensity 9000 series"
            "MT6985" -> "Dimensity 9200 series"
            "MT6989" -> "Dimensity 9300 series"
            "MT6991" -> "Dimensity 9400 series"
            "MT6993" -> "Dimensity 9500 series"
            else -> null
        }
        if (mediatekName != null) return mediatekName
        if (mediatekCode.isNotBlank()) return "Unknown chip"

        val raw = chipsetIdentity.trim()
        if (raw.isBlank() || raw.equals("unknown", ignoreCase = true)) {
            return if (family == SocFamily.Snapdragon) "Snapdragon chip" else "Unknown chip"
        }
        val localizedPublicName = raw
            .replace(Regex("(?i)qualcomm\\s*"), "")
            .replace(Regex("(?i)snapdragon|骁龙"), "Snapdragon")
            .replace(Regex("(?i)mediatek\\s*"), "")
            .replace(Regex("(?i)dimensity|天玑"), "Dimensity")
            .replace(Regex("(?i)kirin|麒麟"), "Kirin")
            .replace(Regex("\\s+"), " ")
            .trim()
        val containsKnownPublicBrand = listOf("Snapdragon", "Dimensity", "Exynos", "Tensor", "Kirin")
            .any { localizedPublicName.contains(it, ignoreCase = true) }
        return when {
            containsKnownPublicBrand -> localizedPublicName
            family == SocFamily.Snapdragon -> "Snapdragon chip"
            else -> "Unknown chip"
        }
    }

    fun userFacingQnnSocModelName(socModel: Int): String =
        publicChipsetDisplayName(qnnSocModelName(socModel), SocFamily.Snapdragon)

    fun snapdragonTierFor(chipsetCode: String): SnapdragonAccelerationTier {
        val normalized = chipsetCode.trim().uppercase(Locale.US)
        val numericSocModel = normalized.toIntOrNull()
        return when {
            numericSocModel == 87 -> SnapdragonAccelerationTier.SNAPDRAGON_8_ELITE_GEN5
            numericSocModel == 69 -> SnapdragonAccelerationTier.SNAPDRAGON_8_ELITE
            numericSocModel == 85 -> SnapdragonAccelerationTier.SNAPDRAGON_8S_GEN4
            numericSocModel == 57 || numericSocModel == 68 -> SnapdragonAccelerationTier.SNAPDRAGON_8_GEN3
            numericSocModel == 43 || numericSocModel == 66 -> SnapdragonAccelerationTier.SNAPDRAGON_8_GEN2
            numericSocModel == 30 -> SnapdragonAccelerationTier.SNAPDRAGON_888
            numericSocModel == 42 || numericSocModel == 36 -> SnapdragonAccelerationTier.SNAPDRAGON_8_GEN1
            else -> when (normalized) {
            "SM8850", "SM8850P" -> SnapdragonAccelerationTier.SNAPDRAGON_8_ELITE_GEN5
            "SM8750", "SM8750P" -> SnapdragonAccelerationTier.SNAPDRAGON_8_ELITE
            "SM8735" -> SnapdragonAccelerationTier.SNAPDRAGON_8S_GEN4
            "SM8650", "SM8650P", "SM8635" -> SnapdragonAccelerationTier.SNAPDRAGON_8_GEN3
            "SM8550", "SM8550P", "QCS8550", "QCM8550" -> SnapdragonAccelerationTier.SNAPDRAGON_8_GEN2
            "SM8350" -> SnapdragonAccelerationTier.SNAPDRAGON_888
            "SM8475", "SM8450" -> SnapdragonAccelerationTier.SNAPDRAGON_8_GEN1
            "" -> SnapdragonAccelerationTier.SNAPDRAGON_OTHER
            else -> SnapdragonAccelerationTier.SNAPDRAGON_OTHER
            }
        }
    }

    fun expectedQnnSocModelForChipsetCode(chipsetCode: String): Int? {
        val normalized = chipsetCode.trim().uppercase(Locale.US)
        val numericSocModel = normalized.toIntOrNull()
        return when {
            numericSocModel?.let { it in setOf(30, 36, 42, 43, 57, 66, 68, 69, 85, 87) } == true ->
                numericSocModel
            else -> when (normalized) {
            "SM8850", "SM8850P" -> 87
            "SM8750", "SM8750P" -> 69
            "SM8735" -> 85
            "SM8650", "SM8650P" -> 57
            "SM8635" -> 68
            "SM8550", "SM8550P" -> 43
            "QCS8550", "QCM8550" -> 66
            "SM8475" -> 42
            "SM8450" -> 36
            else -> null
            }
        }
    }

    /** Exact HTP profile required by the public Snapdragon part number. */
    fun expectedQnnHtpArchVersionForChipsetCode(chipsetCode: String): Int? =
        QnnRuntimeProfileSelector.htpArchVersionForChipsetCode(chipsetCode)

    fun qnnSocModelName(socModel: Int): String =
        when (socModel) {
            87 -> "SM8850"
            85 -> "SM8735"
            69 -> "SM8750"
            68 -> "SM8635"
            66 -> "QCS8550"
            57 -> "SM8650"
            43 -> "SM8550"
            42 -> "SM8475"
            36 -> "SM8450"
            else -> "socModel=$socModel"
        }

    private fun qnnHtpGenerationFor(tier: SnapdragonAccelerationTier): String =
        when (tier) {
            SnapdragonAccelerationTier.SNAPDRAGON_8_ELITE_GEN5 -> "HTP v81 class"
            SnapdragonAccelerationTier.SNAPDRAGON_8_ELITE -> "HTP v79 class"
            SnapdragonAccelerationTier.SNAPDRAGON_8S_GEN4 -> "HTP v79 class"
            SnapdragonAccelerationTier.SNAPDRAGON_8_GEN3 -> "HTP v75 class"
            SnapdragonAccelerationTier.SNAPDRAGON_8_GEN2 -> "HTP v73 class"
            SnapdragonAccelerationTier.SNAPDRAGON_8_GEN1 -> "HTP v69 class"
            SnapdragonAccelerationTier.SNAPDRAGON_888 -> "HTP v68 class"
            else -> ""
        }

    private const val GB = 1024L * 1024L * 1024L
}

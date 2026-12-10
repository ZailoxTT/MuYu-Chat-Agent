package com.muyuchat.core.download

import java.util.Locale

enum class ModelScopeRecommendedKind {
    CHAT,
    VISION,
    IMAGE
}

enum class LocalImageEngineTier(val label: String) {
    QUICK("Offline baseline"),
    STANDARD("Photorealistic baseline"),
    COMPACT_QUALITY("Image quality first"),
    LARGE_QUALITY("High-end alternative"),
    HEAVY_EXPERIMENTAL("State-of-the-art image quality")
}

enum class ModelScopeRecommendedGroup(val label: String) {
    LIGHT_CHAT("Lightweight chat"),
    MAIN_CHAT("General-purpose chat"),
    QUALITY_CHAT("High-quality chat"),
    LOCAL_VISION("Local image understanding"),
    LOCAL_IMAGE("Local image generation")
}

enum class RecommendedModelStatus(val label: String) {
    /** Product-level acceptance exists for the capability advertised by the catalog card. */
    RECOMMENDED("Verified"),
    /** Downloadable candidate whose advertised text/vision/image scope is not fully accepted yet. */
    EXPERIMENTAL("Experimental"),
    /** Execution integration is incomplete; configured component packages may still be downloaded for testing. */
    PENDING_INTEGRATION("Integration pending"),
    /** The model package is not published as a compatible MCA bundle yet. */
    IN_DEVELOPMENT("Planned"),
    /** Tested below the recommendation bar; it must not become a managed default. */
    NOT_RECOMMENDED("Experimental")
}

enum class RecommendedModelDownloadPolicy {
    /** CPU and other portable packages can be downloaded on every device. */
    ALL_DEVICES,
    /** Listed chipset codes are recommendation hints only; unmatched devices keep the download action. */
    LISTED_CHIPSETS,
    /** Snapdragon detection ranks QNN packages; unknown and non-matching devices remain downloadable. */
    ANY_SNAPDRAGON
}

enum class RecommendedModelSection {
    CPU_CHAT,
    NPU_CHAT,
    CPU_IMAGE,
    GPU_IMAGE,
    NPU_IMAGE
}

data class ModelScopeRecommendedModel(
    val id: String,
    val title: String,
    val repoId: String,
    val revision: String = "master",
    val description: String,
    val recommendedFileName: String,
    val parameterScale: String,
    val quant: String,
    val minRamGb: Int,
    val tags: List<String> = emptyList(),
    val priority: Int = 0,
    val kind: ModelScopeRecommendedKind = ModelScopeRecommendedKind.CHAT,
    val status: RecommendedModelStatus = RecommendedModelStatus.RECOMMENDED,
    val visibleInRecommendations: Boolean = true,
    val supportedChipsetCodes: Set<String> = emptySet(),
    /**
     * ABI requirements for a bundled native runtime.  This is advisory at
     * download time: an unmatched device keeps the download/import path, but
     * the recommendation card must explain that the APK cannot execute the
     * package on that ABI.
     */
    val requiredAbis: Set<String> = emptySet(),
    val downloadPolicy: RecommendedModelDownloadPolicy = RecommendedModelDownloadPolicy.LISTED_CHIPSETS,
    val group: ModelScopeRecommendedGroup = when (kind) {
        ModelScopeRecommendedKind.CHAT -> ModelScopeRecommendedGroup.MAIN_CHAT
        ModelScopeRecommendedKind.VISION -> ModelScopeRecommendedGroup.LOCAL_VISION
        ModelScopeRecommendedKind.IMAGE -> ModelScopeRecommendedGroup.LOCAL_IMAGE
    },
    val provider: ModelRepositoryProvider = ModelRepositoryProvider.MODELSCOPE,
    val downloadable: Boolean = true,
    val downloadBlockReason: String? = null,
    /** The card leads to the local bundle importer instead of a managed download. */
    val manualImportRequired: Boolean = false,
    val chatRuntime: RecommendedChatRuntime = RecommendedChatRuntime.GGUF,
    val computeBackend: RecommendedComputeBackend = RecommendedComputeBackend.CPU,
    val mnnModelBundle: MnnModelBundleSpec? = null,
    val localImageEngineTier: LocalImageEngineTier? = null,
    val imageEngineBundle: ImageEngineBundleSpec? = null,
    /** A pinned v4 bundle ZIP published outside the app; the app downloads it after the license gate. */
    val remoteImageBundle: ImageEngineRemoteBundleSpec? = null,
    /** Typed route for an image package that is visible while its executable bundle is still in development. */
    val plannedImageAccelerator: ImageEngineAccelerator? = null,
    val visionModelBundle: VisionModelBundleSpec? = null
) {
    init {
        if (kind == ModelScopeRecommendedKind.IMAGE) {
            val bundle = imageEngineBundle
            val remote = remoteImageBundle
            if (bundle == null && remote == null) {
                require(
                    plannedImageAccelerator != null && !downloadable &&
                        (status == RecommendedModelStatus.IN_DEVELOPMENT || manualImportRequired)
                ) {
                    "Image recommendations without a bundle must be explicitly marked in development " +
                        "or manual-import and unavailable."
                }
            } else if (remote != null) {
                require(bundle == null) {
                    "Image recommendations cannot declare a managed component bundle and a remote ZIP together."
                }
                require(downloadable) {
                    "Remote image bundles must be downloadable."
                }
                require(!manualImportRequired) {
                    "Remote image bundles cannot also require manual import."
                }
                require(plannedImageAccelerator != null) {
                    "Remote image bundles must declare their accelerator."
                }
                require(remote.recommendationId == id) {
                    "Image recommendation and remote bundle identities must match."
                }
            } else {
                require(!manualImportRequired) {
                    "Managed image bundles cannot also require manual import."
                }
                require(plannedImageAccelerator == null) {
                    "Executable image recommendations cannot also declare a planned accelerator."
                }
                require(bundle!!.recommendationId == id) {
                    "Image recommendation and bundle identities must match."
                }
                require(bundle.executionProfile != null ||
                    bundle.runtime == ImageEngineBundleRuntime.MEDIATEK_NEURON
                ) {
                    "Image recommendations require an execution profile or a runtime-specific typed contract."
                }
                val expected = recommendedFileName.trim().replace('\\', '/').substringAfterLast('/')
                val diffusionComponents = bundle.requiredComponents.filter {
                    it.role == ImageEngineBundleComponentRole.DIFFUSION
                }
                val primaryMatches = diffusionComponents.filter { component ->
                    sequenceOf(component.fileName, component.relativePath)
                        .map { it.trim().replace('\\', '/').substringAfterLast('/') }
                        .any { it.equals(expected, ignoreCase = true) }
                }
                require(primaryMatches.size == 1) {
                    "Image recommendation $id must bind its recommended file to exactly one diffusion main component."
                }
                require(diffusionComponents.firstOrNull() == primaryMatches.single()) {
                    "Image recommendation $id must place its declared diffusion main component first."
                }
            }
        } else {
            require(plannedImageAccelerator == null) {
                "Only image recommendations may declare a planned image accelerator."
            }
        }
    }

    val section: RecommendedModelSection
        get() = when {
            kind == ModelScopeRecommendedKind.IMAGE &&
                (imageEngineBundle?.accelerator ?: plannedImageAccelerator) in setOf(
                    ImageEngineAccelerator.QNN_HTP,
                    ImageEngineAccelerator.MEDIATEK_NPU
                ) -> RecommendedModelSection.NPU_IMAGE
            kind == ModelScopeRecommendedKind.IMAGE &&
                imageEngineBundle?.accelerator == ImageEngineAccelerator.OPENCL_GPU -> RecommendedModelSection.GPU_IMAGE
            kind == ModelScopeRecommendedKind.IMAGE -> RecommendedModelSection.CPU_IMAGE
            computeBackend == RecommendedComputeBackend.NPU ||
                chatRuntime == RecommendedChatRuntime.GENIEX_QAIRT ||
                visionModelBundle?.accelerator == VisionModelAccelerator.QNN_HTP -> RecommendedModelSection.NPU_CHAT
            else -> RecommendedModelSection.CPU_CHAT
        }

    val modelPageUrl: String
        get() = when (provider) {
            ModelRepositoryProvider.MODELSCOPE -> modelScopeModelPageUrl(repoId)
            ModelRepositoryProvider.HUGGING_FACE -> huggingFaceModelPageUrl(repoId)
        }
}

/**
 * Download access is deliberately separate from the device-fit hint shown in
 * the UI. RAM and chipset matching are advisory only: hardware discovery may
 * recommend a better package, but an unknown or unmatched device must never
 * lose the download/import/load/run path. Integration state is displayed
 * separately: a fully configured component package may be downloaded for
 * user testing even while its execution path is still marked pending.
 */
data class RecommendedModelDownloadEligibility(
    val chipsetMatched: Boolean,
    val canDownload: Boolean,
    val blockedReason: String? = null
)

fun ModelScopeRecommendedModel.downloadEligibilityFor(
    deviceChipsetCode: String,
    deviceIsSnapdragon: Boolean = false
): RecommendedModelDownloadEligibility {
    val normalizedDevice = deviceChipsetCode.trim().uppercase(Locale.ROOT)
    val chipsetMatched = when (downloadPolicy) {
        RecommendedModelDownloadPolicy.ALL_DEVICES -> true
        RecommendedModelDownloadPolicy.LISTED_CHIPSETS -> supportedChipsetCodes.isEmpty() ||
            (normalizedDevice.isNotEmpty() && supportedChipsetCodes.any {
                it.trim().uppercase(Locale.ROOT) == normalizedDevice
            })
        RecommendedModelDownloadPolicy.ANY_SNAPDRAGON ->
            deviceIsSnapdragon || normalizedDevice.isSnapdragonChipsetCode()
    }
    if (!downloadable) {
        return RecommendedModelDownloadEligibility(
            chipsetMatched = chipsetMatched,
            canDownload = false,
            blockedReason = downloadBlockReason ?: "This model is currently unavailable for download."
        )
    }
    return RecommendedModelDownloadEligibility(
        chipsetMatched = chipsetMatched,
        canDownload = true
    )
}

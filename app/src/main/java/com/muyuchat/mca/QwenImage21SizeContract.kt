package com.muyuchat.mca

/**
 * Size facts for the pinned MCA Qwen-Image-2.1 MNN bundle.
 *
 * The upstream 7B model documents 2K-class sizes.  The Android MNN port used
 * by MCA is a different, memory-bounded conversion: its VAE is dynamic and
 * accepts dimensions aligned to 32 pixels. The three pixel-budget tiers below
 * are UI recommendations, not evidence of execution on this device.
 */
internal object QwenImage21SizeContract {
    /** Native MNN shape rule observed in the pinned qwen-image21 runtime. */
    const val NATIVE_MIN_DIMENSION: Int = 256
    const val NATIVE_DIMENSION_MULTIPLE: Int = 32
    const val DEFAULT_WIDTH: Int = 512
    const val DEFAULT_HEIGHT: Int = 512
    // Compatibility aliases for callers that only need the default canvas.
    const val BUNDLE_WIDTH: Int = DEFAULT_WIDTH
    const val BUNDLE_HEIGHT: Int = DEFAULT_HEIGHT

    val RECOMMENDED_SIZES: List<Pair<Int, Int>> = listOf(
        // Standard (~512², highest detail)
        512 to 512, 576 to 448, 448 to 576, 640 to 416, 416 to 640,
        672 to 384, 384 to 672,
        // Fast (~384²)
        384 to 384, 448 to 320, 320 to 448, 480 to 320, 320 to 480,
        512 to 288, 288 to 512,
        // Tiny (~320²)
        320 to 320, 384 to 288, 288 to 384, 384 to 256, 256 to 384,
        416 to 256, 256 to 416
    )

    // Source-compatible alias for the existing preset picker.
    val SUPPORTED_SIZES: List<Pair<Int, Int>> = RECOMMENDED_SIZES

    val RECOMMENDED_SIZE_TIERS: Map<String, List<Pair<Int, Int>>> = linkedMapOf(
        "Standard" to RECOMMENDED_SIZES.take(7),
        "Fast" to RECOMMENDED_SIZES.slice(7 until 14),
        "Tiny" to RECOMMENDED_SIZES.drop(14)
    )

    val RECOMMENDED_SIZE_TIERS_LABEL: String = RECOMMENDED_SIZE_TIERS.entries.joinToString("；") { (tier, sizes) ->
        "$tier：${sizes.joinToString("、") { "${it.first}×${it.second}" }}"
    }

    /** Native shape admission, independent of preset or verification evidence. */
    fun isSupported(width: Int, height: Int): Boolean = isNativeShape(width, height)

    fun isRecommendedPreset(width: Int, height: Int): Boolean =
        width to height in RECOMMENDED_SIZES

    /**
     * Native setImageSize rounds down unaligned dimensions. Reject those inputs
     * before native so the generated PNG cannot silently differ from the request.
     * This shape check makes no execution or memory guarantee.
     */
    fun isNativeShape(width: Int, height: Int): Boolean =
        width >= NATIVE_MIN_DIMENSION &&
            height >= NATIVE_MIN_DIMENSION &&
            width % NATIVE_DIMENSION_MULTIPLE == 0 &&
            height % NATIVE_DIMENSION_MULTIPLE == 0 &&
            width.toLong() * height.toLong() <= MAX_ANDROID_BUNDLE_PIXELS

    // Keep pixel products representable in native Int-sized tensor dimensions.
    private const val MAX_ANDROID_BUNDLE_PIXELS = Int.MAX_VALUE.toLong()

    val SUPPORTED_SIZES_LABEL: String = RECOMMENDED_SIZES.joinToString("、") {
        "${it.first}×${it.second}"
    }

    const val MNN_SIZE_LINE: String =
        "The MNN primary shape rule is a multiple of width at least 256 and 32; the following seven ratios x 3 and a total of 21 dimensions (Standard/Fast/Tiny) are recommended presets. Practical enforceability is determined by the results of the current model and equipment generation."

    /** Official upstream example sizes; they require a separate high-resolution export. */
    val OFFICIAL_EXAMPLE_SIZES: List<Pair<Int, Int>> = listOf(
        2048 to 2048,
        2400 to 1792,
        1792 to 2400,
        2528 to 1696,
        1696 to 2528,
        2752 to 1536,
        1536 to 2752,
    )

    val OFFICIAL_EXAMPLE_SIZES_LABEL: String = OFFICIAL_EXAMPLE_SIZES.joinToString("、") {
        "${it.first}×${it.second}"
    }

    val RECOMMENDATION_SIZE_LINE: String =
        "${MNN_SIZE_LINE} ${RECOMMENDED_SIZE_TIERS_LABEL} ; the official original model also supports the 2K illustrative dimensions ( ${OFFICIAL_EXAMPLE_SIZES_LABEL} ），" +
            "These high resolution dimensions need to be exported for specific purposes, and the current Android MNN package does not claim support."

    fun unsupportedSizeMessage(width: Int, height: Int): String =
        "${width} × ${height} Not in line with the current Qwen-Image-2.1 MNN shape rule: width at least ${NATIVE_MIN_DIMENSION} And both. ${NATIVE_DIMENSION_MULTIPLE}, the total pixels do not exceed ${MAX_ANDROID_BUNDLE_PIXELS} 。" +
            "Optionally recommend presets: ${SUPPORTED_SIZES_LABEL} 。" +
            "The 2K example of the official original model (${OFFICIAL_EXAMPLE_SIZES_LABEL}) requires another high-resolution running package."
}

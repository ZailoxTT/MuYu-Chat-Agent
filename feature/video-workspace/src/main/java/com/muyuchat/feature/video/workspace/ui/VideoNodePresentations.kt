package com.muyuchat.feature.video.workspace.ui

import com.muyuchat.core.video.contract.VideoNode
import com.muyuchat.core.video.contract.VideoNodeTypeId
import com.muyuchat.core.video.contract.VideoNodeValue

/**
 * Presentation mapping for draft nodes: stable Chinese labels, one-line parameter summaries and
 * the editor-facing field metadata used by the parameter sheet. Pure display projection — no
 * behavior, no validation (that lives in the shared contract).
 */
object VideoNodePresentations {

    fun labelOf(typeId: String): String = when (VideoNodeTypeId.fromTypeId(typeId)) {
        VideoNodeTypeId.INPUT_TEXT -> "Text input"
        VideoNodeTypeId.INPUT_IMAGE -> "Image input"
        VideoNodeTypeId.WAN22_TI2V_5B_MODEL -> "Wan2.2 TI2V-5B model"
        VideoNodeTypeId.WAN_CONDITIONING -> "Conditional Build"
        VideoNodeTypeId.WAN_SAMPLER -> "Sampler"
        VideoNodeTypeId.WAN_DECODE -> "Decode video"
        VideoNodeTypeId.ENCODE_MP4 -> "Encode MP4"
        VideoNodeTypeId.SAVE_ASSET -> "Save video"
        null -> "Unknown node"
    }

    fun summaryOf(node: VideoNode): String {
        fun long(name: String): Long? = (node.params[name] as? VideoNodeValue.LongValue)?.value
        fun text(name: String): String? = (node.params[name] as? VideoNodeValue.TextValue)?.text
        return when (VideoNodeTypeId.fromTypeId(node.typeId)) {
            VideoNodeTypeId.INPUT_TEXT -> {
                val prompt = text("prompt").orEmpty()
                if (prompt.isEmpty()) "The hint is empty" else prompt
            }

            VideoNodeTypeId.INPUT_IMAGE -> {
                val ref = node.params["image"] as? VideoNodeValue.ImageAssetRefValue
                if (ref == null) "No pictures selected" else "Pictures ${ref.assetId.take(12)}"
            }

            VideoNodeTypeId.WAN22_TI2V_5B_MODEL -> {
                val model = node.params["manifest"] as? VideoNodeValue.ModelRefValue
                model?.modelId ?: "Unbound Model"
            }

            VideoNodeTypeId.WAN_CONDITIONING -> {
                val w = long("width") ?: 0L
                val h = long("height") ?: 0L
                val f = long("frames") ?: 0L
                "$w×$h · $f Frame"
            }

            VideoNodeTypeId.WAN_SAMPLER -> {
                val steps = long("steps") ?: 0L
                val sampler = text("sampler").orEmpty()
                "$sampler · $steps Step"
            }

            VideoNodeTypeId.WAN_DECODE -> "Wan2.2 VAE"

            VideoNodeTypeId.ENCODE_MP4 -> {
                val fps = long("fps") ?: 0L
                "H.264 · $fps fps"
            }

            VideoNodeTypeId.SAVE_ASSET -> "Publish to media library"

            null -> "Unsupported node: ${node.typeId}"
        }
    }

    /** Fixed reading order of the simplified chain (by node type). */
    val simplifiedChainOrder: List<VideoNodeTypeId> = listOf(
        VideoNodeTypeId.INPUT_TEXT,
        VideoNodeTypeId.INPUT_IMAGE,
        VideoNodeTypeId.WAN22_TI2V_5B_MODEL,
        VideoNodeTypeId.WAN_CONDITIONING,
        VideoNodeTypeId.WAN_SAMPLER,
        VideoNodeTypeId.WAN_DECODE,
        VideoNodeTypeId.ENCODE_MP4,
        VideoNodeTypeId.SAVE_ASSET,
    )

    /** Editor-friendly parameter fields per node type (sheet renders these). */
    data class FieldSpec(
        val name: String,
        val label: String,
        val kind: FieldKind,
        val required: Boolean,
        /** Optional value hints, e.g. allowed frame counts. */
        val hint: String? = null,
    )

    enum class FieldKind { PROMPT_TEXT, NEGATIVE_TEXT, LONG, DECIMAL, SAMPLER_NAME, SEED }

    fun fieldsOf(typeId: String): List<FieldSpec> = when (VideoNodeTypeId.fromTypeId(typeId)) {
        VideoNodeTypeId.INPUT_TEXT -> listOf(
            FieldSpec("prompt", "Prompt", FieldKind.PROMPT_TEXT, required = true),
            FieldSpec("negative_prompt", "Negative prompt", FieldKind.NEGATIVE_TEXT, required = false),
        )

        VideoNodeTypeId.INPUT_IMAGE -> listOf(
            FieldSpec("image", "Picture assets", FieldKind.LONG, required = true, hint = "Images are available after media selector access"),
        )

        VideoNodeTypeId.WAN22_TI2V_5B_MODEL -> listOf(
            FieldSpec("manifest", "List of models", FieldKind.SAMPLER_NAME, required = true, hint = "Fixed wan2.2-ti2v-5b"),
        )

        VideoNodeTypeId.WAN_CONDITIONING -> listOf(
            FieldSpec("width", "Width", FieldKind.LONG, required = true, hint = "Multiple of 32"),
            FieldSpec("height", "Height", FieldKind.LONG, required = true, hint = "Multiple of 32"),
            FieldSpec("frames", "Frames", FieldKind.LONG, required = true, hint = "4k+1 (5, 9, 13, …, 81, …)"),
            FieldSpec("seed", "Seeds", FieldKind.SEED, required = true, hint = "0 means random at submission"),
        )

        VideoNodeTypeId.WAN_SAMPLER -> listOf(
            FieldSpec("steps", "Steps", FieldKind.LONG, required = true),
            FieldSpec("sampler", "Sampler", FieldKind.SAMPLER_NAME, required = true, hint = "euler"),
            FieldSpec("guidance", "Lead coefficient", FieldKind.DECIMAL, required = true, hint = "Baseline reference 6.0"),
            FieldSpec("flow_shift", "Flow Offset", FieldKind.DECIMAL, required = true, hint = "Baseline reference 3.0"),
        )

        VideoNodeTypeId.ENCODE_MP4 -> listOf(
            FieldSpec("fps", "Frame Rate", FieldKind.LONG, required = true, hint = "Positive"),
        )

        VideoNodeTypeId.WAN_DECODE,
        VideoNodeTypeId.SAVE_ASSET,
        null,
        -> emptyList()
    }
}

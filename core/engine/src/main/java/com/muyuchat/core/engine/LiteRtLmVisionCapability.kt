package com.muyuchat.core.engine

import com.google.ai.edge.litertlm.Content as LiteRtContent
import com.google.ai.edge.litertlm.Contents as LiteRtContents
import java.io.File
import java.net.URI
import org.json.JSONArray
import org.json.JSONObject

/**
 * LiteRT-LM's Android Conversation API can carry images, but model artifacts
 * differ in whether they contain a visual encoder. This message is reserved
 * for cases where the loaded worker cannot accept an image transport at all;
 * a model-specific rejection is returned by the SDK at inference time.
 */
const val LITERT_LM_VISION_TRANSPORT_UNAVAILABLE_MESSAGE =
    "LiteRT-LM image input is unavailable. Reload the model. If the problem persists, try a vision-capable GGUF, MNN, or QNN model."

const val LITERT_LM_KNOWN_TEXT_ONLY_VISION_UNAVAILABLE_MESSAGE =
    "This LiteRT-LM bundle supports text only. Load a multimodal LiteRT-LM bundle with vision weights or a complete multimodal MNN or GGUF model."

const val LITERT_LM_VISION_COMPONENTS_UNAVAILABLE_MESSAGE =
    "This LiteRT-LM bundle did not report a usable vision component. Download the complete bundle with a vision encoder or switch to a complete multimodal MNN or GGUF model."

/**
 * A small number of published LiteRT bundles are known to have had their
 * vision weights removed. Keep this package fact explicit so MCA does not
 * send an image into a text-only native delegate. Unknown bundles still get
 * the normal runtime attempt; lack of validation alone is not a blocker.
 */
internal fun isKnownTextOnlyLiteRtModel(path: String?): Boolean {
    val fileName = path?.let { runCatching { File(it).name }.getOrNull() }
        ?.lowercase(java.util.Locale.ROOT)
        .orEmpty()
    return fileName == "gemma-4-e2b-it-uncensored-max.litertlm"
}

/**
 * Transport readiness is separate from actual model vision support. Require a
 * loaded LiteRT runner and reject packages whose bounded metadata proves that
 * no visual encoder/adapter was shipped. Older worker stats that do not carry
 * the metadata field retain the transport-based compatibility fallback.
 */
fun liteRtVisionInputAvailable(statsJson: String): Boolean {
    val stats = runCatching { JSONObject(statsJson) }.getOrNull() ?: return false
    if (!stats.optBoolean("loaded", false) || stats.optBoolean("visionModelKnownTextOnly", false)) {
        return false
    }
    // New runners publish this field from LiteRT-LM's bounded header metadata.
    // Only reject an explicit false; absence means the stats came from an old
    // worker and should keep the previous transport fallback behavior.
    if (stats.has("visionModelVisualComponentsPresent") &&
        !stats.optBoolean("visionModelVisualComponentsPresent", false)
    ) {
        return false
    }
    return stats.optBoolean("visionInputTransportReady", false) ||
        stats.optBoolean("runnerReady", false)
}

internal sealed interface LiteRtPromptPart {
    data class Text(val value: String) : LiteRtPromptPart
    data class ImageFile(val absolutePath: String) : LiteRtPromptPart
}

internal data class LiteRtMessageSpec(
    val role: String,
    val parts: List<LiteRtPromptPart>
) {
    val content: String
        get() = parts.filterIsInstance<LiteRtPromptPart.Text>().joinToString(separator = "") { it.value }

    val hasImageInput: Boolean
        get() = parts.any { it is LiteRtPromptPart.ImageFile }
}

/**
 * A LiteRT SDK image transport only means that MCA can serialize an image part.
 * Model vision readiness is published only after a successful real image turn.
 */
internal fun liteRtVisionReady(loaded: Boolean, successfulImageTurn: Boolean): Boolean =
    loaded && successfulImageTurn

/** Parse MCA's OpenAI-style image parts into LiteRT's real image-content API. */
internal fun parseLiteRtMessages(messagesJson: String): List<LiteRtMessageSpec> {
    val array = JSONArray(messagesJson.ifBlank { "[]" })
    return buildList {
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val role = canonicalLiteRtMessageRole(item.optString("role", "user")) ?: continue
            val parts = liteRtPromptParts(item.opt("content"))
            add(LiteRtMessageSpec(role = role, parts = parts))
        }
    }
}

internal fun LiteRtMessageSpec.toLiteRtContents(): LiteRtContents = LiteRtContents.of(
    parts.map { part ->
        when (part) {
            is LiteRtPromptPart.Text -> LiteRtContent.Text(part.value)
            is LiteRtPromptPart.ImageFile -> LiteRtContent.ImageFile(part.absolutePath)
        }
    }
)

private fun liteRtPromptParts(raw: Any?): List<LiteRtPromptPart> = when (raw) {
    is String -> listOf(LiteRtPromptPart.Text(raw))
    is JSONArray -> buildList {
        for (index in 0 until raw.length()) {
            val part = raw.optJSONObject(index) ?: continue
            when (part.optString("type").trim().lowercase()) {
                "text" -> add(LiteRtPromptPart.Text(part.optString("text")))
                "image_url", "input_image", "image" -> {
                    val source = imageSource(part)
                        ?: error("LiteRT-LM image part did not include an image URL or file path.")
                    add(LiteRtPromptPart.ImageFile(nativeLiteRtImagePath(source)))
                }
            }
        }
    }
    is JSONObject -> {
        when {
            raw.has("type") -> liteRtPromptParts(JSONArray().put(raw))
            raw.has("text") -> listOf(LiteRtPromptPart.Text(raw.optString("text")))
            else -> emptyList()
        }
    }
    null -> emptyList()
    else -> listOf(LiteRtPromptPart.Text(raw.toString()))
}

private fun imageSource(part: JSONObject): String? {
    val value = part.opt("image_url")
        ?: part.opt("image")
        ?: part.opt("data")
        ?: part.opt("url")
        ?: part.opt("path")
    return when (value) {
        is JSONObject -> sequenceOf("url", "data", "path", "uri")
            .mapNotNull { key -> value.optString(key).takeIf(String::isNotBlank) }
            .firstOrNull()
        is String -> value.takeIf(String::isNotBlank)
        else -> null
    }
}

private fun nativeLiteRtImagePath(source: String): String {
    val value = source.trim()
    require(!value.startsWith("data:", ignoreCase = true)) {
        "LiteRT-LM needs a local image file. Retry image preprocessing."
    }
    require(!value.startsWith("http://", ignoreCase = true) &&
        !value.startsWith("https://", ignoreCase = true) &&
        !value.startsWith("content://", ignoreCase = true)
    ) {
        "LiteRT-LM needs a readable local image file. Retry image preprocessing."
    }
    val file = if (value.startsWith("file:", ignoreCase = true)) {
        File(URI(value))
    } else {
        File(value)
    }.canonicalFile
    require(file.isAbsolute && file.isFile && file.canRead()) {
        "LiteRT-LM image is missing or unreadable: ${file.path}"
    }
    return file.absolutePath
}

/**
 * Detects structured image input in a ChatRequest messages JSON payload.
 *
 * We inspect parsed JSON instead of doing a raw substring search so a prompt
 * that merely mentions the words `image_url` or `input_image` is not rejected.
 * The detector accepts the OpenAI `image_url` shape and the common
 * `input_image`/`image` variants used by local API clients.
 */
internal fun liteRtLmMessagesContainImageInput(messagesJson: String): Boolean {
    val root = runCatching { JSONArray(messagesJson) }.getOrNull() ?: return false

    fun isImageKey(key: String): Boolean = when (key.trim().lowercase()) {
        "image_url",
        "imageurl",
        "input_image",
        "inputimage",
        "image_base64",
        "image_data",
        "image" -> true
        else -> false
    }

    fun isImageType(value: String): Boolean =
        value.trim().lowercase().let { it == "image_url" || it == "input_image" || it == "image" }

    fun contains(value: Any?): Boolean = when (value) {
        is JSONObject -> {
            if (isImageType(value.optString("type"))) {
                true
            } else {
                val keys = value.keys()
                var found = false
                while (keys.hasNext() && !found) {
                    val key = keys.next()
                    found = isImageKey(key) || contains(value.opt(key))
                }
                found
            }
        }
        is JSONArray -> {
            var found = false
            for (index in 0 until value.length()) {
                if (contains(value.opt(index))) {
                    found = true
                    break
                }
            }
            found
        }
        else -> false
    }

    return contains(root)
}

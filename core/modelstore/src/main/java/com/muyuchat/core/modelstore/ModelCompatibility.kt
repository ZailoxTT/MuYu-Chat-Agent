package com.muyuchat.core.modelstore

import java.io.File

data class ModelCompatibilityResult(
    val canLoad: Boolean,
    val title: String,
    val details: String,
    val warnings: List<String> = emptyList()
) {
    val message: String
        get() = buildString {
            append(title)
            if (details.isNotBlank()) append("：").append(details)
            if (warnings.isNotEmpty()) append(". Tip: ").append(warnings.joinToString("；"))
        }
}

object ModelCompatibility {
    fun check(file: File, metadata: GgufMetadata = GgufMetadataReader.read(file)): ModelCompatibilityResult {
        if (!file.exists()) {
            return blocked("Model file not found", file.absolutePath)
        }
        if (!file.canRead()) {
            return blocked("Model file is unreadable", file.absolutePath)
        }
        if (file.length() <= 0L) {
            return blocked("Model file is empty", file.absolutePath)
        }
        if (!file.name.endsWith(".gguf", ignoreCase = true)) {
            return blocked("Invalid GGUF file", "Select the base model file with the .gguf extension")
        }
        if (!metadata.isGguf) {
            return blocked("Invalid GGUF header", "This may be an error page, corrupt file, or auxiliary file")
        }

        val architecture = metadata.architecture?.lowercase()
        if (architecture in NON_CHAT_ARCHITECTURES) {
            return blocked("This file is not a chat generation base model", "architecture=$architecture cannot load as a decoder-only chat model")
        }
        if (metadata.causalAttention == false) {
            return blocked("This file is not an autoregressive chat base model", "GGUF metadata declares attention.causal=false")
        }
        if (metadata.poolingType != null && metadata.poolingType > 0) {
            return blocked(
                "This file is not a chat generation base model",
                "GGUF metadata declares pooling_type=${metadata.poolingType}, which is used for embeddings, reranking, or classification"
            )
        }

        val warnings = buildList {
            val lowerName = file.name.lowercase()
            if ("mmproj" in lowerName || "projector" in lowerName || "imatrix" in lowerName) {
                add("Filename suggests an auxiliary GGUF; native model loading remains authoritative.")
            }
            if (lowerName.startsWith("mtp-")) {
                add("Filename suggests an MTP artifact; native model loading remains authoritative.")
            }
            if (Regex("""-\d{5}-of-\d{5}\.gguf$""").containsMatchIn(lowerName)) {
                add("This looks like a sharded GGUF; native model loading will verify the complete shard set.")
            }
            if (architecture == null) add("general.architecture is missing. Architecture will be inferred from the file name")
            if (architecture != null && !isKnownChatArchitecture(architecture)) {
                add("architecture=$architecture is outside the built-in conservative tuning list. The native llama.cpp loader will determine compatibility")
            }
            if (metadata.quant == null) add("No quantization type was found. Check the file size before loading a large BF16 or F32 model")
            if (file.length() > 8L * GB) add("The file is larger than 8 GB. Loading may fail on mobile devices due to memory or thermal limits")
            if (metadata.quant in setOf("F32", "F16", "BF16")) add("${metadata.quant} files are large. Try Q4_K_M or Q5_K_M on mobile devices")
            if (metadata.quant.isVeryLowBitQuant()) {
                add("${metadata.quant} is very low-bit quantization. It can reduce Chinese, OCR, factual accuracy, and instruction-following quality. Prefer Q4_K_M or Q5_K_M for general use")
            }
        }
        return ModelCompatibilityResult(
            canLoad = true,
            title = "Preflight passed",
            details = "architecture=${architecture ?: "unknown"}, quant=${metadata.quant ?: "unknown"}, size=${formatBytes(file.length())}",
            warnings = warnings
        )
    }

    private fun isKnownChatArchitecture(value: String): Boolean =
        value.startsWith("qwen") ||
            value.startsWith("llama") ||
            value.startsWith("gemma") ||
            value.startsWith("mistral") ||
            value.startsWith("phi")

    private fun blocked(title: String, details: String): ModelCompatibilityResult =
        ModelCompatibilityResult(canLoad = false, title = title, details = details)

    private fun String?.isVeryLowBitQuant(): Boolean {
        val value = this?.uppercase().orEmpty()
        return value.startsWith("IQ1_") || value.startsWith("IQ2_") || value.startsWith("Q2_")
    }

    private fun formatBytes(bytes: Long): String = formatModelSizeBytes(bytes)

    private const val MB = 1024L * 1024L
    private const val GB = 1024L * MB
    private val NON_CHAT_ARCHITECTURES = setOf(
        "clip",
        "bert",
        "modern-bert",
        "nomic-bert",
        "nomic-bert-moe",
        "neo-bert",
        "jina-bert-v2",
        "jina-bert-v3",
        "eurobert",
        "gemma-embedding",
        "llama-embed",
        "dream",
        "llada",
        "llada-moe",
        "rnd1",
        "t5",
        "t5encoder",
        "wavtokenizer-dec"
    )
}

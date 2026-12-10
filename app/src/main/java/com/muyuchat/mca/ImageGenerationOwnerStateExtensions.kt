package com.muyuchat.mca

// R3/C2: 以下 4 个扩展原为 MainViewModel 类成员，随 enqueue 体移至顶层 internal 函数（同包 VM 与 owner 共用），体逐字等价。
internal fun MainUiState.selectedLocalImageModel(): LocalImageModelRecord? =
    localImageModels.firstOrNull { it.id == selectedLocalImageModelId && it.configured }


internal fun MainUiState.selectedImageCloudConfig(): CloudApiConfig? =
    cloudModels
        .firstOrNull { it.id == selectedCloudImageModelId && it.kind == CloudModelKind.IMAGE }
        ?.toImageConfig()


internal fun List<ImageGenerationJobRecord>.updateImageJob(
    jobId: String,
    status: ImageGenerationStatusRecord,
    message: String,
    imageAssetId: String? = null,
    preview: PublishedLocalImagePreview? = null,
    imageAssetIds: List<String> = emptyList()
): List<ImageGenerationJobRecord> =
    map { job ->
        if (job.id == jobId) {
            job.withCommittedImageJobUpdate(
                status = status,
                message = message,
                imageAssetId = imageAssetId ?: job.imageAssetId,
                preview = preview,
                imageAssetIds = imageAssetIds
            )
        } else {
            job
        }
    }

internal fun LocalImageProgress.toImageGenerationMessage(): String {
    val elapsedSeconds = (elapsedMs / 1000L).coerceAtLeast(0L)
    val progress = if (steps > 0) "Step ${step.coerceIn(0, steps)}/$steps" else "Preparing"
    val size = if (width > 0 && height > 0) " · ${width}x$height" else ""
    val threadText = if (threads > 0) " · $threads threads" else ""
    val batchPrefix = message.substringBefore(" · ")
        .takeIf { prefix -> Regex("^(?:Image [1-8]/[1-8]|第 [1-8]/[1-8] 张)$").matches(prefix) }
    val detailMessage = batchPrefix
        ?.let { prefix -> message.removePrefix("$prefix · ") }
        ?: message
    val status = when {
        cancelRequested || phase == "cancelling" -> "Stopping local image generation · ${elapsedSeconds}s"
        phase == "loading" -> "Loading the local image engine · ${elapsedSeconds}s$threadText"
        phase == "conditioning" -> "Encoding the prompt · ${elapsedSeconds}s$threadText"
        phase == "encoding" -> "Preparing the source image · ${elapsedSeconds}s$size$threadText"
        phase == "decoding" -> "Decoding the image · ${elapsedSeconds}s$size"
        phase == "preparing" -> "Preparing to sample · ${elapsedSeconds}s$size$threadText"
        phase == "sampling" && step <= 0 -> {
            if (elapsedSeconds >= 60L) {
                "Running the first step · ${elapsedSeconds}s$size$threadText"
            } else {
                "Starting sampling · ${elapsedSeconds}s$size$threadText"
            }
        }
        phase == "sampling" -> "Generating locally · $progress · ${elapsedSeconds}s$size$threadText"
        phase == "writing" -> "Writing the image · ${elapsedSeconds}s"
        phase == "completed" -> "Local image generation complete · ${elapsedSeconds}s"
        phase == "failed" -> detailMessage.ifBlank { "Local image generation failed" }
        else -> "Preparing local image generation · ${elapsedSeconds}s$threadText"
    }
    return appendLocalImagePreviewDegradationMessage(
        message = batchPrefix?.let { "$it · $status" } ?: status,
        previewFailureCode = previewFailureCode
    )
}

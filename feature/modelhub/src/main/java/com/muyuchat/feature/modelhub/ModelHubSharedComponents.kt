@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.muyuchat.feature.modelhub

import com.muyuchat.core.designsystem.*

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muyuchat.core.designsystem.McaMotion
import com.muyuchat.core.modelstore.ChatModelRuntime
import com.muyuchat.core.modelstore.ModelManifest

@Composable
internal fun ModelImportProgressCard(
    task: ModelImportTaskUi,
    onPause: (String) -> Unit,
    onResume: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    CardBox(modifier = modifier) {
        Text(task.message, style = MaterialTheme.typography.bodyMedium)
        task.file?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        if (task.active) {
            if (task.totalBytes > 0) {
                LinearProgressIndicator(progress = { (task.bytes.toDouble() / task.totalBytes).coerceIn(0.0, 1.0).toFloat() }, modifier = Modifier.fillMaxWidth())
            } else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        if (task.active || task.resumable) {
            McaButton(style = McaButtonStyle.Text, onClick = { if (task.active) onPause(task.id) else onResume(task.id) }) {
                Text(if (task.active) "Pause Import" else "Continue / Retry Import")
            }
            Text("Completed components can be reused after validation; uncompleted or the source information is not known. Re-select if source file permissions are not valid.", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
internal fun StatusMessageCard(message: String, isError: Boolean = false) {
    val background = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant
    val foreground = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = background,
        shape = RoundedCornerShape(12.dp)
    ) {
        Text(
            text = message,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            style = MaterialTheme.typography.bodySmall,
            color = foreground,
            lineHeight = 18.sp
        )
    }
}

internal fun chatBaseUrlPlaceholder(format: String): String =
    when (format) {
        "ANTHROPIC" -> "For example, https://api.anthropic.com/v1"
        "OPENAI_RESPONSES" -> "e. g. https://api.example.com/v1 or complete/responses addresses"
        else -> "For example, https://api.example.com/v1"
    }

internal fun chatModelPlaceholder(format: String): String =
    when (format) {
        "ANTHROPIC" -> "Enter a model name, for example your-antropic-model"
        else -> "Enter a model name, e. g. your-chat-model"
    }

internal fun imageBaseUrlPlaceholder(format: String): String =
    when (format) {
        "DASHSCOPE_IMAGE" -> "For example, https://dashscope.aliyuncs.com"
        "CUSTOM_PATH" -> "For example, https://api.example.com/v1"
        else -> "For example, https://api.example.com/v1"
    }

internal fun imageEndpointPlaceholder(format: String): String =
    when (format) {
        "DASHSCOPE_IMAGE" -> "api/v1/services/aigc/multimodal-generation/generation"
        "CUSTOM_PATH" -> "e. g. images/generations or self-created image path"
        else -> "images/generations"
    }

internal fun imageModelPlaceholder(format: String): String =
    when (format) {
        "DASHSCOPE_IMAGE" -> "Enter a raw image model name, such as your-image-model"
        else -> "Enter a raw image model name, such as your-image-model"
    }

internal fun imageSizePlaceholder(format: String): String =
    when (format) {
        "DASHSCOPE_IMAGE" -> "For example, 1024*1024 or 1024x1024"
        else -> "For example, 1024x1024"
    }

@Composable
internal fun EmptyCard(title: String, body: String) {
    CardBox {
        Text(title, fontWeight = FontWeight.Bold)
        Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun CardBox(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

internal fun formatBytes(bytes: Long): String {
    val gb = bytes / 1024.0 / 1024.0 / 1024.0
    val mb = bytes / 1024.0 / 1024.0
    return if (gb >= 1.0) "%.2f GB".format(gb) else "%.1f MB".format(mb)
}

internal fun shortName(value: String): String =
    value.substringAfterLast('/')
        .substringAfterLast('\\')
        .removeSuffix(".gguf")
        .removeSuffix(".mnn")
        .let { if (it.length > 36) it.take(33) + "..." else it }

internal fun localVisionStatusText(model: ModelManifest, isLoaded: Boolean): String =
    when {
        model.runtime == ChatModelRuntime.MNN ->
            if (isLoaded) {
                "Local vision: MNN multimodal bundle loaded. Bundles with visual.mnn can accept images."
            } else {
                "Local vision: Load the MNN multimodal bundle to enable visual.mnn. Text-only MNN models can chat."
            }
        model.hasVisionProjector && isLoaded ->
            "Local vision: ${model.visionProjectorFileName ?: "mmproj"} is attached. If chat still shows an unavailable state, reload the model."
        model.hasVisionProjector ->
            "Local vision: ${model.visionProjectorFileName ?: "mmproj"} is attached. Load the model to send images."
        else ->
            "Local vision: Use an MNN multimodal bundle or attach the matching mmproj to a GGUF model to send images."
    }

internal fun sourceLabel(value: String): String = when (value.lowercase()) {
    "modelscope" -> "ModelScope"
    "hugging_face", "huggingface", "hugging-face" -> "Hugging Face"
    "local" -> "Local"
    else -> "On device"
}

internal fun totalRamGb(bytes: Long): Double = bytes / 1024.0 / 1024.0 / 1024.0

@Composable
internal fun ModelStoragePath(path: String) {
    if (path.isBlank()) return
    var expanded by rememberSaveable(path) { mutableStateOf(false) }
    McaButton(style = McaButtonStyle.Text, onClick = { expanded = !expanded }) { Text(if (expanded) "Save Location" else "View Save Location") }
    AnimatedVisibility(
        visible = expanded,
        enter = fadeIn(animationSpec = McaMotion.fade()) +
            expandVertically(animationSpec = McaMotion.sizeChangePx),
        exit = fadeOut(animationSpec = McaMotion.fade()) +
            shrinkVertically(animationSpec = McaMotion.sizeChangePx)
    ) {
        SelectionContainer {
            Text(path, style = MaterialTheme.typography.bodySmall)
        }
    }
}

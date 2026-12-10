package com.muyuchat.feature.chat
import com.muyuchat.core.designsystem.McaButton
import com.muyuchat.core.designsystem.McaButtonStyle
import com.muyuchat.core.designsystem.McaChip
import com.muyuchat.core.designsystem.McaIcons
import com.muyuchat.core.designsystem.McaIconButton

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll



import com.muyuchat.feature.chat.ImeAwareAlertDialog as AlertDialog
import com.muyuchat.core.designsystem.McaChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape




import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role as SemanticsRole
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import com.muyuchat.core.designsystem.McaIconSize

internal class ImageInputOptionsPanelDeleteState(
    private val readPendingLoraDeleteId: () -> String?,
    private val writePendingLoraDeleteId: (String?) -> Unit,
    private val readPendingTextualInversionDeleteId: () -> String?,
    private val writePendingTextualInversionDeleteId: (String?) -> Unit,
    private val readPendingParameterImport: () -> ImageGenerationParameterImportSelection?,
    private val writePendingParameterImport: (ImageGenerationParameterImportSelection?) -> Unit,
    private val applyParameterImportImpl: (ImageGenerationParameterImportApplication) -> Unit,
) {
    var pendingLoraDeleteId: String?
        get() = readPendingLoraDeleteId()
        set(value) = writePendingLoraDeleteId(value)

    var pendingTextualInversionDeleteId: String?
        get() = readPendingTextualInversionDeleteId()
        set(value) = writePendingTextualInversionDeleteId(value)

    var pendingParameterImport: ImageGenerationParameterImportSelection?
        get() = readPendingParameterImport()
        set(value) = writePendingParameterImport(value)

    fun applyParameterImport(application: ImageGenerationParameterImportApplication) {
        applyParameterImportImpl(application)
    }
}

@Composable
internal fun ImageInputAdapterOptionsPanel(
    deleteState: ImageInputOptionsPanelDeleteState,
    executionModel: ChatModelChoice?,
    supportsNegativePrompt: Boolean,
    supportsTextualInversion: Boolean,
    supportsLora: Boolean,
    loras: List<ImageLoraUiItem>,
    loraImporting: Boolean,
    loraMessage: String,
    textualInversions: List<ImageTextualInversionUiItem>,
    selectedTextualInversionIds: List<String>,
    textualInversionImporting: Boolean,
    textualInversionMessage: String,
    negativePrompt: String,
    disableModelNegativePrompt: Boolean,
    modelId: String?,
    onMeasureTokens: (suspend ( modelId: String, prompt: String, ) -> ImagePromptTokenMeasurement?)?,
    onNegativePromptChange: (String) -> Unit,
    onDisableModelNegativePromptChange: (Boolean) -> Unit,
    onToggleLora: (String) -> Unit,
    onLoraMultiplierChange: (String, String) -> Unit,
    onImportLora: () -> Unit,
    onDownloadOfficialViggleLora: () -> Unit,
    onToggleTextualInversion: (String) -> Unit,
    onImportTextualInversion: () -> Unit,
    selectedLoraById: Map<String, ImageGenerationUiLoraDraft>,
    loraSelectionLimitReached: Boolean,
    selectedTextualInversionIdSet: Set<String>,
    textualInversionSelectionLimitReached: Boolean,
) {
    with(deleteState) {
            if (supportsNegativePrompt) {
                ImageNegativePromptTagField(
                    value = negativePrompt,
                    onValueChange = onNegativePromptChange,
                    modelId = modelId,
                    onMeasureTokens = onMeasureTokens,
                    modifier = Modifier.fillMaxWidth()
                )
                McaChip(
                    selected = disableModelNegativePrompt,
                    onClick = { onDisableModelNegativePromptChange(!disableModelNegativePrompt) },
                    label = { Text("Close Model Default Negative Words") }
                )
            }
            if (supportsLora) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "LoRA",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "Image pages are selected with chats; maximum of 8 is not multiplied by 0.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    McaButton(style = McaButtonStyle.Text,onClick = onImportLora, enabled = !loraImporting) {
                        Icon(McaIcons.Add, contentDescription = null, modifier = Modifier.size(McaIconSize.S))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (loraImporting) "Organisation…" else "Import")
                    }
                    if (executionModel?.isQwenImage21Gguf == true) {
                        McaButton(style = McaButtonStyle.Text,
                            onClick = onDownloadOfficialViggleLora,
                            enabled = !loraImporting
                        ) {
                            Icon(McaIcons.Download, contentDescription = null, modifier = Modifier.size(McaIconSize.S))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Download Viggle v. 0.2.1")
                        }
                    }
                }
                if (loraMessage.isNotBlank()) {
                    val isError = (loraMessage.contains("失败") || loraMessage.contains("failed", ignoreCase = true)) || (loraMessage.contains("无效") || loraMessage.contains("invalid", ignoreCase = true))
                    Text(
                        loraMessage,
                        color = if (isError) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (loras.isEmpty()) {
                    Text(
                        "No LoRA adapters imported. Supported formats: .safetensors and .ckpt.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    loras.forEachIndexed { index, adapter ->
                        val selection = selectedLoraById[adapter.id]
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                McaChip(
                                    selected = selection != null,
                                    onClick = { onToggleLora(adapter.id) },
                                    enabled = selection != null || !loraSelectionLimitReached,
                                    label = {
                                        Text(
                                            when {
                                                selection != null -> "Enabled"
                                                loraSelectionLimitReached -> "Reached ceiling"
                                                else -> "Enable"
                                            }
                                        )
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        adapter.name,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    if (executionModel?.isQwenImage21Gguf == true &&
                                        adapter.isQwenImage21ViggleV021
                                    ) {
                                        Text(
                                            "Viggle v. 0.2.1. Recommended 6 Steps / CFG 1",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                    }
                                    Text(
                                        "${adapter.sizeText} · ${adapter.sha256.take(10)}…",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                McaIconButton(
                                    contentDescription = if (adapter.inUse) {
                                        "The current task is in use and cannot be deleted ${adapter.name}"
                                    } else {
                                        "Delete ${adapter.name}"
                                    },
                                    onClick = { pendingLoraDeleteId = adapter.id },
                                    enabled = !adapter.inUse && !loraImporting,
                                    glyphSize = McaIconSize.L,
                                    tint = MaterialTheme.colorScheme.error,
                                ) {
                                    Icon(
                                        McaIcons.Delete,
                                        contentDescription = null,
                                    )
                                }
                            }
                            if (selection != null) {
                                val multiplier = selection.multiplierText.toDoubleOrNull()
                                val multiplierValid = multiplier != null && multiplier.isFinite() &&
                                    multiplier in -4.0..4.0 && kotlin.math.abs(multiplier) >= 0.01
                                OutlinedTextField(
                                    value = selection.multiplierText,
                                    onValueChange = { onLoraMultiplierChange(adapter.id, it) },
                                    label = { Text("Multiplier") },
                                    supportingText = {
                                        Text(if (multiplierValid) "Scope - 4 to 4" else "Please enter [-4, -0.01] or [0.01, 4]")
                                    },
                                    isError = !multiplierValid,
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            if (adapter.inUse) {
                                Text(
                                    "This LoRA is being used for the current picture job, which can be deleted after the job has ended.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            if (index != loras.lastIndex) HorizontalDivider()
                        }
                    }
                }
            }
            if (supportsTextualInversion) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Textual Inversion",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "${selectedTextualInversionIds.size.coerceAtMost(8)} / 8",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    McaButton(style = McaButtonStyle.Text,
                        onClick = onImportTextualInversion,
                        enabled = !textualInversionImporting
                    ) {
                        Icon(McaIcons.Add, contentDescription = null, modifier = Modifier.size(McaIconSize.S))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (textualInversionImporting) "Importing" else "Import")
                    }
                }
                if (textualInversionMessage.isNotBlank()) {
                    val isError = (textualInversionMessage.contains("失败") || textualInversionMessage.contains("failed", ignoreCase = true)) ||
                        (textualInversionMessage.contains("无效") || textualInversionMessage.contains("invalid", ignoreCase = true)) ||
                        (textualInversionMessage.contains("已删除") || textualInversionMessage.contains("deleted", ignoreCase = true))
                    Text(
                        textualInversionMessage,
                        color = if (isError) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (textualInversions.isEmpty()) {
                    Text(
                        "Not yet imported Textual Inversion",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    textualInversions.forEachIndexed { index, artifact ->
                        val selected = artifact.id in selectedTextualInversionIdSet
                        val compatible = artifact.compatibleWithSelectedModel
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            McaChip(
                                selected = selected,
                                onClick = { onToggleTextualInversion(artifact.id) },
                                enabled = selected ||
                                    (compatible && !textualInversionSelectionLimitReached),
                                label = {
                                    Text(
                                        when {
                                            selected -> "Enabled"
                                            compatible -> "Enable"
                                            else -> "Format Incompatibility"
                                        }
                                    )
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    artifact.name,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    "${artifact.trigger} · ${artifact.format} · ${artifact.sizeText} · ${artifact.sha256.take(10)}…",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            McaIconButton(
                                contentDescription = if (artifact.inUse) {
                                    "The current task is in use and cannot be deleted ${artifact.name}"
                                } else {
                                    "Delete ${artifact.name}"
                                },
                                onClick = { pendingTextualInversionDeleteId = artifact.id },
                                enabled = !artifact.inUse && !textualInversionImporting,
                                glyphSize = McaIconSize.L,
                                tint = MaterialTheme.colorScheme.error,
                            ) {
                                Icon(
                                    McaIcons.Delete,
                                    contentDescription = null,
                                )
                            }
                        }
                        if (index != textualInversions.lastIndex) HorizontalDivider()
                    }
                }
            }
    }
}

@Composable
internal fun ImageInputLivePreviewBatchPanel(
    executionModel: ChatModelChoice?,
    supportsVaeTiling: Boolean,
    supportsLora: Boolean,
    supportsLivePreview: Boolean,
    selectedLoras: List<ImageGenerationUiLoraDraft>,
    batchCount: Int,
    maxBatchCount: Int,
    vaeTilingEnabled: Boolean,
    ultraFixEnabled: Boolean,
    livePreviewEnabled: Boolean,
    livePreviewInterval: Int,
    onLivePreviewEnabledChange: (Boolean) -> Unit,
    onLivePreviewIntervalChange: (Int) -> Unit,
    onBatchCountChange: (Int) -> Unit,
) {
            if (supportsLivePreview) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    McaChip(
                        selected = livePreviewEnabled,
                        onClick = { onLivePreviewEnabledChange(!livePreviewEnabled) },
                        enabled = !ultraFixEnabled,
                        label = { Text("Real-time preview") }
                    )
                    Text(
                        "Only the preview frame during the generation is affected, without prejudice to the final picture.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (livePreviewEnabled) {
                        Text("Preview interval (steps)", style = MaterialTheme.typography.labelMedium)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items((1..10).toList()) { interval ->
                                McaChip(
                                    selected = interval == livePreviewInterval.coerceIn(1, 10),
                                    onClick = { onLivePreviewIntervalChange(interval) },
                                    label = { Text(interval.toString()) }
                                )
                            }
                        }
                        val showVaePreviewCostWarning =
                            shouldShowImageGenerationVaePreviewCostWarning(
                                mode = executionModel?.resolvedImagePreviewMode(),
                                enabled = livePreviewEnabled,
                                interval = livePreviewInterval
                            )
                        if (showVaePreviewCostWarning) {
                            val vaePreviewPerformanceWarning =
                                "The full VAE decoding will be performed extra for each step of the preview, and the generation will be significantly slower."
                            Text(
                                vaePreviewPerformanceWarning,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics {
                                        stateDescription = vaePreviewPerformanceWarning
                                    },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
            if (maxBatchCount > 1) {
                Text("Number of output sheets", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Batch is a product-level sequential coordinator feature for QNN/MNN, so
                    // expose every valid count instead of skipping 3/5/6/7.
                    items((1..maxBatchCount.coerceAtLeast(1)).toList()) { count ->
                            McaChip(
                                selected = count == batchCount,
                                onClick = { onBatchCountChange(count) },
                                enabled = !ultraFixEnabled,
                                label = { Text(count.toString()) }
                        )
                    }
                }
            }
            Text(
                buildString {
                    append("Single Output ")
                    append(batchCount.coerceIn(1, maxBatchCount))
                    append(" images")
                    if (supportsVaeTiling && vaeTilingEnabled) {
                        append(" • VAE segment ")
                        append(executionModel?.imageDefaultVaeTileSize ?: 512)
                        append(" / Overlap ")
                        append(executionModel?.imageDefaultVaeTileOverlap ?: 0.5)
                    }
                    if (supportsLivePreview && livePreviewEnabled) {
                        append(" • Each ")
                        append(livePreviewInterval.coerceIn(1, 10))
                        append(" Step Preview")
                    }
                    if (supportsLora && selectedLoras.isNotEmpty()) {
                        append(" · LoRA ")
                        append(selectedLoras.size)
                    }
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
}

@Composable
internal fun ImageInputDeleteDialogsPanel(
    deleteState: ImageInputOptionsPanelDeleteState,
    taskMode: ImageGenerationUiTaskMode,
    executionModel: ChatModelChoice?,
    loras: List<ImageLoraUiItem>,
    textualInversions: List<ImageTextualInversionUiItem>,
    onDeleteLora: (String) -> Unit,
    onDeleteTextualInversion: (String) -> Unit,
) {
    with(deleteState) {
        pendingLoraDeleteId?.let { adapterId ->
            val adapter = loras.firstOrNull { it.id == adapterId }
            if (adapter != null && !adapter.inUse) {
                AlertDialog(
                    onDismissRequest = { pendingLoraDeleteId = null },
                    title = { Text("Delete LoRA") },
                    text = { Text("Confirm Delete ${adapter.name}. The file will be removed from this machine and this operation cannot be revoked.") },
                    confirmButton = {
                        McaButton(style = McaButtonStyle.Text,
                            onClick = {
                                pendingLoraDeleteId = null
                                onDeleteLora(adapter.id)
                            }
                        ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                    },
                    dismissButton = {
                        McaButton(style = McaButtonStyle.Text,onClick = { pendingLoraDeleteId = null }) { Text("Cancel") }
                    }
                )
            }
        }
        pendingTextualInversionDeleteId?.let { artifactId ->
            val artifact = textualInversions.firstOrNull { it.id == artifactId }
            if (artifact != null && !artifact.inUse) {
                AlertDialog(
                    onDismissRequest = { pendingTextualInversionDeleteId = null },
                    title = { Text("Delete Textual Inversion") },
                    text = { Text("Confirm Delete ${artifact.name}. The file will be removed from this machine and this operation cannot be revoked.") },
                    confirmButton = {
                        McaButton(style = McaButtonStyle.Text,
                            onClick = {
                                pendingTextualInversionDeleteId = null
                                onDeleteTextualInversion(artifact.id)
                            }
                        ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                    },
                    dismissButton = {
                        McaButton(style = McaButtonStyle.Text,onClick = { pendingTextualInversionDeleteId = null }) {
                            Text("Cancel")
                        }
                    }
                )
            }
        }
        pendingParameterImport?.let { selection ->
            ImageGenerationParameterImportDialog(
                selection = selection,
                currentModelName = executionModel?.displayName.orEmpty(),
                currentTaskMode = taskMode,
                onSelectionChange = { pendingParameterImport = it },
                onDismiss = { pendingParameterImport = null },
                onConfirm = {
                    selection.applicationOrNull(confirm = true)?.let(::applyParameterImport)
                    pendingParameterImport = null
                }
            )
        }
    }
}

package com.muyuchat.feature.chat
import com.muyuchat.core.designsystem.McaButton
import com.muyuchat.core.designsystem.McaButtonStyle
import com.muyuchat.core.designsystem.McaChip
import com.muyuchat.core.designsystem.McaIcons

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

@Composable
internal fun ImageInputTaskModePanel(
    taskMode: ImageGenerationUiTaskMode,
    selectedModelIsCloud: Boolean,
    supportedTaskModes: Set<ImageGenerationUiTaskMode>,
    supportsLora: Boolean,
    loraRestoreWarning: String?,
    onAcceptLoraRestore: () -> Unit,
    inputImageUri: String?,
    maskImageUri: String?,
    controlImageUri: String?,
    inputRestoreWarning: String?,
    strengthText: String,
    controlStrengthText: String,
    clipSkipText: String,
    vaeTilingEnabled: Boolean,
    onTaskModeChange: (ImageGenerationUiTaskMode) -> Unit,
    onPickImageRole: (String) -> Unit,
    onCropImageRole: (String) -> Unit,
    onDrawImageMask: () -> Unit,
    onClearImageRole: (String) -> Unit,
    onStrengthTextChange: (String) -> Unit,
    onControlStrengthTextChange: (String) -> Unit,
) {
            Text("Generate with", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            inputRestoreWarning?.let { warning ->
                Text(
                    warning,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            loraRestoreWarning?.let { warning ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        warning,
                        modifier = Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                    McaButton(style = McaButtonStyle.Text,onClick = onAcceptLoraRestore) {
                        Text(if (supportsLora) "Continue with the current selection" else "Continue not to carry LoRA")
                    }
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(
                    ImageGenerationUiTaskMode.entries.filter(supportedTaskModes::contains),
                    key = { it.name }
                ) { mode ->
                    McaChip(
                        selected = mode == taskMode,
                        onClick = { onTaskModeChange(mode) },
                        label = { Text(mode.label) }
                    )
                }
            }
            if (selectedModelIsCloud && (
                    taskMode != ImageGenerationUiTaskMode.TEXT_TO_IMAGE ||
                        clipSkipText.isNotBlank() || vaeTilingEnabled
                    )
            ) {
                Text(
                    "The current cloud connector only states the basic texture; please select the local engine to run these inputs or advanced controls.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            when (taskMode) {
                ImageGenerationUiTaskMode.TEXT_TO_IMAGE -> Unit
                ImageGenerationUiTaskMode.IMG2IMG -> {
                    ImageInputRoleRow(
                        "Source image",
                        "input",
                        inputImageUri,
                        onPickImageRole,
                        onClearImageRole,
                        onEdit = onCropImageRole
                    )
                    ImageStrengthField("Repainted strength [0-1]", strengthText, onStrengthTextChange)
                }
                ImageGenerationUiTaskMode.EDIT -> {
                    ImageInputRoleRow(
                        "Source image",
                        "input",
                        inputImageUri,
                        onPickImageRole,
                        onClearImageRole,
                        onEdit = onCropImageRole
                    )
                }
                ImageGenerationUiTaskMode.INPAINT -> {
                    ImageInputRoleRow(
                        "Source image",
                        "input",
                        inputImageUri,
                        onPickImageRole,
                        onClearImageRole,
                        onEdit = onCropImageRole
                    )
                    ImageInputRoleRow("Mask", "mask", maskImageUri, onPickImageRole, onClearImageRole)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        McaButton(style = McaButtonStyle.Text,
                            onClick = onDrawImageMask,
                            enabled = inputImageUri != null,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Icon(
                                McaIcons.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(McaIconSize.S)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Draw mask")
                        }
                    }
                    ImageStrengthField("Repainted strength [0-1]", strengthText, onStrengthTextChange)
                }
                ImageGenerationUiTaskMode.CONTROL -> {
                    ImageInputRoleRow(
                        "Control image",
                        "control",
                        controlImageUri,
                        onPickImageRole,
                        onClearImageRole,
                        onEdit = onCropImageRole
                    )
                    ImageStrengthField("Control intensity [0-2]", controlStrengthText, onControlStrengthTextChange)
                }
            }
}

@Composable
internal fun ImageInputGenerationParametersPanel(
    taskMode: ImageGenerationUiTaskMode,
    selectedModelIsCloud: Boolean,
    executionModel: ChatModelChoice?,
    loras: List<ImageLoraUiItem>,
    selectedLoras: List<ImageGenerationUiLoraDraft>,
    ultraFixEnabled: Boolean,
    widthText: String,
    heightText: String,
    stepsText: String,
    cfgScaleText: String,
    seedText: String,
    sampler: String,
    onWidthTextChange: (String) -> Unit,
    onHeightTextChange: (String) -> Unit,
    onStepsTextChange: (String) -> Unit,
    onCfgScaleTextChange: (String) -> Unit,
    onSeedTextChange: (String) -> Unit,
    onSamplerChange: (String) -> Unit,
) {
            if (!selectedModelIsCloud && executionModel != null) {
                val isQwenImage21Model = executionModel.isQwenImage21Model()
                val displayedMinWidth = if (ultraFixEnabled) {
                    executionModel.imageUltraFixMinWidth
                } else {
                    executionModel.imageMinWidth
                }
                val displayedMaxWidth = if (ultraFixEnabled) {
                    executionModel.imageUltraFixMaxWidth
                } else {
                    executionModel.imageMaxWidth
                }
                val displayedMinHeight = if (ultraFixEnabled) {
                    executionModel.imageUltraFixMinHeight
                } else {
                    executionModel.imageMinHeight
                }
                val displayedMaxHeight = if (ultraFixEnabled) {
                    executionModel.imageUltraFixMaxHeight
                } else {
                    executionModel.imageMaxHeight
                }
                val displayedWidthMultiple = if (ultraFixEnabled) {
                    executionModel.imageUltraFixWidthMultiple
                } else {
                    executionModel.imageWidthMultiple
                }
                val displayedHeightMultiple = if (ultraFixEnabled) {
                    executionModel.imageUltraFixHeightMultiple
                } else {
                    executionModel.imageHeightMultiple
                }
                val fixedWidth = displayedMinWidth == displayedMaxWidth
                val fixedHeight = displayedMinHeight == displayedMaxHeight
                if (isQwenImage21Model) {
                    Text(
                        "Qwen-Image-2.1 21 predefined dimensions of current runtime: Standard (7 ratios) 512 x 512, 576 x 448, 448 x 576, 640 x 416, 416 x 640, 672 x 384, 384 x 672; Fast 384 x 384, 448 x 320, 320 x 448, 480 x 320, 320 x 480, 512 x 288, 288 x 512; Tiny 320 x 320, 384 x 288, 288 x 384, 384 x 256, 256 x 384, 416 x 256, 256 x 416 x 4.32 The Qimetric dimensions are not representative of operations.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = widthText,
                        onValueChange = { value -> if (!fixedWidth) onWidthTextChange(value) },
                        label = { Text("Width") },
                        supportingText = {
                            Text(
                                if (isQwenImage21Model) {
                                    "Please select the currently available large group for runtime"
                                } else if (fixedWidth) {
                                    "Model fixed size"
                                } else {
                                    "$displayedMinWidth-$displayedMaxWidth / $displayedWidthMultiple"
                                }
                            )
                        },
                        singleLine = true,
                        readOnly = fixedWidth,
                        modifier = Modifier.weight(1f).testTag("image.width")
                    )
                    OutlinedTextField(
                        value = heightText,
                        onValueChange = { value -> if (!fixedHeight) onHeightTextChange(value) },
                        label = { Text("Height") },
                        supportingText = {
                            Text(
                                if (isQwenImage21Model) {
                                    "Please select the currently available large group for runtime"
                                } else if (fixedHeight) {
                                    "Model fixed size"
                                } else {
                                    "$displayedMinHeight-$displayedMaxHeight / $displayedHeightMultiple"
                                }
                            )
                        },
                        singleLine = true,
                        readOnly = fixedHeight,
                        modifier = Modifier.weight(1f).testTag("image.height")
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = stepsText,
                        onValueChange = onStepsTextChange,
                        label = { Text("Steps") },
                        supportingText = {
                            Text("${executionModel.imageMinSteps}-${executionModel.imageMaxSteps}")
                        },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("image.steps")
                    )
                    OutlinedTextField(
                        value = cfgScaleText,
                        onValueChange = onCfgScaleTextChange,
                        label = { Text("CFG") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = seedText,
                        onValueChange = onSeedTextChange,
                        label = { Text("Seed") },
                        placeholder = { Text("Random") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("image.seed")
                    )
                }
                if (executionModel.isQwenImage21Gguf) {
                    val viggleIncluded = selectedLoras.any { selection ->
                        loras.any { adapter ->
                            adapter.id == selection.id && adapter.isQwenImage21ViggleV021
                        }
                    }
                    val viggleSelected = viggleIncluded && selectedLoras.size == 1 &&
                        selectedLoras.single().multiplierText.toDoubleOrNull() == 1.0
                    Text(
                        when {
                            !viggleIncluded -> "Viggle LoRA is disabled. Using the base model's step count and schedule."
                            !viggleSelected ->
                                "Viggle LoRA is enabled; only the distillation schedule is used when selected on a multiple of 1 and the original schedule is currently used."
                            cfgScaleText.toDoubleOrNull() != 1.0 ->
                                "Viggle LoRA enabled; distillation schedule requirement CFG1, currently using primary schedule."
                            stepsText.toIntOrNull() == 4 ->
                                "Viggle v. 0.2.1 4-step schedule has been selected; 4-step steps may reduce detail and diversity, and it is recommended that a 6-step comparison be made."
                            stepsText.toIntOrNull()?.let { it in 5..8 } == true ->
                                "Viggle v. 0.2.1 The distillation schedule has been selected; six steps are officially recommended and can be adjusted to four to eight steps."
                            else ->
                                "Viggle LoRA is enabled; current steps are based on base primary schedule. The distillation schedule is only allowed in four to eight steps."
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Text("Sampler", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(executionModel.imageSupportedSamplersForTask(taskMode)) { method ->
                        McaChip(
                            selected = method == sampler,
                            onClick = { onSamplerChange(method) },
                            label = { Text(method) }
                        )
                    }
                }
            }
}

@Composable
internal fun ImageInputUltraFixPanel(
    taskMode: ImageGenerationUiTaskMode,
    executionModel: ChatModelChoice?,
    supportsClipSkip: Boolean,
    supportsVaeTiling: Boolean,
    supportsUltraFix: Boolean,
    inputImageUri: String?,
    inputImageWidth: Int,
    inputImageHeight: Int,
    clipSkipText: String,
    vaeTilingEnabled: Boolean,
    ultraFixEnabled: Boolean,
    ultraFixStrengthText: String,
    ultraFixInversionStepsText: String,
    ultraFixRefinementStepsText: String,
    ultraFixTileSizeText: String,
    ultraFixOverlapText: String,
    onClipSkipTextChange: (String) -> Unit,
    onVaeTilingEnabledChange: (Boolean) -> Unit,
    onUltraFixEnabledChange: (Boolean) -> Boolean,
    onResetUltraFix: () -> Unit,
    onUltraFixDenoisingStepsTextChange: (String) -> Unit,
    onUltraFixRefinementStepsTextChange: (String) -> Unit,
    onUltraFixTileSizeTextChange: (String) -> Unit,
    onUltraFixOverlapTextChange: (String) -> Unit,
    ultraFixInputReady: Boolean,
) {
            if (supportsClipSkip || supportsVaeTiling) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (supportsClipSkip) {
                        OutlinedTextField(
                            value = clipSkipText,
                            onValueChange = onClipSkipTextChange,
                            label = { Text("CLIP skip") },
                            placeholder = { Text("Model Default") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (supportsVaeTiling) {
                        McaChip(
                            selected = vaeTilingEnabled,
                            onClick = { onVaeTilingEnabledChange(!vaeTilingEnabled) },
                            enabled = !ultraFixEnabled,
                            label = { Text("VAE tiling") }
                        )
                    }
                }
            }
            if (supportsUltraFix && taskMode == ImageGenerationUiTaskMode.IMG2IMG) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    McaChip(
                        selected = ultraFixEnabled,
                        onClick = { onUltraFixEnabledChange(!ultraFixEnabled) },
                        enabled = ultraFixEnabled || ultraFixInputReady,
                        label = { Text("UltraFix") }
                    )
                    if (!ultraFixEnabled && !ultraFixInputReady) {
                        Text(
                            when {
                                inputImageUri == null -> "UltraFix enabled after selecting the source chart"
                                inputImageWidth <= 0 || inputImageHeight <= 0 ->
                                    "UltraFix enabled after the size check of the source map"
                                else -> "The source map goes beyond the current model 's UltraFix target, please crop the picture first"
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (ultraFixEnabled) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = ultraFixRefinementStepsText,
                                onValueChange = onUltraFixRefinementStepsTextChange,
                                label = { Text("Total refined steps") },
                                supportingText = { Text("1-20") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = ultraFixInversionStepsText,
                                onValueChange = onUltraFixDenoisingStepsTextChange,
                                label = { Text("Number of actual noise steps") },
                                supportingText = {
                                    val maximum = ultraFixRefinementStepsText.toIntOrNull()
                                        ?.coerceIn(1, IMAGE_GENERATION_ULTRAFIX_MAX_REFINEMENT_STEPS)
                                        ?.let { steps ->
                                            minOf(
                                                IMAGE_GENERATION_ULTRAFIX_MAX_DENOISING_STEPS,
                                                steps,
                                            )
                                        }
                                        ?: IMAGE_GENERATION_ULTRAFIX_MAX_DENOISING_STEPS
                                    Text("1-$maximum · strength $ultraFixStrengthText")
                                },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = ultraFixTileSizeText,
                                onValueChange = onUltraFixTileSizeTextChange,
                                label = { Text("Part Size") },
                                supportingText = {
                                    Text(
                                        executionModel?.imageUltraFixRequiredTileSize
                                            ?.takeIf { it > 0 }
                                            ?.let { "The figure is fixed: $it" }
                                            ?: "128-2048 / 8"
                                    )
                                },
                                readOnly = executionModel?.imageUltraFixRequiredTileSize
                                    ?.let { it > 0 } == true,
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = ultraFixOverlapText,
                                onValueChange = onUltraFixOverlapTextChange,
                                label = { Text("Overlap ratio") },
                                supportingText = { Text("0-0.5") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        McaButton(style = McaButtonStyle.Text,
                            onClick = onResetUltraFix
                        ) {
                            Icon(
                                McaIcons.Replay,
                                contentDescription = null,
                                modifier = Modifier.size(McaIconSize.S)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Restore Default")
                        }
                    }
                }
            }
}

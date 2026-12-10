@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.muyuchat.feature.modelhub

import com.muyuchat.core.designsystem.*

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.muyuchat.core.designsystem.McaIconSize
import kotlinx.coroutines.launch

@Composable
internal fun CloudModelsSection(
    state: ModelHubUiState,
    onBeginAddCloudModel: (String) -> Unit,
    onEditCloudModel: (String) -> Unit,
    onSelectCloudChat: (String) -> Unit,
    onSelectCloudImage: (String) -> Unit,
    onDeleteCloudModel: (String) -> Unit,
    modifier: Modifier
) {
    val chatModels = state.cloudApi.connectedModels.filter { it.kind == "CHAT" }
    val imageModels = state.cloudApi.connectedModels.filter { it.kind == "IMAGE" }
    // 与本地/推荐一致：busy 时禁用云端写操作，避免和保存/测试并发
    val enabled = !state.isBusy
    LazyColumn(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            CloudModelGroupCard(
                title = "Cloud Logic Engine",
                subtitle = "Accessed ${chatModels.size} A cloud-based reasoning engine",
                emptyTitle = "There's no cloud-based reasoning engine",
                emptyBody = "Click the bottom button to select the OpenAI or Anthropic protocol, then fill in the custom Base URL, model name and API Key.",
                models = chatModels,
                enabled = enabled,
                primaryAction = "Load",
                addAction = "+ access more reason engines",
                onAdd = { onBeginAddCloudModel("CHAT") },
                onPrimaryAction = onSelectCloudChat,
                onEdit = onEditCloudModel,
                onDelete = onDeleteCloudModel
            )
        }
        item {
            CloudModelGroupCard(
                title = "Image Generation Engine",
                subtitle = "The image page will use the selected image generation engine",
                emptyTitle = "No image generation engine yet",
                emptyBody = "Image generation engine and cloud reasoning engine are kept separately to support OpenAI Images, DashScope Image and subsequent custom paths.",
                models = imageModels,
                enabled = enabled,
                primaryAction = "Set Current",
                addAction = "+ Access more image generation engines",
                onAdd = { onBeginAddCloudModel("IMAGE") },
                onPrimaryAction = onSelectCloudImage,
                onEdit = onEditCloudModel,
                onDelete = onDeleteCloudModel
            )
        }
    }
}

@Composable
internal fun CloudModelEditorPage(
    kind: String,
    cloud: CloudApiUiState,
    enabled: Boolean,
    statusMessage: String?,
    onBack: () -> Unit,
    onEnabledChange: (Boolean) -> Unit,
    onFormatChange: (String) -> Unit,
    onImageFormatChange: (String) -> Unit,
    onBaseUrlChange: (String) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onChatModelChange: (String) -> Unit,
    onSupportsVisionChange: (Boolean) -> Unit,
    onSupportsToolsChange: (Boolean) -> Unit,
    onResponsesReasoningChange: (Boolean) -> Unit = {},
    onStreamingChange: (Boolean) -> Unit = {},
    onImageModelChange: (String) -> Unit,
    onImageSizeChange: (String) -> Unit,
    onImageEndpointPathChange: (String) -> Unit,
    onDisplayNameChange: (String) -> Unit,
    onSaveChat: () -> Unit,
    onSaveImage: () -> Unit,
    onTest: () -> Unit,
    onFetchModels: suspend () -> Result<List<String>> = {
        Result.failure(UnsupportedOperationException("Fetching model list not plugged in"))
    },
    modifier: Modifier = Modifier
) {
    val isImage = kind == "IMAGE"
    val title = if (isImage) "Access image generation engine" else "Access to cloud reasoning engine"
    val subtitle = if (isImage) {
        "Image generation engine is independent and is used for photo pages."
    } else {
        "The cloud reasoning engine is used for regular chat pages."
    }
    val fetchScope = rememberCoroutineScope()
    var fetchingModels by rememberSaveable { mutableStateOf(false) }
    var fetchModelsError by rememberSaveable { mutableStateOf<String?>(null) }
    var fetchedModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var modelsDialogOpen by rememberSaveable { mutableStateOf(false) }

    fun fetchModels() {
        if (fetchingModels) return
        fetchingModels = true
        fetchModelsError = null
        fetchScope.launch {
            onFetchModels()
                .onSuccess { models ->
                    fetchedModels = models
                    modelsDialogOpen = true
                }
                .onFailure { error ->
                    fetchModelsError = error.message ?: "Request Failed"
                }
            fetchingModels = false
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 2.0x 大字号下给标题列限宽，长副标题省略而不是越界裁切
            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                McaIconButton(
                    contentDescription = "Return cloud model",
                    onClick = onBack,
                    glyphSize = McaIconSize.L,
                ) {
                    Icon(McaIcons.Back, contentDescription = null)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (!enabled) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                CardBox {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Basic information", fontWeight = FontWeight.Bold)
                            Text(
                                if (isImage) "Fill in the image model name and optional display name." else "Fills out chat model and optional display names.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        McaSwitch(checked = cloud.enabled, onCheckedChange = onEnabledChange, enabled = enabled, contentDescription = "Enable cloud-based models")
                    }
                    OutlinedTextField(
                        value = cloud.displayName,
                        onValueChange = onDisplayNameChange,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        enabled = enabled,
                        label = { Text("Show Name") },
                        placeholder = { Text("Optional, not filled in, use model name") }
                    )
                    OutlinedTextField(
                        value = if (isImage) cloud.imageModel else cloud.chatModel,
                        onValueChange = if (isImage) onImageModelChange else onChatModelChange,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        enabled = enabled && (!isImage || cloud.imageSupported),
                        label = { Text(if (isImage) "Image Model Name" else "Logic Model Name") },
                        placeholder = {
                            Text(
                                if (isImage) {
                                    imageModelPlaceholder(cloud.imageApiFormat)
                                } else {
                                    chatModelPlaceholder(cloud.apiFormat)
                                }
                            )
                        }
                    )
                    if (!isImage) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            McaButton(
                                style = McaButtonStyle.Outlined,
                                onClick = ::fetchModels,
                                enabled = enabled && !fetchingModels,
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                if (fetchingModels) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text(if (fetchingModels) "Fetching" else "Get Model List")
                            }
                            Text(
                                "Use the current Base URL and API Key to pull available models.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        fetchModelsError?.let { error ->
                            Text(
                                "Could not close temporary folder: %s: $error",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    if (!isImage) {
                        if (cloud.apiFormat == "OPENAI_RESPONSES") {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Support tool calls", fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "Only when this model and service end actually supports the call for the Responses tool. The role can be asked for a living chart; it is confirmed to you before each call.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                McaSwitch(
                                    checked = cloud.supportsTools,
                                    onCheckedChange = onSupportsToolsChange,
                                    contentDescription = "Support tool calls",
                                    enabled = enabled
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Logic Model", fontWeight = FontWeight.SemiBold)
                                    Text("Opens only for models that support resoning. After opening, request a summary of reasoning and disables temperature and TopP parameters.",
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                McaSwitch(checked = cloud.responsesReasoningEnabled,
                                    onCheckedChange = onResponsesReasoningChange, enabled = enabled, contentDescription = "Logic Model")
                            }
                        }
Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Streaming", fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "After closing, the request returns only one full segment of the result for a gateway whose SSE flow will not end normally; please keep the normal gateway open.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                McaSwitch(
                                    checked = cloud.streaming,
                                    onCheckedChange = onStreamingChange,
                                    contentDescription = "Streaming",
                                    enabled = enabled
                                )
                            }
                                                    Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Support for image input", fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "Only when the current cloud-based model does support a multi-modular mapping.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                McaSwitch(
                                    checked = cloud.supportsVision,
                                    onCheckedChange = onSupportsVisionChange,
                                    contentDescription = "Support for image input",
                                    enabled = enabled
                                )
                            }
                        }
                    }
                }
            }

            item {
                CardBox {
                    Text("Agreements", fontWeight = FontWeight.Bold)
                    Text(
                        if (isImage) "Select the image generation interface protocol." else "Select the chat and reasoning interface protocol.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (isImage) {
                            items(cloud.availableImageFormats, key = { it.first }) { format ->
                                McaChip(
                                    selected = cloud.imageApiFormat == format.first,
                                    onClick = { onImageFormatChange(format.first) },
                                    label = { Text(format.second) },
                                    enabled = enabled
                                )
                            }
                        } else {
                            items(cloud.availableFormats, key = { it.first }) { format ->
                                McaChip(
                                    selected = cloud.apiFormat == format.first,
                                    onClick = { onFormatChange(format.first) },
                                    label = { Text(format.second) },
                                    enabled = enabled
                                )
                            }
                        }
                    }
                }
            }

            item {
                CardBox {
                    Text("Interface Information", fontWeight = FontWeight.Bold)
                    Text(
                        "Base URL, API Key and path information will be saved on this machine.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = cloud.baseUrl,
                        onValueChange = onBaseUrlChange,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        enabled = enabled,
                        label = { Text("Base URL") },
                        placeholder = {
                            Text(
                                if (isImage) imageBaseUrlPlaceholder(cloud.imageApiFormat) else chatBaseUrlPlaceholder(cloud.apiFormat)
                            )
                        }
                    )
                    if (isImage) {
                        OutlinedTextField(
                            value = cloud.imageEndpointPath,
                            onValueChange = onImageEndpointPathChange,
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            enabled = enabled && cloud.imageSupported,
                            label = { Text("Image Path") },
                            placeholder = { Text(imageEndpointPlaceholder(cloud.imageApiFormat)) },
                            supportingText = { Text("You can leave a blank, MCA fills the default path with the current protocol.") }
                        )
                        OutlinedTextField(
                            value = cloud.imageSize,
                            onValueChange = onImageSizeChange,
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            enabled = enabled && cloud.imageSupported,
                            label = { Text("Picture Dimensions") },
                            placeholder = { Text(imageSizePlaceholder(cloud.imageApiFormat)) },
                            supportingText = { Text("You can leave a blank, use 1024x1024 by default.") }
                        )
                    }
                    OutlinedTextField(
                        value = cloud.apiKey,
                        onValueChange = onApiKeyChange,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        enabled = enabled,
                        visualTransformation = PasswordVisualTransformation(),
                        label = { Text("API Key") },
                        placeholder = { Text("Local forwarding service without key can be left empty") }
                    )
                }
            }

            item {
                val status = cloudDialogStatusMessage(statusMessage)
                if (status != null) {
                    // 保存/测试失败需要 error 语义，复用模块内已有的状态判定
                    StatusMessageCard(message = status, isError = modelHubStatusMessageIsError(status))
                } else {
                    CardBox {
                        Text("Status Feedback", fontWeight = FontWeight.Bold)
                        Text(
                            if (isImage) {
                                "Saved on the photo page, you can verify the real living map with short hints. Image generation will give rise to actual requests and costs and will not be tested silently."
                            } else {
                                "It is recommended that the connection be tested before saving. The test results will show here and will no longer be blocked by a bullet window."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            item {
                Spacer(Modifier.height(78.dp))
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            // 2.0x 大字号下固定 48dp 会裁切按钮文字，改为最小高度并让保存按钮省略
            Row(
                modifier = Modifier.padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isImage) {
                    McaButton(style = McaButtonStyle.Outlined,
                        onClick = onBack,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text("Cancel")
                    }
                    McaButton(style = McaButtonStyle.Primary,
                        onClick = onSaveImage,
                        enabled = enabled && cloud.imageConfigured,
                        modifier = Modifier.weight(1.45f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text("Save and set as Current", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    McaButton(style = McaButtonStyle.Outlined,
                        onClick = onTest,
                        enabled = enabled && cloud.configured,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text("Test")
                    }
                    McaButton(style = McaButtonStyle.Primary,
                        onClick = onSaveChat,
                        enabled = enabled && cloud.configured,
                        modifier = Modifier.weight(1.45f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text("Save & Load", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        if (!isImage && modelsDialogOpen && fetchedModels.isNotEmpty()) {
            McaDialog(
                onDismissRequest = { modelsDialogOpen = false },
                title = { Text("Select Logic Model", fontWeight = FontWeight.Bold) },
                text = {
                    LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                        items(fetchedModels) { modelId ->
                            Text(
                                modelId,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (modelId == cloud.chatModel) FontWeight.Bold else FontWeight.Normal,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onChatModelChange(modelId)
                                        modelsDialogOpen = false
                                    }
                                    .padding(vertical = 10.dp, horizontal = 4.dp)
                            )
                        }
                    }
                },
                confirmButton = {
                    McaButton(style = McaButtonStyle.Text, onClick = { modelsDialogOpen = false }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}

@Composable
private fun CloudModelGroupCard(
    title: String,
    subtitle: String,
    emptyTitle: String,
    emptyBody: String,
    models: List<CloudModelUiItem>,
    enabled: Boolean,
    primaryAction: String,
    addAction: String,
    onAdd: () -> Unit,
    onPrimaryAction: (String) -> Unit,
    onEdit: (String) -> Unit,
    onDelete: (String) -> Unit
) {
    CardBox {
        Text(title, fontWeight = FontWeight.Bold)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (models.isEmpty()) {
            Text(emptyTitle, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(emptyBody, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            models.forEach { model ->
                CloudModelRow(
                    model = model,
                    enabled = enabled,
                    primaryAction = primaryAction,
                    onPrimaryAction = onPrimaryAction,
                    onEdit = onEdit,
                    onDelete = onDelete
                )
            }
        }
        McaButton(style = McaButtonStyle.Outlined,
            onClick = onAdd,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp)
        ) {
            Text(addAction, fontWeight = FontWeight.Bold)
        }
    }
}

internal fun cloudModelDeleteActionLabel(model: CloudModelUiItem): String {
    val target = model.displayName.trim().ifBlank {
        model.modelName.trim().ifBlank { "Unnamed model" }
    }
    return "Delete cloud model: $target"
}

@Composable
private fun CloudModelRow(
    model: CloudModelUiItem,
    enabled: Boolean,
    primaryAction: String,
    onPrimaryAction: (String) -> Unit,
    onEdit: (String) -> Unit,
    onDelete: (String) -> Unit
) {
    var confirmDelete by rememberSaveable(model.id) { mutableStateOf(false) }
    // 2.0x 下动作按钮只有一半宽：隐藏装饰图标并允许两行，避免“设为当前”被硬裁
    val largeText = LocalDensity.current.fontScale >= 1.5f
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Models: ${model.modelName}",
                        modifier = Modifier.weight(1f),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (model.selected) {
                        // 与本地“已加载/当前”一致：primary/onPrimary 配对在明暗主题都 ≥4.5:1
                        Surface(color = MaterialTheme.colorScheme.primary, shape = RoundedCornerShape(999.dp)) {
                            Text("Current", modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                }
                val meta = buildString {
                    append("Agreements: ").append(model.protocolLabel)
                    if (model.imageSize.isNotBlank()) append(" • Dimensions: ").append(model.imageSize)
                    if (model.kind == "CHAT" && model.supportsVision) append(" :: Picture input")
                    if (model.kind == "CHAT" && model.protocolLabel == "OpenAI Responses" && model.supportsTools) {
                        append(" • Tool calls")
                    }
                }
                Text(meta, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(model.baseUrl, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    McaButton(style = McaButtonStyle.Primary,
                        onClick = { onPrimaryAction(model.id) },
                        enabled = enabled && !model.selected,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        if (!largeText) {
                            Icon(
                                imageVector = if (model.kind == "IMAGE") McaIcons.Image else McaIcons.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(McaIconSize.S)
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            if (model.selected) "Current" else primaryAction,
                            maxLines = if (largeText) 2 else 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    McaButton(style = McaButtonStyle.Outlined,
                        onClick = { onEdit(model.id) },
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        if (!largeText) {
                            Icon(McaIcons.Edit, contentDescription = null, modifier = Modifier.size(McaIconSize.S))
                            Spacer(Modifier.width(6.dp))
                        }
                        Text("Edit", maxLines = if (largeText) 2 else 1, overflow = TextOverflow.Ellipsis)
                    }
                    // 与本地模型卡删除按钮统一：48dp 触达 + 18dp muted 字形
                    McaIconButton(
                        contentDescription = cloudModelDeleteActionLabel(model),
                        onClick = { confirmDelete = true },
                        enabled = enabled,
                        modifier = Modifier.size(48.dp),
                        glyphSize = McaIconSize.S,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    ) {
                        Icon(
                            McaIcons.Delete,
                            contentDescription = null,
                            modifier = Modifier.size(McaIconSize.S)
                        )
                    }
                }
            }
        }
    }
    if (confirmDelete) {
        McaDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Remove Cloud Model", fontWeight = FontWeight.Bold) },
            text = {
                Text("Confirm Delete ${model.modelName}. This will only remove the access configuration saved in MCA and will not affect the cloud service provider account.")
            },
            confirmButton = {
                McaButton(style = McaButtonStyle.Text,
                    onClick = {
                        confirmDelete = false
                        onDelete(model.id)
                    }
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                McaButton(style = McaButtonStyle.Text, onClick = { confirmDelete = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

private fun cloudDialogStatusMessage(message: String?): String? {
    val clean = message?.trim()?.takeIf { it.isNotBlank() } ?: return null
    return clean.takeIf {
        (it.contains("云端 API") || it.contains("cloud API", ignoreCase = true)) ||
            (it.contains("快速测试") || it.contains("quick test", ignoreCase = true)) ||
            (it.contains("请先") || it.contains("first", ignoreCase = true)) ||
            (it.contains("失败") || it.contains("failed", ignoreCase = true)) ||
            (it.contains("错误") || it.contains("error", ignoreCase = true)) ||
            (it.contains("成功") || it.contains("success", ignoreCase = true)) ||
            it.contains("Base URL", ignoreCase = true) ||
            it.contains("API Key", ignoreCase = true)
    }
}

@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.muyuchat.feature.modelhub

import com.muyuchat.core.designsystem.*

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.muyuchat.core.download.DownloadStatus
import com.muyuchat.core.download.ModelScopeHubModel
import com.muyuchat.core.download.RemoteModelFile
import com.muyuchat.core.download.RemoteModelFileKind
import com.muyuchat.core.download.fileKind
import com.muyuchat.core.download.isChatModelCandidate
import com.muyuchat.core.download.isImageModelCandidate
import com.muyuchat.core.download.isLiteRtLmModelCandidate
import com.muyuchat.core.download.isVisionModelCandidate
import com.muyuchat.core.download.kindLabel
import com.muyuchat.core.designsystem.McaMotion
import com.muyuchat.core.designsystem.McaIconSize

@Composable
internal fun MarketSection(
    state: ModelHubUiState,
    onHubQueryChange: (String) -> Unit,
    onSearchHubModels: (Boolean) -> Unit,
    onShowFiles: (ModelScopeHubModel) -> Unit,
    onOpenPage: (String) -> Unit,
    modifier: Modifier
) {
    LazyColumn(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("Searches for the Mortar Open Model. Downloads keep the directory of managed models to MCA.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = state.hubQuery,
                    onValueChange = onHubQueryChange,
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = { Text("Search Model") }
                )
                McaIconButton(
                    contentDescription = "Search",
                    onClick = { onSearchHubModels(true) },
                    enabled = !state.isBusy,
                    glyphSize = McaIconSize.L,
                ) {
                    Icon(McaIcons.Search, contentDescription = null)
                }
            }
        }
        // 搜索中显示行内加载占位；搜索完成且无结果时给出明确空态
        if (state.isBusy && state.hubModels.isEmpty()) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
        } else if (!state.isBusy && state.hubModels.isEmpty() && state.hubQuery.isNotBlank()) {
            item { EmptyCard("No models found", "Change the keyword or try again later.") }
        }
        if (state.hubModels.isNotEmpty()) {
            item { Text("Displayed ${state.hubModels.size}/${state.hubTotalCount} • Paragraph ${state.hubPage} Page", style = MaterialTheme.typography.bodySmall) }
            items(state.hubModels, key = { it.id }) { model ->
                Box(
                    modifier = Modifier.animateItem(McaMotion.fade(), McaMotion.pageSlide, McaMotion.fade())
                ) {
                    HubModelCard(
                        model = model,
                        enabled = !state.isBusy,
                        onShowFiles = { onShowFiles(model) },
                        onOpenPage = { onOpenPage(model.modelPageUrl) }
                    )
                }
            }
            item {
                McaButton(style = McaButtonStyle.Primary,
                    onClick = { onSearchHubModels(false) },
                    enabled = !state.isBusy && state.hubModels.size < state.hubTotalCount,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text("Next Page")
                }
            }
        }
    }
}

@Composable
internal fun RemoteFilesSection(
    state: ModelHubUiState,
    onImportClick: () -> Unit,
    onPauseImport: (String) -> Unit,
    onResumeImport: (String) -> Unit,
    onRepoInputChange: (String) -> Unit,
    onFetchRemoteFiles: () -> Unit,
    onDownload: (RemoteModelFile) -> Unit,
    modifier: Modifier
) {
    var fileFilter by rememberSaveable { mutableStateOf("") }
    // W9: filtering the remote file list is a per-item string scan. It only depends on the file
    // list and the filter, so a download-progress recomposition must not redo it.
    val visibleFiles = remember(state.remoteFiles, fileFilter) {
        filterRemoteModelFiles(state.remoteFiles, fileFilter)
    }
    LazyColumn(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(state.importTasks, key = { "import-${it.id}" }) { task ->
            Box(
                modifier = Modifier.animateItem(McaMotion.fade(), McaMotion.pageSlide, McaMotion.fade())
            ) {
                ModelImportProgressCard(task, onPauseImport, onResumeImport)
            }
        }
        item {
            McaButton(style = McaButtonStyle.Primary, onClick = onImportClick, enabled = !state.isBusy, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(999.dp)) {
                Icon(McaIcons.UploadFile, contentDescription = null, modifier = Modifier.size(McaIconSize.S))
                Spacer(Modifier.width(6.dp))
                Text("Import local reasoning engine")
            }
        }
        item {
            Text("Supports GGUF/LiteRT-LM files, MNN complete directories or ZIPs. Select more MNN files to include all components referenced in the configuration.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = state.repoInput,
                    onValueChange = onRepoInputChange,
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = { Text("Model ID or link") }
                )
                McaIconButton(
                    contentDescription = "Find remote reasoning files",
                    onClick = onFetchRemoteFiles,
                    enabled = !state.isBusy,
                    glyphSize = McaIconSize.L,
                ) {
                    Icon(McaIcons.Search, contentDescription = null)
                }
            }
        }
        if (state.remoteFiles.isNotEmpty()) {
            item {
                OutlinedTextField(
                    value = fileFilter,
                    onValueChange = { fileFilter = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Filter Current File") },
                    placeholder = { Text("File name, path, type or source") },
                    trailingIcon = {
                        if (fileFilter.isNotEmpty()) {
                            McaIconButton(
                                contentDescription = "Clear Filter",
                                onClick = { fileFilter = "" },
                                glyphSize = McaIconSize.L,
                            ) {
                                Icon(McaIcons.Close, contentDescription = null)
                            }
                        }
                    }
                )
            }
        }
        // 加载中优先显示读取占位，避免把“暂无文件”误当空态
        if (state.isBusy && state.remoteFiles.isEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        "Reading file list",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else if (state.remoteFiles.isEmpty()) {
            item { EmptyCard("No document available", "The list of documents can be found on the recommendations or in the square.") }
        } else if (visibleFiles.isEmpty()) {
            item { EmptyCard("No matching file", "Clears or replaces a file name, path, type keyword.") }
        } else {
            items(visibleFiles, key = { it.path }) { file ->
                Box(
                    modifier = Modifier.animateItem(McaMotion.fade(), McaMotion.pageSlide, McaMotion.fade())
                ) {
                    RemoteFileCard(file = file, enabled = !state.isBusy, onDownload = { onDownload(file) })
                }
            }
        }
    }
}

@Composable
internal fun DownloadProgressPanel(
    state: ModelHubUiState,
    onShowDetails: () -> Unit,
    onPauseDownloads: () -> Unit,
    onResumeDownloads: () -> Unit
) {
    val total = state.downloadTotalBytes
    val downloaded = state.downloadedBytes
    val progress = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
    // The animation is read only inside the draw-phase progress lambda below, so the 350 ms tween
    // never drives layout or composition; only the target float changes per download tick.
    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(durationMillis = 350),
        label = "downloadProgress"
    )
    // W9: status/percentage/size formatting is mapped from its real inputs, not rebuilt on every
    // recomposition caused by unrelated model-hub state (busy, selection, status text).
    val percentText = remember(state.downloadStatus, state.downloadPhase, progress, total) {
        when (state.downloadStatus) {
            DownloadStatus.FAILED -> "Failed"
            DownloadStatus.PAUSED -> "Paused"
            DownloadStatus.DONE -> "Completed"
            else -> when (state.downloadPhase) {
                ModelHubDownloadPhase.INSTALLING,
                ModelHubDownloadPhase.INTEGRITY_CHECK,
                ModelHubDownloadPhase.EXECUTION_CHECK -> state.downloadPhase?.label ?: "Processing"
                else -> if (total > 0L) "%.1f%%".format(progress * 100f) else "Downloading"
            }
        }
    }
    val totalText = remember(total) { if (total > 0L) formatBytes(total) else "Unknown size" }
    // 深色下给下载面板补与云端提示条一致的细描边，避免半透明容器与背景融为一体
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Column(
            modifier = Modifier.padding(start = 8.dp, end = 2.dp, top = 2.dp, bottom = 3.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    state.downloadFileName.orEmpty(),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(percentText, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                if (state.downloadStatus == DownloadStatus.RUNNING || state.downloadStatus == DownloadStatus.QUEUED) {
                    McaButton(style = McaButtonStyle.Text,
                        onClick = onPauseDownloads,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        // W9 accessibility: keep the dense look while guaranteeing a >= 44dp target.
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) { Text("Pause", style = MaterialTheme.typography.labelMedium) }
                }
                if (state.downloadStatus == DownloadStatus.PAUSED || state.downloadStatus == DownloadStatus.FAILED) {
                    McaButton(style = McaButtonStyle.Text,
                        onClick = onResumeDownloads,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) { Text(if (state.downloadStatus == DownloadStatus.FAILED) "Retry" else "Go on",
                        style = MaterialTheme.typography.labelMedium) }
                }
                McaIconButton(
                    contentDescription = "View Download Details",
                    onClick = onShowDetails,
                    modifier = Modifier.size(48.dp),
                    glyphSize = McaIconSize.S,
                ) {
                    Icon(
                        imageVector = McaIcons.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(McaIconSize.S)
                    )
                }
            }
            if (total > 0L || state.downloadStatus == DownloadStatus.FAILED ||
                state.downloadStatus == DownloadStatus.PAUSED || state.downloadStatus == DownloadStatus.DONE
            ) {
                LinearProgressIndicator(
                    progress = { animatedProgress },
                    modifier = Modifier.fillMaxWidth().height(2.dp)
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
            }
            val transferSummary = remember(
                state.downloadSpeedBytesPerSecond,
                state.downloadRemainingSeconds
            ) {
                buildString {
                    if (state.downloadSpeedBytesPerSecond > 0L) {
                        append(formatDownloadRate(state.downloadSpeedBytesPerSecond))
                    }
                    state.downloadRemainingSeconds?.let { seconds ->
                        if (isNotEmpty()) append(" · ")
                        append("Remaining balance ").append(formatDuration(seconds))
                    }
                }
            }
            AnimatedVisibility(
                visible = transferSummary.isNotEmpty() && state.downloadStatus == DownloadStatus.RUNNING,
                enter = fadeIn(animationSpec = McaMotion.fade()) +
                    expandVertically(animationSpec = McaMotion.sizeChangePx),
                exit = fadeOut(animationSpec = McaMotion.fade()) +
                    shrinkVertically(animationSpec = McaMotion.sizeChangePx)
            ) {
                Text(
                    transferSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            AnimatedVisibility(
                visible = state.downloadStatus == DownloadStatus.FAILED,
                enter = fadeIn(animationSpec = McaMotion.fade()) +
                    expandVertically(animationSpec = McaMotion.sizeChangePx),
                exit = fadeOut(animationSpec = McaMotion.fade()) +
                    shrinkVertically(animationSpec = McaMotion.sizeChangePx)
            ) {
                val failureText = remember(state.downloadFailureSource, state.statusMessage) {
                    listOfNotNull(state.downloadFailureSource?.label, state.statusMessage)
                        .joinToString("：").ifBlank { "Download failed. Check the details and try again." }
                }
                Text(
                    failureText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun DownloadDetailsDialog(
    state: ModelHubUiState,
    onDismiss: () -> Unit,
    onOpenLocalModels: () -> Unit,
    onResumeDownloads: () -> Unit
) {
    val context = LocalContext.current
    val total = state.downloadTotalBytes
    val downloaded = state.downloadedBytes
    val totalText = remember(total) { if (total > 0L) formatBytes(total) else "Unknown size" }
    val stageLabel = if (state.downloadStatus == DownloadStatus.RUNNING || state.downloadStatus == DownloadStatus.QUEUED) {
        state.downloadPhase?.label ?: state.downloadStatus.downloadStatusLabel()
    } else {
        state.downloadStatus.downloadStatusLabel()
    }
    McaDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                state.downloadFileName.orEmpty(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(modifier = Modifier.heightIn(min = 164.dp, max = 280.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "$stageLabel • Downloaded ${formatBytes(downloaded)} / $totalText",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (state.downloadStatus == DownloadStatus.FAILED) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                if (state.downloadStatus == DownloadStatus.RUNNING &&
                    (state.downloadPhase == null || state.downloadPhase == ModelHubDownloadPhase.DOWNLOADING)) {
                    Text(
                        "Current rate: " + if (state.downloadSpeedBytesPerSecond > 0L) {
                            formatDownloadRate(state.downloadSpeedBytesPerSecond)
                        } else "Estimating",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "Estimated remaining download time: " + when {
                            total <= 0L -> "Unknown total size"
                            state.downloadRemainingSeconds != null -> "About " + formatDuration(state.downloadRemainingSeconds)
                            downloaded >= total -> "Download complete, processing files"
                            else -> "Estimating"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DownloadCheckLine("Document integrity", state.downloadIntegrityStatus, state.downloadIntegrityMessage)
                DownloadCheckLine("Compatibility on this machine", state.downloadExecutionStatus, state.downloadExecutionMessage)
                if (state.downloadStatus == DownloadStatus.FAILED) {
                    state.statusMessage?.let { message ->
                        Text(message, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            if (state.downloadStatus == DownloadStatus.FAILED || state.downloadStatus == DownloadStatus.PAUSED) {
                McaButton(style = McaButtonStyle.Text, onClick = onResumeDownloads) {
                    Text(if (state.downloadStatus == DownloadStatus.FAILED) "Retry" else "Go on")
                }
            } else if (state.downloadStatus == DownloadStatus.DONE && !state.isBusy) {
                McaButton(style = McaButtonStyle.Text, onClick = onOpenLocalModels) { Text("View local models") }
            }
        },
        dismissButton = {
            McaButton(style = McaButtonStyle.Text, onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Model Download Diagnosis", downloadDiagnostics(state)))
            }) {
                // 行内图标统一 18dp，16dp 是全模块孤例
                Icon(McaIcons.ContentCopy, contentDescription = null, modifier = Modifier.size(McaIconSize.S))
                Spacer(Modifier.width(4.dp))
                Text("Copy Diagnostics")
            }
            McaButton(style = McaButtonStyle.Text, onClick = onDismiss) { Text("Close") }
        }
    )
}

private fun downloadDiagnostics(state: ModelHubUiState): String = buildString {
    appendLine("Mission:  ${state.downloadTaskId ?: "Unknown"}")
    appendLine("Documents:  ${state.downloadFileName ?: "Unknown"}")
    appendLine("Status:  ${state.downloadStatus ?: "UNKNOWN"}")
    appendLine("Phase:  ${state.downloadPhase ?: "UNKNOWN"}")
    state.downloadFailureSource?.let { appendLine("Source of failure:  $it") }
    appendLine("Progress:  ${state.downloadedBytes}/${state.downloadTotalBytes} bytes")
    appendLine("Current rate:  ${state.downloadSpeedBytesPerSecond} bytes/s")
    appendLine("Estimated remaining download time:  ${state.downloadRemainingSeconds?.let { "$it sec" } ?: "Unknown"}")
    appendLine("Document integrity:  ${state.downloadIntegrityStatus}: ${state.downloadIntegrityMessage.orEmpty()}")
    appendLine("This machine executes:  ${state.downloadExecutionStatus}: ${state.downloadExecutionMessage.orEmpty()}")
    state.statusMessage?.let { appendLine("Note:  $it") }
}

@Composable
private fun DownloadCheckLine(title: String, status: String, message: String?) {
    val normalized = status.uppercase()
    // Missing acceptance/metadata alone is internal state, not a user warning.
    if (normalized == "EXPERIMENTAL" && message.isNullOrBlank()) return
    val label = when (normalized) {
        "PASSED" -> "It's through"
        "PREFLIGHT_PASSED" -> "Pre-screened"
        "FAILED" -> "Failed"
        "PENDING" -> "Checking"
        "RUNNING" -> "Verifying"
        "EXPERIMENTAL" -> "Runtips"
        "NOT_APPLICABLE" -> "Not applicable"
        else -> "Pending examination"
    }
    val color = when (normalized) {
        "FAILED" -> MaterialTheme.colorScheme.error
        "PASSED", "PREFLIGHT_PASSED" -> MaterialTheme.colorScheme.primary
        "EXPERIMENTAL" -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        buildString {
            append(title).append("：").append(label)
            message?.takeIf { it.isNotBlank() }?.let { append(" · ").append(it) }
        },
        style = MaterialTheme.typography.labelSmall,
        color = color,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun HubModelCard(
    model: ModelScopeHubModel,
    enabled: Boolean,
    onShowFiles: () -> Unit,
    onOpenPage: () -> Unit
) {
    CardBox {
        Text(shortName(model.displayName), fontWeight = FontWeight.Bold)
        Text("${formatBytes(model.fileSizeBytes)} • Download ${model.downloads} • Collections ${model.likes} · ${model.license ?: "Unknown licence"}", style = MaterialTheme.typography.bodySmall)
        val tags = remember(model.tags) {
            model.tags.filter {
                it.contains("gguf", ignoreCase = true) ||
                    it.contains("mnn", ignoreCase = true) ||
                    it.startsWith("task:")
            }.take(3)
        }
        if (tags.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                tags.forEach { tag -> StaticStatusTag(tag.substringAfter(':')) }
            }
        }
        if (model.private || model.gated) {
            Text("The model may require login or access authorization.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            McaButton(style = McaButtonStyle.Primary, onClick = onShowFiles, enabled = enabled, modifier = Modifier.weight(1f), shape = RoundedCornerShape(999.dp)) {
                Text("Read Files")
            }
            McaButton(style = McaButtonStyle.Outlined, onClick = onOpenPage, modifier = Modifier.weight(1f), shape = RoundedCornerShape(999.dp)) {
                Text("Open Page")
            }
        }
    }
}

// Preserve chip-equivalent density without exposing click semantics.
@Composable
private fun StaticStatusTag(text: String) {
    Surface(
        modifier = Modifier.heightIn(min = 32.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(8.dp)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun RemoteFileCard(file: RemoteModelFile, enabled: Boolean, onDownload: () -> Unit) {
    val kind = file.fileKind()
    val isProjector = kind == RemoteModelFileKind.PROJECTOR
    val isLiteRtLm = file.isLiteRtLmModelCandidate()
    val isDownloadableModel =
        file.isChatModelCandidate() || file.isVisionModelCandidate() || file.isImageModelCandidate() || isProjector
    CardBox {
        Text(shortName(file.name), fontWeight = FontWeight.Bold)
        Text("${file.kindLabel()} · ${file.sizeBytes?.let(::formatBytes) ?: "Unknown size"}", style = MaterialTheme.typography.bodySmall)
        Text("Source: ${file.provider.label}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (!isDownloadableModel) {
            Text("It's a supporting document, not suitable for loading as an engine of reasoning.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        } else if (isProjector) {
            Text("When downloaded, you bind to the currently loaded local polymodular master model.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (isLiteRtLm) {
            Text("This is a stand-alone LiteRT-LM container, not GGUF; it is downloaded and registered at LiteRT-LM running time.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        McaButton(style = McaButtonStyle.Primary, onClick = onDownload, enabled = enabled && isDownloadableModel, shape = RoundedCornerShape(999.dp)) {
            Icon(McaIcons.Download, contentDescription = null, modifier = Modifier.size(McaIconSize.S))
            Spacer(Modifier.width(6.dp))
            Text(
                when {
                    isProjector -> "Download and bind"
                    isDownloadableModel -> "Download to Local"
                    else -> "Supporting documentation"
                }
            )
        }
    }
}

private fun formatDownloadRate(bytesPerSecond: Long): String = when {
    bytesPerSecond >= 1024L * 1024L * 1024L -> "%.2f GB/s".format(bytesPerSecond / (1024.0 * 1024.0 * 1024.0))
    bytesPerSecond >= 1024L * 1024L -> "%.2f MB/s".format(bytesPerSecond / (1024.0 * 1024.0))
    bytesPerSecond >= 1024L -> "%.1f KB/s".format(bytesPerSecond / 1024.0)
    else -> "${bytesPerSecond.coerceAtLeast(0L)} B/s"
}

private fun formatDuration(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    val minutes = safe / 60
    val remainSeconds = safe % 60
    val hours = minutes / 60
    val remainMinutes = minutes % 60
    return when {
        hours > 0 -> "${hours} hours ${remainMinutes} min"
        minutes > 0 -> "${minutes} min ${remainSeconds} sec"
        else -> "${remainSeconds} sec"
    }
}

private fun DownloadStatus?.downloadStatusLabel(): String = when (this) {
    DownloadStatus.QUEUED -> "Queued"
    DownloadStatus.RUNNING -> "Downloading"
    DownloadStatus.PAUSED -> "Paused"
    DownloadStatus.FAILED -> "Failed, please see the reason and try again"
    DownloadStatus.DONE -> "Imported local model"
    null -> "Preparing"
}

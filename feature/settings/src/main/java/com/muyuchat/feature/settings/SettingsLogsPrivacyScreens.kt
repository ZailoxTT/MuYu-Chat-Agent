package com.muyuchat.feature.settings

import com.muyuchat.core.designsystem.*

import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.muyuchat.core.designsystem.McaMotion
import com.muyuchat.core.telemetry.RuntimeMetrics
import kotlinx.coroutines.launch

private const val MAX_VISIBLE_RUNTIME_LOGS = 10
private const val MAX_VISIBLE_AGENT_LOGS = 10

@Composable
fun LogsApiScreen(
    state: SettingsUiState,
    onRefreshLogs: () -> Unit,
    onRefreshDiagnostics: () -> Unit,
    onExportDiagnostics: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    // W9-1: derive the bounded visible windows once per list value. `asReversed()` allocates and
    // `takeLast` walks the list; doing it in composition rebuilt both on every unrelated update.
    val visibleLogs = remember(state.logs) {
        state.logs.takeLast(MAX_VISIBLE_RUNTIME_LOGS).asReversed()
    }
    val visibleAgentLogs = remember(state.agentLogs) {
        state.agentLogs.take(MAX_VISIBLE_AGENT_LOGS)
    }
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { Text("Log/diagnosis", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                McaButton(style = McaButtonStyle.Primary, onClick = onRefreshLogs, modifier = Modifier.weight(1f)) {
                    Icon(McaIcons.Refresh, contentDescription = null)
                    Text("Refresh", modifier = Modifier.padding(start = 6.dp))
                }
                McaButton(style = McaButtonStyle.Primary, onClick = onRefreshDiagnostics, modifier = Modifier.weight(1f)) {
                    Icon(McaIcons.Description, contentDescription = null)
                    Text("Generate diagnostics", modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                McaButton(style = McaButtonStyle.Primary,
                    onClick = {
                        scope.launch {
                            clipboard.setClipEntry(
                                ClipEntry(ClipData.newPlainText("MCA Diagnostic Report", state.diagnosticReport))
                            )
                        }
                    },
                    enabled = state.diagnosticReport.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(McaIcons.ContentCopy, contentDescription = null)
                    Text("Copy", modifier = Modifier.padding(start = 6.dp))
                }
                McaButton(style = McaButtonStyle.Primary,
                    onClick = onExportDiagnostics,
                    enabled = state.diagnosticReport.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(McaIcons.FileDownload, contentDescription = null)
                    Text("Export", modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
        if (state.logs.isEmpty() && state.agentLogs.isEmpty() && state.diagnosticReport.isBlank()) {
            item { LogsEmptyState() }
        }
        if (state.diagnosticReport.isNotBlank()) {
            item {
                InfoCard(
                    title = "Diagnostic reports",
                    primary = "Generated, can copy or export",
                    secondary = "The report contains engines, models, memory, parameters and recent errors, which are not shown directly by default."
                )
            }
        }
        if (state.logs.isNotEmpty()) {
            item {
                Text(
                    "Run history · ${visibleLogs.size} of ${state.logs.size}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            items(visibleLogs) { log ->
                // W9-1: number formatting and KB conversion run once per metrics row, not on every
                // recomposition of this page (the page also observes live runtime state).
                val row = remember(log) { runtimeLogRowPresentation(log) }
                Box(
                    modifier = Modifier.animateItem(McaMotion.fade(), McaMotion.pageSlide, McaMotion.fade())
                ) {
                    InfoCard(
                        title = row.title,
                        primary = row.primary,
                        secondary = row.secondary
                    )
                }
            }
        }
        if (state.agentLogs.isNotEmpty()) {
            item {
                Text(
                    "Agent activity · ${visibleAgentLogs.size} of ${state.agentLogs.size}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            items(visibleAgentLogs) { log ->
                val primary = remember(log) { log.take(120) }
                Box(
                    modifier = Modifier.animateItem(McaMotion.fade(), McaMotion.pageSlide, McaMotion.fade())
                ) {
                    InfoCard(
                        title = "Automatic tuning",
                        primary = primary,
                        secondary = "The complete record is kept on this machine only and can be exported as required."
                    )
                }
            }
        }
    }
}

@Composable
fun PrivacyDataScreen(
    state: SettingsUiState,
    onClearChatHistory: () -> Unit,
    onClearImageLibrary: () -> Unit,
    onClearFileLibrary: () -> Unit,
    onPersistentPrefixCacheEnabledChanged: (Boolean) -> Unit,
    onClearPersistentPrefixCache: () -> Unit,
    modifier: Modifier = Modifier
) {
    var confirmClearChats by rememberSaveable { mutableStateOf(false) }
    var confirmClearImages by rememberSaveable { mutableStateOf(false) }
    var confirmClearFiles by rememberSaveable { mutableStateOf(false) }
    var confirmClearPersistentPrefixCache by rememberSaveable { mutableStateOf(false) }
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { Text("Privacy and data", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
        item {
            InfoCard(
                title = "Memory management",
                primary = "The assistant memory portal has been set aside",
                secondary = "The current version provides the assistant side memory switch; this will be the place to focus on looking at, editing and removing the memory."
            )
        }
        item {
            val localDataText = remember(state.imageAssetBytes, state.fileAssetBytes) {
                "Picture occupation ${formatBytes(state.imageAssetBytes)} • Index of documents ${formatBytes(state.fileAssetBytes)}. When using cloud-based models, messages, pictures and enabling context are transmitted according to the selected server interface rules."
            }
            InfoCard(
                title = "Local Data",
                primary = "${state.chatSessionCount} chats · ${state.imageAssetCount} images · ${state.fileAssetCount} files",
                secondary = localDataText
            )
        }
        item {
            InfoCard(
                title = "Index to the File Library",
                primary = if (state.fileAssetCount > 0) "Indexed ${state.fileAssetCount} A file" else "No index for files available",
                secondary = "Uploaded text, Markdown, JSON, code files are saved as an index to this machine text, allowing for re-adding from the input box to the current chat."
            )
        }
        item {
            PersistentPrefixCacheCard(
                enabled = state.persistentPrefixCacheEnabled,
                entryCount = state.persistentPrefixCacheEntryCount,
                bytes = state.persistentPrefixCacheBytes,
                busy = state.cleanupBusy.persistentPrefixCache,
                confirmClear = confirmClearPersistentPrefixCache,
                onEnabledChanged = onPersistentPrefixCacheEnabledChanged,
                onRequestClear = {
                    if (confirmClearPersistentPrefixCache) {
                        confirmClearPersistentPrefixCache = false
                        onClearPersistentPrefixCache()
                    } else {
                        confirmClearPersistentPrefixCache = true
                    }
                }
            )
        }
        item {
            PrivacyCleanupCard(
                chatSessionCount = state.chatSessionCount,
                imageAssetCount = state.imageAssetCount,
                fileAssetCount = state.fileAssetCount,
                chatHistoryBusy = state.cleanupBusy.chatHistory,
                imageLibraryBusy = state.cleanupBusy.imageLibrary,
                fileLibraryBusy = state.cleanupBusy.fileLibrary,
                confirmClearChats = confirmClearChats,
                confirmClearImages = confirmClearImages,
                confirmClearFiles = confirmClearFiles,
                onRequestClearChats = {
                    if (confirmClearChats) {
                        confirmClearChats = false
                        onClearChatHistory()
                    } else {
                        confirmClearChats = true
                        confirmClearImages = false
                        confirmClearFiles = false
                    }
                },
                onRequestClearImages = {
                    if (confirmClearImages) {
                        confirmClearImages = false
                        onClearImageLibrary()
                    } else {
                        confirmClearImages = true
                        confirmClearChats = false
                        confirmClearFiles = false
                    }
                },
                onRequestClearFiles = {
                    if (confirmClearFiles) {
                        confirmClearFiles = false
                        onClearFileLibrary()
                    } else {
                        confirmClearFiles = true
                        confirmClearChats = false
                        confirmClearImages = false
                    }
                }
            )
        }
    }
}

@Composable
private fun PersistentPrefixCacheCard(
    enabled: Boolean,
    entryCount: Int,
    bytes: Long,
    busy: Boolean,
    confirmClear: Boolean,
    onEnabledChanged: (Boolean) -> Unit,
    onRequestClear: () -> Unit
) {
    val usageText = remember(entryCount, bytes) {
        "Cache Item $entryCount · Occupation ${formatBytes(bytes)}"
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Switch stays on the title row; the description below keeps the full card width.
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Prefix Cache for Enduring", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(12.dp))
                    McaSwitch(
                        checked = enabled,
                        onCheckedChange = if (busy) null else onEnabledChanged,
                        enabled = !busy,
                        contentDescription = "Prefix Cache for Enduring"
                    )
                }
                Text(
                    "Saves the prefix KV cache in this machine to reduce duplicate prefills.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                usageText,
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                "Only caches fixed system hints and role setting prefixes and saves them only on this machine; messages, attachments and other request ranges in each request will not be written in the cache.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            McaButton(style = McaButtonStyle.Text,
                onClick = onRequestClear,
                loading = busy,
                loadingIndicatorColor = MaterialTheme.colorScheme.primary,
                enabled = entryCount > 0 && !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (confirmClear) "Confirming the unprecedented pretence of the cache" else "Quite unprecedented")
            }
        }
    }
}

@Composable
private fun PrivacyCleanupCard(
    chatSessionCount: Int,
    imageAssetCount: Int,
    fileAssetCount: Int,
    chatHistoryBusy: Boolean,
    imageLibraryBusy: Boolean,
    fileLibraryBusy: Boolean,
    confirmClearChats: Boolean,
    confirmClearImages: Boolean,
    confirmClearFiles: Boolean,
    onRequestClearChats: () -> Unit,
    onRequestClearImages: () -> Unit,
    onRequestClearFiles: () -> Unit
) {
    val anyBusy = chatHistoryBusy || imageLibraryBusy || fileLibraryBusy
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Cleaning capacity", fontWeight = FontWeight.Bold)
            Text("Clean-up only affects MCA on-line data; model files and cloud-end API configuration will not be deleted.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                McaButton(style = McaButtonStyle.Text,
                    onClick = onRequestClearChats,
                    loading = chatHistoryBusy,
                    loadingIndicatorColor = MaterialTheme.colorScheme.primary,
                    enabled = chatSessionCount > 0 && !anyBusy,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (confirmClearChats) "Confirm empty chat" else "Clear Chat")
                }
                McaButton(style = McaButtonStyle.Text,
                    onClick = onRequestClearImages,
                    loading = imageLibraryBusy,
                    loadingIndicatorColor = MaterialTheme.colorScheme.primary,
                    enabled = imageAssetCount > 0 && !anyBusy,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (confirmClearImages) "Confirm emptied pictures" else "Empty Pictures")
                }
            }
            McaButton(style = McaButtonStyle.Text,
                onClick = onRequestClearFiles,
                loading = fileLibraryBusy,
                loadingIndicatorColor = MaterialTheme.colorScheme.primary,
                enabled = fileAssetCount > 0 && !anyBusy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (confirmClearFiles) "Confirm empty file library" else "Empty File Library")
            }
            Text(
                "Picture cleanup removes a copy of the local image managed by MCA; the file library clears only text indexes saved by MCA and does not remove the external original file.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun ExperimentsScreen(
    state: SettingsUiState,
    modifier: Modifier = Modifier
) {
    // W9-1: the vision-readiness flag is a scan over the whole native stats JSON. Cache it by the
    // full JSON value so recompositions that only change unrelated settings do not rescan it.
    val visionReady = remember(state.nativeStatsJson) {
        state.nativeStatsJson.contains("\"visionReady\":true")
    }
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { Text("Experimental features", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
        item {
            InfoCard(
                title = "Local raw maps",
                primary = "Experimental features",
                secondary = "The speed of the local living map depends on the equipment, model package and resolution; the generation task should be displayed on the photo page in a state, time-consuming, cancelled and failed."
            )
        }
        item {
            InfoCard(
                title = "Local Multimodular",
                primary = if (visionReady) "Visual Runner Ready" else "MNN multimodule package or GGUF +mmproj required",
                secondary = "Not all text models are visible; MNN requires a complete multimodular package, and GGUF requires a matching visual projector."
            )
        }
        item {
            InfoCard(
                title = "Web search",
                primary = if (state.webSearch.configured) "Configured: ${state.webSearch.providerLabel}" else "Need to configure web search pages",
                secondary = "You can be triggered by the assistant's default switch or by entering a box-based wheel switch. MCA displays the source card and only injects the search summary into the current wheel."
            )
        }
        item {
            InfoCard(
                title = "Tools / MCP",
                primary = "Subsequent expansion",
                secondary = "The current priority is to stabilize the main lines of the MCA local model, API service and assistant role cards."
            )
        }
    }
}

/**
 * W9-1: presentation for one runtime metrics row. Formatting and KB/MB conversion are evaluated
 * once per row value inside `remember`, not on every recomposition of the logs page.
 */
private class RuntimeLogRowPresentation(
    val title: String,
    val primary: String,
    val secondary: String
)

private fun runtimeLogRowPresentation(log: RuntimeMetrics): RuntimeLogRowPresentation {
    val rssKb = log.processRssKb.takeIf { it > 0L }
    return RuntimeLogRowPresentation(
        title = shortName(log.model).ifBlank { "Run Record" },
        primary = "Speed ${"%.2f".format(log.decodeTps)} Token/s First token ${log.ttftMs} ms",
        secondary = "Output ${log.genTokens} · RSS ${formatKb(rssKb ?: log.nativePssKb)} · PSS ${formatKb(log.nativePssKb)}"
    )
}

/**
 * Empty state for the logs/diagnostics tab. Without it the tab was a wall of blank background under
 * four buttons, which reads as a broken screen rather than "nothing captured yet".
 */
@Composable
private fun LogsEmptyState() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                McaIcons.Description,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.size(32.dp)
            )
            Text(
                "No running log at this time",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "Tap to refresh the logs of running the machine; generate diagnostics to collect engine and equipment information to facilitate the sorting of problems.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

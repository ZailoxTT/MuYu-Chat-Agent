package com.muyuchat.feature.settings

import com.muyuchat.core.designsystem.*

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.muyuchat.core.telemetry.SystemLoadReader
import com.muyuchat.core.telemetry.SystemLoadSnapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

@Composable
fun RuntimeScreen(
    state: SettingsUiState,
    modifier: Modifier = Modifier,
    offlineTranslationStatus: String = "Not installed",
    offlineTranslationInstalled: Boolean = false,
    offlineTranslationInstalling: Boolean = false,
    offlineTranslationDownloading: Boolean = false,
    offlineTranslationDownloadProgress: Float? = null,
    onImportOfflineTranslation: () -> Unit = {},
    onCancelOfflineTranslationImport: () -> Unit = {},
    onDownloadOfflineTranslation: () -> Unit = {},
    onCancelOfflineTranslationDownload: () -> Unit = {},
    onCheckUpdate: () -> Unit = {},
    onDownloadUpdate: () -> Unit = {},
    onInstallUpdate: () -> Unit = {},
    onOpenRelease: () -> Unit = {},
    onAutoCheckChanged: (Boolean) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    // P08/W9-1: the native stats JSON is parsed once per distinct full value. The previous
    // composition-time JSONObject(...) ran on every system-load tick (1 Hz) and on every
    // download-progress recomposition, which is exactly the parse-on-recompose cost this slice
    // removes. The key is the complete JSON value, never the loaded model id.
    val nativeStats = remember(state.nativeStatsJson) {
        runtimeNativeStatsPresentation(state.nativeStatsJson)
    }
    // W9-1: the translation status is a small string, but its keyword scan belongs to a mapping
    // step keyed by the status value, not to every recomposition of the scrollable runtime list.
    val offlineStatus = remember(offlineTranslationStatus) {
        RuntimeOfflineTranslationStatus(
            needsAttention = (offlineTranslationStatus.contains("失败") || offlineTranslationStatus.contains("failed", ignoreCase = true)) ||
                (offlineTranslationStatus.contains("错误") || offlineTranslationStatus.contains("error", ignoreCase = true)),
            downloadFailed = (offlineTranslationStatus.contains("下载失败") || offlineTranslationStatus.contains("download failed", ignoreCase = true))
        )
    }
    var systemLoad by remember { mutableStateOf(SystemLoadSnapshot()) }
    LaunchedEffect(lifecycleOwner) {
        val reader = SystemLoadReader(context.applicationContext)
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                systemLoad = withContext(Dispatchers.IO) { reader.read() }
                delay(1000L)
            }
        }
    }
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { Text("Run Status", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Offline image alert translation. Hy-MT2", fontWeight = FontWeight.SemiBold)
                Text(
                    offlineTranslationStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (offlineStatus.needsAttention) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                if (offlineTranslationDownloading) {
                    val progress = offlineTranslationDownloadProgress?.takeIf { it.isFinite() }?.coerceIn(0f, 1f)
                    if (progress == null) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        Text("Download progress ${(progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (offlineTranslationDownloading || !offlineTranslationInstalled) {
                        McaButton(style = McaButtonStyle.Primary,
                            onClick = if (offlineTranslationDownloading) onCancelOfflineTranslationDownload else onDownloadOfflineTranslation,
                            enabled = offlineTranslationDownloading || !offlineTranslationInstalling,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(if (offlineTranslationDownloading) McaIcons.Close else McaIcons.Download, contentDescription = null)
                            Text(
                                if (offlineTranslationDownloading) "Cancel Download" else if (offlineStatus.downloadFailed) "Retry Download" else "Download",
                                modifier = Modifier.padding(start = 6.dp)
                            )
                        }
                    } else {
                        Text(
                            "Installed",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    McaButton(style = McaButtonStyle.Outlined,
                        onClick = if (offlineTranslationInstalling) onCancelOfflineTranslationImport else onImportOfflineTranslation,
                        enabled = !offlineTranslationDownloading,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(if (offlineTranslationInstalling) McaIcons.Close else McaIcons.FileDownload, contentDescription = null)
                        Text(if (offlineTranslationInstalling) "Cancel import" else "Local Import", modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
        }
        item {
            AppUpdateCard(
                state = state.appUpdate,
                onCheckUpdate = onCheckUpdate,
                onDownloadUpdate = onDownloadUpdate,
                onInstallUpdate = onInstallUpdate,
                onOpenRelease = onOpenRelease,
                onAutoCheckChanged = onAutoCheckChanged
            )
        }
        item {
            val modelText = remember(state.stats.modelPath, state.stats.loaded, nativeStats) {
                RuntimeModelText(
                    name = state.stats.modelPath?.substringAfterLast('/') ?: "Not loaded",
                    details = if (state.stats.loaded) {
                        buildString {
                            append("The model is loaded.")
                            append(nativeStats.componentSummary)
                        }
                    } else {
                        "Please load the model first on the model page."
                    }
                )
            }
            InfoCard(
                "Current Model",
                modelText.name,
                modelText.details
            )
        }
        item {
            val performanceText = remember(state.stats) {
                RuntimePerformanceText(
                    primary = "First token ${state.stats.ttftMs} ms. Speed ${"%.2f".format(state.stats.decodeTps)} token/s",
                    secondary = "Outputd ${state.stats.completionTokens} A clip. Enter the approximation ${state.stats.promptTokens} Token."
                )
            }
            InfoCard("Performance", performanceText.primary, performanceText.secondary)
        }
        item {
            val memoryText = remember(state.stats) {
                val rssKb = state.stats.processRssKb.takeIf { it > 0L }
                RuntimeMemoryText(
                    primary = "RSS ${formatKb(rssKb ?: state.stats.nativePssKb)} · PSS ${formatKb(state.stats.nativePssKb)}",
                    secondary = "Native stacks ${formatKb(state.stats.nativeHeapKb)} :: Java stack ${formatKb(state.stats.javaHeapKb)} • System availability ${formatKb(state.stats.availMemKb)} :: Operational budget ${formatKb(state.stats.modelMemoryBudgetKb)}"
                )
            }
            InfoCard("Memory", memoryText.primary, memoryText.secondary)
        }
        item {
            val cpu = systemLoad.systemCpuPercent?.let { "$it%" } ?: "Unavailable"
            val processCpu = systemLoad.processCpuPercent?.let { "$it%" } ?: "Unavailable"
            val memory = if (systemLoad.memoryTotalBytes > 0L) {
                "${formatBytes(systemLoad.memoryUsedBytes)} / ${formatBytes(systemLoad.memoryTotalBytes)}"
            } else {
                "Unavailable"
            }
            val gpu = systemLoad.gpuPercent?.let { "$it%" } ?: "Unavailable"
            val npu = systemLoad.npuPercent?.let { "$it%" } ?:
                if (nativeStats.npuExecutionProven) "Implemented (no open occupancy rate)" else "Unavailable"
            InfoCard(
                "Real-time Load",
                "CPU $cpu :: Process $processCpu • Memory $memory",
                "GPU $gpu${systemLoad.gpuSource?.let { " ($it)" }.orEmpty()} · NPU $npu"
            )
        }
        item {
            val error = state.stats.lastError
            val diagnosticText = remember(error) {
                RuntimeDiagnosticText(
                    title = if (error.isNullOrBlank()) "Diagnostics" else "Recent issues",
                    primary = if (error.isNullOrBlank()) "Run normal" else friendlyError(error),
                    secondary = if (error.isNullOrBlank()) {
                        "If you want to be miscalculated, you can export the complete diagnosis to Logs and Interfaces."
                    } else {
                        "Complete information has been kept in the diagnostic report."
                    }
                )
            }
            InfoCard(
                title = diagnosticText.title,
                primary = diagnosticText.primary,
                secondary = diagnosticText.secondary
            )
        }
    }
}

private class RuntimeOfflineTranslationStatus(
    val needsAttention: Boolean,
    val downloadFailed: Boolean
)

/** Presentation-only projection of the runtime stats cards; computed once per stats value. */
private class RuntimeModelText(val name: String, val details: String)

private class RuntimePerformanceText(val primary: String, val secondary: String)

private class RuntimeMemoryText(val primary: String, val secondary: String)

private class RuntimeDiagnosticText(val title: String, val primary: String, val secondary: String)

/**
 * W9-1/P08: parse the native runtime stats JSON once per distinct full value.
 *
 * This deliberately keys off the whole JSON string (not the loaded model id): the renderer can
 * publish new component backend selections without the model id changing. Runs outside composition
 * in a `remember`, so the 1 Hz system-load sampler and download-progress updates no longer trigger
 * a JSON parse.
 */
private class RuntimeNativeStatsPresentation(
    val componentSummary: String,
    val npuExecutionProven: Boolean
)

private fun runtimeNativeStatsPresentation(json: String): RuntimeNativeStatsPresentation {
    val root = runCatching { JSONObject(json) }.getOrNull()
    val components = root?.optJSONObject("componentBackends")
    val componentSummary = buildString {
        for ((componentId, label) in listOf("llm" to "LLM", "vision" to "Visual", "audio" to "Audio")) {
            val component = components?.optJSONObject(componentId) ?: continue
            val selected = (component.opt("selected") as? String)
                ?.takeIf { it.isNotBlank() } ?: when (component.optString("selectionSource")) {
                "sdk_model_default" -> "SDK or model default"
                "not_submitted" -> "Not submitted"
                else -> "Unknown"
            }
            val actual = (component.opt("actual") as? String)
                ?.takeIf { it.isNotBlank() && !it.equals("unknown", ignoreCase = true) } ?: "Unknown"
            append('\n').append(label).append(": Selection ").append(selected)
                .append(";actual ").append(actual)
        }
    }
    return RuntimeNativeStatsPresentation(
        componentSummary = componentSummary,
        npuExecutionProven = root?.optBoolean("npuExecutionProven", false) ?: false
    )
}

private class AppUpdateStatusPresentation(
    val checking: Boolean,
    val downloading: Boolean,
    val verifying: Boolean,
    val readyToInstall: Boolean,
    val hasUpdate: Boolean,
    val statusLabel: String,
    val statusIsError: Boolean
)

/**
 * W9-1: the update card used to re-scan the status/notes strings on every recomposition
 * (download progress can update several times per second). Map it once per status value instead.
 */
private fun appUpdateStatusPresentation(status: String, canDownload: Boolean): AppUpdateStatusPresentation {
    val normalizedStatus = status.trim().uppercase()
    val checking = normalizedStatus == "CHECKING" || normalizedStatus.contains("检查")
    val downloading = normalizedStatus == "DOWNLOADING" || normalizedStatus.contains("下载")
    val verifying = normalizedStatus == "VERIFYING" || normalizedStatus.contains("校验")
    val readyToInstall = normalizedStatus == "READY_TO_INSTALL" ||
        normalizedStatus == "READY" ||
        (normalizedStatus.contains("可安装") || normalizedStatus.contains("ready to install", ignoreCase = true))
    val updateAvailable = normalizedStatus == "AVAILABLE" || (normalizedStatus.contains("可更新") || normalizedStatus.contains("update available", ignoreCase = true))
    val retryableDownload = canDownload && normalizedStatus == "ERROR"
    return AppUpdateStatusPresentation(
        checking = checking,
        downloading = downloading,
        verifying = verifying,
        readyToInstall = readyToInstall,
        hasUpdate = (updateAvailable && canDownload) || retryableDownload || downloading || verifying || readyToInstall,
        statusLabel = when (normalizedStatus) {
            "IDLE" -> "Unchecked"
            "CHECKING" -> "Checking"
            "UP_TO_DATE" -> "It's the latest steady edition"
            "AVAILABLE" -> "Available Updates"
            "DOWNLOADING" -> "Downloading"
            "VERIFYING" -> "Verifying"
            "READY_TO_INSTALL" -> "Ready to install"
            "ERROR" -> "Failed"
            else -> status.ifBlank { "Unchecked" }
        },
        statusIsError = normalizedStatus == "ERROR" || (normalizedStatus.contains("失败") || normalizedStatus.contains("failed", ignoreCase = true))
    )
}

@Composable
private fun AppUpdateCard(
    state: AppUpdateSettingsUiState,
    onCheckUpdate: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onInstallUpdate: () -> Unit,
    onOpenRelease: () -> Unit,
    onAutoCheckChanged: (Boolean) -> Unit
) {
    val presentation = remember(state.status, state.canDownload) {
        appUpdateStatusPresentation(state.status, state.canDownload)
    }
    val statusLabel = presentation.statusLabel
    val checking = presentation.checking
    val downloading = presentation.downloading
    val verifying = presentation.verifying
    val readyToInstall = presentation.readyToInstall
    val hasUpdate = presentation.hasUpdate
    val notes = remember(state.releaseNotes) {
        state.releaseNotes.trim().let { value ->
            if (value.length > 1200) value.take(1197).trimEnd() + "..." else value
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Switch on the title row; at 2.0x font scale a vertically centred switch used to sit
            // on top of the two-line description.
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Apply Updates", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(12.dp))
                    McaSwitch(
                        checked = state.autoCheckEnabled,
                        onCheckedChange = onAutoCheckChanged,
                        contentDescription = "Apply Updates"
                    )
                }
                Text(
                    "Check and install a steady update from the official GitHub Releases.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                InfoLine(
                    label = "Current Version",
                    value = state.currentVersionName.ifBlank { "Unknown" },
                )
                InfoLine(
                    label = "Latest version",
                    value = state.latestVersionName ?: "Not yet checked",
                )
            }
            if (!state.latestTitle.isNullOrBlank()) {
                Text(state.latestTitle.orEmpty(), fontWeight = FontWeight.SemiBold)
            }
            Text(
                "Status: $statusLabel",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (state.lastCheckedText.isNotBlank()) {
                Text(
                    "Last check: ${state.lastCheckedText}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (state.apkSizeText.isNotBlank()) {
                Text(
                    if (state.downloadTotalBytes > 0L && state.downloadedBytes > 0L) {
                        "Installation package: ${state.apkSizeText} • Downloaded ${formatBytes(state.downloadedBytes)} / ${formatBytes(state.downloadTotalBytes)}"
                    } else {
                        "Installation package: ${state.apkSizeText}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            state.message?.takeIf { it.isNotBlank() }?.let { message ->
                Text(
                    message,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (presentation.statusIsError) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            if (notes.isNotBlank()) {
                ReleaseNotes(notes)
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                McaButton(style = McaButtonStyle.Primary,
                    onClick = onCheckUpdate,
                    enabled = !checking && !downloading && !verifying && !readyToInstall,
                    modifier = Modifier.weight(1f)
                ) {
                    // Same-size spinner while checking keeps button geometry and adds busy feedback.
                    if (checking) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(McaIcons.Refresh, contentDescription = null)
                    }
                    Text("Inspection", modifier = Modifier.padding(start = 6.dp))
                }
                McaButton(style = McaButtonStyle.Primary,
                    onClick = onDownloadUpdate,
                    enabled = hasUpdate && !checking && !downloading && !verifying && !readyToInstall,
                    modifier = Modifier.weight(1f)
                ) {
                    // Same-size spinner while downloading; the label and button size are unchanged.
                    if (downloading) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(McaIcons.Download, contentDescription = null)
                    }
                    Text("Download", modifier = Modifier.padding(start = 6.dp))
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                McaButton(style = McaButtonStyle.Outlined,
                    onClick = onInstallUpdate,
                    enabled = readyToInstall && !verifying,
                    modifier = Modifier.weight(1f)
                ) {
                    // Same-size spinner while verifying the downloaded update.
                    if (verifying) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(McaIcons.InstallMobile, contentDescription = null)
                    }
                    Text("Install", modifier = Modifier.padding(start = 6.dp))
                }
                McaButton(style = McaButtonStyle.Outlined,
                    onClick = onOpenRelease,
                    enabled = state.releaseUrl.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(McaIcons.OpenInNew, contentDescription = null)
                    Text("Release", modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}

private enum class ReleaseNoteKind { HEADING, SECTION, BULLET, BODY }

private data class ReleaseNoteLine(val kind: ReleaseNoteKind, val text: String)

private val releaseNoteTableRule = Regex("^[|\\s:-]*-[|\\s:-]*$")

/**
 * GitHub release bodies arrive as Markdown. Rendering the raw text (`#`, `##`, `-`, `| a | b |`)
 * in the update card reads as broken copy, so flatten the subset the project actually writes:
 * headings become section labels, bullets stay bullets, hard-wrapped body lines merge into one
 * paragraph and pipe tables become label/value lines. The version heading is dropped because the
 * card already shows the version above.
 */
private fun releaseNoteLines(raw: String): List<ReleaseNoteLine> {
    val lines = mutableListOf<ReleaseNoteLine>()
    val rawLines = raw.lineSequence().toList()
    for ((index, rawLine) in rawLines.withIndex()) {
        val line = rawLine.trimEnd()
        val indent = line.length - line.trimStart().length
        val trimmed = line.trim()
        if (trimmed.isEmpty()) continue
        if (releaseNoteTableRule.matches(trimmed)) continue
        if (trimmed.startsWith("|") && trimmed.endsWith("|")) {
            // A row followed by a separator is the table header; the card does not need it.
            val nextIsRule = rawLines.getOrNull(index + 1)?.trim()?.let(releaseNoteTableRule::matches) == true
            if (nextIsRule) continue
            val cells = trimmed.trim('|').split('|').map { releaseNoteText(it) }.filter { it.isNotBlank() }
            if (cells.isNotEmpty()) lines += ReleaseNoteLine(ReleaseNoteKind.BODY, cells.joinToString(": "))
            continue
        }
        val section = when {
            trimmed.startsWith("#### ") -> trimmed.removePrefix("#### ")
            trimmed.startsWith("### ") -> trimmed.removePrefix("### ")
            trimmed.startsWith("## ") -> trimmed.removePrefix("## ")
            else -> null
        }
        if (section != null) {
            lines += ReleaseNoteLine(ReleaseNoteKind.SECTION, releaseNoteText(section))
            continue
        }
        if (trimmed.startsWith("# ")) continue
        val bullet = when {
            trimmed.startsWith("- ") -> trimmed.drop(2)
            trimmed.startsWith("* ") -> trimmed.drop(2)
            trimmed.startsWith("• ") -> trimmed.drop(2)
            else -> null
        }
        if (bullet != null) {
            lines += ReleaseNoteLine(ReleaseNoteKind.BULLET, releaseNoteText(bullet))
            continue
        }
        val continuation = indent >= 2 && lines.isNotEmpty() &&
            (lines.last().kind == ReleaseNoteKind.BULLET || lines.last().kind == ReleaseNoteKind.BODY)
        if (continuation) {
            val previous = lines.last()
            lines[lines.size - 1] = previous.copy(text = previous.text + " " + releaseNoteText(trimmed))
            continue
        }
        if (lines.isNotEmpty() && lines.last().kind == ReleaseNoteKind.BODY) {
            val previous = lines.last()
            lines[lines.size - 1] = previous.copy(text = previous.text + " " + releaseNoteText(trimmed))
        } else {
            lines += ReleaseNoteLine(ReleaseNoteKind.BODY, releaseNoteText(trimmed))
        }
    }
    return lines.take(60)
}

private fun releaseNoteText(value: String): String = value
    .replace(Regex("\\*\\*(.+?)\\*\\*"), "$1")
    .replace(Regex("__(.+?)__"), "$1")
    .replace(Regex("`(.+?)`"), "$1")
    .replace(Regex("\\[(.+?)]\\((.+?)\\)"), "$1")
    .trim()

private const val RELEASE_NOTES_COLLAPSED_LINES = 6

@Composable
internal fun ReleaseNotes(notes: String) {
    val lines = remember(notes) { releaseNoteLines(notes) }
    if (lines.isEmpty()) return
    // A full changelog is long; rendering every line on the first frame is both a scan problem and
    // the main composition cost when settings opens. Show a digest and expand on demand.
    var expanded by rememberSaveable(notes) { mutableStateOf(false) }
    val visibleLines = if (expanded) lines else lines.take(RELEASE_NOTES_COLLAPSED_LINES)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text("Update Notes", fontWeight = FontWeight.SemiBold)
        visibleLines.forEach { line ->
            when (line.kind) {
                ReleaseNoteKind.SECTION -> Text(
                    line.text,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 6.dp)
                )
                ReleaseNoteKind.BULLET -> Row(verticalAlignment = Alignment.Top) {
                    Text("•", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(6.dp))
                    Text(line.text, style = MaterialTheme.typography.bodySmall)
                }
                else -> Text(
                    line.text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (lines.size > RELEASE_NOTES_COLLAPSED_LINES) {
            McaButton(style = McaButtonStyle.Text, onClick = { expanded = !expanded }) {
                Text(if (expanded) "Collapse" else "Expand All")
            }
        }
    }
}

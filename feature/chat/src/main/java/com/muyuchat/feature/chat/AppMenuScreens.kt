package com.muyuchat.feature.chat

import com.muyuchat.core.designsystem.McaIcons
// The application menu pages, moved verbatim out of ChatScreen.kt.
//
// ChatScreen.kt held four unrelated page domains. The image workspace and the assistant auxiliary
// screens have already left; this is the third -- the full-screen app menu, its cards and rows,
// the MCA logo mark, and the animated assistant mark that the chat header also uses. Nothing here
// is new code: one contiguous block was cut from ChatScreen.kt and pasted unchanged.
//
// Five declarations widened from private to internal because ChatScreen.kt still calls them, and
// two more widened the other way: displayModelName and ChatUiState.imageTaskSummary stayed in
// ChatScreen.kt but are called from here. Kotlin has no package-private scope, so either
// direction needs internal.
//
// This file is also where appMenuPageEnter lives, the slide-and-fade transition the menu pages
// use. It sat inside the block, so it travelled with it.
//
// The import list is the one from ChatScreen.kt, copied whole rather than trimmed: unused imports
// are warnings in Kotlin, and copying them keeps the move mechanical instead of making it a
// judgement call about which imports each declaration still needs.

import com.muyuchat.core.designsystem.McaButton
import com.muyuchat.core.designsystem.McaButtonStyle
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import com.muyuchat.feature.chat.ImeAwareAlertDialog as AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muyuchat.core.designsystem.McaIconButton
import com.muyuchat.core.designsystem.mcaPressScale
import com.muyuchat.core.designsystem.McaIconSize

@Composable
internal fun McaAppMenuPage(
    onOpenQuickStart: () -> Unit,
    onOpenBackgroundSettings: () -> Unit,
    state: ChatUiState,
    onClose: () -> Unit,
    onOpenModels: () -> Unit,
    onOpenAgent: () -> Unit,
    onOpenApi: () -> Unit,
    onOpenSettings: () -> Unit,
    onRequestContextCompression: () -> Unit,
    onUndoContextSummary: () -> Unit,
    onSearchContextSummarySources: (String) -> List<ContextSummaryEvidenceUiItem>,
    onSetContextCompressionThreshold: (Int) -> Unit,
    onSetContextSummaryModel: (String) -> Unit,
    onOpenImages: () -> Unit,
    onOpenAssistants: () -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    var confirmClear by remember { mutableStateOf(false) }
    var chooseCompressionThreshold by remember { mutableStateOf(false) }
    var chooseSummaryModel by remember { mutableStateOf(false) }
    var showSummaryHistory by remember { mutableStateOf(false) }
    // The locale is read from the composition (not Locale.getDefault()) so a locale change is an
    // observable dependency and re-renders this page, and the formatter is allocated once per locale
    // instead of once per summary-history row. Same pattern as MainActivity's timestamp formatting.
    val summaryTimestampLocale = androidx.compose.ui.platform.LocalLocale.current.platformLocale
    val summaryDateFormat = remember(summaryTimestampLocale) {
        java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", summaryTimestampLocale)
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 18.dp, vertical = 16.dp)
            .navigationBarsPadding()
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // Shared icon button: same 48dp target and 24dp glyph as the previous IconButton,
            // now with the layer-phase press weight; the accessible name stays on the button.
            McaIconButton(
                contentDescription = "Close",
                onClick = onClose,
                glyphSize = McaIconSize.L
            ) {
                Icon(McaIcons.Close, contentDescription = null)
            }
            Spacer(modifier = Modifier.weight(1f))
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
            Spacer(modifier = Modifier.height(22.dp))
            Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                McaLogoMark(size = 66.dp, cornerRadius = 18.dp)
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    "MuYu Chat Agent",
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp),
                    fontWeight = FontWeight.Black
                )
            }
            Spacer(modifier = Modifier.height(28.dp))

            Text(
                "MCA",
                modifier = Modifier.padding(start = 12.dp, bottom = 8.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AppMenuCard {
                AppMenuRow(
                    icon = { Icon(McaIcons.Psychology, null) },
                    title = "Assistant and Role",
                    subtitle = state.assistants.firstOrNull { it.selected }?.let { "${it.name} · Character card and capabilities" } ?: "Current assistant, character card, prompt, and capabilities",
                    onClick = onOpenAssistants
                )
                AppMenuRow(icon = { Icon(McaIcons.Folder, null) }, title = "Model manager", subtitle = "Fast and compatible local engines with ModelScope downloads", onClick = onOpenModels)
                AppMenuRow(icon = { McaLogoMark(size = 22.dp, cornerRadius = 7.dp) }, title = "Automatic tuning", subtitle = "Speed measurement, recommendations and advanced parameters", onClick = onOpenAgent)
                AppMenuRow(icon = { Icon(McaIcons.NetworkWifi, null) }, title = "Local API", subtitle = "Interface Address, Key, API Use Document", onClick = onOpenApi)
                 AppMenuRow(icon = { Icon(McaIcons.Settings, null) }, title = "System Settings", subtitle = "Run, log, diagnose and advanced settings", onClick = onOpenSettings)
                AppMenuRow(icon = { Icon(McaIcons.Image, null) }, title = "Chat Background", subtitle = "Set a global, assistant or current session background picture", onClick = onOpenBackgroundSettings)
                AppMenuRow(icon = { Icon(McaIcons.Info, null) }, title = "Quick start", subtitle = "Chat, graphics and common questions", onClick = onOpenQuickStart)
            }

            Spacer(modifier = Modifier.height(18.dp))
            Text(
                "Current Status",
                modifier = Modifier.padding(start = 12.dp, bottom = 8.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AppMenuCard {
                AppMenuRow(
                    icon = {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (state.selectedModelName == null) Color(0xFF9AA0A6) else Color(0xFF34A853))
                        )
                    },
                    title = displayModelName(state.selectedModelName) ?: "No model loaded",
                    subtitle = "${"%.1f".format(state.stats.decodeTps)} token/s · ${state.stats.backend.uppercase()} Backend",
                    onClick = onOpenModels
                )
                AppMenuRow(
                    icon = { Icon(McaIcons.NetworkWifi, null) },
                    title = "Local API",
                    subtitle = if (state.apiEnabled || state.restEnabled) "Enabled" else "Disabled",
                    onClick = onOpenApi
                )
                AppMenuRow(
                    icon = { Icon(McaIcons.Image, null) },
                    title = "Image Tasks",
                    subtitle = state.imageTaskSummary(),
                    onClick = onOpenImages
                )
                AppMenuRow(
                    icon = { Icon(McaIcons.Psychology, null) },
                    title = state.assistants.firstOrNull { it.selected }?.name ?: "Default Assistant",
                    subtitle = state.assistants.firstOrNull { it.selected }?.let {
                        "Memory ${if (it.memoryEnabled) "On" else "Off"} • Retrieving ${if (it.webSearchEnabled) "On" else "Off"}"
                    } ?: "Assistant Competency Status",
                    onClick = onOpenAssistants
                )
            }

            Spacer(modifier = Modifier.height(18.dp))
            Text(
                "Dialogue",
                modifier = Modifier.padding(start = 12.dp, bottom = 8.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AppMenuCard {
                AppMenuRow(
                    icon = { Icon(McaIcons.Replay, null) },
                    title = if (state.contextCompressionPending) "Compressed" else "Compression next time to send",
                    subtitle = if (state.contextCompressionPending) {
                        "Do it next time, keep character setting and latest messages"
                    } else {
                        "Reduced use of long context by compressing earlier conversations"
                    },
                    enabled = !state.conversationReadOnly,
                    onClick = onRequestContextCompression
                )
                AppMenuRow(
                    icon = { Icon(McaIcons.Settings, null) },
                    title = "Automatic compression threshold ${state.contextCompressionThresholdPercent}%",
                    subtitle = "Automatically compresses when the proportion of the context window of the model is reached",
                    onClick = { chooseCompressionThreshold = true }
                )
                AppMenuRow(
                    icon = { Icon(McaIcons.Folder, null) },
                    title = "Summary history",
                    subtitle = if (state.contextSummaryHistory.isEmpty()) "No summary of the current dialogue" else
                        "${state.contextSummaryHistory.size} A version ${if (state.canUndoContextSummary) "Summary in force" else "Revoked"}",
                    onClick = { showSummaryHistory = true }
                )
                AppMenuRow(
                    icon = { Icon(McaIcons.Settings, null) },
                    title = "Summary model",
                    subtitle = state.contextSummaryModels.firstOrNull {
                        it.id == state.contextSummaryModelSelection
                    }?.label ?: "The selected model is currently not available",
                    onClick = { chooseSummaryModel = true }
                )
            }

            Spacer(modifier = Modifier.height(18.dp))
            Text(
                "History",
                modifier = Modifier.padding(start = 12.dp, bottom = 8.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AppMenuCard {
                AppMenuRow(
                    icon = { Icon(McaIcons.Delete, null, tint = MaterialTheme.colorScheme.error) },
                    title = "Empty All",
                    subtitle = "Remove all chat records saved on this machine",
                    contentColor = MaterialTheme.colorScheme.error,
                    onClick = { confirmClear = true }
                )
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear all history") },
            text = { Text("Determines that all chat records are emptied? The current model and model file will not be deleted.") },
            confirmButton = {
                McaButton(style = McaButtonStyle.Text,
                    onClick = {
                        onClearHistory()
                        confirmClear = false
                    }
                ) {
                    Text("Clear", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                McaButton(style = McaButtonStyle.Text,onClick = { confirmClear = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (chooseCompressionThreshold) {
        AlertDialog(
            onDismissRequest = { chooseCompressionThreshold = false },
            title = { Text("Automatic compression threshold") },
            text = {
                // 2.0x font: keep the dialog's existing 420dp cap and make the option list
                // scrollable, so larger text cannot push the buttons off-screen.
                Column(
                    modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        "The lower the threshold, the sooner the context is sorted; the system message, the role setting and the latest message are kept.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    listOf(70, 80, 90).forEach { percent ->
                        McaButton(style = McaButtonStyle.Text,
                            onClick = {
                                onSetContextCompressionThreshold(percent)
                                chooseCompressionThreshold = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "$percent%${if (percent == state.contextCompressionThresholdPercent) "(Current)" else ""}",
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            },
            confirmButton = {
                McaButton(style = McaButtonStyle.Text,onClick = { chooseCompressionThreshold = false }) {
                    Text("Cancel")
                }
            }
        )
    }
    if (chooseSummaryModel) {
        AlertDialog(
            onDismissRequest = { chooseSummaryModel = false },
            title = { Text("Summary model") },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    state.contextSummaryModels.forEach { option ->
                        val optionInteraction = remember { MutableInteractionSource() }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable(
                                    interactionSource = optionInteraction,
                                    indication = LocalIndication.current,
                                    enabled = !state.isGenerating
                                ) {
                                    onSetContextSummaryModel(option.id)
                                    chooseSummaryModel = false
                                }
                                .mcaPressScale(optionInteraction, enabled = !state.isGenerating)
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            androidx.compose.material3.RadioButton(
                                selected = option.id == state.contextSummaryModelSelection,
                                onClick = null,
                                enabled = !state.isGenerating
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                option.label,
                                modifier = Modifier.weight(1f),
                                // The row is disabled while generating: dim its label to match
                                // the shared disabled treatment instead of looking available.
                                color = if (state.isGenerating) {
                                    LocalContentColor.current.copy(alpha = 0.38f)
                                } else {
                                    LocalContentColor.current
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                McaButton(style = McaButtonStyle.Text,onClick = { chooseSummaryModel = false }) { Text("Close") }
            }
        )
    }
    if (showSummaryHistory) {
        var summarySourceQuery by rememberSaveable(state.activeConversationId) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSummaryHistory = false },
            title = { Text("Summary history") },
            text = {
                Column(
                    modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = summarySourceQuery,
                        onValueChange = { summarySourceQuery = it },
                        label = { Text("Search for summary facts or sources") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    if (summarySourceQuery.isNotBlank()) {
                        val sourceHits = onSearchContextSummarySources(summarySourceQuery)
                        if (sourceHits.isEmpty()) {
                            Text("There is no matching source for the current valid summary.", style = MaterialTheme.typography.bodySmall)
                        }
                        sourceHits.forEach { hit ->
                            SelectionContainer {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(hit.text, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "${hit.kind} • Sources ${hit.sourceMessageId} :: Location ${hit.sourceOffset}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        HorizontalDivider()
                    }
                    if (state.contextSummaryHistory.isEmpty()) {
                        Text("No summary is available for the current dialogue.", style = MaterialTheme.typography.bodyMedium)
                    }
                    state.contextSummaryHistory.sortedByDescending(ContextSummaryUiItem::version)
                        .forEach { summary ->
                            val date = summaryDateFormat.format(java.util.Date(summary.createdAt))
                            Text(
                                "Version ${summary.version} · ${if (summary.active) "In force" else "Revoked"} · $date",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                "Source: ${when (summary.source) {
                                    "DETERMINISTIC" -> "Rulemaking"
                                    "LOCAL_MODEL" -> "Local models"
                                    "CLOUD_MODEL" -> "Cloud models"
                                    else -> summary.source
                                }} · " +
                                    "${summary.sourceMessageIds.size} original messages",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            summary.modelIdentity?.let { Text("Models: $it", style = MaterialTheme.typography.bodySmall) }
                            summary.diagnostic?.let { Text("Diagnosis: $it", style = MaterialTheme.typography.bodySmall) }
                            if (summary.coverageLimited) {
                                Text(
                                    "Limited coverage: reservations ${summary.evidenceCount} It's an extract from the article" +
                                        "Not included ${summary.omittedExcerptCount} (a) Snippets;" +
                                        "There's something else ${summary.omittedCharacterCount} The character exceeds the maximum scanning limit.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            SelectionContainer {
                                Text(summary.text, style = MaterialTheme.typography.bodyMedium)
                            }
                            if (summary.sourceMessageIds.isNotEmpty()) {
                                SelectionContainer {
                                    Text(
                                        "Source message ID: ${summary.sourceMessageIds.joinToString()}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            HorizontalDivider()
                        }
                }
            },
            confirmButton = {
                // 2.0x font: the two long actions no longer fit one dialog line; FlowRow keeps
                // the 1.0x single row and wraps only when the type scale needs it.
                FlowRow {
                    McaButton(style = McaButtonStyle.Text,
                        onClick = {
                            onUndoContextSummary()
                            showSummaryHistory = false
                        },
                        enabled = state.canUndoContextSummary && !state.isGenerating && !state.conversationReadOnly
                    ) { Text("Revoke") }
                    McaButton(style = McaButtonStyle.Text,
                        onClick = {
                            onRequestContextCompression()
                            showSummaryHistory = false
                        },
                        enabled = state.activeConversationId != null && !state.isGenerating && !state.conversationReadOnly
                    ) { Text("Rebuild next time") }
                }
            },
            dismissButton = {
                McaButton(style = McaButtonStyle.Text,onClick = { showSummaryHistory = false }) { Text("Close") }
            }
        )
    }
}
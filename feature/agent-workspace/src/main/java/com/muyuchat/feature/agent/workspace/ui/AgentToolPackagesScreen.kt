package com.muyuchat.feature.agent.workspace.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.muyuchat.core.designsystem.McaDialog
import com.muyuchat.core.designsystem.McaButton
import com.muyuchat.core.designsystem.McaButtonStyle
import com.muyuchat.feature.agent.workspace.AgentExecutablePackageAction
import com.muyuchat.feature.agent.workspace.AgentExecutablePackageConfirmation
import com.muyuchat.feature.agent.workspace.AgentExecutablePackageUiItem
import com.muyuchat.feature.agent.workspace.AgentToolPackagePreviewToolUi
import com.muyuchat.feature.agent.workspace.AgentToolPackagePreviewUi
import com.muyuchat.feature.agent.workspace.AgentToolPackageUiItem
import com.muyuchat.feature.agent.workspace.AgentToolPackagesUiState
import com.muyuchat.feature.agent.workspace.AgentWorkspaceActions

/**
 * Tool-package settings surface.
 *
 * Two blocks, deliberately separate:
 * - **已安装预览** (v1, read-only): listing plus a private ZIP preview. It still has no enable
 *   switch, no import-to-run-catalog path, and cannot create an executor;
 * - **可执行工具包** (format v2, R6): install a ZIP, then enable / disable / roll back / revoke /
 *   clear revocation / uninstall. Every destructive action goes through an explicit confirmation
 *   dialog; one lifecycle call at a time disables the other row actions. A host that has not wired
 *   the lifecycle backend shows an inert "not available" note instead of fake toggles.
 *
 * Touch targets are at least 48dp, every control carries a stable test tag, and each action button
 * has an accessibility label that names the package it belongs to.
 */
@Composable
internal fun AgentToolPackagesScreen(
    state: AgentToolPackagesUiState,
    actions: AgentWorkspaceActions,
    modifier: Modifier = Modifier
) {
    val confirmation = state.executable.confirmation
    if (confirmation != null) {
        ExecutablePackageConfirmDialog(confirmation = confirmation, actions = actions)
    }
    AgentSettingsScaffold(
        title = "Toolkit",
        listTestTag = "agent.toolPackages",
        backDescription = "Back to tasks",
        onBack = actions.settings.onCloseToolPackages,
        onRefresh = actions.settings.onRefreshToolPackages,
        refreshEnabled = state.canRefresh,
        modifier = modifier
    ) {
        val notice = state.notice
        if (notice != null) {
            item("toolPackages.notice") {
                AgentInlineBanner(
                    message = notice,
                    onDismiss = actions.settings.onDismissToolPackageStatus
                )
            }
        }
        val error = state.error
        if (error != null) {
            item("toolPackages.error") {
                Column {
                    AgentInlineBanner(
                        message = error.message,
                        isError = true,
                        onDismiss = actions.settings.onDismissToolPackageStatus
                    )
                    error.details.forEach { detail ->
                        Text(
                            text = "· $detail",
                            modifier = Modifier.padding(top = 6.dp, start = 4.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item("toolPackages.gate") {
            Column {
                AgentInlineBanner(message = state.gateMessage)
                Text(
                    text = "The approval closed loop has been completed; v1 preview is read-only, and the execution package needs to be installed below and enabled package by package.",
                    modifier = Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item("toolPackages.header") {
            AgentSectionHeader(
                title = "Installed Preview",
                trailing = "${state.items.size} Numbers ${state.totalToolCount} A tool"
            )
        }

        when {
            state.loading && state.items.isEmpty() -> item("toolPackages.loading") {
                AgentStaticLoading("Loading Toolkit Preview…")
            }

            state.empty -> item("toolPackages.empty") {
                AgentSettingsEmptyState(
                    title = "The tooltip preview has not yet been installed",
                    body = "Imported ZIP only generates private read-only previews, and the running directory is not enabled or added."
                )
            }

            else -> items(state.items, key = { it.rowKey }) { item ->
                ToolPackageRow(item = item)
            }
        }

        item("toolPackages.actions") {
            Column(modifier = Modifier.padding(top = 16.dp)) {
                Text(
                    text = "Read-only preview",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    McaButton(
                        style = McaButtonStyle.Outlined,
                        shape = ButtonDefaults.outlinedShape,
                        onClick = actions.settings.onPreviewToolPackages,
                        enabled = state.previewEnabled,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("toolPackages.preview")
                    ) {
                        Text(if (state.previewing) "Verifying…" else "Preview ZIP")
                    }
                    McaButton(
                        style = McaButtonStyle.Outlined,
                        shape = ButtonDefaults.outlinedShape,
                        onClick = actions.settings.onImportToolPackages,
                        enabled = state.importEnabled,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("toolPackages.import")
                    ) {
                        Text("Import Toolkit")
                    }
                }
                if (!state.importEnabled) {
                    Text(
                        text = "Read-only previews do not enter a running directory; real tools are needed to execute the package.",
                        modifier = Modifier.padding(top = 6.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (state.previewing) {
                    Text(
                        text = "Checking list, resources and Hash; no tools are enabled.",
                        modifier = Modifier.padding(top = 6.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        val preview = state.preview
        if (preview != null) {
            item("toolPackages.previewCard") {
                ToolPackagePreviewCard(preview = preview)
            }
        }

        item("toolPackages.executable.header") {
            AgentSectionHeader(
                title = "Executable Toolkit",
                trailing = if (state.executable.supported) state.executable.countLabel else "Unconnected"
            )
        }

        if (!state.executable.supported) {
            item("toolPackages.executable.unavailable") {
                AgentSettingsNote(
                    text = "The implementable toolkit management has not yet been accessed; installation, commissioning, disablement, rollback, cancellation and unloading are not available."
                )
            }
        } else {
            val executableError = state.executable.error
            if (executableError != null) {
                item("toolPackages.executable.error") {
                    AgentInlineBanner(
                        message = executableError.message,
                        isError = true,
                        onDismiss = actions.settings.onDismissToolPackageStatus
                    )
                }
            }
            val executableNotice = state.executable.notice
            if (executableNotice != null) {
                item("toolPackages.executable.notice") {
                    AgentInlineBanner(
                        message = executableNotice,
                        onDismiss = actions.settings.onDismissToolPackageStatus
                    )
                }
            }
            when {
                state.executable.loading && state.executable.items.isEmpty() ->
                    item("toolPackages.executable.loading") {
                        AgentStaticLoading("Loading Executable Toolkit…")
                    }

                state.executable.empty -> item("toolPackages.executable.empty") {
                    AgentSettingsEmptyState(
                        title = "The implementation toolkit has not yet been installed",
                        body = "Select the ZIP by the bottom button: it will be verified first after installation and will not be automatically enabled."
                    )
                }

                else -> items(
                    state.executable.items,
                    key = { "executable.${it.rowKey}" }
                ) { item ->
                    ExecutablePackageRow(item = item, actions = actions)
                }
            }
            item("toolPackages.executable.actions") {
                Column(modifier = Modifier.padding(top = 8.dp)) {
                    McaButton(
                        style = McaButtonStyle.Outlined,
                        shape = ButtonDefaults.outlinedShape,
                        onClick = actions.settings.onInstallExecutableToolPackage,
                        enabled = state.executable.canInstall,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("toolPackages.executable.install")
                    ) {
                        Text(
                            if (state.executable.installing) "Installing…" else "Install Executable Package (.zip)"
                        )
                    }
                    Text(
                        text = "Installes only to write and verify contents, and the package will not enter the running directory before manually enabled.",
                        modifier = Modifier.padding(top = 6.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item("toolPackages.note") {
            AgentSettingsNote(
                text = "Executable packages are installed and enabled manually in the list; enable/disable/roll/reverse/release/unload are confirmed twice." +
                    "The toolkit cannot carry a network client or a second set of tool implementers."
            )
        }
    }
}

@Composable
private fun ToolPackageRow(item: AgentToolPackageUiItem) {
    Column(modifier = Modifier.testTag("toolPackages.item.${item.packageId}")) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${item.packageId}@${item.versionLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Side effects: ${item.sideEffectLabel}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                item.sourceLabel?.let { source ->
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Source: $source",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            AgentTag(text = item.toolCountLabel)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun ToolPackagePreviewCard(preview: AgentToolPackagePreviewUi) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp)
            .testTag("toolPackages.previewCard")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = preview.displayName,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.width(8.dp))
            AgentTag(text = "Preview only")
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = "${preview.packageId}@${preview.versionLabel}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "${preview.toolCountLabel} · ${preview.resourceLabel} · ${preview.sizeLabel}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "Source: ${preview.sourceLabel}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "Side effects: ${preview.sideEffectLabel}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        preview.tools.forEach { tool ->
            ToolPackagePreviewToolRow(tool = tool)
        }
        AgentSettingsNote(
            text = "Preview does not enable tools or write to a running directory."
        )
    }
}

@Composable
private fun ToolPackagePreviewToolRow(tool: AgentToolPackagePreviewToolUi) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Text(
            text = "${tool.displayName} · ${tool.toolName}",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "Host operation: ${tool.hostOperation}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "Side effects: ${tool.sideEffectLabel} · ${tool.dataClassLabel} · ${tool.timeoutLabel}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "Parameters: ${tool.parametersLabel}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        HorizontalDivider(
            modifier = Modifier.padding(top = 6.dp),
            color = MaterialTheme.colorScheme.outlineVariant
        )
    }
}

/** One executable (format v2) package row with its lifecycle actions. */
@Composable
private fun ExecutablePackageRow(
    item: AgentExecutablePackageUiItem,
    actions: AgentWorkspaceActions
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .testTag("toolPackages.executable.item.${item.packageId}")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${item.packageId}@${item.versionLabel} · ${item.toolCountLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            AgentTag(text = if (item.busy) "Processing…" else item.statusLabel)
        }
        if (item.rollbackAvailable && item.contentVerified) {
            Spacer(Modifier.height(4.dp))
            AgentTag(text = "♪ But roll back ♪")
        }
        item.problemLabel?.let { problem ->
            Spacer(Modifier.height(4.dp))
            Text(
                text = problem,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            if (item.enabled) {
                ExecutableActionButton(
                    item = item,
                    action = AgentExecutablePackageAction.DISABLE,
                    label = "Disable",
                    enabled = item.canDisable,
                    onAction = actions.settings.onExecutableToolPackageAction
                )
            } else {
                ExecutableActionButton(
                    item = item,
                    action = AgentExecutablePackageAction.ENABLE,
                    label = "Enable",
                    enabled = item.canEnable,
                    onAction = actions.settings.onExecutableToolPackageAction
                )
            }
            ExecutableActionButton(
                item = item,
                action = AgentExecutablePackageAction.ROLLBACK,
                label = "Roll back",
                enabled = item.canRollback,
                onAction = actions.settings.onExecutableToolPackageAction
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            if (item.revoked) {
                ExecutableActionButton(
                    item = item,
                    action = AgentExecutablePackageAction.CLEAR_REVOCATION,
                    label = "Undo",
                    enabled = item.canClearRevocation,
                    onAction = actions.settings.onExecutableToolPackageAction
                )
            } else {
                ExecutableActionButton(
                    item = item,
                    action = AgentExecutablePackageAction.REVOKE,
                    label = "Revoke",
                    enabled = item.canRevoke,
                    onAction = actions.settings.onExecutableToolPackageAction
                )
            }
            ExecutableActionButton(
                item = item,
                action = AgentExecutablePackageAction.UNINSTALL,
                label = "Unload",
                enabled = item.canUninstall,
                onAction = actions.settings.onExecutableToolPackageAction
            )
        }
        HorizontalDivider(
            modifier = Modifier.padding(top = 8.dp),
            color = MaterialTheme.colorScheme.outlineVariant
        )
    }
}

/** 48dp-minimum action button with a package-scoped accessibility label and stable test tag. */
@Composable
private fun RowScope.ExecutableActionButton(
    item: AgentExecutablePackageUiItem,
    action: AgentExecutablePackageAction,
    label: String,
    enabled: Boolean,
    onAction: (String, AgentExecutablePackageAction) -> Unit
) {
    val actionTag = when (action) {
        AgentExecutablePackageAction.ENABLE -> "enable"
        AgentExecutablePackageAction.DISABLE -> "disable"
        AgentExecutablePackageAction.ROLLBACK -> "rollback"
        AgentExecutablePackageAction.REVOKE -> "revoke"
        AgentExecutablePackageAction.CLEAR_REVOCATION -> "clearRevocation"
        AgentExecutablePackageAction.UNINSTALL -> "uninstall"
    }
    McaButton(
        style = McaButtonStyle.Outlined,
        shape = ButtonDefaults.outlinedShape,
        onClick = { onAction(item.packageId, action) },
        enabled = enabled,
        modifier = Modifier
            .weight(1f)
            .heightIn(min = 48.dp)
            .testTag("toolPackages.executable.${item.packageId}.$actionTag")
            .semantics {
                contentDescription = "${item.displayName}：$label"
            }
    ) {
        Text(text = label)
    }
}

@Composable
private fun ExecutablePackageConfirmDialog(
    confirmation: AgentExecutablePackageConfirmation,
    actions: AgentWorkspaceActions
) {
    McaDialog(
        onDismissRequest = actions.settings.onCancelExecutableToolPackageAction,
        title = { Text(text = confirmation.title) },
        text = { Text(text = "${confirmation.displayName}\n${confirmation.body}") },
        confirmButton = {
            McaButton(
                style = McaButtonStyle.Text,
                shape = ButtonDefaults.textShape,
                onClick = actions.settings.onConfirmExecutableToolPackageAction,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("toolPackages.executable.confirm")
            ) {
                Text(text = confirmation.confirmLabel)
            }
        },
        dismissButton = {
            McaButton(
                style = McaButtonStyle.Text,
                shape = ButtonDefaults.textShape,
                onClick = actions.settings.onCancelExecutableToolPackageAction,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("toolPackages.executable.cancel")
            ) {
                Text(text = "Cancel")
            }
        }
    )
}

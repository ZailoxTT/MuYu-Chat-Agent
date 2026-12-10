package com.muyuchat.feature.agent.workspace.ui

import com.muyuchat.core.designsystem.McaIcons
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.muyuchat.core.designsystem.McaIconButton
import com.muyuchat.core.designsystem.McaDialog
import com.muyuchat.core.designsystem.McaButton
import com.muyuchat.core.designsystem.McaButtonStyle
import com.muyuchat.core.designsystem.McaSwitch
import com.muyuchat.feature.agent.workspace.AgentMcpAddDraftUi
import com.muyuchat.feature.agent.workspace.AgentMcpOperationKind
import com.muyuchat.feature.agent.workspace.AgentMcpUiItem
import com.muyuchat.feature.agent.workspace.AgentMcpUiState
import com.muyuchat.feature.agent.workspace.AgentWorkspaceActions

/**
 * MCP registry surface: one quiet LazyColumn, static progress text, 48dp targets, McaTheme roles.
 *
 * This page only edits durable server configs. It deliberately offers no "connect"/"test" action:
 * connections stay gated by the per-run egress policy, so a green enabled switch must never imply
 * reachability. A bearer token may be entered; it is stored only in the Keystore-backed credential
 * store and never rendered back.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun AgentMcpScreen(
    state: AgentMcpUiState,
    actions: AgentWorkspaceActions,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("MCP Server", style = MaterialTheme.typography.titleMedium) },
                navigationIcon = {
                    McaIconButton(
                        contentDescription = "Back to tasks",
                        onClick = actions.onCloseMcp
                    ) {
                        Icon(McaIcons.Back, contentDescription = null)
                    }
                },
                actions = {
                    McaButton(
                        style = McaButtonStyle.Text,
                        shape = ButtonDefaults.textShape,
                        onClick = actions.onRefreshMcp,
                        enabled = state.busy == null && !state.loading,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Refresh")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("agent.mcp"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)
        ) {
            val notice = state.notice
            if (notice != null) {
                item("mcp.notice") {
                    AgentInlineBanner(notice, onDismiss = actions.onDismissMcpStatus)
                }
            }
            val error = state.error
            if (error != null) {
                item("mcp.error") {
                    AgentInlineBanner(
                        message = error.message,
                        isError = true,
                        onDismiss = actions.onDismissMcpStatus
                    )
                }
            }
            val busyKind = state.busy
            if (busyKind != null) {
                item("mcp.busy") { McpProgress(busyKind) }
            }

            item("mcp.header") {
                AgentSectionHeader(
                    title = "Registered server",
                    trailing = "${state.servers.size} Numbers ${state.enabledCount} Enabled"
                )
            }

            when {
                state.loading && state.servers.isEmpty() -> item("mcp.loading") {
                    AgentStaticLoading("Loading MCP server…")
                }

                state.empty -> item("mcp.empty") {
                    Column(modifier = Modifier.padding(vertical = 8.dp)) {
                        Text(
                            text = "MCP server not added",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Only the server address and enabler preferences are kept here; connectivity will not be tested and connections will not be initiated.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                else -> items(state.servers, key = { it.serverId }) { server ->
                    McpServerRow(server = server, state = state, actions = actions)
                }
            }

            item("mcp.add") {
                McaButton(
                    style = McaButtonStyle.Outlined,
                    shape = ButtonDefaults.outlinedShape,
                    onClick = actions.onOpenMcpAddDialog,
                    enabled = state.canAdd,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                        .heightIn(min = 48.dp)
                        .testTag("mcp.add")
                ) {
                    Text("Add MCP Server")
                }
            }
            item("mcp.note") {
                Text(
                    text = "Bearer token only writes about Android Keystore;servers.json only saves opaque references." +
                "Enables only to indicate the preference of the registration form;" +
                        "The off-site authorization for the in-mission is still required to run, and the management page does not verify whether the server is online.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)
                )
            }
        }
    }

    state.removeConfirmation?.let { confirmation ->
        McpRemoveDialog(
            displayName = confirmation.displayName,
            busy = state.busy == AgentMcpOperationKind.REMOVE,
            onConfirm = actions.onConfirmMcpRemove,
            onCancel = actions.onCancelMcpRemove
        )
    }

    state.addDraft?.let { draft ->
        McpAddDialog(
            draft = draft,
            busy = state.busy == AgentMcpOperationKind.ADD,
            onNameChange = actions.onMcpAddNameChange,
            onEndpointChange = actions.onMcpAddEndpointChange,
            onTokenChange = actions.onMcpAddTokenChange,
            onAllowLocalChange = actions.onMcpAddAllowLocalChange,
            onSubmit = actions.onSubmitMcpAdd,
            onDismiss = actions.onDismissMcpAddDialog
        )
    }
}

@Composable
private fun McpServerRow(
    server: AgentMcpUiItem,
    state: AgentMcpUiState,
    actions: AgentWorkspaceActions
) {
    Column(modifier = Modifier.testTag("mcp.item.${server.serverId}")) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = server.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (server.allowLocal) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Local",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = server.endpoint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = server.statusLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            McaSwitch(
                checked = server.enabled,
                onCheckedChange = { enabled -> actions.onSetMcpEnabled(server.serverId, enabled) },
                enabled = state.canToggle(),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("mcp.toggle.${server.serverId}")
                    .semantics {
                        contentDescription = "${if (server.enabled) "Disable" else "Enable"} ${server.displayName}"
                    }
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Allow Agent Networking Tasks access to the server",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "This is only effective when the mission ' s web-based strategy is activated and exit authorization obtained, and not for long periods of time.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            McaSwitch(
                checked = server.allowAgentNetwork,
                onCheckedChange = { allowed ->
                    actions.onSetMcpAgentNetworkAllowed(server.serverId, allowed)
                },
                enabled = state.canToggle(),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("mcp.network.${server.serverId}")
                    .semantics {
                        contentDescription =
                            "${if (server.allowAgentNetwork) "Disable" else "Allow"} Agent network access for ${server.displayName}"
                    }
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.End
        ) {
            McaButton(
                style = McaButtonStyle.Text,
                shape = ButtonDefaults.textShape,
                onClick = { actions.onRequestMcpRemove(server.serverId) },
                enabled = state.canRemove(),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("mcp.remove.${server.serverId}"),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                )
            ) {
                Text("Remove")
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun McpProgress(kind: AgentMcpOperationKind) {
    val text = when (kind) {
        AgentMcpOperationKind.LISTING -> "Loading MCP server…"
        AgentMcpOperationKind.ADD -> "Saving MCP server configuration…"
        AgentMcpOperationKind.TOGGLE -> "Updating MCP server state…"
        AgentMcpOperationKind.NETWORK -> "Updating MCP network permission…"
        AgentMcpOperationKind.REMOVE -> "Removing MCP server…"
    }
    AgentInlineBanner(message = text)
}

/**
 * Add dialog. Cancel is declared first and no focus is requested, so the destructive/none-default
 * path is never focused. A rejected submit keeps the draft open with the host's safe message.
 */
@Composable
private fun McpAddDialog(
    draft: AgentMcpAddDraftUi,
    busy: Boolean,
    onNameChange: (String) -> Unit,
    onEndpointChange: (String) -> Unit,
    onTokenChange: (String) -> Unit,
    onAllowLocalChange: (Boolean) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    McaDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Add MCP Server") },
        text = {
            Column {
                OutlinedTextField(
                    value = draft.displayName,
                    onValueChange = onNameChange,
                    label = { Text("Name") },
                    singleLine = true,
                    enabled = !busy,
                    isError = draft.validationMessage != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mcp.add.name")
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = draft.endpoint,
                    onValueChange = onEndpointChange,
                    label = { Text("HTTPS peer") },
                    placeholder = { Text("https://example.com/mcp") },
                    singleLine = true,
                    enabled = !busy,
                    isError = draft.validationMessage != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mcp.add.endpoint")
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = draft.bearerToken,
                    onValueChange = onTokenChange,
                    label = { Text("Bearer token (optional)") },
                    placeholder = { Text("Write only Android Keystore") },
                    singleLine = true,
                    enabled = !busy,
                    isError = draft.validationMessage != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mcp.add.token")
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Local Servers",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Accepts a loopback or a net address only when explicitly allowed.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    McaSwitch(
                        checked = draft.allowLocal,
                        onCheckedChange = onAllowLocalChange,
                        enabled = !busy,
                        contentDescription = "Local Servers",
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("mcp.add.local")
                    )
                }
                val validation = draft.validationMessage
                if (validation != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = validation,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Text(
                    text = "Token or Autoration will not be saved; query parameters and supporting evidence in the endpoint will be rejected." +
                        "The new server's Agent network access default closes.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp)
                )
                if (busy) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Saving…",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        dismissButton = {
            McaButton(
                style = McaButtonStyle.Text,
                shape = ButtonDefaults.textShape,
                onClick = onDismiss,
                enabled = !busy,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("mcp.add.cancel")
            ) {
                Text("Cancel")
            }
        },
        confirmButton = {
            McaButton(
                style = McaButtonStyle.Text,
                shape = ButtonDefaults.textShape,
                onClick = onSubmit,
                enabled = !busy,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("mcp.add.submit")
            ) {
                Text("Add")
            }
        }
    )
}

/** Remove confirmation; cancel comes first and nothing requests initial focus. */
@Composable
private fun McpRemoveDialog(
    displayName: String,
    busy: Boolean,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    McaDialog(
        onDismissRequest = { if (!busy) onCancel() },
        title = { Text("Remove MCP Server?") },
        text = {
            Column {
                Text(
                    text = displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "The new task will no longer be loaded after it is removed; the running task will keep its tool snapshot." +
                        "This will not remove any data from the server.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (busy) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Removing…",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        dismissButton = {
            McaButton(
                style = McaButtonStyle.Text,
                shape = ButtonDefaults.textShape,
                onClick = onCancel,
                enabled = !busy,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("mcp.remove.cancel")
            ) {
                Text("Cancel")
            }
        },
        confirmButton = {
            McaButton(
                style = McaButtonStyle.Text,
                shape = ButtonDefaults.textShape,
                onClick = onConfirm,
                enabled = !busy,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("mcp.remove.confirm"),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                )
            ) {
                Text("Remove")
            }
        }
    )
}

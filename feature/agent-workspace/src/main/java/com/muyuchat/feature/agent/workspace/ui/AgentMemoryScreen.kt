package com.muyuchat.feature.agent.workspace.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.muyuchat.core.designsystem.McaIcons
import com.muyuchat.core.designsystem.McaButton
import com.muyuchat.core.designsystem.McaButtonStyle
import com.muyuchat.feature.agent.workspace.AgentMemorySelectionUi
import com.muyuchat.feature.agent.workspace.AgentMemorySpaceUiItem
import com.muyuchat.feature.agent.workspace.AgentMemoryUiState
import com.muyuchat.feature.agent.workspace.AgentWorkspaceActions
import com.muyuchat.core.designsystem.McaIconSize

/**
 * Agent memory-spaces list.
 *
 * It shows only real space names, store-provided labels and item counts. Selection is local view
 * state, and the page never reads or synthesises memory content: an empty or rejected list shows an
 * empty/error state rather than a placeholder space.
 */
@Composable
internal fun AgentMemoryScreen(
    state: AgentMemoryUiState,
    actions: AgentWorkspaceActions,
    modifier: Modifier = Modifier
) {
    AgentSettingsScaffold(
        title = "Memory space",
        listTestTag = "agent.memory",
        backDescription = "Back to tasks",
        onBack = actions.settings.onCloseMemory,
        onRefresh = actions.settings.onRefreshMemory,
        refreshEnabled = state.canRefresh,
        modifier = modifier
    ) {
        val notice = state.notice
        if (notice != null) {
            item("memory.notice") {
                AgentInlineBanner(
                    message = notice,
                    onDismiss = actions.settings.onDismissMemoryStatus
                )
            }
        }
        val error = state.error
        if (error != null) {
            item("memory.error") {
                AgentInlineBanner(
                    message = error.message,
                    isError = true,
                    onDismiss = actions.settings.onDismissMemoryStatus
                )
            }
        }

        item("memory.header") {
            AgentSectionHeader(
                title = "Memory space",
                trailing = "${state.spaces.size} Space ${state.totalItemCount} A memory"
            )
        }

        item("memory.openManagement") {
            McaButton(
                style = McaButtonStyle.Text,
                shape = ButtonDefaults.textShape,
                onClick = actions.settings.onOpenMemoryManagement,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("agent.memory.openManagement")
            ) {
                Text("Manage entries (search / edit / delete / restore)")
            }
        }

        when {
            state.loading && state.spaces.isEmpty() -> item("memory.loading") {
                AgentStaticLoading("Loading memory space…")
            }

            state.empty -> item("memory.empty") {
                AgentSettingsEmptyState(
                    title = "There's no memory space",
                    body = "Memory space is provided by in-house Agent storage; only real spaces and entries are shown here" +
                        "Quantity, do not display or fabricate memory content."
                )
            }

            else -> items(state.spaces, key = { it.spaceId }) { space ->
                MemorySpaceRow(space = space, state = state, actions = actions)
            }
        }

        item("memory.selection") {
            AgentSectionHeader(title = "Choose information")
            val selected = state.selectedSpace
            if (selected == null) {
                AgentSettingsEmptyState(
                    title = "Memory space not selected yet",
                    body = "Point click on any space above to view the number of entries and stored information."
                )
            } else {
                Column(modifier = Modifier.testTag("memory.selection.info")) {
                    Text(
                        text = selected.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = selectionMeta(selected),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (selected.description.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = selected.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item("memory.note") {
            AgentSettingsNote(
                text = "This page reads only the space lists and the number of entries, and not the memory body" +
                    "The choice of the freeze at the time of creation of the task will not be changed by the choice here."
            )
        }
    }
}

@Composable
private fun MemorySpaceRow(
    space: AgentMemorySpaceUiItem,
    state: AgentMemoryUiState,
    actions: AgentWorkspaceActions
) {
    val selected = state.isSelected(space)
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    onClickLabel = "Select Memory Space ${space.displayName}"
                ) { actions.settings.onSelectMemorySpace(space.spaceId) }
                .heightIn(min = 56.dp)
                .testTag("memory.item.${space.spaceId}")
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = space.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (selected) {
                        Spacer(Modifier.width(8.dp))
                        AgentTag(text = "Selected")
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = rowMeta(space),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (space.description.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = space.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = McaIcons.Forward,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(McaIconSize.S)
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

private fun rowMeta(space: AgentMemorySpaceUiItem): String = buildString {
    append(space.itemsLabel)
    space.egressLabel?.let { append(" · ").append(it) }
    space.updatedLabel?.let { append(" :: Update ").append(it) }
}

private fun selectionMeta(selection: AgentMemorySelectionUi): String =
    buildString {
        append(selection.itemsLabel)
        selection.egressLabel?.let { append(" · ").append(it) }
    }

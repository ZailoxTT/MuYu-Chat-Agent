package com.muyuchat.feature.agent.workspace.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.muyuchat.core.designsystem.McaDialog
import com.muyuchat.core.designsystem.McaButton
import com.muyuchat.core.designsystem.McaButtonStyle
import com.muyuchat.feature.agent.workspace.AgentWorkflowDraftUi
import com.muyuchat.feature.agent.workspace.AgentWorkflowLaunchUiState
import com.muyuchat.feature.agent.workspace.AgentWorkflowOperationKind
import com.muyuchat.feature.agent.workspace.AgentWorkflowRecipeUi
import com.muyuchat.feature.agent.workspace.AgentWorkflowScheduleUiState
import com.muyuchat.feature.agent.workspace.AgentWorkflowsUiState
import com.muyuchat.feature.agent.workspace.AgentWorkspaceActions

/**
 * Workflow recipe list with an explicit, separate schedule entry.
 *
 * Manual launch stays manual: one create dialog and one preview/create action over the existing
 * task/run owner. A plan is only authored inside [WorkflowScheduleDialog], one recipe at a time;
 * saving asks the host to persist it and install the platform wake. The page never computes a
 * next-run instant, never installs a wake and never starts a run from a schedule.
 */
@Composable
internal fun AgentWorkflowsScreen(
    state: AgentWorkflowsUiState,
    launch: AgentWorkflowLaunchUiState,
    schedule: AgentWorkflowScheduleUiState,
    actions: AgentWorkspaceActions,
    modifier: Modifier = Modifier
) {
    AgentSettingsScaffold(
        title = "Workflows",
        listTestTag = "agent.workflows",
        backDescription = "Back to tasks",
        onBack = actions.settings.onCloseWorkflows,
        onRefresh = actions.settings.onRefreshWorkflows,
        refreshEnabled = state.canRefresh,
        modifier = modifier
    ) {
        val notice = state.notice
        if (notice != null) {
            item("workflows.notice") {
                AgentInlineBanner(
                    message = notice,
                    onDismiss = actions.settings.onDismissWorkflowStatus
                )
            }
        }
        val error = state.error
        if (error != null && state.createDraft == null) {
            item("workflows.error") {
                AgentInlineBanner(
                    message = error.message,
                    isError = true,
                    onDismiss = actions.settings.onDismissWorkflowStatus
                )
            }
        }
        if (state.busy == AgentWorkflowOperationKind.CREATING) {
            item("workflows.creating") { AgentStaticLoading("Creating manual formula…") }
        }

        item("workflows.header") {
            AgentSectionHeader(
                title = "Task formulation",
                trailing = "${state.recipes.size} Manual / Time"
            )
        }

        item("workflows.create") {
            McaButton(
                style = McaButtonStyle.Outlined,
                shape = ButtonDefaults.outlinedShape,
                onClick = actions.settings.onOpenWorkflowCreate,
                enabled = state.canOpenCreate,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("workflows.create")
            ) {
                Text("New Formula")
            }
        }

        item("workflows.run") {
            McaButton(
                style = McaButtonStyle.Outlined,
                shape = ButtonDefaults.outlinedShape,
                onClick = actions.settings.onOpenWorkflowRun,
                enabled = state.recipes.isNotEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("workflows.openRun")
            ) {
                Text("Runchart (manual)")
            }
        }

        when {
            state.loading && state.recipes.isEmpty() -> item("workflows.loading") {
                AgentStaticLoading("Loading workflow recipes…")
            }

            state.empty -> item("workflows.empty") {
                AgentSettingsEmptyState(
                    title = "No task formulation available",
                    body = "The task formulation created manually will appear here; the time plan will be set separately in the formulation line."
                )
            }

            else -> items(state.recipes, key = { it.recipeId }) { recipe ->
                WorkflowRecipeRow(
                    recipe = recipe,
                    selected = launch.selectedRecipeId == recipe.recipeId,
                    onClick = { actions.settings.onSelectWorkflow(recipe.recipeId) },
                    onOpenSchedule = {
                        actions.settings.onOpenWorkflowSchedule(recipe.recipeId, recipe.name)
                    }
                )
            }
        }

        item("workflows.launch") {
            AgentWorkflowLaunchSection(
                launch = launch,
                actions = actions,
                modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)
            )
        }

        item("workflows.note") {
            AgentSettingsNote(
                text = "The formula saves only the name and task target; the current task/ downer is performed once created manually" +
                    "Regular approval and budget are unchanged. Timed plans are saved after the formulation line is visible and awakened by the system at the end of its term " +
                    "slot triggers once; the system may be delayed and the page does not commit to a specific running time."
            )
        }
    }

    WorkflowScheduleDialog(state = schedule, actions = actions)

    state.createDraft?.let { draft ->
        WorkflowCreateDialog(
            draft = draft,
            busy = state.busy == AgentWorkflowOperationKind.CREATING,
            enabled = state.canSubmitCreate,
            onNameChange = actions.settings.onWorkflowNameChange,
            onGoalChange = actions.settings.onWorkflowGoalChange,
            onSubmit = actions.settings.onSubmitWorkflowCreate,
            onDismiss = actions.settings.onDismissWorkflowCreate
        )
    }
}

@Composable
private fun WorkflowRecipeRow(
    recipe: AgentWorkflowRecipeUi,
    selected: Boolean,
    onClick: () -> Unit,
    onOpenSchedule: () -> Unit
) {
    Column(
        modifier = Modifier
            .testTag("workflows.item.${recipe.recipeId}")
            .clickable(onClickLabel = "Selection ${recipe.name}", onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = recipe.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = recipeMeta(recipe),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (recipe.goalTemplatePreview.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = recipe.goalTemplatePreview,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = if (selected) "Selected" else "Preview",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(2.dp))
                McaButton(
                    style = McaButtonStyle.Text,
                    shape = ButtonDefaults.textShape,
                    onClick = onOpenSchedule,
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .testTag("workflows.schedule.open.${recipe.recipeId}")
                ) {
                    Text("Time")
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

private fun recipeMeta(recipe: AgentWorkflowRecipeUi): String = buildString {
    append(recipe.manualLabel).append(" · ").append(recipe.versionLabel)
    recipe.updatedLabel?.let { append(" :: Update ").append(it) }
}

@Composable
private fun WorkflowCreateDialog(
    draft: AgentWorkflowDraftUi,
    busy: Boolean,
    enabled: Boolean,
    onNameChange: (String) -> Unit,
    onGoalChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    McaDialog(
        modifier = Modifier.testTag("workflows.dialog"),
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("New Manual Formula") },
        text = {
            Column {
                Text(
                    text = "Saves only the name and the task target; no time jobs will be created or run backstage.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = draft.name,
                    onValueChange = onNameChange,
                    label = { Text("Formula Name") },
                    singleLine = true,
                    enabled = !busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("workflows.name")
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = draft.goalTemplate,
                    onValueChange = onGoalChange,
                    label = { Text("Mission objective") },
                    minLines = 3,
                    maxLines = 6,
                    enabled = !busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("workflows.goal")
                )
                val validation = draft.validationMessage
                if (validation != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = validation,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("workflows.dialog.error")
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
                    .testTag("workflows.cancel")
            ) {
                Text("Cancel")
            }
        },
        confirmButton = {
            McaButton(
                style = McaButtonStyle.Text,
                shape = ButtonDefaults.textShape,
                onClick = onSubmit,
                enabled = enabled,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("workflows.submit")
            ) {
                Text(if (busy) "Creating…" else "Create")
            }
        }
    )
}

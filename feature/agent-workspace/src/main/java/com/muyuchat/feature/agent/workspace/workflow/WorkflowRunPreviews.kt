package com.muyuchat.feature.agent.workspace.workflow

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.muyuchat.core.designsystem.McaTheme

/**
 * Fixed-state previews for the workflow run surface.
 *
 * Previews are compile-time documentation only; device screenshots, TalkBack, IME and large-font
 * evidence stays NOT_RUN until a real device pass.
 */

private fun previewDefinitions(): List<WorkflowRunDefinitionUi> = listOf(
    WorkflowRunDefinitionUi(
        definitionId = "recipe-weekly-review",
        displayName = "Weekly review",
        version = 3L,
        versionLabel = "v3",
        goalPreview = "Summarizes the records in the workspace and lists the three next week's actions.",
        updatedLabel = "Today, 09:12"
    ),
    WorkflowRunDefinitionUi(
        definitionId = "recipe-brief",
        displayName = "Briefing collation",
        version = 1L,
        versionLabel = "v1",
        goalPreview = "The main points of the article are organized inputs/brief.md.",
        updatedLabel = null
    )
)

private fun previewHistory(): List<WorkflowRunHistoryRowUi> = listOf(
    WorkflowRunHistoryRowUi(
        runId = "wfrun-2f4c9a1b",
        status = WorkflowRunStatus.COMPLETED,
        statusLabel = "Completed",
        triggerLabel = "Manual",
        timeLabel = "Two minutes ago",
        detailLabel = "recipe-weekly-review · v3"
    ),
    WorkflowRunHistoryRowUi(
        runId = "wfrun-8d3e0c77",
        status = WorkflowRunStatus.FAILED,
        statusLabel = "Failed",
        triggerLabel = "Manual",
        timeLabel = "1 hour ago",
        detailLabel = "recipe-brief · v1",
        errorCode = "WF_TOOL_NOT_REGISTERED"
    )
)

private fun loadedState(): WorkflowRunState = WorkflowRunState(
    definitions = previewDefinitions(),
    selectedDefinitionId = "recipe-weekly-review",
    history = previewHistory(),
    receipt = WorkflowRunReceiptUi(
        status = WorkflowRunReceiptStatus.COMPLETED,
        statusLabel = "Completed",
        runId = "wfrun-2f4c9a1b",
        finishedLabel = "Two minutes ago"
    ),
    lastRefreshLabel = "10:24"
)

@Preview(name = "Workflow Run - Loaded", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun WorkflowRunLoadedPreview() {
    McaTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            WorkflowRunScreen(state = loadedState(), actions = WorkflowRunActions())
        }
    }
}

@Preview(name = "Workflow running - empty state", showBackground = true, widthDp = 400, heightDp = 700)
@Composable
private fun WorkflowRunEmptyPreview() {
    McaTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            WorkflowRunScreen(state = WorkflowRunState(), actions = WorkflowRunActions())
        }
    }
}

@Preview(name = "Workflow running - ongoing", showBackground = true, widthDp = 400, heightDp = 800)
@Composable
private fun WorkflowRunRunningPreview() {
    McaTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            WorkflowRunScreen(
                state = loadedState().copy(
                    running = true,
                    receipt = null,
                    history = previewHistory().take(1)
                ),
                actions = WorkflowRunActions()
            )
        }
    }
}

@Preview(name = "Workflow running - error and replay", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun WorkflowRunErrorPreview() {
    McaTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            WorkflowRunScreen(
                state = loadedState().copy(
                    actionError = WorkflowRunStateHolder.RUN_FAILED,
                    receipt = WorkflowRunReceiptUi(
                        status = WorkflowRunReceiptStatus.REJECTED,
                        statusLabel = "Denied",
                        runId = null,
                        errorCode = "WF_VERSION_NOT_FOUND",
                        safeMessage = "The requested workflow version does not exist.",
                        finishedLabel = "Just now",
                        replay = true
                    )
                ),
                actions = WorkflowRunActions()
            )
        }
    }
}

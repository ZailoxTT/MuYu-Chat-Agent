package com.muyuchat.feature.agent.workspace.memory

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.muyuchat.core.designsystem.McaTheme

/**
 * Fixed-state previews for the memory management surface.
 *
 * Previews are compile-time documentation only; they are not the device visual review. Screenshot,
 * TalkBack, IME and large-font evidence stays NOT_RUN until a real device pass.
 */

private fun previewSpaces(): List<MemorySpaceRowUi> = listOf(
    MemorySpaceRowUi(
        spaceId = "space-preferences",
        displayName = "Preferences",
        description = "",
        itemCount = 3,
        itemsLabel = "3 Memories",
        egressLabel = "Locally Only",
        updatedLabel = "10:24"
    ),
    MemorySpaceRowUi(
        spaceId = "space-projects",
        displayName = "Project notes",
        description = "Job Rewinding and Interface Engagement",
        itemCount = 12,
        itemsLabel = "12 Memories",
        egressLabel = "Locally Only",
        updatedLabel = null
    )
)

private fun previewItems(): List<MemoryItemRowUi> = listOf(
    MemoryItemRowUi(
        spaceId = "space-preferences",
        itemId = "memory-1",
        title = "The meeting's tomorrow at 9:00",
        excerpt = "The meeting's tomorrow at 9:00",
        revision = 2L,
        sourceLabel = "Autoextract",
        updatedLabel = "Two minutes ago",
        revoked = false,
        hasSourceRef = true
    ),
    MemoryItemRowUi(
        spaceId = "space-preferences",
        itemId = "memory-2",
        title = "I like to drink ulong tea",
        excerpt = "I like to drink ulong tea",
        revision = 1L,
        sourceLabel = "Manual Recording",
        updatedLabel = "1 hour ago",
        revoked = false,
        hasSourceRef = false
    ),
    MemoryItemRowUi(
        spaceId = "space-preferences",
        itemId = "memory-3",
        title = "Deleted preference",
        excerpt = "The old preference that has been deleted can be restored after the display has been deleted.",
        revision = 3L,
        sourceLabel = "File Import",
        updatedLabel = "3 Days ago",
        revoked = true,
        hasSourceRef = true
    )
)

private fun previewCandidates(): List<MemoryCandidateRowUi> = listOf(
    MemoryCandidateRowUi(
        candidateId = "candidate-1",
        title = "Friday edition",
        text = "Remember: Friday",
        confidenceLabel = "High",
        originLabel = "Rule: number_explicit",
        duplicateLabel = null
    ),
    MemoryCandidateRowUi(
        candidateId = "candidate-2",
        title = "Love the ulong tea",
        text = "I like to drink ulong tea",
        confidenceLabel = "Medium",
        originLabel = "Model: local-fake-v1",
        duplicateLabel = "Exists in that space"
    )
)

private fun loadedState(
    includeRevoked: Boolean = false,
    items: List<MemoryItemRowUi> = previewItems()
): MemoryManagementState = MemoryManagementState(
    spaces = previewSpaces(),
    selectedSpaceId = "space-preferences",
    query = "",
    includeRevoked = includeRevoked,
    items = items.filter { includeRevoked || !it.revoked },
    itemsTotal = if (includeRevoked) items.size else items.count { !it.revoked },
    hasMoreItems = true,
    candidates = previewCandidates(),
    candidatesSubmittedLabel = "Just now",
    semanticLabel = "Word only search (no local vector configured)"
)

private fun previewActions(): MemoryManagementActions = MemoryManagementActions()

@Preview(name = "Memory Management - Loaded", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun MemoryManagementLoadedPreview() {
    McaTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            MemoryManagementScreen(state = loadedState(), actions = previewActions())
        }
    }
}

@Preview(name = "Memory Management - Contained Deleted", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun MemoryManagementRevokedPreview() {
    McaTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            MemoryManagementScreen(state = loadedState(includeRevoked = true), actions = previewActions())
        }
    }
}

@Preview(name = "Memory management - empty", showBackground = true, widthDp = 400, heightDp = 700)
@Composable
private fun MemoryManagementEmptyPreview() {
    McaTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            MemoryManagementScreen(
                state = MemoryManagementState(
                    spaces = previewSpaces(),
                    selectedSpaceId = "space-preferences",
                    items = emptyList(),
                    itemsTotal = 0,
                    semanticLabel = "Word only search (no local vector configured)"
                ),
                actions = previewActions()
            )
        }
    }
}

@Preview(name = "Memory Management - Errors & Edit", showBackground = true, widthDp = 400, heightDp = 900)
@Composable
private fun MemoryManagementErrorEditorPreview() {
    McaTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            MemoryManagementScreen(
                state = loadedState().copy(
                    actionError = MemoryManagementErrorUi(
                        code = "MEMORY_REVISION_CONFLICT",
                        message = "The entry has been modified by another operation, and please reopen it and save it."
                    ),
                    editor = MemoryEditorUi(
                        itemId = "memory-1",
                        title = "The meeting's tomorrow at 9:00",
                        text = "The meeting will be held tomorrow at 9:00 p.m. in the third floor conference room.",
                        expectedRevision = 2L,
                        loading = false
                    )
                ),
                actions = previewActions()
            )
        }
    }
}

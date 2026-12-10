package com.muyuchat.feature.chat

import com.muyuchat.core.designsystem.McaButton
import com.muyuchat.core.designsystem.McaButtonStyle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import com.muyuchat.feature.chat.ImeAwareAlertDialog as AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun ChatImageTranslationDraftDialog(
    draft: ChatImageTranslationDraftUi,
    onConfirm: (draftId: String, positive: String, negative: String?) -> Unit,
    onCancel: (draftId: String) -> Unit
) {
    var positive by rememberSaveable(draft.id) { mutableStateOf(draft.proposedPositive) }
    var negative by rememberSaveable(draft.id) {
        mutableStateOf(draft.proposedNegative.orEmpty())
    }
    AlertDialog(
        onDismissRequest = { onCancel(draft.id) },
        title = { Text("Confirm the graphic hint") },
        text = {
            Column(
                modifier = Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(draft.sourceLabel, style = MaterialTheme.typography.bodySmall)
                Text("Original Positive", style = MaterialTheme.typography.labelMedium)
                SelectionContainer {
                    Text(draft.originalPositive, style = MaterialTheme.typography.bodyMedium)
                }
                draft.originalNegative?.let { original ->
                    Text("Original Negative", style = MaterialTheme.typography.labelMedium)
                    SelectionContainer {
                        Text(original, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                OutlinedTextField(
                    value = positive,
                    onValueChange = { positive = it },
                    label = { Text("Positive hint used") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    maxLines = 7
                )
                OutlinedTextField(
                    value = negative,
                    onValueChange = { negative = it },
                    label = { Text("Negative hint used") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 5
                )
            }
        },
        confirmButton = {
            McaButton(style = McaButtonStyle.Text,
                onClick = {
                    onConfirm(
                        draft.id,
                        positive,
                        negative.takeIf {
                            it.isNotEmpty() ||
                                draft.originalNegative != null ||
                                draft.proposedNegative != null
                        }
                    )
                },
                enabled = positive.isNotBlank()
            ) { Text("Use hints") }
        },
        dismissButton = {
            McaButton(style = McaButtonStyle.Text,onClick = { onCancel(draft.id) }) {
                Text("Cancel")
            }
        }
    )
}

@Composable
internal fun ChatImageActionDraftDialog(
    draft: ChatImageActionDraftUi,
    onResolve: (draftId: String, proceed: Boolean, editedText: String) -> Unit
) {
    var editedText by rememberSaveable(draft.id) { mutableStateOf(draft.sourceText) }
    AlertDialog(
        onDismissRequest = { onResolve(draft.id, false, editedText) },
        title = { Text(if (draft.kind == ChatImageActionKind.AMBIGUOUS) "Confirm current round operation" else "Confirm Cloud Sorting") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(draft.reason, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = editedText,
                    onValueChange = { editedText = it },
                    label = { Text("Original Description") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 6
                )
            }
        },
        confirmButton = {
            McaButton(style = McaButtonStyle.Text,
                onClick = { onResolve(draft.id, true, editedText) },
                enabled = editedText.isNotBlank()
            ) { Text(if (draft.kind == ChatImageActionKind.AMBIGUOUS) "Generate image" else "Organise with Clouds") }
        },
        dismissButton = {
            McaButton(style = McaButtonStyle.Text,onClick = { onResolve(draft.id, false, editedText) }) {
                Text(if (draft.kind == ChatImageActionKind.AMBIGUOUS) "Keep chatting" else "Cancel")
            }
        }
    )
}

@Composable
internal fun ChatUltraFixSubmissionDialog(
    submission: Pair<String, ImageGenerationUiOptions>,
    onConfirm: (prompt: String, options: ImageGenerationUiOptions) -> Unit,
    onDismiss: () -> Unit
) {
    val (prompt, options) = submission
    val ultraFix = requireNotNull(options.ultraFix)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Refine the image with UltraFix?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "will be ${ultraFix.targetWidth}×${ultraFix.targetHeight} A piece of the picture is being processed" +
                        "It is usually significantly slower than normal generation and increases the heat of the equipment."
                )
                Text(
                    "Current Noise Step ${ultraFix.inversionSteps} Number of steps " +
                        "${ultraFix.refinementSteps}. It is recommended that the ratio should not exceed 0.5.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        },
        confirmButton = {
            McaButton(style = McaButtonStyle.Text,
                onClick = { onConfirm(prompt, options) }
            ) { Text("Start refining") }
        },
        dismissButton = {
            McaButton(style = McaButtonStyle.Text,onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
internal fun ChatNewConversationPickerDialog(
    show: Boolean,
    assistants: List<AssistantUiItem>,
    history: List<ChatHistoryItem>,
    selectedAssistantId: String?,
    onSelectAssistant: (assistantId: String) -> Unit,
    onResume: (sessionId: String) -> Unit,
    onCreate: (assistantId: String) -> Unit,
    onBack: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!show) return
    NewConversationAssistantDialog(
        assistants = assistants,
        history = history,
        selectedAssistantId = selectedAssistantId,
        onSelectAssistant = onSelectAssistant,
        onResume = onResume,
        onCreate = onCreate,
        onBack = onBack,
        onDismiss = onDismiss
    )
}

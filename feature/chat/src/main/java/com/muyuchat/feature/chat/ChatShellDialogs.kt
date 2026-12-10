package com.muyuchat.feature.chat

import com.muyuchat.core.designsystem.McaButton
import com.muyuchat.core.designsystem.McaButtonStyle
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

@Composable
fun ModelImportDialog(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    onImportDirectory: (Boolean) -> Unit,
    onImportFiles: (Boolean) -> Unit
) {
    if (!visible) return
    var modelImportTextOnly by rememberSaveable { mutableStateOf(false) }
    ImeAwareAlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text("Import local chat model") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("MNN recommends that a complete model directory or ZIP be selected to preserve subdirectories, terminologists and weights. GGUF, LiteRT-LM can directly select the model file. Import progress is viewed on the local model page.")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = modelImportTextOnly, onCheckedChange = { modelImportTextOnly = it })
                    Text("Import MNN chat component only (visual, audio not enabled)")
                }
                Text("Default full import. Pure chat mode requires a full chat weight and word breaker, which does not complete the missing file.")
                McaButton(style = McaButtonStyle.Text,onClick = {
                    onDismissRequest()
                    onImportDirectory(modelImportTextOnly)
                }) { Text("Select Model Directory") }
                McaButton(style = McaButtonStyle.Text,onClick = {
                    onDismissRequest()
                    onImportFiles(modelImportTextOnly)
                }) { Text("Select File / ZIP") }
            }
        },
        confirmButton = { McaButton(style = McaButtonStyle.Text,onClick = onDismissRequest) { Text("Cancel") } }
    )
}

@Composable
fun AppUpdatePromptDialog(
    versionName: String?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    if (versionName == null) return
    ImeAwareAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New version found") },
        text = {
            Text("MCA $versionName This is published in the official GitHub Release. After downloading, SHA-256, the package name and the version number are verified and then submitted to the system for installation.")
        },
        confirmButton = {
            McaButton(style = McaButtonStyle.Text,onClick = onConfirm) { Text("View Updates") }
        },
        dismissButton = {
            McaButton(style = McaButtonStyle.Text,onClick = onDismiss) { Text("Later") }
        }
    )
}

@Composable
fun ChatBrowserDialogs(
    internalBrowserUrl: String?,
    onDismissInternalBrowser: () -> Unit,
    browserTask: BrowserTask?,
    onBrowserTaskEvent: (BrowserTaskEvent) -> Unit
) {
    internalBrowserUrl?.let { url ->
        InternalBrowserDialog(
            initialUrl = url,
            onDismiss = onDismissInternalBrowser
        )
    }
    browserTask?.takeIf { task ->
        task.phase == BrowserTaskPhase.QUEUED || task.windowVisible
    }?.let { task ->
        InternalBrowserDialog(
            task = task,
            onTaskEvent = onBrowserTaskEvent,
            onDismiss = {
                onBrowserTaskEvent(BrowserTaskEvent(task.taskId, task.navigationId, BrowserTaskAction.CANCEL))
            }
        )
    }
}

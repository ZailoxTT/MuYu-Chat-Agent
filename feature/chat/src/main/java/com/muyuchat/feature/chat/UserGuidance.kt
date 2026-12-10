package com.muyuchat.feature.chat

import com.muyuchat.core.designsystem.McaButton
import com.muyuchat.core.designsystem.McaButtonStyle
import com.muyuchat.core.designsystem.McaChip
import android.content.ClipData
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.muyuchat.core.designsystem.McaDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.unit.dp
import com.muyuchat.core.designsystem.McaFeedbackPopup
import com.muyuchat.core.designsystem.rememberMcaFeedbackState
import kotlinx.coroutines.launch

internal enum class GuidanceAction(val label: String) {
    MODELS("Select model"), EDIT("Edit settings"), DETAILS("View details")
}

internal data class UserNotice(val problem: String, val nextStep: String, val action: GuidanceAction)

/**
 * Short, internals-free summary of a failed turn for the assistant body. The complete diagnostic
 * (stage, runtime, model, memory) stays in the status message and the "错误详情" dialog.
 */
public fun failureSummaryLine(message: String): String =
    userNotice(message)?.problem ?: "Generation did not complete"

// Legacy messages remain available in details. Only recognized failures get specific advice.
internal fun userNotice(message: String): UserNotice? = when {
    (message.startsWith("请先在模型") || message.contains("in the model manager", ignoreCase = true)) || (message.contains("未加载模型") || message.contains("no model loaded", ignoreCase = true)) ->
        UserNotice("No model is ready", "Select an existing model or download a recommended one.", GuidanceAction.MODELS)
    (message.contains("失败") || message.contains("failed", ignoreCase = true)) || (message.contains("不完整") || message.contains("incomplete", ignoreCase = true)) || (message.contains("不可用") || message.contains("unavailable", ignoreCase = true)) ||
            (message.contains("不支持") || message.contains("not supported", ignoreCase = true)) || (message.contains("无效") || message.contains("invalid", ignoreCase = true)) || (message.contains("必须") || message.contains("required", ignoreCase = true)) ||
            (message.contains("请先选择") || message.contains("select a", ignoreCase = true)) || (message.contains("超过") || message.contains("exceeds", ignoreCase = true)) ||
            (message.contains("请使用英文") || message.contains("use English", ignoreCase = true)) || (message.startsWith("当前模型仅支持英文") || message.contains("only accepts English", ignoreCase = true)) ||
            (message.contains("分词") || message.contains("tokeniz", ignoreCase = true)) || message.contains("Binder", ignoreCase = true) ||
            message.contains("worker", ignoreCase = true) || (message.contains("隔离进程") || message.contains("isolated process", ignoreCase = true)) ||
            (message.contains("超时") || message.contains("timed out", ignoreCase = true)) || (message.contains("卡住") || message.contains("stalled", ignoreCase = true)) -> when {
            (message.contains("不完整") || message.contains("incomplete", ignoreCase = true)) || (message.contains("组件校验失败") || message.contains("component verification failed", ignoreCase = true)) ->
                UserNotice("Model files are incomplete or failed verification", "In the model manager, check for missing components and download or import the model again.", GuidanceAction.MODELS)
            (message.startsWith("请使用英文") || message.startsWith("use English", ignoreCase = true)) || (message.startsWith("当前模型仅支持英文") || message.contains("only accepts English", ignoreCase = true)) ->
                UserNotice("The model cannot use this prompt", "Use an English prompt. Your original input is saved.", GuidanceAction.EDIT)
            (message.contains("尺寸") || message.contains("dimensions", ignoreCase = true)) || message.contains("CFG") || message.contains("Seed") ||
                (message.contains("采样器") || message.contains("sampler", ignoreCase = true)) || (message.contains("强度") || message.contains("strength", ignoreCase = true)) || (message.contains("参数") || message.contains("settings", ignoreCase = true)) ->
                UserNotice("Adjust generation settings", "Return to generation settings and choose values supported by this model.", GuidanceAction.EDIT)
            (message.contains("请先选择") || message.contains("select a", ignoreCase = true)) || (message.contains("不支持此生成方式") || message.contains("generation mode", ignoreCase = true)) ->
                UserNotice("Generation mode or input images are missing", "Choose a supported generation mode and add the required source image, mask, or control image.", GuidanceAction.EDIT)
            (message.contains("分词") || message.contains("tokeniz", ignoreCase = true)) || message.contains("Binder", ignoreCase = true) ||
                message.contains("worker", ignoreCase = true) || (message.contains("隔离进程") || message.contains("isolated process", ignoreCase = true)) ||
                (message.contains("超时") || message.contains("timed out", ignoreCase = true)) || (message.contains("卡住") || message.contains("stalled", ignoreCase = true)) ->
                UserNotice("Local inference did not complete", "Wait for the process to recover and try again. If the problem persists, reload the model and check the details.", GuidanceAction.DETAILS)
            else -> UserNotice("Request did not complete", "Check the stage and cause in the error details, then try again. If the problem persists, reload the model or choose another one.", GuidanceAction.DETAILS)
        }
    else -> null
}

@Composable
internal fun GuidanceNotice(
    message: String,
    onModels: () -> Unit,
    onEdit: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboard.current
    val notice = userNotice(message) ?: return
    var showDetails by rememberSaveable(message) { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(notice.problem, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.titleSmall)
        Text(notice.nextStep, style = MaterialTheme.typography.bodySmall)
        Row {
            McaButton(style = McaButtonStyle.Text,onClick = {
                when (notice.action) {
                    GuidanceAction.MODELS -> onModels()
                    GuidanceAction.EDIT -> onEdit()
                    GuidanceAction.DETAILS -> showDetails = true
                }
            }) { Text(notice.action.label) }
            if (notice.action != GuidanceAction.DETAILS) {
                McaButton(style = McaButtonStyle.Text,onClick = { showDetails = true }) { Text("Details") }
            }
            McaButton(style = McaButtonStyle.Text,onClick = onDismiss) { Text("Close") }
        }
    }
    if (showDetails) {
        // This owner lives with the modal; root Activity feedback is behind its window.
        val detailsFeedback = rememberMcaFeedbackState()
        val scope = rememberCoroutineScope()
        McaDialog(
            onDismissRequest = { showDetails = false },
            title = { Text("Error details") },
            text = {
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Text(message, modifier = Modifier.verticalScroll(rememberScrollState()))
                }
            },
            confirmButton = {
                Row {
                    McaButton(style = McaButtonStyle.Text,
                        onClick = {
                            scope.launch {
                                clipboard.setClipEntry(
                                    ClipEntry(ClipData.newPlainText("MCA", message))
                                )
                                detailsFeedback.post("Details copied")
                            }
                        }
                    ) { Text("Copy details") }
                    McaButton(style = McaButtonStyle.Text,onClick = { showDetails = false }) { Text("Back") }
                    McaFeedbackPopup(detailsFeedback)
                }
            }
        )
    }
}

@Composable
internal fun QuickStartDialog(onDismiss: () -> Unit, onChooseModel: () -> Unit) {
    var images by rememberSaveable { mutableStateOf(false) }
    McaDialog(
        onDismissRequest = onDismiss,
        title = { Text("Quick start") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row {
                    McaChip(selected = !images, onClick = { images = false }, label = { Text("Chat") })
                    McaChip(selected = images, onClick = { images = true }, label = { Text("Image generation") })
                }
                Text(if (images) "Download the raw map model on the recommended page or import the complete model package. \n\n2. Select the model on the picture page and keep the model default parameters. \n\n3. Enter a description of the picture and generate it, and save the result to the Gallery."
                    else "Download chat models on the recommended page or import models already in place. \n\n downloading the recommended model from this portal automatically loads the experimental model or existing model manually on the local page. \n\n3. Waiting for loading to complete, return to chat send problem.")
                Text(if (images) "Part of the model requires a hint in English; sizes are set by the model. When generation fails, the input will be kept and can be processed from the error hint."
                    else "When a cloud service account is already available, you can also configure connections on the cloud page managed by the model. Download, load and generate are at different stages.")
            }
        },
        confirmButton = { McaButton(style = McaButtonStyle.Text,onClick = onChooseModel) { Text("Open recommendations") } },
        dismissButton = { McaButton(style = McaButtonStyle.Text,onClick = onDismiss) { Text("Close") } }
    )
}

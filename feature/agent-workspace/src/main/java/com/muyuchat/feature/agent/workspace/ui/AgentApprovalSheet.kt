package com.muyuchat.feature.agent.workspace.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.muyuchat.core.designsystem.McaIcons
import com.muyuchat.core.agent.contract.AgentApprovalDecision
import com.muyuchat.core.designsystem.McaButton
import com.muyuchat.core.designsystem.McaButtonStyle
import com.muyuchat.feature.agent.workspace.AgentApprovalUi
import com.muyuchat.feature.agent.workspace.AgentOverwriteUi
import com.muyuchat.core.designsystem.McaIconSize

/**
 * One-shot approval sheet in the DSH conversation language. The middle section scrolls inside a
 * 28dp sheet, the deny/allow actions stay pinned and reachable, and nothing requests initial
 * focus, so the destructive allow action is never the default focus target.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AgentApprovalSheet(
    approval: AgentApprovalUi,
    inFlight: Boolean,
    errorMessage: String?,
    onDecision: (AgentApprovalDecision) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .padding(horizontal = 20.dp)
                .testTag("agent.approval.sheet")
        ) {
            ApprovalHeader(approval)
            Spacer(Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                if (approval.expired) {
                    ApprovalWarningCard("The authorization has expired and the operation is not allowed to take effect.")
                    Spacer(Modifier.height(10.dp))
                }
                approval.scopeSummary?.let { scope ->
                    ApprovalGroupCard("Scope of resources", listOf(scope))
                    Spacer(Modifier.height(10.dp))
                }
                ApprovalGroupCard("Read Target", approval.readTargets)
                ApprovalGroupCard("Writing Target", approval.writeTargets)
                ApprovalGroupCard("Network objectives", approval.networkTargets)
                approval.overwrite?.let { overwrite ->
                    Spacer(Modifier.height(10.dp))
                    OverwriteCard(overwrite)
                }
                approval.argumentsSummary?.let { arguments ->
                    Spacer(Modifier.height(10.dp))
                    ApprovalArgumentsCard(
                        arguments = arguments,
                        truncated = approval.argumentsTruncated
                    )
                }
                if (!approval.hasStructuredDetails) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Operator does not provide a structured summary of objectives; the freeze below is the exact binding of this authorization.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(10.dp))
                ApprovalBoundIdentityCard(approval)
                Spacer(Modifier.height(10.dp))
                ApprovalFrozenBindingCard(approval)
                if (errorMessage != null) {
                    Spacer(Modifier.height(10.dp))
                    ApprovalWarningCard(errorMessage)
                }
                Spacer(Modifier.height(12.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                McaButton(
                    style = McaButtonStyle.Outlined,
                    shape = ButtonDefaults.outlinedShape,
                    onClick = { onDecision(AgentApprovalDecision.DENY) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("agent.approval.deny"),
                    enabled = !inFlight && approval.actionable
                ) {
                    Text("Deny")
                }
                McaButton(
                    style = McaButtonStyle.Primary,
                    shape = ButtonDefaults.shape,
                    onClick = { onDecision(AgentApprovalDecision.ALLOW_ONCE) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("agent.approval.allowOnce"),
                    enabled = !inFlight && approval.actionable
                ) {
                    Text("Allowed once")
                }
            }
            McaButton(
                style = McaButtonStyle.Text,
                shape = ButtonDefaults.textShape,
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .heightIn(min = 48.dp)
                    .padding(bottom = 8.dp)
            ) {
                Text("I'll deal with it later")
            }
        }
    }
}

@Composable
private fun ApprovalHeader(approval: AgentApprovalUi) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(42.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = McaIcons.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(McaIconSize.M)
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Tool Authorization Request",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = approval.toolLabel ?: approval.toolAction,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            approval.actionLabel?.takeIf { it != approval.toolLabel }?.let { action ->
                Text(
                    text = action,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = "Source: ${approval.source.label}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("agent.approval.source")
            )
            Text(
                text = "${approval.statusLabel} · ${approval.expiresText}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ApprovalGroupCard(label: String, targets: List<String>) {
    if (targets.isEmpty()) return
    Spacer(Modifier.height(10.dp))
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            targets.forEach { target ->
                Text(
                    text = target,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(vertical = 1.dp)
                )
            }
        }
    }
}

@Composable
private fun OverwriteCard(overwrite: AgentOverwriteUi) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Text(
                text = "Override changes",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            overwrite.path?.let { path ->
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Path: $path",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.height(6.dp))
            OverwriteHashLine("Overwrite Before", overwrite.beforeHash ?: "New File")
            OverwriteHashLine("Overwrite After", overwrite.afterHash ?: "Not provided")
        }
    }
}

@Composable
private fun OverwriteHashLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(52.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun ApprovalArgumentsCard(arguments: String, truncated: Boolean) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Text(
                text = "Summary of parameters",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            SelectionContainer {
                Text(
                    text = arguments,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (truncated) {
                Text(
                    text = "A summary of the parameters has been cut and only the complete parameters after the freeze are used.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun ApprovalBoundIdentityCard(approval: AgentApprovalUi) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        ),
        modifier = Modifier.testTag("agent.approval.binding")
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Text(
                text = "Identified",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Identity ${approval.principal ?: "Not provided"} :: Authorization ${approval.approvalIdShort}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Call ${approval.invocationIdShort} Run epoch ${approval.runEpoch}" +
                    " · • Strategy v ${approval.policyVersion}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ApprovalFrozenBindingCard(approval: AgentApprovalUi) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Text(
                text = "Freeze binding",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Parameters ${approval.argsHashShort} · Schema ${approval.schemaHashShort}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Resources ${approval.resourceFingerprintShort} • Strategy v ${approval.policyVersion}" +
                    " · Run epoch ${approval.runEpoch}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ApprovalWarningCard(message: String) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = message,
            modifier = Modifier.padding(12.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer
        )
    }
}

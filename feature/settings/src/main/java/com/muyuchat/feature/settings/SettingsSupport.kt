package com.muyuchat.feature.settings

import com.muyuchat.core.designsystem.McaIcons
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.muyuchat.core.designsystem.McaMotion
import com.muyuchat.core.designsystem.mcaPressScale

@Composable
internal fun ExpandableSettingsCard(
    title: String,
    summary: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(
            modifier = Modifier
                .padding(12.dp)
                .animateContentSize(McaMotion.sizeChangePx),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ExpandableSettingsHeader(
                title = title,
                summary = summary,
                expanded = expanded,
                onClick = { onExpandedChange(!expanded) }
            )
            // Size is owned by animateContentSize above; this only fades the expanded content.
            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn(animationSpec = McaMotion.fade()),
                exit = fadeOut(animationSpec = McaMotion.fade())
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HorizontalDivider()
                    content()
                }
            }
        }
    }
}

@Composable
internal fun ExpandableSettingsInlineSection(
    title: String,
    summary: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f), RoundedCornerShape(8.dp))
            .animateContentSize(McaMotion.sizeChangePx)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ExpandableSettingsHeader(
            title = title,
            summary = summary,
            expanded = expanded,
            onClick = { onExpandedChange(!expanded) }
        )
        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(animationSpec = McaMotion.fade()),
            exit = fadeOut(animationSpec = McaMotion.fade())
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                content()
            }
        }
    }
}

@Composable
private fun ExpandableSettingsHeader(
    title: String,
    summary: String,
    expanded: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    // Draw-phase rotation: the arrow never re-composes while the spring runs.
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = McaMotion.sizeChange,
        label = "settings-expand-arrow"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // Accessibility: the two-line header makes this row a full-width click target; keep it
            // at least 44dp tall without changing typography or horizontal density.
            .heightIn(min = 44.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                onClick = onClick
            )
            .semantics {
                // The clickable row, not the decorative chevron, announces the expand state.
                role = Role.Button
                stateDescription = if (expanded) "Collapse" else "Expand"
            }
            .mcaPressScale(interactionSource),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold)
            Text(
                summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        // Decorative: the header row above already announces expanded/collapsed.
        Icon(
            imageVector = McaIcons.KeyboardArrowDown,
            contentDescription = null,
            modifier = Modifier.graphicsLayer { rotationZ = rotation }
        )
    }
}

@Composable
internal fun HelpTextBlock(
    title: String,
    primary: String,
    secondary: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, fontWeight = FontWeight.Bold)
        Text(primary, style = MaterialTheme.typography.bodySmall)
        Text(
            secondary,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

internal fun WebSearchDiagnosticUiItem.toEvidenceText(): String =
    buildString {
        appendLine("MCA web search diagnostics")
        appendLine("Status:  ${if (success) "Success" else "Incomplete"}")
        appendLine("Services:  $providerLabel")
        appendLine("Trigger:  $triggerModeLabel")
        appendLine("Time:  $createdAtText")
        appendLine("Time-consuming:  ${elapsedMs}ms")
        appendLine("Source:  $sourceCount")
        if (cacheStatus.isNotBlank()) {
            appendLine("Cache:  $cacheStatus")
        }
        if (closedLoopChecks.isNotEmpty()) {
            appendLine("The closed circle evidence: ")
            closedLoopChecks.forEachIndexed { index, value ->
                appendLine("${index + 1}. $value")
            }
        }
        if (triggerReasons.isNotEmpty()) {
            appendLine("Trigger basis: ")
            triggerReasons.forEachIndexed { index, value ->
                appendLine("${index + 1}. $value")
            }
        }
        if (warnings.isNotEmpty()) {
            appendLine("Retrieval warning: ")
            warnings.forEachIndexed { index, value ->
                appendLine("${index + 1}. $value")
            }
        }
        if (healthLabel.isNotBlank()) {
            appendLine("Retrieving health:  $healthLabel ($healthScore/100)")
            if (healthReasons.isNotEmpty()) {
                appendLine("Health grounds:  ${healthReasons.joinToString(" · ")}")
            }
        }
        val troubleshootingAdvice = webSearchTroubleshootingAdvice()
        if (troubleshootingAdvice.isNotEmpty()) {
            appendLine("Recommendations addressed: ")
            troubleshootingAdvice.forEachIndexed { index, value ->
                appendLine("${index + 1}. $value")
            }
        }
        if (qualityLabel.isNotBlank()) {
            appendLine("Quality of information:  $qualityLabel ($qualityScore/100)")
            if (sourceTrustSummary.isNotEmpty()) {
                appendLine("Source type:  ${sourceTrustSummary.joinToString(" · ")}")
            }
            if (qualityReasons.isNotEmpty()) {
                appendLine("Quality basis:  ${qualityReasons.joinToString(" · ")}")
            }
        }
        if (researchConfidenceLabel.isNotBlank()) {
            appendLine("Research confidence:  $researchConfidenceLabel ($researchConfidenceScore/100)")
            if (researchEvidenceGroups.isNotEmpty()) {
                appendLine("Sub-group of evidence:  ${researchEvidenceGroups.joinToString(" · ")}")
            }
            if (researchConflictWarnings.isNotEmpty()) {
                appendLine("Conflict/uncertainty:  ${researchConflictWarnings.joinToString(" · ")}")
            }
            if (researchSynthesisGuidance.isNotEmpty()) {
                appendLine("Consolidated recommendations:  ${researchSynthesisGuidance.joinToString(" · ")}")
            }
        }
        appendLine("Question:  ${query.ifBlank { "No query" }}")
        appendLine("Results:  $message")
        if (searchedQueries.isNotEmpty()) {
            appendLine("Retrieving words: ")
            searchedQueries.forEachIndexed { index, value ->
                appendLine("${index + 1}. $value")
            }
        }
        if (directUrls.isNotEmpty()) {
            appendLine("Web site: ")
            directUrls.forEachIndexed { index, value ->
                appendLine("${index + 1}. $value")
            }
        }
        if (topSources.isNotEmpty()) {
            appendLine("Source: ")
            topSources.forEachIndexed { index, source ->
                appendLine("${index + 1}. ${source.title.ifBlank { source.url }}")
                appendLine("   URL: ${source.url}")
                if (source.trustLabel.isNotBlank() || source.hostLabel.isNotBlank()) {
                    appendLine("   Type:  ${listOf(source.trustLabel, source.hostLabel).filter { it.isNotBlank() }.joinToString(" · ")}")
                }
                if (source.provider.isNotBlank()) appendLine("   Provider: ${source.provider}")
                if (source.snippet.isNotBlank()) appendLine("   Summary:  ${source.snippet}")
            }
        }
    }.trim()

@Composable
internal fun InfoCard(title: String, primary: String, secondary: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, fontWeight = FontWeight.Bold)
            Text(primary)
            if (secondary.isNotBlank()) {
                Text(secondary, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
internal fun InfoLine(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall)
    }
}

internal fun formatKb(kb: Long): String {
    val gb = kb / 1024.0 / 1024.0
    val mb = kb / 1024.0
    return if (gb >= 1.0) "%.2f GB".format(gb) else "%.0f MB".format(mb)
}

internal fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val units = listOf("B", "KB", "MB", "GB")
    var value = bytes.toDouble()
    var unitIndex = 0
    while (value >= 1024.0 && unitIndex < units.lastIndex) {
        value /= 1024.0
        unitIndex += 1
    }
    return if (unitIndex == 0) {
        "${value.toLong()} ${units[unitIndex]}"
    } else {
        "%.1f %s".format(value, units[unitIndex])
    }
}

internal fun shortName(value: String): String =
    value.substringAfterLast('/')
        .substringAfterLast('\\')
        .ifBlank { value }
        .let { if (it.length > 32) it.take(29) + "..." else it }

internal fun friendlyError(error: String): String = when {
    "no backends are loaded" in error -> "The backend of the engine is not initialized, please restart the APP or reload the model."
    "connection abort" in error.lowercase() -> "Network connections are interrupted and can be downloaded at a later stage."
    "out of memory" in error.lowercase() || "oom" in error.lowercase() -> "Insufficient memory, small models or lower context are recommended."
    "not gguf" in error.lowercase() -> "The file is not a loaded GGUF model."
    else -> error.lineSequence().firstOrNull().orEmpty().let { if (it.length > 80) it.take(77) + "..." else it }
}

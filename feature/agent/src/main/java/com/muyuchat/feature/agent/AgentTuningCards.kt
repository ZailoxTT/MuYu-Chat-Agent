@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.muyuchat.feature.agent

import com.muyuchat.core.designsystem.*

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.muyuchat.core.advisor.AgentCandidate
import com.muyuchat.core.advisor.AgentRecommendation
import com.muyuchat.core.designsystem.McaMotion
import com.muyuchat.core.tuning.PerformanceMode
import com.muyuchat.core.tuning.UserPreference

/**
 * W9: stable projection for [SmartDebugCard]. Only the six values the card actually reads are
 * passed, so runtime/progress updates that leave them unchanged can skip the card entirely.
 */
internal data class SmartDebugCardUi(
    val preference: UserPreference,
    val isBusy: Boolean,
    val loadedModelName: String?,
    val hasBenchmark: Boolean,
    val hasRecommendation: Boolean,
    val localStabilitySmokeSummary: String?
)

@Composable
internal fun SmartDebugCard(
    state: SmartDebugCardUi,
    onPreferenceChange: (UserPreference) -> Unit,
    onQuickDebug: () -> Unit,
    onStandardDebug: () -> Unit,
    onDeepDebug: () -> Unit,
    onPowerDebug: () -> Unit,
    onStabilitySmoke: (() -> Unit)?,
    onAgentInfo: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(McaIcons.Science, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Smart debugging", fontWeight = FontWeight.Bold)
                }
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        "Smart debugging",
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Text(
                "Current model: ${shortName(state.loadedModelName) ?: "Not loaded"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "The package is responsible for the actual monitoring and reconciliation, and the current model is responsible for the interpretation of the debugging results.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionTitle("Debug Target")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(PerformanceMode.PowerSave, PerformanceMode.Balanced, PerformanceMode.Speed).forEach { mode ->
                        McaChip(
                            selected = state.preference.mode == mode,
                            onClick = { onPreferenceChange(state.preference.copy(mode = mode)) },
                            label = { Text(mode.label) }
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(PerformanceMode.Quality, PerformanceMode.LongContext).forEach { mode ->
                        McaChip(
                            selected = state.preference.mode == mode,
                            onClick = { onPreferenceChange(state.preference.copy(mode = mode)) },
                            label = { Text(mode.label) }
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                McaButton(style = McaButtonStyle.Primary,
                    onClick = onQuickDebug,
                    enabled = !state.isBusy && state.loadedModelName != null,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Quick Debug")
                }
                McaButton(style = McaButtonStyle.Outlined,
                    onClick = onStandardDebug,
                    enabled = !state.isBusy && state.loadedModelName != null,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Standard debugging")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                McaButton(style = McaButtonStyle.Outlined,
                    onClick = onDeepDebug,
                    enabled = !state.isBusy && state.loadedModelName != null,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Depth Debug")
                }
                McaButton(style = McaButtonStyle.Outlined,
                    onClick = onPowerDebug,
                    enabled = !state.isBusy && state.loadedModelName != null,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Electro-debugging")
                }
            }
            McaButton(style = McaButtonStyle.Text, onClick = onAgentInfo, modifier = Modifier.fillMaxWidth()) {
                Text(if (!state.hasBenchmark || !state.hasRecommendation) "References" else "Debug Interpretation")
            }
            McaButton(style = McaButtonStyle.Outlined,
                onClick = { onStabilitySmoke?.invoke() },
                enabled = onStabilitySmoke != null && !state.isBusy && state.loadedModelName != null,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text("Stabilization Self-check")
            }
            state.localStabilitySmokeSummary?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun CurrentModelReportCard(
    loadedModelName: String?,
    presentation: AgentCurrentModelReportPresentation?
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(McaIcons.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Current model medical examination", fontWeight = FontWeight.Bold)
            }
            Text(shortName(loadedModelName) ?: "No model loaded", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            val labels = presentation?.labels
            if (labels == null) {
                Text("When the model is loaded, the baseline is automatically short; it can also be remeasured manually.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StaticStatusTag(labels.speedText)
                    StaticStatusTag(labels.firstTokenText)
                    StaticStatusTag(labels.stabilityText)
                }
                presentation.autoTuningSummary?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
internal fun RuntimeProfileCard(
    state: AgentUiState,
    onStartTuning: ((AgentTuningMode, Boolean) -> Unit)?,
    onPauseTuning: (() -> Unit)?,
    onResumeTuning: (() -> Unit)?,
    onCancelTuning: (() -> Unit)?,
    onQueryTuningJob: (() -> Unit)?,
    onApplyPendingProfile: (() -> Unit)?,
    onDiscardPendingProfile: (() -> Unit)?,
    onRollbackProfile: (() -> Unit)?
) {
    var selectedMode by rememberSaveable { mutableStateOf(AgentTuningMode.QUICK) }
    var autoApply by rememberSaveable { mutableStateOf(false) }
    val jobState = state.tuningJobState
    val pending = state.pending
    val rollback = state.rollback
    val controlsConnected = listOf(
        onStartTuning,
        onPauseTuning,
        onResumeTuning,
        onCancelTuning,
        onQueryTuningJob,
        onApplyPendingProfile,
        onDiscardPendingProfile,
        onRollbackProfile
    ).any { it != null }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Run Configuration and Optimization Tasks", fontWeight = FontWeight.Bold)
                Text(
                    "There are three sets of independences for Profile, engines and missions; Activity reconstruction only asks for the same task and does not miscalculate the candidate as a failure.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            RuntimeStatusLine(
                label = "Current Profile",
                value = buildString {
                    append(shortIdentifier(state.profileId) ?: "Not established")
                    state.revision?.let { append(" · r$it") }
                }
            )
            RuntimeStatusLine(
                label = "Record / Validation",
                value = "${state.profileRecordState.label} · ${state.verification.label}"
            )
            RuntimeStatusLine(
                label = "Engine/ Job",
                value = "${state.engineLifecycle.label} · ${jobState.label}"
            )

            if (state.reloadRequired) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        "Model execution parameters have changed and need to be applied and reloaded. The generating parameters for an assistant or session do not trigger a load.",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }

            pending?.let { value ->
                RuntimeStatusLine(
                    label = "Candidates to be applied",
                    value = buildString {
                        append(shortIdentifier(value.profileId) ?: "Suspended")
                        value.revision?.let { append(" · r$it") }
                        value.summary?.takeIf(String::isNotBlank)?.let { append(" · $it") }
                    }
                )
            }
            rollback?.takeIf { it.available }?.let { value ->
                RuntimeStatusLine(
                    label = "Rollback Target",
                    value = buildString {
                        append(shortIdentifier(value.targetProfileId) ?: "Previous Stable Configuration")
                        value.targetRevision?.let { append(" · r$it") }
                        value.summary?.takeIf(String::isNotBlank)?.let { append(" · $it") }
                    }
                )
            }

            val progress = state.candidateProgress
            if (state.phase != null || state.etaSeconds != null || progress.total > 0) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        buildString {
                            append(state.phase?.takeIf(String::isNotBlank) ?: jobState.label)
                            state.etaSeconds?.takeIf { it >= 0L }?.let { append(" · • Projected surplus ${formatEta(it)}") }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    if (progress.total > 0) {
                        LinearProgressIndicator(
                            progress = { progress.fraction },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            buildString {
                                append("Candidates ${progress.completed.coerceIn(0, progress.total)}/${progress.total}")
                                progress.currentCandidate?.takeIf(String::isNotBlank)?.let { append(" · $it") }
                                append(" • Adoption ${progress.passed} :: Rejection ${progress.rejected}")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("Modified Mode", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    AgentTuningMode.entries.forEach { mode ->
                        McaChip(
                            selected = selectedMode == mode,
                            onClick = { selectedMode = mode },
                            enabled = !jobState.isActive && !state.isBusy,
                            label = { Text(mode.label) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-Application After Adoption", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Default closes; you click \" Apply and Reload \" before temporarily saving the candidate when closing.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    McaSwitch(
                        checked = autoApply,
                        onCheckedChange = { autoApply = it },
                        contentDescription = "Auto-Application After Adoption",
                        enabled = !jobState.isActive && !state.isBusy
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                McaButton(style = McaButtonStyle.Primary,
                    onClick = { onStartTuning?.invoke(selectedMode, autoApply) },
                    enabled = onStartTuning != null && !state.isBusy && state.loadedModelName != null && jobState.canStart,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Start the modulation")
                }
                McaButton(style = McaButtonStyle.Outlined,
                    onClick = { onPauseTuning?.invoke() },
                    enabled = onPauseTuning != null &&
                        jobState.canPauseSearch(pending?.readyToApply == true),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Pause")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                McaButton(style = McaButtonStyle.Outlined,
                    onClick = { onResumeTuning?.invoke() },
                    enabled = onResumeTuning != null &&
                        jobState.canResumeSearch(pending?.readyToApply == true),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Keep running")
                }
                McaButton(style = McaButtonStyle.Outlined,
                    onClick = { onCancelTuning?.invoke() },
                    enabled = onCancelTuning != null &&
                        jobState.canCancelSearch(pending?.readyToApply == true),
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(if (jobState == AgentTuningJobState.CANCELING) "Canceling" else "Cancel task")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                McaButton(style = McaButtonStyle.Primary,
                    onClick = { onApplyPendingProfile?.invoke() },
                    enabled = onApplyPendingProfile != null &&
                        pending?.readyToApply == true &&
                        !state.isBusy &&
                        jobState.canApplyPendingWhenIdle,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Apply & & Reload")
                }
                McaButton(style = McaButtonStyle.Outlined,
                    onClick = { onDiscardPendingProfile?.invoke() },
                    enabled = onDiscardPendingProfile != null && pending?.readyToApply == true && !state.isBusy,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Undo Changes")
                }
            }
            McaButton(style = McaButtonStyle.Outlined,
                onClick = { onRollbackProfile?.invoke() },
                enabled = onRollbackProfile != null && rollback?.available == true && !state.isBusy,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text("Roll back to stabilization configuration")
            }
            McaButton(style = McaButtonStyle.Text,
                onClick = { onQueryTuningJob?.invoke() },
                enabled = onQueryTuningJob != null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Query Task Status")
            }
            Text(
                if (controlsConnected) {
                    "Models can still be searched or cancelled while they are busy; operations that change the model ' s life cycle await a secure boundary."
                } else {
                    "The task control is not yet accessible; the status field and the operational portal have been maintained and access will not require changes to the page structure."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun RuntimeStatusLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            label,
            modifier = Modifier.weight(0.36f),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            value,
            modifier = Modifier.weight(0.64f),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium
        )
    }
}

/** W9: stable copy for the recommendation card so runtime updates do not rebuild it. */
internal data class RecommendationCardUi(
    val riskLabel: String,
    val explanation: String,
    val contextText: String,
    val threadsText: String,
    val replyText: String,
    val reason: String
)

internal fun recommendationCardUi(recommendation: AgentRecommendation): RecommendationCardUi =
    RecommendationCardUi(
        riskLabel = recommendation.risk.name,
        explanation = recommendation.explanation,
        contextText = "Context ${recommendation.tuningPlan.nCtx}",
        threadsText = "Thread ${recommendation.tuningPlan.nThreads}",
        replyText = "Reply ${recommendation.tuningPlan.nPredict}",
        reason = recommendation.tuningPlan.reason
    )

/** W9: stable copy for one candidate row; [modelId] doubles as the list's stable key. */
internal data class CandidateCardUi(
    val modelId: String,
    val title: String,
    val specification: String,
    val expectation: String,
    val reason: String
)

internal fun candidateCardUi(candidate: AgentCandidate): CandidateCardUi =
    CandidateCardUi(
        modelId = candidate.model.id,
        title = shortName(candidate.model.displayName) ?: "Candidate Model",
        specification = "${sourceText(candidate.model.source)} · ${candidate.model.parametersB ?: "?"}B · ${candidate.model.quant ?: "Unknown Quantitative"} :: Matching ${candidate.score}",
        expectation = "Projected ${candidate.expectedDecodeTpsRange} · ${candidate.memoryRisk}",
        reason = candidate.reason
    )

@Composable
internal fun RecommendationCard(
    ui: RecommendationCardUi,
    onApplyRecommendation: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(McaIcons.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Recommended parameters", fontWeight = FontWeight.Bold)
                }
                RiskBadge(ui.riskLabel)
            }
            Text(ui.explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StaticStatusTag(ui.contextText)
                StaticStatusTag(ui.threadsText)
                StaticStatusTag(ui.replyText)
            }
            if (ui.reason.isNotBlank()) {
                Text(ui.reason, style = MaterialTheme.typography.bodySmall)
            }
            McaButton(style = McaButtonStyle.Primary,
                onClick = onApplyRecommendation,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(8.dp)
            ) {
                Text("Apply Parameter")
            }
        }
    }
}

// Preserve chip-equivalent density without exposing click semantics.
@Composable
internal fun StaticStatusTag(text: String, modifier: Modifier = Modifier) {
    // Layout is driven only by the current label; the outgoing label is drawn in a matchParentSize
    // overlay, so this cross-fade never changes the tag's measured size or the row geometry.
    val outgoingLabel = remember { mutableStateOf<String?>(null) }
    val outgoingAlpha = remember { Animatable(1f) }
    val shownLabel = remember { mutableStateOf(text) }
    LaunchedEffect(text) {
        if (text == shownLabel.value) return@LaunchedEffect
        outgoingLabel.value = shownLabel.value
        shownLabel.value = text
        outgoingAlpha.snapTo(1f)
        outgoingAlpha.animateTo(0f, McaMotion.fade(160))
        outgoingLabel.value = null
    }
    Surface(
        modifier = modifier.heightIn(min = 32.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(8.dp)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            outgoingLabel.value?.let { previous ->
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer { alpha = outgoingAlpha.value },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = previous,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun RiskBadge(label: String) {
    Surface(
        color = when (label.lowercase()) {
            "low" -> Color(0xFFE6F4EA)
            "medium" -> Color(0xFFFFF4D7)
            else -> Color(0xFFFCE8E6)
        },
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            "Risk ${riskText(label)}",
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = when (label.lowercase()) {
                "low" -> Color(0xFF137333)
                "medium" -> Color(0xFFB06000)
                else -> Color(0xFFC5221F)
            }
        )
    }
}

@Composable
internal fun CandidateCard(ui: CandidateCardUi) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(ui.title, fontWeight = FontWeight.Bold)
            Text(ui.specification)
            Text(ui.expectation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(ui.reason, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun shortIdentifier(value: String?): String? =
    value?.takeIf { it.isNotBlank() }?.let {
        if (it.length > 20) "${it.take(9)}…${it.takeLast(7)}" else it
    }

private fun formatEta(seconds: Long): String = when {
    seconds >= 3600L -> "${seconds / 3600L} hours ${(seconds % 3600L) / 60L} min"
    seconds >= 60L -> "${seconds / 60L} min ${seconds % 60L} sec"
    else -> "${seconds} sec"
}

private fun riskText(label: String): String = when (label.lowercase()) {
    "low" -> "Low"
    "medium" -> "Medium"
    "high" -> "High"
    "blocked" -> "Stop"
    else -> "Unknown"
}

private fun sourceText(source: String): String = when (source.lowercase()) {
    "local" -> "On device"
    "modelscope" -> "ModelScope"
    else -> source.ifBlank { "Unknown source" }
}

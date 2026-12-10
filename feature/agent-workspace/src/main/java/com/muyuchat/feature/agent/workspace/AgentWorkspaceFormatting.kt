package com.muyuchat.feature.agent.workspace

import com.muyuchat.core.agent.contract.AgentModelLoadState
import com.muyuchat.core.agent.contract.AgentProtocolMode
import com.muyuchat.core.agent.contract.AgentRetryability
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Pure display formatting for the Agent workspace. No Android type, no locale-dependent test
 * assertions on the clock: dates are relative and times only appear in sanitized event details.
 */

private const val MINUTE_MILLIS = 60_000L
private const val HOUR_MILLIS = 3_600_000L
private const val DAY_MILLIS = 86_400_000L
private const val KIB = 1_024.0

internal fun formatRelativeTime(nowMillis: Long, thenMillis: Long): String {
    val delta = nowMillis - thenMillis
    if (delta < MINUTE_MILLIS) return "Just now"
    if (delta < HOUR_MILLIS) return "${delta / MINUTE_MILLIS} A minute ago"
    if (delta < DAY_MILLIS) return "${delta / HOUR_MILLIS} Hours ago"
    return "${delta / DAY_MILLIS} Days ago"
}

internal fun formatClockTime(millis: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))

internal fun formatBytes(bytes: Long): String {
    if (bytes < 1_024L) return "${bytes.coerceAtLeast(0L)} B"
    val kib = bytes / KIB
    if (kib < 1_024.0) return String.format(Locale.ROOT, "%.1f KB", kib)
    val mib = kib / KIB
    if (mib < 1_024.0) return String.format(Locale.ROOT, "%.1f MB", mib)
    return String.format(Locale.ROOT, "%.2f GB", mib / KIB)
}

/** Hashes are display-only; the full value is never claimed to be verified by the page. */
internal fun formatShortHash(hash: String?): String {
    val value = hash?.trim().orEmpty()
    if (value.isEmpty()) return "—"
    return if (value.length <= 16) value else value.take(12) + "…"
}

internal fun formatDurationShort(millis: Long): String {
    val totalSeconds = (millis.coerceAtLeast(0L) / 1_000L)
    if (totalSeconds < 60L) return "$totalSeconds sec"
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    if (minutes < 60L) return "$minutes min $seconds sec"
    return "${minutes / 60L} h ${minutes % 60L} min"
}

internal fun protocolLabel(mode: AgentProtocolMode): String = when (mode) {
    AgentProtocolMode.NATIVE -> "Native protocol"
    AgentProtocolMode.PROMPTED_V1 -> "Phrasing Protocol V1"
    AgentProtocolMode.NONE -> "Unsupported Agent protocol"
}

internal fun offlineLabel(availableOffline: Boolean): String =
    if (availableOffline) "Offline Available" else "Need for networking"

internal const val LOCAL_MODEL_SECTION_TITLE = "Local models"
internal const val CLOUD_MODEL_SECTION_TITLE = "Cloud models"
internal const val MODEL_LOADED_BADGE = "Loaded"
internal const val MODEL_UNLOADED_BADGE = "Not loaded"
internal const val MODEL_UNLOADED_ACTION = "Go load the chat page"
internal const val MODEL_DIRECT_LOAD_ACTION = "Direct Load"
internal const val MODEL_UNLOADED_SELECTION_REASON = "The model has been installed but is not loaded and cannot start the task."
internal const val MODEL_OFFLINE_SELECTION_REASON = "Currently offline, selected models need to be networked."
internal const val CLOUD_PROTOCOL_UNSUPPORTED_REASON = "This agreement is not supported, Agent"

/**
 * Badge text for a local catalog entry. A loaded local model gets an explicit check badge instead of
 * silently looking identical to an unloaded entry; cloud entries have no local engine load state and
 * therefore no load badge.
 */
internal fun modelLoadBadge(loadState: AgentModelLoadState): String = when (loadState) {
    AgentModelLoadState.LOADED -> MODEL_LOADED_BADGE
    AgentModelLoadState.UNLOADED -> MODEL_UNLOADED_BADGE
}

internal fun modelUnloadedHint(modelDisplayName: String): String =
    "\"$modelDisplayName. Please go to the chat page to load."

/** Picker-specific wording: this surface offers both the direct load and the leave-tab path. */
internal fun modelUnloadedPickerHint(modelDisplayName: String): String =
    "\"$modelDisplayName. You can load the task directly, or you can load the chat page."

/**
 * One-line explanation for an effective selection that cannot start. Pure, ordered by the concrete
 * blocking contract fact; never claims a model is runnable when only the row is visible.
 */
internal fun modelSelectionReason(
    protocolMode: AgentProtocolMode,
    loadState: AgentModelLoadState,
    availableOffline: Boolean,
    networkEnabled: Boolean
): String? = when {
    protocolMode == AgentProtocolMode.NONE -> CLOUD_PROTOCOL_UNSUPPORTED_REASON
    loadState == AgentModelLoadState.UNLOADED -> MODEL_UNLOADED_SELECTION_REASON
    !networkEnabled && !availableOffline -> MODEL_OFFLINE_SELECTION_REASON
    else -> null
}

internal fun statusLabel(status: AgentWorkspaceStatus): String = when (status) {
    AgentWorkspaceStatus.EMPTY -> "Not yet"
    AgentWorkspaceStatus.LOADING -> "Loading"
    AgentWorkspaceStatus.IDLE -> "To be started"
    AgentWorkspaceStatus.QUEUED -> "Queued"
    AgentWorkspaceStatus.GENERATING -> "Generating"
    AgentWorkspaceStatus.WAITING_RESOURCE -> "Waiting for model resources"
    AgentWorkspaceStatus.WAITING_APPROVAL -> "Awaiting approval"
    AgentWorkspaceStatus.WAITING_USER -> "Wait for an answer"
    AgentWorkspaceStatus.PAUSING -> "Pauseing"
    AgentWorkspaceStatus.STOPPING -> "Stopping"
    AgentWorkspaceStatus.PAUSED -> "Paused"
    AgentWorkspaceStatus.DENIED -> "Denied"
    AgentWorkspaceStatus.BUDGET_LIMIT -> "Reached run-out limit"
    AgentWorkspaceStatus.PROTOCOL_UNSUPPORTED -> "Protocol not supported"
    AgentWorkspaceStatus.MODEL_UNLOADED -> "Model not loaded"
    AgentWorkspaceStatus.NO_MODEL -> "No model available"
    AgentWorkspaceStatus.MCP_OFFLINE -> "MCP Disconnected"
    AgentWorkspaceStatus.SKILL_MISSING_TOOL -> "Skill missing tools"
    AgentWorkspaceStatus.RESTORED -> "Interrupt has been restored"
    AgentWorkspaceStatus.NEEDS_REVIEW -> "Need manual confirmation"
    AgentWorkspaceStatus.CANCELLED -> "Cancelled"
    AgentWorkspaceStatus.FAILED -> "Failed"
    AgentWorkspaceStatus.SUCCEEDED -> "Completed"
    AgentWorkspaceStatus.PACKAGE_EXPORTING -> "Exporting task package"
    AgentWorkspaceStatus.PACKAGE_IMPORTING -> "Importing task packages"
    AgentWorkspaceStatus.PACKAGE_DELETING -> "Deleting task"
    AgentWorkspaceStatus.PACKAGE_FAILED -> "Task package operation failed"
}

internal fun statusTone(status: AgentWorkspaceStatus): AgentStatusTone = when (status) {
    AgentWorkspaceStatus.GENERATING,
    AgentWorkspaceStatus.QUEUED,
    AgentWorkspaceStatus.WAITING_RESOURCE,
    AgentWorkspaceStatus.WAITING_APPROVAL,
    AgentWorkspaceStatus.WAITING_USER,
    AgentWorkspaceStatus.PACKAGE_EXPORTING,
    AgentWorkspaceStatus.PACKAGE_IMPORTING,
    AgentWorkspaceStatus.PACKAGE_DELETING -> AgentStatusTone.ACTIVE

    AgentWorkspaceStatus.SUCCEEDED -> AgentStatusTone.SUCCESS
    AgentWorkspaceStatus.PAUSING,
    AgentWorkspaceStatus.STOPPING,
    AgentWorkspaceStatus.PAUSED,
    AgentWorkspaceStatus.BUDGET_LIMIT,
    AgentWorkspaceStatus.MCP_OFFLINE,
    AgentWorkspaceStatus.SKILL_MISSING_TOOL,
    AgentWorkspaceStatus.RESTORED,
    AgentWorkspaceStatus.NEEDS_REVIEW,
    AgentWorkspaceStatus.MODEL_UNLOADED -> AgentStatusTone.WARNING

    AgentWorkspaceStatus.DENIED,
    AgentWorkspaceStatus.PROTOCOL_UNSUPPORTED,
    AgentWorkspaceStatus.NO_MODEL,
    AgentWorkspaceStatus.CANCELLED,
    AgentWorkspaceStatus.FAILED,
    AgentWorkspaceStatus.PACKAGE_FAILED -> AgentStatusTone.ERROR

    AgentWorkspaceStatus.EMPTY,
    AgentWorkspaceStatus.LOADING,
    AgentWorkspaceStatus.IDLE -> AgentStatusTone.NEUTRAL
}

internal fun retryabilityLabel(retryability: AgentRetryability): String = when (retryability) {
    AgentRetryability.NEVER -> "Not Again"
    AgentRetryability.AFTER_USER_ACTION -> "Handled and retryable"
    AgentRetryability.SAFE_RETRY -> "Safely retry"
}

/** Truncation helper shared by approval arguments and event details. */
internal fun boundedText(text: String?, maxChars: Int): String? {
    val value = text?.trim().orEmpty()
    if (value.isEmpty()) return null
    return if (value.length <= maxChars) value else value.take(maxChars).trimEnd() + "\n... (content cut off)"
}

package com.muyuchat.feature.agent.workspace

import java.util.Locale

/** Operation currently owned by [AgentMcpCoordinator]; at most one is in flight. */
enum class AgentMcpOperationKind { LISTING, ADD, TOGGLE, NETWORK, REMOVE }

data class AgentMcpAdminErrorUi(
    val code: String,
    val message: String
)

/** Editable add-dialog state; a rejected submit keeps the draft and its safe message. */
data class AgentMcpAddDraftUi(
    val displayName: String = "",
    val endpoint: String = "",
    val allowLocal: Boolean = false,
    val bearerToken: String = "",
    val validationMessage: String? = null
)

data class AgentMcpRemoveConfirmationUi(
    val serverId: String,
    val displayName: String
)

/** Projected row for the MCP list; endpoints are shown as text, never opened or probed. */
data class AgentMcpUiItem(
    val serverId: String,
    val displayName: String,
    val endpoint: String,
    val enabled: Boolean,
    val allowLocal: Boolean,
    val statusLabel: String,
    val allowAgentNetwork: Boolean = false
)

data class AgentMcpUiState(
    val visible: Boolean = false,
    val loading: Boolean = false,
    val servers: List<AgentMcpUiItem> = emptyList(),
    val busy: AgentMcpOperationKind? = null,
    val error: AgentMcpAdminErrorUi? = null,
    val notice: String? = null,
    val addDraft: AgentMcpAddDraftUi? = null,
    val removeConfirmation: AgentMcpRemoveConfirmationUi? = null
) {
    val empty: Boolean get() = !loading && servers.isEmpty()

    val enabledCount: Int get() = servers.count { it.enabled }

    val canAdd: Boolean get() = busy == null && addDraft == null

    fun canToggle(): Boolean = busy == null

    fun canRemove(): Boolean = busy == null
}

internal data class AgentMcpProjectionInput(
    val visible: Boolean = false,
    val loading: Boolean = false,
    val servers: List<AgentMcpServerItem> = emptyList(),
    val busy: AgentMcpOperationKind? = null,
    val error: AgentMcpAdminErrorUi? = null,
    val notice: String? = null,
    val addDraft: AgentMcpAddDraftUi? = null,
    val removeConfirmation: AgentMcpRemoveConfirmationUi? = null
)

internal fun projectMcpState(input: AgentMcpProjectionInput): AgentMcpUiState = AgentMcpUiState(
    visible = input.visible,
    loading = input.loading,
    servers = input.servers.map(::projectMcpServer)
        .sortedWith(compareBy({ it.displayName.lowercase(Locale.ROOT) }, { it.serverId })),
    busy = input.busy,
    error = input.error,
    notice = input.notice,
    addDraft = input.addDraft,
    removeConfirmation = input.removeConfirmation
)

internal fun projectMcpServer(item: AgentMcpServerItem): AgentMcpUiItem = AgentMcpUiItem(
    serverId = item.serverId,
    displayName = item.displayName.take(AgentMcpAdminLimits.MAX_DISPLAY_NAME_CHARS),
    endpoint = item.endpoint.take(AgentMcpAdminLimits.MAX_ENDPOINT_CHARS),
    enabled = item.enabled,
    allowLocal = item.allowLocal,
    statusLabel = item.statusLabel?.takeIf { it.isNotBlank() }
        ?: if (item.enabled) "Enabled" else "Disabled",
    allowAgentNetwork = item.allowAgentNetwork
)

/**
 * Fast, user-safe form validation for the add dialog. The host store remains authoritative for the
 * full endpoint policy (credentials/query/fragments/private-host rules); a port rejection is shown
 * in the same dialog without closing it.
 */
internal fun mcpDraftValidationError(
    displayName: String,
    endpoint: String,
    allowLocal: Boolean
): String? {
    val name = displayName.trim()
    if (name.isEmpty()) return "Please enter the name of the server."
    if (name.length > AgentMcpAdminLimits.MAX_DISPLAY_NAME_CHARS) {
        return "You can't have more names than that ${AgentMcpAdminLimits.MAX_DISPLAY_NAME_CHARS} a character."
    }
    if (name.any { it == '\n' || it == '\r' || it.isISOControl() }) {
        return "The name can only be a line and cannot contain control characters."
    }
    val url = endpoint.trim()
    if (url.isEmpty()) return "Please enter the MCP peer address."
    if (url.length > AgentMcpAdminLimits.MAX_ENDPOINT_CHARS) {
        return "End address cannot exceed ${AgentMcpAdminLimits.MAX_ENDPOINT_CHARS} a character."
    }
    if (url.any { it.isISOControl() }) return "End address cannot contain control characters."
    val https = url.startsWith("https://", ignoreCase = true)
    val http = url.startsWith("http://", ignoreCase = true)
    if (!https && !http) return "The endpoint must start with https:// (local server available http://)."
    if (!https && !allowLocal) return "A remote server must use an HTTPS address."
    return null
}

internal fun normalizedMcpDisplayName(value: String): String = value.trim()

internal fun normalizedMcpEndpoint(value: String): String = value.trim()

package com.muyuchat.feature.agent.workspace

import java.util.Locale

/** Projected executable-package row. Display strings are bounded here, never in the composable. */
data class AgentExecutablePackageUiItem(
    val packageId: String,
    val displayName: String,
    val versionLabel: String,
    /** 已开启 / 已停用 / 已撤销 / 校验失败 */
    val statusLabel: String,
    val problemLabel: String?,
    val enabled: Boolean,
    val revoked: Boolean,
    val rollbackAvailable: Boolean,
    val contentVerified: Boolean,
    val toolCountLabel: String,
    val busy: Boolean
) {
    val rowKey: String get() = packageId

    val canEnable: Boolean get() = !busy && !enabled && !revoked && contentVerified
    val canDisable: Boolean get() = !busy && enabled
    val canRollback: Boolean get() = !busy && rollbackAvailable && contentVerified
    val canRevoke: Boolean get() = !busy && !revoked
    val canClearRevocation: Boolean get() = !busy && revoked
    val canUninstall: Boolean get() = !busy
}

/** Pending destructive action shown as one explicit confirmation dialog. */
data class AgentExecutablePackageConfirmation(
    val packageId: String,
    val displayName: String,
    val action: AgentExecutablePackageAction,
    val title: String,
    val body: String,
    val confirmLabel: String
)

/**
 * Executable-package block state.
 *
 * [supported] is false when the port answers `TOOL_PACKAGE_EXECUTABLE_NOT_SUPPORTED` (host not
 * wired): the block then shows an inert explanation and never fabricates a package. [busyPackageId]
 * disables every row action while one lifecycle call is in flight, so two contradictory actions can
 * never be requested for the same page state.
 */
data class AgentExecutablePackagesUiState(
    val items: List<AgentExecutablePackageUiItem> = emptyList(),
    val loading: Boolean = false,
    val installing: Boolean = false,
    val busyPackageId: String? = null,
    val supported: Boolean = true,
    val error: AgentToolPackageErrorUi? = null,
    val notice: String? = null,
    val confirmation: AgentExecutablePackageConfirmation? = null
) {
    val empty: Boolean get() = !loading && items.isEmpty()

    val busy: Boolean get() = loading || installing || busyPackageId != null

    val canInstall: Boolean get() = supported && !busy

    val countLabel: String
        get() = String.format(Locale.ROOT, "%d executable packages", items.size)

    val enabledCount: Int get() = items.count { it.enabled }
}

internal data class AgentExecutablePackagesProjectionInput(
    val packages: List<AgentExecutablePackageItem> = emptyList(),
    val loading: Boolean = false,
    val installing: Boolean = false,
    val busyPackageId: String? = null,
    val supported: Boolean = true,
    val error: AgentToolPackageErrorUi? = null,
    val notice: String? = null,
    val confirmation: AgentExecutablePackageConfirmation? = null
)

internal fun projectExecutablePackagesState(
    input: AgentExecutablePackagesProjectionInput
): AgentExecutablePackagesUiState = AgentExecutablePackagesUiState(
    items = input.packages
        .map { projectExecutablePackageItem(it, input.busyPackageId) }
        .sortedWith(compareBy({ it.displayName.lowercase(Locale.ROOT) }, { it.packageId })),
    loading = input.loading,
    installing = input.installing,
    busyPackageId = input.busyPackageId,
    supported = input.supported,
    error = input.error,
    notice = input.notice,
    confirmation = input.confirmation
)

internal fun projectExecutablePackageItem(
    item: AgentExecutablePackageItem,
    busyPackageId: String? = null
): AgentExecutablePackageUiItem {
    val statusLabel = when {
        item.revoked -> "Revoked"
        !item.contentVerified -> "Verify Failed"
        item.enabled -> "On"
        else -> "Disabled"
    }
    return AgentExecutablePackageUiItem(
        packageId = item.packageId.take(AgentToolPackageLimits.MAX_VERSION_CHARS + 8),
        displayName = item.displayName.take(AgentToolPackageLimits.MAX_DISPLAY_NAME_CHARS),
        versionLabel = item.version.take(AgentToolPackageLimits.MAX_VERSION_CHARS),
        statusLabel = statusLabel,
        problemLabel = item.problemCode
            ?.takeIf { !item.contentVerified }
            ?.take(AgentToolPackageLimits.MAX_SIDE_EFFECT_CHARS)
            ?.let { "Validation question: $it" },
        enabled = item.enabled && item.contentVerified && !item.revoked,
        revoked = item.revoked,
        rollbackAvailable = item.rollbackAvailable,
        contentVerified = item.contentVerified,
        toolCountLabel = toolPackageToolCountLabel(item.toolCount),
        busy = busyPackageId != null && busyPackageId == item.packageId
    )
}

/** Confirmation copy for one lifecycle action; returns null for actions that need no confirmation. */
internal fun executablePackageConfirmation(
    packageId: String,
    displayName: String,
    action: AgentExecutablePackageAction
): AgentExecutablePackageConfirmation? = when (action) {
    AgentExecutablePackageAction.ENABLE -> AgentExecutablePackageConfirmation(
        packageId = packageId,
        displayName = displayName,
        action = action,
        title = "Use the toolkit?",
        body = "The tool will be used in the next operation after it is enabled; the host operation, which requires permission to write, will be asked in turn" +
            "The package that will declare writing capacity will be refused access.",
        confirmLabel = "Enable"
    )
    AgentExecutablePackageAction.DISABLE -> AgentExecutablePackageConfirmation(
        packageId = packageId,
        displayName = displayName,
        action = action,
        title = "Disable the kit?",
        body = "The package is no longer available for the next run after disablement; the installed contents will be retained and can be activated again at any time.",
        confirmLabel = "Disable"
    )
    AgentExecutablePackageAction.ROLLBACK -> AgentExecutablePackageConfirmation(
        packageId = packageId,
        displayName = displayName,
        action = action,
        title = "Roll back to the previous version?",
        body = "The current version will remain the new rollback target; running operations still use the tool snapshot that they freeze when they start.",
        confirmLabel = "Roll back"
    )
    AgentExecutablePackageAction.REVOKE -> AgentExecutablePackageConfirmation(
        packageId = packageId,
        displayName = displayName,
        action = action,
        title = "Unload the kit?",
        body = "Undoing will immediately disable the package and prevent re-enabled until manual undoing; local content will not be deleted.",
        confirmLabel = "Revoke"
    )
    AgentExecutablePackageAction.UNINSTALL -> AgentExecutablePackageConfirmation(
        packageId = packageId,
        displayName = displayName,
        action = action,
        title = "Unload the kit?",
        body = "Unmounting will disable the local records and contents of the package (which can be re-installed). This operation does not roll back the tool side effects that already occur.",
        confirmLabel = "Unload"
    )
    AgentExecutablePackageAction.CLEAR_REVOCATION -> null
}

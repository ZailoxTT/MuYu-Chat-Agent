package com.muyuchat.feature.agent.workspace

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Page-local Skills coordinator.
 *
 * It owns the one-at-a-time operation gate, the SAF hand-off through [AgentDocumentLauncher], and
 * the typed presentation of [AgentSkillAdminOutcome]. It does no import, hashing, persistence or
 * revocation itself: those belong to the K12 port behind [AgentSkillAdminPort].
 */
internal class AgentSkillsCoordinator(
    private val scope: CoroutineScope,
    private val port: AgentSkillAdminPort,
    private val documents: AgentDocumentLauncher
) {
    private val mutable = MutableStateFlow(AgentSkillsUiState())
    val state: StateFlow<AgentSkillsUiState> = mutable.asStateFlow()

    fun open() {
        if (mutable.value.visible) return
        val shouldLoad = mutable.value.items.isEmpty() &&
            !mutable.value.loading &&
            mutable.value.busy == null
        mutable.update {
            it.copy(
                visible = true,
                loading = shouldLoad || it.loading,
                uninstallConfirmation = null
            )
        }
        if (shouldLoad) scope.launch { refreshNow() }
    }

    fun close() {
        mutable.update { it.copy(visible = false, uninstallConfirmation = null) }
    }

    fun refresh() {
        if (mutable.value.busy != null) return
        scope.launch { refreshNow() }
    }

    fun requestImportZip() {
        if (mutable.value.busy != null) return
        documents.openDocument { source ->
            if (source == null) {
                setNotice("Import cancelled")
            } else {
                scope.launch { importZipNow(source) }
            }
        }
    }

    fun requestImportTree() {
        if (mutable.value.busy != null) return
        documents.openTree { source ->
            if (source == null) {
                setNotice("Import cancelled")
            } else {
                scope.launch { importTreeNow(source) }
            }
        }
    }

    fun requestSetEnabled(skillId: String, enabled: Boolean) {
        if (mutable.value.busy != null) return
        val item = mutable.value.items.firstOrNull { it.skillId == skillId } ?: return
        if (enabled && mutable.value.limitReached) {
            setNotice("Enable at most simultaneously ${AgentSkillAdminLimits.MAX_ENABLED_SKILLS} Skill, please stop using the other Skill.")
            return
        }
        if (item.enabled == enabled) return
        scope.launch { setEnabledNow(skillId, enabled) }
    }

    fun requestUninstall(skillId: String) {
        if (mutable.value.busy != null) return
        val item = mutable.value.items.firstOrNull { it.skillId == skillId } ?: return
        mutable.update {
            it.copy(
                uninstallConfirmation = AgentSkillUninstallConfirmationUi(item.skillId, item.name),
                notice = null
            )
        }
    }

    fun confirmUninstall() {
        val confirmation = mutable.value.uninstallConfirmation ?: return
        if (mutable.value.busy != null) return
        mutable.update { it.copy(uninstallConfirmation = null) }
        scope.launch { uninstallNow(confirmation.skillId) }
    }

    fun cancelUninstall() {
        mutable.update { it.copy(uninstallConfirmation = null) }
    }

    fun dismissStatus() {
        if (mutable.value.busy != null) return
        mutable.update { it.copy(error = null, notice = null) }
    }

    // ------------------------------------------------------------ deterministic suspend entry points

    internal suspend fun refreshNow() {
        if (mutable.value.busy != null) return
        begin(AgentSkillOperationKind.LISTING)
        val result = try {
            port.list()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            AgentSkillAdminListResult.Rejected(
                "SKILL_ADMIN_FAILED",
                "The list of Skills cannot be loaded for the time being. Please try again later."
            )
        }
        when (result) {
            is AgentSkillAdminListResult.Loaded -> mutable.update {
                it.copy(
                    loading = false,
                    items = result.items.map(::projectSkillItem).sortedBy { item -> item.name },
                    busy = null,
                    error = null
                )
            }

            is AgentSkillAdminListResult.Rejected -> mutable.update {
                it.copy(
                    loading = false,
                    busy = null,
                    error = AgentSkillAdminErrorUi(result.code, result.safeMessage)
                )
            }
        }
    }

    internal suspend fun importZipNow(source: AgentDocumentRef) {
        if (mutable.value.busy != null) return
        begin(AgentSkillOperationKind.IMPORT_ZIP)
        applyImport(callImport { port.importZip(source) })
    }

    internal suspend fun importTreeNow(source: AgentDocumentRef) {
        if (mutable.value.busy != null) return
        begin(AgentSkillOperationKind.IMPORT_TREE)
        applyImport(callImport { port.importTree(source) })
    }

    internal suspend fun setEnabledNow(skillId: String, enabled: Boolean) {
        if (mutable.value.busy != null) return
        val item = mutable.value.items.firstOrNull { it.skillId == skillId } ?: return
        if (enabled && mutable.value.limitReached) {
            setNotice("Enable at most simultaneously ${AgentSkillAdminLimits.MAX_ENABLED_SKILLS} Skill, please stop using the other Skill.")
            return
        }
        begin(AgentSkillOperationKind.TOGGLE)
        val outcome = try {
            port.setEnabled(skillId, enabled)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            rejected("SKILL_ADMIN_FAILED", "Skill could not be updated, please try again later.")
        }
        when (outcome) {
            is AgentSkillAdminOutcome.Enabled -> {
                replaceItem(outcome.item)
                mutable.update {
                    it.copy(busy = null, error = null, notice = "Enabled ${outcome.item.name}")
                }
            }

            is AgentSkillAdminOutcome.Disabled -> {
                replaceItem(outcome.item)
                mutable.update {
                    it.copy(
                        busy = null,
                        error = null,
                        notice = "Disabled ${outcome.item.name}; pending approval is invalid and a snapshot is kept for running tasks."
                    )
                }
            }

            is AgentSkillAdminOutcome.Rejected -> finishRejected(outcome)
            else -> finishUnexpected()
        }
    }

    internal suspend fun uninstallNow(skillId: String) {
        if (mutable.value.busy != null) return
        if (mutable.value.items.none { it.skillId == skillId }) return
        begin(AgentSkillOperationKind.UNINSTALL)
        val outcome = try {
            port.uninstall(skillId)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            rejected("SKILL_ADMIN_FAILED", "Skill failed to unload, please try again later.")
        }
        when (outcome) {
            is AgentSkillAdminOutcome.Uninstalled -> mutable.update { current ->
                current.copy(
                    items = current.items.filterNot { it.skillId == outcome.skillId },
                    busy = null,
                    error = null,
                    notice = "Unmounted ${outcome.name}; running tasks will keep their Skill snapshots."
                )
            }

            is AgentSkillAdminOutcome.Rejected -> finishRejected(outcome)
            else -> finishUnexpected()
        }
    }

    // ---------------------------------------------------------------- outcome projection

    private suspend fun callImport(block: suspend () -> AgentSkillAdminOutcome): AgentSkillAdminOutcome =
        try {
            block()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            rejected("SKILL_ADMIN_FAILED", "Skill could not import. Please check the contents of the package and try again.")
        }

    private fun applyImport(outcome: AgentSkillAdminOutcome) {
        when (outcome) {
            is AgentSkillAdminOutcome.Imported -> {
                upsertItem(outcome.item)
                mutable.update {
                    it.copy(
                        loading = false,
                        busy = null,
                        error = null,
                        notice = "Imported Skill: ${outcome.item.name}"
                    )
                }
            }

            is AgentSkillAdminOutcome.Updated -> {
                upsertItem(outcome.item)
                mutable.update {
                    it.copy(
                        loading = false,
                        busy = null,
                        error = null,
                        notice = "Skill: ${outcome.item.name}"
                    )
                }
            }

            is AgentSkillAdminOutcome.Rejected -> finishRejected(outcome)
            else -> finishUnexpected()
        }
    }

    private fun begin(kind: AgentSkillOperationKind) {
        mutable.update {
            it.copy(
                busy = kind,
                loading = kind == AgentSkillOperationKind.LISTING || it.loading,
                error = null,
                notice = null,
                uninstallConfirmation = null
            )
        }
    }

    private fun finishRejected(outcome: AgentSkillAdminOutcome.Rejected) {
        mutable.update {
            it.copy(
                loading = false,
                busy = null,
                error = AgentSkillAdminErrorUi(outcome.code, outcome.safeMessage)
            )
        }
    }

    private fun finishUnexpected() {
        mutable.update {
            it.copy(
                loading = false,
                busy = null,
                error = AgentSkillAdminErrorUi(
                    "SKILL_ADMIN_UNEXPECTED",
                    "The Skills operation returns unrecognized results, please try again later."
                )
            )
        }
    }

    private fun replaceItem(item: AgentSkillAdminItem) {
        val projected = projectSkillItem(item)
        mutable.update { current ->
            current.copy(
                items = current.items
                    .map { if (it.skillId == projected.skillId) projected else it }
                    .sortedBy { it.name }
            )
        }
    }

    private fun upsertItem(item: AgentSkillAdminItem) {
        val projected = projectSkillItem(item)
        mutable.update { current ->
            val replaced = current.items.filterNot { it.skillId == projected.skillId } + projected
            current.copy(items = replaced.sortedBy { it.name })
        }
    }

    private fun setNotice(message: String) {
        mutable.update { it.copy(notice = message, error = null) }
    }

    private fun rejected(code: String, safeMessage: String): AgentSkillAdminOutcome =
        AgentSkillAdminOutcome.Rejected(code, safeMessage)
}

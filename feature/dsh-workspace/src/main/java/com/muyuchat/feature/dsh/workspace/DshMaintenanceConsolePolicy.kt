package com.muyuchat.feature.dsh.workspace

import com.muyuchat.core.dsh.contract.console.DshConfirmableMaintenanceIntent
import com.muyuchat.core.dsh.contract.console.DshMaintenanceConsoleIntent
import com.muyuchat.core.dsh.contract.console.DshMaintenanceConsoleRefusal
import com.muyuchat.core.dsh.contract.console.DshMaintenanceConsoleResult
import com.muyuchat.core.dsh.contract.console.DshMaintenanceConsoleSnapshot
import com.muyuchat.core.dsh.contract.console.DshMaintenanceConsoleAvailability
import com.muyuchat.core.dsh.contract.console.DshMaintenanceOperationKind
import com.muyuchat.core.dsh.contract.console.DshMaintenanceUpgradePhase

/** Local, read-only gate of one maintenance intent. The port owner remains the authority. */
sealed interface DshMaintenanceGate {
    data object Allowed : DshMaintenanceGate
    data class Denied(val reason: DshMaintenanceConsoleRefusal) : DshMaintenanceGate
}

/** Confirmation text shown before a destructive maintenance intent is submitted. */
data class DshMaintenanceConfirmation(
    val title: String,
    val detail: String,
    val confirmLabel: String
)

/**
 * Pure D23 console policy: availability gating, destructive-confirmation policy and refusal text.
 *
 * It reads only the bounded projection. It never opens a file, touches the maintenance owner or
 * performs any effect; the ViewModel submits allowed intents to the injected port.
 */
object DshMaintenanceConsolePolicy {

    fun requiresConfirmation(intent: DshMaintenanceConsoleIntent): Boolean =
        intent.requiresConfirmation

    /**
     * Returns the confirmed copy of a destructive intent (the only form the owner should accept
     * for operations that mutate user data or executable configuration).
     */
    fun confirmed(intent: DshMaintenanceConsoleIntent): DshMaintenanceConsoleIntent = when (intent) {
        is com.muyuchat.core.dsh.contract.console.DshMaintenanceConsoleIntent.RestoreBackup ->
            intent.copy(confirmed = true)
        is com.muyuchat.core.dsh.contract.console.DshMaintenanceConsoleIntent.PurgeTrashedSession ->
            intent.copy(confirmed = true)
        is com.muyuchat.core.dsh.contract.console.DshMaintenanceConsoleIntent.RepairSession ->
            intent.copy(confirmed = true)
        is com.muyuchat.core.dsh.contract.console.DshMaintenanceConsoleIntent.ApplyConsolePatch ->
            intent.copy(confirmed = true)
        is com.muyuchat.core.dsh.contract.console.DshMaintenanceConsoleIntent.ImportTheme ->
            intent.copy(confirmed = true)
        is com.muyuchat.core.dsh.contract.console.DshMaintenanceConsoleIntent.RunClosureUpgrade ->
            intent.copy(confirmed = true)
        is com.muyuchat.core.dsh.contract.console.DshMaintenanceConsoleIntent.AbandonClosureUpgrade ->
            intent.copy(confirmed = true)
        is com.muyuchat.core.dsh.contract.console.DshMaintenanceConsoleIntent.RepairManagedFiles ->
            intent.copy(confirmed = true)
        is com.muyuchat.core.dsh.contract.console.DshMaintenanceConsoleIntent.ImportMcpDeclaration ->
            intent.copy(confirmed = true)
        else -> intent
    }

    /** Confirmation prompt for a destructive intent; null for a non-destructive one. */
    fun confirmationFor(
        intent: DshMaintenanceConsoleIntent
    ): DshMaintenanceConfirmation? {
        if (!requiresConfirmation(intent)) return null
        val label = when (intent.kind) {
            DshMaintenanceOperationKind.RESTORE_BACKUP -> "Restore this backup saves the current recovery point and replaces the current data."
            DshMaintenanceOperationKind.PURGE_TRASHED_SESSION -> "The session could not be restored from the wastebin after it was deleted completely."
            DshMaintenanceOperationKind.REPAIR_SESSION -> "The fixes only rewritten the attachment references in the diagnostic mission and kept the backup."
            DshMaintenanceOperationKind.REPAIR_MANAGED_FILES ->
                "The repairs will only replace the managed documents, which were not matched by the installed package statement and the original documents were kept in the area of separation."
            DshMaintenanceOperationKind.APPLY_CONSOLE_PATCH -> "The application console patch changes the display and behaviour of the DSH page."
            DshMaintenanceOperationKind.IMPORT_THEME -> "Import theme replaces the current console theme token."
            DshMaintenanceOperationKind.IMPORT_MCP_DECLARATION ->
                "Imports MCP declarations replaces the current list of MCP servers; they are effective when DSH is run again."
            DshMaintenanceOperationKind.RUN_CLOSURE_UPGRADE -> "Closed upgrades run isolation trial and submit it as a new version."
            DshMaintenanceOperationKind.ABANDON_CLOSURE_UPGRADE ->
                "Abandoning the pending upgrade would remove the restoration blockage and record the status as rolling back and would not change the version."
            DshMaintenanceOperationKind.ABANDON_CLOSURE_UPGRADE ->
                "The waiver of pending upgrades would only remove the restoration blockage and retain the current closed version, which would not be changed."
            else -> "The operation changes the user data."
        }
        return DshMaintenanceConfirmation(
            title = "Confirmed ${kindLabel(intent.kind)}",
            detail = label,
            confirmLabel = "Confirmation of implementation"
        )
    }

    fun gate(
        intent: DshMaintenanceConsoleIntent,
        snapshot: DshMaintenanceConsoleSnapshot,
        portAvailable: Boolean,
        requireConfirmation: Boolean = true
    ): DshMaintenanceGate {
        if (!portAvailable) return denied(DshMaintenanceConsoleRefusal.UNAVAILABLE)
        when (snapshot.availability) {
            DshMaintenanceConsoleAvailability.UNAVAILABLE ->
                return denied(DshMaintenanceConsoleRefusal.UNAVAILABLE)

            DshMaintenanceConsoleAvailability.BUSY ->
                return denied(DshMaintenanceConsoleRefusal.BUSY)

            DshMaintenanceConsoleAvailability.USER_PRESENCE_REQUIRED ->
                return denied(DshMaintenanceConsoleRefusal.USER_PRESENCE_REQUIRED)

            DshMaintenanceConsoleAvailability.AVAILABLE -> Unit
        }
        if (intent.kind !in snapshot.availableOperations) {
            return denied(DshMaintenanceConsoleRefusal.NOT_ELIGIBLE)
        }
        if (requireConfirmation && requiresConfirmation(intent) &&
            (intent as? DshConfirmableMaintenanceIntent)?.confirmed != true
        ) {
            return denied(DshMaintenanceConsoleRefusal.CONFIRMATION_REQUIRED)
        }
        return targetGate(intent, snapshot)
    }

    /** Buttons are enabled when the action could be submitted *after* confirmation. */
    fun isActionAvailable(
        intent: DshMaintenanceConsoleIntent,
        snapshot: DshMaintenanceConsoleSnapshot,
        portAvailable: Boolean
    ): Boolean = gate(intent, snapshot, portAvailable, requireConfirmation = false) ==
        DshMaintenanceGate.Allowed

    /**
     * Every concrete action the current projection can offer, including unconfirmed destructive
     * ones (the UI shows a confirmation dialog before submitting them).
     */
    fun availableIntents(
        snapshot: DshMaintenanceConsoleSnapshot,
        portAvailable: Boolean
    ): Set<DshMaintenanceConsoleIntent> {
        if (!portAvailable || snapshot.availability != DshMaintenanceConsoleAvailability.AVAILABLE) {
            return emptySet()
        }
        val candidates = mutableListOf<DshMaintenanceConsoleIntent>()
        candidates += DshMaintenanceConsoleIntent.ListBackups
        candidates += DshMaintenanceConsoleIntent.ListSessions
        candidates += DshMaintenanceConsoleIntent.CreateBackup()
        candidates += DshMaintenanceConsoleIntent.EnterSafeMode
        candidates += DshMaintenanceConsoleIntent.ExitSafeMode
        candidates += DshMaintenanceConsoleIntent.ApplyConsolePatch()
        candidates += DshMaintenanceConsoleIntent.RollbackConsolePatch
        candidates += DshMaintenanceConsoleIntent.ImportTheme()
        candidates += DshMaintenanceConsoleIntent.ImportMcpDeclaration()
        candidates += DshMaintenanceConsoleIntent.ResetTheme
        candidates += DshMaintenanceConsoleIntent.RunClosureUpgrade()
        candidates += DshMaintenanceConsoleIntent.ResumeClosureUpgrade
        candidates += DshMaintenanceConsoleIntent.AbandonClosureUpgrade()
        candidates += DshMaintenanceConsoleIntent.ExportDiagnostics
        candidates += DshMaintenanceConsoleIntent.RunSelfCheck
        candidates += DshMaintenanceConsoleIntent.RepairManagedFiles()
        snapshot.backups.forEach { backup ->
            candidates += DshMaintenanceConsoleIntent.RestoreBackup(backup.backupId)
        }
        snapshot.sessions.forEach { session ->
            if (session.trashed) {
                candidates += DshMaintenanceConsoleIntent.RestoreTrashedSession(session.sessionId)
                candidates += DshMaintenanceConsoleIntent.PurgeTrashedSession(session.sessionId)
            } else {
                candidates += DshMaintenanceConsoleIntent.TrashSession(session.sessionId)
                candidates += DshMaintenanceConsoleIntent.RepairSession(session.sessionId)
            }
        }
        return candidates.filter { isActionAvailable(it, snapshot, portAvailable) }.toSet()
    }

    /** User-facing fixed text for a refusal; never echoes session content, ids or paths. */
    fun refusalMessage(
        reason: DshMaintenanceConsoleRefusal,
        ownerMessage: String? = null
    ): String = ownerMessage ?: when (reason) {
        DshMaintenanceConsoleRefusal.UNAVAILABLE -> "Maintenance interface is not currently available."
        DshMaintenanceConsoleRefusal.BUSY -> "Maintenance operations are in progress and please wait for completion."
        DshMaintenanceConsoleRefusal.CONFIRMATION_REQUIRED -> "This operation needs to be confirmed first."
        DshMaintenanceConsoleRefusal.NOT_FOUND -> "This item no longer exists. Refresh the list."
        DshMaintenanceConsoleRefusal.NOT_ELIGIBLE -> "This maintenance is not supported in the current construction or state."
        DshMaintenanceConsoleRefusal.SAFE_MODE_ACTIVE -> "Security mode enabled."
        DshMaintenanceConsoleRefusal.UPGRADE_IN_PROGRESS -> "The upgrade is under way."
        DshMaintenanceConsoleRefusal.NO_ACTIVE_UPGRADE -> "There is currently no escalation that can be restored."
        DshMaintenanceConsoleRefusal.PATCH_CONFLICT -> "The console patch is in conflict and needs to be addressed first."
        DshMaintenanceConsoleRefusal.STORAGE_INSUFFICIENT -> "Insufficient storage space."
        DshMaintenanceConsoleRefusal.USER_PRESENCE_REQUIRED -> "This operation needs to be done on the visible page."
        DshMaintenanceConsoleRefusal.TRASH_EMPTY -> "The wastebin is empty."
        DshMaintenanceConsoleRefusal.SESSION_RUNNING -> "The session is still running, please clear or stop first."
    }

    /** Notice text for one port result. [DshMaintenanceConsoleResult.Failed] keeps its typed code. */
    fun resultMessage(result: DshMaintenanceConsoleResult): String = when (result) {
        is DshMaintenanceConsoleResult.Applied ->
            result.message ?: "Already ${kindLabel(result.kind)}."

        is DshMaintenanceConsoleResult.Pending ->
            result.message ?: "${kindLabel(result.kind)} submitted and awaiting completion."

        is DshMaintenanceConsoleResult.Refused ->
            refusalMessage(result.reason, result.message)

        // A failed attempt must stay diagnosable: the bounded owner message is kept and the stable
        // typed code is appended so a trial/health failure is never reduced to generic "失败".
        is DshMaintenanceConsoleResult.Failed -> {
            val headline = result.message ?: "${kindLabel(result.kind)} failed, please try again."
            if (headline.contains(result.code)) headline else "$headline（${result.code}）"
        }
    }

    fun kindLabel(kind: DshMaintenanceOperationKind): String = when (kind) {
        DshMaintenanceOperationKind.LIST_BACKUPS -> "Refresh Backup List"
        DshMaintenanceOperationKind.CREATE_BACKUP -> "Create Backup"
        DshMaintenanceOperationKind.RESTORE_BACKUP -> "Restore Backup"
        DshMaintenanceOperationKind.LIST_SESSIONS -> "Refresh Session List"
        DshMaintenanceOperationKind.TRASH_SESSION -> "Move to Wastebin"
        DshMaintenanceOperationKind.RESTORE_TRASHED_SESSION -> "Restore Session"
        DshMaintenanceOperationKind.PURGE_TRASHED_SESSION -> "Remove Session completely"
        DshMaintenanceOperationKind.REPAIR_MANAGED_FILES -> "Fix hosting files"
        DshMaintenanceOperationKind.REPAIR_SESSION -> "Fix Session"
        DshMaintenanceOperationKind.ENTER_SAFE_MODE -> "Access to secure mode"
        DshMaintenanceOperationKind.EXIT_SAFE_MODE -> "Exit security mode"
        DshMaintenanceOperationKind.APPLY_CONSOLE_PATCH -> "Application console patches"
        DshMaintenanceOperationKind.ROLLBACK_CONSOLE_PATCH -> "Backroll Console Patch"
        DshMaintenanceOperationKind.IMPORT_THEME -> "Import Theme"
        DshMaintenanceOperationKind.IMPORT_MCP_DECLARATION -> "Import MCP Declaration"
        DshMaintenanceOperationKind.RESET_THEME -> "Reset Theme"
        DshMaintenanceOperationKind.RUN_CLOSURE_UPGRADE -> "Run a full package upgrade"
        DshMaintenanceOperationKind.RESUME_CLOSURE_UPGRADE -> "Restoring upgrade"
        DshMaintenanceOperationKind.ABANDON_CLOSURE_UPGRADE -> "Abandon pending promotions"
        DshMaintenanceOperationKind.EXPORT_DIAGNOSTICS -> "Export diagnostics"
        DshMaintenanceOperationKind.RUN_SELF_CHECK -> "Run Self-Check"
    }

    private fun targetGate(
        intent: DshMaintenanceConsoleIntent,
        snapshot: DshMaintenanceConsoleSnapshot
    ): DshMaintenanceGate = when (intent) {
        is DshMaintenanceConsoleIntent.RestoreBackup ->
            if (snapshot.backups.any { it.backupId == intent.backupId }) {
                DshMaintenanceGate.Allowed
            } else {
                denied(DshMaintenanceConsoleRefusal.NOT_FOUND)
            }

        is DshMaintenanceConsoleIntent.TrashSession ->
            if (snapshot.sessions.any { it.sessionId == intent.sessionId && !it.trashed }) {
                DshMaintenanceGate.Allowed
            } else {
                denied(DshMaintenanceConsoleRefusal.NOT_FOUND)
            }

        is DshMaintenanceConsoleIntent.RestoreTrashedSession ->
            if (snapshot.sessions.any { it.sessionId == intent.sessionId && it.trashed }) {
                DshMaintenanceGate.Allowed
            } else {
                denied(DshMaintenanceConsoleRefusal.NOT_FOUND)
            }

        is DshMaintenanceConsoleIntent.PurgeTrashedSession -> when {
            snapshot.sessions.any { it.sessionId == intent.sessionId && it.trashed } ->
                DshMaintenanceGate.Allowed
            snapshot.trashCount == 0 -> denied(DshMaintenanceConsoleRefusal.TRASH_EMPTY)
            else -> denied(DshMaintenanceConsoleRefusal.NOT_FOUND)
        }

        is DshMaintenanceConsoleIntent.RepairSession ->
            if (snapshot.sessions.any { it.sessionId == intent.sessionId }) {
                DshMaintenanceGate.Allowed
            } else {
                denied(DshMaintenanceConsoleRefusal.NOT_FOUND)
            }

        DshMaintenanceConsoleIntent.EnterSafeMode ->
            if (snapshot.safeModeActive) {
                denied(DshMaintenanceConsoleRefusal.SAFE_MODE_ACTIVE)
            } else {
                DshMaintenanceGate.Allowed
            }

        DshMaintenanceConsoleIntent.ExitSafeMode ->
            if (snapshot.safeModeActive) {
                DshMaintenanceGate.Allowed
            } else {
                denied(DshMaintenanceConsoleRefusal.NOT_ELIGIBLE)
            }

        is DshMaintenanceConsoleIntent.ApplyConsolePatch ->
            if (snapshot.patch.conflict) {
                denied(DshMaintenanceConsoleRefusal.PATCH_CONFLICT)
            } else {
                DshMaintenanceGate.Allowed
            }

        DshMaintenanceConsoleIntent.RollbackConsolePatch ->
            if (snapshot.patch.activeLayer != null) {
                DshMaintenanceGate.Allowed
            } else {
                denied(DshMaintenanceConsoleRefusal.NOT_ELIGIBLE)
            }

        DshMaintenanceConsoleIntent.ResetTheme ->
            if (snapshot.theme.customized) {
                DshMaintenanceGate.Allowed
            } else {
                denied(DshMaintenanceConsoleRefusal.NOT_ELIGIBLE)
            }

        is DshMaintenanceConsoleIntent.RunClosureUpgrade -> when {
            // Every non-terminal-with-decision phase owns a pending trial/apply/recovery decision.
            // Running a new upgrade over it would overwrite that decision and its evidence.
            // COMMITTED and ROLLED_BACK are settled: a newly staged candidate is a new decision.
            snapshot.upgrade.phase != DshMaintenanceUpgradePhase.IDLE &&
                snapshot.upgrade.phase != DshMaintenanceUpgradePhase.ROLLED_BACK &&
                snapshot.upgrade.phase != DshMaintenanceUpgradePhase.COMMITTED ->
                denied(DshMaintenanceConsoleRefusal.UPGRADE_IN_PROGRESS)

            // No verified staged candidate was projected: the port could only invent a closure.
            snapshot.upgrade.candidateVersion == null ->
                denied(DshMaintenanceConsoleRefusal.NOT_ELIGIBLE)

            else -> DshMaintenanceGate.Allowed
        }

        DshMaintenanceConsoleIntent.ResumeClosureUpgrade -> when (snapshot.upgrade.phase) {
            DshMaintenanceUpgradePhase.TRIAL_RUNNING,
            DshMaintenanceUpgradePhase.HEALTH_PENDING -> DshMaintenanceGate.Allowed

            else -> denied(DshMaintenanceConsoleRefusal.NO_ACTIVE_UPGRADE)
        }

        // The only in-app way out of RECOVERY_REQUIRED: it never moves the selector, so it is
        // offered exactly where the upgrade is otherwise a permanent boot block.
        is DshMaintenanceConsoleIntent.AbandonClosureUpgrade -> when (snapshot.upgrade.phase) {
            DshMaintenanceUpgradePhase.RECOVERY_REQUIRED -> DshMaintenanceGate.Allowed
            else -> denied(DshMaintenanceConsoleRefusal.NO_ACTIVE_UPGRADE)
        }

        DshMaintenanceConsoleIntent.ExportDiagnostics ->
            if (snapshot.diagnosticsReady) {
                DshMaintenanceGate.Allowed
            } else {
                denied(DshMaintenanceConsoleRefusal.NOT_ELIGIBLE)
            }

        else -> DshMaintenanceGate.Allowed
    }

    private fun denied(reason: DshMaintenanceConsoleRefusal): DshMaintenanceGate =
        DshMaintenanceGate.Denied(reason)
}

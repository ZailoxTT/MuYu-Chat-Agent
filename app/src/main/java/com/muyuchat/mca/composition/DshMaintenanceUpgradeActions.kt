package com.muyuchat.mca.composition

import com.muyuchat.core.dsh.contract.console.DshMaintenanceConsoleIntent
import com.muyuchat.core.dsh.contract.console.DshMaintenanceConsoleRefusal
import com.muyuchat.core.dsh.contract.console.DshMaintenanceConsoleResult
import com.muyuchat.core.dsh.maintenance.DshBackupCreateResult
import com.muyuchat.core.dsh.maintenance.DshClosureCandidateLookup
import com.muyuchat.core.dsh.maintenance.DshMaintenanceError
import com.muyuchat.core.dsh.maintenance.DshMaintenanceFailure
import com.muyuchat.core.dsh.maintenance.DshMaintenanceOwner
import com.muyuchat.core.dsh.maintenance.DshMaintenanceRequester
import com.muyuchat.core.dsh.maintenance.DshQuiescenceEvidence
import com.muyuchat.core.dsh.maintenance.DshUpgradePhase
import com.muyuchat.core.dsh.maintenance.DshUpgradeResult
import java.io.File

/**
 * Console actions of the whole-closure upgrade (D24), split from the projection adapter so both
 * files stay inside the maintenance file budget.
 *
 * The backup is its own maintenance transaction and runs **before** the upgrade transaction: the
 * engine owns one lease per transaction, so nesting a backup inside the upgrade body would be a
 * second acquirer (and would deadlock or be refused). It still runs while the host is confirmed
 * stopped and before any trial or selector change.
 */
internal class DshMaintenanceUpgradeActions(
    private val backupsDir: File,
    private val clock: () -> Long,
    private val suffix: () -> String
) {
    fun run(
        owner: DshMaintenanceOwner,
        intent: DshMaintenanceConsoleIntent.RunClosureUpgrade,
        requester: DshMaintenanceRequester,
        quiescence: DshQuiescenceEvidence
    ): DshMaintenanceConsoleResult {
        // Re-check the durable phase before touching the candidate or the backup: a console whose
        // snapshot is stale must not overwrite a pending trial/apply state, and a recovery-required
        // upgrade must never be re-run over the evidence the rescue surface needs.
        when (owner.upgrade.state().phase) {
            in DshMaintenanceUpgradeProjection.RESUME_RAW_PHASES -> return DshMaintenanceConsoleResult.Refused(
                intent.kind,
                DshMaintenanceConsoleRefusal.UPGRADE_IN_PROGRESS,
                "The upgrade is in progress. Please resume the upgrade."
            )

            DshUpgradePhase.RECOVERY_REQUIRED -> return DshMaintenanceConsoleResult.Failed(
                intent.kind,
                DshMaintenanceError.RECOVERY_REQUIRED.name,
                retryable = false,
                message = "Upgrading requires manual processing and cannot be re-executed"
            )

            // IDLE, COMMITTED and ROLLED_BACK have no pending trial/apply decision. A committed
            // closure is a stable terminal state of the *previous* candidate, not a refusal of
            // the next one staged below `incoming`.
            else -> Unit
        }
        val candidate = when (val lookup = owner.findClosureCandidate()) {
            is DshClosureCandidateLookup.Available -> lookup.candidate
            DshClosureCandidateLookup.None -> return DshMaintenanceConsoleResult.Refused(
                intent.kind,
                DshMaintenanceConsoleRefusal.NOT_ELIGIBLE,
                "No pending candidate closed, upgrade not enforceable"
            )

            is DshClosureCandidateLookup.Rejected -> return map(intent, lookup.failure)
        }
        val backupFailure = backupRealHome(owner, requester, quiescence)
        if (backupFailure != null) return map(intent, backupFailure)
        return map(intent, owner.upgrade.run(candidate, requester, quiescence))
    }

    fun abandon(
        owner: DshMaintenanceOwner,
        intent: DshMaintenanceConsoleIntent.AbandonClosureUpgrade,
        requester: DshMaintenanceRequester,
        quiescence: DshQuiescenceEvidence
    ): DshMaintenanceConsoleResult {
        val state = owner.upgrade.state()
        if (state.phase != DshUpgradePhase.RECOVERY_REQUIRED) {
            return DshMaintenanceConsoleResult.Refused(
                intent.kind,
                DshMaintenanceConsoleRefusal.NO_ACTIVE_UPGRADE,
                "Upgrade state is not RECOVERY_REQUIRED (current) ${state.phase.name} ) ), no need to give up"
            )
        }
        return map(intent, owner.upgrade.abandon(requester, quiescence))
    }

    fun resume(
        owner: DshMaintenanceOwner,
        requester: DshMaintenanceRequester,
        quiescence: DshQuiescenceEvidence
    ): DshMaintenanceConsoleResult {
        val intent = DshMaintenanceConsoleIntent.ResumeClosureUpgrade
        if (owner.upgrade.state().phase !in DshMaintenanceUpgradeProjection.RESUME_RAW_PHASES) {
            return DshMaintenanceConsoleResult.Refused(
                intent.kind,
                DshMaintenanceConsoleRefusal.NO_ACTIVE_UPGRADE,
                "No closed upgrades to recover"
            )
        }
        return map(intent, owner.upgrade.resume(requester, quiescence))
    }

    private fun backupRealHome(
        owner: DshMaintenanceOwner,
        requester: DshMaintenanceRequester,
        quiescence: DshQuiescenceEvidence
    ): DshMaintenanceFailure? {
        if (!backupsDir.isDirectory && !backupsDir.mkdirs() && !backupsDir.isDirectory) {
            return DshMaintenanceFailure(DshMaintenanceError.IO_FAILURE, "Backup directory not available")
        }
        val output = File(backupsDir, "pre-upgrade-" + clock() + "-" + suffix() + ".zip")
        return when (
            val result = owner.backups.createBackup(
                sources = owner.defaultBackupSources(),
                output = output,
                requester = requester,
                quiescence = quiescence
            )
        ) {
            is DshBackupCreateResult.Created -> null
            is DshBackupCreateResult.Rejected -> result.failure
        }
    }

    private fun map(
        intent: DshMaintenanceConsoleIntent,
        result: DshUpgradeResult
    ): DshMaintenanceConsoleResult = when (result) {
        is DshUpgradeResult.Committed ->
            DshMaintenanceConsoleResult.Applied(intent.kind, "Closed upgrades have been submitted and passed for health check-ups only")

        is DshUpgradeResult.TrialFailed -> DshMaintenanceConsoleResult.Failed(
            intent.kind,
            result.failure.code.name,
            retryable = true,
            message = "The quarantine test didn't pass:" + result.failure.message.take(120)
        )

        is DshUpgradeResult.Rejected -> map(intent, result.failure)
        is DshUpgradeResult.RolledBack -> DshMaintenanceConsoleResult.Failed(
            intent.kind,
            result.failure.code.name,
            retryable = true,
            message = "Upgrade Rolls Back:" + result.failure.message.take(120)
        )

        is DshUpgradeResult.RecoveryRequired -> DshMaintenanceConsoleResult.Failed(
            intent.kind,
            "RECOVERY_REQUIRED",
            retryable = false,
            message = "The upgrade was interrupted and required manual processing:" + result.failure.message.take(100)
        )

        is DshUpgradeResult.NoChange -> DshMaintenanceConsoleResult.Applied(intent.kind, result.reason)
    }

    private fun map(
        intent: DshMaintenanceConsoleIntent,
        failure: DshMaintenanceFailure
    ): DshMaintenanceConsoleResult {
        val refusal = when (failure.code) {
            DshMaintenanceError.ADMISSION_BUSY,
            DshMaintenanceError.ADMISSION_REJECTED,
            DshMaintenanceError.HOST_STILL_RUNNING -> DshMaintenanceConsoleRefusal.BUSY
            DshMaintenanceError.SPACE_INSUFFICIENT -> DshMaintenanceConsoleRefusal.STORAGE_INSUFFICIENT
            // An incompatible/mixed candidate is a typed failure of this attempt, not "busy" or
            // "already upgrading": the console must show the stable code, not a misleading refusal.
            else -> null
        }
        return if (refusal != null) {
            DshMaintenanceConsoleResult.Refused(intent.kind, refusal, failure.message)
        } else {
            DshMaintenanceConsoleResult.Failed(
                kind = intent.kind,
                code = failure.code.name,
                retryable = failure.code != DshMaintenanceError.ARCHIVE_MALICIOUS,
                message = failure.message
            )
        }
    }
}

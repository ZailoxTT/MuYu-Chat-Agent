package com.muyuchat.mca.composition

import com.muyuchat.core.dsh.contract.console.DshMaintenanceConsoleIntent
import com.muyuchat.core.dsh.contract.console.DshMaintenanceConsoleRefusal
import com.muyuchat.core.dsh.contract.console.DshMaintenanceConsoleResult
import com.muyuchat.core.dsh.contract.console.DshMaintenanceOperationKind
import com.muyuchat.core.dsh.maintenance.DshConsolePatchState
import com.muyuchat.core.dsh.maintenance.DshMaintenanceError
import com.muyuchat.core.dsh.maintenance.DshMaintenanceFailure
import com.muyuchat.core.dsh.maintenance.DshMaintenanceOutcome
import com.muyuchat.core.dsh.maintenance.DshMaintenanceOwner
import com.muyuchat.core.dsh.maintenance.DshMaintenanceRequester
import com.muyuchat.core.dsh.maintenance.DshPatchResult
import com.muyuchat.core.dsh.maintenance.DshQuiescenceEvidence
import com.muyuchat.core.dsh.maintenance.DshSelfCheckOutcome
import com.muyuchat.core.dsh.maintenance.DshThemeDecodeResult
import com.muyuchat.core.dsh.maintenance.DshThemeSaveResult
import java.io.File

/**
 * Precise managed-file repair port (payload `criticalFiles`).
 *
 * It is a port rather than a direct call so the console adapter stays testable without a real
 * maintenance assembly: a build that cannot declare managed files, or cannot prove a repair source,
 * passes null and the console then refuses the action instead of improvising one.
 */
internal interface DshManagedRepairPort {
    /** True only when this build declares managed files and can run the bounded repair. */
    val available: Boolean

    /** Fresh read-only self-check; null when no probe port is wired. */
    fun selfCheck(): DshSelfCheckOutcome?

    /** Extracts and hash-verifies the repair source for exactly [relativePaths]. */
    fun prepareSource(relativePaths: List<String>): File?

    /** Bounded repair transaction through the maintenance engine. */
    fun repair(
        mismatched: List<String>,
        source: File,
        requester: DshMaintenanceRequester,
        quiescence: DshQuiescenceEvidence
    ): DshMaintenanceOutcome?
}

/**
 * Console customization actions that were previously refused as "not wired": console patch apply,
 * theme import and precise managed-file repair.
 *
 * Split from [DshMaintenanceConsoleAdapter] so both files stay inside the composition file budget.
 * Every method delegates to the existing owner (`patches`, `themes`, self-check/repair transaction)
 * and only adds the strict decoding of the user's document and the typed console result. Nothing is
 * faked: a missing payload is a refusal, a malformed document is a non-retryable failure, and a
 * repair whose verified source cannot be prepared changes no file.
 */
internal class DshMaintenanceCustomizationActions(
    private val managedRepair: DshManagedRepairPort?
) {

    /**
     * Applies a user-selected console patch document.
     *
     * The owner performs the exact per-file conflict check, staging, quarantine and health probe; a
     * document without a payload is refused instead of silently applying a bundled or previous one.
     */
    fun applyConsolePatch(
        owner: DshMaintenanceOwner,
        intent: DshMaintenanceConsoleIntent.ApplyConsolePatch,
        requester: DshMaintenanceRequester,
        quiescence: DshQuiescenceEvidence
    ): DshMaintenanceConsoleResult {
        val payload = intent.payload?.takeIf { it.isNotBlank() }
            ?: return refused(
                intent,
                DshMaintenanceConsoleRefusal.NOT_ELIGIBLE,
                "Please select the patch file before applying it"
            )
        val current = runCatching { owner.patches.state() }.getOrDefault(DshConsolePatchState())
        val decoded = DshConsolePatchPayload.decode(payload, current)
        if (decoded is DshConsolePatchPayload.Decoded.Invalid) {
            return DshMaintenanceConsoleResult.Failed(
                intent.kind,
                "PATCH_INVALID",
                retryable = false,
                message = decoded.message
            )
        }
        val proposal = (decoded as DshConsolePatchPayload.Decoded.Valid).proposal
        return when (val result = owner.patches.apply(proposal, requester, quiescence)) {
            is DshPatchResult.Applied ->
                DshMaintenanceConsoleResult.Applied(intent.kind, "Applyd ${result.files} Console Files")

            is DshPatchResult.Cleared ->
                DshMaintenanceConsoleResult.Applied(intent.kind, "Console patch cleared")

            is DshPatchResult.RolledBack ->
                DshMaintenanceConsoleResult.Failed(
                    intent.kind,
                    "PATCH_ROLLED_BACK",
                    retryable = true,
                    message = "Patch application failed, original file restored"
                )

            is DshPatchResult.Conflict -> DshMaintenanceConsoleResult.Refused(
                intent.kind,
                DshMaintenanceConsoleRefusal.PATCH_CONFLICT,
                "Patch does not match the current file and does not include anything"
            )

            is DshPatchResult.Rejected -> resultFromFailure(intent.kind, result.failure)
        }
    }

    /** Imports a user-selected theme document through the strict schema codec, then saves it. */
    fun importTheme(
        owner: DshMaintenanceOwner,
        intent: DshMaintenanceConsoleIntent.ImportTheme,
        requester: DshMaintenanceRequester,
        quiescence: DshQuiescenceEvidence
    ): DshMaintenanceConsoleResult {
        val payload = intent.payload?.takeIf { it.isNotBlank() }
            ?: return refused(
                intent,
                DshMaintenanceConsoleRefusal.NOT_ELIGIBLE,
                "Please select the theme file before importing"
            )
        return when (val decoded = owner.themes.importTheme(payload)) {
            is DshThemeDecodeResult.Invalid ->
                DshMaintenanceConsoleResult.Failed(
                    intent.kind,
                    decoded.failure.code.name,
                    retryable = false,
                    message = decoded.failure.message.take(120)
                )

            is DshThemeDecodeResult.Valid ->
                when (val saved = owner.themes.save(decoded.theme, requester, quiescence)) {
                    is DshThemeSaveResult.Saved ->
                        DshMaintenanceConsoleResult.Applied(intent.kind, "Console theme imported")

                    is DshThemeSaveResult.Rejected -> resultFromFailure(intent.kind, saved.failure)
                }
        }
    }

    /**
     * Precise repair of the managed payload files.
     *
     * Three facts are required before a byte is replaced: a fresh self-check that reports only
     * managed-file mismatches (never a runtime probe failure), a verified repair source extracted
     * from this APK's payload archive, and the owner's own bounded transaction. Anything missing is
     * a typed refusal/failure — the console never "repairs" by copying whatever is on disk.
     */
    fun repairManagedFiles(
        intent: DshMaintenanceConsoleIntent.RepairManagedFiles,
        requester: DshMaintenanceRequester,
        quiescence: DshQuiescenceEvidence
    ): DshMaintenanceConsoleResult {
        val repair = managedRepair?.takeIf { it.available }
            ?: return refused(
                intent,
                DshMaintenanceConsoleRefusal.UNAVAILABLE,
                "A managed file for which this construction is undeclared to repair"
            )
        val outcome = runCatching { repair.selfCheck() }.getOrNull()
            ?: return refused(
                intent,
                DshMaintenanceConsoleRefusal.UNAVAILABLE,
                "This construction is not connected to the self-inspection probe and cannot identify the files that need to be repaired"
            )
        val mismatched = when (outcome) {
            is DshSelfCheckOutcome.Healthy ->
                return DshMaintenanceConsoleResult.Applied(intent.kind, "Controlled documents verified, not repaired")

            is DshSelfCheckOutcome.RequiresAttention -> return DshMaintenanceConsoleResult.Failed(
                intent.kind,
                "SELF_CHECK_ATTENTION",
                retryable = false,
                message = "Run-time check failed, file replacement failed:" +
                    (outcome.reasons.firstOrNull() ?: "Reason not provided").take(100)
            )

            is DshSelfCheckOutcome.NeedsRepair -> outcome.mismatched
        }
        if (mismatched.isEmpty()) {
            return DshMaintenanceConsoleResult.Applied(intent.kind, "Controlled documents verified, not repaired")
        }
        val source = repair.prepareSource(mismatched)
            ?: return DshMaintenanceConsoleResult.Failed(
                intent.kind,
                "REPAIR_SOURCE_UNAVAILABLE",
                retryable = true,
                message = "Could not prepare verifiable recovery source from the installation package, no files changed"
            )
        val transaction = try {
            repair.repair(mismatched, source, requester, quiescence)
        } finally {
            runCatching { source.deleteRecursively() }
        } ?: return refused(
            intent,
            DshMaintenanceConsoleRefusal.UNAVAILABLE,
            "This build is not connected to the managed file fix"
        )
        return when (transaction) {
            is DshMaintenanceOutcome.Committed ->
                DshMaintenanceConsoleResult.Applied(
                    intent.kind,
                    // Each installed file was hash-verified against the build manifest by the
                    // maintenance engine's own step contract before the transaction committed.
                    "${mismatched.size} managed files were repaired (checked on construction list at each step)"
                )

            is DshMaintenanceOutcome.RolledBack -> DshMaintenanceConsoleResult.Failed(
                intent.kind,
                transaction.failure.code.name,
                retryable = true,
                message = "Repair failed, original file restored"
            )

            is DshMaintenanceOutcome.Rejected ->
                resultFromFailure(intent.kind, transaction.failure)

            is DshMaintenanceOutcome.RecoveryRequired -> DshMaintenanceConsoleResult.Failed(
                intent.kind,
                "RECOVERY_REQUIRED",
                retryable = false,
                message = "The restoration results will need to be processed manually and the original files retained"
            )
        }
    }
}

/** Console refusal with fixed copy; shared by the adapter and the customization actions. */
internal fun refused(
    intent: DshMaintenanceConsoleIntent,
    reason: DshMaintenanceConsoleRefusal,
    message: String
): DshMaintenanceConsoleResult =
    DshMaintenanceConsoleResult.Refused(intent.kind, reason, message)

/**
 * Maps one owner failure to a refusal or a failure. Only well-known admission/space/state conflicts
 * become a refusal; everything else is a failure with the owner's typed code, so a broken operation
 * is never presented as a normal precondition.
 */
internal fun resultFromFailure(
    kind: DshMaintenanceOperationKind,
    failure: DshMaintenanceFailure
): DshMaintenanceConsoleResult {
    val refusal = when (failure.code) {
        DshMaintenanceError.ADMISSION_BUSY,
        DshMaintenanceError.ADMISSION_REJECTED,
        DshMaintenanceError.HOST_STILL_RUNNING -> DshMaintenanceConsoleRefusal.BUSY
        DshMaintenanceError.SPACE_INSUFFICIENT -> DshMaintenanceConsoleRefusal.STORAGE_INSUFFICIENT
        DshMaintenanceError.SESSION_RUNNING -> DshMaintenanceConsoleRefusal.SESSION_RUNNING
        DshMaintenanceError.SESSION_NOT_FOUND, DshMaintenanceError.STAGING_MISSING ->
            DshMaintenanceConsoleRefusal.NOT_FOUND
        DshMaintenanceError.PATCH_CONFLICT, DshMaintenanceError.PATCH_FORBIDDEN ->
            DshMaintenanceConsoleRefusal.PATCH_CONFLICT
        DshMaintenanceError.UPGRADE_INCOMPATIBLE -> DshMaintenanceConsoleRefusal.UPGRADE_IN_PROGRESS
        DshMaintenanceError.PURGE_CONFIRMATION_REQUIRED -> DshMaintenanceConsoleRefusal.CONFIRMATION_REQUIRED
        else -> null
    }
    return if (refusal != null) {
        DshMaintenanceConsoleResult.Refused(kind, refusal, failure.message)
    } else {
        DshMaintenanceConsoleResult.Failed(
            kind = kind,
            code = failure.code.name,
            retryable = failure.code != DshMaintenanceError.ARCHIVE_MALICIOUS,
            message = failure.message
        )
    }
}

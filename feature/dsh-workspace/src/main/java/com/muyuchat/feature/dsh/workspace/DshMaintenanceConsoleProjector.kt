package com.muyuchat.feature.dsh.workspace

import com.muyuchat.core.dsh.contract.console.DshMaintenanceBackup
import com.muyuchat.core.dsh.contract.console.DshMaintenanceConsoleAvailability
import com.muyuchat.core.dsh.contract.console.DshMaintenanceConsoleSnapshot
import com.muyuchat.core.dsh.contract.console.DshMaintenanceOperationKind
import com.muyuchat.core.dsh.contract.console.DshMaintenancePatchLayer
import com.muyuchat.core.dsh.contract.console.DshMaintenanceSession
import com.muyuchat.core.dsh.contract.console.DshMaintenanceUpgradePhase

/** One backup row as the console renders it; carries no path. */
data class DshMaintenanceBackupUi(
    val backupId: String,
    val label: String,
    val detail: String
)

/** One session row; metadata only, no title content beyond the owner-provided bounded label. */
data class DshMaintenanceSessionUi(
    val sessionId: String,
    val label: String,
    val detail: String,
    val trashed: Boolean
)

/** Read-only rendered maintenance section. Holds no owner state and no write capability. */
data class DshMaintenanceConsoleUiModel(
    val revision: Long,
    val availabilityLabel: String,
    val actionsEnabled: Boolean,
    val sections: List<DshConsoleSection>,
    val backups: List<DshMaintenanceBackupUi>,
    val sessions: List<DshMaintenanceSessionUi>,
    val backupsNote: String?,
    val sessionsNote: String?,
    val safeModeActive: Boolean,
    val upgradePhase: DshMaintenanceUpgradePhase
) {
    init {
        require(revision >= 0L) { "maintenance UI revision must be non-negative" }
    }
}

/**
 * Pure projection of the maintenance console (D23). It maps only the bounded contract snapshot;
 * it never reads files, session bodies, backups or the maintenance owner directly, and never
 * prints a path, URI or credential.
 */
object DshMaintenanceConsoleProjector {

    private const val MAX_LISTED_BACKUPS = 20
    private const val MAX_LISTED_SESSIONS = 50

    fun project(snapshot: DshMaintenanceConsoleSnapshot): DshMaintenanceConsoleUiModel {
        val backups = snapshot.backups
        val sessions = orderedSessions(snapshot.sessions)
        return DshMaintenanceConsoleUiModel(
            revision = snapshot.revision,
            availabilityLabel = availabilityLabel(snapshot.availability),
            actionsEnabled = snapshot.availability == DshMaintenanceConsoleAvailability.AVAILABLE,
            sections = listOf(
                statusSection(snapshot),
                backupsSection(snapshot),
                sessionsSection(snapshot),
                patchAndThemeSection(snapshot),
                upgradeSection(snapshot)
            ),
            backups = backups.take(MAX_LISTED_BACKUPS).map(::backupUi),
            sessions = sessions.take(MAX_LISTED_SESSIONS).map(::sessionUi),
            backupsNote = when {
                backups.isEmpty() -> "No backups yet"
                backups.size > MAX_LISTED_BACKUPS -> "Show only before $MAX_LISTED_BACKUPS Backup"
                else -> null
            },
            sessionsNote = when {
                sessions.isEmpty() -> "No sessions yet"
                sessions.size > MAX_LISTED_SESSIONS -> "Show only before $MAX_LISTED_SESSIONS Session"
                else -> null
            },
            safeModeActive = snapshot.safeModeActive,
            upgradePhase = snapshot.upgrade.phase
        )
    }

    private fun statusSection(snapshot: DshMaintenanceConsoleSnapshot): DshConsoleSection {
        val rows = mutableListOf(
            DshConsoleRow(
                "Maintenance status",
                availabilityLabel(snapshot.availability),
                availabilityTone(snapshot.availability)
            )
        )
        snapshot.busyOperation?.let { operation ->
            rows += DshConsoleRow(
                "In progress",
                DshMaintenanceConsolePolicy.kindLabel(operation),
                DshConsoleTone.WARNING
            )
        }
        rows += DshConsoleRow(
            "Safe mode",
            if (snapshot.safeModeActive) "Enabled" else "Disabled",
            if (snapshot.safeModeActive) DshConsoleTone.WARNING else DshConsoleTone.NEUTRAL
        )
        rows += DshConsoleRow("Trash", "${snapshot.trashCount} Session")
        if (DshMaintenanceOperationKind.CREATE_BACKUP !in snapshot.availableOperations) {
            rows += DshConsoleRow(
                "Write Operation Prefix",
                "Please stop DSH while running",
                DshConsoleTone.WARNING
            )
        }
        rows += DshConsoleRow(
            "Diagnosis Export",
            if (snapshot.diagnosticsReady) "Available" else "Unavailable",
            if (snapshot.diagnosticsReady) DshConsoleTone.POSITIVE else DshConsoleTone.WARNING
        )
        val selfCheck = snapshot.lastSelfCheck
        rows += if (selfCheck == null) {
            DshConsoleRow("Recent self-examination", "Not running", DshConsoleTone.NEUTRAL)
        } else {
            val label = when (selfCheck.degree) {
                com.muyuchat.core.dsh.contract.console.DshSelfCheckDegree.HEALTHY ->
                    "Pass ${selfCheck.checkedCount} Item"
                com.muyuchat.core.dsh.contract.console.DshSelfCheckDegree.NEEDS_REPAIR ->
                    "To be repaired  ${selfCheck.issueCount}/${selfCheck.checkedCount} Item"
                com.muyuchat.core.dsh.contract.console.DshSelfCheckDegree.ATTENTION ->
                    "Need to be addressed  ${selfCheck.issueCount}/${selfCheck.checkedCount} Item"
            }
            val tone = when (selfCheck.degree) {
                com.muyuchat.core.dsh.contract.console.DshSelfCheckDegree.HEALTHY -> DshConsoleTone.POSITIVE
                com.muyuchat.core.dsh.contract.console.DshSelfCheckDegree.NEEDS_REPAIR -> DshConsoleTone.WARNING
                com.muyuchat.core.dsh.contract.console.DshSelfCheckDegree.ATTENTION -> DshConsoleTone.WARNING
            }
            DshConsoleRow("Recent self-examination", label, tone)
        }
        rows += DshConsoleRow("Projection Version", snapshot.revision.toString())
        return DshConsoleSection("Maintenance status", rows)
    }

    private fun backupsSection(snapshot: DshMaintenanceConsoleSnapshot): DshConsoleSection {
        val rows = if (snapshot.backups.isEmpty()) {
            listOf(DshConsoleRow("Backup", "No backups yet", DshConsoleTone.NEUTRAL))
        } else {
            snapshot.backups.take(MAX_LISTED_BACKUPS).map(::backupRow)
        }
        return DshConsoleSection("Backup", rows)
    }

    private fun sessionsSection(snapshot: DshMaintenanceConsoleSnapshot): DshConsoleSection {
        val sessions = orderedSessions(snapshot.sessions)
        val rows = if (sessions.isEmpty()) {
            listOf(DshConsoleRow("Session", "No sessions yet", DshConsoleTone.NEUTRAL))
        } else {
            sessions.take(MAX_LISTED_SESSIONS).map(::sessionRow)
        }
        return DshConsoleSection("Session", rows)
    }

    /**
     * Trashed sessions carry the only restore/purge controls. They must survive the bounded
     * session list even when active sessions already fill it, otherwise the recycle bin is
     * visible in the status row but cannot be acted on.
     */
    private fun orderedSessions(sessions: List<DshMaintenanceSession>): List<DshMaintenanceSession> =
        sessions.filter { it.trashed } + sessions.filterNot { it.trashed }

    private fun patchAndThemeSection(snapshot: DshMaintenanceConsoleSnapshot): DshConsoleSection {
        val patch = snapshot.patch
        val theme = snapshot.theme
        val activeLayer = when (patch.activeLayer) {
            DshMaintenancePatchLayer.MANAGED -> "Underage"
            DshMaintenancePatchLayer.USER -> "User Layer"
            null -> "None"
        }
        return DshConsoleSection(
            "Patches and Theme",
            listOf(
                DshConsoleRow("Active Patches", activeLayer),
                DshConsoleRow(
                    "User Patch",
                    if (patch.userLayerPresent) "Existence" else "does not exist"
                ),
                DshConsoleRow(
                    "Accumulated Patch",
                    if (patch.managedLayerPresent) "Existence" else "does not exist"
                ),
                DshConsoleRow(
                    "Patch Conflict",
                    if (patch.conflict) "Yeah" else "None",
                    if (patch.conflict) DshConsoleTone.NEGATIVE else DshConsoleTone.NEUTRAL
                ),
                DshConsoleRow("Theme", theme.themeId ?: "Default"),
                DshConsoleRow("Theme Version", theme.revision.toString()),
                DshConsoleRow(
                    "Theme Custom",
                    if (theme.customized) "Customized" else "Not Customised"
                )
            )
        )
    }

    private fun upgradeSection(snapshot: DshMaintenanceConsoleSnapshot): DshConsoleSection {
        val upgrade = snapshot.upgrade
        val rows = mutableListOf(
            DshConsoleRow(
                "Upgrade phase",
                upgradePhaseLabel(upgrade.phase),
                upgradePhaseTone(upgrade.phase)
            )
        )
        upgrade.candidateVersion?.let { rows += DshConsoleRow("Candidate Version", it) }
        upgrade.progressPercent?.let { rows += DshConsoleRow("Progress", "$it%") }
        // The console only offers resume for a pending trial/health step; say so instead of leaving
        // the user with a disabled button and no explanation. It is shown only when the owner really
        // advertised the resume action, never as a promise the port cannot keep.
        val resumeAdvertised =
            DshMaintenanceOperationKind.RESUME_CLOSURE_UPGRADE in snapshot.availableOperations
        if (resumeAdvertised &&
            (upgrade.phase == DshMaintenanceUpgradePhase.TRIAL_RUNNING ||
                upgrade.phase == DshMaintenanceUpgradePhase.HEALTH_PENDING)
        ) {
            rows += DshConsoleRow(
                "Pending",
                "Reconstruction of upgrade to continue uncompleted quarantine test run/health confirmation",
                DshConsoleTone.WARNING
            )
        }
        return DshConsoleSection("Closed upgrade", rows)
    }

    private fun backupRow(backup: DshMaintenanceBackup): DshConsoleRow =
        DshConsoleRow(
            label = backup.label ?: shortId(backup.backupId),
            value = backupDetail(backup),
            tone = if (backup.verified) DshConsoleTone.POSITIVE else DshConsoleTone.WARNING
        )

    private fun backupUi(backup: DshMaintenanceBackup): DshMaintenanceBackupUi =
        DshMaintenanceBackupUi(
            backupId = backup.backupId,
            label = backup.label ?: shortId(backup.backupId),
            detail = backupDetail(backup)
        )

    private fun sessionRow(session: DshMaintenanceSession): DshConsoleRow =
        DshConsoleRow(
            label = session.label ?: shortId(session.sessionId),
            value = sessionDetail(session),
            tone = if (session.trashed) DshConsoleTone.WARNING else DshConsoleTone.NEUTRAL
        )

    private fun sessionUi(session: DshMaintenanceSession): DshMaintenanceSessionUi =
        DshMaintenanceSessionUi(
            sessionId = session.sessionId,
            label = session.label ?: shortId(session.sessionId),
            detail = sessionDetail(session),
            trashed = session.trashed
        )

    private fun backupDetail(backup: DshMaintenanceBackup): String = buildString {
        append(if (backup.verified) "Verifyed" else "Unvalidated")
        append(" · ").append(backup.entryCount).append(" Item")
        append(" · ").append(formatBytes(backup.sizeBytes))
    }

    private fun sessionDetail(session: DshMaintenanceSession): String = buildString {
        if (session.trashed) append("Wastebin  ")
        if (session.messageCountKnown) {
            append(session.messageCount).append(" Message")
        } else {
            append("Message unknown")
        }
    }

    private fun shortId(value: String): String =
        if (value.length <= 12) value else value.take(8) + "…" + value.takeLast(3)

    private fun formatBytes(bytes: Long): String = when {
        bytes >= 1024L * 1024L -> "${bytes / (1024L * 1024L)} MB"
        bytes >= 1024L -> "${bytes / 1024L} KB"
        else -> "$bytes B"
    }

    fun availabilityLabel(availability: DshMaintenanceConsoleAvailability): String =
        when (availability) {
            DshMaintenanceConsoleAvailability.AVAILABLE -> "Available"
            DshMaintenanceConsoleAvailability.BUSY -> "Maintenance operations in progress"
            DshMaintenanceConsoleAvailability.UNAVAILABLE -> "Unavailable"
            DshMaintenanceConsoleAvailability.USER_PRESENCE_REQUIRED -> "Visible Pages Required"
        }

    fun availabilityTone(availability: DshMaintenanceConsoleAvailability): DshConsoleTone =
        when (availability) {
            DshMaintenanceConsoleAvailability.AVAILABLE -> DshConsoleTone.POSITIVE
            DshMaintenanceConsoleAvailability.BUSY -> DshConsoleTone.WARNING
            DshMaintenanceConsoleAvailability.UNAVAILABLE -> DshConsoleTone.NEGATIVE
            DshMaintenanceConsoleAvailability.USER_PRESENCE_REQUIRED -> DshConsoleTone.WARNING
        }

    fun upgradePhaseLabel(phase: DshMaintenanceUpgradePhase): String = when (phase) {
        DshMaintenanceUpgradePhase.IDLE -> "Free"
        DshMaintenanceUpgradePhase.TRIAL_RUNNING -> "Isolating trial running"
        DshMaintenanceUpgradePhase.HEALTH_PENDING -> "Waiting for birth health confirmation"
        DshMaintenanceUpgradePhase.COMMITTED -> "Submitted"
        DshMaintenanceUpgradePhase.ROLLED_BACK -> "Rolling Back"
        DshMaintenanceUpgradePhase.RECOVERY_REQUIRED -> "Need to recover"
    }

    /** Tone of one upgrade phase: a pending decision warns, a committed one is positive. */
    fun upgradePhaseTone(phase: DshMaintenanceUpgradePhase): DshConsoleTone = when (phase) {
        DshMaintenanceUpgradePhase.IDLE -> DshConsoleTone.NEUTRAL
        // An upgrade owns a pending trial/apply decision; it is not a failure but it is not done.
        DshMaintenanceUpgradePhase.TRIAL_RUNNING,
        DshMaintenanceUpgradePhase.HEALTH_PENDING -> DshConsoleTone.WARNING
        DshMaintenanceUpgradePhase.COMMITTED -> DshConsoleTone.POSITIVE
        DshMaintenanceUpgradePhase.ROLLED_BACK -> DshConsoleTone.WARNING
        DshMaintenanceUpgradePhase.RECOVERY_REQUIRED -> DshConsoleTone.NEGATIVE
    }
}

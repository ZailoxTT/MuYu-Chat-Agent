package com.muyuchat.feature.dsh.workspace

import com.muyuchat.core.dsh.contract.DshRuntimePhase
import com.muyuchat.core.dsh.contract.capability.DshCapability
import com.muyuchat.core.dsh.contract.capability.DshCapabilityState
import com.muyuchat.core.dsh.contract.console.DshConsoleAccountProjection
import com.muyuchat.core.dsh.contract.console.DshConsoleAccountReason
import com.muyuchat.core.dsh.contract.console.DshConsoleAccountState
import com.muyuchat.core.dsh.contract.console.DshConsoleOfficialSurface
import com.muyuchat.core.dsh.contract.console.DshConsoleSnapshot
import com.muyuchat.core.dsh.contract.console.DshScreenCaptureConsentPhase
import com.muyuchat.core.dsh.contract.console.DshScreenCaptureConsentState

/** Visual weight of one console row; the screen maps it to existing MCA theme colours. */
enum class DshConsoleTone { NEUTRAL, POSITIVE, WARNING, NEGATIVE }

/** One label/value row of the read-only console projection. */
data class DshConsoleRow(
    val label: String,
    val value: String,
    val tone: DshConsoleTone = DshConsoleTone.NEUTRAL
)

/** One titled group of rows. */
data class DshConsoleSection(
    val title: String,
    val rows: List<DshConsoleRow>
) {
    init {
        require(rows.isNotEmpty()) { "console section must carry at least one row" }
    }
}

/** One official surface the console may ask the owner to navigate to. */
data class DshConsoleSurfaceUi(
    val surface: DshConsoleOfficialSurface,
    val label: String,
    /**
     * True only when the owner currently advertises the surface. A known surface can stay visible
     * with `available = false` so the action is a typed, disabled entry instead of disappearing
     * and letting the user believe the official page was reached.
     */
    val available: Boolean = true
)

/** Fully rendered, read-only console model. It holds no owner state and no write capability. */
data class DshConsoleUiModel(
    val revision: Long,
    val capturedAtMillis: Long,
    val sections: List<DshConsoleSection>,
    val surfaces: List<DshConsoleSurfaceUi>
) {
    init {
        require(revision >= 0L) { "console UI revision must be non-negative" }
        require(capturedAtMillis >= 0L) { "console UI capture time must be non-negative" }
    }
}

/**
 * Pure projection mapper for the DSH-only console (D20).
 *
 * It turns the read-only contract snapshot into display rows. It never reads runtime, capability,
 * maintenance or diagnostics state directly, never writes any of them, and never echoes a token,
 * URL query, cookie, prompt or raw path: every value either comes from a bounded contract field or
 * is a fixed label defined below.
 */
object DshConsoleProjector {

    fun project(snapshot: DshConsoleSnapshot): DshConsoleUiModel = DshConsoleUiModel(
        revision = snapshot.revision,
        capturedAtMillis = snapshot.capturedAtMillis,
        sections = buildList {
            add(runtimeSection(snapshot))
            add(shellSandboxSection(snapshot))
            add(accountSection(snapshot))
            add(capabilitiesSection(snapshot))
            add(maintenanceSection(snapshot))
            add(diagnosticsSection(snapshot))
        },
        surfaces = buildList {
            snapshot.officialSurfaces
                .sortedBy { it.ordinal }
                .forEach { add(DshConsoleSurfaceUi(it, surfaceLabel(it), available = true)) }
            // The account surface is part of the console contract even when the app composition
            // cannot route it: keep the action visible but typed unavailable instead of pretending
            // the official account page was opened. See DshConsoleIntentPolicy for the gate.
            if (DshConsoleOfficialSurface.ACCOUNT !in snapshot.officialSurfaces) {
                add(
                    DshConsoleSurfaceUi(
                        surface = DshConsoleOfficialSurface.ACCOUNT,
                        label = surfaceLabel(DshConsoleOfficialSurface.ACCOUNT),
                        available = false
                    )
                )
            }
        }.sortedBy { it.surface.ordinal }
    )

    private fun runtimeSection(snapshot: DshConsoleSnapshot): DshConsoleSection {
        val runtime = snapshot.runtime
        val rows = mutableListOf(
            DshConsoleRow("Operational phase", phaseLabel(runtime.phase), phaseTone(runtime.phase)),
            DshConsoleRow("Run Generations", runtime.generation.toString()),
            DshConsoleRow("Page Source", runtime.origin ?: "—"),
            DshConsoleRow(
                "A chrysanthemum",
                if (runtime.firstFrameRendered) "Rendered" else "Unrendered",
                if (runtime.firstFrameRendered) DshConsoleTone.POSITIVE else DshConsoleTone.NEUTRAL
            ),
            DshConsoleRow(
                "Model binding",
                if (runtime.modelBound) "Bound" else "Unbound",
                if (runtime.modelBound) DshConsoleTone.POSITIVE else DshConsoleTone.WARNING
            ),
            DshConsoleRow(
                "Organisation",
                if (runtime.stopRequested) "Requested to stop" else "No request to stop",
                if (runtime.stopRequested) DshConsoleTone.WARNING else DshConsoleTone.NEUTRAL
            )
        )
        runtime.failureCode?.let { code ->
            rows += DshConsoleRow("Failed code", code, DshConsoleTone.NEGATIVE)
        }
        return DshConsoleSection("Run Status", rows)
    }

    /**
     * The shell boundary is a fact, not a permission label. It is rendered as POSITIVE only when
     * the seeder's functional probe proved a real kernel write denial; an unprobed host and a host
     * whose kernel has no Landlock both read as high-trust execution.
     */
    private fun shellSandboxSection(snapshot: DshConsoleSnapshot): DshConsoleSection {
        val fact = snapshot.shellSandbox
        val value: String
        val detail: String
        val tone: DshConsoleTone
        when {
            !fact.known -> {
                value = "Not detected"
                detail = "kernel writing restrictions not yet detected; not considered work area segregation"
                tone = DshConsoleTone.WARNING
            }

            fact.enforced && fact.partial -> {
                value = "kernel limit (Landlock ABI) ${fact.landlockAbi}(parts)"
                detail = "writing limit enabled;truncate is not controlled by the ABI"
                tone = DshConsoleTone.WARNING
            }

            fact.enforced -> {
                value = "kernel limit (Landlock ABI) ${fact.landlockAbi})"
                detail = "Write rejected by kernel outside the workspace"
                tone = DshConsoleTone.POSITIVE
            }

            else -> {
                value = "High-trust execution (not isolated)"
                detail = "kernels not provided Landlock; orders are written outside the workspace, subject only to approval and trust"
                tone = DshConsoleTone.WARNING
            }
        }
        return DshConsoleSection(
            "Command Execute",
            listOf(
                DshConsoleRow("Workspace to write boundaries", value, tone),
                DshConsoleRow("Annotations", detail, tone)
            )
        )
    }

    /**
     * The account attempt is a host-side observation, not a credential projection. The row never
     * says "logged in": the console can only show whether a bounded attempt is waiting, ended, or
     * unprovable. The official account page remains the only place that shows a confirmed login.
     */
    private fun accountSection(snapshot: DshConsoleSnapshot): DshConsoleSection {
        val account = snapshot.account
        val tone = accountStateTone(account.state)
        val rows = mutableListOf(
            DshConsoleRow("Account Login", accountStateLabel(account.state), tone),
            DshConsoleRow("Length of the attempt", attemptAgeLabel(account.attemptAgeMillis), tone)
        )
        if (account.reason != DshConsoleAccountReason.NONE) {
            rows += DshConsoleRow("Reason", accountReasonLabel(account.reason), tone)
        }
        rows += DshConsoleRow(accountNoteLabel, accountNote, DshConsoleTone.NEUTRAL)
        return DshConsoleSection("Account number", rows)
    }

    private fun capabilitiesSection(snapshot: DshConsoleSnapshot): DshConsoleSection {
        val rows = if (snapshot.capabilities.isEmpty()) {
            mutableListOf(DshConsoleRow("Capacity", "Not reported yet", DshConsoleTone.NEUTRAL))
        } else {
            snapshot.capabilities.map { capability ->
                val tool = if (capability.toolRegistered) "Tools registered" else "Tools not registered"
                val detail = capability.detail?.let { "：$it" }.orEmpty()
                DshConsoleRow(
                    capabilityLabel(capability.capability),
                    "${stateLabel(capability.state)} · $tool$detail",
                    stateTone(capability.state)
                )
            }.toMutableList()
        }
        // The capture consent is its own user-presence fact, not a property of the vscreen bridge
        // state: show it whenever that family is projected or a request exists in this process.
        if (snapshot.screenCapture.phase != DshScreenCaptureConsentPhase.IDLE ||
            snapshot.capabilities.any { it.capability == DshCapability.VIRTUAL_SCREEN }
        ) {
            rows += DshConsoleRow(
                screenCaptureLabel,
                screenCaptureValue(snapshot.screenCapture),
                screenCaptureTone(snapshot.screenCapture.phase)
            )
        }
        return DshConsoleSection("Cellular Capability", rows)
    }

    private fun maintenanceSection(snapshot: DshConsoleSnapshot): DshConsoleSection {
        val maintenance = snapshot.maintenance
        val admission = maintenance.admission
        val rows = mutableListOf(
            DshConsoleRow(
                "Maintenance of the barrier",
                if (admission.barrierActive) "Holding" else "Free",
                if (admission.barrierActive) DshConsoleTone.WARNING else DshConsoleTone.NEUTRAL
            ),
            DshConsoleRow(
                "Write Lease",
                admission.mutationLeaseCount.toString(),
                if (admission.mutationLeaseCount > 0) DshConsoleTone.WARNING else DshConsoleTone.NEUTRAL
            ),
            DshConsoleRow("Read lease", admission.readLeaseCount.toString()),
            DshConsoleRow(
                "Accessible Barrier",
                if (admission.barrierAcquirable) "Yes" else "Yes",
                if (admission.barrierAcquirable) DshConsoleTone.POSITIVE else DshConsoleTone.WARNING
            )
        )
        maintenance.journalHeadline?.let { headline ->
            rows += DshConsoleRow("Maintain Log", headline)
        }
        rows += DshConsoleRow("Log Entry", maintenance.journalEntries.toString())
        return DshConsoleSection("Maintenance of access", rows)
    }

    private fun diagnosticsSection(snapshot: DshConsoleSnapshot): DshConsoleSection {
        val diagnostics = snapshot.diagnostics
        val rows = mutableListOf(
            DshConsoleRow("WebView Generation", diagnostics.webViewGeneration.toString()),
            DshConsoleRow(
                "Relaying process",
                diagnostics.rendererRestarts.toString(),
                if (diagnostics.rendererRestarts > 0) DshConsoleTone.WARNING else DshConsoleTone.NEUTRAL
            )
        )
        diagnostics.lastErrorCode?.let { code ->
            rows += DshConsoleRow("Recent Errors", code, DshConsoleTone.NEGATIVE)
        }
        diagnostics.redactedLines.forEachIndexed { index, line ->
            rows += DshConsoleRow(if (index == 0) "Diagnosis Log" else "", line)
        }
        return DshConsoleSection("Diagnosis", rows)
    }

    fun phaseLabel(phase: DshRuntimePhase): String = when (phase) {
        DshRuntimePhase.STOPPED -> "Stopped"
        DshRuntimePhase.STARTING -> "Starting"
        DshRuntimePhase.READY -> "Ready"
        DshRuntimePhase.STOPPING -> "Stopping"
        DshRuntimePhase.FAILED -> "Failed"
    }

    fun phaseTone(phase: DshRuntimePhase): DshConsoleTone = when (phase) {
        DshRuntimePhase.READY -> DshConsoleTone.POSITIVE
        DshRuntimePhase.FAILED -> DshConsoleTone.NEGATIVE
        DshRuntimePhase.STARTING, DshRuntimePhase.STOPPING -> DshConsoleTone.WARNING
        DshRuntimePhase.STOPPED -> DshConsoleTone.NEUTRAL
    }

    fun capabilityLabel(capability: DshCapability): String = when (capability) {
        // One-shot families: a chooser pick or a create-document save never grants a directory.
        DshCapability.FILE_PICK -> "File Selection (Single)"
        DshCapability.FILE_SAVE -> "File saving (unilateral)"
        DshCapability.NOTIFICATION -> "Announcements"
        DshCapability.DEVICE_ACTION -> "Device Operations"
        DshCapability.ANDROID_SYSTEM -> "Android System"
        DshCapability.PRIVILEGED_SHELL -> "Privileges Shell"
        DshCapability.ACCESSIBILITY -> "Accessibility"
        DshCapability.VIRTUAL_SCREEN -> "Virtual Screen"
        DshCapability.BROWSER -> "Browser"
        DshCapability.WORKSPACE_TERMINAL -> "Workspace Terminal"
        DshCapability.WORKSPACE_TREE -> "Workspace catalogue (persistent authorization)"
    }

    fun stateLabel(state: DshCapabilityState): String = when (state) {
        DshCapabilityState.GRANTED -> "Available"
        DshCapabilityState.DENIED -> "Denied"
        DshCapabilityState.NOT_DECLARED -> "Undeclared"
        DshCapabilityState.NOT_ENABLED -> "Disabled"
        DshCapabilityState.UNSUPPORTED -> "Not supported"
    }

    fun stateTone(state: DshCapabilityState): DshConsoleTone = when (state) {
        DshCapabilityState.GRANTED -> DshConsoleTone.POSITIVE
        DshCapabilityState.DENIED, DshCapabilityState.UNSUPPORTED -> DshConsoleTone.NEGATIVE
        DshCapabilityState.NOT_DECLARED, DshCapabilityState.NOT_ENABLED -> DshConsoleTone.WARNING
    }

    /** Fixed label of the screen-capture consent row; no owner content is copied here. */
    const val screenCaptureLabel: String = "Screen Capture"

    fun screenCaptureValue(consent: DshScreenCaptureConsentState): String {
        val label = when (consent.phase) {
            DshScreenCaptureConsentPhase.IDLE -> "Not requested"
            DshScreenCaptureConsentPhase.REQUESTED -> "Requested"
            DshScreenCaptureConsentPhase.AWAITING_USER -> "Waiting for system authorization"
            DshScreenCaptureConsentPhase.GRANTED -> "Approved"
            DshScreenCaptureConsentPhase.CANCELLED -> "Cancelled"
            DshScreenCaptureConsentPhase.REJECTED -> "Rejected"
            DshScreenCaptureConsentPhase.RELEASED -> "Released"
        }
        return consent.code?.let { "$label（$it）" } ?: label
    }

    fun screenCaptureTone(phase: DshScreenCaptureConsentPhase): DshConsoleTone = when (phase) {
        DshScreenCaptureConsentPhase.GRANTED -> DshConsoleTone.POSITIVE
        DshScreenCaptureConsentPhase.REJECTED -> DshConsoleTone.NEGATIVE
        DshScreenCaptureConsentPhase.REQUESTED,
        DshScreenCaptureConsentPhase.AWAITING_USER,
        DshScreenCaptureConsentPhase.CANCELLED -> DshConsoleTone.WARNING

        DshScreenCaptureConsentPhase.IDLE,
        DshScreenCaptureConsentPhase.RELEASED -> DshConsoleTone.NEUTRAL
    }

    /** Fixed label/note of the account row. The note never claims an account identity. */
    const val accountNoteLabel: String = "Annotations"
    const val accountNote: String =
        "The host will only show login after the official certificate has been stored and written; the account number will be the official page instead of reading the certificate"

    fun accountStateLabel(state: DshConsoleAccountState): String = when (state) {
        DshConsoleAccountState.NOT_STARTED -> "Not started"
        DshConsoleAccountState.WAITING_BROWSER -> "Waiting for Browser"
        DshConsoleAccountState.WAITING_CALLBACK -> "Waiting for callback"
        DshConsoleAccountState.TIMED_OUT -> "Timeout"
        DshConsoleAccountState.CANCELLED -> "Cancelled"
        DshConsoleAccountState.UNKNOWN -> "Unknown"
        DshConsoleAccountState.FAILED -> "Failed"
        DshConsoleAccountState.SIGNED_IN -> "Login (substantiation)"
    }

    fun accountStateTone(state: DshConsoleAccountState): DshConsoleTone = when (state) {
        DshConsoleAccountState.NOT_STARTED,
        DshConsoleAccountState.CANCELLED -> DshConsoleTone.NEUTRAL

        DshConsoleAccountState.WAITING_BROWSER,
        DshConsoleAccountState.WAITING_CALLBACK,
        DshConsoleAccountState.TIMED_OUT,
        DshConsoleAccountState.UNKNOWN -> DshConsoleTone.WARNING

        DshConsoleAccountState.FAILED -> DshConsoleTone.NEGATIVE
        DshConsoleAccountState.SIGNED_IN -> DshConsoleTone.POSITIVE
    }

    fun accountReasonLabel(reason: DshConsoleAccountReason): String = when (reason) {
        DshConsoleAccountReason.NONE -> ""
        DshConsoleAccountReason.AUTHORIZE_URL_PENDING -> "Waiting for official authorized address"
        DshConsoleAccountReason.CALLBACK_PENDING -> "The browser has been authorized to await official callback"
        DshConsoleAccountReason.OFFICIAL_EXCHANGE_PENDING -> "The authorities are exchanging the results of the authorization"
        DshConsoleAccountReason.ATTEMPT_TIMEOUT -> "Try to exceed the deadline"
        DshConsoleAccountReason.ATTEMPT_CANCELLED -> "Login attempt cancelled"
        DshConsoleAccountReason.ATTEMPT_BUSY -> "An ongoing login attempt has been made"
        DshConsoleAccountReason.BROWSER_HANDLER_MISSING -> "No browser available for devices"
        DshConsoleAccountReason.CALLBACK_ORIGIN_INVALID -> "The return address does not meet the official ring return requirement"
        DshConsoleAccountReason.AUTHORIZE_URL_INVALID -> "Authorized address does not match the official format"
        DshConsoleAccountReason.POPUP_ORIGIN_UNTRUSTED -> "It's not a reliable source"
        DshConsoleAccountReason.OFFICIAL_MODULE_MISSING -> "The payload does not contain the official account module"
        DshConsoleAccountReason.CALLBACK_STATE_MISMATCH -> "Reaction status does not match"
        DshConsoleAccountReason.CREDENTIAL_STORE_FAILED -> "Official document storage failed"
        DshConsoleAccountReason.PROTOCOL_ERROR -> "Official protocol data anomaly"
        DshConsoleAccountReason.RUNTIME_GENERATION_LOST -> "DSH stopped or restarted while running"
        DshConsoleAccountReason.OFFICIAL_OUTCOME_UNOBSERVED -> "The official results cannot be confirmed on the side of the application"
        DshConsoleAccountReason.OUTCOME_UNVERIFIED -> "External step results cannot be confirmed"
        DshConsoleAccountReason.SOURCE_UNAVAILABLE -> "Account number host state not connected"
        DshConsoleAccountReason.OTHER_FAILURE -> "Other Failures"
        DshConsoleAccountReason.CREDENTIAL_STORE_PRESENT -> "Official documents have been written (only indicating that they exist)"
    }

    /**
     * Bounded attempt-age text. The value is the age observed by this console, never an official
     * attempt-start claim; zero renders as an explicit "—" so terminal/unknown rows cannot imply
     * a measured duration that was never observed.
     */
    fun attemptAgeLabel(ageMillis: Long): String {
        val bounded = ageMillis.coerceIn(0L, DshConsoleAccountProjection.MAX_ATTEMPT_AGE_MILLIS)
        if (bounded <= 0L) return "—"
        val totalSeconds = bounded / 1_000L
        if (totalSeconds < 60L) return "$totalSeconds sec"
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return if (seconds == 0L) "$minutes min" else "$minutes min $seconds sec"
    }

    fun surfaceLabel(surface: DshConsoleOfficialSurface): String = when (surface) {
        DshConsoleOfficialSurface.SETTINGS -> "Official Settings"
        DshConsoleOfficialSurface.ACCOUNT -> "Official account number"
        DshConsoleOfficialSurface.PLUGINS -> "Official plugin"
        DshConsoleOfficialSurface.SESSIONS -> "Official Session"
        DshConsoleOfficialSurface.BROWSER -> "AI Browser"
        DshConsoleOfficialSurface.VIRTUAL_SCREEN -> "Virtual Screen"
        DshConsoleOfficialSurface.MAINTENANCE -> "Data maintenance"
        DshConsoleOfficialSurface.DIAGNOSTICS -> "Diagnostics"
    }
}

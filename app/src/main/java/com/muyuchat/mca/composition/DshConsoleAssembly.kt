package com.muyuchat.mca.composition

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.muyuchat.core.dsh.contract.DshRuntimeClient
import com.muyuchat.core.dsh.contract.DshRuntimePhase
import com.muyuchat.core.dsh.contract.auth.DshAuthAttemptView
import com.muyuchat.core.dsh.contract.console.DshConsoleAccountProjection
import com.muyuchat.core.dsh.contract.console.DshConsoleCapabilityProjection
import com.muyuchat.core.dsh.contract.console.DshConsoleDiagnosticsProjection
import com.muyuchat.core.dsh.contract.console.DshConsoleIntent
import com.muyuchat.core.dsh.contract.console.DshConsoleIntentResult
import com.muyuchat.core.dsh.contract.console.DshConsoleMaintenanceProjection
import com.muyuchat.core.dsh.contract.console.DshConsoleOfficialSurface
import com.muyuchat.core.dsh.contract.console.DshConsolePort
import com.muyuchat.core.dsh.contract.console.DshConsoleRejection
import com.muyuchat.core.dsh.contract.console.DshConsoleRuntimeProjection
import com.muyuchat.core.dsh.contract.console.DshConsoleShellSandboxProjection
import com.muyuchat.core.dsh.contract.console.DshConsoleSnapshot
import com.muyuchat.core.dsh.contract.console.DshShellSandboxStatus
import com.muyuchat.core.dsh.contract.console.DshExternalBrowserPort
import com.muyuchat.core.dsh.contract.console.DshPopupHandoffResult
import com.muyuchat.core.dsh.contract.console.DshPopupRequest
import com.muyuchat.core.dsh.contract.console.DshPopupUnavailable
import com.muyuchat.core.dsh.contract.console.DshScreenCaptureConsentPhase
import java.util.concurrent.atomic.AtomicLong

/**
 * App-side implementation of the D20 console port.
 *
 * It only projects facts already owned by the runtime client, the capability bridge and the
 * maintenance owner, and forwards typed intents to those owners. It never writes runtime, model,
 * session, plugin or UI state itself. Every refusal is a real owner refusal; nothing here invents
 * a success.
 *
 * Honest limits (reported, not hidden): the official-surface links are not wired yet, so the
 * projection advertises no surface and the intent is rejected; the account row is projected only
 * from the injected attempt source (without one it reads as "source unavailable"); diagnostics carry
 * only the current runtime failure code; first-frame state is owned by the host and is not observed
 * here.
 *
 * Official account surface: `OpenOfficialSurface(ACCOUNT)` cannot be routed from this adapter
 * without guessing an official URL. The console port has no reference to the WebView/workspace
 * route owner (the only component that can issue a same-origin load), and the official client
 * exposes no host-facing, typed account route: its account UI is reached from inside the official
 * page. Navigating would therefore require either a guessed path or injected JavaScript, both
 * forbidden. The intent stays a typed `SURFACE_UNAVAILABLE` and the console shows the action as
 * unavailable.
 */
internal class DshConsolePortAdapter(
    private val runtime: DshRuntimeClient,
    private val capabilities: () -> List<DshConsoleCapabilityProjection>,
    private val maintenance: DshMaintenanceAssembly,
    private val screenCapture: DshScreenCaptureConsentController,
    private val firstFrame: () -> Boolean = { false },
    private val modelBound: () -> Boolean = { false },
    /**
     * Optional account-lane attempt source (`DshAccountLoginOwner::attemptView`). It is a bounded
     * read-only snapshot; no credential, URL or token ever crosses this seam. When null the console
     * projects the typed `SOURCE_UNAVAILABLE` account row instead of inventing "not started".
     */
    private val accountAttempt: (() -> DshAuthAttemptView?)? = null,
    /** Durable seeder fact; null means "not probed", never "enforced". */
    private val sandboxStatus: () -> DshShellSandboxStatus? = { null },
    private val clock: () -> Long = System::currentTimeMillis
) : DshConsolePort {

    private val revision = AtomicLong(0L)
    private val accountProjection = accountAttempt?.let {
        DshConsoleAccountProjectionAdapter(attemptView = it, clock = clock)
    }

    override suspend fun snapshot(): DshConsoleSnapshot {
        val current = runtime.snapshot.value
        return DshConsoleSnapshot(
            revision = revision.incrementAndGet(),
            capturedAtMillis = clock(),
            runtime = DshConsoleRuntimeProjection(
                phase = current.phase,
                generation = current.epoch,
                origin = current.origin?.takeIf(::isLoopbackOrigin),
                stopRequested = current.phase == DshRuntimePhase.STOPPED,
                firstFrameRendered = firstFrame(),
                failureCode = current.failure?.code?.name,
                modelBound = modelBound()
            ),
            capabilities = capabilities(),
            // The consent projection is owned by the app consent controller; the console only
            // reads it. The system dialog itself is launched by the visible host Activity.
            screenCapture = screenCapture.projectedState(),
            // Bounded account-attempt observation only; the projection has no success state.
            account = accountProjection?.project() ?: DshConsoleAccountProjection(),
            maintenance = DshConsoleMaintenanceProjection(maintenance.admissionSnapshot()),
            diagnostics = DshConsoleDiagnosticsProjection(
                lastErrorCode = current.failure?.code?.name
            ),
            shellSandbox = sandboxStatus().toConsoleProjection(),
            officialSurfaces = emptySet()
        )
    }

    override suspend fun execute(intent: DshConsoleIntent): DshConsoleIntentResult = when (intent) {
        DshConsoleIntent.Refresh -> DshConsoleIntentResult.Applied()

        DshConsoleIntent.RequestScreenCapture -> {
            val consent = screenCapture.projectedState()
            when {
                // The dialog can only arm a projection for a live generation; the console gate
                // already hides the action, but the port is the authority for a direct call.
                runtime.snapshot.value.phase != DshRuntimePhase.READY ->
                    DshConsoleIntentResult.Rejected(
                        reason = DshConsoleRejection.HOST_NOT_READY,
                        message = "DSH is not ready to apply for screen capture"
                    )

                consent.phase == DshScreenCaptureConsentPhase.GRANTED ->
                    DshConsoleIntentResult.Rejected(
                        reason = DshConsoleRejection.SCREEN_CAPTURE_ALREADY_GRANTED,
                        message = "Screen capture is authorized to create virtual screens directly"
                    )

                consent.isPending ->
                    DshConsoleIntentResult.Rejected(
                        reason = DshConsoleRejection.SCREEN_CAPTURE_PENDING,
                        message = "Screen capture authorization is in progress."
                    )

                screenCapture.request() ->
                    // Pending, not Applied: the owner has only recorded the request. The grant
                    // exists after the Activity result is accepted, never at this point.
                    DshConsoleIntentResult.Pending("Screen capture authorization requested, please allow in the system dialogue box")

                else -> DshConsoleIntentResult.Rejected(
                    reason = DshConsoleRejection.SCREEN_CAPTURE_PENDING,
                    message = "Screen capture authorization request failed. Please try again later."
                )
            }
        }

        DshConsoleIntent.StopRuntime -> {
            runtime.stop()
            val snapshot = runtime.snapshot.value
            if (snapshot.phase == DshRuntimePhase.STOPPED) {
                DshConsoleIntentResult.Applied("DSH confirmed stop")
            } else {
                DshConsoleIntentResult.Failed(
                    code = "STOP_UNKNOWN",
                    retryable = true,
                    message = "The end result is not confirmed and the service remains retryable"
                )
            }
        }

        DshConsoleIntent.RestartRuntime -> {
            val snapshot = runtime.restart()
            if (snapshot.phase == DshRuntimePhase.READY) {
                DshConsoleIntentResult.Applied("DSH restarted")
            } else {
                DshConsoleIntentResult.Failed(
                    code = snapshot.failure?.code?.name ?: "RESTART_FAILED",
                    retryable = true
                )
            }
        }

        DshConsoleIntent.AcquireMaintenanceBarrier ->
            if (maintenance.acquireConsoleBarrier()) {
                DshConsoleIntentResult.Applied("Maintenance of writing barrier held")
            } else {
                DshConsoleIntentResult.Rejected(
                    reason = DshConsoleRejection.MAINTENANCE_ACTIVE,
                    message = "Still write to or read the lease and cannot access the maintenance barrier"
                )
            }

        DshConsoleIntent.ReleaseMaintenanceBarrier ->
            if (maintenance.releaseConsoleBarrier()) {
                DshConsoleIntentResult.Applied("Maintenance of writing barriers released")
            } else {
                DshConsoleIntentResult.Rejected(
                    reason = DshConsoleRejection.MAINTENANCE_NOT_HELD,
                    message = "The current console does not hold a maintenance barrier"
                )
            }

        is DshConsoleIntent.OpenOfficialSurface -> DshConsoleIntentResult.Rejected(
            reason = DshConsoleRejection.SURFACE_UNAVAILABLE,
            message = when (intent.surface) {
                // No typed same-origin route or WebView navigation seam exists for the official
                // account UI; naming a path would be a guess and JS injection is not allowed.
                DshConsoleOfficialSurface.ACCOUNT ->
                    "No console route available on the official account page, please open on the DSH official page"

                else -> "The official page jump has not yet been accessed, please use the official navigation on the DSH page"
            }
        )

        DshConsoleIntent.ExportDiagnostics -> DshConsoleIntentResult.Rejected(
            reason = DshConsoleRejection.NOT_AVAILABLE,
            message = "Diagnosis Export Not Accessed"
        )
    }

    private fun isLoopbackOrigin(value: String): Boolean =
        LOOPBACK.matches(value)

    private fun DshShellSandboxStatus?.toConsoleProjection(): DshConsoleShellSandboxProjection =
        if (this == null) {
            DshConsoleShellSandboxProjection()
        } else {
            DshConsoleShellSandboxProjection(
                known = true,
                enforced = enforced,
                landlockAbi = landlockAbi,
                partial = partial,
                advisoryReason = advisoryReason
            )
        }

    private companion object {
        val LOOPBACK = Regex("""http://127\.0\.0\.1:\d{1,5}""")
    }
}

/** Keeps the console's stop fact aligned with the composition teardown rule (D01). */

/**
 * D04 trusted external browser handoff.
 *
 * The system browser is a separate surface from the DSH WebView, so the official account
 * authorize page never shares the DSH cookie jar. When no browser handler exists the result is a
 * typed [DshPopupUnavailable.NO_BROWSER_HANDLER]; nothing falls back to the DSH WebView.
 */
internal class AndroidDshExternalBrowserPort(
    private val context: Context,
    private val clock: () -> Long = System::currentTimeMillis
) : DshExternalBrowserPort {

    override suspend fun openPopup(request: DshPopupRequest): DshPopupHandoffResult {
        if (request.isExpiredAt(clock())) return DshPopupHandoffResult.Expired
        val uri = runCatching { Uri.parse(request.url) }.getOrNull()
            ?: return DshPopupHandoffResult.Unavailable(DshPopupUnavailable.NO_BROWSER_HANDLER)
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent) }
            .fold(
                onSuccess = { DshPopupHandoffResult.HandedOff },
                onFailure = {
                    DshPopupHandoffResult.Unavailable(DshPopupUnavailable.NO_BROWSER_HANDLER)
                }
            )
    }
}

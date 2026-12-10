package com.muyuchat.feature.dsh.workspace

import com.muyuchat.core.dsh.contract.DshFailureCode
import com.muyuchat.core.dsh.contract.DshRuntimeFailure

/**
 * User-facing projection of one host failure.
 *
 * The projection is intentionally prompt-free and token-free: it carries only the stable failure
 * code, a specific Chinese explanation and the retry affordance. `DshRuntimeFailure.diagnostics`
 * is engineering evidence for local logs and is never copied into this model.
 */
data class DshFailureProjection(
    val code: DshFailureCode,
    val title: String,
    val message: String,
    val retryable: Boolean,
    val primaryActionLabel: String,
    /** True when a previously ready host process exited and the page must be restarted. */
    val runtimeExited: Boolean
)

/**
 * Maps every frozen [DshFailureCode] to a concrete user-facing message. There is no generic
 * "启动失败" bucket: the DSH host contract distinguishes payload, ABI, exec, loader, auth-entry,
 * gateway, crash and stop-fence failures, and the UI must be specific about which one happened.
 */
object DshFailureProjectionMapper {

    fun project(failure: DshRuntimeFailure?): DshFailureProjection {
        val code = failure?.code ?: DshFailureCode.INTERNAL
        val retryable = failure?.retryable ?: defaultRetryable(code)
        val runtimeExited = code == DshFailureCode.PROCESS_EXITED
        return DshFailureProjection(
            code = code,
            title = "DSH ${titleFor(code, runtimeExited)}",
            message = messageFor(code),
            retryable = retryable,
            primaryActionLabel = if (runtimeExited) "Restart" else "Retry",
            runtimeExited = runtimeExited
        )
    }

    /** A ready host reached STOPPED without reporting a failure: the runtime is gone either way. */
    fun unexpectedStop(): DshFailureProjection = project(
        DshRuntimeFailure(
            code = DshFailureCode.PROCESS_EXITED,
            message = "DSH runtime stopped without a failure code",
            retryable = true
        )
    )

    /** Raised by the UI when the official page answers 401/403 instead of a clean page. */
    fun authenticationRejected(): DshFailureProjection = project(
        DshRuntimeFailure(
            code = DshFailureCode.AUTH_ENTRY_MISSING,
            message = "The official DSH page rejected the browser session",
            retryable = true
        )
    )

    private fun titleFor(code: DshFailureCode, runtimeExited: Boolean): String = when {
        runtimeExited -> "Quit on run"
        code == DshFailureCode.PAYLOAD_MISSING -> "Run Component Missing"
        code == DshFailureCode.PAYLOAD_INTEGRITY -> "Verification of running component failed"
        code == DshFailureCode.ABI_UNSUPPORTED -> "Device architecture not supported"
        code == DshFailureCode.NODE_NOT_EXECUTABLE -> "Node could not be started"
        code == DshFailureCode.NODE_START_FAILED -> "Node Launch Failed"
        code == DshFailureCode.LOADER_NOT_READY -> "Official page not ready"
        code == DshFailureCode.AUTH_ENTRY_MISSING -> "Authentication portal not available"
        code == DshFailureCode.GATEWAY_UNAVAILABLE -> "Model gateway not available"
        code == DshFailureCode.STOP_TIMEOUT -> "Stop timeout"
        code == DshFailureCode.STARTUP_RECOVERY_REQUIRED -> "Start recovery not completed"
        else -> "Start Failed"
    }

    private fun messageFor(code: DshFailureCode): String = when (code) {
        DshFailureCode.PAYLOAD_MISSING ->
            "No DSH running component was found in the application. Please update or re-install MCA before trying again."
        DshFailureCode.PAYLOAD_INTEGRITY ->
            "The DSH running component has not been verified for completeness and the file may be damaged. Please update or re-install MCA."
        DshFailureCode.ABI_UNSUPPORTED ->
            "The ABI of the current device does not have the corresponding DSH Node executable, and this construction cannot run DSH on this machine."
        DshFailureCode.NODE_NOT_EXECUTABLE ->
            "The Node executable for DSH cannot be started on this device (system refuses implementation or relies on incompleteness)."
        DshFailureCode.NODE_START_FAILED ->
            "The Node process for DSH did not start the page before the official Web service was ready."
        DshFailureCode.LOADER_NOT_READY ->
            "DSH Official Loader is not ready within the time limit and the page is not yet available."
        DshFailureCode.AUTH_ENTRY_MISSING ->
            "Could not reach the official DSH sign-in page, or the page rejected this browser session."
        DshFailureCode.GATEWAY_UNAVAILABLE ->
            "MCA model gateway is not currently available and DSH cannot be started. Please confirm that the machine has a usable model and try again."
        DshFailureCode.PROCESS_EXITED ->
            "Unexpected end of running DSH. Restart will create a new running generation; official DSH session data is still saved by DSH itself."
        DshFailureCode.STOP_TIMEOUT ->
            "Stop DSH running timed out, the host remains in a state of suspension. Retry will re-establish running time."
        DshFailureCode.STARTUP_RECOVERY_REQUIRED ->
            "The last DSH maintenance or quarantine test did not confirm the end, and this time it was not started to avoid the simultaneous presence of two operations. The re-test will resume the check; if it continues, go to the DSH console to see the maintenance status."
        DshFailureCode.INTERNAL ->
            "The DSH host has an internal error. You can try again; if you continue to appear, export the diagnosis information."
    }

    private fun defaultRetryable(code: DshFailureCode): Boolean = when (code) {
        DshFailureCode.PAYLOAD_MISSING,
        DshFailureCode.PAYLOAD_INTEGRITY,
        DshFailureCode.ABI_UNSUPPORTED -> false
        else -> true
    }
}

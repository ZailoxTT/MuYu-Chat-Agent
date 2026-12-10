package com.muyuchat.feature.dsh.workspace

import com.muyuchat.core.dsh.contract.console.DshPopupHandoffResult
import com.muyuchat.core.dsh.contract.console.DshPopupKind
import com.muyuchat.core.dsh.contract.console.DshPopupRejection
import com.muyuchat.core.dsh.contract.console.DshPopupUnavailable

/** What the UI does after the trusted browser port answered a popup handoff. */
sealed interface DshPopupOutcome {
    /** Show a one-shot notice; no page and no browser surface is opened by the container. */
    data class Notify(val text: String) : DshPopupOutcome

    /**
     * A normal external link with no browser port wired: the host's existing validated
     * `ACTION_VIEW`/MCA-browser path may open it. Account popups never take this branch, because
     * the DSH WebView/Intent path must not receive account authorization URLs.
     */
    data class FallbackExternal(val url: String) : DshPopupOutcome

    /** The user cancelled; no notice is needed. */
    data object Silent : DshPopupOutcome
}

/**
 * Pure mapping from the browser port outcome to a user-visible result (D04/D25).
 *
 * Security invariants:
 * - an account popup never falls back to an Intent or to the DSH WebView, whatever failed;
 * - a replayed/cancelled/expired ticket never re-opens a URL;
 * - messages are fixed and prompt-free; the URL is never echoed.
 */
object DshPopupHandoffPolicy {

    fun outcomeFor(
        kind: DshPopupKind,
        url: String,
        result: DshPopupHandoffResult
    ): DshPopupOutcome = when (result) {
        DshPopupHandoffResult.HandedOff -> DshPopupOutcome.Notify(
            if (kind == DshPopupKind.ACCOUNT_AUTH) {
                "The official account login has been opened in the browser."
            } else {
                "Opened external link."
            }
        )

        DshPopupHandoffResult.Cancelled -> DshPopupOutcome.Silent

        DshPopupHandoffResult.Expired -> DshPopupOutcome.Notify("The login window is waiting for timeout, please re-start the login.")

        is DshPopupHandoffResult.Rejected -> when (result.reason) {
            DshPopupRejection.STALE_REQUEST -> DshPopupOutcome.Notify("The login attempt is over, please re-launch the login.")
            DshPopupRejection.URL_MISMATCH -> DshPopupOutcome.Notify("This link is not part of the current login attempt and has been stopped.")
            DshPopupRejection.REPLAYED -> DshPopupOutcome.Notify("This login window is processed, please re-launch the login.")
        }

        is DshPopupHandoffResult.Unavailable -> when (result.reason) {
            DshPopupUnavailable.NO_BROWSER_HANDLER ->
                if (kind == DshPopupKind.ACCOUNT_AUTH) {
                    DshPopupOutcome.Notify("No browser was found to process account login.")
                } else {
                    DshPopupOutcome.FallbackExternal(url)
                }

            DshPopupUnavailable.USER_PRESENCE_REQUIRED ->
                DshPopupOutcome.Notify("Please return to application and try to open the page again.")

            DshPopupUnavailable.ACCOUNT_ATTEMPT_UNAVAILABLE ->
                DshPopupOutcome.Notify("There is no official login currently in progress. Please re-launch the login.")

            DshPopupUnavailable.FEATURE_DISABLED ->
                if (kind == DshPopupKind.ACCOUNT_AUTH) {
                    DshPopupOutcome.Notify("Account login browser is not enabled.")
                } else {
                    DshPopupOutcome.FallbackExternal(url)
                }
        }
    }
}

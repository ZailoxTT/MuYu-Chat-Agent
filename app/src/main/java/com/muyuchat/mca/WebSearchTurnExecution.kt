package com.muyuchat.mca

import com.muyuchat.core.engine.ChatMessage
import com.muyuchat.core.engine.RuntimeMonotonicClock
import com.muyuchat.core.engine.SystemRuntimeMonotonicClock
import kotlinx.coroutines.CancellationException

internal suspend fun executeWebSearchForChatTurn(
    messages: List<ChatMessage>,
    config: WebSearchConfig,
    oneShotEnabled: Boolean,
    assistantWebSearchEnabled: Boolean,
    turnMode: WebSearchTurnMode = if (oneShotEnabled) WebSearchTurnMode.ON else WebSearchTurnMode.FOLLOW,
    allowPublicCheckSourceForProtocolTest: Boolean = false,
    search: suspend (WebSearchPlan, WebSearchConfig) -> WebSearchResult,
    beforeSearch: suspend (WebSearchPlan, List<String>) -> Unit = { _, _ -> },
    clock: RuntimeMonotonicClock = SystemRuntimeMonotonicClock
): WebSearchTurnOutcome {
    val plan = buildWebSearchPlanFromMessages(messages, config.researchMode)
    val searchConfig = if (allowPublicCheckSourceForProtocolTest) {
        config
    } else {
        config.withoutPublicCheckSearchSources()
    }
    val forceSearchForTurn = oneShotEnabled || turnMode == WebSearchTurnMode.ON
    val canRunPublicProtocolCheck = searchConfig.enabled &&
        allowPublicCheckSourceForProtocolTest &&
        searchConfig.isPublicCheckSource
    val canRunKeywordSearch = searchConfig.enabled &&
        (searchConfig.realSearchConfigured || canRunPublicProtocolCheck)
    val canReadDirectUrlsForTurn = config.canReadDirectUrls && plan.directUrls.isNotEmpty()
    val shouldSearch = when {
        forceSearchForTurn -> true
        turnMode == WebSearchTurnMode.OFF -> false
        else -> assistantWebSearchEnabled ||
            ((canRunKeywordSearch || canReadDirectUrlsForTurn) &&
                plan.shouldUseWebSearchAutomatically(config.triggerMode))
    }
    val triggerReasons = plan.webSearchDecisionReasons(
        config = searchConfig,
        oneShotEnabled = forceSearchForTurn,
        assistantWebSearchEnabled = assistantWebSearchEnabled
    )
    if (!shouldSearch) {
        return WebSearchTurnOutcome(
            plan = plan,
            requested = false,
            searched = false,
            success = false
        )
    }
    val query = plan.displayQuery
    if (!canRunKeywordSearch && config.isPublicCheckSource && !canReadDirectUrlsForTurn) {
        return WebSearchTurnOutcome(
            plan = plan,
            requested = true,
            searched = false,
            success = false,
            webSearchStatusMessage = WEB_SEARCH_PUBLIC_CHECK_WARNING,
            statusMessage = WEB_SEARCH_PUBLIC_CHECK_WARNING
        )
    }
    if (!canRunKeywordSearch && !canReadDirectUrlsForTurn) {
        return WebSearchTurnOutcome(
            plan = plan,
            requested = true,
            searched = false,
            success = false,
            webSearchStatusMessage = if (plan.directUrls.isNotEmpty()) {
                "Network search is not enabled, and this round will answer directly"
            } else {
                "Network search not configured, this round will answer directly"
            },
            statusMessage = if (plan.directUrls.isNotEmpty()) {
                "Network search is not enabled, and this round will answer directly"
            } else {
                "Network search not configured, this round will answer directly"
            }
        )
    }
    if (query.isBlank()) {
        return WebSearchTurnOutcome(
            plan = plan,
            requested = true,
            searched = false,
            success = false,
            webSearchStatusMessage = "There are no questions that can be searched, and this round will answer directly.",
            statusMessage = "No questions available for search"
        )
    }

    beforeSearch(plan, triggerReasons)
    val started = clock.nowMs()
    val result = try {
        search(plan, searchConfig)
    } catch (cancelled: CancellationException) {
        // P04: a cancelled search (user stop, browser-task cancellation, caller cancellation) is
        // not a search failure. Let it reach the generation coroutine so no model request follows
        // and no successful answer is appended. Only ordinary recoverable failures degrade below.
        throw cancelled
    } catch (error: Throwable) {
        val message = "Networking failed: ${error.friendlyWebSearchFailureMessage()}"
        return WebSearchTurnOutcome(
            plan = plan,
            requested = true,
            searched = true,
            success = false,
            diagnostic = plan.toFailedDiagnosticRecord(
                config = searchConfig,
                elapsedMs = (clock.nowMs() - started).coerceAtLeast(0L),
                message = message,
                closedLoopChecks = listOf(
                    "Generated Retrieval Scheme",
                    "Search request failed, no available source generated",
                    "Ungenerated model networking context",
                    "No source data generated"
                )
            ),
            webSearchStatusMessage = message,
            statusMessage = "The network search failed. This round will answer directly."
        )
    }
    if (result.documents.isNotEmpty()) {
        val promptContext = result.toPromptContext()
        val sourceReferences = result.sourceReferences
        val closedLoopChecks = result.toClosedLoopChecks(
            promptContext = promptContext,
            sourceReferences = sourceReferences
        )
        val message = buildString {
            append("${result.documents.size} source retrieved")
            if (result.searchedQueries.size > 1) append(" · ${result.searchedQueries.size} Group Search Words")
            if (result.directUrls.isNotEmpty()) append(" · ${result.directUrls.size} Web page")
            append(" · ${result.providerLabel}")
        }
        return WebSearchTurnOutcome(
            plan = plan,
            requested = true,
            searched = true,
            success = true,
            promptContext = promptContext,
            sourceReferences = sourceReferences,
            diagnostic = result.toDiagnosticRecord(
                config = searchConfig,
                success = true,
                message = message,
                triggerReasons = triggerReasons,
                closedLoopChecks = closedLoopChecks
            ),
            webSearchStatusMessage = message,
            statusMessage = "Networked sources injected"
        )
    }
    val message = "No reliable sources have been found. This round will answer directly."
    val closedLoopChecks = result.toClosedLoopChecks(
        promptContext = "",
        sourceReferences = emptyList()
    )
    return WebSearchTurnOutcome(
        plan = plan,
        requested = true,
        searched = true,
        success = false,
        diagnostic = result.toDiagnosticRecord(
            config = searchConfig,
            success = false,
            message = message,
            triggerReasons = triggerReasons,
            closedLoopChecks = closedLoopChecks
        ),
        webSearchStatusMessage = message,
        statusMessage = "Network search unrecovered"
    )
}

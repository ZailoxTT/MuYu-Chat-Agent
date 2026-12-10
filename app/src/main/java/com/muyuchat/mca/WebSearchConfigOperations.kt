package com.muyuchat.mca

import android.content.Context
import com.muyuchat.core.engine.ChatMessage
import com.muyuchat.core.engine.Role
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext

import android.app.Application
import kotlinx.coroutines.launch

/**
 * The owner seam for the web-search configuration operations.
 *
 * Six members, and none of them is a lock, a job, a scope or the whole ViewModel: the configuration
 * store, the diagnostic journal, the search provider, the context the preflight reads, and the two
 * halves of the single state publish. The coroutine scope is **not** here -- it is a parameter on the
 * functions that need it, because a scope is a caller's resource, not a capability of the owner.
 *
 * The status lines and the turn-mode/one-shot derivations are a user-visible contract and are
 * reproduced verbatim.
 */
internal interface WebSearchConfigPort {

    /** Application context: the preflight reads ConnectivityManager and private-DNS settings. */
    val context: Application

    fun uiState(): MainUiState

    fun updateUiState(transform: (WebSearchFields) -> WebSearchFields)

    fun saveConfig(config: WebSearchConfig)

    fun appendDiagnostic(record: WebSearchDiagnosticRecord): List<WebSearchDiagnosticRecord>

    fun clearDiagnostics(): List<WebSearchDiagnosticRecord>

    val provider: WebSearchProvider
}

internal fun persistWebSearchConfig(
    port: WebSearchConfigPort,

        enabled: Boolean,
        provider: String,
        endpoint: String,
        apiKey: String,
        maxResults: Int,
        fetchPageContent: Boolean,
        triggerMode: String,
        researchMode: String,
        backupProviders: List<WebSearchBackupProviderConfig> = emptyList()
    ) {
        val config = webSearchConfigFrom(
            enabled = enabled,
            provider = provider,
            endpoint = endpoint,
            apiKey = apiKey,
            maxResults = maxResults,
            fetchPageContent = fetchPageContent,
            triggerMode = triggerMode,
            researchMode = researchMode,
            backupProviders = backupProviders
        )
        port.saveConfig(config)
        port.updateUiState {
            val nextTurnMode = if (config.enabled) it.webSearchTurnMode else WebSearchTurnMode.FOLLOW
            it.copy(
                webSearchConfig = config,
                webSearchTurnMode = nextTurnMode,
                webSearchResearchModeOverride = it.webSearchResearchModeOverride?.takeIf { config.enabled },
                webSearchOneShotEnabled = nextTurnMode == WebSearchTurnMode.ON && config.enabled,
                webSearchStatusMessage = null,
                statusMessage = if (config.realSearchConfigured) {
                    "Online search saved: ${config.realSearchProviderLabel.ifBlank { config.providerLabel }}"
                } else if (config.isPublicCheckSource) {
                    "Saved the protocol self-check endpoint. Test it in Settings. For chat keyword searches, configure a search provider."
                } else if (config.enabled) {
                    "Web search enabled: direct readable web link; keyword search needs to be completed with address or Key"
                } else {
                    "Web search disabled"
                }
            )
        }
    }

private suspend fun <T> runCatchingCancellable(block: suspend () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (cancellation: CancellationException) {
        throw cancellation
    } catch (error: Exception) {
        Result.failure(error)
    }

private fun startWebSearchOperation(
    port: WebSearchConfigPort,
    scope: CoroutineScope,
    operation: WebSearchOperation,
    progressDetail: String,
    progressStatus: String,
    block: suspend () -> Unit
): Job {
    port.updateUiState {
        it.copy(
            settingsOperations = it.settingsOperations.copy(webSearch = operation),
            webSearchStatusMessage = progressDetail,
            statusMessage = progressStatus
        )
    }
    return scope.launch {
        try {
            block()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            val detail = "Test failed: ${error.message?: "Unknown error"}"
            port.updateUiState {
                it.copy(
                    webSearchStatusMessage = detail,
                    statusMessage = when (operation) {
                        WebSearchOperation.PREFLIGHT -> "Network pre-screening failed"
                        WebSearchOperation.CONFIG_TEST -> "Network search test failed"
                        WebSearchOperation.TURN_TEST -> "Network closed ring self-inspection failed."
                    }
                )
            }
        } finally {
            port.updateUiState { state ->
                if (state.settingsOperations.webSearch == operation) {
                    state.copy(settingsOperations = state.settingsOperations.copy(webSearch = null))
                } else {
                    state
                }
            }
        }
    }
}

internal fun runWebSearchConfigTest(
    port: WebSearchConfigPort,
    scope: CoroutineScope,
query: String): Job? {
        return runWebSearchConfigTest(port, scope, query, port.uiState().webSearchConfig)
    }

internal fun runWebSearchConfigTest(
    port: WebSearchConfigPort,
    scope: CoroutineScope,

        query: String,
        enabled: Boolean,
        provider: String,
        endpoint: String,
        apiKey: String,
        maxResults: Int,
        fetchPageContent: Boolean,
        triggerMode: String,
        researchMode: String,
        backupProviders: List<WebSearchBackupProviderConfig> = emptyList()
    ): Job? {
        return runWebSearchConfigTest(port, scope,
            query = query,
            config = webSearchConfigFrom(
                enabled = enabled,
                provider = provider,
                endpoint = endpoint,
                apiKey = apiKey,
                maxResults = maxResults,
                fetchPageContent = fetchPageContent,
                triggerMode = triggerMode,
                researchMode = researchMode,
                backupProviders = backupProviders
            )
        )
    }

internal fun runWebSearchPreflight(
    port: WebSearchConfigPort,
    scope: CoroutineScope,

        enabled: Boolean,
        provider: String,
        endpoint: String,
        apiKey: String,
        maxResults: Int,
        fetchPageContent: Boolean,
        triggerMode: String,
        researchMode: String,
        backupProviders: List<WebSearchBackupProviderConfig> = emptyList()
    ): Job {
        val config = webSearchConfigFrom(
            enabled = enabled,
            provider = provider,
            endpoint = endpoint,
            apiKey = apiKey,
            maxResults = maxResults,
            fetchPageContent = fetchPageContent,
            triggerMode = triggerMode,
            researchMode = researchMode,
            backupProviders = backupProviders
        )
        return startWebSearchOperation(
            port = port,
            scope = scope,
            operation = WebSearchOperation.PREFLIGHT,
            progressDetail = "Network pre-screening...",
            progressStatus = "Network pre-screening..."
        ) {
            val started = android.os.SystemClock.elapsedRealtime()
            val result = runCatchingCancellable {
                withContext(Dispatchers.IO) {
                    buildWebSearchPreflightReport(
                        config = config,
                        environmentChecks = androidWebSearchNetworkChecks(port.context)
                    )
                }
            }
            val elapsedMs = (android.os.SystemClock.elapsedRealtime() - started).coerceAtLeast(0L)
            val (detail, diagnostics, status) = result.fold(
                    onSuccess = { report ->
                        val warningChecks = report.checks.filter(String::isWebSearchPreflightWarning)
                        val diagnostics = port.appendDiagnostic(
                            WebSearchDiagnosticRecord(
                                providerLabel = config.providerLabel,
                                triggerModeLabel = config.triggerMode.label,
                                query = "Network pre-screening",
                                searchedQueries = listOf(config.endpointForRequest()).filter { it.isNotBlank() },
                                elapsedMs = elapsedMs,
                                success = report.ok,
                                message = report.message,
                                healthScore = if (report.ok) 86 else 35,
                                healthLabel = if (report.ok) "Healthy" else "Needs review",
                                healthReasons = report.checks,
                                qualityScore = if (report.ok) 80 else 20,
                                qualityLabel = if (report.ok) "Configure Available" else "Configuration to check",
                                qualityReasons = report.checks,
                                warnings = warningChecks,
                                closedLoopChecks = report.checks
                            )
                        )
                        Triple(report.message, diagnostics,
                            if (report.ok) "Network pre-screened." else "Networked network pre-screening needs to be checked")
                    },
                    onFailure = { error ->
                        val message = "Network pre-screening failed: ${error.message?: "Unknown error"}"
                        val diagnostics = port.appendDiagnostic(
                            WebSearchDiagnosticRecord(
                                providerLabel = config.providerLabel,
                                triggerModeLabel = config.triggerMode.label,
                                query = "Network pre-screening",
                                searchedQueries = listOf(config.endpointForRequest()).filter { it.isNotBlank() },
                                elapsedMs = elapsedMs,
                                success = false,
                                message = message,
                                healthScore = 0,
                                healthLabel = "Failed",
                                healthReasons = listOf(message),
                                qualityScore = 0,
                                qualityLabel = "Precheck failed",
                                qualityReasons = listOf(message),
                                warnings = listOf(message),
                                closedLoopChecks = listOf(message)
                            )
                        )
                        Triple(message, diagnostics, "Network pre-screening failed")
                    }
                )
            port.updateUiState { state ->
                state.copy(
                    webSearchStatusMessage = detail,
                    webSearchDiagnostics = diagnostics,
                    statusMessage = status
                )
            }
        }
    }

internal fun runWebSearchConfigTest(
    port: WebSearchConfigPort,
    scope: CoroutineScope,
query: String, config: WebSearchConfig): Job? {
        val cleanQuery = query.trim().ifBlank { "MCA Local AI" }
        val plan = buildWebSearchPlan(cleanQuery, config.researchMode)
        if (!config.configured && !(config.canReadDirectUrls && plan.directUrls.isNotEmpty())) {
            port.updateUiState {
                it.copy(
                    webSearchStatusMessage = if (plan.directUrls.isNotEmpty()) {
                        "Please enable online search and then test web links for reading."
                    } else {
                        "Save available online search configurations first"
                    },
                    statusMessage = if (plan.directUrls.isNotEmpty()) {
                        "Please enable the online search first."
                    } else {
                        "Save available online search configurations first"
                    }
                )
            }
            return null
        }
        return startWebSearchOperation(
            port = port,
            scope = scope,
            operation = WebSearchOperation.CONFIG_TEST,
            progressDetail = "Testing web search: ${cleanQuery}",
            progressStatus = "Testing network search..."
        ) {
            val started = android.os.SystemClock.elapsedRealtime()
            val result = runCatchingCancellable { port.provider.search(plan, config) }
            val (detail, diagnostics, status) = result.fold(
                    onSuccess = { searchResult ->
                        val success = searchResult.documents.isNotEmpty()
                        val message = if (success) {
                            "Test success: ${searchResult.documents.size} Source: ${searchResult.elapsedMs} ms"
                        } else {
                            "Test completed: No reliable source found"
                        }
                        val diagnostics = port.appendDiagnostic(
                            searchResult.toDiagnosticRecord(
                                config = config,
                                success = success,
                                message = message
                            )
                        )
                        Triple(message, diagnostics,
                            if (success) "Online search test successful" else "Network search unrecovered")
                    },
                    onFailure = { error ->
                        val message = "Test failed: ${error.message?: "Unknown error"}"
                        val diagnostics = port.appendDiagnostic(
                            plan.toFailedDiagnosticRecord(
                                config = config,
                                elapsedMs = (android.os.SystemClock.elapsedRealtime() - started).coerceAtLeast(0L),
                                message = message
                            )
                        )
                        Triple(message, diagnostics, "Network search test failed")
                    }
                )
            port.updateUiState { state ->
                state.copy(
                    webSearchStatusMessage = detail,
                    webSearchDiagnostics = diagnostics,
                    statusMessage = status
                )
            }
        }
    }

internal fun runWebSearchTurnTest(
    port: WebSearchConfigPort,
    scope: CoroutineScope,

        query: String,
        enabled: Boolean,
        provider: String,
        endpoint: String,
        apiKey: String,
        maxResults: Int,
        fetchPageContent: Boolean,
        triggerMode: String,
        researchMode: String,
        backupProviders: List<WebSearchBackupProviderConfig> = emptyList(),
        allowPublicCheckSourceForProtocolTest: Boolean = false
    ): Job? {
        return runWebSearchTurnTest(port, scope,
            query = query,
            config = webSearchConfigFrom(
                enabled = enabled,
                provider = provider,
                endpoint = endpoint,
                apiKey = apiKey,
                maxResults = maxResults,
                fetchPageContent = fetchPageContent,
                triggerMode = triggerMode,
                researchMode = researchMode,
                backupProviders = backupProviders
            ),
            allowPublicCheckSourceForProtocolTest = allowPublicCheckSourceForProtocolTest
        )
    }

internal fun runWebSearchTurnTest(
    port: WebSearchConfigPort,
    scope: CoroutineScope,

        query: String,
        config: WebSearchConfig,
        allowPublicCheckSourceForProtocolTest: Boolean = false
    ): Job? {
        val cleanQuery = query.trim().ifBlank { "MCA Local AI Update" }
        val plan = buildWebSearchPlan(cleanQuery, config.researchMode)
        if (!config.configured && !(config.canReadDirectUrls && plan.directUrls.isNotEmpty())) {
            port.updateUiState {
                it.copy(
                    webSearchStatusMessage = if (plan.directUrls.isNotEmpty()) {
                        "Please start the online search and then do a closed-ring self-examination."
                    } else {
                        "Please fill in the search service available, and then do a closed-ring self-examination."
                    },
                    statusMessage = "The network closed ring has not started."
                )
            }
            return null
        }
        return startWebSearchOperation(
            port = port,
            scope = scope,
            operation = WebSearchOperation.TURN_TEST,
            progressDetail = "Closed loop self-checking: ${cleanQuery}",
            progressStatus = "Validateing Internet search closed loops..."
        ) {
            val outcome = executeWebSearchForChatTurn(
                messages = listOf(ChatMessage(role = Role.USER, content = cleanQuery)),
                config = config,
                oneShotEnabled = true,
                assistantWebSearchEnabled = false,
                allowPublicCheckSourceForProtocolTest = allowPublicCheckSourceForProtocolTest,
                search = { turnPlan, turnConfig -> port.provider.search(turnPlan, turnConfig) }
            )
            val diagnostics = outcome.diagnostic?.let(port::appendDiagnostic)
            val passed = outcome.success &&
                outcome.promptContext.isNotBlank() &&
                outcome.sourceReferences.isNotEmpty()
            val message = when {
                passed -> "Clock self-censorship is through: ${outcome.sourceReferences.size} • The data generated from the context and source card"
                !outcome.webSearchStatusMessage.isNullOrBlank() -> "Closed-ring self-examination not approved: ${outcome.webSearchStatusMessage}"
                else -> "Closed ring self-inspection not passed: no available networking source generated"
            }
            port.updateUiState {
                it.copy(
                    webSearchStatusMessage = message,
                    webSearchDiagnostics = diagnostics ?: it.webSearchDiagnostics,
                    statusMessage = if (passed) "Network closed loop self-censorship." else "Network closed ring self-inspection failed."
                )
            }
        }
    }

internal fun webSearchConfigFrom(

        enabled: Boolean,
        provider: String,
        endpoint: String,
        apiKey: String,
        maxResults: Int,
        fetchPageContent: Boolean,
        triggerMode: String,
        researchMode: String,
        backupProviders: List<WebSearchBackupProviderConfig> = emptyList()
    ): WebSearchConfig =
        WebSearchConfig(
            enabled = enabled,
            provider = WebSearchProviderType.from(provider),
            endpoint = endpoint.trim(),
            apiKey = apiKey.trim(),
            maxResults = maxResults.coerceIn(1, 8),
            fetchPageContent = fetchPageContent,
            triggerMode = WebSearchTriggerMode.from(triggerMode),
            researchMode = WebSearchResearchMode.from(researchMode),
            backupProviders = backupProviders.take(3)
        )

internal fun applyToggleWebSearchForNextTurn(port: WebSearchConfigPort) {
    val state = port.uiState()
    val assistantDefault = state.selectedAssistant()?.webSearchEnabled == true
    if (!state.webSearchConfig.enabled) {
        port.updateUiState {
            it.copy(
                webSearchTurnMode = WebSearchTurnMode.FOLLOW,
                webSearchOneShotEnabled = false,
                webSearchStatusMessage = "Please start with the system settings > Web-based search enable the network",
                statusMessage = "Please enable the online search first."
            )
        }
        return
    }
    port.updateUiState {
        val nextMode = when (it.webSearchTurnMode) {
            WebSearchTurnMode.FOLLOW -> if (assistantDefault) WebSearchTurnMode.OFF else WebSearchTurnMode.ON
            WebSearchTurnMode.ON -> WebSearchTurnMode.OFF
            WebSearchTurnMode.OFF -> WebSearchTurnMode.FOLLOW
        }
        it.copy(
            webSearchTurnMode = nextMode,
            webSearchOneShotEnabled = nextMode == WebSearchTurnMode.ON,
            webSearchStatusMessage = when (nextMode) {
                WebSearchTurnMode.ON -> when {
                    it.webSearchConfig.realSearchConfigured -> "This round will be accessed online."
                    it.webSearchConfig.isPublicCheckSource -> "Current is protocol self-checking source; only web links are available for this round"
                    else -> "Only web links are available for this round"
                }
                WebSearchTurnMode.OFF -> "This round does not use online search"
                WebSearchTurnMode.FOLLOW -> if (assistantDefault) "Follow assistant default network" else "Following smart networking policy"
            },
            statusMessage = when (nextMode) {
                WebSearchTurnMode.ON -> "This round is open for online search."
                WebSearchTurnMode.OFF -> "This round is closed for online search."
                WebSearchTurnMode.FOLLOW -> "Online search follows default policy"
            }
        )
    }
}

internal fun applyCycleWebSearchResearchModeForNextTurn(port: WebSearchConfigPort) {
    val state = port.uiState()
    if (!state.webSearchConfig.enabled) {
        port.updateUiState {
            it.copy(
                webSearchResearchModeOverride = null,
                webSearchStatusMessage = "Please start with the system settings > Web-based search enable the network",
                statusMessage = "Please enable the online search first."
            )
        }
        return
    }
    port.updateUiState {
        val current = it.webSearchResearchModeOverride ?: it.webSearchConfig.researchMode
        val next = when (current) {
            WebSearchResearchMode.AUTO -> WebSearchResearchMode.DEEP
            WebSearchResearchMode.DEEP -> WebSearchResearchMode.OFF
            WebSearchResearchMode.OFF -> WebSearchResearchMode.AUTO
        }
        it.copy(
            webSearchResearchModeOverride = next.takeUnless { mode -> mode == it.webSearchConfig.researchMode },
            webSearchStatusMessage = "Current research cycle model: ${next.label}",
            statusMessage = "Current research cycle model: ${next.label}"
        )
    }
}

internal fun applySelectWebSearchResearchModeForNextTurn(port: WebSearchConfigPort, mode: String) {
    val state = port.uiState()
    if (!state.webSearchConfig.enabled) {
        port.updateUiState {
            it.copy(
                webSearchResearchModeOverride = null,
                webSearchStatusMessage = "Please start with the system settings > Web-based search enable the network",
                statusMessage = "Please enable the online search first."
            )
        }
        return
    }
    val selected = WebSearchResearchMode.from(mode)
    port.updateUiState {
        it.copy(
            webSearchResearchModeOverride = selected.takeUnless { next -> next == it.webSearchConfig.researchMode },
            webSearchStatusMessage = "Current research cycle model: ${selected.label}",
            statusMessage = "Current research cycle model: ${selected.label}"
        )
    }
}

internal fun applyClearWebSearchDiagnostics(port: WebSearchConfigPort) {
    val records = port.clearDiagnostics()
    port.updateUiState {
        it.copy(
            webSearchDiagnostics = records,
            webSearchStatusMessage = null,
            statusMessage = "Cleared network search logs"
        )
    }
}



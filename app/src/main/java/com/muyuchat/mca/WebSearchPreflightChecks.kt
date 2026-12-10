package com.muyuchat.mca

import java.net.InetAddress
import java.util.Locale
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Web-search preflight checks (P7/S1), moved verbatim from WebSearchProvider.kt: the DNS/config
 * preflight report builder and its per-endpoint checks. All declarations were already package-level
 * (internal/private) and stay top-level in the same package, so every caller — including the
 * behavioral WebSearchProviderTest — is unchanged. providerEndpointPreflightChecks and the check
 * record stay file-private because only the report builder consumes them.
 */

internal fun String.isWebSearchPreflightWarning(): Boolean =
    startsWith("Needs review") || startsWith("需检查")

private const val WEB_SEARCH_PREFLIGHT_PUBLIC_HOST = "example.com"

internal fun buildWebSearchPreflightReport(
    config: WebSearchConfig,
    dnsResolver: (String) -> List<String> = { host ->
        InetAddress.getAllByName(host).map { it.hostAddress.orEmpty() }
    },
    environmentChecks: List<String> = emptyList()
): WebSearchPreflightReport {
    val checks = mutableListOf<String>()
    var ok = true

    fun addCheck(message: String) {
        if (message.isBlank()) return
        checks += message
        if (message.isWebSearchPreflightWarning()) {
            ok = false
        }
    }

    fun pass(message: String) {
        addCheck("Passed: $message")
    }

    fun warn(message: String) {
        addCheck("Needs review: $message")
    }

    if (!config.enabled) {
        warn("Online search is not enabled, and chat pages do not automatically read pages or search keywords.")
    } else {
        pass("Networking search enabled.")
    }

    environmentChecks.forEach(::addCheck)

    runCatching { dnsResolver(WEB_SEARCH_PREFLIGHT_PUBLIC_HOST) }
        .fold(
            onSuccess = { addresses ->
                pass("The public network DNS can interpret ${WEB_SEARCH_PREFLIGHT_PUBLIC_HOST}ZZZ${addresses.firstOrNull()?.let { " -> $it" }.orEmpty()}.")
            },
            onFailure = { error ->
                warn("Device cannot parse common domain name ${WEB_SEARCH_PREFLIGHT_PUBLIC_HOST}, check the mobile phone network, DNS, VPN or proxy settings. ${error.message.orEmpty()}")
            }
        )

    val rawEndpoint = config.rawEndpointForRequest()
    val endpoint = config.endpointForRequest()
    val endpointUrl = endpoint.takeIf { it.isNotBlank() }?.toHttpUrlOrNull()
    if (endpoint.isBlank()) {
        warn("${config.providerLabel} Search interface addresses are empty; direct URL reading is still available, but keyword search is not available.")
    } else if (endpointUrl == null || endpointUrl.scheme !in listOf("http", "https")) {
        warn("${config.providerLabel} Search interface address is not valid HTTP/HTTPS URL: ${endpoint}")
    } else {
        pass("${config.providerLabel} Search interface format valid: ${endpointUrl.scheme} :// ${endpointUrl.host}")
        if (rawEndpoint.isNotBlank() && rawEndpoint != endpoint) {
            pass("${config.providerLabel} Auto-completed interface path: ${endpoint}")
        }
        config.providerEndpointPreflightChecks(endpointUrl).forEach { check ->
            if (check.ok) pass(check.message) else warn(check.message)
        }
        runCatching { dnsResolver(endpointUrl.host) }
            .fold(
                onSuccess = { addresses ->
                    pass("${config.providerLabel} Domain Name Parsable ${addresses.firstOrNull()?.let { " -> $it" }.orEmpty()} 。")
                },
                onFailure = { error ->
                    warn("${config.providerLabel} Domain name cannot be parsed. Check Base URL, network, DNS, VPN or proxy settings. ${error.message.orEmpty()}")
                }
            )
    }

    if (config.provider.requiresApiKey) {
        if (config.apiKey.isBlank()) {
            warn("${config.providerLabel} Need API Key, not completed at present.")
        } else {
            pass("${config.providerLabel} API Key filled in.")
        }
    } else {
        pass("${config.providerLabel} does not enforce API Key.")
    }

    config.backupProviders.filter { it.enabled }.take(MAX_WEB_SEARCH_BACKUP_PROVIDERS).forEachIndexed { index, backup ->
        val backupRawEndpoint = backup.rawEndpointForRequest()
        val backupEndpoint = backup.endpointForRequest()
        val backupUrl = backupEndpoint.takeIf { it.isNotBlank() }?.toHttpUrlOrNull()
        when {
            backupUrl == null -> warn("The alternate address of ${index + 1}Z${backup.providerLabel} is invalid or empty.")
            else -> {
                pass("Stand by. ${index + 1} ${backup.providerLabel} Cannot initialise Evolution's mail component. ${backupUrl.scheme} :// ${backupUrl.host}")
                if (backupRawEndpoint.isNotBlank() && backupRawEndpoint != backupEndpoint) {
                    pass("Stand by. ${index + 1} ${backup.providerLabel} Auto-completed interface path: ${backupEndpoint}")
                }
                backup.toPrimaryConfig(config).providerEndpointPreflightChecks(backupUrl).forEach { check ->
                    if (check.ok) pass("Stand-by ${index + 1}ZZZZ${check.message}") else warn("Stand-by ${index + 1}ZZZZ${check.message}")
                }
                runCatching { dnsResolver(backupUrl.host) }
                    .onFailure { error ->
                        warn("Stand by. ${index + 1} ${backup.providerLabel} Domain name cannot be parsed. ${error.message.orEmpty()}")
                    }
            }
        }
        if (backup.provider.requiresApiKey && backup.apiKey.isBlank()) {
            warn("Stand by. ${index + 1} ${backup.providerLabel} Need API Key, not completed at present.")
        }
    }

    val message = if (ok) {
        "Online pre-screening is available: mobile phone network, DNS, interface address, and the necessary Key is initially available."
    } else {
        val failedChecks = checks
            .filter(String::isWebSearchPreflightWarning)
            .map { it.removePrefix("Needs review: ").removePrefix("需检查：") }
        "Network pre-screening requires: ${failedChecks.take(2).joinToString("；")}"
    }
    return WebSearchPreflightReport(ok = ok, checks = checks.distinct(), message = message)
}

private data class WebSearchPreflightCheck(
    val ok: Boolean,
    val message: String
)

private fun WebSearchConfig.providerEndpointPreflightChecks(endpointUrl: okhttp3.HttpUrl): List<WebSearchPreflightCheck> {
    val path = endpointUrl.encodedPath.trimEnd('/').ifBlank { "/" }
    return buildList {
        when (provider) {
            WebSearchProviderType.SEARXNG -> {
                add(
                    WebSearchPreflightCheck(
                        ok = true,
                        message = if (path.endsWith("/search")) {
                            "The SearxNG path appears to be directly used for JSON searches, and MCA adds parameters like q, format=json."
                        } else {
                            "The SearxNG can fill out the root of the example, and the MCA will automatically add /search?format=json."
                        }
                    )
                )
            }
            WebSearchProviderType.BRAVE -> {
                val looksLikeBraveWebSearch = path == "/res/v1/web/search"
                val looksLikeBraveLlmContext = path == "/res/v1/llm/context"
                add(
                    WebSearchPreflightCheck(
                        ok = looksLikeBraveWebSearch || looksLikeBraveLlmContext,
                        message = if (looksLikeBraveLlmContext) {
                            "Brava LLMContext is the correct path: /res/v1/llm/context, suitable for AI grounding and RAG scenarios."
                        } else if (looksLikeBraveWebSearch) {
                            "Bravo WebSearch is the correct path: /res/v1/web/search."
                        } else {
                            "Brava Search needs a complete API path: https://api.search.brave.com/res/v1/web/search or https://api.search.brave.com/res/v1/llm/context; if using a self-builder, choose a custom JSON or keep compatible paths."
                        }
                    )
                )
            }
            WebSearchProviderType.TAVILY -> {
                val looksLikeTavilySearch = path.endsWith("/search")
                add(
                    WebSearchPreflightCheck(
                        ok = looksLikeTavilySearch,
                        message = if (looksLikeTavilySearch) {
                            "The Tavily Search path is correct, MCA will use POST JSON requests."
                        } else {
                            "Tavily Search should fill in the search interface address: https://api.tavily.com/search; do not fill in chat models or console page addresses."
                        }
                    )
                )
            }
            WebSearchProviderType.JINA -> {
                val host = endpointUrl.host.lowercase(Locale.ROOT)
                val looksLikeJinaSearch = host == "s.jina.ai"
                add(
                    WebSearchPreflightCheck(
                        ok = looksLikeJinaSearch,
                        message = if (looksLikeJinaSearch) {
                            "Jina Seach addresses are correct; the text is not enough to be read with Jina Reader."
                        } else {
                            "Jina Saarch recommends to fill in https://s.jina.ai; if you use the self-built gateway, confirm that it returns the JSON search."
                        }
                    )
                )
            }
            WebSearchProviderType.CUSTOM_JSON -> {
                if (isWebSearchPublicCheckSource(provider, endpointForRequest())) {
                    add(
                        WebSearchPreflightCheck(
                            ok = true,
                            message = "The public JSON protocol self-censorship source can be used for chain certification, but has limited coverage."
                        )
                    )
                } else {
                    add(
                        WebSearchPreflightCheck(
                            ok = true,
                            message = "Custom JSON supports the {query}/{max_results} URL template, also tries common parameters such as q/query/max_results, and interprets results/items/data/hits/organic_results."
                        )
                    )
                }
            }
        }
    }
}

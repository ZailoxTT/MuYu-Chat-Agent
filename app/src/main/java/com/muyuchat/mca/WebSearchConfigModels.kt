package com.muyuchat.mca

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

enum class WebSearchProviderType(val label: String, val defaultEndpoint: String, val requiresApiKey: Boolean) {
    SEARXNG("SearxNG", "", false),
    BRAVE("Brave Search", "https://api.search.brave.com/res/v1/web/search", true),
    TAVILY("Tavily Search", "https://api.tavily.com/search", true),
    JINA("Jina Search", "https://s.jina.ai", true),
    CUSTOM_JSON("Custom JSON", "", false);

    companion object {
        fun from(value: String?): WebSearchProviderType =
            entries.firstOrNull { it.name == value || it.label.equals(value, ignoreCase = true) } ?: SEARXNG
    }
}

internal const val WEB_SEARCH_PUBLIC_CHECK_ENDPOINT = "https://hn.algolia.com/api/v1/search"
// P7/S13: shared with WebSearchProviderSupport.kt.
internal const val WEB_SEARCH_PUBLIC_CHECK_LABEL = "Public JSON protocol self-check"
// P7/S2: shared with WebSearchDiagnosticConversion.kt.
internal const val WEB_SEARCH_DIRECT_READ_LABEL = "Direct web page reading"
// P7/S13: shared with WebSearchProviderSupport.kt.
internal const val WEB_SEARCH_PUBLIC_CHECK_WARNING =
    "This public JSON endpoint tests the search connection, model context, and source cards. For regular searches, configure SearxNG, Brave, Tavily, Jina, or a trusted custom service."

internal fun isWebSearchPublicCheckSource(provider: WebSearchProviderType, endpoint: String): Boolean =
    provider == WebSearchProviderType.CUSTOM_JSON &&
        endpoint.trim().trimEnd('/') == WEB_SEARCH_PUBLIC_CHECK_ENDPOINT

enum class WebSearchTriggerMode(val label: String, val description: String) {
    MANUAL("Manual", "Search only when enabled for the current turn or by the assistant's default"),
    SMART("Smart", "Search when a turn mentions recent information, official docs, an explicit search request, or a web link"),
    ALWAYS("Always", "Search before the model answers each non-empty turn");

    companion object {
        fun from(value: String?): WebSearchTriggerMode =
            entries.firstOrNull { it.name == value || it.label.equals(value, ignoreCase = true) } ?: SMART
    }
}

enum class WebSearchResearchMode(val label: String, val description: String) {
    AUTO("Automatic", "Research multiple sources for evaluations, plans, and comparisons"),
    OFF("Standard", "Perform a quick search without expanding research queries"),
    DEEP("Deep", "Explore keyword queries from multiple angles");

    companion object {
        fun from(value: String?): WebSearchResearchMode =
            entries.firstOrNull { it.name == value || it.label.equals(value, ignoreCase = true) } ?: AUTO
    }
}

enum class WebSearchTurnMode(val label: String, val description: String) {
    FOLLOW("Smart", "Use the assistant's web search defaults"),
    ON("On for this turn", "Force web search for this turn"),
    OFF("Off for this turn", "Skip web search for this turn");

    companion object {
        fun from(value: String?): WebSearchTurnMode =
            entries.firstOrNull { it.name == value || it.label.equals(value, ignoreCase = true) } ?: FOLLOW
    }
}

data class WebSearchBackupProviderConfig(
    val enabled: Boolean = false,
    val provider: WebSearchProviderType = WebSearchProviderType.SEARXNG,
    val endpoint: String = "",
    val apiKey: String = ""
) {
    val isPublicCheckSource: Boolean
        get() = isWebSearchPublicCheckSource(provider, endpointForRequest())

    val providerLabel: String
        get() = if (isPublicCheckSource) {
            WEB_SEARCH_PUBLIC_CHECK_LABEL
        } else {
            provider.label
        }

    val configured: Boolean
        get() {
            if (!enabled) return false
            val endpointForRequest = endpointForRequest()
            return endpointForRequest.isNotBlank() && (!provider.requiresApiKey || apiKey.isNotBlank())
        }

    val realSearchConfigured: Boolean
        get() = configured && !isPublicCheckSource

    fun rawEndpointForRequest(): String =
        endpoint.trim().ifBlank { provider.defaultEndpoint }.trimEnd('/')

    fun endpointForRequest(): String =
        provider.normalizedEndpointForRequest(rawEndpointForRequest())

    fun toPrimaryConfig(base: WebSearchConfig): WebSearchConfig =
        base.copy(
            provider = provider,
            endpoint = endpoint.trim(),
            apiKey = apiKey.trim(),
            backupProviders = emptyList()
        )
}

data class WebSearchConfig(
    val enabled: Boolean = false,
    val provider: WebSearchProviderType = WebSearchProviderType.SEARXNG,
    val endpoint: String = "",
    val apiKey: String = "",
    val maxResults: Int = 5,
    val fetchPageContent: Boolean = true,
    val triggerMode: WebSearchTriggerMode = WebSearchTriggerMode.SMART,
    val researchMode: WebSearchResearchMode = WebSearchResearchMode.AUTO,
    val backupProviders: List<WebSearchBackupProviderConfig> = emptyList()
) {
    val isPublicCheckSource: Boolean
        get() = isWebSearchPublicCheckSource(provider, endpointForRequest())

    val providerLabel: String
        get() = if (isPublicCheckSource) {
            WEB_SEARCH_PUBLIC_CHECK_LABEL
        } else {
            provider.label
        }

    val primaryConfigured: Boolean
        get() {
            if (!enabled) return false
            val endpointForRequest = endpointForRequest()
            return endpointForRequest.isNotBlank() && (!provider.requiresApiKey || apiKey.isNotBlank())
        }

    val configured: Boolean
        get() = primaryConfigured || configuredBackupProviders().isNotEmpty()

    val primaryRealSearchConfigured: Boolean
        get() = primaryConfigured && !isPublicCheckSource

    val realSearchConfigured: Boolean
        get() = primaryRealSearchConfigured || configuredBackupProviders().any { it.realSearchConfigured }

    val realSearchProviderLabel: String
        get() = configuredSearchProviders()
            .filterNot { it.isPublicCheckSource }
            .map { it.providerLabel }
            .distinct()
            .joinToString(" + ")

    val canReadDirectUrls: Boolean
        get() = enabled

    fun rawEndpointForRequest(): String =
        endpoint.trim().ifBlank { provider.defaultEndpoint }.trimEnd('/')

    fun endpointForRequest(): String =
        provider.normalizedEndpointForRequest(rawEndpointForRequest())

    fun sanitizedMaxResults(): Int = maxResults.coerceIn(1, 8)

    internal val canUseJinaReader: Boolean
        get() = enabled && provider == WebSearchProviderType.JINA && apiKey.isNotBlank()

    internal fun configuredBackupProviders(): List<WebSearchBackupProviderConfig> =
        backupProviders.filter { it.configured }.take(MAX_WEB_SEARCH_BACKUP_PROVIDERS)

    internal fun configuredSearchProviders(): List<WebSearchConfig> =
        buildList {
            if (primaryConfigured) add(copy(backupProviders = emptyList()))
            configuredBackupProviders().forEach { add(it.toPrimaryConfig(this@WebSearchConfig)) }
        }

    internal fun withoutPublicCheckSearchSources(): WebSearchConfig {
        val realProviders = configuredSearchProviders().filterNot { it.isPublicCheckSource }
        if (realProviders.isEmpty()) {
            return copy(
                endpoint = "",
                apiKey = "",
                backupProviders = emptyList()
            )
        }
        val primary = realProviders.first()
        val backups = realProviders.drop(1).map { providerConfig ->
            WebSearchBackupProviderConfig(
                enabled = true,
                provider = providerConfig.provider,
                endpoint = providerConfig.endpoint,
                apiKey = providerConfig.apiKey
            )
        }
        return primary.copy(backupProviders = backups)
    }
}

private fun WebSearchProviderType.normalizedEndpointForRequest(rawEndpoint: String): String {
    val endpoint = rawEndpoint.trim().trimEnd('/')
    if (endpoint.isBlank()) return ""
    val parsed = endpoint.toHttpUrlOrNull() ?: return endpoint
    val normalized = when (this) {
        WebSearchProviderType.BRAVE ->
            parsed.withOfficialPathWhenRoot("api.search.brave.com", "/res/v1/web/search")
        WebSearchProviderType.TAVILY ->
            parsed.withOfficialPathWhenRoot("api.tavily.com", "/search")
        else -> null
    }
    return (normalized ?: parsed).toString().trimEnd('/')
}

private fun okhttp3.HttpUrl.withOfficialPathWhenRoot(
    officialHost: String,
    apiPath: String
): okhttp3.HttpUrl? {
    if (!host.equals(officialHost, ignoreCase = true)) return null
    val path = encodedPath.trimEnd('/').ifBlank { "/" }
    if (path != "/") return null
    return newBuilder()
        .encodedPath(apiPath)
        .build()
}

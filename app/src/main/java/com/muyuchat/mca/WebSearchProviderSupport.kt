package com.muyuchat.mca

import com.muyuchat.core.engine.ChatSourceReference
import java.net.ConnectException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.net.UnknownHostException
import java.nio.charset.StandardCharsets
import java.util.Calendar
import java.util.Locale
import javax.net.ssl.SSLException

/**
 * Web-search provider support declarations (P7/S10), moved verbatim from WebSearchProvider.kt:
 * failure-message mapping, closed-loop check building, query limits, cache constants, host tables
 * and query builders. Declarations consumed by the retained class/execute path are internal here.
 * Same-package resolution keeps every caller and behavioral test call unchanged.
 */

// P7/S10: shared with WebSearchProvider.kt.
internal fun Throwable.friendlyWebSearchFailureMessage(): String {
    val detail = message.orEmpty().trim()
    val suffix = detail.takeIf { it.isNotBlank() }?.let { "（$it）" }.orEmpty()
    return when (this) {
        is UnknownHostException -> "The device cannot parse the search service domain name. Check the mobile phone network, DNS, VPN or proxy settings ${suffix}"
        is SocketTimeoutException -> "Search request timed out, check network stability or try again later ${suffix}"
        is ConnectException -> "Could not connect to search service, check interface address, network connection or firewall ${suffix}"
        is SSLException -> "Search service HTTPS/TLS connection failed, check certificate, system time or proxy settings ${suffix}"
        else -> detail.ifBlank { javaClass.simpleName }
    }
}

// P7/S10: shared with WebSearchProvider.kt.
internal fun WebSearchResult.toClosedLoopChecks(
    promptContext: String,
    sourceReferences: List<ChatSourceReference>
): List<String> =
    buildList {
        add("Generated retrieval plan: ${searchedQueries.size.coerceAtLeast(directUrls.size)} A search target.")
        if (searchedQueries.isNotEmpty()) {
            add("Searched for projecter: ${providerLabel}")
        }
        if (directUrls.isNotEmpty()) {
            add("Direct read of processed pages: ${directUrls.size} URL")
        }
        add(if (documents.isNotEmpty()) "Available source: ${documents.size}" else "Source not available")
        add(if (promptContext.isNotBlank()) "Generated model network context" else "Ungenerated model networking context")
        add(if (sourceReferences.isNotEmpty()) "Source data generated: ${sourceReferences.size} sheets" else "No source data generated")
        healthReport.let { health -> add("Access to health: ${health.label} （ ${health.score} /100）") }
        qualityReport.let { quality -> add("Quality of information: ${quality.label} （ ${quality.score} /100）") }
        if (searchedQueries.size >= 4) {
            researchReport.let { research ->
                add("Research synthesis: ${research.confidenceLabel} （ ${research.confidenceScore} /100）")
                if (research.evidenceGroups.isNotEmpty()) {
                    add("Research evidence: ${research.evidenceGroups.take(3).joinToString("；")}")
                }
                if (research.conflictWarnings.isNotEmpty()) {
                    add("Study uncertainty: ${research.conflictWarnings.take(2).joinToString("；")}")
                }
            }
        }
        cacheStatus.takeIf { it.isNotBlank() }?.let { add("Cache status: ${it}") }
    }

// P7/S10: shared with WebSearchProvider.kt.
internal fun WebSearchPlan.providerQueryLimit(): Int =
    if (
        reason == "research" ||
        queries.size >= 4 ||
        triggerReasons.any { it.contains("研究") || it.contains("多源") }
    ) {
        MAX_WEB_SEARCH_QUERY_ATTEMPTS
    } else {
        3
    }

// P7/S5: shared with WebSearchScoringOperations.kt.
internal val yearRegex = Regex("""\b20\d{2}\b""")
// P7/S6: shared with WebSearchAnswerGuards.kt.
internal val webSearchCitationRegex = Regex("""(?:\[(\d{1,2})]|［(\d{1,2})］)""")
// P7/S10: shared with WebSearchProvider.kt.
internal const val DEFAULT_WEB_SEARCH_CACHE_TTL_MS = 2 * 60 * 1000L
// P7/S10: shared with WebSearchProvider.kt.
internal const val MAX_WEB_SEARCH_CACHE_ENTRIES = 24
// P7/S1: widened private->internal because both this file and WebSearchPreflightChecks.kt
// (the extracted preflight owner) enforce the same backup-provider cap.
internal const val MAX_WEB_SEARCH_BACKUP_PROVIDERS = 3
// P7/S10: shared with WebSearchProvider.kt.
internal const val MAX_WEB_SEARCH_QUERY_ATTEMPTS = 5
// P7/S10: shared with WebSearchProvider.kt.
internal fun String.isWebSearchSafetyBlock(): Boolean =
    this == "Blocked for safety" || this == "安全拦截"

internal const val WEB_SEARCH_CACHE_HIT = "Local cache hit"
// P7/S10: shared with WebSearchProvider.kt.
internal const val WEB_SEARCH_CACHE_STORED = "Live results saved to the local cache"
// P7/S10: shared with WebSearchProvider.kt.
internal const val WEB_SEARCH_CACHE_NOT_USED = "Cache not used"
// P7/S6: shared with WebSearchAnswerGuards.kt.
internal val webSearchGroundingReplacementRules = listOf(
    Regex("""联网检索资料较少，以下主要基于我的知识库整理（截至[^）]*）：""") to
        "本轮联网检索来源有限，以下基于已检索到的资料整理；未覆盖的信息会标注不确定性：",
    Regex("""以下主要基于我的知识库整理（截至[^）]*）：""") to
        "以下基于本轮联网检索资料整理；未覆盖的信息会标注不确定性：",
    Regex("""根据我的知识库（截至[^）]*），?""") to
        "根据本轮联网检索资料，",
    Regex("""以下基于我的知识库更新至\*{0,2}[^，。；：\n]*\*{0,2}[，。；：]?""") to
        "以下基于本轮联网检索资料；未覆盖的信息会标注不确定性：",
    Regex("""我的知识库更新至\*{0,2}[^，。；：\n]*\*{0,2}""") to
        "本轮联网检索资料",
    Regex("""我的知识库（截至[^）]*）""") to
        "本轮联网检索资料",
    Regex("""我的知识库""") to
        "本轮联网检索资料",
    Regex("""基于知识库""") to
        "基于本轮联网检索资料",
    Regex("""知识库""") to
        "本轮联网检索资料",
    Regex("""我的训练知识""") to
        "本轮联网检索资料",
    Regex("""训练数据""") to
        "本轮联网检索资料",
    Regex("""knowledge base""", RegexOption.IGNORE_CASE) to
        "retrieved web sources",
    Regex("""training data""", RegexOption.IGNORE_CASE) to
        "retrieved web sources",
    Regex("""由于我无法真正执行联网检索[^。！？]*[。！？]""") to
        "本轮 MCA 已完成联网检索。",
    Regex("""我无法联网[^。！？]*[。！？]""") to
        "本轮 MCA 已完成联网检索。",
    Regex("""无法访问实时信息""") to
        "本轮检索资料有限"
)
// P7/S5: shared with WebSearchScoringOperations.kt.
internal val trustedFirstPartyWebSearchHosts = setOf(
    "openai.com",
    "anthropic.com",
    "google.com",
    "android.com",
    "developer.android.com",
    "ai.google.dev",
    "cloud.google.com",
    "microsoft.com",
    "apple.com",
    "nvidia.com",
    "qualcomm.com",
    "alibabacloud.com",
    "aliyun.com",
    "dashscope.aliyuncs.com",
    "qwenlm.github.io",
    "zhipuai.cn",
    "moonshot.cn",
    "modelscope.cn",
    "huggingface.co",
    "github.com",
    "arxiv.org"
)
// P7/S5: shared with WebSearchScoringOperations.kt.
internal val trustedDeveloperWebSearchHosts = setOf(
    "docs.github.com",
    "learn.microsoft.com",
    "developer.android.com",
    "ai.google.dev",
    "cloud.google.com",
    "platform.openai.com",
    "docs.anthropic.com",
    "help.openai.com",
    "modelscope.cn",
    "huggingface.co",
    "github.com",
    "arxiv.org"
)
// P7/S5: shared with WebSearchScoringOperations.kt.
internal val communityWebSearchHosts = setOf(
    "reddit.com",
    "stackoverflow.com",
    "stackexchange.com",
    "zhihu.com",
    "juejin.cn",
    "csdn.net",
    "v2ex.com",
    "x.com",
    "twitter.com",
    "tieba.baidu.com"
)
// P7/S5: shared with WebSearchScoringOperations.kt.
internal val mediaWebSearchHosts = setOf(
    "theverge.com",
    "arstechnica.com",
    "wired.com",
    "techcrunch.com",
    "venturebeat.com",
    "36kr.com",
    "ithome.com",
    "sspai.com",
    "jiqizhixin.com",
    "quantamagazine.org"
)

// P7/S4: shared with WebSearchPlanBuilding.kt.
internal fun String.smartSearchQueries(researchMode: WebSearchResearchMode = WebSearchResearchMode.AUTO): List<String> {
    val base = cleanSearchQuery()
    if (base.isBlank()) return emptyList()
    val year = Calendar.getInstance().get(Calendar.YEAR)
    val queries = mutableListOf(base)
    val lower = base.lowercase(Locale.ROOT)
    val researchHintMatched = researchSearchHints.any { lower.contains(it.lowercase(Locale.ROOT)) } ||
        (
            comparisonSearchHints.any { lower.contains(it.lowercase(Locale.ROOT)) } &&
                (freshnessSearchHints.any { lower.contains(it.lowercase(Locale.ROOT)) } ||
                    officialSearchHints.any { lower.contains(it.lowercase(Locale.ROOT)) })
            )
    val wantsResearch = when (researchMode) {
        WebSearchResearchMode.AUTO -> researchHintMatched
        WebSearchResearchMode.OFF -> false
        WebSearchResearchMode.DEEP -> true
    }
    if (freshnessSearchHints.any { lower.contains(it.lowercase(Locale.ROOT)) }) {
        queries += "$base $year"
    }
    if (officialSearchHints.any { lower.contains(it.lowercase(Locale.ROOT)) }) {
        queries += "$base 官方 文档"
    }
    if (comparisonSearchHints.any { lower.contains(it.lowercase(Locale.ROOT)) }) {
        queries += "$base 评测 对比"
    }
    if (wantsResearch) {
        val core = listOf(base).fallbackSearchQueries().firstOrNull().orEmpty().ifBlank { base }
        queries += "$core 官方 文档 docs"
        queries += "$core 评测 对比 benchmark review"
        queries += "$core 限制 问题 缺点 limitations issues"
        queries += "$core GitHub ModelScope community"
    }
    return queries
        .map { it.cleanSearchQuery() }
        .filter { it.isNotBlank() }
        .distinct()
        .take(if (wantsResearch) MAX_WEB_SEARCH_QUERY_ATTEMPTS else 3)
}

// P7/S10: shared with WebSearchProvider.kt.
internal fun List<String>.fallbackSearchQueries(): List<String> {
    val terms = flatMap { it.searchTerms() }
        .map { it.trim() }
        .filter { it.length >= 2 }
        .filterNot { it.isGenericSearchTerm() }
        .distinctBy { it.lowercase(Locale.ROOT) }
    val compactCore = terms
        .take(6)
        .joinToString(" ")
        .cleanSearchQuery()
    val namedCore = terms
        .filter { term ->
            term.any { it.isDigit() } ||
                term.any { it.isUpperCase() } ||
                knownSearchNameTerms.any { known -> known.equals(term, ignoreCase = true) }
        }
        .take(5)
        .joinToString(" ")
        .cleanSearchQuery()
    return listOf(namedCore, compactCore)
        .map { it.restoreKnownSearchNames().normalizeWhitespace().take(160).trim() }
        .filter { it.length >= 2 }
        .distinct()
}

// P7/S5: shared with WebSearchScoringOperations.kt.
internal fun String.searchTerms(): List<String> {
    val normalized = normalizeWhitespace()
    val asciiTerms = normalized
        .split(Regex("""[^\p{L}\p{N}._+-]+"""))
        .map { it.trim() }
        .filter { it.length >= 2 }
    val cjkTerms = Regex("""[\u4e00-\u9fff]{2,}""")
        .findAll(normalized)
        .flatMap { match ->
            val text = match.value
            buildList {
                add(text)
                if (text.length >= 4) {
                    text.windowed(2, 1).take(8).forEach(::add)
                }
            }
        }
        .toList()
    return (asciiTerms + cjkTerms)
        .map { it.trim() }
        .filter { it.length >= 2 }
        .distinct()
}

// P7/S11: moved from the WebSearchProvider class body (class-only callers).
internal fun String.hasCustomJsonPlaceholder(): Boolean {
        val lower = lowercase(Locale.ROOT)
        return lower.contains("{query}") ||
            lower.contains("{q}") ||
            lower.contains("{max_results}") ||
            lower.contains("{maxresults}") ||
            lower.contains("{limit}")
    }

internal fun String.replaceCustomJsonPlaceholders(query: String, maxResults: String): String {
        if (!hasCustomJsonPlaceholder()) return this
        val encodedQuery = query.urlEncodeForTemplate()
        val encodedMaxResults = maxResults.urlEncodeForTemplate()
        return replace("{query}", encodedQuery, ignoreCase = true)
            .replace("{q}", encodedQuery, ignoreCase = true)
            .replace("{max_results}", encodedMaxResults, ignoreCase = true)
            .replace("{maxResults}", encodedMaxResults, ignoreCase = true)
            .replace("{limit}", encodedMaxResults, ignoreCase = true)
    }

internal fun String.urlEncodeForTemplate(): String =
        URLEncoder.encode(this, StandardCharsets.UTF_8.name()).replace("+", "%20")

// P7/S12: moved from the WebSearchProvider class body (class-only callers).
internal fun baseRequest(url: String): Request.Builder =
    Request.Builder()
        .url(url)
        .header("Accept", "application/json,text/html;q=0.8,text/plain;q=0.7,*/*;q=0.3")
        .header("User-Agent", "MCA-WebSearch/0.1 Android")

internal fun okhttp3.Call.executeBodyOrThrow(): String {
    val response = execute()
    response.use {
        val body = it.body?.string().orEmpty()
        if (!it.isSuccessful) {
            val message = body.extractErrorMessage().ifBlank { "HTTP ${it.code}" }
            error(friendlySearchError(it.code, message))
        }
        return body
    }
}

internal fun friendlySearchError(code: Int, message: String): String =
    when (code) {
        400 -> "Search interface returns 400: The requested parameters are not accepted by the service, check the interface address, the type of protocol and the number of results. ${message}"
        401, 403 -> "Search interface back ${code} : API Key, package access or service-end access control is not available. Brave uses X-Subscription-Token, Tavily/Jina uses Bearer Key. ${message}"
        404 -> "The search interface returns 404: the interface path does not exist. Brave wants /res/v1/web/search or /res/v1/llm/content, Tavily wants /search, Jina Saarch recommends https://s.jina.ai, SeaxNG usually fills out the root of the example. ${message}"
        429 -> "Search interface returns 429. Service limit stream. Please try again later, or replace the self-built SearxNG / Brave / Tavily / Jina Key. ${message}"
        in 500..599 -> "Search interface back ${code} : Search service end abnormal, please try or switch search service at a later time. ${message}"
        else -> "Search interface back ${code} ： ${message}"
    }

// P7/S13: moved from the WebSearchProvider class body (class-only callers).
internal fun WebSearchConfig.providerLabelForResult(
    providerLabels: List<String> = emptyList(),
    includeDirectRead: Boolean = false
): String =
    buildList {
        if (includeDirectRead) add(WEB_SEARCH_DIRECT_READ_LABEL)
        addAll(providerLabels)
    }.distinct().takeIf { it.isNotEmpty() }?.joinToString(" + ")
        ?: if (configured) providerLabel else WEB_SEARCH_DIRECT_READ_LABEL

internal fun WebSearchConfig.publicCheckSourceWarnings(): List<String> =
    configuredSearchProviders()
        .filter { isWebSearchPublicCheckSource(it.provider, it.endpointForRequest()) }
        .takeIf { it.isNotEmpty() }
        ?.let { listOf(WEB_SEARCH_PUBLIC_CHECK_WARNING) }
        .orEmpty()

// P7/S14: moved from the WebSearchProvider class body (class-only caller).
internal fun customJsonCandidateUrls(query: String, config: WebSearchConfig): List<String> {
    val maxResults = config.sanitizedMaxResults().toString()
    val rawEndpoint = config.endpointForRequest().trim()
    val endpoint = rawEndpoint.replaceCustomJsonPlaceholders(query, maxResults)
    val base = endpoint.toHttpUrlOrNull() ?: error("Custom search address invalid")
    val hasTemplate = rawEndpoint.hasCustomJsonPlaceholder()
    val hasQueryLikeParam = base.queryParameterNames.any { it.equals("q", true) || it.equals("query", true) }
    return buildList {
        if (hasTemplate || hasQueryLikeParam) {
            add(base.toString())
        }
        add(
            base.newBuilder()
                .addQueryParameter("q", query)
                .addQueryParameter("query", query)
                .addQueryParameter("max_results", maxResults)
                .build()
                .toString()
        )
        add(
            base.newBuilder()
                .addQueryParameter("query", query)
                .build()
                .toString()
        )
        add(
            base.newBuilder()
                .addQueryParameter("q", query)
                .build()
                .toString()
        )
    }.distinct()
}

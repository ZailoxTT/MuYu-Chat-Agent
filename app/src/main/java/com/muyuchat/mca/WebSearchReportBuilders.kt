package com.muyuchat.mca

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale

/**
 * Web-search report builders (P7/S7), moved verbatim from WebSearchProvider.kt: the research,
 * health, quality and diagnostic-health report builders. The four builders consumed by the
 * retained WebSearchResult property getters / record parsing are internal here; every other
 * declaration stays private. Same-package resolution keeps every caller and behavioral test
 * call unchanged.
 */

// P7/S7: shared with WebSearchProvider.kt.
internal fun WebSearchResult.toWebSearchResearchReport(): WebSearchResearchReport {
    val usableDocuments = documents.filterNot { it.provider.isWebSearchSafetyBlock() }
    if (usableDocuments.isEmpty()) {
        return WebSearchResearchReport(
            confidenceScore = 0,
            confidenceLabel = "No information available",
            evidenceGroups = emptyList(),
            conflictWarnings = warnings.take(4),
            synthesisGuidance = listOf("When no available web-page information is available, no definitive networking conclusions are given.")
        )
    }
    val hostCount = usableDocuments
        .map { it.url.webSearchHost() }
        .filter { it.isNotBlank() }
        .distinct()
        .size
    val trustedCount = usableDocuments.count { document ->
        document.url.webSearchHost().isTrustedWebSearchHost() ||
            document.url.contains("/docs", ignoreCase = true) ||
            document.url.contains("/developer", ignoreCase = true)
    }
    val richContentCount = usableDocuments.count { it.content.length >= 500 || it.snippet.length >= 180 }
    val years = usableDocuments.mapNotNull { it.detectedWebSearchYear() }.distinct().sorted()
    val providerLabels = usableDocuments.map { it.provider }.filter { it.isNotBlank() }.distinct()
    var score = 34
    score += (usableDocuments.size * 10).coerceAtMost(28)
    score += (hostCount * 9).coerceAtMost(24)
    score += (trustedCount * 8).coerceAtMost(24)
    score += (richContentCount * 5).coerceAtMost(15)
    if (searchedQueries.size >= 4) score += 6
    if (warnings.isNotEmpty()) score -= (warnings.size * 6).coerceAtMost(24)
    if (years.size >= 2 && years.last() - years.first() >= 3) score -= 8
    score = score.coerceIn(0, 100)
    val confidenceLabel = when {
        score >= 82 -> "High"
        score >= 64 -> "Moderately high"
        score >= 46 -> "Medium"
        score >= 28 -> "Moderately low"
        else -> "Low"
    }
    val evidenceGroups = buildList {
        if (searchedQueries.size >= 4) add("Multi-angle Search ${searchedQueries.size} Group")
        addAll(usableDocuments.toWebSearchSourceTrustSummary().take(5))
        if (hostCount > 0) add("Independent sites ${hostCount} individual")
        if (providerLabels.isNotEmpty()) add("Search services ${providerLabels.joinToString(" / ")}")
        if (years.isNotEmpty()) add("Year of information ${years.first()} - ${years.last()}")
    }.distinct().take(8)
    val conflictWarnings = buildList {
        if (usableDocuments.size < 2) add("Insufficient number of sources, conclusions need to be presented conservatively")
        if (hostCount < 2) add("There are not enough stand-alone sites and there may be a single site deviation")
        if (trustedCount == 0) add("Community sources of official, developer files or credible models not reached")
        if (years.size >= 2 && years.last() - years.first() >= 3) {
            add("Source year is larger: ${years.first()} - Z${years.last()}, new and old information may not be consistent")
        }
        if (warnings.isNotEmpty()) addAll(warnings.take(3).map { "Retrieving warning: ${it}" })
        if (usableDocuments.hasMixedCapabilityAndLimitationSignals()) {
            add("Capacity strengths and constraints arise from the sources at the same time, requiring a separate description of the applicable boundary")
        }
    }.distinct().take(8)
    val synthesisGuidance = buildList {
        add("Prioritize the integration of official, developers ' files, model communities and code warehouse sources")
        add("The conclusion supports the hierarchy of strength and weakness by source and does not make the single-source narrative a global reality")
        if (conflictWarnings.isNotEmpty()) add("In case of conflict or old information, specify uncertainty and time frame of information")
        if (confidenceLabel == "Low" || confidenceLabel == "Moderately low") add("Recommendations for the next validation when information is insufficient, rather than imposing conclusions")
    }.distinct()
    return WebSearchResearchReport(
        confidenceScore = score,
        confidenceLabel = confidenceLabel,
        evidenceGroups = evidenceGroups,
        conflictWarnings = conflictWarnings,
        synthesisGuidance = synthesisGuidance
    )
}

private fun List<WebSearchDocument>.hasMixedCapabilityAndLimitationSignals(): Boolean {
    val text = joinToString(" ") { "${it.title} ${it.snippet} ${it.content.take(800)}" }.lowercase(Locale.ROOT)
    val positive = listOf("support", "supports", "available", "works", "recommended", "Strengths", "Support", "Available", "Recommendations", "Raise")
    val negative = listOf("limitation", "limitations", "issue", "issues", "not support", "slow", "risk", "Limits", "Problem", "Disadvantages", "Risk", "Slower")
    return positive.any { text.contains(it.lowercase(Locale.ROOT)) } &&
        negative.any { text.contains(it.lowercase(Locale.ROOT)) }
}

// P7/S7: shared with WebSearchProvider.kt.
internal fun WebSearchResult.toWebSearchHealthReport(): WebSearchHealthReport {
    val quality = qualityReport
    val warningSignals = warnings.mapNotNull { it.toWebSearchHealthSignal() }
    var score = 88
    val reasons = mutableListOf<String>()
    if (documents.isNotEmpty()) {
        reasons += "Access ${documents.size} Available Source"
    } else {
        score -= 46
        reasons += "No available source"
    }
    if (searchedQueries.isNotEmpty()) {
        reasons += "Implementation ${searchedQueries.size} Group Search Words"
    } else if (directUrls.isNotEmpty()) {
        reasons += "Only execute direct reading of web pages"
    }
    if ((cacheStatus == WEB_SEARCH_CACHE_HIT || cacheStatus.contains("命中"))) {
        score += 4
        reasons += "Local cache hit"
    } else if ((cacheStatus == WEB_SEARCH_CACHE_NOT_USED || cacheStatus.contains("未使用"))) {
        reasons += "Cache not used in current cycle"
    }
    if (elapsedMs > 0L) {
        when {
            elapsedMs <= 2_500L -> score += 3
            elapsedMs >= 15_000L -> {
                score -= 10
                reasons += "It's a long search."
            }
        }
    }
    when {
        quality.score >= 78 -> score += 5
        quality.score < 48 -> score -= 12
    }
    if (warningSignals.isEmpty()) {
        reasons += "No provider or relevance warnings"
    } else {
        warningSignals.distinctBy { it.label }.forEach { signal ->
            score -= signal.penalty
            reasons += signal.label
        }
    }
    score = score.coerceIn(0, 100)
    val label = when {
        score >= 82 -> "Healthy"
        score >= 58 -> "Degraded"
        score >= 28 -> "Needs review"
        else -> "Failed"
    }
    return WebSearchHealthReport(
        score = score,
        label = label,
        reasons = reasons.distinct().take(8)
    )
}

// P7/S2: shared with WebSearchDiagnosticConversion.kt.
internal data class WebSearchHealthSignal(
    val label: String,
    val penalty: Int
)

// P7/S2: shared with WebSearchDiagnosticConversion.kt.
internal fun String.toWebSearchHealthSignal(): WebSearchHealthSignal? {
    val text = lowercase(Locale.ROOT)
    return when {
        "authentication failed" in this || "401" in text || "403" in text ->
            WebSearchHealthSignal("Rights of attorney or authority need to be checked.", 38)
        "404" in text || "endpoint path does not exist" in this ->
            WebSearchHealthSignal("Interface path needs to be checked", 34)
        "429" in text || "rate limit" in this ->
            WebSearchHealthSignal("Search service limit", 30)
        "500" in text || "502" in text || "503" in text || "504" in text || "server error" in this ->
            WebSearchHealthSignal("Search Service Unusual", 30)
        "unable to resolve host" in text || "unknown host" in text || "no address associated" in text ||
            "could not resolve" in this || "dns" in text || "vpn" in text || "proxy" in this ->
            WebSearchHealthSignal("Device network or DNS needs to be checked", 38)
        "timeout" in text || "timed out" in text || "timed out" in this ->
            WebSearchHealthSignal("Search request timed out", 28)
        "failed to connect" in text || "connection refused" in text || "could not connect" in this ->
            WebSearchHealthSignal("Search service connection failed", 32)
        "all providers failed" in this || "request failed" in this ->
            WebSearchHealthSignal("Search request failed", 42)
        "low relevance" in this || "weak relevance" in this || "relevance filtering" in this ->
            WebSearchHealthSignal("Inadequate source relevance, downgraded", 16)
        "empty results" in this || "no results" in this ->
            WebSearchHealthSignal("Search service returns empty result", 18)
        "older sources" in this ->
            WebSearchHealthSignal("Not retrieved enough recent information", 12)
        "Blocked for safety" in this || "restricted address" in this ->
            WebSearchHealthSignal("Direct reading of the page is securely intercepted.", 24)
        else -> null
    }
}

// P7/S7: shared with WebSearchProvider.kt.
internal fun List<WebSearchDocument>.toWebSearchQualityReport(): WebSearchQualityReport {
    if (isEmpty()) {
        return WebSearchQualityReport(
            score = 0,
            label = "No usable sources",
            reasons = listOf("No available source")
        )
    }
    val blockedCount = count { it.provider.isWebSearchSafetyBlock() }
    val usableDocuments = filterNot { it.provider.isWebSearchSafetyBlock() }
    if (usableDocuments.isEmpty()) {
        return WebSearchQualityReport(
            score = 8,
            label = "Low",
            reasons = listOf("Only security intercepts.", "No web-readable body")
        )
    }
    val sourceCount = usableDocuments.size
    val hostCount = usableDocuments
        .mapNotNull { it.url.toHttpUrlOrNull()?.host?.removePrefix("www.") }
        .distinct()
        .size
    val contentChars = usableDocuments.sumOf { it.content.length + it.snippet.length }
    val contentRichCount = usableDocuments.count { it.content.length >= 500 || it.snippet.length >= 180 }
    val trustedHostCount = usableDocuments.count { it.url.webSearchHost().isTrustedWebSearchHost() }
    val currentYear = Calendar.getInstance().get(Calendar.YEAR)
    val recentSourceCount = usableDocuments.count { document ->
        document.detectedWebSearchYear()?.let { year -> year >= currentYear - 1 } == true
    }
    var score = 20
    score += (sourceCount * 12).coerceAtMost(30)
    score += (hostCount * 10).coerceAtMost(24)
    score += (contentChars / 260).coerceAtMost(28)
    score += (contentRichCount * 6).coerceAtMost(18)
    score += (trustedHostCount * 6).coerceAtMost(18)
    score += (recentSourceCount * 4).coerceAtMost(12)
    if (blockedCount > 0) score -= 12
    score = score.coerceIn(0, 100)
    val label = when {
        score >= 78 -> "High"
        score >= 48 -> "Medium"
        else -> "Low"
    }
    val reasons = buildList {
        add("${sourceCount} as a Available Source")
        add("${hostCount} Independent site")
        add("About ${contentChars.coerceAtMost(99_999)} Character Information")
        if (contentRichCount > 0) add("${contentRichCount} ZELELE QUITED QUIET")
        if (trustedHostCount > 0) add("${trustedHostCount} as a credible first-hand/developer source")
        if (recentSourceCount > 0) add("${recentSourceCount} Zone Source of Recent Years")
        if (blockedCount > 0) add("${blockedCount} security intercept results")
    }
    return WebSearchQualityReport(score = score, label = label, reasons = reasons)
}


// P7/S7: shared with WebSearchProvider.kt.
internal fun JSONObject.toWebSearchDiagnosticHealthReport(): WebSearchHealthReport {
    val explicitLabel = optString("healthLabel")
    val explicitReasons = optJSONArray("healthReasons")?.toStringList().orEmpty()
    if (explicitLabel.isNotBlank()) {
        return WebSearchHealthReport(
            score = optInt("healthScore", 0).coerceIn(0, 100),
            label = explicitLabel,
            reasons = explicitReasons
        )
    }
    val success = optBoolean("success", false)
    val sourceCount = optInt("sourceCount", 0)
    val qualityScore = optInt("qualityScore", 0)
    val warnings = optJSONArray("warnings")?.toStringList().orEmpty()
    val cacheStatus = optString("cacheStatus")
    val warningSignals = warnings.mapNotNull { it.toWebSearchHealthSignal() }
    var score = if (success) 72 else 22
    val reasons = mutableListOf<String>()
    if (sourceCount > 0) {
        score += (sourceCount * 6).coerceAtMost(16)
        reasons += "Historical records: obtained ${sourceCount} Source"
    } else {
        score -= 18
        reasons += "Historical records: no available sources"
    }
    when {
        qualityScore >= 78 -> score += 8
        qualityScore in 48..77 -> score += 2
        qualityScore in 1..47 -> score -= 10
    }
    if ((cacheStatus == WEB_SEARCH_CACHE_HIT || cacheStatus.contains("命中"))) {
        reasons += "Historic record: short-cut machine cache"
    }
    warningSignals.distinctBy { it.label }.forEach { signal ->
        score -= signal.penalty
        reasons += signal.label
    }
    if (warningSignals.isEmpty()) reasons += "Historical record: No Provider or relevance warning found"
    score = score.coerceIn(0, 100)
    val label = when {
        score >= 82 -> "Healthy"
        score >= 58 -> "Degraded"
        score >= 28 -> "Needs review"
        else -> "Failed"
    }
    return WebSearchHealthReport(score = score, label = label, reasons = reasons.distinct().take(8))
}

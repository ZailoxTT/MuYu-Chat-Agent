package com.muyuchat.mca

import java.util.Locale

/**
 * Web-search plan decision operations (P7/S9), moved verbatim from WebSearchProvider.kt: query
 * cleanup helpers, trigger-reason construction and the plan decision predicates. Only
 * webSearchDecisionReasons had to change visibility (private->internal; the retained execute
 * path calls it); the rest keep their original visibility. Same-package resolution keeps every
 * caller and behavioral test call unchanged.
 */

// P7/S5: shared with WebSearchScoringOperations.kt.
internal fun String.containsSearchTerm(term: String): Boolean {
    if (term.isBlank()) return false
    if (!term.isAsciiAlphaNumericTerm() || term.length > 2) {
        return contains(term, ignoreCase = true)
    }
    return Regex("""(?<![a-z0-9])${Regex.escape(term)}(?![a-z0-9])""", RegexOption.IGNORE_CASE)
        .containsMatchIn(this)
}

private fun String.isAsciiAlphaNumericTerm(): Boolean =
    all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }

// P7/S5: shared with WebSearchScoringOperations.kt.
internal fun String.hasCjkCharacter(): Boolean =
    any { it in '\u4e00'..'\u9fff' }

// P7/S5: shared with WebSearchScoringOperations.kt.
internal fun String.isGenericSearchTerm(): Boolean =
    lowercase(Locale.ROOT).trim() in genericSearchTerms

// P7/S4: shared with WebSearchPlanBuilding.kt.
internal fun String.cleanSearchQuery(): String =
    normalizeWhitespace()
        .removeChineseSearchCommandPrefix()
        .removeSearchPrefixIgnoreCase("search for")
        .removeSearchPrefixIgnoreCase("search")
        .removeSearchPrefixIgnoreCase("web search")
        .removeSearchPrefixIgnoreCase("look up")
        .removeSearchPrefixIgnoreCase("find online")
        .removeSearchPrefixIgnoreCase("please search")
        .expandCompactSearchWords()
        .restoreKnownSearchNames()
        .removeSearchAnswerInstructionSuffix()
        .normalizeWhitespace()
        .take(220)
        .trim()

private fun String.removeChineseSearchCommandPrefix(): String {
    val prefixes = listOf(
        "麻烦帮我搜索一下",
        "麻烦帮我搜索",
        "麻烦搜索一下",
        "麻烦搜索",
        "请帮我搜索一下",
        "请帮我搜索",
        "帮我搜索一下",
        "帮我搜索",
        "请搜索一下",
        "请搜索",
        "搜索一下",
        "搜索",
        "请帮我查一下",
        "帮我查一下",
        "请查一下",
        "查一下",
        "帮我查",
        "请帮我找一下",
        "帮我找一下",
        "请找一下",
        "找一下",
        "请帮我检索一下",
        "帮我检索一下",
        "请检索一下",
        "检索一下",
        "查找一下",
        "查询一下",
        "上网查一下",
        "网上查一下",
        "联网查一下",
        "联网搜索一下",
        "联网检索一下",
        "上网查",
        "网上查",
        "联网查",
        "联网搜索",
        "联网检索",
        "检索",
        "查找",
        "查询"
    )
    val trimmed = trimStart()
    val prefix = prefixes.firstOrNull { trimmed.startsWith(it, ignoreCase = true) } ?: return this
    return trimmed.drop(prefix.length).trimStart(' ', ':', '：', '-', '，', ',', '。', '.', '、')
}

private fun String.removeSearchPrefixIgnoreCase(prefix: String): String =
    if (startsWith(prefix, ignoreCase = true)) {
        drop(prefix.length).trimStart(' ', ':', '：', '-', '，', ',', '。', '.')
    } else {
        this
    }

private fun String.removeSearchAnswerInstructionSuffix(): String {
    var result = trim()
    val suffixPatterns = listOf(
        Regex("""[，,、；;。.\s]*(并)?(给我)?(附上|列出|标注)?(来源|引用|参考来源)$"""),
        Regex("""[，,、；;。.\s]*(并)?(给我)?(带上|附上|列出)(来源|引用|参考来源)$"""),
        Regex("""[，,、；;。.\s]*(要求|要)?(有|带)?(来源|引用|参考来源)$"""),
        Regex("""[，,、；;。.\s]*(用)?中文(回答|总结|说明)?$"""),
        Regex("""[，,、；;。.\s]*(回答|总结|说明|解释)(一下)?$"""),
        Regex("""[，,、；;。.\s]*(给我看看|告诉我)$""")
    )
    var changed: Boolean
    do {
        changed = false
        suffixPatterns.forEach { pattern ->
            val next = pattern.replace(result, "").trim()
            if (next != result && next.length >= 2) {
                result = next
                changed = true
            }
        }
    } while (changed)
    return result
}

fun WebSearchPlan.shouldUseWebSearchAutomatically(mode: WebSearchTriggerMode): Boolean =
    when (mode) {
        WebSearchTriggerMode.MANUAL -> false
        WebSearchTriggerMode.ALWAYS -> displayQuery.isNotBlank()
        WebSearchTriggerMode.SMART -> {
            if (userQuestion.isDeviceClockOnlyQuestion() && !explicitSearchRequested && directUrls.isEmpty()) {
                false
            } else {
                directUrls.isNotEmpty() ||
                    explicitSearchRequested ||
                    queries.size > 1 ||
                    userQuestion.hasSmartSearchHint()
            }
        }
    }

// P7/S4: shared with WebSearchPlanBuilding.kt.
internal fun buildWebSearchTriggerReasons(
    question: String,
    directUrls: List<String>,
    explicitSearchRequested: Boolean,
    queries: List<String>
): List<String> =
    buildList {
        if (directUrls.isNotEmpty()) add("Organisation ${directUrls.size} Web links")
        if (explicitSearchRequested) add("Clear user requirement for search/networking")
        if (question.isDeviceClockOnlyQuestion()) {
            add("Ask only the current date, time or time zone of the device and do not need to be connected")
        } else if (question.containsAnySearchHint(freshnessSearchHints)) {
            add("Include real-time or up-to-date messages")
        }
        if (question.containsAnySearchHint(officialSearchHints)) add("Include network, document, interface or download type threads")
        if (question.containsAnySearchHint(comparisonSearchHints)) add("Include contrasting, recommending or selecting categories")
        if (question.containsAnySearchHint(factualSearchHints)) add("Include fact-state type query threads")
        if (queries.size > 1) add("_Other Organiser ${queries.size} Group Search Words")
        if (isEmpty() && question.isNotBlank()) add("Normal problem. Unfailed intel.")
    }

// P7/S9: shared with WebSearchProvider.kt.
internal fun WebSearchPlan.webSearchDecisionReasons(
    config: WebSearchConfig,
    oneShotEnabled: Boolean,
    assistantWebSearchEnabled: Boolean
): List<String> =
    buildList {
        if (oneShotEnabled) add("This wheel is manually connected.")
        if (assistantWebSearchEnabled) add("The current assistant defaults to open the network")
        when (config.triggerMode) {
            WebSearchTriggerMode.ALWAYS -> add("The trigger is always connected.")
            WebSearchTriggerMode.SMART -> add("The trigger is smart judgment.")
            WebSearchTriggerMode.MANUAL -> if (!oneShotEnabled && !assistantWebSearchEnabled) add("Trigger by manual")
        }
        addAll(triggerReasons)
        if (config.configured) {
            add("Search services configured: ${config.providerLabel}")
        } else if (config.canReadDirectUrls && directUrls.isNotEmpty()) {
            add("No search service configured, web links read only")
        }
    }.distinct()

// P7/S4: shared with WebSearchPlanBuilding.kt.
internal fun String.hasExplicitSearchIntent(): Boolean {
    val text = lowercase(Locale.ROOT)
    return explicitSearchHints.any { text.contains(it.lowercase(Locale.ROOT)) }
}

private fun String.hasSmartSearchHint(): Boolean {
    if (isDeviceClockOnlyQuestion()) return false
    val text = lowercase(Locale.ROOT)
    return (freshnessSearchHints + officialSearchHints + comparisonSearchHints + researchSearchHints + factualSearchHints)
        .any { text.contains(it.lowercase(Locale.ROOT)) }
}

internal fun String.isDeviceClockOnlyQuestion(): Boolean {
    val normalized = lowercase(Locale.ROOT)
        .replace(Regex("[\\s，,。.!！?？；;：:、]+"), "")
        .trim()
    if (normalized.isBlank()) return false
    if (DEVICE_CLOCK_EXTERNAL_FACT_HINTS.any(normalized::contains)) return false
    return DEVICE_CLOCK_ONLY_PATTERNS.any { pattern -> pattern.matches(normalized) }
}

// P7/S4: shared with WebSearchPlanBuilding.kt.
internal fun String.containsAnySearchHint(hints: List<String>): Boolean {
    val text = lowercase(Locale.ROOT)
    return hints.any { text.contains(it.lowercase(Locale.ROOT)) }
}

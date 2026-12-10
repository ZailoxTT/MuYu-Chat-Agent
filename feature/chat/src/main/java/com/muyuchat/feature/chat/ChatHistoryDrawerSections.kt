package com.muyuchat.feature.chat

import androidx.compose.foundation.lazy.items
import java.util.Calendar

internal data class HistorySection(
    val title: String,
    val items: List<ChatHistoryItem>
)

internal fun filterHistoryItems(
    items: List<ChatHistoryItem>,
    query: String
): List<ChatHistoryItem> {
    val keyword = query.trim()
    return if (keyword.isBlank()) {
        items
    } else {
        items.filter { item ->
            item.title.contains(keyword, ignoreCase = true) ||
                item.displayName.contains(keyword, ignoreCase = true) ||
                item.summary.contains(keyword, ignoreCase = true) ||
                item.updatedAtText.contains(keyword, ignoreCase = true)
        }
    }
}

internal fun historySections(items: List<ChatHistoryItem>, query: String): List<HistorySection> {
    if (query.trim().isNotEmpty()) {
        return listOf(HistorySection("Search Results", items))
    }
    val order = listOf("Pin", "Today", "Yesterday", "7 days", "Even earlier")
    return items
        .groupBy { historySectionTitle(it) }
        .map { (title, sectionItems) -> HistorySection(title, sectionItems) }
        .sortedBy { section -> order.indexOf(section.title).let { if (it < 0) Int.MAX_VALUE else it } }
}

private fun historySectionTitle(item: ChatHistoryItem): String {
    if (item.pinned) return "Pin"
    val now = Calendar.getInstance()
    val updated = Calendar.getInstance().apply { timeInMillis = item.updatedAtMillis }
    if (sameDay(now, updated)) return "Today"

    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    if (sameDay(yesterday, updated)) return "Yesterday"

    val sevenDaysAgo = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -7) }
    return if (updated.after(sevenDaysAgo)) "7 days" else "Even earlier"
}

private fun sameDay(a: Calendar, b: Calendar): Boolean =
    a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
        a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)

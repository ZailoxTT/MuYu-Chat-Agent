package com.muyuchat.feature.chat
import com.muyuchat.core.designsystem.McaButton
import com.muyuchat.core.designsystem.McaButtonStyle
import com.muyuchat.core.designsystem.McaIcons

import android.content.ClipData
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import com.muyuchat.core.designsystem.McaIconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muyuchat.core.engine.ChatSourceReference
import com.muyuchat.core.engine.ChatWebSearchTrace
import com.muyuchat.core.designsystem.rememberMcaNotify
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.muyuchat.core.designsystem.McaIconSize

// P9/S7：从 ChatChromeScreens.kt 等值移出的 Web 搜索追踪/来源展示簇。
// 原样逐字迁移，未做行为改动；跨区复用的私有 UI/文案/颜色助手按协议提升为 internal。
@Composable
// P9/S7: private→internal（跨文件被 ChatChromeScreens 复合区引用的 UI 助手）
internal fun WebSearchTraceSection(
    title: String,
    values: List<String>,
    error: Boolean = false
) {
    if (values.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.labelSmall,
            color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold
        )
        values.forEach { value ->
            Text(
                "• $value",
                style = MaterialTheme.typography.labelSmall.copy(lineHeight = 17.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
// P9/S7: private→internal（跨文件被 ChatChromeScreens 复合区引用的 UI 助手）
internal fun ChatWebSearchTrace.webSearchTraceColor(): Color =
    when {
        running -> McaPrimaryBlue
        success && qualityScore >= 72 -> McaPrimaryBlue
        success -> Color(0xFF0F9D58)
        warnings.isNotEmpty() || conflictWarnings.isNotEmpty() -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

// P9/S7: private→internal（跨文件被 ChatChromeScreens 复合区引用的 UI 助手）
internal fun ChatWebSearchTrace.summaryLine(): String {
    val targetCount = (searchedQueries.size + directUrls.size).coerceAtLeast(sourceCount)
    return buildList {
        if (providerLabel.isNotBlank()) add(providerLabel)
        if (targetCount > 0) add(if (running) "Planned ${targetCount} Goal" else "${targetCount} Goal")
        if (sourceCount > 0) add("${sourceCount} Source")
        if (elapsedMs > 0) add(formatWebSearchElapsed(elapsedMs))
        if (qualityLabel.isNotBlank()) add("Quality $qualityLabel ${qualityScore}/100")
        if (researchConfidenceLabel.isNotBlank()) add("Confidence $researchConfidenceLabel ${researchConfidenceScore}/100")
    }.ifEmpty {
        listOf(message.ifBlank { query.ifBlank { "Web search activity recorded for this turn" } })
    }.joinToString(" · ")
}

private fun formatWebSearchElapsed(elapsedMs: Long): String =
    if (elapsedMs >= 1000L) {
        "${"%.1f".format(elapsedMs / 1000.0)}s"
    } else {
        "${elapsedMs}ms"
    }

@Composable
// P9/S7: private→internal（跨文件被 ChatChromeScreens 复合区引用的 UI 助手）
internal fun WebSearchSourceDetailCard(
    source: ChatSourceReference,
    onOpen: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val notify = rememberMcaNotify()
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.12f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    color = source.webSearchTrustColor().copy(alpha = 0.14f),
                    shape = CircleShape
                ) {
                    Text(
                        source.displayTrustLabel(),
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = source.webSearchTrustColor(),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    source.displayHostLabel(),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                McaIconButton(
                    contentDescription = "Collection Source Details",
                    onClick = onClose,
                    modifier = Modifier.size(48.dp),
                    glyphSize = McaIconSize.Xs
                ) {
                    Icon(
                        McaIcons.Close,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                source.title.ifBlank { source.url },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            val reason = source.displayTrustReason()
            if (reason.isNotBlank() || source.provider.isNotBlank()) {
                Text(
                    listOf(source.provider, reason)
                        .filter { it.isNotBlank() }
                        .distinct()
                        .joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (source.snippet.isNotBlank()) {
                Text(
                    source.snippet,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                source.url,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                McaButton(style = McaButtonStyle.Text,
                    onClick = {
                        scope.launch {
                            clipboard.setClipEntry(
                                ClipEntry(ClipData.newPlainText("MCA Source Link", source.url))
                            )
                            notify("Copyed Source Link")
                        }
                    }
                ) {
                    Text("Copy Link")
                }
                McaButton(style = McaButtonStyle.Primary,onClick = onOpen) {
                    Text("Apply Open")
                }
            }
        }
    }
}

// P9/S7: private→internal（跨文件被 ChatChromeScreens 复合区引用的 UI 助手）
internal fun List<ChatSourceReference>.webSearchSourceSummaryLabel(): String {
    if (isEmpty()) return "Networking sources"
    val summary = map { it.displayTrustLabel() }
        .filter { it.isNotBlank() }
        .groupingBy { it }
        .eachCount()
        .entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .take(2)
        .joinToString(" · ") { "${it.key} ${it.value}" }
    return buildString {
        append("Networking sources")
        append(" · ")
        append(size)
        append(" One")
        if (summary.isNotBlank()) {
            append(" · ")
            append(summary)
        }
    }
}

// P9/S7: private→internal（跨文件被 ChatChromeScreens 复合区引用的 UI 助手）
internal fun ChatSourceReference.displayHostLabel(): String =
    hostLabel.ifBlank {
        runCatching { Uri.parse(url).host?.removePrefix("www.").orEmpty() }
            .getOrDefault("")
            .ifBlank { url.removePrefix("https://").removePrefix("http://").substringBefore("/") }
    }

// P9/S7: private→internal（跨文件被 ChatChromeScreens 复合区引用的 UI 助手）
internal fun ChatSourceReference.displayTrustLabel(): String =
    when (trustLabel) {
        "官方/一手" -> "Official or primary source"
        "开发者文档" -> "Developer docs"
        "模型社区" -> "Model community"
        "代码仓库" -> "Code repository"
        "学术论文" -> "Research paper"
        "社区讨论" -> "Community discussion"
        "媒体报道" -> "Media coverage"
        "安全拦截" -> "Blocked for safety"
        "普通网页" -> "Web page"
        else -> trustLabel
    }.ifBlank {
        val host = displayHostLabel().lowercase()
        when {
            provider == "Blocked for safety" || provider == "安全拦截" -> "Blocked for safety"
            host == "github.com" || host.endsWith(".github.com") -> "Code repository"
            host == "huggingface.co" || host == "modelscope.cn" -> "Model community"
            host == "arxiv.org" || host.endsWith(".arxiv.org") -> "Research paper"
            host.contains("docs") || url.contains("/docs", ignoreCase = true) || url.contains("/developer", ignoreCase = true) -> "Developer docs"
            host.contains("reddit") || host.contains("stackoverflow") || host.contains("zhihu") -> "Community discussion"
            else -> "Web page"
        }
    }

// P9/S7: private→internal（跨文件被 ChatChromeScreens 复合区引用的 UI 助手）
internal fun ChatSourceReference.displayTrustReason(): String =
    trustReason.ifBlank {
        when (displayTrustLabel()) {
            "Blocked for safety" -> "Limited Address Not Read"
            "Code repository" -> "Developer repository"
            "Model community" -> "Model hosting and download sites"
            "Research paper" -> "Source of papers or pre-prints"
            "Developer docs" -> "Document, guide or developer information"
            "Community discussion" -> "Forums, questions and answers or social discussions"
            else -> ""
        }
    }

@Composable
// P9/S7: private→internal（跨文件被 ChatChromeScreens 复合区引用的 UI 助手）
internal fun ChatSourceReference.webSearchTrustColor(): Color =
    when (displayTrustLabel()) {
        "Official or primary source", "Developer docs", "Model community", "Code repository" -> McaPrimaryBlue
        "Research paper" -> Color(0xFF5E6AD2)
        "Community discussion", "Media coverage" -> Color(0xFF0F9D58)
        "Blocked for safety" -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

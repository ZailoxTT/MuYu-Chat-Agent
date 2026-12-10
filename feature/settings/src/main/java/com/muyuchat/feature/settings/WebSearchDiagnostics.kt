package com.muyuchat.feature.settings

import com.muyuchat.core.designsystem.*

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.muyuchat.core.designsystem.mcaPressScale
import kotlinx.coroutines.launch
import java.net.URI

@Composable
internal fun WebSearchTestStatusPanel(
    statusMessage: String?,
    latestDiagnostic: WebSearchDiagnosticUiItem?,
    configured: Boolean,
    busy: Boolean
) {
    val context = LocalContext.current
    val message = statusMessage
        ?: latestDiagnostic?.message
        ?: if (configured) {
            "The current configuration can be used for chat pages and assistant default network search."
        } else {
            "Start with a pre-screening network; if you need a keyword search, configure the real search source."
        }
    // W9-1: status-keyword scanning is mapped once per status/diagnostic value instead of on every
    // recomposition of the settings page.
    val needsAttention = remember(statusMessage, latestDiagnostic?.message, latestDiagnostic?.success, configured) {
        (message.contains("失败") || message.contains("failed", ignoreCase = true)) ||
            (message.contains("未通过") || message.contains("did not pass", ignoreCase = true)) ||
            (message.contains("需检查") || message.contains("needs review", ignoreCase = true)) ||
            (message.contains("请先") || message.contains("first", ignoreCase = true)) ||
            latestDiagnostic?.success == false
    }
    val accent = if (needsAttention) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(accent.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (busy) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.size(6.dp))
            }
            Text("Current Test Results", fontWeight = FontWeight.Bold, color = accent)
        }
        Text(
            message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        if (latestDiagnostic != null) {
            Text(
                "${latestDiagnostic.providerLabel} · ${if (latestDiagnostic.success) "Completed" else "Incomplete"} · ${latestDiagnostic.sourceCount} sources · ${latestDiagnostic.elapsedMs} ms · ${latestDiagnostic.createdAtText}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (latestDiagnostic.query.isNotBlank()) {
                Text(
                    "Question: ${latestDiagnostic.query}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (message.shouldShowWebSearchNetworkTroubleshootingActions()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                McaButton(style = McaButtonStyle.Text,
                    onClick = { context.openMcaNetworkSettings() },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Open Network Settings")
                }
                McaButton(style = McaButtonStyle.Text,
                    onClick = { context.openMcaAppSettings() },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Application of networking privileges")
                }
            }
        }
    }
}

@Composable
internal fun BackupProviderEditor(
    title: String,
    enabled: Boolean,
    provider: String,
    endpoint: String,
    apiKey: String,
    providerItems: List<Pair<String, String>>,
    onEnabledChange: (Boolean) -> Unit,
    onProviderChange: (String) -> Unit,
    onEndpointChange: (String) -> Unit,
    onApiKeyChange: (String) -> Unit
) {
    val endpointPlaceholder = when (provider) {
        "SEARXNG" -> "https://your-searxng.example"
        "BRAVE" -> "https://api.search.brave.com/res/v1/web/search"
        "TAVILY" -> "https://api.tavily.com/search"
        "JINA" -> "https://s.jina.ai"
        else -> "https://your-search-api.example/search"
    }
    val needsApiKey = provider == "BRAVE" || provider == "TAVILY" || provider == "JINA"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(title, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Spacer(Modifier.width(12.dp))
                McaSwitch(checked = enabled, onCheckedChange = onEnabledChange, contentDescription = title)
            }
            Text(
                if (enabled) "We've joined the fail-safe link" else "Do not launch request on close",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (enabled) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                providerItems.forEach { item ->
                    McaChip(
                        selected = provider == item.first,
                        onClick = { onProviderChange(item.first) },
                        label = { Text(item.second) }
                    )
                }
            }
            OutlinedTextField(
                value = endpoint,
                onValueChange = onEndpointChange,
                label = { Text("Interface Address") },
                placeholder = { Text(endpointPlaceholder) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = apiKey,
                onValueChange = onApiKeyChange,
                label = { Text(if (needsApiKey) "API Key" else "API Key (optional)") },
                placeholder = { Text(if (needsApiKey) "Paste server Key" else "When Custom Interface Requires Validation") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
internal fun WebSearchDiagnosticCard(
    item: WebSearchDiagnosticUiItem,
    onOpenWebPage: (String) -> Unit = {}
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    // W9-1: filter/scan the diagnostic evidence once per item value. These lists are derived from
    // strings and were rebuilt on every recomposition of the settings surface.
    val citationChecks = remember(item) { item.closedLoopChecks.filter { (it.startsWith("引用审计") || it.startsWith("Citation audit", ignoreCase = true)) } }
    val closedLoopChecks = remember(item) { item.closedLoopChecks.filterNot { (it.startsWith("引用审计") || it.startsWith("Citation audit", ignoreCase = true)) } }
    val troubleshootingAdvice = remember(item) { item.webSearchTroubleshootingAdvice() }
    val citationWarning = remember(item) { item.warnings.any { (it.contains("引用") || it.contains("citation", ignoreCase = true)) } }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(if (item.success) "Retrieval success" else "Retrieval not completed", fontWeight = FontWeight.Bold)
                    Text(
                        "${item.providerLabel} · ${item.triggerModeLabel} · ${item.createdAtText}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    "${item.sourceCount} Source",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            DiagnosticMetricRow(
                values = buildList {
                    add("Time-consuming ${item.elapsedMs}ms")
                    if (item.healthLabel.isNotBlank()) add("Health ${item.healthLabel} ${item.healthScore}/100")
                    if (item.qualityLabel.isNotBlank()) add("Quality ${item.qualityLabel} ${item.qualityScore}/100")
                    if (item.cacheStatus.isNotBlank()) add(item.cacheStatus)
                }
            )
            DiagnosticEvidenceSection(
                title = "Problem",
                values = listOf(item.query.ifBlank { "The issue of space" }, item.message)
            )
            DiagnosticEvidenceSection(
                title = "Trigger",
                values = item.triggerReasons.take(5),
                emptyText = "There's no automatic connection"
            )
            DiagnosticEvidenceSection(
                title = "Search",
                values = buildList {
                    if (item.searchedQueries.isNotEmpty()) {
                        add("Retrieving words: ${item.searchedQueries.joinToString(" / ")}")
                    }
                    if (item.directUrls.isNotEmpty()) {
                        add("Web site: ${item.directUrls.joinToString(" / ")}")
                    }
                    if (item.warnings.isNotEmpty()) {
                        addAll(item.warnings.take(4).map { "Warning: $it" })
                    }
                },
                error = item.warnings.isNotEmpty(),
                emptyText = "Keyword retrieval not executed"
            )
            DiagnosticEvidenceSection(
                title = "Retrieving health",
                values = buildList {
                    if (item.healthLabel.isNotBlank()) add("${item.healthLabel} · ${item.healthScore}/100")
                    addAll(item.healthReasons.take(6))
                },
                error = item.healthLabel in setOf("Needs review", "Failed", "需检查", "失败"),
                emptyText = "There is no health assessment"
            )
            if (troubleshootingAdvice.isNotEmpty()) {
                DiagnosticEvidenceSection(
                    title = "Treatment of recommendations",
                    values = troubleshootingAdvice,
                    error = item.healthLabel in setOf("Needs review", "Failed", "需检查", "失败") || item.warnings.isNotEmpty()
                )
            }
            DiagnosticEvidenceSection(
                title = "Source quality",
                values = buildList {
                    if (item.qualityLabel.isNotBlank()) add("${item.qualityLabel} · ${item.qualityScore}/100")
                    addAll(item.sourceTrustSummary.take(4))
                    addAll(item.qualityReasons.take(5))
                },
                emptyText = "No source to assess"
            )
            DiagnosticEvidenceSection(
                title = "Research synthesis",
                values = buildList {
                    if (item.researchConfidenceLabel.isNotBlank()) {
                        add("Confidence ${item.researchConfidenceLabel} · ${item.researchConfidenceScore}/100")
                    }
                    addAll(item.researchEvidenceGroups.take(5))
                    addAll(item.researchConflictWarnings.take(4).map { "Uncertainty: $it" })
                    addAll(item.researchSynthesisGuidance.take(3).map { "Recommendations: $it" })
                },
                error = item.researchConflictWarnings.isNotEmpty(),
                emptyText = "There is no comprehensive assessment of the study"
            )
            if (closedLoopChecks.isNotEmpty()) {
                DiagnosticEvidenceSection(
                    title = "Closed circle",
                    values = closedLoopChecks.take(5)
                )
            }
            if (citationChecks.isNotEmpty()) {
                DiagnosticEvidenceSection(
                    title = "Citation audit",
                    values = citationChecks.take(4),
                    error = citationWarning
                )
            }
            if (item.topSources.isNotEmpty()) {
                HorizontalDivider()
                item.topSources.forEach { source ->
                    DiagnosticSourceRow(
                        source = source,
                        onOpenWebPage = onOpenWebPage
                    )
                }
            }
            McaButton(style = McaButtonStyle.Text,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    scope.launch {
                        clipboard.setClipEntry(
                            ClipEntry(
                                ClipData.newPlainText(
                                    "MCA web search diagnostics",
                                    item.toEvidenceText()
                                )
                            )
                        )
                    }
                }
            ) {
                Icon(McaIcons.ContentCopy, contentDescription = null)
                Text("Copy Diagnostics", modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
private fun DiagnosticMetricRow(values: List<String>) {
    if (values.isEmpty()) return
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        values.forEach { value ->
            Text(
                value,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun DiagnosticEvidenceSection(
    title: String,
    values: List<String>,
    emptyText: String = "",
    error: Boolean = false
) {
    val visibleValues = values.filter { it.isNotBlank() }
    if (visibleValues.isEmpty() && emptyText.isBlank()) return
    val textColor = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f), RoundedCornerShape(8.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        if (visibleValues.isEmpty()) {
            Text(emptyText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            visibleValues.forEach { value ->
                Text(value, style = MaterialTheme.typography.bodySmall, color = textColor)
            }
        }
    }
}

internal fun String.shouldShowWebSearchNetworkTroubleshootingActions(): Boolean {
    val text = trim()
    if (text.isBlank()) return false
    if (!text.startsWith("网络预检需检查") &&
        !text.startsWith("Network precheck needs review", ignoreCase = true)
    ) return false
    val networkHints = listOf(
        "没有活动网络",
        "WLAN",
        "移动数据",
        "Wi-Fi",
        "公网",
        "DNS",
        "VPN",
        "私人 DNS",
        "代理",
        "网络受限",
        "未登录 Wi-Fi",
        "系统尚未验证",
        "安全中心",
        "省电策略",
        "no active network",
        "mobile data",
        "internet access",
        "private DNS",
        "proxy",
        "restricted network",
        "system has not verified",
        "security center",
        "battery saver"
    )
    return networkHints.any { text.contains(it, ignoreCase = true) }
}

internal fun WebSearchDiagnosticUiItem.webSearchTroubleshootingAdvice(): List<String> {
    val text = buildString {
        appendLine(providerLabel)
        appendLine(message)
        warnings.forEach { appendLine(it) }
        healthReasons.forEach { appendLine(it) }
        qualityReasons.forEach { appendLine(it) }
    }
    val lower = text.lowercase()
    return buildList {
        if ((providerLabel.contains("公开 JSON 自检源") || providerLabel.contains("public JSON self-check source", ignoreCase = true)) || (text.contains("不是通用搜索服务") || text.contains("not a general search service", ignoreCase = true)) || (text.contains("公开 JSON") || text.contains("public JSON", ignoreCase = true))) {
            add("The protocol is currently a self-censorship source and can only verify the request, JSON resolution, context injection and source card; for official searches, switch to the self-constructed SearxNG, Brave, Tavily, Jina or a credible custom JSON.")
        }
        if ("401" in lower || "403" in lower || ("鉴权失败" in text || "authentication failed" in lower) || ("鉴权或权限" in text || "authentication or permission" in lower)) {
            add("Recopy API Key to confirm that account numbers have been opened for corresponding search interfaces and lines; Bravo uses X-Subscription-Token, Tavily/ Jina for Bearer Key.")
        }
        if ("404" in lower || ("路径不存在" in text || "path not found" in lower) || ("接口路径" in text || "endpoint path" in lower)) {
            add(providerLabel.webSearchEndpointAdvice())
        }
        if ("429" in lower || ("限流" in text || "rate limit" in lower)) {
            add("The current search service is restricted and it is recommended that it be retried, reduced the number of results, configured the alternative search source, or replaced with a self-built SearxNG / Pay Key.")
        }
        if ("400" in lower || ("请求参数" in text || "request parameters" in lower)) {
            add("Checks whether the protocol type matches the Base URL; the self-built gateway can use /search?q={query}&limit={max_results} such URL templates to return common JSON structures such as results/items/data/hits/organic_results.")
        }
        if ("500" in lower || "502" in lower || "503" in lower || "504" in lower || ("服务端异常" in text || "server error" in lower)) {
            add("The search service end is temporarily abnormal, either by switching the backup source or by retrying it at a later stage; the self-build service is checked for logs and inverse status.")
        }
        if (
            "unknown host" in lower || "unable to resolve host" in lower || "no address associated" in lower ||
            ("无法解析" in text || "unable to resolve" in lower) || "dns" in lower || "vpn" in lower || ("代理" in text || "proxy" in lower)
        ) {
            add("Open any public web page first with a mobile browser; check the application connection access, Wi-Fi login page, private DNS, VPN, proxy and system security centres when it still fails.")
        }
        if ("timeout" in lower || "timed out" in lower || "超时" in text) {
            add("Requests for overtime usually come from mobile network fluctuations, congestion of public cases or slow-capturing of the text; they can be closed down to capture the main text of the web page, reduce the number of results or switch to a more stable search source.")
        }
        if (("空结果" in text || "empty results" in lower) || ("无结果" in text || "no results" in lower) || ("没有可用来源" in text || "no usable sources" in lower)) {
            add("Use more explicit keywords to add qualifier such as official network/document/ evaluation; if public SearxNG returns empty results, build or switch Brave/ Tavily/ Jina.")
        }
        if (("低相关" in text || "low relevance" in lower) || ("相关性较弱" in text || "weak relevance" in lower) || ("相关性过滤" in text || "relevance filter" in lower)) {
            add("When the source is not relevant enough, try to change the issue to a specific product name, version number, interface name or wrong code, and start the research mode if necessary.")
        }
        if (("安全拦截" in text || "blocked for safety" in lower) || ("受限地址" in text || "restricted address" in lower)) {
            add("MCA defaults not to read localhost, local area network (LAN), link local and reserved addresses, which is a security policy to prevent the page from being read by mistake.")
        }
    }.distinct().take(5)
}

private fun String.webSearchEndpointAdvice(): String =
    when {
        contains("Brave", ignoreCase = true) ->
            "Brave General Search recommends full Web Search API path https://api.search.brave.com/res/v1/web/search; MCA automatically completes the webSearch, AI grounding/RAG manually fills /res/v1/llm/content when filling in the official root address https://api.search.brave.com. Do not fill in the console or chat model interface."
        contains("Tavily", ignoreCase = true) ->
            "Tavily recommends https://api.tavily.com/search; MCA automatically completes/search when filling in the official root address https://api.tavily.com and calls with POST JSON."
        contains("Jina", ignoreCase = true) ->
            "JinaSearch recommends to fill in https://s.jina.ai; Jina Reader is used only to enhance the text of the web page and does not fill in the search service."
        contains("SearxNG", ignoreCase = true) ->
            "SearxNG usually fills out the root of the example, and the MCA automatically accesses /search?format=json; if the example is disabled, replace the credible example or build itself."
        else ->
            "Checks whether Base URL and protocol paths are search interfaces and does not fill out chat model interfaces, console pages or web addresses in the Networking Search Service."
    }

internal data class WebSearchProviderSetupGuidance(
    val title: String,
    val primary: String,
    val secondary: String
)

internal fun webSearchProviderSetupGuidance(
    provider: String,
    endpoint: String,
    apiKey: String,
    publicCheck: Boolean
): WebSearchProviderSetupGuidance {
    if (publicCheck) {
        return WebSearchProviderSetupGuidance(
            title = "Current provider advice",
            primary = "Open JSON Self-inspection Source only for authentication links",
            secondary = "It can prove that App can initiate requests, analyze JSON, generate context and source cards, but with limited coverage, not a web-wide search service. The official search should be switched to the self-built SearxNG, Brave, Tavily, Jina or a trusted custom JSON."
        )
    }
    val endpointText = endpoint.trim()
    val path = runCatching { URI(endpointText).path.orEmpty().trimEnd('/') }.getOrDefault("")
    val host = runCatching { URI(endpointText).host.orEmpty() }.getOrDefault("")
    val keyHint = if (apiKey.isBlank()) "API Key is currently not filled in." else "API Key filled in."
    return when (provider) {
        "SEARXNG" -> WebSearchProviderSetupGuidance(
            title = "Current provider advice",
            primary = "SearxNG fit for self-build or credible examples",
            secondary = "You can fill out the root of the example, and MCA will automatically request /search?format=json. Public examples are often restricted or closed to JSON, and the product will be built using recommended self-building, and, if necessary, a backup search source with Key is configured."
        )
        "BRAVE" -> WebSearchProviderSetupGuidance(
            title = "Current provider advice",
            primary = when {
                path == "/res/v1/web/search" -> "Bravo WebSearch is on the right path"
                path == "/res/v1/llm/context" -> "Bravo LLMContext is the correct path"
                host.equals("api.search.brave.com", ignoreCase = true) && path.isBlank() ->
                    "The Brave official root address will automatically be completed as the full WebSearch API path"
                else -> "Brave needs a Search API path"
            },
            secondary = "General search recommendations: https://api.search.brave.com/res/v1/web/search; MCA is automatically completed at https://api.search.brave.com. AI grounding/ RAG can be filled in: https://api.search.brave.com/res/v1/llm/context. MCA will send Key using X-Subscription-Token. $keyHint If you use a self-constructing agent and return JSON compatible, you can also change to \"Customized\"."
        )
        "TAVILY" -> WebSearchProviderSetupGuidance(
            title = "Current provider advice",
            primary = when {
                path.endsWith("/search") -> "TavilySearch is the correct path"
                host.equals("api.tavily.com", ignoreCase = true) && path.isBlank() ->
                    "Tavily official root address automatically completes /search"
                else -> "Tavily should fill out the Search API address"
            },
            secondary = "Recommended address: https://api.tavily.com/search; MCA automatically completes/search when filling https://api.tavily.com directly. MCA calls with POST JSON + Authorization: Bearer Key and can switch to basic/advanced depth by \"capturing the web body\". $keyHint"
        )
        "JINA" -> WebSearchProviderSetupGuidance(
            title = "Current provider advice",
            primary = if (host.equals("s.jina.ai", ignoreCase = true)) {
                "Jina Search Address Correct"
            } else {
                "JinaSearch recommends s.jina.ai"
            },
            secondary = "Recommended address: https://s.jina.ai. MCA will ask for a search using Bearer Key; when the body of the normal web page is not available, the Jina Reader enhances the summary. $keyHint"
        )
        else -> WebSearchProviderSetupGuidance(
            title = "Current provider advice",
            primary = "Custom JSON for self-built search gateways",
            secondary = "MCA supports the {query}/{max_results} URL template, and will also try q/query/max_results parameters, and interpret common structures such as results, posts, data, Hits, ororganic_results. Make sure that the return entry contains url/link/href and title/ snippet, APIKey will only be sent as Bearer."
        )
    }
}

private fun Context.openMcaNetworkSettings() {
    startFirstAvailable(
        Intent(AndroidSettings.ACTION_WIRELESS_SETTINGS),
        Intent(AndroidSettings.ACTION_WIFI_SETTINGS),
        Intent(AndroidSettings.ACTION_SETTINGS)
    )
}

private fun Context.openMcaAppSettings() {
    startFirstAvailable(
        Intent(
            AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null)
        ),
        Intent(AndroidSettings.ACTION_APPLICATION_SETTINGS),
        Intent(AndroidSettings.ACTION_SETTINGS)
    )
}

private fun Context.startFirstAvailable(vararg intents: Intent) {
    val target = intents.firstOrNull { intent ->
        intent.resolveActivity(packageManager) != null
    } ?: intents.lastOrNull() ?: return
    startActivity(target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/**
 * One clickable source card. The press scale reads the same interaction source the click uses, so
 * the feedback stays draw-phase and adds no layout geometry.
 */
@Composable
private fun DiagnosticSourceRow(
    source: WebSearchDiagnosticSourceUiItem,
    onOpenWebPage: (String) -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f), RoundedCornerShape(8.dp))
            // Bounded ripple + button role: same interaction source already drives the press scale.
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true)
            ) {
                onOpenWebPage(source.url)
            }
            .semantics { role = Role.Button }
            .mcaPressScale(interactionSource)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            listOf(source.trustLabel, source.hostLabel)
                .filter { it.isNotBlank() }
                .joinToString(" · "),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            source.title,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            source.url.removePrefix("https://").removePrefix("http://"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            "Tap to view in application",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary
        )
        if (source.provider.isNotBlank()) {
            Text(
                source.provider,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        if (source.snippet.isNotBlank()) {
            Text(
                source.snippet,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

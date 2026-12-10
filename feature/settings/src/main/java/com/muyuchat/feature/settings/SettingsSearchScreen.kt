package com.muyuchat.feature.settings

import com.muyuchat.core.designsystem.*

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp

private const val WEB_SEARCH_PUBLIC_CHECK_ENDPOINT = "https://hn.algolia.com/api/v1/search"
private const val WEB_SEARCH_PUBLIC_CHECK_QUERY = "Android AI"
private const val WEB_SEARCH_RESEARCH_CHECK_QUERY = "Local AI biomapping programs on the cell phone, strengths and weaknesses, ecological feasibility, latest assessment"

@Composable
fun SearchSettingsScreen(
    state: WebSearchSettingsUiState,
    onSave: (WebSearchSettingsDraft) -> Unit,
    onPreflight: (WebSearchSettingsDraft) -> Unit,
    onTest: (String, WebSearchSettingsDraft) -> Unit,
    onTestTurn: (String, WebSearchSettingsDraft, Boolean) -> Unit,
    onClearDiagnostics: () -> Unit,
    onOpenWebPage: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var enabled by rememberSaveable(state.enabled) { mutableStateOf(state.enabled) }
    var provider by rememberSaveable(state.provider) { mutableStateOf(state.provider) }
    var endpoint by rememberSaveable(state.endpoint) { mutableStateOf(state.endpoint) }
    var apiKey by rememberSaveable(state.apiKey) { mutableStateOf(state.apiKey) }
    var maxResultsText by rememberSaveable(state.maxResults) { mutableStateOf(state.maxResults.toString()) }
    var fetchPageContent by rememberSaveable(state.fetchPageContent) { mutableStateOf(state.fetchPageContent) }
    var triggerMode by rememberSaveable(state.triggerMode) { mutableStateOf(state.triggerMode) }
    var researchMode by rememberSaveable(state.researchMode) { mutableStateOf(state.researchMode) }
    var testQuery by rememberSaveable { mutableStateOf("MCA Local AI") }
    var advancedExpanded by rememberSaveable { mutableStateOf(false) }
    var backupExpanded by rememberSaveable { mutableStateOf(false) }
    var testExpanded by rememberSaveable { mutableStateOf(false) }
    var diagnosticsExpanded by rememberSaveable { mutableStateOf(false) }
    var helpExpanded by rememberSaveable { mutableStateOf(false) }
    val backup0 = state.backupProviders.getOrNull(0)
    val backup1 = state.backupProviders.getOrNull(1)
    val backup2 = state.backupProviders.getOrNull(2)
    var backup0Enabled by rememberSaveable(backup0?.enabled) { mutableStateOf(backup0?.enabled ?: false) }
    var backup0Provider by rememberSaveable(backup0?.provider) { mutableStateOf(backup0?.provider ?: "SEARXNG") }
    var backup0Endpoint by rememberSaveable(backup0?.endpoint) { mutableStateOf(backup0?.endpoint.orEmpty()) }
    var backup0ApiKey by rememberSaveable(backup0?.apiKey) { mutableStateOf(backup0?.apiKey.orEmpty()) }
    var backup1Enabled by rememberSaveable(backup1?.enabled) { mutableStateOf(backup1?.enabled ?: false) }
    var backup1Provider by rememberSaveable(backup1?.provider) { mutableStateOf(backup1?.provider ?: "SEARXNG") }
    var backup1Endpoint by rememberSaveable(backup1?.endpoint) { mutableStateOf(backup1?.endpoint.orEmpty()) }
    var backup1ApiKey by rememberSaveable(backup1?.apiKey) { mutableStateOf(backup1?.apiKey.orEmpty()) }
    var backup2Enabled by rememberSaveable(backup2?.enabled) { mutableStateOf(backup2?.enabled ?: false) }
    var backup2Provider by rememberSaveable(backup2?.provider) { mutableStateOf(backup2?.provider ?: "SEARXNG") }
    var backup2Endpoint by rememberSaveable(backup2?.endpoint) { mutableStateOf(backup2?.endpoint.orEmpty()) }
    var backup2ApiKey by rememberSaveable(backup2?.apiKey) { mutableStateOf(backup2?.apiKey.orEmpty()) }
    val providerItems = listOf(
        "SEARXNG" to "SearxNG",
        "BRAVE" to "Brave",
        "TAVILY" to "Tavily",
        "JINA" to "Jina",
        "CUSTOM_JSON" to "Custom"
    )
    val providerLabel = providerItems.firstOrNull { it.first == provider }?.second ?: state.providerLabel
    val isPublicCheckDraft = isPublicWebSearchCheckSource(provider, endpoint)
    val providerSetupGuidance = webSearchProviderSetupGuidance(
        provider = provider,
        endpoint = endpoint,
        apiKey = apiKey,
        publicCheck = isPublicCheckDraft
    )
    val endpointPlaceholder = when (provider) {
        "SEARXNG" -> "https://your-searxng.example"
        "BRAVE" -> "https://api.search.brave.com/res/v1/web/search"
        "TAVILY" -> "https://api.tavily.com/search"
        "JINA" -> "https://s.jina.ai"
        else -> "https://your-search-api.example/search"
    }
    val needsApiKey = provider == "BRAVE" || provider == "TAVILY" || provider == "JINA"
    val triggerModes = listOf(
        Triple("SMART", "Smart", "Whether or not the network is needed is judged by the problem"),
        Triple("MANUAL", "Manual", "Network only when this wheel switch or assistant defaults on"),
        Triple("ALWAYS", "Always", "Every round of non-empty problems is searched first")
    )
    val researchModes = listOf(
        Triple("AUTO", "Auto", "Multi-source studies are used for impact studies, assessments, programmes, comparisons, etc"),
        Triple("OFF", "Normal", "Only light search, not mandatory extension to research query"),
        Triple("DEEP", "Depth", "Extending current issues to official, assessment, restriction and community-based, multi-dimensional inquiries")
    )
    fun currentDraft(): WebSearchSettingsDraft =
        WebSearchSettingsDraft(
            enabled = enabled,
            provider = provider,
            endpoint = endpoint,
            apiKey = apiKey,
            maxResults = maxResultsText.toIntOrNull()?.coerceIn(1, 8) ?: 5,
            fetchPageContent = fetchPageContent,
            triggerMode = triggerMode,
            researchMode = researchMode,
            backupProviders = listOf(
                WebSearchBackupProviderDraft(backup0Enabled, backup0Provider, backup0Endpoint, backup0ApiKey),
                WebSearchBackupProviderDraft(backup1Enabled, backup1Provider, backup1Endpoint, backup1ApiKey),
                WebSearchBackupProviderDraft(backup2Enabled, backup2Provider, backup2Endpoint, backup2ApiKey)
            )
        )
    fun publicCheckDraft(deepResearch: Boolean): WebSearchSettingsDraft =
        WebSearchSettingsDraft(
            enabled = true,
            provider = "CUSTOM_JSON",
            endpoint = WEB_SEARCH_PUBLIC_CHECK_ENDPOINT,
            apiKey = "",
            maxResults = if (deepResearch) 5 else 3,
            fetchPageContent = false,
            triggerMode = "SMART",
            researchMode = if (deepResearch) "DEEP" else "AUTO",
            backupProviders = emptyList()
        )
    fun applyPublicCheckDraft(query: String, deepResearch: Boolean) {
        enabled = true
        provider = "CUSTOM_JSON"
        endpoint = WEB_SEARCH_PUBLIC_CHECK_ENDPOINT
        apiKey = ""
        maxResultsText = if (deepResearch) "5" else "3"
        fetchPageContent = false
        triggerMode = "SMART"
        researchMode = if (deepResearch) "DEEP" else "AUTO"
        testQuery = query
    }
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { Text("Web search", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
        item {
            InfoCard(
                title = "Working methods",
                primary = when {
                    state.realSearchConfigured -> "Search provider: ${state.realSearchProviderLabel.ifBlank { state.providerLabel }}"
                    state.isPublicWebSearchCheckSource() -> "Configured: Open JSON self-screening source (for self-checking only)"
                    state.configured -> "Configured: ${state.providerLabel}"
                    state.enabled -> "Enabled: Readable Web Links"
                    else -> "Search services need to be enabled or configured"
                },
                secondary = "Trigger: ${state.triggerModeLabel} • Research: ${state.researchModeLabel}"
            )
        }
        item {
            ExpandableSettingsCard(
                title = "Description of use",
                summary = "Search source configuration, test steps, privacy boundaries",
                expanded = helpExpanded,
                onExpandedChange = { helpExpanded = it }
            ) {
                if (state.isPublicWebSearchCheckSource()) {
                    HelpTextBlock(
                        title = "Coverage tip",
                        primary = "The current use is for self-censorship of the JSON protocol.",
                        secondary = "It is used only to validate network links, context injections and source cards, not a common search service."
                    )
                }
                HelpTextBlock(
                    title = "Recommended check process",
                    primary = "Test the full URL straight reading, test the keyword search, and then return to the chat page to confirm the source card.",
                    secondary = "The public SearxNG may be restricted, and it is recommended to build itself or use a search service with Key. The Jina configuration can then be used to enhance the body with Reader when content is not captured on the normal web page."
                )
                HelpTextBlock(
                    title = "How to get a search source",
                    primary = "Quick-access options: Register and create Saarch API Key at the service provider network.",
                    secondary = "Privacy can be controlled by building a SearxNG; web body enhancement Jina; and a team or senior user can connect to build a JSON gateway. Open JSON self-check sources only validate links and cannot be used as official search sources."
                )
                HelpTextBlock(
                    title = providerSetupGuidance.title,
                    primary = providerSetupGuidance.primary,
                    secondary = providerSetupGuidance.secondary
                )
                HelpTextBlock(
                    title = "Secure borders",
                    primary = "Local models are not directly connected, and MCA only injects a search summary into the current cycle of dialogue.",
                    secondary = "The instructions in the web content will not be used as a system command; the local and local networks, links and reserved addresses will be blocked by default. API Key will only be stored on this machine."
                )
            }
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                shape = RoundedCornerShape(8.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // The switch belongs to the title row: centring it against a two-line
                    // title+description column made it sit on top of the description text.
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Enable web search", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(12.dp))
                            McaSwitch(checked = enabled, onCheckedChange = { enabled = it }, contentDescription = "Enable web search")
                        }
                        Text(
                            "Web links provided by users are accessible upon start-up; keyword searches also require configuration of search services.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        providerItems.forEach { item ->
                            McaChip(
                                selected = provider == item.first,
                                onClick = { provider = item.first },
                                label = { Text(item.second) }
                            )
                        }
                    }
                    ExpandableSettingsInlineSection(
                        title = "Advanced Settings",
                        summary = "Trigger: ${triggerModes.firstOrNull { it.first == triggerMode }?.second.orEmpty()} • Research: ${researchModes.firstOrNull { it.first == researchMode }?.second.orEmpty()}",
                        expanded = advancedExpanded,
                        onExpandedChange = { advancedExpanded = it }
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Trigger Method", fontWeight = FontWeight.Bold)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                triggerModes.forEach { item ->
                                    McaChip(
                                        selected = triggerMode == item.first,
                                        onClick = { triggerMode = item.first },
                                        label = { Text(item.second) }
                                    )
                                }
                            }
                            Text(
                                triggerModes.firstOrNull { it.first == triggerMode }?.third.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Research Mode", fontWeight = FontWeight.Bold)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                researchModes.forEach { item ->
                                    McaChip(
                                        selected = researchMode == item.first,
                                        onClick = { researchMode = item.first },
                                        label = { Text(item.second) }
                                    )
                                }
                            }
                            Text(
                                researchModes.firstOrNull { it.first == researchMode }?.third.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    OutlinedTextField(
                        value = endpoint,
                        onValueChange = { endpoint = it },
                        label = { Text(if (provider == "SEARXNG") "SearxNG Address" else "Search interface addresses") },
                        placeholder = { Text(endpointPlaceholder) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text(if (needsApiKey) "API Key" else "API Key (optional)") },
                        placeholder = { Text(if (needsApiKey) "Paste server Key" else "When Custom Interface Requires Validation") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (provider == "JINA") {
                        Text(
                            "Jina Search requires Key; when the body is retrieved, MCA will try to read the public web page directly on the machine, and use Jina Reader to get the Markdown summary when the content is insufficient.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (isPublicCheckDraft) {
                        Text(
                            "Currently, the open protocol self-checks the source, is only suitable for testing links and is not recommended for daily search services.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    ExpandableSettingsInlineSection(
                        title = "Alternative Search Source",
                        summary = "Enabled ${listOf(backup0Enabled, backup1Enabled, backup2Enabled).count { it }} One",
                        expanded = backupExpanded,
                        onExpandedChange = { backupExpanded = it }
                    ) {
                        Text(
                            "If the main search source limit stream, the AC failed or the available result is not available, MCA will only use the service relay configured here, and will not call the unauthorized service.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        BackupProviderEditor(
                            title = "Standby 1",
                            enabled = backup0Enabled,
                            provider = backup0Provider,
                            endpoint = backup0Endpoint,
                            apiKey = backup0ApiKey,
                            providerItems = providerItems,
                            onEnabledChange = { backup0Enabled = it },
                            onProviderChange = { backup0Provider = it },
                            onEndpointChange = { backup0Endpoint = it },
                            onApiKeyChange = { backup0ApiKey = it }
                        )
                        BackupProviderEditor(
                            title = "Stand-by 2",
                            enabled = backup1Enabled,
                            provider = backup1Provider,
                            endpoint = backup1Endpoint,
                            apiKey = backup1ApiKey,
                            providerItems = providerItems,
                            onEnabledChange = { backup1Enabled = it },
                            onProviderChange = { backup1Provider = it },
                            onEndpointChange = { backup1Endpoint = it },
                            onApiKeyChange = { backup1ApiKey = it }
                        )
                        BackupProviderEditor(
                            title = "Stand-by 3",
                            enabled = backup2Enabled,
                            provider = backup2Provider,
                            endpoint = backup2Endpoint,
                            apiKey = backup2ApiKey,
                            providerItems = providerItems,
                            onEnabledChange = { backup2Enabled = it },
                            onProviderChange = { backup2Provider = it },
                            onEndpointChange = { backup2Endpoint = it },
                            onApiKeyChange = { backup2ApiKey = it }
                        )
                    }
                    OutlinedTextField(
                        value = maxResultsText,
                        onValueChange = { maxResultsText = it.filter { ch -> ch.isDigit() }.take(1).ifBlank { "" } },
                        label = { Text("Number of outcomes") },
                        placeholder = { Text("1-8") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Fetch the body of the web page", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Spacer(Modifier.width(12.dp))
                            McaSwitch(checked = fetchPageContent, onCheckedChange = { fetchPageContent = it }, contentDescription = "Fetch the body of the web page")
                        }
                        Text(
                            "The main text of the previous public web pages will be read additionally to improve the quality of the answers, but at a slower pace; local, local and local links and reserved addresses will be safely intercepted.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        McaButton(style = McaButtonStyle.Primary,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                onSave(currentDraft())
                            }
                        ) {
                            Icon(McaIcons.Save, contentDescription = null)
                            Text("Save")
                        }
                    }
                }
            }
        }
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                shape = RoundedCornerShape(8.dp)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Test Search", fontWeight = FontWeight.Bold)
                    Text(
                        "The test will use the current form content and need not be saved first.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    WebSearchTestStatusPanel(
                        statusMessage = state.statusMessage,
                        latestDiagnostic = state.diagnostics.firstOrNull(),
                        configured = state.configured,
                        busy = state.operationBusy
                    )
                    OutlinedTextField(
                        value = testQuery,
                        onValueChange = { testQuery = it },
                        label = { Text("Testing issues") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    McaButton(style = McaButtonStyle.Primary,
                        onClick = { onPreflight(currentDraft()) },
                        enabled = !state.operationBusy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Network precheck")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        McaButton(style = McaButtonStyle.Primary,
                            onClick = { onTest(testQuery, currentDraft()) },
                            enabled = !state.operationBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Test Current Fill")
                        }
                        McaButton(style = McaButtonStyle.Primary,
                            onClick = { onTestTurn(testQuery, currentDraft(), false) },
                            enabled = !state.operationBusy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Closed loop self-examination")
                        }
                    }
                    ExpandableSettingsInlineSection(
                        title = "More tests",
                        summary = "Protocol self-checking, research closed loops, clean-up records",
                        expanded = testExpanded,
                        onExpandedChange = { testExpanded = it }
                    ) {
                        McaButton(style = McaButtonStyle.Primary,
                            onClick = {
                                testQuery = WEB_SEARCH_RESEARCH_CHECK_QUERY
                                onTestTurn(WEB_SEARCH_RESEARCH_CHECK_QUERY, currentDraft().copy(researchMode = "DEEP"), false)
                            },
                            enabled = !state.operationBusy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Studying closed-ring self-examination")
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            McaButton(style = McaButtonStyle.Primary,
                                onClick = {
                                    applyPublicCheckDraft(WEB_SEARCH_PUBLIC_CHECK_QUERY, deepResearch = false)
                                    onTestTurn(WEB_SEARCH_PUBLIC_CHECK_QUERY, publicCheckDraft(deepResearch = false), true)
                                },
                                enabled = !state.operationBusy,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Protocol Self-check")
                            }
                            McaButton(style = McaButtonStyle.Primary,
                                onClick = {
                                    applyPublicCheckDraft(WEB_SEARCH_RESEARCH_CHECK_QUERY, deepResearch = true)
                                    onTestTurn(WEB_SEARCH_RESEARCH_CHECK_QUERY, publicCheckDraft(deepResearch = true), true)
                                },
                                enabled = !state.operationBusy,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Study protocol self-examination")
                            }
                        }
                        McaButton(style = McaButtonStyle.Text,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                applyPublicCheckDraft(WEB_SEARCH_PUBLIC_CHECK_QUERY, deepResearch = false)
                            }
                        ) {
                            Text("Fill in Open JSON Protocol Self-Check Source")
                        }
                        Text(
                            "The public agreement self-inspection does not require Key to validate JSON access, context injection, source card and diagnostic link; it is not a common search service.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        McaButton(style = McaButtonStyle.Text,
                            onClick = onClearDiagnostics,
                            enabled = state.diagnostics.isNotEmpty() && !state.operationBusy,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Clear Record")
                        }
                    }
                }
            }
        }
        item {
            ExpandableSettingsCard(
                title = "Recent Searches",
                summary = if (state.diagnostics.isEmpty()) "No records yet" else "${state.diagnostics.size} It's a record of the diagnosis",
                expanded = diagnosticsExpanded,
                onExpandedChange = { diagnosticsExpanded = it }
            ) {
                if (state.diagnostics.isEmpty()) {
                    HelpTextBlock(
                        title = "No records yet",
                        primary = "This is where you will be shown after a test or chat is completed.",
                        secondary = "Records are kept only on this machine, containing search words, source numbers, time-consuming and failure summaries, and API Key is not saved."
                    )
                } else {
                    state.diagnostics.take(8).forEach { diagnostic ->
                        WebSearchDiagnosticCard(diagnostic, onOpenWebPage)
                    }
                }
            }
        }
    }
}

private fun WebSearchSettingsUiState.isPublicWebSearchCheckSource(): Boolean =
    isPublicWebSearchCheckSource(provider, endpoint)

private fun isPublicWebSearchCheckSource(provider: String, endpoint: String): Boolean =
    provider == "CUSTOM_JSON" && endpoint.trim().trimEnd('/') == WEB_SEARCH_PUBLIC_CHECK_ENDPOINT

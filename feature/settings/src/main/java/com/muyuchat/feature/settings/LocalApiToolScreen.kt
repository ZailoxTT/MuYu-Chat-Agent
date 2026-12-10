package com.muyuchat.feature.settings

import com.muyuchat.core.designsystem.*

import android.content.ClipData
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.muyuchat.core.designsystem.McaIconButton
import kotlinx.coroutines.launch
import com.muyuchat.core.designsystem.McaIconSize

@Composable
fun LocalApiToolScreen(
    state: SettingsUiState,
    onApiToggle: (Boolean) -> Unit,
    onRestToggle: (Boolean) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var showApiDocs by rememberSaveable { mutableStateOf(false) }
    var modelsSelfTest by rememberSaveable { mutableStateOf("Not yet tested /v1/Models.") }
    var chatSelfTest by rememberSaveable { mutableStateOf("Not yet tested /v1/chat/complements.") }
    var visionSelfTest by rememberSaveable { mutableStateOf("The image input interface has not yet been tested.") }
    var selfTestBusy by remember { mutableStateOf(false) }
    val localBaseAddress = state.localApiAddress
        .ifBlank { "http://127.0.0.1:11435/v1" }
        .normalizedApiBase()
    val openBaseAddress = state.openApiAddress
        .ifBlank { "http://local area network IP:11435/v1" }
        .normalizedApiBase()
    val openAddress = "$openBaseAddress/chat/completions"
    val webChatAddress = openBaseAddress.removeSuffix("/v1")
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                McaIconButton(
                    contentDescription = "Back",
                    onClick = { if (showApiDocs) showApiDocs = false else onBack() },
                    glyphSize = McaIconSize.L,
                    // Preserve the previous IconButton content colour while adding press feedback.
                    tint = LocalContentColor.current
                ) {
                    Icon(McaIcons.Close, contentDescription = null)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(if (showApiDocs) "API Use Document" else "Local API", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        if (showApiDocs) "Connect parameters, interface paths, current output and sorting errors" else "OpenAI Compatible Interface and Web Dialogue",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            McaButton(style = McaButtonStyle.Text, onClick = { showApiDocs = !showApiDocs }) {
                Text(if (showApiDocs) "Interface Information" else "API Use Document")
            }
        }
        if (showApiDocs) {
            ApiUsageDocumentContent(
                localBaseAddress = localBaseAddress,
                openBaseAddress = openBaseAddress,
                chatCompletionsAddress = openAddress,
                webChatAddress = webChatAddress,
                apiKey = state.apiKey,
                modifier = Modifier.fillMaxSize()
            )
            return@Column
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                ApiStatusCard(
                    apiEnabled = state.apiEnabled,
                    restEnabled = state.restEnabled,
                    localBaseAddress = localBaseAddress,
                    openBaseAddress = openBaseAddress,
                    apiKey = state.apiKey,
                    onCopyLocalBase = {
                        scope.launch {
                            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("MCA Base URL", localBaseAddress)))
                        }
                    },
                    onCopyOpenBase = {
                        scope.launch {
                            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("MCA LAN Base URL", openBaseAddress)))
                        }
                    },
                    onCopyKey = {
                        scope.launch {
                            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("MCA API Key", state.apiKey)))
                        }
                    }
                )
            }
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Service Switches", fontWeight = FontWeight.Bold)
                        Column {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("This is called", fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(12.dp))
                                McaSwitch(checked = state.apiEnabled, onCheckedChange = onApiToggle, contentDescription = "This is called")
                            }
                            Text("Access is provided to clients, browsers or in-house components of the same equipment.", style = MaterialTheme.typography.bodySmall)
                        }
                        HorizontalDivider()
                        Column {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("Open Port", fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(12.dp))
                                McaSwitch(checked = state.restEnabled, onCheckedChange = onRestToggle, contentDescription = "Open Port")
                            }
                            Text("The Internet-based mesh device can be accessed through HTTP.", style = MaterialTheme.typography.bodySmall)
                        }
                        Text(
                            if (state.restEnabled) "Open port is open, please use only on a trusted network."
                            else if (state.apiEnabled) "This call is open; 127.0.0.1 addresses are preferred with the equipment client."
                            else "Local API is not open. Open the \"Current Call\" first; open the \"Open Port\" when computer access is required.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            item {
                ApiSelfTestCard(
                    modelsResult = modelsSelfTest,
                    chatResult = chatSelfTest,
                    visionResult = visionSelfTest,
                    busy = selfTestBusy,
                    enabled = state.apiEnabled && state.apiKey.isNotBlank(),
                    onTestModels = {
                        scope.launch {
                            modelsSelfTest = withLocalApiSelfTestBusy(
                                updateBusy = { selfTestBusy = it }
                            ) {
                                runLocalApiModelsSelfTest(localBaseAddress, state.apiKey)
                            }
                        }
                    },
                    onTestChat = {
                        scope.launch {
                            chatSelfTest = withLocalApiSelfTestBusy(
                                updateBusy = { selfTestBusy = it }
                            ) {
                                runLocalApiChatSelfTest(
                                    baseUrl = localBaseAddress,
                                    apiKey = state.apiKey,
                                    loadedModelId = state.loadedModelId
                                )
                            }
                        }
                    },
                    onTestVision = {
                        scope.launch {
                            visionSelfTest = withLocalApiSelfTestBusy(
                                updateBusy = { selfTestBusy = it }
                            ) {
                                runLocalApiVisionSelfTest(
                                    baseUrl = localBaseAddress,
                                    apiKey = state.apiKey,
                                    loadedModelId = state.loadedModelId
                                )
                            }
                        }
                    }
                )
            }
            item {
                InfoCard(
                    title = "Example request",
                    primary = "POST $openAddress\nAuthorization: Bearer ${state.apiKey.ifBlank { "<api-key>" }}",
                    secondary = "Use the OpenAI Chat Completions format for the JSON body. Set stream=true to receive an SSE stream."
                )
            }
        }
    }
}

internal suspend fun <T> withLocalApiSelfTestBusy(
    updateBusy: (Boolean) -> Unit,
    block: suspend () -> T
): T {
    updateBusy(true)
    try {
        return block()
    } finally {
        updateBusy(false)
    }
}

@Composable
private fun ApiStatusCard(
    apiEnabled: Boolean,
    restEnabled: Boolean,
    localBaseAddress: String,
    openBaseAddress: String,
    apiKey: String,
    onCopyLocalBase: () -> Unit,
    onCopyOpenBase: () -> Unit,
    onCopyKey: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Interface Status", fontWeight = FontWeight.Bold)
            InfoLine(
                label = "Service Status",
                value = if (apiEnabled) "Running" else "Unopened"
            )
            InfoLine(
                label = "Base URL",
                value = localBaseAddress
            )
            InfoLine(
                label = "LAN Base URL",
                value = if (restEnabled) openBaseAddress else "$openBaseAddress(open port to open)"
            )
            InfoLine(
                label = "API Key",
                value = if (apiKey.isBlank()) "Not generated" else "Generated, copy and fill in client Key/Token"
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                McaButton(style = McaButtonStyle.Outlined, onClick = onCopyLocalBase, modifier = Modifier.weight(1f)) {
                    Icon(McaIcons.ContentCopy, contentDescription = null)
                    Text("On device", modifier = Modifier.padding(start = 6.dp))
                }
                McaButton(style = McaButtonStyle.Outlined, onClick = onCopyOpenBase, modifier = Modifier.weight(1f)) {
                    Icon(McaIcons.ContentCopy, contentDescription = null)
                    Text("Local area network", modifier = Modifier.padding(start = 6.dp))
                }
            }
            McaButton(style = McaButtonStyle.Primary, onClick = onCopyKey, enabled = apiKey.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                Icon(McaIcons.ContentCopy, contentDescription = null)
                Text("Copy API Key", modifier = Modifier.padding(start = 6.dp))
            }
        }
    }
}

@Composable
private fun ApiSelfTestCard(
    modelsResult: String,
    chatResult: String,
    visionResult: String,
    busy: Boolean,
    enabled: Boolean,
    onTestModels: () -> Unit,
    onTestChat: () -> Unit,
    onTestVision: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Connection Self-check", fontWeight = FontWeight.Bold)
            Text(
                if (enabled) "The test results will be shown here, no longer dependent on top notification." else "Start with \"this machine calls\" and confirm that API Key has been generated.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                McaButton(style = McaButtonStyle.Outlined,
                    onClick = onTestModels,
                    enabled = enabled && !busy,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Test Model List")
                }
                McaButton(style = McaButtonStyle.Outlined,
                    onClick = onTestChat,
                    enabled = enabled && !busy,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Test Chat Interface")
                }
            }
            McaButton(style = McaButtonStyle.Outlined,
                onClick = onTestVision,
                enabled = enabled && !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Test image recognition")
            }
            ApiSelfTestResultBlock(
                title = "/v1/models",
                primary = if (busy) "Testing..." else modelsResult,
                secondary = "To confirm whether Base URL, Key and model list paths are correct."
            )
            ApiSelfTestResultBlock(
                title = "/v1/chat/completions",
                primary = if (busy) "Testing..." else chatResult,
                secondary = "The SSE flow short output is launched and the [DONE] stop frame is checked; returns 503 if the local model is not loaded."
            )
            ApiSelfTestResultBlock(
                title = "image_url",
                primary = if (busy) "Testing..." else visionResult,
                secondary = "Sends a very small base64 test map; local visual_ready=true"
            )
        }
    }
}

@Composable
private fun ApiSelfTestResultBlock(title: String, primary: String, secondary: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f), RoundedCornerShape(8.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(title, fontWeight = FontWeight.Medium)
        Text(primary)
        Text(secondary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ApiUsageDocumentContent(
    localBaseAddress: String,
    openBaseAddress: String,
    chatCompletionsAddress: String,
    webChatAddress: String,
    apiKey: String,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .background(MaterialTheme.colorScheme.background)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            InfoCard(
                title = "Use",
                primary = "Let the General third party OpenAI-compatible client call the loaded local chat model MCA.",
                secondary = "For the same device, local browser, mesh computer or other trusted device; the model is still being operated locally at the end of the cell phone."
            )
        }
        item {
            InfoCard(
                title = "Prepare for connection",
                primary = "1. Select and load a local chat model first at the top of MCA. \n turn on the \"this machine calls\". \n the \"open port\" is opened when another equipment is required.",
                secondary = "When the model is not loaded, the chat interface returns 503; the open port only suggests temporary opening in a trusted Wi-Fi or hotspot environment."
            )
        }
        item {
            InfoCard(
                title = "Recommended Configuration",
                primary = "Protocol: OpenAI -compatible \n base URL: Fill in /v1 \n API Key: Fill in below Key \n model: Prioritize automatic selection from /v1/ Models",
                secondary = "Do not fill Base URL in a complete /v1/chat/complements unless the client specifically requests to complete the full request address."
            )
        }
        item {
            InfoCard(
                title = "Connect to device",
                primary = localBaseAddress,
                secondary = "The client and MCA will be given priority when running on the same Android device. If the client is unable to access 127.0.0.1, you can switch to the same address as the \"open port\" after opening."
            )
        }
        item {
            InfoCard(
                title = "Connect to a segment",
                primary = openBaseAddress,
                secondary = "Another device is used when accessing MCA; an \"open port\" needs to be opened and to ensure that two devices are in the same credible network."
            )
        }
        item {
            InfoCard(
                title = "API Key",
                primary = apiKey.ifBlank { "Not generated" },
                secondary = "The client's Key, Token or Autoration field fills this value. Request header format: Autoration: Bearer <api-key>."
            )
        }
        item {
            InfoCard(
                title = "Compatible Interfaces",
                primary = "GET /v1/models\nPOST /v1/chat/completions\nGET /health\nGET /",
                secondary = "/v1/Models can be used for model lists; /health can be used for connection testing;/ is an built-in web dialogue portal."
            )
        }
        item {
            InfoCard(
                title = "Streaming",
                primary = "Chat interface supports the regular JSON and stream=true 's SSE current output. \n response format: Data: {...} \ndata: [DONE]",
                secondary = "MCA will be compatible with common connection test requests, including multiple system messages, no user detection messages, and Accept: text/event-stream."
            )
        }
        item {
            InfoCard(
                title = "Role Settings",
                primary = "MCA will inherit the current \"Associate and Role\" system tip when the client does not send system messages. \n when the client sends system messages, the client 's own character setting is preferred.",
                secondary = "Supports character cards in third-party OpenAI-compatible clients and keeps the selected MCA assistant when the model reloads."
            )
        }
        item {
            InfoCard(
                title = "Picture Input",
                primary = "Compatible message_url and resones input_image. Supports data:image base64, local readable path, file: URL, accessible http(s) pictures.",
                secondary = "Android content://Can't Stable Cross-Application to My Machine HTTP API, suggests moving to base64 or file path. Local knowledge maps need to load MNN multi-modular packages, or load multi-modular GGUF and bind to match mmproj;/v1/Models will return to view_ready, or run the \"testing mapping interface\" directly on the local API page. Cloud awareness maps need to open the image input capability in the corresponding cloud-based reasoning engine, the actual effects being determined by the selected model and service provider."
            )
        }
        item {
            InfoCard(
                title = "Full Chat Interface",
                primary = chatCompletionsAddress,
                secondary = "Use only when the client requests to complete the request address, or if you manually initiate the HTTP request."
            )
        }
        item {
            InfoCard(
                title = "Web dialogue",
                primary = webChatAddress,
                secondary = "The browser can use the web interface directly to support text chats and photo attachments; access to the web also requires the opening of the Open Port."
            )
        }
        item {
            InfoCard(
                title = "Configure Steps",
                primary = "Client selection OpenAI -compatible or custom OpenAI interface. \n2. Fill out Base URL and API Key. \n3. Refresh the list of models and select the model that MCA returns. \n send a SMS to verify the chat.",
                secondary = "If the client has to manually fill out the model name, copy the id returned by /v1/Models."
            )
        }
        item {
            InfoCard(
                title = "Common Errors",
                primary = "Can not get list of models: check if Base URL is filled in / v1. \n401: API Key is missing or incorrect. \n404: The client spelled the wrong path and recheck Base URL. \n503: MCA has not yet loaded local models. \n connection timed out: Check open ports, mesh, VPN or network isolation. \n android client has no request: Confirms that the client allows HTTP explicit access, or a credible HTTPS intergenerational connection.",
                secondary = "If it is not working with equipment 127.0.0.1, it is usually possible to locate with the same address."
            )
        }
    }
}

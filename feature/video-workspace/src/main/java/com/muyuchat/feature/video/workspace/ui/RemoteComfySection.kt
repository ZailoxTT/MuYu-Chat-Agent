package com.muyuchat.feature.video.workspace.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.muyuchat.core.designsystem.McaButton
import com.muyuchat.core.designsystem.McaButtonStyle
import com.muyuchat.feature.video.workspace.RemoteUiState

/**
 * Explicit remote ComfyUI action surface (V3-01). Nothing here switches backends automatically:
 * the user types an endpoint, probes it, then explicitly submits. The API key lives only in this
 * composition's memory (never SavedState/Room/logs); only the non-secret endpoint id is persisted.
 */
@Composable
internal fun RemoteComfySection(
    wired: Boolean,
    state: RemoteUiState,
    onProbe: (baseUrl: String, apiKey: String?, allowTargetedCancel: Boolean) -> Unit,
    onSubmit: (baseUrl: String, apiKey: String?, allowTargetedCancel: Boolean) -> Unit,
) {
    var baseUrl by rememberSaveable { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    var targetedCancel by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text("Remote ComfyUI (Face Selection)", style = MaterialTheme.typography.titleSmall)
        Text(
            "Submits only imported ComfyUI API-format revisions; local failure does not automatically cut to a remote end. API Key does not write to databases, logs or shared files.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp, bottom = 6.dp),
        )
        OutlinedTextField(
            value = baseUrl,
            onValueChange = { baseUrl = it },
            label = { Text("Endpoint (e. g. http://192.168.1.10:8188)") },
            singleLine = true,
            enabled = wired,
            modifier = Modifier.fillMaxWidth().testTag("video.remote_endpoint"),
        )
        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = { Text("API Key (optional, this session only)") },
            singleLine = true,
            enabled = wired,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag("video.remote_api_key"),
        )
        val status = when (state) {
            RemoteUiState.Idle -> if (wired) "Not connected" else "Remote port is not equipped"
            RemoteUiState.Probing -> "Detecting…"
            is RemoteUiState.Ready -> "connected; connectedcancer=" +
                if (state.capabilities.supportsTargetedCancel) "Available" else "Not available (only can we stop on-site and wait)"
            RemoteUiState.AuthFailed -> "Authentication failure (401/403)"
            is RemoteUiState.Failed -> "Failed: ${state.code} ${state.detail}"
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            A11yLabeledControl(
                contentDescription = "Test for remote connection ComfyUI",
                stateDescription = status,
                enabled = wired,
                onClick = { onProbe(baseUrl, apiKey, targetedCancel) },
                modifier = Modifier.weight(1f),
            ) {
                McaButton(
                    onClick = { onProbe(baseUrl, apiKey, targetedCancel) },
                    style = McaButtonStyle.Outlined,
                    enabled = wired,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("video.remote_probe"),
                ) {
                    Text("Test Connection")
                }
            }
            A11yLabeledControl(
                contentDescription = "Commit Tasks to Remote ComfyUI",
                stateDescription = status,
                enabled = wired,
                onClick = { onSubmit(baseUrl, apiKey, targetedCancel) },
                modifier = Modifier.weight(1f),
            ) {
                McaButton(
                    onClick = { onSubmit(baseUrl, apiKey, targetedCancel) },
                    style = McaButtonStyle.Tonal,
                    enabled = wired,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("video.remote_submit"),
                ) {
                    Text("Submit to Far")
                }
            }
        }
        Text(
            status,
            style = MaterialTheme.typography.bodySmall,
            color = if (state is RemoteUiState.Failed || state == RemoteUiState.AuthFailed) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(top = 6.dp),
        )
    }
}

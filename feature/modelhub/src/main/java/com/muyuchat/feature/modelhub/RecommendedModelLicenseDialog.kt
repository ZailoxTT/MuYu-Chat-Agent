package com.muyuchat.feature.modelhub

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.muyuchat.core.designsystem.McaButton
import com.muyuchat.core.designsystem.McaButtonStyle
import com.muyuchat.core.designsystem.McaDialog
import com.muyuchat.core.download.ImageEngineRemoteBundleSpec
import com.muyuchat.core.download.ImageEngineRemoteBundleVariant
import java.util.Locale

/**
 * Shown before a remotely published Anima derivative bundle is downloaded.
 * The user must pick a package and accept the CircleStone non-commercial
 * license and the NVIDIA derivative notices; the full texts stay one tap away.
 */
@Composable
internal fun RemoteImageBundleLicenseDialog(
    title: String,
    spec: ImageEngineRemoteBundleSpec,
    onOpenPage: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var selectedVariantId by remember(spec.defaultVariantId) {
        mutableStateOf(spec.defaultVariantId)
    }
    val variants = remember(spec) {
        spec.variants.sortedByDescending { it.id == spec.defaultVariantId }
    }
    McaDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Select the package and agree to a non-commercial licence", fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("「$title\"is the derivative weight of Anima (AOT compiled/ quantified), which is limited to non-commercial uses.")
                Text(
                    "The CircleStone Model is licensed by CircleStone Labs LLC under the " +
                        "CircleStone Non-Commercial License. Copyright CircleStone Labs LLC."
                )
                Text("This derivative version revises the original model (NPG/DLA compilation network and packaged assets) and is not an official CircleStone product.")
                Text(
                    "Licensed by NVIDIA Corporation under the NVIDIA Open Model License. " +
                        "Built on NVIDIA Cosmos."
                )
                Text(
                    "Fixed packages: Prompt is projected and cannot be modified; approximately 43 seconds/pane; suitable for quick demonstration or baseline." +
                        "Dynamic packages: Supports any Prompt text; approximately 111 seconds/span (of which text is coded about 73 seconds); recommended for daily use."
                )
                variants.forEach { variant ->
                    VariantOption(
                        variant = variant,
                        selected = variant.id == selectedVariantId,
                        onSelect = { selectedVariantId = variant.id }
                    )
                }
                Text("Download + free space: fix about 4 GB, dynamic about 7 GB.")
                Text(
                    "Models and derivative weights are prohibited for commercial purposes; commercial models/derivatives are subject to separate requests for authorization from Circle Stone Labs." +
                        "Output pictures can be commercialized by model cards."
                )
                McaButton(style = McaButtonStyle.Text, onClick = { onOpenPage(spec.licenseUrl) }) {
                    Text("View Full Permission")
                }
                McaButton(style = McaButtonStyle.Text, onClick = { onOpenPage(spec.noticeUrl) }) {
                    Text("Can not open message")
                }
            }
        },
        confirmButton = {
            McaButton(style = McaButtonStyle.Primary, onClick = { onConfirm(selectedVariantId) }) {
                Text("Agree and download the selected package")
            }
        },
        dismissButton = {
            McaButton(style = McaButtonStyle.Text, onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun VariantOption(
    variant: ImageEngineRemoteBundleVariant,
    selected: Boolean,
    onSelect: () -> Unit
) {
    val gb = String.format(Locale.US, "%.1f", variant.sizeBytes / 1_000_000_000.0)
    val (label, detail) = when (variant.id) {
        "dynamic" -> "Dynamic package (recommended) $gb GB" to "Supports any Prompt. About 111 seconds/span (text code about 73 seconds)"
        "fixed" -> "Fixed package · $gb GB" to "Fixed prompt · About 43 seconds per image · For demos or benchmarks"
        else -> "${variant.id} · $gb GB" to variant.conditioningMode
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        McaButton(
            style = if (selected) McaButtonStyle.Primary else McaButtonStyle.Outlined,
            onClick = onSelect,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (selected) "Selected: $label" else "Selection $label")
        }
        Text(detail)
    }
}

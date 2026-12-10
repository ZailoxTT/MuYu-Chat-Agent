@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.muyuchat.feature.chat
import com.muyuchat.core.designsystem.McaButton
import com.muyuchat.core.designsystem.McaButtonStyle
import com.muyuchat.core.designsystem.McaChip
import com.muyuchat.core.designsystem.McaIcons
import com.muyuchat.core.designsystem.McaIconButton

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import com.muyuchat.core.designsystem.McaDialog
import com.muyuchat.core.designsystem.McaChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.muyuchat.core.designsystem.McaIconSize

@Composable
internal fun PositionedMaskDrawingDialog(
    cursor: NormalizedImagePoint,
    mode: ImageMaskStrokeMode,
    radius: Double,
    stepFraction: Double,
    error: String?,
    onStepFractionChange: (Double) -> Unit,
    onMove: (horizontalDirection: Int, verticalDirection: Int) -> Unit,
    onApply: () -> Unit,
    onDismiss: () -> Unit
) {
    McaDialog(
        onDismissRequest = onDismiss,
        title = { Text("Position Drawing") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Position X ${(cursor.x * 100).roundToInt()}% · Y ${(cursor.y * 100).roundToInt()}%",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "${if (mode == ImageMaskStrokeMode.BRUSH) "Brush (white redraw)" else "Rubber (Black Reserve)"}" +
                        " · • Size ${(radius * 100).roundToInt()}% Short Edge",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0.05 to "Step 5%", 0.10 to "Step 10%").forEach { (step, label) ->
                        McaChip(
                            selected = stepFraction == step,
                            onClick = { onStepFractionChange(step) },
                            label = { Text(label) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    McaIconButton(
                        contentDescription = "Move cursor up",
                        onClick = { onMove(0, -1) },
                        modifier = Modifier.size(48.dp),
                        glyphSize = McaIconSize.L
                    ) { Icon(McaIcons.KeyboardArrowUp, contentDescription = null) }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    McaIconButton(
                        contentDescription = "Move Cursor Left",
                        onClick = { onMove(-1, 0) },
                        modifier = Modifier.size(48.dp),
                        glyphSize = McaIconSize.L
                    ) {
                        Icon(McaIcons.Previous, contentDescription = null)
                    }
                    Spacer(Modifier.size(48.dp))
                    McaIconButton(
                        contentDescription = "Cursor Moves Right",
                        onClick = { onMove(1, 0) },
                        modifier = Modifier.size(48.dp),
                        glyphSize = McaIconSize.L
                    ) {
                        Icon(McaIcons.Forward, contentDescription = null)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    McaIconButton(
                        contentDescription = "Move cursor down",
                        onClick = { onMove(0, 1) },
                        modifier = Modifier.size(48.dp),
                        glyphSize = McaIconSize.L
                    ) { Icon(McaIcons.KeyboardArrowDown, contentDescription = null) }
                }
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            McaButton(style = McaButtonStyle.Primary,
                onClick = onApply,
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text("Apply in Current Location") }
        },
        dismissButton = {
            McaButton(style = McaButtonStyle.Text,
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text("Close") }
        }
    )
}

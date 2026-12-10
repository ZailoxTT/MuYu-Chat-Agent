@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.muyuchat.feature.agent

import com.muyuchat.core.designsystem.*

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.muyuchat.core.engine.GenerationParams
import com.muyuchat.core.engine.LlamaAdvancedParams
import kotlin.math.roundToInt
import com.muyuchat.core.designsystem.McaIconSize

@Composable
internal fun AdvancedParamsCard(
    params: GenerationParams,
    onParamsChange: (GenerationParams) -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val advancedResult = remember(params.advancedJson) {
        LlamaAdvancedParams.parse(params.advancedJson)
    }
    val advanced = advancedResult.params
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(8.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Parameter Layers", fontWeight = FontWeight.Bold)
                    Text(
                        "Model execution configuration and assistant/session generation configuration are independently saved and no longer share the same parameter.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                McaButton(style = McaButtonStyle.Text, onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Collapse" else "Expand")
                    Icon(
                        if (expanded) McaIcons.ExpandLess else McaIcons.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier.size(McaIconSize.S)
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "Implementation: Context ${params.nCtx} • Threads ${params.nThreads} • Templates ${params.chatTemplateMode}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Generating: Maximum output ${params.nPredict} Temperature ${"%.2f".format(params.temperature)} · top_p ${"%.2f".format(params.topP)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!expanded) return@Column

            ParameterLayerTitle(
                title = "Model execution parameters (load / heat execution)",
                description = "Only current models, devices and runtimes. Load field changes create candidates for application; thermal field is valid only when the runtime is clearly supported."
            )
            ParameterSubsectionTitle(
                title = "Loading arguments",
                description = "Context, bat, KV, GPU/MoE, MTP, Map/mlock, etc. will enter the loaded signature and will require a controlled heavy load after modification."
            )
            ContextLengthEditor(params.nCtx) {
                onParamsChange(params.copy(nCtx = it))
            }
            Text(
                "These controls apply only to llama.cpp. Other runtimes, such as MNN and QAIRT, must filter them through their own adapters. Do not pass runtime-specific settings to other runtimes.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (advanced == null) {
                Text(
                    "Advanced JSON is not valid. Please amend below before using the structured control.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            } else {
                val updateAdvanced: (LlamaAdvancedParams) -> Unit = { updated ->
                    onParamsChange(params.copy(advancedJson = updated.toJsonString()))
                }
                AdvancedChoiceChips(
                    title = "Logical Batch Size",
                    selected = (advanced.nBatch ?: 512).toString(),
                    choices = listOf("256", "512", "1024", "2048")
                ) { raw ->
                    val batch = raw.toInt()
                    val currentUbatch = advanced.nUbatch ?: 256
                    updateAdvanced(
                        advanced.copy(
                            nBatch = batch,
                            nUbatch = currentUbatch.coerceAtMost(batch)
                        )
                    )
                }
                val effectiveBatch = advanced.nBatch ?: 512
                AdvancedChoiceChips(
                    title = "Physical batch size",
                    selected = (advanced.nUbatch ?: 256).toString(),
                    choices = listOf(32, 64, 128, 256, 512, 1024, 2048)
                        .filter { it <= effectiveBatch && effectiveBatch % it == 0 }
                        .map(Int::toString)
                ) { raw -> updateAdvanced(advanced.copy(nUbatch = raw.toInt())) }
                AdvancedChoiceChips(
                    title = "K Cache",
                    selected = advanced.cacheTypeK ?: "f16",
                    choices = listOf("f16", "q8_0", "q4_0")
                ) { updateAdvanced(advanced.copy(cacheTypeK = it)) }
                AdvancedChoiceChips(
                    title = "V Cache",
                    selected = advanced.cacheTypeV ?: "f16",
                    choices = listOf("f16", "q8_0", "q4_0")
                ) { updateAdvanced(advanced.copy(cacheTypeV = it)) }
                AdvancedChoiceChips(
                    title = "Flash Attention",
                    selected = advanced.flashAttn ?: "auto",
                    choices = listOf("auto", "on", "off")
                ) { updateAdvanced(advanced.copy(flashAttn = it)) }
                AdvancedChoiceChips(
                    title = "Hypothetical decode",
                    selected = advanced.specType ?: "none",
                    choices = listOf("none", "draft-mtp")
                ) { updateAdvanced(advanced.copy(specType = it)) }
                if (advanced.specType == "draft-mtp") {
                    CompactIntSlider(
                        "MTP Max Draft token",
                        advanced.specDraftNMax ?: 2,
                        0f..8f
                    ) { updateAdvanced(advanced.copy(specDraftNMax = it)) }
                }
                AdvancedChoiceChips(
                    title = "Parallel series",
                    selected = (advanced.nParallel ?: 1).toString(),
                    choices = listOf("1")
                ) { updateAdvanced(advanced.copy(nParallel = it.toInt())) }
                Text(
                    "The current Android JNI is a single session implementer with a parallel sequence fixed to 1.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AdvancedChoiceChips(
                    title = "GPU Layer",
                    selected = (advanced.nGpuLayers ?: 0).toString(),
                    choices = listOf("0", "-1", "-2", "999"),
                    labels = mapOf("0" to "CPU", "-1" to "Auto", "-2" to "All", "999" to "999")
                ) { updateAdvanced(advanced.copy(nGpuLayers = it.toInt())) }
                CompactIntSlider(
                    "Lord GPU",
                    advanced.mainGpu ?: 0,
                    0f..3f
                ) { updateAdvanced(advanced.copy(mainGpu = it)) }
                AdvancedChoiceChips(
                    title = "Split Mode",
                    selected = advanced.splitMode ?: "none",
                    choices = listOf("none", "layer", "row", "tensor")
                ) { updateAdvanced(advanced.copy(splitMode = it)) }
                CompactIntSlider(
                    "CPU MoE Layer",
                    advanced.nCpuMoe ?: 0,
                    0f..64f
                ) { updateAdvanced(advanced.copy(nCpuMoe = it)) }
                Text(
                    "The GPU/MoE control records the requested value; whether or not the support and final validity value is based on the current APK registered backend and Native read-back.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AdvancedBooleanChips("Performance statistics", advanced.perf ?: true) {
                    updateAdvanced(advanced.copy(perf = it))
                }
                AdvancedBooleanChips("MemoryMapMap", advanced.mmap ?: true) {
                    updateAdvanced(advanced.copy(mmap = it))
                }
                AdvancedBooleanChips("Lock Memory", advanced.mlock ?: false) {
                    updateAdvanced(advanced.copy(mlock = it))
                }
            }

            ParameterSubsectionTitle(
                title = "Thermal execution parameters",
                description = "Threads and caches can only be applied in situ when the current runtime policy statement HOT_EXECUTION; otherwise, you will still be in the waiting list."
            )
            CompactIntSlider("Run the threads n_threads", params.nThreads, 1f..16f) {
                onParamsChange(params.copy(nThreads = it))
            }
            if (advanced != null) {
                val updateAdvanced: (LlamaAdvancedParams) -> Unit = { updated ->
                    onParamsChange(params.copy(advancedJson = updated.toJsonString()))
                }
                CompactIntSlider(
                    "Batch processing thread n_threads_batch",
                    advanced.nThreadsBatch ?: params.nThreads,
                    1f..16f
                ) { updateAdvanced(advanced.copy(nThreadsBatch = it)) }
                AdvancedChoiceChips(
                    title = "Prefix Cache_use",
                    selected = (advanced.cacheReuse ?: 0).toString(),
                    choices = listOf("0", "128", "256", "512")
                ) { updateAdvanced(advanced.copy(cacheReuse = it.toInt())) }
            }

            ParameterSubsectionTitle(
                title = "Templates and execution correctness",
                description = "Templates/Jinja change role, prompt and special token. Each change must run back to full correctness and cannot be searched for pure performance."
            )
            OutlinedTextField(
                value = params.chatTemplateMode,
                onValueChange = { onParamsChange(params.copy(chatTemplateMode = it.ifBlank { "auto" })) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Dialogue template mode") }
            )
            if (advanced != null) {
                val updateAdvanced: (LlamaAdvancedParams) -> Unit = { updated ->
                    onParamsChange(params.copy(advancedJson = updated.toJsonString()))
                }
                AdvancedBooleanChips("Jinja Template", advanced.useJinja ?: true) {
                    updateAdvanced(advanced.copy(useJinja = it))
                }
            }
            Text(
                "Cache_reuse also affects correctness, and candidates must verify the value of a cache to the unfailing answer.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (advancedResult.issues.isNotEmpty()) {
                advancedResult.errorMessages.forEach { message ->
                    Text(
                        message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            OutlinedTextField(
                value = params.advancedJson,
                onValueChange = { onParamsChange(params.copy(advancedJson = it.ifBlank { "{}" })) },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                label = { Text("Runtme Advanced JSON (current model exclusive)") },
                supportingText = { Text("Unknown or unsupported fields must be isolated and cannot be passed directly through.") }
            )

            ParameterLayerTitle(
                title = "Assistant/ Session Generation Parameters",
                description = "Sample parameters and maximum output only affect generation and do not trigger a model reload. Smart reference only gives suggestions."
            )
            CompactIntSlider("Max output n_pririct", params.nPredict, 128f..65536f) {
                onParamsChange(params.copy(nPredict = it))
            }
            CompactFloatSlider("Creative", params.temperature, 0f..2f) {
                onParamsChange(params.copy(temperature = it))
            }
            CompactFloatSlider("Answer Focus Top_p", params.topP, 0.1f..1f) {
                onParamsChange(params.copy(topP = it))
            }
            CompactIntSlider("Can not get folder: %s: %s", params.topK, 0f..200f) {
                onParamsChange(params.copy(topK = it))
            }
            CompactFloatSlider("Min_p", params.minP, 0f..1f) {
                onParamsChange(params.copy(minP = it))
            }
            CompactFloatSlider("Repetition penalty", params.repeatPenalty, 1.0f..1.3f) {
                onParamsChange(params.copy(repeatPenalty = it))
            }
            CompactFloatSlider("There are penalties", params.presencePenalty, -2f..2f) {
                onParamsChange(params.copy(presencePenalty = it))
            }
            CompactFloatSlider("Frequency penalty", params.frequencyPenalty, -2f..2f) {
                onParamsChange(params.copy(frequencyPenalty = it))
            }
        }
    }
}

@Composable
private fun ParameterLayerTitle(title: String, description: String) {
    Column(
        modifier = Modifier.padding(top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        Text(
            description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ParameterSubsectionTitle(title: String, description: String) {
    Column(
        modifier = Modifier.padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        Text(
            description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun AdvancedChoiceChips(
    title: String,
    selected: String,
    choices: List<String>,
    labels: Map<String, String> = emptyMap(),
    onSelected: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        choices.chunked(4).forEach { rowChoices ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                rowChoices.forEach { choice ->
                    McaChip(
                        selected = selected == choice,
                        onClick = { onSelected(choice) },
                        label = { Text(labels[choice] ?: choice) }
                    )
                }
            }
        }
    }
}

@Composable
private fun AdvancedBooleanChips(
    title: String,
    value: Boolean,
    onValue: (Boolean) -> Unit
) {
    AdvancedChoiceChips(
        title = title,
        selected = if (value) "on" else "off",
        choices = listOf("on", "off"),
        labels = mapOf("on" to "On", "off" to "Close")
    ) { onValue(it == "on") }
}

@Composable
private fun CompactIntSlider(
    title: String,
    value: Int,
    range: ClosedFloatingPointRange<Float>,
    onValue: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("$title: $value", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        McaSlider(
            value = value.toFloat().coerceIn(range.start, range.endInclusive),
            onValueChange = { onValue(it.toInt()) },
            valueRange = range
        )
    }
}

@Composable
private fun ContextLengthEditor(
    value: Int,
    onValue: (Int) -> Unit
) {
    var exactText by remember { mutableStateOf(value.toString()) }
    val validation = validateContextLengthInput(exactText)

    LaunchedEffect(value) {
        if (validation.value != value) exactText = value.toString()
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(
            value = exactText,
            onValueChange = { input ->
                exactText = input
                validateContextLengthInput(input).value?.let { parsed ->
                    if (parsed != value) onValue(parsed)
                }
            },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            isError = validation.error != null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            label = { Text("Context length n_ctx (exact value)") },
            supportingText = {
                Text(
                    validation.error
                        ?: "MCA saves exact values. If llama.cpp needs to align its internal allocations, it keeps the values shown here."
                )
            }
        )
        Text(
            "Shortcut: ${contextLengthShortcutValue(nearestContextLengthShortcutStep(value))}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        McaSlider(
            value = nearestContextLengthShortcutStep(value).toFloat(),
            onValueChange = { position ->
                val shortcut = contextLengthShortcutValue(position.roundToInt())
                exactText = shortcut.toString()
                if (shortcut != value) onValue(shortcut)
            },
            valueRange = 0f..(CONTEXT_SHORTCUT_STEP_COUNT - 1).toFloat(),
            steps = CONTEXT_SHORTCUT_STEP_COUNT - 2
        )
        Text(
            "The slider provides a 2-fold shortcut for 128, 256, 512 .1048576; it can also provide any integer within the upper input range, e.g. 8190.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CompactFloatSlider(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValue: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("$title: ${"%.2f".format(value)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        McaSlider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValue,
            valueRange = range
        )
    }
}

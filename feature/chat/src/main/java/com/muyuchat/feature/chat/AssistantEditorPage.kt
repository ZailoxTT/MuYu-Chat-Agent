package com.muyuchat.feature.chat
import com.muyuchat.core.designsystem.McaButton
import com.muyuchat.core.designsystem.McaButtonStyle
import com.muyuchat.core.designsystem.McaChip
import com.muyuchat.core.designsystem.McaDialog
import com.muyuchat.core.designsystem.McaIcons

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import com.muyuchat.core.designsystem.McaChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.muyuchat.core.designsystem.McaIconButton
import com.muyuchat.core.engine.GenerationParamOverrideFields
import com.muyuchat.core.engine.GenerationParams
import com.muyuchat.core.engine.ReasoningMode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import com.muyuchat.core.designsystem.McaIconSize

private const val MAX_ASSISTANT_SYSTEM_PROMPT_CHARS = 12_000
private const val ASSISTANT_SAVE_DRAFT_PRESERVED_MESSAGE =
    "Your draft was kept. Wait for the current chat or image request to finish, then try saving again."

@Composable
internal fun AssistantEditorPage(
    assistant: AssistantUiItem?,
    memories: List<AssistantMemoryUiItem> = emptyList(),
    onBack: () -> Unit,
    selectedModelName: String?,
    selectedModelId: String?,
    selectedModelIsCloud: Boolean,
    modelGenerationPreset: GenerationParams = GenerationParams(),
    modelChoices: List<ChatModelChoice> = emptyList(),
    onDelete: (String) -> Unit,
    onSave: (AssistantEditorDraft) -> Boolean,
    onUpsertMemory: (assistantId: String, id: String?, scope: String, content: String) -> Deferred<Boolean> =
        { _, _, _, _ -> CompletableDeferred(false) },
    onDeleteMemory: (assistantId: String, id: String) -> Unit = { _, _ -> },
    modifier: Modifier = Modifier
) {
    val storedGenerationParams = assistant?.let { item ->
        modelGenerationPreset.copy(
            nPredict = item.nPredict,
            temperature = item.temperature,
            topK = item.topK,
            topP = item.topP,
            minP = item.minP,
            repeatPenalty = item.repeatPenalty,
            presencePenalty = item.presencePenalty,
            frequencyPenalty = item.frequencyPenalty,
            stopWords = item.stopWords,
            systemPrompt = item.systemPrompt,
            reasoningMode = item.reasoningMode,
            hideReasoning = item.reasoningMode == ReasoningMode.OFF
        )
    } ?: modelGenerationPreset
    val effectiveGenerationParams = assistant?.let { item ->
        GenerationParamOverrideFields.apply(
            modelGenerationPreset,
            storedGenerationParams,
            item.generationOverrideFields
        ).copy(systemPrompt = item.systemPrompt)
    } ?: modelGenerationPreset
    val assistantId = assistant?.id
    var name by remember(assistantId) { mutableStateOf(assistant?.name ?: "") }
    var avatar by remember(assistantId) { mutableStateOf(assistant?.avatar ?: "") }
    var tag by remember(assistantId) { mutableStateOf(assistant?.tag ?: "") }
    var prompt by remember(assistantId) {
        mutableStateOf((assistant?.systemPrompt ?: "").take(MAX_ASSISTANT_SYSTEM_PROMPT_CHARS))
    }
    var roleplayPresetId by remember(assistantId) {
        mutableStateOf(assistant?.let { RoleplayStylePresets.selectedPresetId(it.systemPrompt) })
    }
    var defaultModelMode by remember(assistantId) { mutableStateOf(assistant?.defaultModelMode ?: "follow_current") }
    var defaultModelId by remember(assistantId) { mutableStateOf(assistant?.defaultModelId) }
    var temperatureText by remember(assistantId) { mutableStateOf(effectiveGenerationParams.temperature.cleanParamText()) }
    var topPText by remember(assistantId) { mutableStateOf(effectiveGenerationParams.topP.cleanParamText()) }
    var topKText by remember(assistantId) { mutableStateOf(effectiveGenerationParams.topK.toString()) }
    var minPText by remember(assistantId) { mutableStateOf(effectiveGenerationParams.minP.cleanParamText()) }
    var repeatPenaltyText by remember(assistantId) { mutableStateOf(effectiveGenerationParams.repeatPenalty.cleanParamText()) }
    var presencePenaltyText by remember(assistantId) { mutableStateOf(effectiveGenerationParams.presencePenalty.cleanParamText()) }
    var frequencyPenaltyText by remember(assistantId) { mutableStateOf(effectiveGenerationParams.frequencyPenalty.cleanParamText()) }
    var nPredictText by remember(assistantId) { mutableStateOf(effectiveGenerationParams.nPredict.toString()) }
    var stopWordsText by remember(assistantId) { mutableStateOf(JSONArray(effectiveGenerationParams.stopWords).toString()) }
    var reasoningMode by remember(assistantId) { mutableStateOf(effectiveGenerationParams.reasoningMode) }
    var memoryEnabled by remember(assistantId) { mutableStateOf(assistant?.memoryEnabled ?: false) }
    var memorySummaryIntervalText by remember(assistantId) {
        mutableStateOf((assistant?.memorySummaryInterval ?: 12).coerceIn(2, 100).toString())
    }
    var showMemoryManager by remember(assistantId) { mutableStateOf(false) }
    var webSearchEnabled by remember(assistantId) { mutableStateOf(assistant?.webSearchEnabled ?: false) }
    var fileContextEnabled by remember(assistantId) { mutableStateOf(assistant?.fileContextEnabled ?: true) }
    var roleplayPresetMenuExpanded by rememberSaveable { mutableStateOf(false) }
    var modelPickerOpen by rememberSaveable(assistantId) { mutableStateOf(false) }
    var presetImportMessage by rememberSaveable(assistantId) { mutableStateOf<String?>(null) }
    var presetImporting by rememberSaveable(assistantId) { mutableStateOf(false) }
    var advancedSamplingExpanded by rememberSaveable(assistantId) { mutableStateOf(false) }
    var saveError by rememberSaveable(assistantId) { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val presetImportScope = rememberCoroutineScope()
    val presetPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            presetImporting = true
            presetImportMessage = "Reading Tavern preset…"
            presetImportScope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val json = requireNotNull(context.contentResolver.openInputStream(uri)) {
                            "Could not open the selected preset file."
                        }.use { stream -> readSillyTavernPresetJson(stream) }
                        SillyTavernPresetCodec.parse(
                            rawJson = json,
                            fallbackName = uri.lastPathSegment?.substringAfterLast('/') ?: "Tavern preset"
                        )
                    }
                }
                result.onSuccess { preset ->
                    temperatureText = preset.temperature?.cleanParamText() ?: temperatureText
                    topPText = preset.topP?.cleanParamText() ?: topPText
                    topKText = preset.topK?.toString() ?: topKText
                    minPText = preset.minP?.cleanParamText() ?: minPText
                    repeatPenaltyText = preset.repeatPenalty?.cleanParamText() ?: repeatPenaltyText
                    presencePenaltyText = preset.presencePenalty?.cleanParamText() ?: presencePenaltyText
                    frequencyPenaltyText = preset.frequencyPenalty?.cleanParamText() ?: frequencyPenaltyText
                    nPredictText = preset.maxTokens?.coerceIn(16, 65_536)?.toString() ?: nPredictText
                    preset.stopWords?.let { stopWordsText = JSONArray(it).toString() }
                    preset.promptAppendix?.let { appendix ->
                        prompt = SillyTavernPresetCodec.mergePromptAppendix(prompt, appendix)
                    }
                    advancedSamplingExpanded = true
                    presetImportMessage = buildString {
                        append("Imported Tavern sampling parameters: ").append(preset.name)
                        if (preset.promptAppendix != null) {
                            append(". Added the plain-text prompt instructions.")
                        } else if (preset.ignoredPromptFields.isNotEmpty()) {
                            append(". Kept the model’s original chat template.")
                        }
                    }
                }.onFailure { error ->
                    presetImportMessage = "Tavern preset import failed: ${error.message ?: "Select a generation settings JSON file."}"
                }
                presetImporting = false
            }
        }
    }
    fun buildDraft(id: String?, draftName: String = name): AssistantEditorDraft {
        val parsedTemperature = temperatureText.toAssistantFloat(effectiveGenerationParams.temperature, 0f, 2f)
        val parsedTopP = topPText.toAssistantFloat(effectiveGenerationParams.topP, 0f, 1f)
        val parsedNPredict = nPredictText.toAssistantInt(effectiveGenerationParams.nPredict, 16, 65_536)
        val parsedTopK = topKText.toAssistantInt(effectiveGenerationParams.topK, 0, 1000)
        val parsedMinP = minPText.toAssistantFloat(effectiveGenerationParams.minP, 0f, 1f)
        val parsedRepeatPenalty = repeatPenaltyText.toAssistantFloat(effectiveGenerationParams.repeatPenalty, 0.5f, 2f)
        val parsedPresencePenalty = presencePenaltyText.toAssistantFloat(effectiveGenerationParams.presencePenalty, -2f, 2f)
        val parsedFrequencyPenalty = frequencyPenaltyText.toAssistantFloat(effectiveGenerationParams.frequencyPenalty, -2f, 2f)
        val parsedStopWords = stopWordsText.toAssistantStopWords(effectiveGenerationParams.stopWords)
        val draftParams = modelGenerationPreset.copy(
            temperature = parsedTemperature,
            topP = parsedTopP,
            nPredict = parsedNPredict,
            topK = parsedTopK,
            minP = parsedMinP,
            repeatPenalty = parsedRepeatPenalty,
            presencePenalty = parsedPresencePenalty,
            frequencyPenalty = parsedFrequencyPenalty,
            stopWords = parsedStopWords,
            reasoningMode = reasoningMode
        )
        return AssistantEditorDraft(
            id = id,
            name = draftName,
            avatar = avatar,
            tag = tag,
            systemPrompt = prompt,
            defaultModelMode = defaultModelMode,
            defaultModelId = defaultModelId,
            temperature = parsedTemperature,
            topP = parsedTopP,
            nPredict = parsedNPredict,
            reasoningMode = reasoningMode,
            memoryEnabled = memoryEnabled,
            memorySummaryInterval = memorySummaryIntervalText.toAssistantInt(assistant?.memorySummaryInterval ?: 12, 2, 100),
            webSearchEnabled = webSearchEnabled,
            fileContextEnabled = fileContextEnabled,
            topK = parsedTopK,
            minP = parsedMinP,
            repeatPenalty = parsedRepeatPenalty,
            presencePenalty = parsedPresencePenalty,
            frequencyPenalty = parsedFrequencyPenalty,
            stopWords = parsedStopWords,
            generationOverrideFields = GenerationParamOverrideFields.changedSemanticFields(
                modelGenerationPreset,
                draftParams
            )
        )
    }

    fun useModelPresetGenerationParams() {
        temperatureText = modelGenerationPreset.temperature.cleanParamText()
        topPText = modelGenerationPreset.topP.cleanParamText()
        topKText = modelGenerationPreset.topK.toString()
        minPText = modelGenerationPreset.minP.cleanParamText()
        repeatPenaltyText = modelGenerationPreset.repeatPenalty.cleanParamText()
        presencePenaltyText = modelGenerationPreset.presencePenalty.cleanParamText()
        frequencyPenaltyText = modelGenerationPreset.frequencyPenalty.cleanParamText()
        nPredictText = modelGenerationPreset.nPredict.toString()
        stopWordsText = JSONArray(modelGenerationPreset.stopWords).toString()
        reasoningMode = modelGenerationPreset.reasoningMode
    }

    fun submitDraft(draft: AssistantEditorDraft, closeOnSuccess: Boolean) {
        saveError = null
        if (!onSave(draft)) {
            saveError = ASSISTANT_SAVE_DRAFT_PRESERVED_MESSAGE
            return
        }
        if (closeOnSuccess) onBack()
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            // Shared icon button: same 48dp target and 24dp glyph as the previous IconButton,
            // now with the layer-phase press weight; the accessible name stays on the button.
            McaIconButton(
                contentDescription = "Back to assistants",
                onClick = onBack,
                glyphSize = McaIconSize.L
            ) {
                Icon(McaIcons.Back, contentDescription = null)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(if (assistant == null) "New assistant" else "Edit assistant", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Character card, prompt, default model, and generation parameters", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 88.dp)
        ) {
                item {
                    Text("Basic information", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = avatar,
                            onValueChange = { avatar = it.take(4) },
                            label = { Text("Avatar") },
                            singleLine = true,
                            modifier = Modifier.weight(0.72f)
                        )
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Assistant Name") },
                            singleLine = true,
                            modifier = Modifier.weight(1.28f)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = tag,
                        onValueChange = { tag = it.take(24) },
                        label = { Text("Label") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                item {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Roleplay style", style = MaterialTheme.typography.labelMedium)
                            Text(
                                "Style description adds editable hints and sets a shorter upper limit for moving-end output.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Box {
                            McaButton(style = McaButtonStyle.Text,onClick = { roleplayPresetMenuExpanded = true }) {
                                Text(
                                    RoleplayStylePresets.all.firstOrNull { it.id == roleplayPresetId }?.name
                                        ?: "Select preset"
                                )
                            }
                            DropdownMenu(
                                expanded = roleplayPresetMenuExpanded,
                                onDismissRequest = { roleplayPresetMenuExpanded = false }
                            ) {
                                RoleplayStylePresets.all.forEach { preset ->
                                    DropdownMenuItem(
                                        text = { Text(preset.name) },
                                        onClick = {
                                            roleplayPresetMenuExpanded = false
                                            roleplayPresetId = preset.id
                                            prompt = RoleplayStylePresets.withPresetPrompt(prompt, preset)
                                            temperatureText = preset.temperature.cleanParamText()
                                            topPText = preset.topP.cleanParamText()
                                            topKText = preset.topK.toString()
                                            repeatPenaltyText = preset.repeatPenalty.cleanParamText()
                                            nPredictText = preset.maxTokens.toString()
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Remove Style Description") },
                                    onClick = {
                                        roleplayPresetMenuExpanded = false
                                        roleplayPresetId = null
                                        prompt = RoleplayStylePresets.withPresetPrompt(prompt, null)
                                    }
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = prompt,
                        onValueChange = {
                            prompt = it.take(MAX_ASSISTANT_SYSTEM_PROMPT_CHARS)
                            roleplayPresetId = RoleplayStylePresets.selectedPresetId(prompt)
                        },
                        label = { Text("System prompt") },
                        minLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )
                    McaButton(style = McaButtonStyle.Text,onClick = {
                        prompt = GenerationParams().systemPrompt
                        roleplayPresetId = null
                    }) {
                        Text("Restore default hints")
                    }
                }
                item {
                    Text("Default Model", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    // 2.0x font: the two binding labels can exceed one line; FlowRow wraps them
                    // while 1.0x keeps the original single row and 8dp gap.
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        McaChip(
                            selected = defaultModelMode == "follow_current",
                            onClick = {
                                defaultModelMode = "follow_current"
                                defaultModelId = null
                            },
                            label = { Text("Follow Current") }
                        )
                        McaChip(
                            selected = defaultModelMode != "follow_current",
                            enabled = selectedModelId != null,
                            onClick = {
                                defaultModelMode = if (selectedModelIsCloud) "cloud" else "local"
                                defaultModelId = selectedModelId
                            },
                            label = {
                                Text(
                                    when (defaultModelMode) {
                                        "cloud" -> "The clouds are bound"
                                        "local" -> "Locally bound"
                                        else -> if (selectedModelIsCloud) "Tie Current Cloud" else "Bind Current Local"
                                    }
                                )
                            }
                        )
                    }
                    Text(
                        when {
                            defaultModelMode == "follow_current" -> "Toggle to the assistant to continue using the current chat page model."
                            defaultModelId.isNullOrBlank() -> "The current binding is missing a model. Select the available model first on the chat page."
                            else -> "Toggle to the assistant 's priority: ${assistant?.modelSummary ?: selectedModelName ?: "Bind Model"}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (modelChoices.isNotEmpty()) {
                        McaButton(style = McaButtonStyle.Text, onClick = { modelPickerOpen = true }) {
                            Text(if (defaultModelMode == "follow_current") "Select the default model from the model list" else "Replace bound models")
                        }
                    }
                }
                item {
                    Text("Capabilities", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        McaChip(selected = memoryEnabled, onClick = { memoryEnabled = !memoryEnabled }, label = { Text("Memory") })
                        McaChip(selected = webSearchEnabled, onClick = { webSearchEnabled = !webSearchEnabled }, label = { Text("Web search") })
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    // 2.0x font: the second capability row is the one that overflows; FlowRow
                    // keeps its 1.0x single line intact and only wraps when needed.
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        McaChip(selected = fileContextEnabled, onClick = { fileContextEnabled = !fileContextEnabled }, label = { Text("Document Context") })
                        McaChip(selected = false, onClick = {}, enabled = false, label = { Text("Local Tools Preset") })
                    }
                    if (memoryEnabled) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = memorySummaryIntervalText,
                            onValueChange = { value -> memorySummaryIntervalText = value.filter(Char::isDigit).take(3) },
                            label = { Text("Summarizing in several rounds") },
                            supportingText = { Text("2 - 100 rounds") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (assistant != null) {
                        McaButton(style = McaButtonStyle.Text,onClick = { showMemoryManager = true }) {
                            Icon(McaIcons.Psychology, contentDescription = null, modifier = Modifier.size(McaIconSize.S))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Manage Memory")
                        }
                    }
                }
                item {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Generation parameters",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        McaButton(style = McaButtonStyle.Outlined,
                            onClick = { presetPicker.launch(arrayOf("*/*")) },
                            enabled = !presetImporting,
                            // 2.0x font: keep the 40dp minimum, allow the button to grow.
                            modifier = Modifier.heightIn(min = 40.dp)
                        ) {
                            if (presetImporting) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text(if (presetImporting) "Reading" else "Import Tavern preset")
                        }
                    }
                    Text(
                        "Unmodified fields follow current model presets; modified fields are covered as role cards.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    McaButton(style = McaButtonStyle.Text, onClick = ::useModelPresetGenerationParams) {
                        Text("Use model presets")
                    }
                    presetImportMessage?.let { message ->
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = if ((message.contains("失败") || message.contains("failed", ignoreCase = true))) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        "Supports the typature, Top_p/top_k, Min_p, Rep_pen, Penalties, max_length/ max_tokens and stop; model templates, prompt_order, macros and other unsupported fields are ignored.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = temperatureText,
                            onValueChange = { temperatureText = it },
                            label = { Text("Temperature") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = topPText,
                            onValueChange = { topPText = it },
                            label = { Text("top_p") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = nPredictText,
                        onValueChange = { nPredictText = it },
                        label = { Text("Output Length") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    McaButton(style = McaButtonStyle.Text,onClick = { advancedSamplingExpanded = !advancedSamplingExpanded }) {
                        Text(if (advancedSamplingExpanded) "Collect advanced sampling parameters" else "Advanced sampling parameters")
                    }
                    if (advancedSamplingExpanded) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = topKText,
                                onValueChange = { topKText = it },
                                label = { Text("top_k") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = minPText,
                                onValueChange = { minPText = it },
                                label = { Text("min_p") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = repeatPenaltyText,
                                onValueChange = { repeatPenaltyText = it },
                                label = { Text("Repetition penalty") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = presencePenaltyText,
                                onValueChange = { presencePenaltyText = it },
                                label = { Text("presence") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = frequencyPenaltyText,
                                onValueChange = { frequencyPenaltyText = it },
                                label = { Text("frequency") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = stopWordsText,
                                onValueChange = { stopWordsText = it.take(4096) },
                                label = { Text("Stopword JSON array") },
                                placeholder = { Text("[\"<END>\", \"\\nUser:\"]") },
                                minLines = 2,
                                maxLines = 4,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        ReasoningMode.entries.forEach { mode ->
                            McaChip(
                                selected = reasoningMode == mode,
                                onClick = { reasoningMode = mode },
                                label = { Text(mode.label) }
                            )
                        }
                    }
                    Text(
                        "The assistant saves only generation parameters; context, thread and native loading parameters are in the current model configuration.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                item {
                    Text("Character card", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        McaButton(style = McaButtonStyle.Text,
                            onClick = {
                                val copyName = name.trim().ifBlank { assistant?.name ?: "Unnamed Assistant" }.let { "$it Copy" }
                                submitDraft(buildDraft(null, copyName), closeOnSuccess = false)
                            },
                            enabled = assistant != null,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Copy as New Assistant")
                        }
                        McaButton(style = McaButtonStyle.Text,
                            onClick = { assistant?.id?.let(onDelete) },
                            enabled = assistant != null && assistant.id != "default",
                            modifier = Modifier.weight(1f)
                        ) {
                            val deletable = assistant != null && assistant.id != "default"
                            // Disabled delete inherits the Material3 disabled content colour
                            // instead of looking like the normal destructive action.
                            Text(
                                "Remove Assistant",
                                color = if (deletable) MaterialTheme.colorScheme.error else LocalContentColor.current
                            )
                        }
                    }
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(10.dp)) {
                saveError?.let { message ->
                    Text(
                        message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    McaButton(style = McaButtonStyle.Text,
                        onClick = onBack,
                        // 2.0x font: keep the 48dp minimum, allow the button to grow.
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Text("Cancel")
                    }
                    McaButton(style = McaButtonStyle.Primary,
                        onClick = { submitDraft(buildDraft(assistant?.id), closeOnSuccess = true) },
                        // Same 2.0x rule for the primary action.
                        modifier = Modifier.weight(1.45f).heightIn(min = 48.dp),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text("Save")
                    }
                }
            }
        }
        if (showMemoryManager && assistant != null) {
            AssistantMemoryManagerDialog(
                assistant = assistant,
                memories = memories,
                onDismiss = { showMemoryManager = false },
                onUpsert = onUpsertMemory,
                onDelete = onDeleteMemory
            )
        }
        if (modelPickerOpen) {
            McaDialog(
                onDismissRequest = { modelPickerOpen = false },
                title = { Text("Select Default Model", fontWeight = FontWeight.Bold) },
                text = {
                    // Cloud ids carry the choice prefix here; the save path strips it, exactly
                    // like the "绑定当前云端" chip that binds the chat page's active model.
                    LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                        items(modelChoices, key = { it.id }) { choice ->
                            val bound = defaultModelId == choice.id && defaultModelMode != "follow_current"
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        defaultModelMode = if (choice.cloud) "cloud" else "local"
                                        defaultModelId = choice.id
                                        modelPickerOpen = false
                                    }
                                    .padding(vertical = 10.dp, horizontal = 4.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        choice.displayName,
                                        fontWeight = if (bound) FontWeight.Bold else FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (bound) {
                                        Text("Current binding", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                Text(
                                    listOfNotNull(choice.quant, choice.subtitle.takeIf { it.isNotBlank() })
                                        .joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    McaButton(style = McaButtonStyle.Text, onClick = { modelPickerOpen = false }) {
                        Text("Cancel")
                    }
                }
            )
        }
}

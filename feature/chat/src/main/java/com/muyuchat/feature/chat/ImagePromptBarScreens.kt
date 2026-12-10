package com.muyuchat.feature.chat
import com.muyuchat.core.designsystem.McaButton
import com.muyuchat.core.designsystem.McaButtonStyle
import com.muyuchat.core.designsystem.McaIcons

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.currentCoroutineContext
import com.muyuchat.core.designsystem.McaMotion
import com.muyuchat.core.designsystem.mcaPressScale
import com.muyuchat.core.designsystem.rememberMcaHaptics
import com.muyuchat.core.designsystem.McaIconSize

// P9/S6：从 ImageWorkspaceScreens.kt 尾部等值移出的生图提示栏与 prompt-token 测量簇。
// 原样逐字迁移，未做行为改动；两个跨区入口 @Composable 按协议提升为 internal。
private const val IMAGE_PROMPT_TOKEN_MEASUREMENT_DEBOUNCE_MILLIS = 250L

private sealed interface ImagePromptTokenUiState {
    data object Unavailable : ImagePromptTokenUiState
    data object Measuring : ImagePromptTokenUiState
    data class Measured(val value: ImagePromptTokenMeasurement) : ImagePromptTokenUiState
}

private data class ImagePromptTokenPublication(
    val modelId: String,
    val prompt: String,
    val measurement: ImagePromptTokenMeasurement?,
)

@Composable
private fun rememberImagePromptTokenUiState(
    modelId: String?,
    prompt: String,
    onMeasureTokens: (suspend (
        modelId: String,
        prompt: String,
    ) -> ImagePromptTokenMeasurement?)?,
): ImagePromptTokenUiState {
    val normalizedModelId = modelId?.trim()?.takeIf(String::isNotEmpty)
    val latestMeasurer by rememberUpdatedState(onMeasureTokens)
    var publication by remember { mutableStateOf<ImagePromptTokenPublication?>(null) }

    LaunchedEffect(normalizedModelId, prompt, onMeasureTokens != null) {
        val selectedModelId = normalizedModelId
        val measurer = latestMeasurer
        if (selectedModelId == null || measurer == null) {
            publication = null
            return@LaunchedEffect
        }
        if (prompt.isBlank()) {
            publication = null
            return@LaunchedEffect
        }

        delay(IMAGE_PROMPT_TOKEN_MEASUREMENT_DEBOUNCE_MILLIS)
        val measured = try {
            measurer(selectedModelId, prompt)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        currentCoroutineContext().ensureActive()
        publication = ImagePromptTokenPublication(
            modelId = selectedModelId,
            prompt = prompt,
            measurement = measured?.copy(
                overflowOffset = measured.overflowOffset?.takeIf { offset ->
                    offset <= prompt.length
                },
            ),
        )
    }

    if (normalizedModelId == null || onMeasureTokens == null) {
        return ImagePromptTokenUiState.Unavailable
    }
    // Match Local Dream's empty-field behavior: do not surface BOS/EOS-only
    // counts or a transient spinner before the user has entered a prompt.
    if (prompt.isBlank()) {
        return ImagePromptTokenUiState.Unavailable
    }
    val current = publication
    if (current == null || current.modelId != normalizedModelId || current.prompt != prompt) {
        return ImagePromptTokenUiState.Measuring
    }
    return current.measurement
        ?.let { ImagePromptTokenUiState.Measured(it) }
        ?: ImagePromptTokenUiState.Unavailable
}

private val ImagePromptTokenUiState.measurementOrNull: ImagePromptTokenMeasurement?
    get() = (this as? ImagePromptTokenUiState.Measured)?.value

private class ImagePromptOverflowVisualTransformation(
    private val overflowOffset: Int,
    private val overflowColor: Color,
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val start = overflowOffset.coerceIn(0, text.length)
        if (start >= text.length) return TransformedText(text, OffsetMapping.Identity)
        return TransformedText(
            text = buildAnnotatedString {
                append(text)
                addStyle(SpanStyle(color = overflowColor), start, text.length)
            },
            offsetMapping = OffsetMapping.Identity,
        )
    }
}

@Composable
private fun imagePromptVisualTransformation(
    tokenState: ImagePromptTokenUiState,
): VisualTransformation {
    val measurement = tokenState.measurementOrNull
    val overflowColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    return remember(measurement, overflowColor) {
        val overflowOffset = measurement
            ?.takeIf(ImagePromptTokenMeasurement::overflows)
            ?.overflowOffset
        if (overflowOffset == null) {
            VisualTransformation.None
        } else {
            ImagePromptOverflowVisualTransformation(overflowOffset, overflowColor)
        }
    }
}

@Composable
private fun ImagePromptTokenStatus(
    state: ImagePromptTokenUiState,
    showUnavailable: Boolean,
    modifier: Modifier = Modifier,
) {
    val measurement = state.measurementOrNull
    val unavailable = state == ImagePromptTokenUiState.Unavailable && showUnavailable
    val overflowCount = measurement
        ?.takeIf(ImagePromptTokenMeasurement::overflows)
        ?.let { it.count - it.maxTokens }
    val label = when {
        state == ImagePromptTokenUiState.Measuring -> "Calculating Token…"
        unavailable -> "Token statistics are not available for the time being"
        measurement == null -> null
        overflowCount != null && !measurement.exact ->
            "Approximately ${measurement.count} / ${measurement.maxTokens} Token... probably beyond"
        overflowCount != null ->
            "Excess $overflowCount Token ${measurement.count} / ${measurement.maxTokens}"
        !measurement.exact -> "Approximately ${measurement.count} / ${measurement.maxTokens} Token"
        else -> "${measurement.count} / ${measurement.maxTokens} Token"
    } ?: return
    val accessibilityLabel = when {
        state == ImagePromptTokenUiState.Unavailable ->
            "The current model cannot be counted token; model integrity and hint language are still checked before generation"
        overflowCount != null && measurement.exact == false ->
            "The hint is estimated to be ${measurement.count} Token, model declared maximum ${measurement.maxTokens} could be more than"
        overflowCount != null ->
            "The hint exceeds the maximum of the model $overflowCount Token, current ${measurement.count}, cap ${measurement.maxTokens}"
        measurement?.exact == false ->
            "Token Number of Phrases ${measurement.count}, the model states the ceiling ${measurement.maxTokens}"
        measurement != null ->
            "Token Numbers ${measurement.count}, cap ${measurement.maxTokens}"
        else -> "Using model Tokenizer to calculate the exact length of the hint"
    }

    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = if (overflowCount != null) {
            MaterialTheme.colorScheme.error
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = modifier.semantics {
            stateDescription = accessibilityLabel
            if (overflowCount != null || unavailable) liveRegion = LiveRegionMode.Polite
        },
    )
}

@Composable
// P9/S6: private→internal（跨文件被 ImageWorkspaceScreens 复合区引用的 @Composable 入口）
internal fun ImageNegativePromptTagField(
    value: String,
    onValueChange: (String) -> Unit,
    modelId: String?,
    onMeasureTokens: (suspend (
        modelId: String,
        prompt: String,
    ) -> ImagePromptTokenMeasurement?)?,
    modifier: Modifier = Modifier
) {
    val editHistory = remember { ImagePromptEditHistory() }
    var fieldValue by remember {
        mutableStateOf(TextFieldValue(value, TextRange(value.length)))
    }
    var focused by remember { mutableStateOf(false) }

    LaunchedEffect(value) {
        if (value != fieldValue.text) {
            fieldValue = TextFieldValue(value, TextRange(value.length))
            editHistory.replace()
        }
    }

    val tokenState = rememberImagePromptTokenUiState(modelId, fieldValue.text, onMeasureTokens)
    val tokenOverflow = tokenState.measurementOrNull?.overflows == true

    fun commitFieldValue(next: TextFieldValue) {
        fieldValue = next
        if (next.text != value) onValueChange(next.text)
    }

    fun applyFieldValue(next: TextFieldValue) {
        if (next.text != fieldValue.text) editHistory.recordContinuous(fieldValue)
        commitFieldValue(next)
    }

    fun applyDiscreteFieldValue(next: TextFieldValue) {
        if (next.text != fieldValue.text) editHistory.recordDiscrete(fieldValue)
        commitFieldValue(next)
    }

    Column(modifier = modifier) {
        OutlinedTextField(
            value = fieldValue,
            onValueChange = ::applyFieldValue,
            label = { Text("Negative prompt") },
            placeholder = { Text("Use model default for empty") },
            minLines = 2,
            maxLines = 4,
            isError = tokenOverflow,
            visualTransformation = VisualTransformation.None,
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused }
        )
        ImagePromptTokenStatus(
            state = tokenState,
            showUnavailable = fieldValue.text.isNotBlank(),
            modifier = Modifier
                .align(Alignment.End)
                .padding(top = 4.dp, end = 4.dp),
        )
    }
}

@Composable
// P9/S6: private→internal（跨文件被 ImageWorkspaceScreens 复合区引用的 @Composable 入口）
internal fun ImagePromptBar(
    prompt: String,
    onPromptChange: (String) -> Unit,
    modelId: String?,
    onMeasureTokens: (suspend (
        modelId: String,
        prompt: String,
    ) -> ImagePromptTokenMeasurement?)?,
    onOpenPhoto: () -> Unit,
    onSubmit: () -> Unit,
    placeholder: String = "Description Image",
    isGenerating: Boolean = false,
    onStop: () -> Unit = {},
    onTranslatePrompt: (suspend (String) -> String)? = null,
    negativePrompt: String = "",
    onNegativePromptChange: (String) -> Unit = {},
    onTranslateNegativePrompt: (suspend (String) -> String)? = null,
    modifier: Modifier = Modifier
) {
    val darkTheme = isSystemInDarkTheme()
    val inputShellColor = if (darkTheme) MaterialTheme.colorScheme.surface else McaInputShell
    val inputFieldColor = if (darkTheme) MaterialTheme.colorScheme.surfaceVariant else McaInputField
    val inputIconSurfaceColor = if (darkTheme) MaterialTheme.colorScheme.surfaceVariant else McaInputIconSurface
    val inputTextColor = if (darkTheme) MaterialTheme.colorScheme.onSurface else McaInputText
    val inputPlaceholderColor = if (darkTheme) MaterialTheme.colorScheme.onSurfaceVariant else McaInputPlaceholder
    val editHistory = remember { ImagePromptEditHistory() }
    var fieldValue by remember {
        mutableStateOf(TextFieldValue(prompt, TextRange(prompt.length)))
    }
    var focused by remember { mutableStateOf(false) }
    var translationSource by remember { mutableStateOf<String?>(null) }
    var translationPreview by remember { mutableStateOf<String?>(null) }
    var translationError by remember { mutableStateOf<String?>(null) }
    var translationBusy by remember { mutableStateOf(false) }
    var negativeTranslationBusy by remember { mutableStateOf(false) }
    var translationJob by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()

    fun clearStaleTranslation(nextText: String) {
        if (translationSource != nextText) {
            translationJob?.cancel()
            translationSource = null
            translationPreview = null
            translationError = null
        }
    }

    LaunchedEffect(prompt) {
        if (prompt != fieldValue.text) {
            fieldValue = TextFieldValue(prompt, TextRange(prompt.length))
            editHistory.replace()
            clearStaleTranslation(prompt)
        }
    }

    val tokenState = rememberImagePromptTokenUiState(modelId, fieldValue.text, onMeasureTokens)
    val tokenOverflow = tokenState.measurementOrNull?.overflows == true

    fun commitFieldValue(next: TextFieldValue) {
        if (next.text != fieldValue.text) clearStaleTranslation(next.text)
        fieldValue = next
        if (next.text != prompt) onPromptChange(next.text)
    }

    fun applyFieldValue(next: TextFieldValue) {
        if (next.text != fieldValue.text) editHistory.recordContinuous(fieldValue)
        commitFieldValue(next)
    }

    fun applyDiscreteFieldValue(next: TextFieldValue) {
        if (next.text != fieldValue.text) editHistory.recordDiscrete(fieldValue)
        commitFieldValue(next)
    }

    val haptics = rememberMcaHaptics()
    Column(modifier = modifier.fillMaxWidth()) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            color = inputShellColor,
            shape = RoundedCornerShape(36.dp),
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
            shadowElevation = 4.dp
        ) {
            Row(
                modifier = Modifier.padding(7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val photoInteraction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .mcaPressScale(photoInteraction)
                        .clip(CircleShape)
                        .background(inputIconSurfaceColor)
                        .clickable(
                            interactionSource = photoInteraction,
                            indication = ripple(bounded = true),
                            onClick = {
                                haptics.tick()
                                onOpenPhoto()
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        McaIcons.Image,
                        contentDescription = "Add Picture",
                        modifier = Modifier.size(McaIconSize.M),
                        tint = McaPrimaryBlue
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .animateContentSize(animationSpec = McaMotion.sizeChangePx),
                    color = inputFieldColor,
                    shape = RoundedCornerShape(24.dp),
                    border = if (tokenOverflow) {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                    } else {
                        BorderStroke(
                            0.5.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (darkTheme) 0.40f else 0.28f)
                        )
                    },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 16.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
                        ) {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                if (fieldValue.text.isBlank()) {
                                    Text(
                                        placeholder,
                                        color = inputPlaceholderColor,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = 15.sp,
                                            lineHeight = 20.sp
                                        )
                                    )
                                }
                                BasicTextField(
                                    value = fieldValue,
                                    onValueChange = ::applyFieldValue,
                                    maxLines = 3,
                                    visualTransformation = VisualTransformation.None,
                                    textStyle = TextStyle(
                                        color = inputTextColor,
                                        fontSize = 15.sp,
                                        lineHeight = 20.sp
                                    ),
                                    cursorBrush = SolidColor(McaPrimaryBlue),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("image.prompt.editor")
                                        .onFocusChanged { focused = it.isFocused }
                                )
                            }
                            ImagePromptTokenStatus(
                                state = tokenState,
                                showUnavailable = fieldValue.text.isNotBlank(),
                                modifier = Modifier
                                    .align(Alignment.End)
                                    .padding(top = 2.dp),
                            )
                        }
                    }
                }
                if (fieldValue.text.containsHanScriptForTranslationUi() && onTranslatePrompt != null) {
                    McaButton(style = McaButtonStyle.Text,
                        hapticsEnabled = false,
                        onClick = {
                            if (isGenerating) return@McaButton
                            haptics.tick()
                            if (translationBusy) {
                                translationJob?.cancel()
                                return@McaButton
                            }
                            val source = fieldValue.text
                            val translate = onTranslatePrompt
                            translationSource = source
                            translationJob = scope.launch {
                                translationBusy = true
                                translationError = null
                                try {
                                    val translated = translate(source)
                                    if (fieldValue.text == source) {
                                        translationSource = source
                                        translationPreview = translated
                                    }
                                } catch (cancelled: CancellationException) {
                                    throw cancelled
                                } catch (error: Exception) {
                                    if (fieldValue.text == source) {
                                        translationError = error.message ?: "Hy-MT2 translation failed, please try again."
                                    }
                                } finally {
                                    translationBusy = false
                                    translationJob = null
                                }
                            }
                        },
                        enabled = !isGenerating && !negativeTranslationBusy,
                        modifier = Modifier
                            .height(40.dp)
                            .testTag("image.prompt.translate")
                            .semantics { contentDescription = if (translationBusy) "Cancel Translation" else "Translation into English" },
                        contentPadding = PaddingValues(horizontal = 4.dp)
                    ) {
                        if (translationBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(Modifier.width(2.dp))
                            Text("Cancel", style = MaterialTheme.typography.labelMedium)
                        } else {
                            Icon(
                                McaIcons.Translate,
                                contentDescription = null,
                                modifier = Modifier.size(McaIconSize.Optical.Inline)
                            )
                            Spacer(Modifier.width(2.dp))
                            Text("Translation into English", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                val submitInteraction = remember { MutableInteractionSource() }
                FloatingActionButton(
                    onClick = {
                        when {
                            isGenerating -> {
                                haptics.stop()
                                onStop()
                            }
                            !translationBusy && !negativeTranslationBusy -> {
                                if (prompt.isNotBlank()) haptics.confirm() else haptics.tick()
                                onSubmit()
                            }
                            // 原项目经穷尽枚举分派（ChatScreen.kt:11451-11454）：
                            // 只要不在生成中即走 SUBMIT -> onSubmit()，不因翻译忙标志而静默。
                            // 此处补全兜底，保持与原项目一致的行为（避免标志卡 true 时点击完全无反应）。
                            else -> {
                                if (prompt.isNotBlank()) haptics.confirm() else haptics.tick()
                                onSubmit()
                            }
                        }
                    },
                    containerColor = when {
                        isGenerating -> McaPrimaryBlue
                        prompt.isBlank() -> if (darkTheme) {
                            MaterialTheme.colorScheme.surfaceVariant
                        } else {
                            Color(0xFFE5ECF8)
                        }
                        else -> McaPrimaryBlue
                    },
                    elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 0.dp),
                    shape = CircleShape,
                    interactionSource = submitInteraction,
                    modifier = Modifier
                        .size(48.dp)
                        .mcaPressScale(submitInteraction)
                        .testTag(if (isGenerating) "image.stop" else "image.generate")
                ) {
                    Crossfade(
                        targetState = isGenerating,
                        animationSpec = McaMotion.sizeChange,
                        label = "imagePromptPrimaryAction"
                    ) { generating ->
                        if (generating) {
                            Icon(McaIcons.Stop, contentDescription = "Stop Generating", tint = Color.White)
                        } else {
                            Icon(
                                McaIcons.Send,
                                contentDescription = "Generate image",
                                tint = if (prompt.isBlank()) inputPlaceholderColor else Color.White
                            )
                        }
                    }
                }
            }
        }
        translationError?.let { error ->
            Text(
                error,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 2.dp)
                    .testTag("image.prompt.translation.error"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        if (translationSource == fieldValue.text && translationPreview != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 18.dp, bottom = 4.dp)
                    .testTag("image.prompt.translation.preview"),
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "English translation",
                        style = MaterialTheme.typography.labelSmall,
                        color = McaPrimaryBlue
                    )
                    BasicTextField(
                        value = translationPreview.orEmpty(),
                        onValueChange = { translationPreview = it },
                        modifier = Modifier.fillMaxWidth().testTag("image.prompt.translation.draft"),
                        textStyle = MaterialTheme.typography.bodySmall.copy(
                            color = if (darkTheme) MaterialTheme.colorScheme.onSurface else McaInputText
                        ),
                        cursorBrush = SolidColor(McaPrimaryBlue),
                        maxLines = 4
                    )
                }
                McaButton(style = McaButtonStyle.Text,
                    onClick = {
                        val translated = translationPreview.orEmpty()
                        applyDiscreteFieldValue(TextFieldValue(translated, TextRange(translated.length)))
                    },
                    modifier = Modifier.testTag("image.prompt.translation.apply")
                ) {
                    Text("English")
                }
            }
        }
        if (negativePrompt.containsHanScriptForTranslationUi() && onTranslateNegativePrompt != null) {
            ImagePromptTranslationDraft(
                source = negativePrompt,
                label = "Negative prompt",
                translatingOtherField = translationBusy,
                enabled = !isGenerating,
                onTranslate = onTranslateNegativePrompt,
                onApply = onNegativePromptChange,
                onBusyChange = { negativeTranslationBusy = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
                testTagPrefix = "image.negative.translation"
            )
        }
    }
}

@Composable
private fun ImagePromptTranslationDraft(
    source: String,
    label: String,
    translatingOtherField: Boolean,
    enabled: Boolean,
    onTranslate: suspend (String) -> String,
    onApply: (String) -> Unit,
    onBusyChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    testTagPrefix: String
) {
    val scope = rememberCoroutineScope()
    val currentSource by rememberUpdatedState(source)
    var busy by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var translatedSource by remember { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(source) {
        if (translatedSource != source) {
            job?.cancel()
            translatedSource = null
            draft = null
            error = null
        }
    }
    Column(modifier) {
        McaButton(style = McaButtonStyle.Text,
            enabled = enabled && (!translatingOtherField || busy),
            modifier = Modifier.testTag("$testTagPrefix.start"),
            onClick = {
                if (busy) {
                    job?.cancel()
                } else {
                    val requestedSource = source
                    translatedSource = requestedSource
                    error = null
                    job = scope.launch {
                        busy = true
                        onBusyChange(true)
                        try {
                            val translated = onTranslate(requestedSource)
                            if (currentSource == requestedSource) draft = translated
                        } catch (cancelled: CancellationException) {
                            if (currentSource == requestedSource) error = "Translation canceled. Original $label Retainable."
                            throw cancelled
                        } catch (failure: Exception) {
                            if (currentSource == requestedSource) error = failure.message ?: "Translation failed, original $label Retainable."
                        } finally {
                            busy = false
                            onBusyChange(false)
                        }
                    }
                }
            }
        ) { Text(if (busy) "Cancel $label Translation" else "Translation $label In English") }
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.testTag("$testTagPrefix.error"))
        }
        if (translatedSource == source && draft != null) {
            Text("$label Draft in English (editable)", style = MaterialTheme.typography.labelSmall)
            OutlinedTextField(
                value = draft.orEmpty(), onValueChange = { draft = it },
                modifier = Modifier.fillMaxWidth().testTag("$testTagPrefix.draft"),
                minLines = 2, maxLines = 4
            )
            McaButton(style = McaButtonStyle.Text,
                enabled = enabled && !busy && draft?.isNotBlank() == true,
                modifier = Modifier.testTag("$testTagPrefix.apply"),
                onClick = { draft?.takeIf(String::isNotBlank)?.let(onApply) }
            ) { Text("English $label") }
        }
    }
}

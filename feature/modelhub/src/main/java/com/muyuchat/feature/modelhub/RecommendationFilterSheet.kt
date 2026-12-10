@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.muyuchat.feature.modelhub

import com.muyuchat.core.designsystem.*

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideIn
import androidx.compose.animation.slideOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.muyuchat.core.designsystem.McaIconSize
import com.muyuchat.core.designsystem.McaMotion

/** 推荐列表控制行：内容范围在左，排序与视图模式在右。 */
@Composable
internal fun RecommendationToolbar(
    query: RecommendationQuery,
    viewMode: RecommendationViewMode,
    onShowAll: () -> Unit,
    onOpenFilter: () -> Unit,
    onOpenSort: () -> Unit,
    onToggleViewMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val compact = maxWidth < 360.dp || LocalDensity.current.fontScale >= 1.3f
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            McaButton(
                style = if (!query.hasFilters) McaButtonStyle.Tonal else McaButtonStyle.Text,
                size = McaButtonSize.CardAction,
                onClick = onShowAll,
                modifier = Modifier.heightIn(min = 48.dp).semantics {
                    contentDescription = "All: Clear filter, restore recommended order and detailed view"
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Text("All", maxLines = 1, style = MaterialTheme.typography.labelLarge)
            }
            McaButton(
                style = if (query.hasFilters) McaButtonStyle.Tonal else McaButtonStyle.Text,
                size = McaButtonSize.CardAction,
                onClick = onOpenFilter,
                modifier = Modifier.heightIn(min = 48.dp).semantics {
                    contentDescription = if (query.hasFilters) {
                        "Filter, applied ${query.filterCount} A condition"
                    } else {
                        "Filter"
                    }
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                leadingIcon = {
                    Icon(McaIcons.FilterList, contentDescription = null, modifier = Modifier.size(McaIconSize.S))
                }
            ) {
                Text("Filter", maxLines = 1, style = MaterialTheme.typography.labelLarge)
                if (query.filterCount > 0) {
                    Text("· ${query.filterCount}", style = MaterialTheme.typography.labelSmall)
                }
            }
            Spacer(Modifier.weight(1f))
            if (compact) {
                McaIconButton(
                    contentDescription = "Sort, currently as ${query.sort.label}",
                    onClick = onOpenSort,
                    selected = query.sort != RecommendationSort.CATALOG,
                    glyphSize = McaIconSize.M
                ) {
                    Icon(McaIcons.Tune, contentDescription = null)
                }
                McaIconButton(
                    contentDescription = when (viewMode) {
                        RecommendationViewMode.DETAIL -> "Detailed views, tap to switch to compact views"
                        RecommendationViewMode.COMPACT -> "Close view, tap to switch to detailed view"
                    },
                    onClick = onToggleViewMode,
                    selected = viewMode == RecommendationViewMode.COMPACT,
                    glyphSize = McaIconSize.M
                ) {
                    Icon(McaIcons.List, contentDescription = null)
                }
            } else {
                McaButton(
                    style = if (query.sort != RecommendationSort.CATALOG) McaButtonStyle.Tonal else McaButtonStyle.Text,
                    size = McaButtonSize.CardAction,
                    onClick = onOpenSort,
                    modifier = Modifier.heightIn(min = 48.dp).semantics {
                        contentDescription = "Sort, currently as ${query.sort.label}"
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    leadingIcon = {
                        Icon(McaIcons.Tune, contentDescription = null, modifier = Modifier.size(McaIconSize.S))
                    }
                ) {
                    Text(
                        if (query.sort == RecommendationSort.CATALOG) "Sort" else query.sort.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                McaButton(
                    style = if (viewMode == RecommendationViewMode.COMPACT) McaButtonStyle.Tonal else McaButtonStyle.Text,
                    size = McaButtonSize.CardAction,
                    onClick = onToggleViewMode,
                    modifier = Modifier.heightIn(min = 48.dp).semantics {
                        contentDescription = when (viewMode) {
                            RecommendationViewMode.DETAIL -> "Detailed views, tap to switch to compact views"
                            RecommendationViewMode.COMPACT -> "Close view, tap to switch to detailed view"
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                ) {
                    Text(recommendationViewModeChipLabel(viewMode), maxLines = 1, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

/** One end-aligned panel keeps filter and sort drafts in the same apply/cancel transaction. */
@Composable
internal fun RecommendationFilterSheet(
    visible: Boolean,
    draft: RecommendationQuery,
    focus: RecommendationPanelFocus,
    ramTiers: List<Int>,
    matchedCount: Int,
    onFocusChange: (RecommendationPanelFocus) -> Unit,
    onDraftChange: (RecommendationQuery) -> Unit,
    onReset: () -> Unit,
    onApply: () -> Unit,
    onDismiss: () -> Unit
) {
    val visibilityState = rememberEnterVisibility(visible)
    val scrimAlpha by animateFloatAsState(
        targetValue = if (visible) 0.32f else 0f,
        animationSpec = McaMotion.fade(180),
        label = "recommendationFilterScrim"
    )

    if (visibilityState.currentState || visibilityState.targetState) {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(
                dismissOnBackPress = true,
                dismissOnClickOutside = true,
                usePlatformDefaultWidth = false
            )
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = scrimAlpha))
            ) {
                val panelWidth = (maxWidth * 0.68f).coerceAtMost(420.dp)
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .width(maxWidth - panelWidth)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Button,
                            onClickLabel = "Close Filter & & Sort",
                            onClick = onDismiss
                        )
                        .semantics { contentDescription = "Close Filter & & Sort" }
                )

                AnimatedVisibility(
                    visibleState = visibilityState,
                    enter = slideIn(
                        animationSpec = McaMotion.pageSlide,
                        initialOffset = { size: IntSize -> IntOffset(size.width, 0) }
                    ) + fadeIn(McaMotion.fade(160)),
                    exit = slideOut(
                        animationSpec = McaMotion.pageSlide,
                        targetOffset = { size: IntSize -> IntOffset(size.width, 0) }
                    ) + fadeOut(McaMotion.fade(140)),
                    label = "recommendationFilterPanel",
                    modifier = Modifier.align(Alignment.CenterEnd)
                ) {
                    Surface(
                        modifier = Modifier
                            .width(panelWidth)
                            .fillMaxHeight()
                            .testTag("modelhub.recommendation.filter.panel")
                            .semantics { paneTitle = "Filter and Sort" },
                        shape = RoundedCornerShape(topStart = 20.dp, bottomStart = 20.dp),
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 18.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Filter and Sort",
                                    modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                McaIconButton(
                                    contentDescription = "Close Filter & & Sort",
                                    onClick = onDismiss,
                                    glyphSize = McaIconSize.L
                                ) {
                                    Icon(McaIcons.Close, contentDescription = null)
                                }
                            }

                            SecondaryTabRow(selectedTabIndex = if (focus == RecommendationPanelFocus.FILTER) 0 else 1) {
                                Tab(
                                    selected = focus == RecommendationPanelFocus.FILTER,
                                    onClick = { onFocusChange(RecommendationPanelFocus.FILTER) },
                                    text = { Text("Filter") }
                                )
                                Tab(
                                    selected = focus == RecommendationPanelFocus.SORT,
                                    onClick = { onFocusChange(RecommendationPanelFocus.SORT) },
                                    text = { Text("Sort") }
                                )
                            }

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .padding(top = 16.dp, bottom = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(18.dp)
                            ) {
                                when (focus) {
                                    RecommendationPanelFocus.FILTER -> {
                                        FacetSection(
                                            title = "Tasks",
                                            anyLabel = "Any",
                                            options = RecommendationTask.entries,
                                            optionLabel = { it.label },
                                            selected = draft.tasks,
                                            onToggle = { task ->
                                                onDraftChange(
                                                    draft.copy(
                                                        tasks = if (task in draft.tasks) draft.tasks - task else draft.tasks + task
                                                    )
                                                )
                                            },
                                            onClear = { onDraftChange(draft.copy(tasks = emptySet())) }
                                        )
                                        FacetSection(
                                            title = "Run Route",
                                            anyLabel = "Any",
                                            options = RecommendationBackend.entries,
                                            optionLabel = { it.label },
                                            selected = draft.backends,
                                            onToggle = { backend ->
                                                onDraftChange(
                                                    draft.copy(
                                                        backends = if (backend in draft.backends) {
                                                            draft.backends - backend
                                                        } else {
                                                            draft.backends + backend
                                                        }
                                                    )
                                                )
                                            },
                                            onClear = { onDraftChange(draft.copy(backends = emptySet())) }
                                        )
                                        FacetSection(
                                            title = "Resource tranche",
                                            anyLabel = "Any",
                                            options = ramTiers,
                                            optionLabel = { recommendationRamTierLabel(it) },
                                            selected = draft.ramTiers,
                                            onToggle = { tier ->
                                                onDraftChange(
                                                    draft.copy(
                                                        ramTiers = if (tier in draft.ramTiers) draft.ramTiers - tier else draft.ramTiers + tier
                                                    )
                                                )
                                            },
                                            onClear = { onDraftChange(draft.copy(ramTiers = emptySet())) },
                                            hint = "\"Unmarked\" means that the directory does not provide the recommended memory."
                                        )
                                    }

                                    RecommendationPanelFocus.SORT -> SortSection(
                                        selected = draft.sort,
                                        onSelect = { onDraftChange(draft.copy(sort = it)) }
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                McaButton(style = McaButtonStyle.Text, onClick = onReset) {
                                    Text("Reset")
                                }
                                McaButton(
                                    style = McaButtonStyle.Primary,
                                    onClick = onApply,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        recommendationResultCountLabel(matchedCount),
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> FacetSection(
    title: String,
    anyLabel: String,
    options: List<T>,
    optionLabel: (T) -> String,
    selected: Set<T>,
    onToggle: (T) -> Unit,
    onClear: () -> Unit,
    hint: String? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            McaChip(
                selected = selected.isEmpty(),
                onClick = onClear,
                label = { Text(anyLabel) }
            )
            options.forEach { option ->
                McaChip(
                    selected = option in selected,
                    onClick = { onToggle(option) },
                    label = { Text(optionLabel(option)) }
                )
            }
        }
        hint?.let {
            Text(
                it,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SortSection(
    selected: RecommendationSort,
    onSelect: (RecommendationSort) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Sort", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        RecommendationSort.entries.forEach { sort ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(
                        selected = selected == sort,
                        role = Role.RadioButton,
                        onClick = { onSelect(sort) }
                    )
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = selected == sort, onClick = null)
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(sort.label, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        recommendationSortHint(sort),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private fun recommendationSortHint(sort: RecommendationSort): String = when (sort) {
    RecommendationSort.CATALOG -> "Follow directory grouping and grouping order"
    RecommendationSort.DOWNLOAD_SIZE_ASC -> "By default download schedule total, unknown volume at the end"
    RecommendationSort.MINIMUM_RAM_ASC -> "Proposed memory by table of contents, not indicated at the end"
}

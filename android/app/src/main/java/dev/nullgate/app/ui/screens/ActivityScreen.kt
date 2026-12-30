package dev.nullgate.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.nullgate.app.state.ActivityFilter
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.state.QueryItem
import dev.nullgate.app.ui.components.CalmFilterChip
import dev.nullgate.app.ui.components.CalmHairline
import dev.nullgate.app.ui.components.CalmPillButton
import dev.nullgate.app.ui.components.CalmSearchField
import dev.nullgate.app.ui.components.CalmTabHeader
import dev.nullgate.app.ui.components.DomainActionRow
import dev.nullgate.app.ui.components.PrivacyEyeIcon
import dev.nullgate.app.ui.components.TrashGlyphIcon
import dev.nullgate.app.ui.theme.NullgateRadii
import dev.nullgate.app.ui.theme.NullgateSpacing
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme

private val VisibleActivityFilters = listOf(
    ActivityFilter.ALL,
    ActivityFilter.BLOCKED,
    ActivityFilter.ALLOWED
)

@Composable
fun ActivityScreen(
    state: NullgateUiState,
    onSearchChanged: (String) -> Unit,
    onFilterSelected: (ActivityFilter) -> Unit,
    onTogglePrivacyBlur: () -> Unit,
    onToggleDomainOverride: (QueryItem) -> Unit,
    onClearActivityLog: () -> Unit = {},
    onResumeActivityLogging: () -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    val focusManager = LocalFocusManager.current
    val grouped = remember(state.queries, state.customRules, state.activityFilter, state.activitySearch) {
        state.groupedFilteredQueries
    }
    var expandedItemId by remember { mutableStateOf<Long?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }
    val providerName = state.config.activeProviderName()
    val showControls = state.queries.isNotEmpty() || state.activitySearch.isNotBlank()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
    ) {
        CalmTabHeader(
            title = "Activity",
            bottomPadding = if (showControls) NullgateSpacing.Md else NullgateSpacing.Sm,
            actions = if (showControls) {
                {
                    if (state.queries.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .semantics { contentDescription = "Clear activity log" }
                                .clickable(role = Role.Button) { showClearConfirm = !showClearConfirm },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(if (showClearConfirm) colors.surfaceElevated else colors.surfaceSubtle),
                                contentAlignment = Alignment.Center
                            ) {
                                TrashGlyphIcon(
                                    tint = if (showClearConfirm) colors.coral else colors.textSecondary
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .semantics {
                                contentDescription = if (state.config.privacyBlur) {
                                    "Show domains"
                                } else {
                                    "Blur domains"
                                }
                            }
                            .clickable(role = Role.Button, onClick = onTogglePrivacyBlur),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(if (state.config.privacyBlur) colors.surfaceElevated else colors.surfaceSubtle),
                            contentAlignment = Alignment.Center
                        ) {
                            PrivacyEyeIcon(
                                blurred = state.config.privacyBlur,
                                tint = if (state.config.privacyBlur) colors.textPrimary else colors.textSecondary
                            )
                        }
                    }
                }
            } else {
                null
            }
        )

        // Borderless inline confirmation for clearing on-device activity log
        AnimatedVisibility(visible = showClearConfirm && state.queries.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = NullgateSpacing.Lg, end = NullgateSpacing.Lg, bottom = NullgateSpacing.Sm)
                    .clip(NullgateRadii.NoticeShape)
                    .background(colors.surfaceSubtle)
                    .padding(start = NullgateSpacing.Md, end = NullgateSpacing.Xs, top = NullgateSpacing.Xs, bottom = NullgateSpacing.Xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NullgateSpacing.Xs)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Clear activity log?",
                        style = NullgateTextStyles.ButtonSmall,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Deletes saved domain history on this device.",
                        style = NullgateTextStyles.Caption,
                        color = colors.textSecondary
                    )
                }
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(NullgateRadii.ActionShape)
                        .clickable(role = Role.Button) { showClearConfirm = false }
                        .padding(horizontal = NullgateSpacing.Xs),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Cancel",
                        style = NullgateTextStyles.ButtonSmall,
                        color = colors.textSecondary
                    )
                }
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(NullgateRadii.ActionShape)
                        .clickable(role = Role.Button) {
                            showClearConfirm = false
                            expandedItemId = null
                            onClearActivityLog()
                        }
                        .padding(horizontal = NullgateSpacing.Xs),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Clear",
                        style = NullgateTextStyles.ButtonSmall,
                        color = colors.coral
                    )
                }
            }
        }

        if (showControls) {
            CalmSearchField(
                value = state.activitySearch,
                onValueChange = onSearchChanged,
                placeholder = "Search domains",
                contentDescription = "Search domains",
                onSearch = { focusManager.clearFocus() },
                keyboardType = KeyboardType.Uri,
                autoCorrectEnabled = false,
                modifier = Modifier.padding(horizontal = NullgateSpacing.Lg)
            )

            Spacer(modifier = Modifier.height(NullgateSpacing.Xs))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = NullgateSpacing.Lg),
                horizontalArrangement = Arrangement.spacedBy(NullgateSpacing.Xs)
            ) {
                VisibleActivityFilters.forEach { filter ->
                    val isSelected = state.activityFilter == filter ||
                        (filter == ActivityFilter.ALLOWED && state.activityFilter == ActivityFilter.CACHED)
                    CalmFilterChip(
                        label = filter.label,
                        isSelected = isSelected,
                        onClick = { onFilterSelected(filter) }
                    )
                }
            }

            if (!state.config.activityLoggingEnabled && state.queries.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = NullgateSpacing.Lg, end = NullgateSpacing.Lg, bottom = NullgateSpacing.Xs)
                        .clip(NullgateRadii.NoticeShape)
                        .background(colors.surfaceSubtle)
                        .padding(start = NullgateSpacing.Md, end = NullgateSpacing.Xs, top = NullgateSpacing.Xxs, bottom = NullgateSpacing.Xxs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Activity log is paused",
                        style = NullgateTextStyles.Caption,
                        color = colors.textSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(NullgateRadii.ActionShape)
                            .clickable(role = Role.Button, onClick = onResumeActivityLogging)
                            .padding(horizontal = NullgateSpacing.Xs),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Resume",
                            style = NullgateTextStyles.ButtonSmall,
                            color = colors.emerald
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(NullgateSpacing.Xs))
        }

        CalmHairline(modifier = Modifier.padding(horizontal = NullgateSpacing.Lg))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = NullgateSpacing.Lg, end = NullgateSpacing.Lg, bottom = 104.dp)
            ) {
                if (grouped.isEmpty()) {
                    item {
                        val isUnfilteredEmpty = state.queries.isEmpty() && state.activitySearch.isBlank()
                        val isPausedEmpty = isUnfilteredEmpty && !state.config.activityLoggingEnabled
                        val emptyTitle = when {
                            isPausedEmpty -> "Activity log is paused"
                            isUnfilteredEmpty -> "No activity yet"
                            else -> "No matching activity"
                        }
                        val emptySubtitle = when {
                            isPausedEmpty -> "New domains aren't being saved on this device."
                            isUnfilteredEmpty ->
                                "Recent DNS lookups will appear here while protection is on."
                            else -> "Try a different search or filter."
                        }
                        Column(
                            modifier = Modifier
                                .fillParentMaxHeight(0.72f)
                                .fillMaxWidth()
                                .padding(horizontal = NullgateSpacing.Md),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = emptyTitle,
                                style = NullgateTextStyles.RowTitleStrong,
                                color = colors.textPrimary,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(NullgateSpacing.Xs))
                            Text(
                                text = emptySubtitle,
                                style = NullgateTextStyles.Caption,
                                color = colors.textSecondary,
                                textAlign = TextAlign.Center
                            )
                            if (isPausedEmpty) {
                                Spacer(modifier = Modifier.height(NullgateSpacing.Md))
                                CalmPillButton(
                                    text = "Resume logging",
                                    onClick = onResumeActivityLogging,
                                    containerColor = colors.surfaceSubtle,
                                    contentColor = colors.textPrimary,
                                    height = 48.dp,
                                    horizontalPadding = 22.dp,
                                    textStyle = NullgateTextStyles.ButtonSmall
                                )
                            } else if (!isUnfilteredEmpty) {
                                Spacer(modifier = Modifier.height(NullgateSpacing.Md))
                                CalmPillButton(
                                    text = "Clear filters",
                                    onClick = {
                                        onSearchChanged("")
                                        onFilterSelected(ActivityFilter.ALL)
                                    },
                                    containerColor = colors.surfaceSubtle,
                                    contentColor = colors.textPrimary,
                                    height = 48.dp,
                                    horizontalPadding = 22.dp,
                                    textStyle = NullgateTextStyles.ButtonSmall
                                )
                            }
                        }
                    }
                } else {
                    itemsIndexed(grouped, key = { _, g -> g.representative.id }) { index, group ->
                        if (index > 0) {
                            CalmHairline()
                        }
                        val isExpanded = expandedItemId == group.representative.id
                        DomainActionRow(
                            groupedItem = group,
                            providerName = providerName,
                            privacyBlur = state.config.privacyBlur,
                            expanded = isExpanded,
                            onToggleExpand = {
                                expandedItemId = if (isExpanded) null else group.representative.id
                            },
                            onToggleOverride = { onToggleDomainOverride(group.representative) }
                        )
                    }
                }
            }

            // Gentle bottom fade so rows glide smoothly behind the bottom navigation bar
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(44.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, colors.canvas)
                        )
                    )
            )
        }
    }
}

package dev.nullgate.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.nullgate.app.state.ActivityFilter
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.state.QueryItem
import dev.nullgate.app.ui.components.CalmHairline
import dev.nullgate.app.ui.components.CalmPillButton
import dev.nullgate.app.ui.components.DomainActionRow
import dev.nullgate.app.ui.components.PrivacyEyeIcon
import dev.nullgate.app.ui.components.SearchGlyphIcon
import dev.nullgate.app.ui.components.TrashGlyphIcon
import dev.nullgate.app.ui.theme.NullgateRadii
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
    ) {
        // Plain heading + quiet >= 48dp Clear & Blur icon buttons
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 20.dp, top = 18.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Activity",
                style = NullgateTextStyles.ScreenTitle,
                color = colors.textPrimary
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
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
        }

        // Calm inline confirmation for clearing on-device activity log
        AnimatedVisibility(visible = showClearConfirm && state.queries.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, bottom = 12.dp)
                    .clip(NullgateRadii.NoticeShape)
                    .background(colors.surfaceSubtle)
                    .border(1.dp, colors.divider, NullgateRadii.NoticeShape)
                    .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button) { showClearConfirm = false }
                        .padding(horizontal = 8.dp),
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
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button) {
                            showClearConfirm = false
                            expandedItemId = null
                            onClearActivityLog()
                        }
                        .padding(horizontal = 10.dp),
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

        // Single sleek >= 48dp rounded search field
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .defaultMinSize(minHeight = 48.dp)
                .clip(NullgateRadii.FieldShape)
                .background(colors.surfaceSubtle)
                .padding(start = 14.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SearchGlyphIcon(tint = colors.textMuted)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 12.dp)
            ) {
                if (state.activitySearch.isEmpty()) {
                    Text(
                        text = "Search domains",
                        style = NullgateTextStyles.BodySmall,
                        color = colors.textMuted
                    )
                }
                BasicTextField(
                    value = state.activitySearch,
                    onValueChange = onSearchChanged,
                    singleLine = true,
                    textStyle = NullgateTextStyles.BodySmall.copy(color = colors.textPrimary),
                    cursorBrush = SolidColor(colors.textPrimary),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Search
                    ),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Search domains" }
                )
            }
            if (state.activitySearch.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clickable(role = Role.Button) { onSearchChanged("") },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Clear",
                        style = NullgateTextStyles.ButtonSmall,
                        color = colors.textSecondary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 3 calm >= 48dp touch-height filter pills (All, Blocked, Allowed — NO numbers inside chips)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            VisibleActivityFilters.forEach { filter ->
                val isSelected = state.activityFilter == filter ||
                    (filter == ActivityFilter.ALLOWED && state.activityFilter == ActivityFilter.CACHED)
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(CircleShape)
                        .semantics { selected = isSelected }
                        .clickable(role = Role.Tab) { onFilterSelected(filter) },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (isSelected) colors.textPrimary else colors.surfaceSubtle)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = filter.label,
                            style = NullgateTextStyles.ButtonSmall,
                            color = if (isSelected) colors.canvas else colors.textSecondary,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        if (!state.config.activityLoggingEnabled && state.queries.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, bottom = 8.dp)
                    .clip(NullgateRadii.NoticeShape)
                    .background(colors.surfaceSubtle)
                    .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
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
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button, onClick = onResumeActivityLogging)
                        .padding(horizontal = 10.dp),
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

        Spacer(modifier = Modifier.height(8.dp))
        CalmHairline(modifier = Modifier.padding(horizontal = 24.dp))

        // Open hairline-divided list with gentle bottom canvas fade scrim above nav bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 104.dp)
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
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = emptyTitle,
                                style = NullgateTextStyles.RowTitleStrong,
                                color = colors.textPrimary,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = emptySubtitle,
                                style = NullgateTextStyles.Caption,
                                color = colors.textSecondary,
                                textAlign = TextAlign.Center
                            )
                            if (isPausedEmpty) {
                                Spacer(modifier = Modifier.height(18.dp))
                                CalmPillButton(
                                    text = "Resume logging",
                                    onClick = onResumeActivityLogging,
                                    containerColor = colors.surfaceSubtle,
                                    borderColor = colors.divider,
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

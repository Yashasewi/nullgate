package dev.nullgate.app.ui.screens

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.unit.dp
import dev.nullgate.app.state.ActivityFilter
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.state.QueryItem
import dev.nullgate.app.ui.components.CalmHairline
import dev.nullgate.app.ui.components.DomainActionRow
import dev.nullgate.app.ui.components.PrivacyEyeIcon
import dev.nullgate.app.ui.components.SearchGlyphIcon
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
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    val focusManager = LocalFocusManager.current
    val grouped = remember(state.queries, state.customRules, state.activityFilter, state.activitySearch) {
        state.groupedFilteredQueries
    }
    var expandedItemId by remember { mutableStateOf<Long?>(null) }
    val providerName = state.config.activeProviderName()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
    ) {
        // Plain heading + quiet >= 48dp Blur icon button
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
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "No matching activity",
                                style = NullgateTextStyles.RowTitleStrong,
                                color = colors.textPrimary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Try a different search or filter.",
                                style = NullgateTextStyles.Caption,
                                color = colors.textSecondary
                            )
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

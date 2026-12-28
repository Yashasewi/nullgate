package dev.nullgate.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
    val filtered = state.filteredQueries
    val visibleFilters = listOf(
        ActivityFilter.ALL,
        ActivityFilter.BLOCKED,
        ActivityFilter.ALLOWED
    )
    val providerName = state.config.activeProviderName()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
    ) {
        // Plain heading + quiet Blur icon button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 18.dp),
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
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (state.config.privacyBlur) colors.surfaceElevated else colors.surfaceSubtle)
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
                PrivacyEyeIcon(
                    blurred = state.config.privacyBlur,
                    tint = if (state.config.privacyBlur) colors.textPrimary else colors.textSecondary
                )
            }
        }

        // Single sleek rounded search field
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .clip(NullgateRadii.FieldShape)
                .background(colors.surfaceSubtle)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SearchGlyphIcon(tint = colors.textMuted)
            Box(modifier = Modifier.weight(1f)) {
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
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (state.activitySearch.isNotEmpty()) {
                Text(
                    text = "Clear",
                    style = NullgateTextStyles.ButtonSmall,
                    color = colors.textSecondary,
                    modifier = Modifier.clickable { onSearchChanged("") }
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 3 calm filter pills (All, Blocked, Allowed — NO numbers inside chips)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            visibleFilters.forEach { filter ->
                val selected = state.activityFilter == filter ||
                    (filter == ActivityFilter.ALLOWED && state.activityFilter == ActivityFilter.CACHED)
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (selected) colors.textPrimary else colors.surfaceSubtle)
                        .clickable(role = Role.Tab) { onFilterSelected(filter) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = filter.label,
                        style = NullgateTextStyles.ButtonSmall,
                        color = if (selected) colors.canvas else colors.textSecondary,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        CalmHairline(modifier = Modifier.padding(horizontal = 24.dp))

        // Open vertical list separated by 0.5dp hairlines (NO cards)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 24.dp)
        ) {
            if (filtered.isEmpty()) {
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
                itemsIndexed(filtered, key = { _, item -> item.id }) { index, item ->
                    if (index > 0) {
                        CalmHairline()
                    }
                    DomainActionRow(
                        item = item,
                        providerName = providerName,
                        privacyBlur = state.config.privacyBlur,
                        onToggleOverride = { onToggleDomainOverride(item) }
                    )
                }
            }
        }
    }
}

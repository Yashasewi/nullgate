package dev.nullgate.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import dev.nullgate.app.state.ActivityFilter
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.state.QueryItem
import dev.nullgate.app.state.QueryOutcome
import dev.nullgate.app.ui.components.DomainActionRow
import dev.nullgate.app.ui.components.PrivacyEyeIcon
import dev.nullgate.app.ui.components.SearchGlyphIcon
import dev.nullgate.app.ui.components.VaultButton
import dev.nullgate.app.ui.components.VaultCard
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgCanvas)
    ) {
        // Header + Hairline Privacy Blur Pill
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Activity",
                    style = NullgateTextStyles.ScreenTitle,
                    color = colors.textPrimary
                )
                Text(
                    text = "1-tap Allow or Block any domain",
                    style = NullgateTextStyles.Caption,
                    color = colors.textMuted
                )
            }

            VaultButton(
                text = if (state.config.privacyBlur) "Blurred" else "Blur",
                onClick = onTogglePrivacyBlur,
                containerColor = if (state.config.privacyBlur) colors.vaultVioletSoft else colors.surfaceCard,
                borderColor = if (state.config.privacyBlur) colors.vaultViolet else colors.hairline,
                contentColor = if (state.config.privacyBlur) colors.vaultVioletInk else colors.textSecondary,
                cornerRadius = 999.dp,
                height = 36.dp,
                horizontalPadding = 12.dp,
                textStyle = NullgateTextStyles.ButtonSmall,
                leadingContent = {
                    PrivacyEyeIcon(
                        blurred = state.config.privacyBlur,
                        tint = if (state.config.privacyBlur) colors.vaultVioletInk else colors.textSecondary
                    )
                }
            )
        }

        // Flat 1dp Hairline Search Field
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surfaceCard)
                .border(1.dp, colors.hairline, RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            SearchGlyphIcon(tint = colors.textMuted)
            Box(modifier = Modifier.weight(1f)) {
                if (state.activitySearch.isEmpty()) {
                    Text(
                        text = "Search domain, rule list, or qtype…",
                        style = NullgateTextStyles.Body,
                        color = colors.textMuted
                    )
                }
                BasicTextField(
                    value = state.activitySearch,
                    onValueChange = onSearchChanged,
                    singleLine = true,
                    textStyle = NullgateTextStyles.Body.copy(color = colors.textPrimary),
                    cursorBrush = SolidColor(colors.vaultViolet),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (state.activitySearch.isNotEmpty()) {
                Text(
                    text = "Clear",
                    style = NullgateTextStyles.Pill,
                    color = colors.vaultVioletInk,
                    modifier = Modifier.clickable { onSearchChanged("") }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Material 3 Expressive Filter Chips (All / Blocked / Cached / Allowed)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            ActivityFilter.entries.forEach { filter ->
                val count = when (filter) {
                    ActivityFilter.ALL -> state.queries.size
                    ActivityFilter.BLOCKED -> state.queries.count { it.outcome == QueryOutcome.BLOCKED }
                    ActivityFilter.CACHED -> state.queries.count { it.outcome == QueryOutcome.CACHED }
                    ActivityFilter.ALLOWED -> state.queries.count { it.outcome == QueryOutcome.ALLOWED }
                }
                val selected = state.activityFilter == filter
                val activeBorder = when (filter) {
                    ActivityFilter.ALL -> colors.vaultViolet
                    ActivityFilter.BLOCKED -> colors.crimsonInk
                    ActivityFilter.CACHED -> colors.periwinkleInk
                    ActivityFilter.ALLOWED -> colors.emeraldInk
                }
                val activeInk = when (filter) {
                    ActivityFilter.ALL -> colors.vaultVioletInk
                    ActivityFilter.BLOCKED -> colors.crimsonInk
                    ActivityFilter.CACHED -> colors.periwinkleInk
                    ActivityFilter.ALLOWED -> colors.emeraldInk
                }
                val activeBg = when (filter) {
                    ActivityFilter.ALL -> colors.vaultVioletSoft
                    ActivityFilter.BLOCKED -> colors.crimsonSoft
                    ActivityFilter.CACHED -> colors.periwinkleSoft
                    ActivityFilter.ALLOWED -> colors.emeraldSoft
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .background(if (selected) activeBg else colors.surfaceCard)
                        .border(
                            1.dp,
                            if (selected) activeBorder.copy(alpha = 0.65f) else colors.hairline,
                            CircleShape
                        )
                        .clickable { onFilterSelected(filter) }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${filter.label} $count",
                        style = NullgateTextStyles.Pill,
                        color = if (selected) activeInk else colors.textSecondary,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Live Query List
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (filtered.isEmpty()) {
                item {
                    VaultCard(contentPadding = PaddingValues(24.dp)) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "No matching DNS queries",
                                style = NullgateTextStyles.BodyStrong,
                                color = colors.textPrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Try clearing your search or switching the filter chip.",
                                style = NullgateTextStyles.Caption,
                                color = colors.textMuted
                            )
                        }
                    }
                }
            } else {
                items(filtered, key = { it.id }) { item ->
                    DomainActionRow(
                        item = item,
                        privacyBlur = state.config.privacyBlur,
                        onToggleOverride = { onToggleDomainOverride(item) }
                    )
                }
            }
        }
    }
}

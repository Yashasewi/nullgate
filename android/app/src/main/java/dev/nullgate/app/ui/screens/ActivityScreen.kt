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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.dp
import dev.nullgate.app.state.ActivityFilter
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.state.QueryItem
import dev.nullgate.app.state.QueryOutcome
import dev.nullgate.app.ui.components.DomainActionRow
import dev.nullgate.app.ui.components.DuoCard
import dev.nullgate.app.ui.components.DuoPushButton
import dev.nullgate.app.ui.components.PrivacyEyeIcon
import dev.nullgate.app.ui.components.SearchGlyphIcon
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
        // Header + 3D Privacy Blur Toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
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
                    text = "1-tap Allow or Block any domain instantly",
                    style = NullgateTextStyles.Caption,
                    color = colors.textMuted
                )
            }

            DuoPushButton(
                text = if (state.config.privacyBlur) "Blurred" else "Blur",
                onClick = onTogglePrivacyBlur,
                faceColor = if (state.config.privacyBlur) colors.gateCached else colors.neutralFace,
                lipColor = if (state.config.privacyBlur) colors.gateCachedLip else colors.neutralLip,
                borderColor = if (state.config.privacyBlur) null else colors.hairline,
                textColor = if (state.config.privacyBlur) Color.White else colors.textPrimary,
                showGloss = state.config.privacyBlur,
                height = 38.dp,
                cornerRadius = 12.dp,
                lipHeight = 3.dp,
                horizontalPadding = 11.dp,
                textStyle = NullgateTextStyles.DuoButtonSmall,
                leadingContent = {
                    PrivacyEyeIcon(
                        blurred = state.config.privacyBlur,
                        tint = if (state.config.privacyBlur) Color.White else colors.textSecondary
                    )
                }
            )
        }

        // Tactile 2dp bordered search field
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surfaceBase)
                .border(2.dp, colors.hairline, RoundedCornerShape(14.dp))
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
                    cursorBrush = SolidColor(colors.gateActive),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (state.activitySearch.isNotEmpty()) {
                Text(
                    text = "CLEAR",
                    style = NullgateTextStyles.Pill,
                    color = colors.gateCached,
                    modifier = Modifier.clickable { onSearchChanged("") }
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Chunky Filter Pills (All / Blocked / Cached / Allowed)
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
                val activeAccent = when (filter) {
                    ActivityFilter.ALL -> colors.gateCached
                    ActivityFilter.BLOCKED -> colors.gateBlocked
                    ActivityFilter.CACHED -> colors.gateCached
                    ActivityFilter.ALLOWED -> colors.gateActive
                }
                val activeContainer = when (filter) {
                    ActivityFilter.ALL -> colors.gateCachedContainer
                    ActivityFilter.BLOCKED -> colors.gateBlockedContainer
                    ActivityFilter.CACHED -> colors.gateCachedContainer
                    ActivityFilter.ALLOWED -> colors.gateActiveContainer
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) activeContainer else colors.surfaceBase)
                        .border(
                            2.dp,
                            if (selected) activeAccent else colors.hairline,
                            RoundedCornerShape(12.dp)
                        )
                        .clickable { onFilterSelected(filter) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${filter.label} $count",
                        style = NullgateTextStyles.Pill,
                        color = if (selected) activeAccent else colors.textSecondary,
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
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            if (filtered.isEmpty()) {
                item {
                    DuoCard(contentPadding = PaddingValues(24.dp)) {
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
                                text = "Try clearing your search or switching the filter pill.",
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

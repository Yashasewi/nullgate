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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nullgate.app.data.SampleTelemetry
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.ui.components.CalmHairline
import dev.nullgate.app.ui.components.CalmSubscreenTopBar
import dev.nullgate.app.ui.components.TrafficSparklineChart
import dev.nullgate.app.ui.components.middleEllipsizeDomain
import dev.nullgate.app.ui.theme.NullgateRadii
import dev.nullgate.app.ui.theme.NullgateSpacing
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme

/**
 * Calm 1-Tap Detail View: Today's summary.
 * Pinned top bar, plain-English hero stat consistent with Home, quiet local-timezone 24h sparkline
 * (Coral Blocked / Slate Allowed), and hairline-divided tappable top 5 blocked domains.
 */
@Composable
fun AnalyticsScreen(
    state: NullgateUiState,
    onBack: () -> Unit,
    onCopyRedactedSummary: () -> Unit,
    onToggleDomainOverride: (domain: String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    var expandedDomain by remember { mutableStateOf<String?>(null) }

    val primaryBreakdown = if (state.totalQueries > 0L) {
        "%,d of %,d lookups blocked (%.1f%%)".format(
            state.blockedQueries,
            state.totalQueries,
            state.blockRatePct
        )
    } else {
        "No DNS lookups recorded yet today"
    }
    val cacheBreakdown = if (state.totalQueries > 0L) {
        "%,d served from device cache".format(state.cachedQueries)
    } else {
        null
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
    ) {
        CalmSubscreenTopBar(
            title = "Today's summary",
            onBack = onBack,
            trailingActionLabel = "Copy summary",
            onTrailingAction = onCopyRedactedSummary
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(
                start = NullgateSpacing.Lg,
                end = NullgateSpacing.Lg,
                top = NullgateSpacing.Md,
                bottom = 56.dp
            )
        ) {
            // Open hero stat matching Home with full TalkBack / accessibility semantics
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) {
                            contentDescription = buildString {
                                append("%,d blocked today. %s".format(state.blockedQueries, primaryBreakdown))
                                if (cacheBreakdown != null) {
                                    append(". ")
                                    append(cacheBreakdown)
                                }
                            }
                        }
                ) {
                    Text(
                        text = "%,d".format(state.blockedQueries),
                        style = NullgateTextStyles.HeroStat,
                        color = colors.coral
                    )

                    Spacer(modifier = Modifier.height(NullgateSpacing.Xxs))

                    Text(
                        text = "Blocked today",
                        style = NullgateTextStyles.TopBarTitle,
                        color = colors.textPrimary
                    )

                    Spacer(modifier = Modifier.height(NullgateSpacing.Xs))

                    Text(
                        text = primaryBreakdown,
                        style = NullgateTextStyles.Body,
                        color = colors.textSecondary
                    )
                    if (cacheBreakdown != null) {
                        Spacer(modifier = Modifier.height(NullgateSpacing.Xxs))
                        Text(
                            text = cacheBreakdown,
                            style = NullgateTextStyles.CaptionTnum,
                            color = colors.textMuted
                        )
                    }
                }
            }

            // Quiet 24-hour activity sparkline (Coral Blocked + Muted Slate Allowed)
            item {
                Spacer(modifier = Modifier.height(NullgateSpacing.Lg))
                CalmHairline()
                Spacer(modifier = Modifier.height(NullgateSpacing.Lg))

                TrafficSparklineChart(points = state.hourly24h)
            }

            // Hairline-divided Top blocked domains (top 5, tappable full hostname + quick Allow/Block)
            item {
                Spacer(modifier = Modifier.height(NullgateSpacing.Lg))
                CalmHairline()
                Spacer(modifier = Modifier.height(NullgateSpacing.Lg))

                Text(
                    text = "Top blocked domains",
                    style = NullgateTextStyles.SectionTitle,
                    color = colors.textSecondary
                )

                Spacer(modifier = Modifier.height(NullgateSpacing.Xs))

                if (state.topBlockedDomains.isEmpty()) {
                    Text(
                        text = "Blocked domains will appear here as you browse.",
                        style = NullgateTextStyles.Caption,
                        color = colors.textMuted,
                        modifier = Modifier.padding(vertical = NullgateSpacing.Sm)
                    )
                } else {
                    state.topBlockedDomains.take(5).forEachIndexed { idx, item ->
                        if (idx > 0) {
                            CalmHairline()
                        }
                        val rawDisplay = if (state.config.privacyBlur) {
                            SampleTelemetry.redactDomain(item.domain)
                        } else {
                            item.domain
                        }
                        val isRowExpanded = expandedDomain == item.domain
                        val displayDomain = if (isRowExpanded) rawDisplay else middleEllipsizeDomain(rawDisplay)
                        val isNowAllowed = state.activeCustomRuleFor(item.domain)?.action == "allow"
                        val actionText = if (isNowAllowed) "Block" else "Allow"
                        val actionColor = if (isNowAllowed) colors.coral else colors.emerald

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 60.dp)
                                .clickable {
                                    expandedDomain = if (isRowExpanded) null else item.domain
                                }
                                .padding(vertical = NullgateSpacing.Xs),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = NullgateSpacing.Sm)
                                    .semantics(mergeDescendants = true) {},
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = displayDomain,
                                    style = NullgateTextStyles.RowTitle,
                                    color = colors.textPrimary,
                                    maxLines = if (isRowExpanded) 3 else 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(NullgateSpacing.Sm),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "%,d blocked".format(item.hits),
                                        style = NullgateTextStyles.CaptionTnum,
                                        color = colors.textSecondary,
                                        maxLines = 1
                                    )
                                    if (isNowAllowed) {
                                        Text(
                                            text = "Now allowed",
                                            style = NullgateTextStyles.Caption,
                                            color = colors.emerald,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .offset(x = 8.dp)
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .clip(NullgateRadii.ActionShape)
                                    .semantics { contentDescription = "$actionText $rawDisplay" }
                                    .clickable(role = Role.Button) { onToggleDomainOverride(item.domain) }
                                    .padding(horizontal = NullgateSpacing.Xs),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                Text(
                                    text = actionText,
                                    style = NullgateTextStyles.ButtonSmall,
                                    color = actionColor,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

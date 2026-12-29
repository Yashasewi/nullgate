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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nullgate.app.data.SampleTelemetry
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.ui.components.BackChevronIcon
import dev.nullgate.app.ui.components.CalmHairline
import dev.nullgate.app.ui.components.TrafficSparklineChart
import dev.nullgate.app.ui.components.middleEllipsizeDomain
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme

/**
 * Calm 1-Tap Detail View: Today's summary.
 * Plain-English hero stat consistent with Home, quiet local-timezone 24h sparkline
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
    val summaryBreakdown = if (state.totalQueries > 0L) {
        "%,d of %,d lookups blocked (%.1f%%) · %,d served from cache.".format(
            state.blockedQueries,
            state.totalQueries,
            state.blockRatePct,
            state.cachedQueries
        )
    } else {
        "No DNS lookups recorded yet today."
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 56.dp)
    ) {
        // Clean top bar: 48dp optically aligned back target + Today's summary + >= 48dp Copy button
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .offset(x = (-18).dp)
                            .size(48.dp)
                            .clip(CircleShape)
                            .semantics { contentDescription = "Back" }
                            .clickable(role = Role.Button, onClick = onBack),
                        contentAlignment = Alignment.Center
                    ) {
                        BackChevronIcon(tint = colors.textPrimary)
                    }
                    Text(
                        text = "Today's summary",
                        style = NullgateTextStyles.TopBarTitle.copy(fontSize = 19.sp),
                        color = colors.textPrimary,
                        modifier = Modifier.offset(x = (-14).dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .offset(x = 8.dp)
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = Role.Button, onClick = onCopyRedactedSummary)
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Text(
                        text = "Copy",
                        style = NullgateTextStyles.Button.copy(fontSize = 14.5.sp),
                        color = colors.textSecondary
                    )
                }
            }
        }

        // Open hero stat matching Home with full TalkBack / accessibility semantics
        item {
            Spacer(modifier = Modifier.height(24.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) {
                        contentDescription = "%,d blocked today. %s".format(
                            state.blockedQueries,
                            summaryBreakdown
                        )
                    }
            ) {
                Text(
                    text = "%,d".format(state.blockedQueries),
                    style = NullgateTextStyles.HeroStat,
                    color = colors.coral
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "Blocked today",
                    style = NullgateTextStyles.TopBarTitle,
                    color = colors.textPrimary
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = summaryBreakdown,
                    style = NullgateTextStyles.Body,
                    color = colors.textSecondary
                )
            }
        }

        // Quiet 24-hour activity sparkline (Coral Blocked + Muted Slate Allowed)
        item {
            Spacer(modifier = Modifier.height(30.dp))
            CalmHairline()
            Spacer(modifier = Modifier.height(26.dp))

            TrafficSparklineChart(points = state.hourly24h)
        }

        // Hairline-divided Top blocked domains (top 5, tappable quick-allow + full semantics)
        item {
            Spacer(modifier = Modifier.height(30.dp))
            CalmHairline()
            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "Top blocked domains",
                style = NullgateTextStyles.SectionTitle,
                color = colors.textSecondary
            )

            Spacer(modifier = Modifier.height(10.dp))

            if (state.topBlockedDomains.isEmpty()) {
                Text(
                    text = "Blocked domains will appear here as you browse.",
                    style = NullgateTextStyles.Caption,
                    color = colors.textMuted,
                    modifier = Modifier.padding(vertical = 12.dp)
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
                    val displayDomain = middleEllipsizeDomain(rawDisplay)
                    val isNowAllowed = state.activeCustomRuleFor(item.domain)?.action == "allow"
                    val actionText = if (isNowAllowed) "Block" else "Allow"
                    val actionColor = if (isNowAllowed) colors.coral else colors.emerald

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp)
                                .semantics(mergeDescendants = true) {},
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = displayDomain,
                                style = NullgateTextStyles.RowTitle,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isNowAllowed) {
                                    "%,d blocked · Now allowed".format(item.hits)
                                } else {
                                    "%,d blocked".format(item.hits)
                                },
                                style = NullgateTextStyles.CaptionTnum,
                                color = if (isNowAllowed) colors.emerald else colors.textSecondary,
                                maxLines = 1
                            )
                        }

                        Box(
                            modifier = Modifier
                                .offset(x = 8.dp)
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .semantics { contentDescription = "$actionText $rawDisplay" }
                                .clickable(role = Role.Button) { onToggleDomainOverride(item.domain) }
                                .padding(horizontal = 8.dp),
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

package dev.nullgate.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nullgate.app.data.SampleTelemetry
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.ui.components.CopyGlyphIcon
import dev.nullgate.app.ui.components.DuoCard
import dev.nullgate.app.ui.components.DuoGlossyProgressBar
import dev.nullgate.app.ui.components.DuoIconBadge
import dev.nullgate.app.ui.components.DuoPushButton
import dev.nullgate.app.ui.components.LatencyHistogram
import dev.nullgate.app.ui.components.ListAttributionBar
import dev.nullgate.app.ui.components.NullgateSectionCard
import dev.nullgate.app.ui.components.NullieMood
import dev.nullgate.app.ui.components.NullieSentinelMascot
import dev.nullgate.app.ui.components.PrivacyEyeIcon
import dev.nullgate.app.ui.components.SectionEyebrow
import dev.nullgate.app.ui.components.TrophyGlyphIcon
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme

/**
 * Joyful Duolingo-grade "Cohort of One" Insights Screen:
 * Celebratory radio-wakeup savings hero with Nullie + Trophy badge, glossy list bars,
 * vibrant Macaw Blue/Beetle Purple latency histogram, and Bee Gold / Silver / Fox Orange rank medals.
 */
@Composable
fun AnalyticsScreen(
    state: NullgateUiState,
    onTogglePrivacyBlur: () -> Unit,
    onCopyRedactedSummary: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    val localTotal = state.blockedQueries + state.cachedQueries
    val localPct = if (state.totalQueries == 0L) 0.0 else (localTotal * 100.0) / state.totalQueries

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgCanvas),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header + Blur + 3D Copy Summary Button
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Insights",
                        style = NullgateTextStyles.ScreenTitle,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "24h on-device impact · Cohort of one",
                        style = NullgateTextStyles.Caption,
                        color = colors.textMuted
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DuoPushButton(
                        text = "",
                        onClick = onTogglePrivacyBlur,
                        faceColor = if (state.config.privacyBlur) colors.gateCached else colors.neutralFace,
                        lipColor = if (state.config.privacyBlur) colors.gateCachedLip else colors.neutralLip,
                        borderColor = if (state.config.privacyBlur) null else colors.hairline,
                        showGloss = state.config.privacyBlur,
                        height = 38.dp,
                        cornerRadius = 12.dp,
                        lipHeight = 3.dp,
                        horizontalPadding = 9.dp,
                        leadingContent = {
                            PrivacyEyeIcon(
                                blurred = state.config.privacyBlur,
                                tint = if (state.config.privacyBlur) Color.White else colors.textSecondary
                            )
                        }
                    )

                    DuoPushButton(
                        text = "Copy",
                        onClick = onCopyRedactedSummary,
                        faceColor = colors.gateCached,
                        lipColor = colors.gateCachedLip,
                        textColor = Color.White,
                        height = 38.dp,
                        cornerRadius = 12.dp,
                        lipHeight = 3.dp,
                        horizontalPadding = 11.dp,
                        textStyle = NullgateTextStyles.DuoButtonSmall,
                        leadingContent = {
                            CopyGlyphIcon(tint = Color.White)
                        }
                    )
                }
            }
        }

        // Joyful Celebration Hero DuoCard: Radio Wakeups Saved + Trophy + Nullie Mini
        item {
            DuoCard(
                borderColor = colors.gateActive.copy(alpha = 0.55f),
                lipColor = colors.gateActiveLip.copy(alpha = 0.55f),
                contentPadding = PaddingValues(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DuoIconBadge(
                            faceColor = colors.beeGold,
                            lipColor = colors.beeGoldLip,
                            size = 32.dp
                        ) {
                            TrophyGlyphIcon(tint = Color(0xFF2B2004), size = 17.dp)
                        }
                        Column {
                            Text(
                                text = "RADIO WAKEUPS SAVED",
                                style = NullgateTextStyles.Eyebrow,
                                color = colors.beeGold
                            )
                            Text(
                                text = "24-hour quiet shield",
                                style = NullgateTextStyles.Caption,
                                color = colors.textSecondary
                            )
                        }
                    }

                    NullieSentinelMascot(mood = NullieMood.ARMED, size = 54.dp)
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "%,d".format(state.radioWakeupsSaved),
                        style = NullgateTextStyles.HeroMetric,
                        color = colors.gateActive
                    )
                    Text(
                        text = "modem bursts avoided!",
                        style = NullgateTextStyles.BodyStrong,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(bottom = 5.dp)
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "%,d queries resolved locally on-device without waking your cellular or Wi-Fi radio.".format(localTotal),
                    style = NullgateTextStyles.Caption,
                    color = colors.textSecondary
                )

                Spacer(modifier = Modifier.height(10.dp))
                DuoGlossyProgressBar(
                    progress = (localPct / 100.0).toFloat(),
                    fillColor = colors.gateActive,
                    height = 14.dp
                )

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceSubtle)
                        .border(2.dp, colors.hairline, RoundedCornerShape(14.dp))
                        .padding(11.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    ImpactMiniStat("LOCAL RATE", "%.1f%%".format(localPct), colors.gateActive)
                    ImpactMiniStat("CACHE HIT", "%.1f%%".format(state.cacheHitPct), colors.gateCached)
                    ImpactMiniStat("BLOCKED", "%.1f%%".format(state.blockRatePct), colors.gateBlocked)
                }
            }
        }

        // Vibrant Macaw Blue & Beetle Purple Latency Histogram
        item {
            LatencyHistogram(
                buckets = state.latencyBuckets,
                p50Ms = state.medianLatencyMs,
                p95Ms = state.p95LatencyMs
            )
        }

        // Top Triggering Lists with Glossy Duolingo Progress Bars
        item {
            NullgateSectionCard {
                SectionEyebrow(
                    text = "Top Triggering Lists",
                    trailing = "%,d blocks".format(state.blockedQueries)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    state.listAttribution.forEachIndexed { idx, entry ->
                        val barAccent = when (idx) {
                            0 -> colors.gateBlocked
                            1 -> colors.beetlePurple
                            2 -> colors.gateCached
                            else -> colors.gateActive
                        }
                        ListAttributionBar(item = entry, accentColor = barAccent)
                    }
                }
            }
        }

        // Top Blocked Domains with Bee Gold #1 / Silver #2 / Fox Orange #3 Rank Medals
        item {
            NullgateSectionCard {
                SectionEyebrow(
                    text = "Top Blocked Domains",
                    trailing = if (state.config.privacyBlur) "REDACTED" else "24H"
                )
                Spacer(modifier = Modifier.height(10.dp))

                state.topBlockedDomains.forEachIndexed { idx, item ->
                    if (idx > 0) {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 8.dp),
                            thickness = 1.5.dp,
                            color = colors.hairline
                        )
                    }
                    val displayName = if (state.config.privacyBlur) {
                        SampleTelemetry.redactDomain(item.domain)
                    } else {
                        item.domain
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            RankMedalBadge(rank = idx + 1)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = displayName,
                                    style = NullgateTextStyles.Domain,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.listName,
                                    style = NullgateTextStyles.Caption,
                                    color = colors.textMuted
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.gateBlockedContainer)
                                .border(1.5.dp, colors.gateBlocked.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                                .padding(horizontal = 9.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "%,d".format(item.hits),
                                style = NullgateTextStyles.Pill,
                                color = colors.gateBlocked
                            )
                        }
                    }
                }
            }
        }

        // Query Type Breakdown
        item {
            NullgateSectionCard {
                val totalQ = state.qtypeCounts.values.sum().coerceAtLeast(1L)
                SectionEyebrow(
                    text = "Query Types",
                    trailing = "%,d total".format(totalQ)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val accentList = listOf(colors.gateCached, colors.beetlePurple, colors.gateActive, colors.gateBlocked)
                    listOf("A", "AAAA", "HTTPS", "OTHER").forEachIndexed { idx, qt ->
                        val count = state.qtypeCounts[qt] ?: 0L
                        val pct = (count * 100.0) / totalQ.toDouble()
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.surfaceSubtle)
                                .border(2.dp, colors.hairline, RoundedCornerShape(14.dp))
                                .padding(vertical = 10.dp, horizontal = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = qt,
                                style = NullgateTextStyles.Pill,
                                color = accentList[idx]
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "%.0f%%".format(pct),
                                style = NullgateTextStyles.SectionTitle.copy(fontFeatureSettings = "tnum"),
                                color = colors.textPrimary
                            )
                            Text(
                                text = "%,d".format(count),
                                style = NullgateTextStyles.CaptionTnum,
                                color = colors.textMuted
                            )
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(6.dp)) }
    }
}

@Composable
private fun RankMedalBadge(rank: Int) {
    val colors = NullgateTheme.colors
    val (bg, lip, textCol) = when (rank) {
        1 -> Triple(colors.beeGold, colors.beeGoldLip, Color(0xFF2B2004))
        2 -> Triple(Color(0xFFC5D3DB), Color(0xFF8EA1AC), Color(0xFF131F24))
        3 -> Triple(colors.gateBlocked, colors.gateBlockedLip, Color.White)
        else -> Triple(colors.surfaceElevated, colors.cardLip, colors.textSecondary)
    }

    Box(
        modifier = Modifier
            .size(28.dp)
            .clip(CircleShape)
            .background(lip)
            .padding(bottom = 2.5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(bg),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "#$rank",
                style = NullgateTextStyles.Pill,
                color = textCol
            )
        }
    }
}

@Composable
private fun ImpactMiniStat(
    label: String,
    value: String,
    accent: Color
) {
    val colors = NullgateTheme.colors
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Text(
                text = label,
                style = NullgateTextStyles.Eyebrow,
                color = colors.textMuted
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = value,
            style = NullgateTextStyles.MetricValue,
            color = colors.textPrimary
        )
    }
}

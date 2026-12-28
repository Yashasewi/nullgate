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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nullgate.app.data.SampleTelemetry
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.ui.components.CopyGlyphIcon
import dev.nullgate.app.ui.components.LatencyHistogram
import dev.nullgate.app.ui.components.ListAttributionBar
import dev.nullgate.app.ui.components.NullgateSectionCard
import dev.nullgate.app.ui.components.PrivacyEyeIcon
import dev.nullgate.app.ui.components.SectionEyebrow
import dev.nullgate.app.ui.components.VaultButton
import dev.nullgate.app.ui.components.VaultLinearMeter
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme

/**
 * Swiss Privacy-Vault "Cohort of One" Insights Screen:
 * Authoritative Radio Impact Hero Card with subtle emerald atmospheric wash (zero mascot),
 * crisp Vault Violet & Periwinkle Latency Histogram, 6dp Top Triggering List meters,
 * and Top Blocked Domains.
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
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header + Blur + Vault Violet Copy Pill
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
                    VaultButton(
                        text = "",
                        onClick = onTogglePrivacyBlur,
                        containerColor = if (state.config.privacyBlur) colors.vaultVioletSoft else colors.surfaceCard,
                        borderColor = if (state.config.privacyBlur) colors.vaultViolet else colors.hairline,
                        cornerRadius = 999.dp,
                        height = 36.dp,
                        horizontalPadding = 10.dp,
                        leadingContent = {
                            PrivacyEyeIcon(
                                blurred = state.config.privacyBlur,
                                tint = if (state.config.privacyBlur) colors.vaultVioletInk else colors.textSecondary
                            )
                        }
                    )

                    VaultButton(
                        text = "Copy",
                        onClick = onCopyRedactedSummary,
                        containerColor = colors.vaultViolet,
                        contentColor = colors.onVaultViolet,
                        cornerRadius = 999.dp,
                        height = 36.dp,
                        horizontalPadding = 13.dp,
                        textStyle = NullgateTextStyles.ButtonSmall,
                        leadingContent = {
                            CopyGlyphIcon(tint = colors.onVaultViolet)
                        }
                    )
                }
            }
        }

        // Authoritative Radio Impact Hero Card with subtle emerald top atmospheric wash
        item {
            val shape = RoundedCornerShape(18.dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(colors.surfaceCard)
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to colors.emeraldSoft,
                                0.55f to Color.Transparent
                            )
                        )
                    )
                    .border(1.dp, colors.emeraldInk.copy(alpha = 0.30f), shape)
                    .padding(16.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "RADIO WAKEUPS SAVED",
                            style = NullgateTextStyles.Eyebrow,
                            color = colors.emeraldInk
                        )
                        Text(
                            text = "24-hour quiet shield",
                            style = NullgateTextStyles.Caption,
                            color = colors.textMuted
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "%,d".format(state.radioWakeupsSaved),
                            style = NullgateTextStyles.HeroMetric,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "modem bursts avoided",
                            style = NullgateTextStyles.BodyStrong,
                            color = colors.textSecondary,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = "%,d queries resolved locally on-device without waking your cellular or Wi-Fi radio.".format(localTotal),
                        style = NullgateTextStyles.Caption,
                        color = colors.textSecondary
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                    VaultLinearMeter(
                        progress = (localPct / 100.0).toFloat(),
                        fillColor = colors.emeraldInk,
                        endColor = colors.vaultViolet,
                        height = 6.dp
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.surfaceSubtle)
                            .border(1.dp, colors.hairline, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        ImpactMiniStat("LOCAL RATE", "%.1f%%".format(localPct), colors.emeraldInk)
                        ImpactMiniStat("CACHE HIT", "%.1f%%".format(state.cacheHitPct), colors.vaultVioletInk)
                        ImpactMiniStat("BLOCKED", "%.1f%%".format(state.blockRatePct), colors.periwinkleInk)
                    }
                }
            }
        }

        // Crisp Vault Violet & Periwinkle Latency Histogram
        item {
            LatencyHistogram(
                buckets = state.latencyBuckets,
                p50Ms = state.medianLatencyMs,
                p95Ms = state.p95LatencyMs
            )
        }

        // Top Triggering Lists with Sleek 6dp Progress Bars
        item {
            NullgateSectionCard {
                SectionEyebrow(
                    text = "Top Triggering Lists",
                    trailing = "%,d blocks".format(state.blockedQueries)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    state.listAttribution.forEachIndexed { idx, entry ->
                        val (barCol, inkCol) = when (idx) {
                            0 -> colors.emeraldInk to colors.emeraldInk
                            1 -> colors.vaultViolet to colors.vaultVioletInk
                            2 -> colors.periwinkle to colors.periwinkleInk
                            else -> colors.amber to colors.amberInk
                        }
                        ListAttributionBar(
                            item = entry,
                            barColor = barCol,
                            inkColor = inkCol
                        )
                    }
                }
            }
        }

        // Top Blocked Domains
        item {
            NullgateSectionCard {
                SectionEyebrow(
                    text = "Top Blocked Domains",
                    trailing = if (state.config.privacyBlur) "Redacted" else "24h"
                )
                Spacer(modifier = Modifier.height(10.dp))

                state.topBlockedDomains.forEachIndexed { idx, item ->
                    if (idx > 0) {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 8.dp),
                            thickness = 1.dp,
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
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(if (idx == 0) colors.vaultVioletSoft else colors.surfaceSubtle)
                                    .border(
                                        1.dp,
                                        if (idx == 0) colors.vaultViolet.copy(alpha = 0.45f) else colors.hairline,
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${idx + 1}",
                                    style = NullgateTextStyles.Pill,
                                    color = if (idx == 0) colors.vaultVioletInk else colors.textSecondary
                                )
                            }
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
                                .clip(CircleShape)
                                .background(colors.crimsonSoft)
                                .padding(horizontal = 9.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "%,d".format(item.hits),
                                style = NullgateTextStyles.Pill,
                                color = colors.crimsonInk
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
                    val accentList = listOf(
                        colors.vaultVioletInk,
                        colors.periwinkleInk,
                        colors.emeraldInk,
                        colors.amberInk
                    )
                    listOf("A", "AAAA", "HTTPS", "OTHER").forEachIndexed { idx, qt ->
                        val count = state.qtypeCounts[qt] ?: 0L
                        val pct = (count * 100.0) / totalQ.toDouble()
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(colors.surfaceSubtle)
                                .border(1.dp, colors.hairline, RoundedCornerShape(14.dp))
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
                    .size(6.dp)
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

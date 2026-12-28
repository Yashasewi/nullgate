package dev.nullgate.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nullgate.app.data.SampleTelemetry
import dev.nullgate.app.state.LatencyBucket
import dev.nullgate.app.state.ListAttributionItem
import dev.nullgate.app.state.QueryItem
import dev.nullgate.app.state.QueryOutcome
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme
import kotlin.math.sqrt

@Composable
fun NullgateSectionCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    VaultCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
        content = content
    )
}

@Composable
fun SectionEyebrow(
    text: String,
    modifier: Modifier = Modifier,
    trailing: String? = null
) {
    val colors = NullgateTheme.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text.uppercase(),
            style = NullgateTextStyles.Eyebrow,
            color = colors.textMuted
        )
        if (trailing != null) {
            Text(
                text = trailing,
                style = NullgateTextStyles.CaptionTnum,
                color = colors.textSecondary
            )
        }
    }
}

@Composable
fun ListAttributionBar(
    item: ListAttributionItem,
    barColor: Color,
    inkColor: Color,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = item.name,
                style = NullgateTextStyles.BodyStrong,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "%,d · %.0f%%".format(item.hits, item.share * 100f),
                style = NullgateTextStyles.CaptionTnum,
                color = inkColor
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        VaultLinearMeter(
            progress = item.share.coerceIn(0.05f, 1f),
            fillColor = barColor,
            height = 6.dp
        )
    }
}

@Composable
fun LatencyHistogram(
    buckets: List<LatencyBucket>,
    p50Ms: Double,
    p95Ms: Double,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    val maxCount = (buckets.maxOfOrNull { it.count } ?: 1L).coerceAtLeast(1L)

    NullgateSectionCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = "LATENCY DISTRIBUTION",
                    style = NullgateTextStyles.Eyebrow,
                    color = colors.textMuted
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Local mmap & cache vs upstream",
                    style = NullgateTextStyles.Caption,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.vaultVioletSoft)
                    .border(1.dp, colors.vaultViolet.copy(alpha = 0.35f), CircleShape)
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "p50 %.1fms · p95 %.1fms".format(p50Ms, p95Ms),
                    style = NullgateTextStyles.Pill,
                    color = colors.vaultVioletInk
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        val barShape = RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp, bottomStart = 2.dp, bottomEnd = 2.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surfaceSubtle)
                .border(1.dp, colors.hairline, RoundedCornerShape(14.dp))
                .padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            buckets.forEach { bucket ->
                val frac = sqrt((bucket.count.toFloat() / maxCount.toFloat()).coerceIn(0f, 1f))
                    .coerceIn(0.14f, 1f)
                val barColor = if (bucket.isLocal) colors.vaultViolet else colors.periwinkle
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.62f)
                                .fillMaxHeight(frac)
                                .clip(barShape)
                                .background(barColor)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = bucket.label,
                        style = NullgateTextStyles.Pill.copy(
                            fontSize = 9.5.sp,
                            letterSpacing = 0.sp
                        ),
                        color = colors.textSecondary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

/**
 * Refined Swiss Activity Query Row with quiet semantic source pills and compact hairline
 * `Allow` (emerald tint) / `Block` (muted crimson tint) flat pill buttons.
 */
@Composable
fun DomainActionRow(
    item: QueryItem,
    privacyBlur: Boolean,
    onToggleOverride: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    val displayDomain = if (privacyBlur) SampleTelemetry.redactDomain(item.domain) else item.domain
    val isBlocked = item.outcome == QueryOutcome.BLOCKED

    val (badgeText, badgeBg) = when {
        item.listName.contains("HaGeZi", ignoreCase = true) ->
            colors.vaultVioletInk to colors.vaultVioletSoft
        item.listName.contains("StevenBlack", ignoreCase = true) ->
            colors.amberInk to colors.amberSoft
        item.listName.contains("OISD", ignoreCase = true) || item.listName.contains("Custom Block", ignoreCase = true) ->
            colors.crimsonInk to colors.crimsonSoft
        item.outcome == QueryOutcome.CACHED ->
            colors.periwinkleInk to colors.periwinkleSoft
        else ->
            colors.emeraldInk to colors.emeraldSoft
    }

    val statusDot = when (item.outcome) {
        QueryOutcome.BLOCKED -> colors.crimsonInk
        QueryOutcome.CACHED -> colors.periwinkleInk
        QueryOutcome.ALLOWED -> colors.emeraldInk
    }

    VaultCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 15.dp,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(statusDot)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = displayDomain,
                    style = NullgateTextStyles.Domain,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(badgeBg)
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = item.listName,
                            style = NullgateTextStyles.Pill,
                            color = badgeText,
                            maxLines = 1
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(7.dp))
                            .background(colors.surfaceSubtle)
                            .border(1.dp, colors.hairline, RoundedCornerShape(7.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = item.qtype,
                            style = NullgateTextStyles.Pill,
                            color = colors.textSecondary
                        )
                    }
                    Text(
                        text = "${SampleTelemetry.formatLatency(item.latencyUs)} · ${item.timeLabel}",
                        style = NullgateTextStyles.CaptionTnum,
                        color = colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Compact Swiss hairline Allow (emerald) / Block (muted crimson) pill button
            VaultButton(
                text = if (isBlocked) "Allow" else "Block",
                onClick = onToggleOverride,
                containerColor = if (isBlocked) colors.emeraldSoft else colors.crimsonSoft,
                borderColor = if (isBlocked) colors.emeraldInk.copy(alpha = 0.45f) else colors.crimsonInk.copy(alpha = 0.45f),
                contentColor = if (isBlocked) colors.emeraldInk else colors.crimsonInk,
                cornerRadius = 999.dp,
                height = 32.dp,
                horizontalPadding = 13.dp,
                textStyle = NullgateTextStyles.ButtonSmall
            )
        }
    }
}

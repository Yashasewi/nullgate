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
import dev.nullgate.app.ui.theme.NullgateRadii
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme
import kotlin.math.sqrt

@Composable
fun NullgateSectionCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    DuoCard(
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

/**
 * Tactile Duolingo Metric Tile with colorful rounded icon badge and bold tabular figures.
 */
@Composable
fun MetricTile(
    eyebrow: String,
    value: String,
    sublabel: String,
    accentColor: Color,
    lipColor: Color,
    icon: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    DuoCard(
        modifier = modifier,
        cornerRadius = 18.dp,
        lipHeight = 4.dp,
        contentPadding = PaddingValues(13.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            DuoIconBadge(
                faceColor = accentColor,
                lipColor = lipColor,
                size = 34.dp,
                content = icon
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = eyebrow.uppercase(),
                    style = NullgateTextStyles.Eyebrow,
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = value,
                    style = NullgateTextStyles.MetricValue,
                    color = colors.textPrimary,
                    maxLines = 1
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = sublabel,
            style = NullgateTextStyles.CaptionTnum,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun ListAttributionBar(
    item: ListAttributionItem,
    accentColor: Color,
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
                color = accentColor
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        DuoGlossyProgressBar(
            progress = item.share.coerceIn(0.06f, 1f),
            fillColor = accentColor,
            height = 14.dp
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
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.gateCachedContainer)
                    .border(1.5.dp, colors.gateCached.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 9.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "p50 %.1fms · p95 %.1fms".format(p50Ms, p95Ms),
                    style = NullgateTextStyles.Pill,
                    color = colors.gateCached
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        val barShape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 3.dp, bottomEnd = 3.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(106.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surfaceSubtle)
                .border(1.5.dp, colors.hairline, RoundedCornerShape(14.dp))
                .padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            buckets.forEach { bucket ->
                val frac = sqrt((bucket.count.toFloat() / maxCount.toFloat()).coerceIn(0f, 1f))
                    .coerceIn(0.14f, 1f)
                val barColor = if (bucket.isLocal) colors.gateCached else colors.beetlePurple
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
                                .fillMaxWidth(0.68f)
                                .fillMaxHeight(frac)
                                .clip(barShape)
                                .background(barColor)
                        ) {
                            // Subtle top specular highlight on each histogram bar
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp, vertical = 3.dp)
                                    .height(3.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.30f))
                            )
                        }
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
 * Tactile Duolingo Activity Query Row with jewel-tone rule badges and chunky 3D mini
 * `ALLOW` (Feather Green) / `BLOCK` (Slate/Red) push button right at the point of action.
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

    // Distinct jewel-tone badge palette per rule source
    val (badgeText, badgeBg) = when {
        item.listName.contains("HaGeZi", ignoreCase = true) ->
            colors.beetlePurple to colors.beetlePurpleContainer
        item.listName.contains("StevenBlack", ignoreCase = true) ->
            colors.beeGold to colors.beeGoldContainer
        item.listName.contains("OISD", ignoreCase = true) || item.listName.contains("Custom Block", ignoreCase = true) ->
            colors.gateBlocked to colors.gateBlockedContainer
        item.outcome == QueryOutcome.CACHED ->
            colors.gateCached to colors.gateCachedContainer
        else ->
            colors.gateActive to colors.gateActiveContainer
    }

    val statusColor = when (item.outcome) {
        QueryOutcome.BLOCKED -> colors.gateBlocked
        QueryOutcome.CACHED -> colors.gateCached
        QueryOutcome.ALLOWED -> colors.gateActive
    }

    DuoCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        lipHeight = 3.dp,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(statusColor)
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
                            .clip(RoundedCornerShape(8.dp))
                            .background(badgeBg)
                            .border(1.dp, badgeText.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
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
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.surfaceSubtle)
                            .border(1.dp, colors.hairline, RoundedCornerShape(8.dp))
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

            // Chunky 3D mini ALLOW / BLOCK push button
            DuoPushButton(
                text = if (isBlocked) "Allow" else "Block",
                onClick = onToggleOverride,
                faceColor = if (isBlocked) colors.gateActive else colors.gateDanger,
                lipColor = if (isBlocked) colors.gateActiveLip else colors.gateDangerLip,
                textColor = Color.White,
                height = 34.dp,
                cornerRadius = 11.dp,
                lipHeight = 3.dp,
                horizontalPadding = 11.dp,
                textStyle = NullgateTextStyles.DuoButtonSmall
            )
        }
    }
}

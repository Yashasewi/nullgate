package dev.nullgate.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import dev.nullgate.app.data.SampleTelemetry
import dev.nullgate.app.state.GroupedQueryItem
import dev.nullgate.app.state.QueryOutcome
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme

/**
 * Middle-ellipsizes long hostnames while preserving the registrable domain tail
 * (e.g. `f2d90c…frame.googlesyndication.com`), so users can always tell who owns the host.
 */
internal fun middleEllipsizeDomain(domain: String, maxChars: Int = 34): String {
    if (domain.length <= maxChars || maxChars < 12) return domain
    val tailBudget = (maxChars * 0.68f).toInt().coerceAtLeast(14)
    val headBudget = (maxChars - tailBudget - 1).coerceAtLeast(5)
    return "${domain.take(headBudget)}…${domain.takeLast(tailBudget)}"
}

internal fun formatRelativeLookupTime(timestampMs: Long, fallbackLabel: String, nowMs: Long = System.currentTimeMillis()): String {
    if (timestampMs <= 0L) return fallbackLabel
    val elapsedSec = ((nowMs - timestampMs) / 1_000L).coerceAtLeast(0L)
    return when {
        elapsedSec < 45L -> "Just now"
        elapsedSec < 3_600L -> "${elapsedSec / 60L}m ago"
        elapsedSec < 86_400L -> "${elapsedSec / 3_600L}h ago"
        else -> fallbackLabel
    }
}

/**
 * Clean open-canvas Activity query row separated by 0.5.dp hairlines (zero card-soup).
 * Groups burst lookups (`×3`), middle-ellipsizes long hostnames, surfaces persistent
 * custom overrides (`Now allowed` / `Now blocked`), and reveals query type & latency on tap.
 */
@Composable
fun DomainActionRow(
    groupedItem: GroupedQueryItem,
    providerName: String,
    privacyBlur: Boolean,
    expanded: Boolean = false,
    onToggleExpand: () -> Unit = {},
    onToggleOverride: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    val item = groupedItem.representative
    val rawDomain = if (privacyBlur) SampleTelemetry.redactDomain(item.domain) else item.domain
    val displayDomain = middleEllipsizeDomain(rawDomain)

    val override = groupedItem.activeOverrideAction
    val isEffectivelyBlocked = groupedItem.effectiveBlocked
    val dotColor = if (isEffectivelyBlocked) colors.coral else colors.emerald
    val actionLabel = if (isEffectivelyBlocked) "Allow" else "Block"
    val actionColor = if (isEffectivelyBlocked) colors.emerald else colors.coral

    val statusPart = when {
        override == "allow" && item.outcome == QueryOutcome.BLOCKED ->
            "Now allowed · was ${item.listName}"
        override == "allow" ->
            "Allowed by custom rule"
        override == "deny" && item.outcome != QueryOutcome.BLOCKED ->
            "Now blocked · custom rule"
        override == "deny" ->
            "Blocked by custom rule"
        item.outcome == QueryOutcome.BLOCKED -> {
            val source = item.listName.trim()
            if (source.isEmpty() || source.equals("Custom Block", ignoreCase = true) || source.equals("Custom rule", ignoreCase = true)) {
                "Blocked by custom rule"
            } else {
                "Blocked by $source"
            }
        }
        item.outcome == QueryOutcome.CACHED -> "Allowed from cache"
        else -> {
            if (item.listName.equals("Custom Allow", ignoreCase = true)) {
                "Allowed by custom rule"
            } else {
                "Allowed via $providerName"
            }
        }
    }

    val countSuffix = if (groupedItem.count > 1) " · ×${groupedItem.count}" else ""
    val timeText = formatRelativeLookupTime(item.timestampMs, item.timeLabel)
    val timeSuffix = if (timeText.isNotBlank()) " · $timeText" else ""
    val subtitle = "$statusPart$countSuffix$timeSuffix"
    val subtitleColor = when {
        override == "allow" && item.outcome == QueryOutcome.BLOCKED -> colors.emerald
        override == "deny" && item.outcome != QueryOutcome.BLOCKED -> colors.coral
        else -> colors.textSecondary
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onToggleExpand)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = displayDomain,
                    style = NullgateTextStyles.RowTitle,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = NullgateTextStyles.Caption,
                    color = subtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box(
                modifier = Modifier
                    .offset(x = 8.dp)
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .semantics { contentDescription = "$actionLabel $rawDomain" }
                    .clickable(role = Role.Button, onClick = onToggleOverride)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Text(
                    text = actionLabel,
                    style = NullgateTextStyles.ButtonSmall,
                    color = actionColor,
                    maxLines = 1
                )
            }
        }

        AnimatedVisibility(visible = expanded) {
            val latencyText = if (item.latencyUs >= 1000L) {
                "%.1f ms".format(item.latencyUs / 1000.0)
            } else {
                "${item.latencyUs} µs"
            }
            val qtypeText = groupedItem.qtypes.joinToString(" · ")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 19.dp, end = 8.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (rawDomain != displayDomain) {
                    Text(
                        text = rawDomain,
                        style = NullgateTextStyles.Caption,
                        color = colors.textPrimary
                    )
                }
                Text(
                    text = buildString {
                        append(qtypeText)
                        if (item.timeLabel.isNotBlank()) append(" · ${item.timeLabel}")
                        if (item.latencyUs > 0L) append(" · $latencyText")
                    },
                    style = NullgateTextStyles.CaptionTnum,
                    color = colors.textMuted
                )
            }
        }
    }
}

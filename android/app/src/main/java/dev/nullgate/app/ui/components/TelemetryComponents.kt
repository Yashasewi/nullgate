package dev.nullgate.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import dev.nullgate.app.state.QueryItem
import dev.nullgate.app.state.QueryOutcome
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme

/**
 * Clean open-canvas Activity query row separated by 0.5.dp hairlines (zero card-soup).
 * Exactly 3 elements: status dot, domain + single plain-English subtitle, borderless
 * >= 48dp Allow/Block text action (eliminating right-edge button walls).
 */
@Composable
fun DomainActionRow(
    item: QueryItem,
    providerName: String,
    privacyBlur: Boolean,
    onToggleOverride: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    val displayDomain = if (privacyBlur) SampleTelemetry.redactDomain(item.domain) else item.domain
    val isBlocked = item.outcome == QueryOutcome.BLOCKED

    val dotColor = if (isBlocked) colors.coral else colors.emerald
    val actionLabel = if (isBlocked) "Allow" else "Block"
    val actionColor = if (isBlocked) colors.emerald else colors.coral
    val subtitle = when (item.outcome) {
        QueryOutcome.BLOCKED -> {
            if (item.listName.equals("Custom Block", ignoreCase = true)) {
                "Blocked by custom rule"
            } else {
                "Blocked by ${item.listName}"
            }
        }
        QueryOutcome.CACHED -> "Allowed from cache"
        QueryOutcome.ALLOWED -> {
            if (item.listName.equals("Custom Allow", ignoreCase = true)) {
                "Allowed by custom rule"
            } else {
                "Allowed via $providerName"
            }
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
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
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Box(
            modifier = Modifier
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .semantics { contentDescription = "$actionLabel $displayDomain" }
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
}

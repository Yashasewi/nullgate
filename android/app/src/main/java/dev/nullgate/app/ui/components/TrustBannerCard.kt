package dev.nullgate.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.nullgate.app.ui.theme.NullgateRadii
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme

enum class NoticeTone {
    AMBER,
    CORAL,
    NEUTRAL
}

/**
 * Compact, calm alert notice surface used sparingly ONLY for real system warnings
 * (e.g., Android Private DNS conflict, upstream outage, or battery restriction).
 */
@Composable
fun CalmNoticeSurface(
    title: String,
    body: String,
    tone: NoticeTone,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    primaryAction: Boolean = false,
    onAction: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null
) {
    val colors = NullgateTheme.colors
    val containerColor: Color
    val borderColor: Color
    val accentColor: Color

    when (tone) {
        NoticeTone.AMBER -> {
            containerColor = colors.amberSoft
            borderColor = colors.amber.copy(alpha = 0.30f)
            accentColor = colors.amber
        }
        NoticeTone.CORAL -> {
            containerColor = colors.coralSoft
            borderColor = colors.coral.copy(alpha = 0.30f)
            accentColor = colors.coral
        }
        NoticeTone.NEUTRAL -> {
            containerColor = colors.surfaceSubtle
            borderColor = colors.divider
            accentColor = colors.textPrimary
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(NullgateRadii.NoticeShape)
            .background(containerColor)
            .border(1.dp, borderColor, NullgateRadii.NoticeShape)
            .padding(18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                if (tone == NoticeTone.AMBER || tone == NoticeTone.CORAL) {
                    WarningGlyphIcon(
                        tint = accentColor,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = title,
                        style = NullgateTextStyles.RowTitleStrong,
                        color = colors.textPrimary
                    )
                    Text(
                        text = body,
                        style = NullgateTextStyles.BodySmall,
                        color = colors.textSecondary
                    )
                }
            }

            if (onDismiss != null) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clickable(role = Role.Button, onClick = onDismiss),
                    contentAlignment = Alignment.TopEnd
                ) {
                    Text(
                        text = "Dismiss",
                        style = NullgateTextStyles.ButtonSmall,
                        color = colors.textMuted
                    )
                }
            }
        }

        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(16.dp))
            CalmPillButton(
                text = actionLabel,
                onClick = onAction,
                containerColor = if (primaryAction) {
                    colors.violet
                } else if (colors.isDark) {
                    colors.surfaceSubtle
                } else {
                    Color.White
                },
                borderColor = if (primaryAction) null else borderColor,
                contentColor = if (primaryAction) colors.onViolet else accentColor,
                height = 48.dp,
                horizontalPadding = 22.dp,
                textStyle = if (primaryAction) NullgateTextStyles.Button else NullgateTextStyles.ButtonSmall,
                modifier = if (primaryAction) Modifier.fillMaxWidth() else Modifier
            )
        }
    }
}

/**
 * Calm plain-language Pre-VPN disclosure modal shown before Android's VpnService.prepare().
 * Consumes clicks inside the card so tapping the dialog body never accidentally dismisses it.
 */
@Composable
fun PreVpnDisclosureCard(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(if (colors.isDark) colors.surfaceElevated else Color.White)
            .border(1.dp, colors.divider, RoundedCornerShape(22.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .padding(24.dp)
    ) {
        Text(
            text = "How Nullgate protects your phone",
            style = NullgateTextStyles.TopBarTitle,
            color = colors.textPrimary
        )

        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Android asks for VPN permission so Nullgate can filter DNS requests directly on your device. None of your traffic is sent to a remote VPN server.",
            style = NullgateTextStyles.BodySmall,
            color = colors.textSecondary
        )

        Spacer(modifier = Modifier.height(18.dp))
        CalmHairline()
        Spacer(modifier = Modifier.height(16.dp))

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DisclosurePoint(
                title = "Only DNS requests are filtered",
                detail = "Your regular browsing and app data stay untouched."
            )
            DisclosurePoint(
                title = "Everything stays on your phone",
                detail = "Filter lists run locally with no accounts or tracking."
            )
            DisclosurePoint(
                title = "Pause or turn off anytime",
                detail = "One tap from Home or Quick Settings."
            )
        }

        Spacer(modifier = Modifier.height(22.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CalmPillButton(
                text = "Not now",
                onClick = onDismiss,
                containerColor = colors.surfaceSubtle,
                borderColor = colors.divider,
                contentColor = colors.textSecondary,
                height = 48.dp,
                modifier = Modifier.weight(1f)
            )
            CalmPillButton(
                text = "Continue",
                onClick = onConfirm,
                containerColor = colors.violet,
                contentColor = colors.onViolet,
                height = 48.dp,
                modifier = Modifier.weight(1.3f)
            )
        }
    }
}

@Composable
private fun DisclosurePoint(title: String, detail: String) {
    val colors = NullgateTheme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 7.dp)
                .size(6.dp)
                .clip(CircleShape)
                .background(colors.emerald)
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = NullgateTextStyles.RowTitleStrong,
                color = colors.textPrimary
            )
            Text(
                text = detail,
                style = NullgateTextStyles.Caption,
                color = colors.textSecondary
            )
        }
    }
}

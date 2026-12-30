package dev.nullgate.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.nullgate.app.ui.theme.NullgateRadii
import dev.nullgate.app.ui.theme.NullgateSpacing
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme

enum class NoticeTone {
    AMBER,
    CORAL,
    NEUTRAL
}

/**
 * Compact, borderless alert surface used sparingly ONLY for real system warnings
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
    val accentColor: Color

    when (tone) {
        NoticeTone.AMBER -> {
            containerColor = colors.amberSoft
            accentColor = colors.amber
        }
        NoticeTone.CORAL -> {
            containerColor = colors.coralSoft
            accentColor = colors.coral
        }
        NoticeTone.NEUTRAL -> {
            containerColor = colors.surfaceSubtle
            accentColor = colors.textPrimary
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(NullgateRadii.NoticeShape)
            .background(containerColor)
            .padding(NullgateSpacing.Md)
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
                Column(verticalArrangement = Arrangement.spacedBy(NullgateSpacing.Xxs)) {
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
                        .clip(NullgateRadii.ActionShape)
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
            Spacer(modifier = Modifier.height(NullgateSpacing.Md))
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
 * Consumes clicks inside the sheet so tapping the dialog body never accidentally dismisses it.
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
            .clip(NullgateRadii.ModalShape)
            .background(if (colors.isDark) colors.surfaceElevated else Color.White)
            .pointerInput(Unit) { detectTapGestures {} }
            .padding(NullgateSpacing.Lg)
    ) {
        Text(
            text = "How Nullgate protects your phone",
            style = NullgateTextStyles.TopBarTitle,
            color = colors.textPrimary
        )

        Spacer(modifier = Modifier.height(NullgateSpacing.Xs))
        Text(
            text = "Android asks for VPN permission so Nullgate can filter DNS requests directly on your device. None of your traffic is sent to a remote VPN server.",
            style = NullgateTextStyles.BodySmall,
            color = colors.textSecondary
        )

        Spacer(modifier = Modifier.height(NullgateSpacing.Md))
        CalmHairline()
        Spacer(modifier = Modifier.height(NullgateSpacing.Md))

        Column(verticalArrangement = Arrangement.spacedBy(NullgateSpacing.Sm)) {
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

        Spacer(modifier = Modifier.height(NullgateSpacing.Lg))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(NullgateSpacing.Sm)
        ) {
            CalmPillButton(
                text = "Not now",
                onClick = onDismiss,
                containerColor = colors.surfaceSubtle,
                contentColor = colors.textSecondary,
                height = 48.dp,
                modifier = Modifier.weight(1f)
            )
            CalmPillButton(
                text = "Allow VPN",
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

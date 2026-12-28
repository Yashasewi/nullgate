package dev.nullgate.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.nullgate.app.ui.theme.NullgateRadii
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme

enum class TrustTone {
    NEUTRAL,
    ACTIVE,
    CAUTION,
    WARNING_GOLD,
    DANGER
}

/**
 * Calm Swiss privacy-vault non-happy-path Trust Recovery Card (`1.dp` hairline border,
 * soft tinted surface, flat pill recovery action, ZERO 3D shadow lip).
 */
@Composable
fun TrustBannerCard(
    title: String,
    body: String,
    tone: TrustTone,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null
) {
    val colors = NullgateTheme.colors
    val containerColor: Color
    val borderColor: Color
    val accentInk: Color
    val ctaContainer: Color
    val ctaTextColor: Color

    when (tone) {
        TrustTone.NEUTRAL -> {
            containerColor = colors.surfaceCard
            borderColor = colors.hairline
            accentInk = colors.textPrimary
            ctaContainer = colors.surfaceElevated
            ctaTextColor = colors.textPrimary
        }
        TrustTone.ACTIVE -> {
            containerColor = colors.surfaceCard
            borderColor = colors.emeraldInk.copy(alpha = 0.42f)
            accentInk = colors.emeraldInk
            ctaContainer = colors.vaultViolet
            ctaTextColor = colors.onVaultViolet
        }
        TrustTone.CAUTION -> {
            containerColor = colors.amberSoft
            borderColor = colors.amber.copy(alpha = 0.45f)
            accentInk = colors.amberInk
            ctaContainer = colors.vaultViolet
            ctaTextColor = colors.onVaultViolet
        }
        TrustTone.WARNING_GOLD -> {
            containerColor = colors.amberSoft
            borderColor = colors.amber.copy(alpha = 0.45f)
            accentInk = colors.amberInk
            ctaContainer = colors.amber
            ctaTextColor = colors.onAmber
        }
        TrustTone.DANGER -> {
            containerColor = colors.crimsonSoft
            borderColor = colors.crimson.copy(alpha = 0.45f)
            accentInk = colors.crimsonInk
            ctaContainer = colors.crimson
            ctaTextColor = Color.White
        }
    }

    VaultCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = containerColor,
        borderColor = borderColor,
        cornerRadius = 16.dp,
        contentPadding = PaddingValues(14.dp)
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
                if (tone == TrustTone.CAUTION || tone == TrustTone.WARNING_GOLD || tone == TrustTone.DANGER) {
                    WarningGlyphIcon(
                        tint = accentInk,
                        modifier = Modifier.padding(top = 1.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(accentInk)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = title,
                        style = NullgateTextStyles.BodyStrong,
                        color = colors.textPrimary
                    )
                    Text(
                        text = body,
                        style = NullgateTextStyles.Caption,
                        color = colors.textSecondary
                    )
                }
            }

            if (onDismiss != null) {
                Text(
                    text = "Dismiss",
                    style = NullgateTextStyles.Pill,
                    color = colors.textMuted,
                    modifier = Modifier
                        .clip(NullgateRadii.ChipShape)
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                )
            }
        }

        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(12.dp))
            VaultButton(
                text = actionLabel,
                onClick = onAction,
                containerColor = ctaContainer,
                contentColor = ctaTextColor,
                cornerRadius = 999.dp,
                height = 38.dp,
                textStyle = NullgateTextStyles.ButtonSmall,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun SyncProgressBanner(
    statusText: String,
    progress: Float,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    VaultCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = colors.vaultVioletSoft,
        borderColor = colors.vaultViolet.copy(alpha = 0.45f),
        cornerRadius = 16.dp,
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = statusText,
                style = NullgateTextStyles.CaptionTnum,
                color = colors.textPrimary
            )
            Text(
                text = "${(progress * 100).toInt()}%",
                style = NullgateTextStyles.Pill,
                color = colors.vaultVioletInk
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        VaultLinearMeter(
            progress = progress,
            fillColor = colors.vaultViolet,
            endColor = colors.emeraldInk,
            height = 6.dp
        )
    }
}

/**
 * Calm Swiss Pre-VPN Permission Disclosure Card before invoking Android's VpnService.prepare().
 */
@Composable
fun PreVpnDisclosureCard(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    VaultCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 22.dp,
        contentPadding = PaddingValues(20.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ShieldEmblem(shieldState = ShieldState.PROTECTED, size = 48.dp)
            Column {
                Text(
                    text = "BEFORE ANDROID ASKS FOR VPN ACCESS",
                    style = NullgateTextStyles.Eyebrow,
                    color = colors.emeraldInk
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Local on-device DNS gate",
                    style = NullgateTextStyles.ScreenTitle,
                    color = colors.textPrimary
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Android uses a local VPN slot to filter DNS on-device. Zero traffic leaves through any remote VPN server.",
            style = NullgateTextStyles.Body,
            color = colors.textSecondary
        )

        Spacer(modifier = Modifier.height(14.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surfaceSubtle)
                .border(1.dp, colors.hairline, RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DisclosureBullet("DNS-only tunnel", "Only DNS queries touch Nullgate. App traffic stays in the kernel.")
            DisclosureBullet("Zero telemetry", "Filter database is compiled & mmap'd locally on your phone.")
            DisclosureBullet("Always reversible", "1-tap Pause or Disconnect anytime from Gate or Quick Settings.")
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            VaultButton(
                text = "Not Now",
                onClick = onDismiss,
                containerColor = colors.surfaceElevated,
                borderColor = colors.hairline,
                contentColor = colors.textSecondary,
                cornerRadius = 999.dp,
                height = 44.dp,
                modifier = Modifier.weight(1f)
            )
            VaultButton(
                text = "Protect Device",
                onClick = onConfirm,
                containerColor = colors.vaultViolet,
                contentColor = colors.onVaultViolet,
                cornerRadius = 999.dp,
                height = 44.dp,
                modifier = Modifier.weight(1.45f)
            )
        }
    }
}

@Composable
private fun DisclosureBullet(title: String, detail: String) {
    val colors = NullgateTheme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(6.dp)
                .clip(CircleShape)
                .background(colors.emeraldInk)
        )
        Column {
            Text(
                text = title,
                style = NullgateTextStyles.BodyStrong,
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

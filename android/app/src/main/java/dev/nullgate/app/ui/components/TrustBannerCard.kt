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
 * Tactile Duolingo-grade non-happy-path Trust Recovery Card (`2.dp` vibrant border + `4.dp` lip
 * + chunky 3D recovery push button).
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
    val accentColor: Color
    val lipColor: Color
    val buttonTextColor: Color

    when (tone) {
        TrustTone.NEUTRAL -> {
            containerColor = colors.surfaceBase
            accentColor = colors.textPrimary
            lipColor = colors.cardLip
            buttonTextColor = colors.textPrimary
        }
        TrustTone.ACTIVE -> {
            containerColor = colors.gateActiveContainer
            accentColor = colors.gateActive
            lipColor = colors.gateActiveLip
            buttonTextColor = Color.White
        }
        TrustTone.CAUTION -> {
            containerColor = colors.gateBlockedContainer
            accentColor = colors.gateBlocked
            lipColor = colors.gateBlockedLip
            buttonTextColor = Color.White
        }
        TrustTone.WARNING_GOLD -> {
            containerColor = colors.beeGoldContainer
            accentColor = colors.beeGold
            lipColor = colors.beeGoldLip
            buttonTextColor = Color(0xFF1F1906)
        }
        TrustTone.DANGER -> {
            containerColor = colors.gateDangerContainer
            accentColor = colors.gateDanger
            lipColor = colors.gateDangerLip
            buttonTextColor = Color.White
        }
    }

    DuoCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = containerColor,
        borderColor = accentColor.copy(alpha = 0.72f),
        lipColor = lipColor.copy(alpha = 0.65f),
        cornerRadius = 18.dp,
        lipHeight = 4.dp,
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
                        tint = accentColor,
                        modifier = Modifier.padding(top = 1.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .padding(top = 5.dp)
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(accentColor)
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
                    text = "DISMISS",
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
            DuoPushButton(
                text = actionLabel,
                onClick = onAction,
                faceColor = accentColor,
                lipColor = lipColor,
                textColor = buttonTextColor,
                height = 40.dp,
                cornerRadius = 13.dp,
                lipHeight = 3.dp,
                textStyle = NullgateTextStyles.DuoButtonSmall,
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
    DuoCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = colors.gateCachedContainer,
        borderColor = colors.gateCached.copy(alpha = 0.7f),
        lipColor = colors.gateCachedLip.copy(alpha = 0.6f),
        cornerRadius = 18.dp,
        lipHeight = 4.dp,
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
                color = colors.gateCached
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        DuoGlossyProgressBar(
            progress = progress,
            fillColor = colors.gateCached,
            height = 14.dp
        )
    }
}

/**
 * Calm Pre-VPN Permission Disclosure Card before invoking Android's system VpnService.prepare().
 */
@Composable
fun PreVpnDisclosureCard(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    DuoCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 24.dp,
        lipHeight = 5.dp,
        contentPadding = PaddingValues(20.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            NullieSentinelMascot(mood = NullieMood.ARMED, size = 60.dp)
            Column {
                Text(
                    text = "BEFORE ANDROID ASKS FOR VPN ACCESS",
                    style = NullgateTextStyles.Eyebrow,
                    color = colors.gateActive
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
                .border(2.dp, colors.hairline, RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DisclosureBullet("DNS-only tunnel", "Only DNS queries touch Nullgate. App traffic stays in the kernel.")
            DisclosureBullet("Zero telemetry", "Filter database is compiled & mmap'd locally on your phone.")
            DisclosureBullet("Always reversible", "1-tap Pause or Off anytime from Home or Quick Settings.")
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            DuoPushButton(
                text = "Not now",
                onClick = onDismiss,
                faceColor = colors.neutralFace,
                lipColor = colors.neutralLip,
                borderColor = colors.hairline,
                textColor = colors.textSecondary,
                showGloss = false,
                height = 46.dp,
                modifier = Modifier.weight(1f)
            )
            DuoPushButton(
                text = "Continue & Arm",
                onClick = onConfirm,
                faceColor = colors.gateActive,
                lipColor = colors.gateActiveLip,
                textColor = Color.White,
                height = 46.dp,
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
                .padding(top = 5.dp)
                .size(7.dp)
                .clip(CircleShape)
                .background(colors.gateActive)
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

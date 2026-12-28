package dev.nullgate.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nullgate.app.state.GateStatus
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme

/**
 * Proton VPN v6 × Swiss Privacy-Vault Hero Status Lockup.
 * Floats cleanly over the full-bleed TopAtmosphericGlow with a geometric ShieldEmblem,
 * authoritative protection status, concise live summary, and refined flat pill CTAs.
 */
@Composable
fun GateHeroLockup(
    state: NullgateUiState,
    onSelectOff: () -> Unit,
    onSelectArmed: () -> Unit,
    onTogglePausePicker: () -> Unit,
    onPauseDurationSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    val shieldState = resolveShieldState(
        gateStatus = state.gateStatus,
        privateDnsConflict = state.privateDnsConflict,
        upstreamDegraded = state.upstreamDegraded
    )

    val statusColor = when (shieldState) {
        ShieldState.PROTECTED -> colors.emeraldInk
        ShieldState.PAUSED, ShieldState.CONFLICT -> colors.amberInk
        ShieldState.UNPROTECTED -> colors.crimsonInk
    }

    val statusTitle = when (state.gateStatus) {
        GateStatus.ARMED -> if (state.privateDnsConflict) "Bypass Detected" else "Protected"
        GateStatus.PAUSED -> "Paused · ${state.formattedPauseClock}"
        GateStatus.OFF -> "Unprotected"
    }

    val ruleCountK = (state.dbRules / 1_000L).coerceAtLeast(1L)
    val statusSubtitle = when (state.gateStatus) {
        GateStatus.ARMED -> "On-device DNS gate · ${state.config.activeUpstreamSummary()} · ${ruleCountK}k rules"
        GateStatus.PAUSED -> if (state.pauseIndefinite) {
            "DNS pass-through active · Paused until restart"
        } else {
            "DNS pass-through active · Auto-resumes in ${state.formattedPauseClock}"
        }
        GateStatus.OFF -> "Local filtering inactive · Tap below to protect device"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 2.dp)
    ) {
        // Geometric ShieldEmblem + Authoritative Status Lockup
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ShieldEmblem(
                shieldState = shieldState,
                size = 58.dp
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = statusTitle,
                    style = NullgateTextStyles.DisplayStatus,
                    color = statusColor,
                    maxLines = 1
                )
                Text(
                    text = statusSubtitle,
                    style = NullgateTextStyles.CaptionTnum,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Proton Quick-Connect Action Row (Clean flat pills, zero 3D lip)
        when (state.gateStatus) {
            GateStatus.OFF -> {
                VaultButton(
                    text = "Protect Device",
                    onClick = onSelectArmed,
                    containerColor = colors.vaultViolet,
                    contentColor = colors.onVaultViolet,
                    cornerRadius = 999.dp,
                    height = 48.dp,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            GateStatus.ARMED -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    VaultButton(
                        text = "Disconnect",
                        onClick = onSelectOff,
                        containerColor = colors.surfaceCard,
                        borderColor = colors.hairline,
                        contentColor = colors.textPrimary,
                        cornerRadius = 999.dp,
                        height = 46.dp,
                        modifier = Modifier.weight(1f)
                    )
                    VaultButton(
                        text = if (state.showPausePicker) "Cancel Pause" else "Pause 15m",
                        onClick = onTogglePausePicker,
                        containerColor = if (state.showPausePicker) colors.amberSoft else colors.vaultVioletSoft,
                        borderColor = if (state.showPausePicker) colors.amber.copy(alpha = 0.55f) else colors.vaultViolet.copy(alpha = 0.45f),
                        contentColor = if (state.showPausePicker) colors.amberInk else colors.vaultVioletInk,
                        cornerRadius = 999.dp,
                        height = 46.dp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            GateStatus.PAUSED -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    VaultButton(
                        text = "Resume Protection",
                        onClick = onSelectArmed,
                        containerColor = colors.vaultViolet,
                        contentColor = colors.onVaultViolet,
                        cornerRadius = 999.dp,
                        height = 46.dp,
                        modifier = Modifier.weight(1.35f)
                    )
                    VaultButton(
                        text = "Disconnect",
                        onClick = onSelectOff,
                        containerColor = colors.surfaceCard,
                        borderColor = colors.hairline,
                        contentColor = colors.textSecondary,
                        cornerRadius = 999.dp,
                        height = 46.dp,
                        modifier = Modifier.weight(0.85f)
                    )
                }
            }
        }

        // Expandable Forgiveness Pause Duration Strip
        AnimatedVisibility(visible = state.showPausePicker) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VaultButton(
                        text = "15 min",
                        onClick = { onPauseDurationSelected(15) },
                        containerColor = colors.vaultViolet,
                        contentColor = colors.onVaultViolet,
                        cornerRadius = 12.dp,
                        height = 38.dp,
                        textStyle = NullgateTextStyles.ButtonSmall,
                        modifier = Modifier.weight(1f)
                    )
                    VaultButton(
                        text = "1 hour",
                        onClick = { onPauseDurationSelected(60) },
                        containerColor = colors.surfaceCard,
                        borderColor = colors.hairline,
                        contentColor = colors.textPrimary,
                        cornerRadius = 12.dp,
                        height = 38.dp,
                        textStyle = NullgateTextStyles.ButtonSmall,
                        modifier = Modifier.weight(1f)
                    )
                    VaultButton(
                        text = "Until restart",
                        onClick = { onPauseDurationSelected(0) },
                        containerColor = colors.surfaceCard,
                        borderColor = colors.hairline,
                        contentColor = colors.textPrimary,
                        cornerRadius = 12.dp,
                        height = 38.dp,
                        textStyle = NullgateTextStyles.ButtonSmall,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/**
 * NetShield-style 3-Column Protection Summary Card (`VaultCard`):
 * Displays Blocked | Cached | Wakeups saved with crisp vertical hairlines and
 * a sleek 6dp stacked efficiency meter.
 */
@Composable
fun NullgateShieldCard(
    state: NullgateUiState,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    val total = state.totalQueries.coerceAtLeast(1L).toFloat()
    val blockedFrac = state.blockedQueries / total
    val cachedFrac = state.cachedQueries / total
    val allowedPct = (state.allowedQueries * 100.0) / state.totalQueries.coerceAtLeast(1L)
    val localPct = ((state.blockedQueries + state.cachedQueries) * 100.0) / state.totalQueries.coerceAtLeast(1L)

    VaultCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Nullgate Shield",
                style = NullgateTextStyles.SectionTitle,
                color = colors.textPrimary
            )
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.emeraldSoft)
                    .border(1.dp, colors.emeraldInk.copy(alpha = 0.28f), CircleShape)
                    .padding(horizontal = 9.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "%.1f%% local".format(localPct),
                    style = NullgateTextStyles.Pill,
                    color = colors.emeraldInk
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 3 Clean Columns with Subtle Vertical Hairlines
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ShieldStatCol(
                dotColor = colors.emeraldInk,
                value = "%,d".format(state.blockedQueries),
                label = "Blocked",
                modifier = Modifier.weight(1f)
            )
            ShieldVertDivider()
            ShieldStatCol(
                dotColor = colors.vaultVioletInk,
                value = "%,d".format(state.cachedQueries),
                label = "Cached",
                modifier = Modifier.weight(1f)
            )
            ShieldVertDivider()
            ShieldStatCol(
                dotColor = colors.periwinkleInk,
                value = "%,d".format(state.radioWakeupsSaved),
                label = "Wakeups saved",
                modifier = Modifier.weight(1.1f)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))
        HorizontalDivider(color = colors.hairline.copy(alpha = 0.65f), thickness = 1.dp)
        Spacer(modifier = Modifier.height(12.dp))

        // Sleek 6dp Stacked Efficiency Meter
        VaultStackedMeter(
            firstFraction = blockedFrac,
            secondFraction = cachedFrac,
            firstColor = colors.emeraldInk,
            secondColor = colors.vaultViolet,
            remainderColor = colors.chartForwarded,
            height = 6.dp
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "%.1f%% blocked · %.1f%% cached · %.1f%% upstream".format(
                state.blockRatePct,
                state.cacheHitPct,
                allowedPct
            ),
            style = NullgateTextStyles.CaptionTnum,
            color = colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ShieldStatCol(
    dotColor: androidx.compose.ui.graphics.Color,
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = value,
            style = NullgateTextStyles.MetricValue,
            color = colors.textPrimary,
            maxLines = 1
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = label,
                style = NullgateTextStyles.Caption,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ShieldVertDivider() {
    Box(
        modifier = Modifier
            .padding(horizontal = 6.dp)
            .width(1.dp)
            .height(34.dp)
            .background(NullgateTheme.colors.hairline)
    )
}

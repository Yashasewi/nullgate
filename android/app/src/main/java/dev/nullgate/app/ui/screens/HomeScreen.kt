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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nullgate.app.state.GateStatus
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.ui.components.GateHeroLockup
import dev.nullgate.app.ui.components.NullgateMark
import dev.nullgate.app.ui.components.NullgateShieldCard
import dev.nullgate.app.ui.components.TopAtmosphericGlow
import dev.nullgate.app.ui.components.TrafficSparklineChart
import dev.nullgate.app.ui.components.TrustBannerCard
import dev.nullgate.app.ui.components.TrustTone
import dev.nullgate.app.ui.components.VaultCard
import dev.nullgate.app.ui.components.resolveShieldState
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme

@Composable
fun HomeScreen(
    state: NullgateUiState,
    onSelectOff: () -> Unit,
    onSelectArmed: () -> Unit,
    onTogglePausePicker: () -> Unit,
    onPauseDurationSelected: (Int) -> Unit,
    onResumeNow: () -> Unit,
    onDismissFirstRun: () -> Unit,
    onOpenNetworkSettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onSwitchFallbackUpstream: () -> Unit,
    onNavigateToSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    val shieldState = resolveShieldState(
        gateStatus = state.gateStatus,
        privateDnsConflict = state.privateDnsConflict,
        upstreamDegraded = state.upstreamDegraded
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgCanvas)
    ) {
        // Full-bleed Proton VPN v6-style top atmospheric status mist
        TopAtmosphericGlow(
            shieldState = shieldState,
            height = 280.dp,
            modifier = Modifier.align(Alignment.TopCenter)
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Minimal Swiss Top Bar
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        NullgateMark(gateStatus = state.gateStatus, size = 26.dp)
                        Text(
                            text = "Nullgate",
                            style = NullgateTextStyles.ScreenTitle,
                            color = colors.textPrimary
                        )
                    }

                    // Quiet Swiss telemetry badge
                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.surfaceCard.copy(alpha = 0.85f))
                            .border(1.dp, colors.hairline, CircleShape)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(
                                    when (state.gateStatus) {
                                        GateStatus.ARMED -> colors.emeraldInk
                                        GateStatus.PAUSED -> colors.amberInk
                                        GateStatus.OFF -> colors.textMuted
                                    }
                                )
                        )
                        Text(
                            text = "%.1f MB · mmap".format(state.engineRssMb),
                            style = NullgateTextStyles.Pill,
                            color = colors.textSecondary
                        )
                    }
                }
            }

            // Hero Status Lockup (floats directly over the atmospheric glow)
            item {
                GateHeroLockup(
                    state = state,
                    onSelectOff = onSelectOff,
                    onSelectArmed = onSelectArmed,
                    onTogglePausePicker = onTogglePausePicker,
                    onPauseDurationSelected = onPauseDurationSelected
                )
            }

            // Calm 1dp Hairline Trust Recovery Banners
            if (state.gateStatus == GateStatus.PAUSED) {
                item {
                    val pauseTitle = if (state.pauseIndefinite) {
                        "Gate paused · Until restart"
                    } else {
                        "Gate paused · Resumes in ${state.formattedPauseClock}"
                    }
                    TrustBannerCard(
                        title = pauseTitle,
                        body = "DNS queries are bypassing local filtering temporarily. Protection resumes automatically when the timer ends.",
                        tone = TrustTone.CAUTION,
                        actionLabel = "Resume Now",
                        onAction = onResumeNow
                    )
                }
            }

            if (state.privateDnsConflict) {
                item {
                    val spec = state.privateDnsSpecifier?.let { " ($it)" } ?: ""
                    TrustBannerCard(
                        title = "Private DNS conflict$spec",
                        body = "Android's Private DNS sends queries directly over port 853, bypassing Nullgate. Set Private DNS to Off or Automatic.",
                        tone = TrustTone.WARNING_GOLD,
                        actionLabel = "Open Network Settings",
                        onAction = onOpenNetworkSettings
                    )
                }
            }

            if (state.upstreamDegraded) {
                item {
                    TrustBannerCard(
                        title = "Upstream degraded · Retrying",
                        body = state.upstreamErrorMessage
                            ?: "${state.config.activeUpstreamSummary()} failed recent health checks. Cached entries continue serving locally.",
                        tone = TrustTone.DANGER,
                        actionLabel = "Switch Preset",
                        onAction = onSwitchFallbackUpstream
                    )
                }
            }

            if (state.batteryRestricted) {
                item {
                    TrustBannerCard(
                        title = "Battery restriction active",
                        body = "Android Doze may suspend the headless :vpn process in the background. Allow unrestricted execution for uninterrupted DNS.",
                        tone = TrustTone.WARNING_GOLD,
                        actionLabel = "Allow Unrestricted",
                        onAction = onOpenBatterySettings
                    )
                }
            }

            if (!state.config.firstRunBannerDismissed && state.gateStatus == GateStatus.OFF) {
                item {
                    TrustBannerCard(
                        title = "100% local · Zero telemetry · Runs on-device",
                        body = "No account, no remote VPN server, no tracking. Tap Protect Device above to start filtering DNS locally.",
                        tone = TrustTone.ACTIVE,
                        onDismiss = onDismissFirstRun
                    )
                }
            }

            // NetShield-Style 3-Column Protection Card
            item {
                NullgateShieldCard(state = state)
            }

            // Compact 2-Column Bento Row: Engine + Upstream
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    VaultCard(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(14.dp)
                    ) {
                        Text(
                            text = "ENGINE",
                            style = NullgateTextStyles.Eyebrow,
                            color = colors.textMuted
                        )
                        Spacer(modifier = Modifier.height(5.dp))
                        Text(
                            text = "%.1f ms".format(state.medianLatencyMs),
                            style = NullgateTextStyles.MetricValue,
                            color = colors.textPrimary,
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "%.1f MB · mmap".format(state.engineRssMb),
                            style = NullgateTextStyles.CaptionTnum,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    VaultCard(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(14.dp),
                        onClick = onNavigateToSettings
                    ) {
                        Text(
                            text = "UPSTREAM",
                            style = NullgateTextStyles.Eyebrow,
                            color = colors.textMuted
                        )
                        Spacer(modifier = Modifier.height(5.dp))
                        Text(
                            text = state.config.activeUpstreamSummary(),
                            style = NullgateTextStyles.SectionTitle,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(5.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (state.upstreamDegraded) colors.crimsonInk else colors.emeraldInk)
                            )
                            Text(
                                text = if (state.upstreamDegraded) "Degraded" else "Encrypted",
                                style = NullgateTextStyles.Caption,
                                color = colors.textSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // 24-Hour Stacked DNS Activity Card
            item {
                TrafficSparklineChart(points = state.hourly24h)
            }

            item { Spacer(modifier = Modifier.height(6.dp)) }
        }
    }
}

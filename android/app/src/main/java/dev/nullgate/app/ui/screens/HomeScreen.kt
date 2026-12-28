package dev.nullgate.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.nullgate.app.state.GateStatus
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.ui.components.BoltGlyphIcon
import dev.nullgate.app.ui.components.ChipGlyphIcon
import dev.nullgate.app.ui.components.FlameGlyphIcon
import dev.nullgate.app.ui.components.GateHeroCard
import dev.nullgate.app.ui.components.MetricTile
import dev.nullgate.app.ui.components.NullgateMark
import dev.nullgate.app.ui.components.ShieldGlyphIcon
import dev.nullgate.app.ui.components.SignalGlyphIcon
import dev.nullgate.app.ui.components.TrafficSparklineChart
import dev.nullgate.app.ui.components.TrustBannerCard
import dev.nullgate.app.ui.components.TrustTone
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

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgCanvas),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Duolingo-style top stat header bar (zero text wrap at 412dp)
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
                    NullgateMark(gateStatus = state.gateStatus, size = 28.dp)
                    Text(
                        text = "Nullgate",
                        style = NullgateTextStyles.ScreenTitle,
                        color = colors.textPrimary
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Fox Orange Streak Pill
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.gateBlockedContainer)
                            .border(2.dp, colors.gateBlocked.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FlameGlyphIcon(tint = colors.gateBlocked, size = 14.dp)
                        Text(
                            text = "14d",
                            style = NullgateTextStyles.Pill,
                            color = colors.gateBlocked
                        )
                    }

                    // Feather Green Ultra-Low RAM Pill
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.gateActiveContainer)
                            .border(2.dp, colors.gateActive.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        BoltGlyphIcon(tint = colors.gateActive, size = 14.dp)
                        Text(
                            text = "%.1f MB".format(state.engineRssMb),
                            style = NullgateTextStyles.Pill,
                            color = colors.gateActive
                        )
                    }
                }
            }
        }

        // Tactile Non-Happy-Path Trust Recovery Cards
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
                    actionLabel = "Resume now",
                    onAction = onResumeNow
                )
            }
        }

        if (state.privateDnsConflict) {
            item {
                val spec = state.privateDnsSpecifier?.let { " ($it)" } ?: ""
                TrustBannerCard(
                    title = "Private DNS conflict detected$spec",
                    body = "Android's Private DNS setting sends queries directly over port 853, bypassing Nullgate. Set Private DNS to Off or Automatic.",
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
                    actionLabel = "Switch preset",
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
                    body = "No account, no remote VPN server, no tracking. Tap ARMED below to start filtering DNS locally.",
                    tone = TrustTone.ACTIVE,
                    onDismiss = onDismissFirstRun
                )
            }
        }

        // Hero DuoCard: Nullie Sentinel + Bold Telemetry + Glossy Bar + 3D Push Controls
        item {
            GateHeroCard(
                state = state,
                onSelectOff = onSelectOff,
                onSelectArmed = onSelectArmed,
                onTogglePausePicker = onTogglePausePicker,
                onPauseDurationSelected = onPauseDurationSelected,
                onUpstreamClick = onNavigateToSettings
            )
        }

        // 2x2 Tactile DuoCard Metric Tiles with Vibrant Icon Badges
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricTile(
                        eyebrow = "Blocked",
                        value = "%,d".format(state.blockedQueries),
                        sublabel = "%.1f%% of 24h traffic".format(state.blockRatePct),
                        accentColor = colors.gateBlocked,
                        lipColor = colors.gateBlockedLip,
                        icon = { ShieldGlyphIcon(tint = Color.White, size = 18.dp) },
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        eyebrow = "Cache Hit",
                        value = "%.1f%%".format(state.cacheHitPct),
                        sublabel = "%,d local replies".format(state.cachedQueries),
                        accentColor = colors.gateCached,
                        lipColor = colors.gateCachedLip,
                        icon = { BoltGlyphIcon(tint = Color.White, size = 18.dp) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MetricTile(
                        eyebrow = "Radio Saved",
                        value = "%,d".format(state.radioWakeupsSaved),
                        sublabel = "Wakeups avoided",
                        accentColor = colors.gateActive,
                        lipColor = colors.gateActiveLip,
                        icon = { SignalGlyphIcon(tint = Color.White, size = 18.dp) },
                        modifier = Modifier.weight(1f)
                    )
                    MetricTile(
                        eyebrow = "Engine",
                        value = "%.1f ms".format(state.medianLatencyMs),
                        sublabel = "%.1f MB RSS · mmap".format(state.engineRssMb),
                        accentColor = colors.beetlePurple,
                        lipColor = colors.beetlePurpleLip,
                        icon = { ChipGlyphIcon(tint = Color.White, size = 18.dp) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Glossy 24-Hour DNS Activity Bar Chart DuoCard
        item {
            TrafficSparklineChart(points = state.hourly24h)
        }

        item { Spacer(modifier = Modifier.height(6.dp)) }
    }
}

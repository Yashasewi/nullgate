package dev.nullgate.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nullgate.app.state.GateStatus
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.ui.components.CalmHairline
import dev.nullgate.app.ui.components.CalmNoticeSurface
import dev.nullgate.app.ui.components.CalmPillButton
import dev.nullgate.app.ui.components.NoticeTone
import dev.nullgate.app.ui.components.NullgateMark
import dev.nullgate.app.ui.components.ShieldPowerDial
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
    onOpenSummary: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    val hasTrustAlert = state.privateDnsConflict || state.upstreamDegraded || state.batteryRestricted

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Whisper-quiet Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    NullgateMark(size = 20.dp, tint = colors.textPrimary)
                    Text(
                        text = "Nullgate",
                        style = NullgateTextStyles.TopBarTitle,
                        color = colors.textPrimary
                    )
                }

                Text(
                    text = state.config.activeProviderName(),
                    style = NullgateTextStyles.ButtonSmall.copy(fontSize = 14.sp),
                    color = colors.textSecondary,
                    modifier = Modifier
                        .clickable(onClick = onNavigateToSettings)
                        .padding(vertical = 6.dp, horizontal = 4.dp)
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            // Vast Centered Atmospheric Hero (ONE focal point, NO cards)
            ShieldPowerDial(
                gateStatus = state.gateStatus,
                pauseClockLabel = state.formattedPauseClock,
                pauseIndefinite = state.pauseIndefinite,
                onTap = {
                    when (state.gateStatus) {
                        GateStatus.ARMED -> onSelectOff()
                        GateStatus.PAUSED -> onResumeNow()
                        GateStatus.OFF -> onSelectArmed()
                    }
                }
            )

            Spacer(modifier = Modifier.height(24.dp))

            when (state.gateStatus) {
                GateStatus.ARMED -> {
                    Text(
                        text = "Protected",
                        style = NullgateTextStyles.DisplayStatus,
                        color = colors.emerald,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Blocking ads and trackers",
                        style = NullgateTextStyles.Body,
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    CalmPillButton(
                        text = if (state.showPausePicker) "Cancel" else "Pause for 15 min",
                        onClick = onTogglePausePicker,
                        containerColor = colors.surfaceSubtle,
                        borderColor = colors.divider,
                        contentColor = colors.textPrimary,
                        height = 44.dp,
                        horizontalPadding = 24.dp
                    )

                    AnimatedVisibility(visible = state.showPausePicker) {
                        Row(
                            modifier = Modifier.padding(top = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CalmPillButton(
                                text = "15 min",
                                onClick = { onPauseDurationSelected(15) },
                                containerColor = colors.surfaceElevated,
                                borderColor = colors.divider,
                                contentColor = colors.textPrimary,
                                height = 38.dp,
                                horizontalPadding = 16.dp,
                                textStyle = NullgateTextStyles.ButtonSmall
                            )
                            CalmPillButton(
                                text = "1 hour",
                                onClick = { onPauseDurationSelected(60) },
                                containerColor = colors.surfaceSubtle,
                                borderColor = colors.divider,
                                contentColor = colors.textSecondary,
                                height = 38.dp,
                                horizontalPadding = 16.dp,
                                textStyle = NullgateTextStyles.ButtonSmall
                            )
                            CalmPillButton(
                                text = "Until restart",
                                onClick = { onPauseDurationSelected(0) },
                                containerColor = colors.surfaceSubtle,
                                borderColor = colors.divider,
                                contentColor = colors.textSecondary,
                                height = 38.dp,
                                horizontalPadding = 16.dp,
                                textStyle = NullgateTextStyles.ButtonSmall
                            )
                        }
                    }
                }

                GateStatus.PAUSED -> {
                    Text(
                        text = "Paused",
                        style = NullgateTextStyles.DisplayStatus,
                        color = colors.amber,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (state.pauseIndefinite) {
                            "Paused until your phone restarts"
                        } else {
                            "Resumes automatically in ${state.formattedPauseClock}"
                        },
                        style = NullgateTextStyles.Body.copy(fontFeatureSettings = "tnum"),
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    CalmPillButton(
                        text = "Resume protection",
                        onClick = onResumeNow,
                        containerColor = colors.violet,
                        contentColor = colors.onViolet,
                        height = 48.dp,
                        horizontalPadding = 28.dp
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = "Turn off",
                        style = NullgateTextStyles.ButtonSmall.copy(fontSize = 14.sp),
                        color = colors.textSecondary,
                        modifier = Modifier
                            .clickable(onClick = onSelectOff)
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }

                GateStatus.OFF -> {
                    Text(
                        text = "Not protected",
                        style = NullgateTextStyles.DisplayStatus,
                        color = colors.coral,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Protection is turned off",
                        style = NullgateTextStyles.Body,
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    CalmPillButton(
                        text = "Turn on protection",
                        onClick = onSelectArmed,
                        containerColor = colors.violet,
                        contentColor = colors.onViolet,
                        height = 48.dp,
                        horizontalPadding = 28.dp
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // Single 0.5dp horizontal hairline separating bottom zone
            CalmHairline()

            if (hasTrustAlert) {
                Spacer(modifier = Modifier.height(20.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (state.privateDnsConflict) {
                        val spec = state.privateDnsSpecifier?.let { " ($it)" } ?: ""
                        CalmNoticeSurface(
                            title = "Private DNS conflict",
                            body = "Private DNS$spec is bypassing Nullgate. Set Private DNS to Off or Automatic.",
                            tone = NoticeTone.AMBER,
                            actionLabel = "Open network settings",
                            onAction = onOpenNetworkSettings
                        )
                    }

                    if (state.upstreamDegraded) {
                        CalmNoticeSurface(
                            title = "DNS provider unreachable",
                            body = state.upstreamErrorMessage
                                ?: "${state.config.activeProviderName()} is not responding. Cached answers still work on your device.",
                            tone = NoticeTone.CORAL,
                            actionLabel = "Switch DNS provider",
                            onAction = onSwitchFallbackUpstream
                        )
                    }

                    if (state.batteryRestricted) {
                        CalmNoticeSurface(
                            title = "Background battery limit",
                            body = "Android may pause Nullgate in the background. Allow unrestricted battery use to stay protected.",
                            tone = NoticeTone.AMBER,
                            actionLabel = "Open battery settings",
                            onAction = onOpenBatterySettings
                        )
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))
            } else if (!state.config.firstRunBannerDismissed && state.gateStatus == GateStatus.OFF) {
                Spacer(modifier = Modifier.height(20.dp))
                CalmNoticeSurface(
                    title = "Private by design",
                    body = "Filtering happens directly on your phone with no account, no remote VPN server, and no tracking.",
                    tone = NoticeTone.NEUTRAL,
                    onDismiss = onDismissFirstRun
                )
                Spacer(modifier = Modifier.height(22.dp))
            } else {
                // Quiet Bottom Two-Number Strip (NO cards, NO charts, NO progress bars)
                Spacer(modifier = Modifier.height(22.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "%,d".format(state.blockedQueries),
                            style = NullgateTextStyles.StatNumber,
                            color = colors.textPrimary,
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Blocked today",
                            style = NullgateTextStyles.Caption,
                            color = colors.textSecondary,
                            maxLines = 1
                        )
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "%.0f%%".format(state.localHandledPct),
                            style = NullgateTextStyles.StatNumber,
                            color = colors.textPrimary,
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Handled on device",
                            style = NullgateTextStyles.Caption,
                            color = colors.textSecondary,
                            maxLines = 1
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "View today's summary",
                    style = NullgateTextStyles.ButtonSmall.copy(fontSize = 14.sp),
                    color = colors.textSecondary,
                    modifier = Modifier
                        .clickable(onClick = onOpenSummary)
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                )

                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

package dev.nullgate.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nullgate.app.state.GateStatus
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.ui.components.CalmHairline
import dev.nullgate.app.ui.components.CalmNoticeSurface
import dev.nullgate.app.ui.components.CalmPillButton
import dev.nullgate.app.ui.components.ForwardChevronIcon
import dev.nullgate.app.ui.components.NoticeTone
import dev.nullgate.app.ui.components.NullgateMark
import dev.nullgate.app.ui.components.ShieldPowerDial
import dev.nullgate.app.ui.components.WarningGlyphIcon
import dev.nullgate.app.ui.theme.NullgateRadii
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme

@Composable
fun HomeScreen(
    state: NullgateUiState,
    onSelectOff: () -> Unit,
    onSelectArmed: () -> Unit,
    onPauseDurationSelected: (Int) -> Unit,
    onResumeNow: () -> Unit,
    onDismissFirstRun: () -> Unit,
    onOpenNetworkSettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onSwitchFallbackUpstream: () -> Unit,
    onOpenSummary: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    val hasCriticalAlert = state.privateDnsConflict || state.upstreamDegraded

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
            // Whisper-quiet Top Bar (Ø Nullgate alone)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp, bottom = 8.dp),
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

            Spacer(modifier = Modifier.weight(1.0f))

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

                    // Honest 1-tap immediate 15-minute pause
                    CalmPillButton(
                        text = "Pause for 15 min",
                        onClick = { onPauseDurationSelected(15) },
                        containerColor = colors.surfaceSubtle,
                        borderColor = colors.divider,
                        contentColor = colors.textPrimary,
                        height = 48.dp,
                        horizontalPadding = 26.dp
                    )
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
                            "Until your phone restarts"
                        } else {
                            "Resumes automatically"
                        },
                        style = NullgateTextStyles.Body,
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(24.dp))

                    if (hasCriticalAlert) {
                        // Secondary tonal button when a critical system trust alert holds primary CTA focus
                        CalmPillButton(
                            text = "Resume protection",
                            onClick = onResumeNow,
                            containerColor = colors.surfaceSubtle,
                            borderColor = colors.divider,
                            contentColor = colors.textPrimary,
                            height = 48.dp,
                            horizontalPadding = 28.dp
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        QuietHomeTextAction(
                            text = "Turn off",
                            onClick = onSelectOff
                        )
                    } else {
                        CalmPillButton(
                            text = "Resume protection",
                            onClick = onResumeNow,
                            containerColor = colors.violet,
                            contentColor = colors.onViolet,
                            height = 52.dp,
                            horizontalPadding = 30.dp
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // Calm row of >= 48dp quick duration & power-off links
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            QuietHomeTextAction(
                                text = "1 hour",
                                onClick = { onPauseDurationSelected(60) }
                            )
                            QuietHomeTextAction(
                                text = "Until restart",
                                onClick = { onPauseDurationSelected(0) }
                            )
                            QuietHomeTextAction(
                                text = "Turn off",
                                onClick = onSelectOff
                            )
                        }
                    }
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
                        containerColor = if (hasCriticalAlert) colors.surfaceSubtle else colors.violet,
                        borderColor = if (hasCriticalAlert) colors.divider else null,
                        contentColor = if (hasCriticalAlert) colors.textPrimary else colors.onViolet,
                        height = if (hasCriticalAlert) 48.dp else 52.dp,
                        horizontalPadding = 30.dp
                    )
                }
            }

            Spacer(modifier = Modifier.weight(0.75f))

            if (hasCriticalAlert) {
                // Zero orphan hairline above bordered notice surface (no double-framing)
                Spacer(modifier = Modifier.height(16.dp))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (state.privateDnsConflict) {
                        val host = state.privateDnsSpecifier?.takeIf { it.isNotBlank() }
                            ?: "A system Private DNS server"
                        CalmNoticeSurface(
                            title = "Android Private DNS is active",
                            body = "$host is bypassing Nullgate. Switch it to Off or Automatic so blocking works.",
                            tone = NoticeTone.AMBER,
                            actionLabel = "Open network settings",
                            primaryAction = true,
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
                            primaryAction = !state.privateDnsConflict,
                            onAction = onSwitchFallbackUpstream
                        )
                    }

                    if (state.batteryRestricted) {
                        CalmNoticeSurface(
                            title = "Background battery limit",
                            body = "Android may pause Nullgate in the background. Allow unrestricted battery use to stay protected.",
                            tone = NoticeTone.AMBER,
                            actionLabel = "Open battery settings",
                            primaryAction = false,
                            onAction = onOpenBatterySettings
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            } else if (!state.config.firstRunBannerDismissed && state.gateStatus == GateStatus.OFF) {
                Spacer(modifier = Modifier.height(16.dp))
                CalmNoticeSurface(
                    title = "Private by design",
                    body = "Filtering happens directly on your phone with no account, no remote VPN server, and no tracking.",
                    tone = NoticeTone.NEUTRAL,
                    onDismiss = onDismissFirstRun
                )
                Spacer(modifier = Modifier.height(24.dp))
            } else {
                if (state.batteryRestricted) {
                    // Compact non-blocking battery reminder so live stats & Today's summary stay visible
                    Spacer(modifier = Modifier.height(12.dp))
                    CompactBatteryReminderRow(onClick = onOpenBatterySettings)
                    Spacer(modifier = Modifier.height(18.dp))
                } else {
                    // Single 0.5dp horizontal hairline above the quiet two-number strip
                    CalmHairline()
                    Spacer(modifier = Modifier.height(24.dp))
                }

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
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Blocked today",
                            style = NullgateTextStyles.Caption,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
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
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Answered locally",
                            style = NullgateTextStyles.Caption,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clickable(role = Role.Button, onClick = onOpenSummary)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = "View today's summary",
                        style = NullgateTextStyles.ButtonSmall.copy(fontSize = 14.sp),
                        color = colors.textSecondary
                    )
                    ForwardChevronIcon(tint = colors.textSecondary)
                }

                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun CompactBatteryReminderRow(onClick: () -> Unit) {
    val colors = NullgateTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(NullgateRadii.NoticeShape)
            .background(colors.amberSoft)
            .border(1.dp, colors.amber.copy(alpha = 0.28f), NullgateRadii.NoticeShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        WarningGlyphIcon(tint = colors.amber)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "Background battery limit",
                style = NullgateTextStyles.ButtonSmall,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Allow unrestricted battery so Android won't pause Nullgate",
                style = NullgateTextStyles.Caption,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        ForwardChevronIcon(tint = colors.amber)
    }
}

@Composable
private fun QuietHomeTextAction(
    text: String,
    onClick: () -> Unit
) {
    val colors = NullgateTheme.colors
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = NullgateTextStyles.ButtonSmall.copy(fontSize = 14.sp),
            color = colors.textSecondary,
            maxLines = 1
        )
    }
}

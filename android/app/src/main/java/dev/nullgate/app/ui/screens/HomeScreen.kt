package dev.nullgate.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nullgate.app.state.GateStatus
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.ui.components.CalmHairline
import dev.nullgate.app.ui.components.CalmNoticeSurface
import dev.nullgate.app.ui.components.CalmPillButton
import dev.nullgate.app.ui.components.CalmProgressBar
import dev.nullgate.app.ui.components.ForwardChevronIcon
import dev.nullgate.app.ui.components.NoticeTone
import dev.nullgate.app.ui.components.NullgateMark
import dev.nullgate.app.ui.components.ShieldPowerDial
import dev.nullgate.app.ui.components.WarningGlyphIcon
import dev.nullgate.app.ui.theme.NullgateRadii
import dev.nullgate.app.ui.theme.NullgateSpacing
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
    onDismissBatteryBanner: () -> Unit = {},
    onRetrySync: () -> Unit = {},
    onOpenNetworkSettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onSwitchFallbackUpstream: () -> Unit,
    onOpenSummary: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    val showCaptivePortalBanner = state.captivePortalDetected &&
        state.gateStatus == GateStatus.ARMED &&
        !state.privateDnsConflict
    val hasCriticalAlert = state.privateDnsConflict || state.upstreamDegraded || showCaptivePortalBanner
    val showBatteryBanner = state.isBatteryBannerVisible
    val hasEnabledLists = state.filterLists.any { it.enabled }
    val listsPreparing = state.gateStatus == GateStatus.ARMED && !state.hasActiveRules && state.syncProgress.isSyncing
    val listsMissing = state.gateStatus == GateStatus.ARMED && !state.hasActiveRules && !state.syncProgress.isSyncing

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
                .padding(horizontal = NullgateSpacing.Lg),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Whisper-quiet Top Bar (Ø Nullgate alone)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp, bottom = NullgateSpacing.Xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NullgateSpacing.Xs)
            ) {
                NullgateMark(size = 20.dp, tint = colors.textPrimary)
                Text(
                    text = "Nullgate",
                    style = NullgateTextStyles.TopBarTitle,
                    color = colors.textPrimary
                )
            }

            Spacer(modifier = Modifier.weight(0.75f))

            // Centered hero dial (ONE focal point, NO cards)
            ShieldPowerDial(
                gateStatus = state.gateStatus,
                pauseClockLabel = state.formattedPauseClock,
                pauseIndefinite = state.pauseIndefinite,
                isSettingUp = listsPreparing || listsMissing,
                onTap = {
                    when (state.gateStatus) {
                        GateStatus.ARMED -> onSelectOff()
                        GateStatus.PAUSED -> onResumeNow()
                        GateStatus.OFF -> onSelectArmed()
                    }
                }
            )

            Spacer(modifier = Modifier.height(NullgateSpacing.Lg))

            val statusTitle = when (state.gateStatus) {
                GateStatus.ARMED -> when {
                    listsPreparing -> "Setting up"
                    listsMissing -> if (hasEnabledLists) "Lists not ready" else "No lists active"
                    else -> "Protected"
                }
                GateStatus.PAUSED -> "Paused"
                GateStatus.OFF -> "Not protected"
            }
            val statusColor = when (state.gateStatus) {
                GateStatus.ARMED -> if (listsPreparing || listsMissing) colors.amber else colors.emerald
                GateStatus.PAUSED -> colors.amber
                GateStatus.OFF -> colors.coral
            }
            val statusSubtitle = when (state.gateStatus) {
                GateStatus.ARMED -> when {
                    listsPreparing -> state.syncProgress.statusText.ifBlank { "Downloading filter lists" }
                    listsMissing -> state.syncProgress.lastError
                        ?: if (hasEnabledLists) {
                            "Filter lists haven't downloaded yet"
                        } else {
                            "Enable a filter list in Lists to start blocking"
                        }
                    else -> "Blocking ads and trackers"
                }
                GateStatus.PAUSED -> if (state.pauseIndefinite) {
                    "Until your phone restarts"
                } else {
                    "Resumes automatically"
                }
                GateStatus.OFF -> "DNS filtering is off"
            }

            Text(
                text = statusTitle,
                style = NullgateTextStyles.DisplayStatus,
                color = statusColor,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(NullgateSpacing.Xxs))
            Text(
                text = statusSubtitle,
                style = NullgateTextStyles.Body,
                color = colors.textSecondary,
                textAlign = TextAlign.Center,
                maxLines = if (listsMissing) 2 else 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(NullgateSpacing.Lg))

            // Fixed minimum-height action slot prevents the Shield Power Dial from jumping vertically
            // when switching between Off, Setting up, Protected, and Paused states.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 108.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when (state.gateStatus) {
                    GateStatus.ARMED -> {
                        when {
                            listsPreparing -> {
                                Spacer(modifier = Modifier.height(NullgateSpacing.Xs))
                                CalmProgressBar(
                                    progress = state.syncProgress.progress,
                                    height = 2.5.dp,
                                    color = colors.emerald,
                                    trackColor = colors.divider,
                                    modifier = Modifier.fillMaxWidth(0.56f)
                                )
                                Spacer(modifier = Modifier.height(NullgateSpacing.Md))
                                QuietHomeTextAction(
                                    text = "Turn off",
                                    onClick = onSelectOff
                                )
                            }

                            listsMissing -> {
                                if (hasEnabledLists) {
                                    CalmPillButton(
                                        text = "Download lists",
                                        onClick = onRetrySync,
                                        containerColor = colors.violet,
                                        contentColor = colors.onViolet,
                                        height = 48.dp,
                                        horizontalPadding = 26.dp
                                    )
                                    Spacer(modifier = Modifier.height(NullgateSpacing.Xs))
                                }
                                QuietHomeTextAction(
                                    text = "Turn off",
                                    onClick = onSelectOff
                                )
                            }

                            else -> {
                                CalmPillButton(
                                    text = "Pause for 15 min",
                                    onClick = { onPauseDurationSelected(15) },
                                    containerColor = colors.surfaceSubtle,
                                    contentColor = colors.textPrimary,
                                    height = 48.dp,
                                    horizontalPadding = 26.dp
                                )
                                Spacer(modifier = Modifier.height(NullgateSpacing.Xs))
                                QuietHomeTextAction(
                                    text = "Turn off",
                                    onClick = onSelectOff
                                )
                            }
                        }
                    }

                    GateStatus.PAUSED -> {
                        if (hasCriticalAlert) {
                            // Secondary tonal button when a critical system trust alert holds primary CTA focus
                            CalmPillButton(
                                text = "Resume protection",
                                onClick = onResumeNow,
                                containerColor = colors.surfaceSubtle,
                                contentColor = colors.textPrimary,
                                height = 48.dp,
                                horizontalPadding = 28.dp
                            )
                            Spacer(modifier = Modifier.height(NullgateSpacing.Xs))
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
                            Spacer(modifier = Modifier.height(NullgateSpacing.Xs))
                            Row(
                                modifier = Modifier
                                    .widthIn(max = 312.dp)
                                    .fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.Center
                                ) {
                                    QuietHomeTextAction(
                                        text = "1 hour",
                                        onClick = { onPauseDurationSelected(60) }
                                    )
                                }
                                Box(
                                    modifier = Modifier.weight(1.15f),
                                    contentAlignment = Alignment.Center
                                ) {
                                    QuietHomeTextAction(
                                        text = "Until restart",
                                        onClick = { onPauseDurationSelected(0) }
                                    )
                                }
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.Center
                                ) {
                                    QuietHomeTextAction(
                                        text = "Turn off",
                                        onClick = onSelectOff
                                    )
                                }
                            }
                        }
                    }

                    GateStatus.OFF -> {
                        CalmPillButton(
                            text = "Turn on protection",
                            onClick = onSelectArmed,
                            containerColor = if (hasCriticalAlert) colors.surfaceSubtle else colors.violet,
                            contentColor = if (hasCriticalAlert) colors.textPrimary else colors.onViolet,
                            height = if (hasCriticalAlert) 48.dp else 52.dp,
                            horizontalPadding = 30.dp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.weight(0.60f))

            if (hasCriticalAlert) {
                Spacer(modifier = Modifier.height(NullgateSpacing.Md))

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(NullgateSpacing.Sm)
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

                    if (showCaptivePortalBanner) {
                        CalmNoticeSurface(
                            title = "Wi-Fi sign-in required",
                            body = "This network has a login page. Pause briefly if the sign-in screen won't load.",
                            tone = NoticeTone.AMBER,
                            actionLabel = "Pause now",
                            primaryAction = !state.privateDnsConflict && !state.upstreamDegraded,
                            onAction = { onPauseDurationSelected(15) }
                        )
                    }

                    if (showBatteryBanner) {
                        CalmNoticeSurface(
                            title = "Background battery limit",
                            body = "Android may pause Nullgate in the background. Allow unrestricted battery use to stay protected.",
                            tone = NoticeTone.AMBER,
                            actionLabel = "Open battery settings",
                            primaryAction = false,
                            onAction = onOpenBatterySettings,
                            onDismiss = onDismissBatteryBanner
                        )
                    }
                }

                Spacer(modifier = Modifier.height(NullgateSpacing.Lg))
            } else if (!state.config.firstRunBannerDismissed && state.gateStatus == GateStatus.OFF) {
                Spacer(modifier = Modifier.height(NullgateSpacing.Md))
                CalmNoticeSurface(
                    title = "On-device DNS filtering",
                    body = "Filtering happens directly on your phone with no account, no remote VPN server, and no tracking.",
                    tone = NoticeTone.NEUTRAL,
                    onDismiss = onDismissFirstRun
                )
                Spacer(modifier = Modifier.height(NullgateSpacing.Lg))
            } else {
                if (showBatteryBanner) {
                    Spacer(modifier = Modifier.height(NullgateSpacing.Sm))
                    CompactBatteryReminderRow(
                        onClick = onOpenBatterySettings,
                        onDismiss = onDismissBatteryBanner
                    )
                    Spacer(modifier = Modifier.height(NullgateSpacing.Sm))
                    CalmHairline()
                    Spacer(modifier = Modifier.height(NullgateSpacing.Md))
                } else {
                    CalmHairline()
                    Spacer(modifier = Modifier.height(NullgateSpacing.Lg))
                }

                val rightValue = if (state.totalQueries > 0L) {
                    "%.1f%%".format(state.blockRatePct)
                } else {
                    "0"
                }
                val rightCaption = if (state.totalQueries > 0L) {
                    "Of %,d lookups".format(state.totalQueries)
                } else {
                    "Lookups today"
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .semantics(mergeDescendants = true) {},
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "%,d".format(state.blockedQueries),
                            style = NullgateTextStyles.StatNumber,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(NullgateSpacing.Xxs))
                        Text(
                            text = "Blocked today",
                            style = NullgateTextStyles.Caption,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .semantics(mergeDescendants = true) {},
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = rightValue,
                            style = NullgateTextStyles.StatNumber,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(NullgateSpacing.Xxs))
                        Text(
                            text = rightCaption,
                            style = NullgateTextStyles.Caption,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(NullgateSpacing.Sm))

                Row(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(NullgateRadii.ActionShape)
                        .clickable(role = Role.Button, onClick = onOpenSummary)
                        .padding(horizontal = NullgateSpacing.Md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(NullgateSpacing.Xxs)
                ) {
                    Text(
                        text = "View today's summary",
                        style = NullgateTextStyles.ButtonSmall,
                        color = colors.textSecondary
                    )
                    ForwardChevronIcon(tint = colors.textSecondary)
                }

                Spacer(modifier = Modifier.height(NullgateSpacing.Xs))
            }
        }
    }
}

@Composable
private fun CompactBatteryReminderRow(
    onClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = NullgateTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(NullgateRadii.NoticeShape)
            .background(colors.amberSoft)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(start = NullgateSpacing.Md, end = NullgateSpacing.Xs, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NullgateSpacing.Sm)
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
                text = "Tap to allow unrestricted battery so Android won't pause Nullgate",
                style = NullgateTextStyles.Caption,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .clip(NullgateRadii.ActionShape)
                .semantics { contentDescription = "Dismiss battery reminder for 7 days" }
                .clickable(role = Role.Button, onClick = onDismiss)
                .padding(horizontal = NullgateSpacing.Xs),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Later",
                style = NullgateTextStyles.Caption,
                color = colors.textMuted,
                maxLines = 1
            )
        }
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
            .clip(NullgateRadii.ActionShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = NullgateSpacing.Sm),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = NullgateTextStyles.ButtonSmall,
            color = colors.textSecondary,
            maxLines = 1
        )
    }
}

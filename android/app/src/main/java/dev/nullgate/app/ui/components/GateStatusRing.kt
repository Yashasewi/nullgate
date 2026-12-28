package dev.nullgate.app.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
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
import dev.nullgate.app.ui.theme.NullgateRadii
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme

/**
 * Duolingo-grade Hero Gate Card:
 * Pairs our expressive Nullie Shield-Owl Sentinel mascot with bold tabular telemetry,
 * glossy local-resolution progress bar, 3-way split pill, and chunky 3D tactile
 * `OFF` / `ARMED` / `PAUSE` push buttons.
 */
@Composable
fun GateHeroCard(
    state: NullgateUiState,
    onSelectOff: () -> Unit,
    onSelectArmed: () -> Unit,
    onTogglePausePicker: () -> Unit,
    onPauseDurationSelected: (Int) -> Unit,
    onUpstreamClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    val mood = resolveNullieMood(
        gateStatus = state.gateStatus,
        privateDnsConflict = state.privateDnsConflict,
        upstreamDegraded = state.upstreamDegraded
    )

    val statusAccent = when (mood) {
        NullieMood.ARMED -> colors.gateActive
        NullieMood.PAUSED -> colors.gateBlocked
        NullieMood.CONFLICT -> colors.beeGold
        NullieMood.OFF -> colors.textMuted
    }
    val statusContainer = when (mood) {
        NullieMood.ARMED -> colors.gateActiveContainer
        NullieMood.PAUSED -> colors.gateBlockedContainer
        NullieMood.CONFLICT -> colors.beeGoldContainer
        NullieMood.OFF -> colors.surfaceSubtle
    }
    val statusBadgeText = when (state.gateStatus) {
        GateStatus.ARMED -> if (state.privateDnsConflict) "BYPASS ALERT" else "GATE ARMED"
        GateStatus.PAUSED -> "PAUSED · ${state.formattedPauseClock}"
        GateStatus.OFF -> "GATE STANDBY"
    }

    val localRate = if (state.totalQueries == 0L) 0f
    else (state.blockedQueries + state.cachedQueries).toFloat() / state.totalQueries.toFloat()

    DuoCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp)
    ) {
        // Top status pill + active encrypted upstream pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(statusContainer)
                    .border(1.5.dp, statusAccent.copy(alpha = 0.55f), CircleShape)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(statusAccent)
                )
                Text(
                    text = statusBadgeText,
                    style = NullgateTextStyles.Eyebrow,
                    color = statusAccent
                )
            }

            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(colors.surfaceElevated)
                    .border(1.5.dp, colors.hairline, CircleShape)
                    .clickable(onClick = onUpstreamClick)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (state.upstreamDegraded) colors.gateDanger else colors.gateActive)
                )
                Text(
                    text = state.config.activeUpstreamSummary(),
                    style = NullgateTextStyles.Pill,
                    color = colors.textPrimary,
                    maxLines = 1
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Nullie Shield-Owl Sentinel + Bold Hero Readout
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            NullieSentinelMascot(
                mood = mood,
                size = 92.dp
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                when (state.gateStatus) {
                    GateStatus.ARMED -> {
                        Text(
                            text = "%.1f%%".format(state.blockRatePct),
                            style = NullgateTextStyles.HeroMetric,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "TRACKERS BLOCKED TODAY",
                            style = NullgateTextStyles.Eyebrow,
                            color = colors.gateBlocked
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "%,d queries · %.1f%% local".format(
                                state.totalQueries,
                                localRate * 100f
                            ),
                            style = NullgateTextStyles.CaptionTnum,
                            color = colors.textSecondary
                        )
                    }

                    GateStatus.PAUSED -> {
                        Text(
                            text = state.formattedPauseClock,
                            style = NullgateTextStyles.HeroClock,
                            color = colors.gateBlocked
                        )
                        Text(
                            text = if (state.pauseIndefinite) "PAUSED UNTIL RESTART" else "RESUMES AUTOMATICALLY",
                            style = NullgateTextStyles.Eyebrow,
                            color = colors.textSecondary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "DNS pass-through · Tap Armed to resume",
                            style = NullgateTextStyles.Caption,
                            color = colors.textMuted
                        )
                    }

                    GateStatus.OFF -> {
                        Text(
                            text = "0.0.0.0",
                            style = NullgateTextStyles.HeroClock,
                            color = colors.textMuted
                        )
                        Text(
                            text = "GATE DISARMED",
                            style = NullgateTextStyles.Eyebrow,
                            color = colors.textMuted
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Tap ARMED below to filter locally",
                            style = NullgateTextStyles.Caption,
                            color = colors.textSecondary
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Glossy Duolingo Local Resolution / Pause Progress Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = when (state.gateStatus) {
                    GateStatus.ARMED -> "%.1f%% handled locally · zero radio".format(localRate * 100f)
                    GateStatus.PAUSED -> if (state.pauseIndefinite) {
                        "Paused · Waiting for restart"
                    } else {
                        "Pause countdown · Auto-resumes"
                    }
                    GateStatus.OFF -> "Local filtering inactive · VPN stopped"
                },
                style = NullgateTextStyles.CaptionTnum,
                color = colors.textSecondary
            )
            Text(
                text = when (state.gateStatus) {
                    GateStatus.ARMED -> "%,d / %,d".format(state.blockedQueries + state.cachedQueries, state.totalQueries)
                    GateStatus.PAUSED -> if (state.pauseIndefinite) "∞" else "${state.formattedPauseClock} left"
                    GateStatus.OFF -> "STANDBY"
                },
                style = NullgateTextStyles.Pill,
                color = when (state.gateStatus) {
                    GateStatus.ARMED -> colors.gateActive
                    GateStatus.PAUSED -> colors.gateBlocked
                    GateStatus.OFF -> colors.textMuted
                }
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        DuoGlossyProgressBar(
            progress = when (state.gateStatus) {
                GateStatus.ARMED -> localRate
                GateStatus.PAUSED -> {
                    val total = (state.config.pauseDurationMinutes.coerceAtLeast(1) * 60).toFloat()
                    (state.pauseRemainingSec / total).coerceIn(0.08f, 1f)
                }
                GateStatus.OFF -> 0.08f
            },
            fillColor = when (state.gateStatus) {
                GateStatus.ARMED -> colors.gateActive
                GateStatus.PAUSED -> colors.gateBlocked
                GateStatus.OFF -> colors.textMuted
            },
            height = 15.dp
        )

        Spacer(modifier = Modifier.height(12.dp))

        // 3-Way Tabular Inline Summary
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surfaceSubtle)
                .border(2.dp, colors.hairline, RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SplitStatChip(colors.gateBlocked, "Blocked", "%,d".format(state.blockedQueries))
            SplitDivider()
            SplitStatChip(colors.gateCached, "Cached", "%,d".format(state.cachedQueries))
            SplitDivider()
            SplitStatChip(colors.textSecondary, "Allowed", "%,d".format(state.allowedQueries))
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Chunky Duolingo 3D Push Buttons: OFF · ARMED · PAUSE
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val isOff = state.gateStatus == GateStatus.OFF
            val isArmed = state.gateStatus == GateStatus.ARMED && !state.showPausePicker
            val isPause = state.gateStatus == GateStatus.PAUSED || state.showPausePicker

            DuoPushButton(
                text = "Off",
                onClick = onSelectOff,
                faceColor = if (isOff) colors.gateDanger else colors.neutralFace,
                lipColor = if (isOff) colors.gateDangerLip else colors.neutralLip,
                borderColor = if (isOff) null else colors.hairline,
                textColor = if (isOff) Color.White else colors.textSecondary,
                showGloss = isOff,
                height = 44.dp,
                horizontalPadding = 8.dp,
                modifier = Modifier.weight(0.85f)
            )
            DuoPushButton(
                text = "Armed",
                onClick = onSelectArmed,
                faceColor = if (isArmed) colors.gateActive else colors.neutralFace,
                lipColor = if (isArmed) colors.gateActiveLip else colors.neutralLip,
                borderColor = if (isArmed) null else colors.hairline,
                textColor = if (isArmed) Color.White else colors.textSecondary,
                showGloss = isArmed,
                height = 44.dp,
                horizontalPadding = 8.dp,
                modifier = Modifier.weight(1.25f)
            )
            DuoPushButton(
                text = "Pause",
                onClick = onTogglePausePicker,
                faceColor = if (isPause) colors.gateBlocked else colors.neutralFace,
                lipColor = if (isPause) colors.gateBlockedLip else colors.neutralLip,
                borderColor = if (isPause) null else colors.hairline,
                textColor = if (isPause) Color.White else colors.textSecondary,
                showGloss = isPause,
                height = 44.dp,
                horizontalPadding = 8.dp,
                modifier = Modifier.weight(0.95f)
            )
        }

        // Expandable 1-Tap Forgiveness Pause Duration Strip
        AnimatedVisibility(visible = state.showPausePicker) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DuoPushButton(
                        text = "15 min",
                        onClick = { onPauseDurationSelected(15) },
                        faceColor = colors.gateBlocked,
                        lipColor = colors.gateBlockedLip,
                        height = 38.dp,
                        cornerRadius = 12.dp,
                        lipHeight = 3.dp,
                        textStyle = NullgateTextStyles.DuoButtonSmall,
                        modifier = Modifier.weight(1f)
                    )
                    DuoPushButton(
                        text = "1 hour",
                        onClick = { onPauseDurationSelected(60) },
                        faceColor = colors.neutralFace,
                        lipColor = colors.neutralLip,
                        borderColor = colors.hairline,
                        textColor = colors.textPrimary,
                        showGloss = false,
                        height = 38.dp,
                        cornerRadius = 12.dp,
                        lipHeight = 3.dp,
                        textStyle = NullgateTextStyles.DuoButtonSmall,
                        modifier = Modifier.weight(1f)
                    )
                    DuoPushButton(
                        text = "Restart",
                        onClick = { onPauseDurationSelected(0) },
                        faceColor = colors.neutralFace,
                        lipColor = colors.neutralLip,
                        borderColor = colors.hairline,
                        textColor = colors.textPrimary,
                        showGloss = false,
                        height = 38.dp,
                        cornerRadius = 12.dp,
                        lipHeight = 3.dp,
                        textStyle = NullgateTextStyles.DuoButtonSmall,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun SplitStatChip(
    dotColor: Color,
    label: String,
    count: String
) {
    val colors = NullgateTheme.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Column {
            Text(
                text = label,
                style = NullgateTextStyles.Caption,
                color = colors.textMuted
            )
            Text(
                text = count,
                style = NullgateTextStyles.CaptionTnum,
                color = colors.textPrimary
            )
        }
    }
}

@Composable
private fun SplitDivider() {
    Box(
        modifier = Modifier
            .width(1.5.dp)
            .height(24.dp)
            .background(NullgateTheme.colors.hairline)
    )
}

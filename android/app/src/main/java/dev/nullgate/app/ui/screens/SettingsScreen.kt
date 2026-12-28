package dev.nullgate.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nullgate.app.data.BlockMode
import dev.nullgate.app.data.ThemeMode
import dev.nullgate.app.data.UpstreamPreset
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.ui.components.CopyGlyphIcon
import dev.nullgate.app.ui.components.NullgateSectionCard
import dev.nullgate.app.ui.components.SectionEyebrow
import dev.nullgate.app.ui.components.VaultButton
import dev.nullgate.app.ui.components.VaultCard
import dev.nullgate.app.ui.components.VaultLinearMeter
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme
import kotlin.math.abs

@Composable
fun SettingsScreen(
    state: NullgateUiState,
    onSelectUpstreamPreset: (UpstreamPreset) -> Unit,
    onSelectBlockMode: (BlockMode) -> Unit,
    onBlockTtlChanged: (Int) -> Unit,
    onToggleFastRejectDot853: (Boolean) -> Unit,
    onToggleCacheEnabled: (Boolean) -> Unit,
    onCacheMinTtlChanged: (Int) -> Unit,
    onCacheMaxTtlChanged: (Int) -> Unit,
    onCacheNegativeTtlChanged: (Int) -> Unit,
    onCacheServeStaleChanged: (Int) -> Unit,
    onFlushCache: () -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onToggleStartOnBoot: (Boolean) -> Unit,
    onExportConfig: () -> Unit,
    onImportConfigSample: () -> Unit,
    onCopyDiagnostics: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    val config = state.config
    val ttlSteps = listOf(5, 15, 30, 60, 120, 300, 600, 1800, 3600)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgCanvas),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Settings",
                        style = NullgateTextStyles.ScreenTitle,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Encrypted upstream, blocking & TTL engine",
                        style = NullgateTextStyles.Caption,
                        color = colors.textMuted
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(colors.surfaceCard)
                        .border(1.dp, colors.hairline, CircleShape)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = "v0.1.0 · Local",
                        style = NullgateTextStyles.Pill,
                        color = colors.textSecondary
                    )
                }
            }
        }

        // 2-Column Flat Hairline Encrypted DNS Cards (#6D4AFF border + emerald active dot)
        item {
            NullgateSectionCard {
                SectionEyebrow(
                    text = "Upstream Encrypted DNS",
                    trailing = config.activeUpstreamSummary()
                )
                Spacer(modifier = Modifier.height(10.dp))

                val curated = listOf(
                    UpstreamPreset.CLOUDFLARE_DOH,
                    UpstreamPreset.QUAD9_DOH,
                    UpstreamPreset.MULLVAD_DOH,
                    UpstreamPreset.ADGUARD_DOH,
                    UpstreamPreset.CLOUDFLARE_DOT,
                    UpstreamPreset.QUAD9_DOT
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    curated.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEach { preset ->
                                UpstreamPresetTile(
                                    preset = preset,
                                    selected = config.upstreamPreset == preset,
                                    onClick = { onSelectUpstreamPreset(preset) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    UpstreamPresetTile(
                        preset = UpstreamPreset.CUSTOM,
                        selected = config.upstreamPreset == UpstreamPreset.CUSTOM,
                        onClick = { onSelectUpstreamPreset(UpstreamPreset.CUSTOM) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Sleek Segmented Block Response Mode + Refined Block Response TTL Stepper
        item {
            NullgateSectionCard {
                SectionEyebrow(
                    text = "Block Response Mode",
                    trailing = config.blockMode.label
                )
                Spacer(modifier = Modifier.height(10.dp))

                // M3 Expressive Segmented Control
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(13.dp))
                        .background(colors.surfaceSubtle)
                        .border(1.dp, colors.hairline, RoundedCornerShape(13.dp))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    BlockMode.entries.forEach { mode ->
                        val selected = config.blockMode == mode
                        VaultButton(
                            text = when (mode) {
                                BlockMode.NULL_IP -> "0.0.0.0"
                                BlockMode.NXDOMAIN -> "NXDomain"
                                BlockMode.NODATA_SOA -> "NoData"
                            },
                            onClick = { onSelectBlockMode(mode) },
                            containerColor = if (selected) colors.vaultViolet else Color.Transparent,
                            contentColor = if (selected) colors.onVaultViolet else colors.textSecondary,
                            cornerRadius = 10.dp,
                            height = 36.dp,
                            horizontalPadding = 6.dp,
                            textStyle = NullgateTextStyles.ButtonSmall,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = config.blockMode.detail,
                    style = NullgateTextStyles.Caption,
                    color = colors.textSecondary
                )

                Spacer(modifier = Modifier.height(14.dp))
                val nearestIdx = ttlSteps.indices.minByOrNull { abs(ttlSteps[it] - config.blockTtlSec) } ?: 4
                val ttlFraction = ((nearestIdx + 1).toFloat() / ttlSteps.size.toFloat()).coerceIn(0.11f, 1f)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "BLOCK RESPONSE TTL",
                        style = NullgateTextStyles.Eyebrow,
                        color = colors.textMuted
                    )
                    Text(
                        text = if (config.blockTtlSec >= 60) {
                            "${config.blockTtlSec}s (${config.blockTtlSec / 60}m)"
                        } else {
                            "${config.blockTtlSec}s"
                        },
                        style = NullgateTextStyles.CaptionTnum,
                        color = colors.vaultVioletInk
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    VaultStepperButton(
                        symbol = "−",
                        onClick = {
                            val prev = (nearestIdx - 1).coerceAtLeast(0)
                            onBlockTtlChanged(ttlSteps[prev])
                        }
                    )
                    VaultLinearMeter(
                        progress = ttlFraction,
                        fillColor = colors.vaultViolet,
                        endColor = colors.emeraldInk,
                        height = 6.dp,
                        modifier = Modifier.weight(1f)
                    )
                    VaultStepperButton(
                        symbol = "+",
                        onClick = {
                            val next = (nearestIdx + 1).coerceAtMost(ttlSteps.lastIndex)
                            onBlockTtlChanged(ttlSteps[next])
                        }
                    )
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 12.dp),
                    thickness = 1.dp,
                    color = colors.hairline
                )

                SettingsToggleRow(
                    title = "Fast-reject TCP/853 DoT",
                    subtitle = "Prevent apps with hardcoded DoT from hanging or bypassing",
                    checked = config.fastRejectDot853,
                    onCheckedChange = onToggleFastRejectDot853
                )
            }
        }

        // Local DNS Cache Card
        item {
            NullgateSectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "LOCAL DNS CACHE",
                        style = NullgateTextStyles.Eyebrow,
                        color = colors.textMuted
                    )
                    Text(
                        text = "Flush Cache",
                        style = NullgateTextStyles.Pill,
                        color = colors.vaultVioletInk,
                        modifier = Modifier.clickable(onClick = onFlushCache)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                SettingsToggleRow(
                    title = "On-device response cache",
                    subtitle = "Answer repeated lookups in <50 µs without radio wakeup",
                    checked = config.cacheEnabled,
                    onCheckedChange = onToggleCacheEnabled
                )

                if (config.cacheEnabled) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surfaceSubtle)
                            .border(1.dp, colors.hairline, RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CacheStepperRow(
                            label = "Min TTL",
                            valueText = "${config.cacheMinTtlSec}s",
                            onDecrement = { onCacheMinTtlChanged((config.cacheMinTtlSec - 15).coerceAtLeast(0)) },
                            onIncrement = { onCacheMinTtlChanged((config.cacheMinTtlSec + 15).coerceAtMost(600)) }
                        )
                        CacheStepperRow(
                            label = "Max TTL",
                            valueText = "${config.cacheMaxTtlSec / 3600}h",
                            onDecrement = { onCacheMaxTtlChanged((config.cacheMaxTtlSec - 3600).coerceAtLeast(3600)) },
                            onIncrement = { onCacheMaxTtlChanged((config.cacheMaxTtlSec + 3600).coerceAtMost(172_800)) }
                        )
                        CacheStepperRow(
                            label = "Negative TTL",
                            valueText = "${config.cacheNegativeTtlSec}s",
                            onDecrement = { onCacheNegativeTtlChanged((config.cacheNegativeTtlSec - 15).coerceAtLeast(0)) },
                            onIncrement = { onCacheNegativeTtlChanged((config.cacheNegativeTtlSec + 15).coerceAtMost(600)) }
                        )
                        CacheStepperRow(
                            label = "Serve-Stale Grace",
                            valueText = "${config.cacheServeStaleSec}s",
                            onDecrement = { onCacheServeStaleChanged((config.cacheServeStaleSec - 10).coerceAtLeast(0)) },
                            onIncrement = { onCacheServeStaleChanged((config.cacheServeStaleSec + 10).coerceAtMost(300)) }
                        )
                    }
                }
            }
        }

        // Appearance & Startup
        item {
            NullgateSectionCard {
                SectionEyebrow(text = "Appearance & Startup")
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(13.dp))
                        .background(colors.surfaceSubtle)
                        .border(1.dp, colors.hairline, RoundedCornerShape(13.dp))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ThemeMode.entries.forEach { mode ->
                        val selected = config.themeMode == mode
                        VaultButton(
                            text = mode.label,
                            onClick = { onSelectThemeMode(mode) },
                            containerColor = if (selected) colors.vaultViolet else Color.Transparent,
                            contentColor = if (selected) colors.onVaultViolet else colors.textSecondary,
                            cornerRadius = 10.dp,
                            height = 36.dp,
                            horizontalPadding = 8.dp,
                            textStyle = NullgateTextStyles.ButtonSmall,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                SettingsToggleRow(
                    title = "Start gate on boot",
                    subtitle = "Arm local DNS automatically after device restart",
                    checked = config.startOnBoot,
                    onCheckedChange = onToggleStartOnBoot
                )
            }
        }

        // Portability & Diagnostics
        item {
            NullgateSectionCard {
                SectionEyebrow(text = "Portability & Diagnostics")
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VaultButton(
                        text = "Export JSON",
                        onClick = onExportConfig,
                        containerColor = colors.surfaceSubtle,
                        borderColor = colors.hairline,
                        contentColor = colors.textPrimary,
                        cornerRadius = 12.dp,
                        height = 40.dp,
                        textStyle = NullgateTextStyles.ButtonSmall,
                        modifier = Modifier.weight(1f)
                    )
                    VaultButton(
                        text = "Import JSON",
                        onClick = onImportConfigSample,
                        containerColor = colors.surfaceSubtle,
                        borderColor = colors.hairline,
                        contentColor = colors.textPrimary,
                        cornerRadius = 12.dp,
                        height = 40.dp,
                        textStyle = NullgateTextStyles.ButtonSmall,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(9.dp))

                VaultButton(
                    text = "Copy Redacted Diagnostics",
                    onClick = onCopyDiagnostics,
                    containerColor = colors.vaultViolet,
                    contentColor = colors.onVaultViolet,
                    cornerRadius = 999.dp,
                    height = 42.dp,
                    modifier = Modifier.fillMaxWidth(),
                    leadingContent = {
                        CopyGlyphIcon(tint = colors.onVaultViolet)
                    }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(6.dp)) }
    }
}

@Composable
private fun UpstreamPresetTile(
    preset: UpstreamPreset,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    VaultCard(
        modifier = modifier,
        containerColor = if (selected) colors.vaultVioletSoft else colors.surfaceSubtle,
        borderColor = if (selected) colors.vaultViolet else colors.hairline,
        borderWidth = if (selected) 1.5.dp else 1.dp,
        cornerRadius = 14.dp,
        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 10.dp),
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (selected) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(colors.emeraldInk)
                    )
                }
                Text(
                    text = preset.label.removeSuffix(" DoT"),
                    style = NullgateTextStyles.BodyStrong,
                    color = if (selected) colors.textPrimary else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (selected) colors.vaultViolet else colors.surfaceCard)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = preset.protocolBadge,
                    style = NullgateTextStyles.Pill,
                    color = if (selected) colors.onVaultViolet else colors.textMuted
                )
            }
        }
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = preset.subtitle,
            style = NullgateTextStyles.Caption,
            color = if (selected) colors.textSecondary else colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = NullgateTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(
                text = title,
                style = NullgateTextStyles.BodyStrong,
                color = colors.textPrimary
            )
            Text(
                text = subtitle,
                style = NullgateTextStyles.Caption,
                color = colors.textSecondary
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = colors.vaultViolet,
                uncheckedThumbColor = colors.textMuted,
                uncheckedTrackColor = colors.surfaceSubtle,
                uncheckedBorderColor = colors.hairline
            )
        )
    }
}

@Composable
private fun CacheStepperRow(
    label: String,
    valueText: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit
) {
    val colors = NullgateTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = NullgateTextStyles.BodyStrong,
            color = colors.textSecondary
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            VaultStepperButton("−", onDecrement)
            Text(
                text = valueText,
                style = NullgateTextStyles.CaptionTnum,
                color = colors.textPrimary,
                modifier = Modifier.width(42.dp),
                textAlign = TextAlign.Center
            )
            VaultStepperButton("+", onIncrement)
        }
    }
}

@Composable
private fun VaultStepperButton(symbol: String, onClick: () -> Unit) {
    val colors = NullgateTheme.colors
    VaultButton(
        text = symbol,
        onClick = onClick,
        containerColor = colors.surfaceCard,
        borderColor = colors.hairline,
        contentColor = colors.textPrimary,
        cornerRadius = 10.dp,
        height = 32.dp,
        horizontalPadding = 0.dp,
        textStyle = NullgateTextStyles.SectionTitle,
        modifier = Modifier.width(34.dp)
    )
}

package dev.nullgate.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.nullgate.app.BuildConfig
import dev.nullgate.app.data.BlockMode
import dev.nullgate.app.data.ThemeMode
import dev.nullgate.app.data.UpstreamPreset
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.ui.components.CalmHairline
import dev.nullgate.app.ui.components.CalmPillButton
import dev.nullgate.app.ui.components.CalmRadioIndicator
import dev.nullgate.app.ui.components.CalmSegmentedControl
import dev.nullgate.app.ui.components.CalmSwitch
import dev.nullgate.app.ui.components.DisclosureChevronIcon
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme
import kotlin.math.abs

private data class SimpleDnsProvider(
    val preset: UpstreamPreset,
    val title: String,
    val subtitle: String,
    val matches: (UpstreamPreset) -> Boolean
)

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
    val context = LocalContext.current
    val appVersion = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: BuildConfig.VERSION_NAME
    }

    var advancedExpanded by remember { mutableStateOf(false) }
    val ttlSteps = listOf(5, 15, 30, 60, 120, 300, 600, 1800, 3600)

    val providers = remember {
        listOf(
            SimpleDnsProvider(
                preset = UpstreamPreset.CLOUDFLARE_DOH,
                title = "Cloudflare",
                subtitle = "Fastest everyday DNS",
                matches = { it == UpstreamPreset.CLOUDFLARE_DOH || it == UpstreamPreset.CLOUDFLARE_DOT }
            ),
            SimpleDnsProvider(
                preset = UpstreamPreset.QUAD9_DOH,
                title = "Quad9",
                subtitle = "Blocks known malware",
                matches = { it == UpstreamPreset.QUAD9_DOH || it == UpstreamPreset.QUAD9_DOT }
            ),
            SimpleDnsProvider(
                preset = UpstreamPreset.MULLVAD_DOH,
                title = "Mullvad",
                subtitle = "Zero-log Swedish DNS",
                matches = { it == UpstreamPreset.MULLVAD_DOH }
            ),
            SimpleDnsProvider(
                preset = UpstreamPreset.CUSTOM,
                title = "Custom",
                subtitle = "Your own encrypted server",
                matches = { it == UpstreamPreset.CUSTOM || it == UpstreamPreset.ADGUARD_DOH }
            )
        )
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 36.dp)
    ) {
        // Plain heading
        item {
            Text(
                text = "Settings",
                style = NullgateTextStyles.ScreenTitle,
                color = colors.textPrimary
            )
        }

        // Section: DNS provider (clean hairline-divided radio list of 4 simple rows)
        item {
            Spacer(modifier = Modifier.height(26.dp))
            Text(
                text = "DNS provider",
                style = NullgateTextStyles.SectionTitle,
                color = colors.textSecondary
            )
            Spacer(modifier = Modifier.height(6.dp))

            providers.forEachIndexed { idx, provider ->
                if (idx > 0) {
                    CalmHairline()
                }
                val selected = provider.matches(config.upstreamPreset)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.RadioButton) {
                            onSelectUpstreamPreset(provider.preset)
                        }
                        .padding(vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = provider.title,
                            style = NullgateTextStyles.RowTitle,
                            color = colors.textPrimary
                        )
                        Text(
                            text = provider.subtitle,
                            style = NullgateTextStyles.Caption,
                            color = colors.textSecondary
                        )
                    }
                    CalmRadioIndicator(selected = selected)
                }
            }
        }

        // Section: Appearance (clean 3-way segmented pill)
        item {
            Spacer(modifier = Modifier.height(28.dp))
            Text(
                text = "Appearance",
                style = NullgateTextStyles.SectionTitle,
                color = colors.textSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))
            CalmSegmentedControl(
                options = ThemeMode.entries,
                selected = config.themeMode,
                labelFor = { it.label },
                onSelect = onSelectThemeMode
            )
        }

        // Section: Protection (2 clean hairline toggle rows)
        item {
            Spacer(modifier = Modifier.height(28.dp))
            Text(
                text = "Protection",
                style = NullgateTextStyles.SectionTitle,
                color = colors.textSecondary
            )
            Spacer(modifier = Modifier.height(6.dp))

            SettingsToggleRow(
                title = "Device cache",
                subtitle = "Faster replies, less battery",
                checked = config.cacheEnabled,
                onCheckedChange = onToggleCacheEnabled
            )
            CalmHairline()
            SettingsToggleRow(
                title = "Block port 853 bypass",
                subtitle = "Stops apps bypassing Nullgate",
                checked = config.fastRejectDot853,
                onCheckedChange = onToggleFastRejectDot853
            )
        }

        // Section: Advanced (collapsible disclosure row, collapsed by default)
        item {
            Spacer(modifier = Modifier.height(24.dp))
            CalmHairline()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { advancedExpanded = !advancedExpanded }
                    .padding(vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "Advanced",
                        style = NullgateTextStyles.RowTitleStrong,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Block response, cache timers, backup, version $appVersion",
                        style = NullgateTextStyles.Caption,
                        color = colors.textSecondary
                    )
                }
                DisclosureChevronIcon(
                    expanded = advancedExpanded,
                    tint = colors.textSecondary
                )
            }

            AnimatedVisibility(visible = advancedExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                ) {
                    // Block response mode
                    Text(
                        text = "Block response",
                        style = NullgateTextStyles.SectionTitle,
                        color = colors.textSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    CalmSegmentedControl(
                        options = BlockMode.entries,
                        selected = config.blockMode,
                        labelFor = { mode ->
                            when (mode) {
                                BlockMode.NULL_IP -> "0.0.0.0"
                                BlockMode.NXDOMAIN -> "NXDomain"
                                BlockMode.NODATA_SOA -> "NoData"
                            }
                        },
                        onSelect = onSelectBlockMode
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = config.blockMode.detail,
                        style = NullgateTextStyles.Caption,
                        color = colors.textSecondary
                    )

                    Spacer(modifier = Modifier.height(18.dp))
                    val nearestIdx = ttlSteps.indices.minByOrNull {
                        abs(ttlSteps[it] - config.blockTtlSec)
                    } ?: 4
                    AdvancedStepperRow(
                        label = "Block TTL",
                        valueText = "${config.blockTtlSec}s",
                        onDecrement = {
                            onBlockTtlChanged(ttlSteps[(nearestIdx - 1).coerceAtLeast(0)])
                        },
                        onIncrement = {
                            onBlockTtlChanged(ttlSteps[(nearestIdx + 1).coerceAtMost(ttlSteps.lastIndex)])
                        }
                    )

                    CalmHairline(modifier = Modifier.padding(vertical = 12.dp))

                    // Cache timers + flush
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Cache timers",
                            style = NullgateTextStyles.SectionTitle,
                            color = colors.textSecondary
                        )
                        Text(
                            text = "Flush cache",
                            style = NullgateTextStyles.ButtonSmall,
                            color = colors.textPrimary,
                            modifier = Modifier
                                .clickable(onClick = onFlushCache)
                                .padding(vertical = 4.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))

                    AdvancedStepperRow(
                        label = "Min TTL",
                        valueText = "${config.cacheMinTtlSec}s",
                        onDecrement = { onCacheMinTtlChanged((config.cacheMinTtlSec - 15).coerceAtLeast(0)) },
                        onIncrement = { onCacheMinTtlChanged((config.cacheMinTtlSec + 15).coerceAtMost(600)) }
                    )
                    AdvancedStepperRow(
                        label = "Max TTL",
                        valueText = "${config.cacheMaxTtlSec / 3600}h",
                        onDecrement = { onCacheMaxTtlChanged((config.cacheMaxTtlSec - 3600).coerceAtLeast(3600)) },
                        onIncrement = { onCacheMaxTtlChanged((config.cacheMaxTtlSec + 3600).coerceAtMost(172_800)) }
                    )
                    AdvancedStepperRow(
                        label = "Negative TTL",
                        valueText = "${config.cacheNegativeTtlSec}s",
                        onDecrement = { onCacheNegativeTtlChanged((config.cacheNegativeTtlSec - 15).coerceAtLeast(0)) },
                        onIncrement = { onCacheNegativeTtlChanged((config.cacheNegativeTtlSec + 15).coerceAtMost(600)) }
                    )
                    AdvancedStepperRow(
                        label = "Serve stale",
                        valueText = "${config.cacheServeStaleSec}s",
                        onDecrement = { onCacheServeStaleChanged((config.cacheServeStaleSec - 10).coerceAtLeast(0)) },
                        onIncrement = { onCacheServeStaleChanged((config.cacheServeStaleSec + 10).coerceAtMost(300)) }
                    )

                    CalmHairline(modifier = Modifier.padding(vertical = 12.dp))

                    SettingsToggleRow(
                        title = "Start on boot",
                        subtitle = "Turn on protection automatically after restart",
                        checked = config.startOnBoot,
                        onCheckedChange = onToggleStartOnBoot
                    )

                    CalmHairline(modifier = Modifier.padding(vertical = 12.dp))

                    // Backup & diagnostics
                    Text(
                        text = "Backup and diagnostics",
                        style = NullgateTextStyles.SectionTitle,
                        color = colors.textSecondary
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CalmPillButton(
                            text = "Export JSON",
                            onClick = onExportConfig,
                            containerColor = colors.surfaceSubtle,
                            borderColor = colors.divider,
                            contentColor = colors.textPrimary,
                            height = 40.dp,
                            horizontalPadding = 14.dp,
                            textStyle = NullgateTextStyles.ButtonSmall,
                            modifier = Modifier.weight(1f)
                        )
                        CalmPillButton(
                            text = "Import JSON",
                            onClick = onImportConfigSample,
                            containerColor = colors.surfaceSubtle,
                            borderColor = colors.divider,
                            contentColor = colors.textPrimary,
                            height = 40.dp,
                            horizontalPadding = 14.dp,
                            textStyle = NullgateTextStyles.ButtonSmall,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    CalmPillButton(
                        text = "Copy redacted diagnostics",
                        onClick = onCopyDiagnostics,
                        containerColor = colors.surfaceSubtle,
                        borderColor = colors.divider,
                        contentColor = colors.textPrimary,
                        height = 40.dp,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = NullgateTextStyles.ButtonSmall
                    )

                    CalmHairline(modifier = Modifier.padding(vertical = 14.dp))

                    // Engine & Version readout
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Engine",
                            style = NullgateTextStyles.Caption,
                            color = colors.textSecondary
                        )
                        Text(
                            text = "%.1f MB mmap engine".format(state.engineRssMb),
                            style = NullgateTextStyles.CaptionTnum,
                            color = colors.textPrimary
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "App version",
                            style = NullgateTextStyles.Caption,
                            color = colors.textSecondary
                        )
                        Text(
                            text = appVersion,
                            style = NullgateTextStyles.CaptionTnum,
                            color = colors.textPrimary
                        )
                    }
                }
            }
        }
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
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = NullgateTextStyles.RowTitle,
                color = colors.textPrimary
            )
            Text(
                text = subtitle,
                style = NullgateTextStyles.Caption,
                color = colors.textSecondary
            )
        }
        CalmSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun AdvancedStepperRow(
    label: String,
    valueText: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit
) {
    val colors = NullgateTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = NullgateTextStyles.BodySmall,
            color = colors.textPrimary
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CalmPillButton(
                text = "−",
                onClick = onDecrement,
                containerColor = colors.surfaceSubtle,
                borderColor = colors.divider,
                contentColor = colors.textPrimary,
                height = 32.dp,
                horizontalPadding = 0.dp,
                modifier = Modifier.width(34.dp)
            )
            Text(
                text = valueText,
                style = NullgateTextStyles.CaptionTnum,
                color = colors.textPrimary,
                modifier = Modifier.width(48.dp),
                textAlign = TextAlign.Center
            )
            CalmPillButton(
                text = "+",
                onClick = onIncrement,
                containerColor = colors.surfaceSubtle,
                borderColor = colors.divider,
                contentColor = colors.textPrimary,
                height = 32.dp,
                horizontalPadding = 0.dp,
                modifier = Modifier.width(34.dp)
            )
        }
    }
}

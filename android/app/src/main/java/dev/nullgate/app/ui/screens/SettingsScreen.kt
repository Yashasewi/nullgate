package dev.nullgate.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.nullgate.app.BuildConfig
import dev.nullgate.app.data.AutoSyncInterval
import dev.nullgate.app.data.BlockMode
import dev.nullgate.app.data.SampleTelemetry
import dev.nullgate.app.data.ThemeMode
import dev.nullgate.app.data.UpstreamPreset
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.ui.components.CalmHairline
import dev.nullgate.app.ui.components.CalmPillButton
import dev.nullgate.app.ui.components.CalmRadioIndicator
import dev.nullgate.app.ui.components.CalmSegmentedControl
import dev.nullgate.app.ui.components.CalmSwitch
import dev.nullgate.app.ui.components.DisclosureChevronIcon
import dev.nullgate.app.ui.components.ForwardChevronIcon
import dev.nullgate.app.ui.theme.NullgateRadii
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme
import kotlinx.coroutines.delay
import kotlin.math.abs

private val TtlSteps = listOf(5, 15, 30, 60, 120, 300, 600, 1800, 3600)

private data class SimpleDnsProvider(
    val preset: UpstreamPreset,
    val title: String,
    val subtitle: String,
    val matches: (UpstreamPreset) -> Boolean
)

private val CuratedDnsProviders = listOf(
    SimpleDnsProvider(
        preset = UpstreamPreset.CLOUDFLARE_DOH,
        title = "Cloudflare",
        subtitle = "Fastest everyday DNS · Encrypted (DoH)",
        matches = { it == UpstreamPreset.CLOUDFLARE_DOH || it == UpstreamPreset.CLOUDFLARE_DOT }
    ),
    SimpleDnsProvider(
        preset = UpstreamPreset.QUAD9_DOH,
        title = "Quad9",
        subtitle = "Blocks known malware · Encrypted (DoH)",
        matches = { it == UpstreamPreset.QUAD9_DOH || it == UpstreamPreset.QUAD9_DOT }
    ),
    SimpleDnsProvider(
        preset = UpstreamPreset.ADGUARD_DOH,
        title = "AdGuard",
        subtitle = "Ad and tracker filtering · Encrypted (DoH)",
        matches = { it == UpstreamPreset.ADGUARD_DOH }
    ),
    SimpleDnsProvider(
        preset = UpstreamPreset.CUSTOM,
        title = "Custom",
        subtitle = "Your own encrypted server (DoH / DoT)",
        matches = { it == UpstreamPreset.CUSTOM }
    )
)

@Composable
fun SettingsScreen(
    state: NullgateUiState,
    onSelectUpstreamPreset: (UpstreamPreset) -> Unit,
    onUpdateCustomUpstream: (protocol: String, address: String, sni: String, dohUrl: String) -> Unit,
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
    onToggleActivityLogging: (Boolean) -> Unit = {},
    onToggleStartOnBoot: (Boolean) -> Unit,
    onSelectAutoSyncInterval: (AutoSyncInterval) -> Unit = {},
    onToggleAutoSyncWifiOnly: (Boolean) -> Unit = {},
    onOpenApps: () -> Unit,
    onDomainTestInputChanged: (String) -> Unit,
    onRunDomainTest: () -> Unit,
    onExportBackupFile: () -> Unit = {},
    onImportBackupFile: () -> Unit = {},
    onExportConfig: () -> Unit,
    onImportConfig: (String) -> Boolean,
    onCopyDiagnostics: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    val config = state.config
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val appVersion = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: BuildConfig.VERSION_NAME
    }

    var advancedExpanded by remember { mutableStateOf(false) }
    var customServerInput by remember(config.customDohUrl, config.customAddress, config.customProtocol) {
        mutableStateOf(
            if (config.customProtocol == "doh" && config.customDohUrl.isNotBlank()) {
                config.customDohUrl
            } else {
                config.customAddress
            }
        )
    }
    var customServerError by remember { mutableStateOf<String?>(null) }

    var showImportForm by remember { mutableStateOf(false) }
    var importJsonInput by remember { mutableStateOf("") }
    var importError by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()

    LaunchedEffect(advancedExpanded) {
        if (advancedExpanded) {
            delay(220L)
            listState.animateScrollToItem(index = 4)
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 44.dp)
    ) {
        // Plain heading
        item {
            Text(
                text = "Settings",
                style = NullgateTextStyles.ScreenTitle,
                color = colors.textPrimary
            )
        }

        // Section 1: DNS provider (4 accurate radio rows + working inline Custom form)
        item {
            Spacer(modifier = Modifier.height(26.dp))
            Text(
                text = "DNS provider",
                style = NullgateTextStyles.SectionTitle,
                color = colors.textSecondary
            )
            Spacer(modifier = Modifier.height(6.dp))

            CuratedDnsProviders.forEachIndexed { idx, provider ->
                if (idx > 0) {
                    CalmHairline()
                }
                val isSelected = provider.matches(config.upstreamPreset)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 60.dp)
                        .selectable(
                            selected = isSelected,
                            role = Role.RadioButton,
                            onClick = { onSelectUpstreamPreset(provider.preset) }
                        )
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
                    CalmRadioIndicator(selected = isSelected)
                }

                if (provider.preset == UpstreamPreset.CUSTOM) {
                    AnimatedVisibility(visible = config.upstreamPreset == UpstreamPreset.CUSTOM) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp, bottom = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SettingsTextField(
                                value = customServerInput,
                                onValueChange = {
                                    customServerInput = it
                                    customServerError = null
                                },
                                placeholder = "https://dns.example/dns-query or host:853",
                                description = "Custom DNS server address",
                                imeAction = ImeAction.Done,
                                onDone = { focusManager.clearFocus() }
                            )

                            customServerError?.let { err ->
                                Text(
                                    text = err,
                                    style = NullgateTextStyles.Caption,
                                    color = colors.coral
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                CalmPillButton(
                                    text = "Save",
                                    onClick = {
                                        val parsed = parseCustomDnsEndpoint(customServerInput)
                                        if (parsed == null) {
                                            customServerError = "Enter an https:// DoH URL or host:853 DoT address."
                                        } else {
                                            onUpdateCustomUpstream(
                                                parsed.protocol,
                                                parsed.address,
                                                parsed.sni,
                                                parsed.dohUrl
                                            )
                                            customServerError = null
                                            focusManager.clearFocus()
                                        }
                                    },
                                    containerColor = colors.surfaceElevated,
                                    borderColor = colors.divider,
                                    contentColor = colors.textPrimary,
                                    height = 48.dp,
                                    horizontalPadding = 22.dp,
                                    textStyle = NullgateTextStyles.ButtonSmall
                                )
                            }
                        }
                    }
                }
            }
        }

        // Section 2: Appearance (System | Dark | Light)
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

        // Section 3: Protection (Device cache, Start on boot, App exceptions)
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
                title = "Record activity log",
                subtitle = "Save recent domains on-device for 1-tap rules",
                checked = config.activityLoggingEnabled,
                onCheckedChange = onToggleActivityLogging
            )

            CalmHairline()

            SettingsToggleRow(
                title = "Start on boot",
                subtitle = "Turn on protection automatically after restart",
                checked = config.startOnBoot,
                onCheckedChange = onToggleStartOnBoot
            )

            CalmHairline()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 60.dp)
                    .clickable(role = Role.Button, onClick = onOpenApps)
                    .padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "App exceptions",
                        style = NullgateTextStyles.RowTitle,
                        color = colors.textPrimary
                    )
                    Text(
                        text = state.appExceptionsSummary(),
                        style = NullgateTextStyles.Caption,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                ForwardChevronIcon(tint = colors.textSecondary)
            }
        }

        // Section 4: Advanced (single-line collapsed subtitle; all power settings inside)
        item {
            Spacer(modifier = Modifier.height(20.dp))
            CalmHairline()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 60.dp)
                    .semantics {
                        stateDescription = if (advancedExpanded) "Expanded" else "Collapsed"
                    }
                    .clickable(role = Role.Button) { advancedExpanded = !advancedExpanded }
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
                        text = "List updates, block response, backup",
                        style = NullgateTextStyles.Caption,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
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
                        .padding(top = 4.dp)
                ) {
                    // Automatic list update schedule & network preference
                    Text(
                        text = "List updates",
                        style = NullgateTextStyles.SectionTitle,
                        color = colors.textSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    CalmSegmentedControl(
                        options = AutoSyncInterval.entries,
                        selected = config.autoSyncInterval,
                        labelFor = { it.label },
                        onSelect = onSelectAutoSyncInterval
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    SettingsToggleRow(
                        title = "Update on Wi-Fi only",
                        subtitle = "Automatic list refreshes wait for Wi-Fi",
                        checked = config.autoSyncWifiOnly,
                        onCheckedChange = onToggleAutoSyncWifiOnly
                    )

                    CalmHairline(modifier = Modifier.padding(vertical = 12.dp))

                    SettingsToggleRow(
                        title = "Prevent encrypted DNS bypass",
                        subtitle = "Stops apps from skipping Nullgate",
                        checked = config.fastRejectDot853,
                        onCheckedChange = onToggleFastRejectDot853
                    )

                    CalmHairline(modifier = Modifier.padding(vertical = 12.dp))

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

                    Spacer(modifier = Modifier.height(16.dp))
                    val nearestIdx = TtlSteps.indices.minByOrNull {
                        abs(TtlSteps[it] - config.blockTtlSec)
                    } ?: 4
                    AdvancedStepperRow(
                        label = "Block TTL",
                        valueText = "${config.blockTtlSec}s",
                        onDecrement = {
                            onBlockTtlChanged(TtlSteps[(nearestIdx - 1).coerceAtLeast(0)])
                        },
                        onIncrement = {
                            onBlockTtlChanged(TtlSteps[(nearestIdx + 1).coerceAtMost(TtlSteps.lastIndex)])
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
                        Box(
                            modifier = Modifier
                                .offset(x = 8.dp)
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(role = Role.Button, onClick = onFlushCache)
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            Text(
                                text = "Flush cache",
                                style = NullgateTextStyles.ButtonSmall,
                                color = colors.textPrimary
                            )
                        }
                    }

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

                    // Check a domain diagnostic tool (moved cleanly into Advanced)
                    Text(
                        text = "Check a domain",
                        style = NullgateTextStyles.SectionTitle,
                        color = colors.textSecondary
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SettingsTextField(
                            value = state.domainTestInput,
                            onValueChange = onDomainTestInputChanged,
                            placeholder = "securepubads.g.doubleclick.net",
                            description = "Domain to check against filter lists",
                            imeAction = ImeAction.Search,
                            onDone = {
                                focusManager.clearFocus()
                                onRunDomainTest()
                            },
                            modifier = Modifier.weight(1f)
                        )
                        CalmPillButton(
                            text = "Check",
                            onClick = {
                                focusManager.clearFocus()
                                onRunDomainTest()
                            },
                            containerColor = colors.surfaceSubtle,
                            borderColor = colors.divider,
                            contentColor = colors.textPrimary,
                            height = 48.dp,
                            horizontalPadding = 18.dp,
                            textStyle = NullgateTextStyles.ButtonSmall
                        )
                    }
                    state.domainTestResult?.let { result ->
                        Spacer(modifier = Modifier.height(8.dp))
                        val resultText = when {
                            result.blocked -> {
                                val source = result.listName.trim().ifEmpty { "custom rule" }
                                "Blocked by $source"
                            }
                            result.matched -> {
                                val source = result.listName.trim().ifEmpty { "custom rule" }
                                "Allowed by $source"
                            }
                            else -> "Allowed via ${state.config.activeProviderName()}"
                        }
                        Text(
                            text = resultText,
                            style = NullgateTextStyles.Caption,
                            color = if (result.blocked) colors.coral else colors.emerald,
                            modifier = Modifier.semantics {
                                liveRegion = LiveRegionMode.Polite
                                contentDescription = resultText
                            }
                        )
                    }

                    CalmHairline(modifier = Modifier.padding(vertical = 16.dp))

                    // Backup & diagnostics (SAF .json file backup + clipboard JSON fallback)
                    Text(
                        text = "Backup and diagnostics",
                        style = NullgateTextStyles.SectionTitle,
                        color = colors.textSecondary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Includes settings, filter lists, and custom rules",
                        style = NullgateTextStyles.Caption,
                        color = colors.textMuted
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CalmPillButton(
                            text = "Save backup",
                            onClick = onExportBackupFile,
                            containerColor = colors.surfaceSubtle,
                            borderColor = colors.divider,
                            contentColor = colors.textPrimary,
                            height = 48.dp,
                            horizontalPadding = 14.dp,
                            textStyle = NullgateTextStyles.ButtonSmall,
                            modifier = Modifier.weight(1f)
                        )
                        CalmPillButton(
                            text = "Restore file",
                            onClick = onImportBackupFile,
                            containerColor = colors.surfaceSubtle,
                            borderColor = colors.divider,
                            contentColor = colors.textPrimary,
                            height = 48.dp,
                            horizontalPadding = 14.dp,
                            textStyle = NullgateTextStyles.ButtonSmall,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .offset(x = (-8).dp)
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(role = Role.Button, onClick = onExportConfig)
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                text = "Copy JSON",
                                style = NullgateTextStyles.ButtonSmall,
                                color = colors.textSecondary
                            )
                        }
                        Box(
                            modifier = Modifier
                                .offset(x = 8.dp)
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(role = Role.Button) {
                                    showImportForm = !showImportForm
                                    importError = null
                                }
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            Text(
                                text = if (showImportForm) "Close paste" else "Paste JSON",
                                style = NullgateTextStyles.ButtonSmall,
                                color = if (showImportForm) colors.textPrimary else colors.textSecondary
                            )
                        }
                    }

                    AnimatedVisibility(visible = showImportForm) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp, bottom = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SettingsTextField(
                                value = importJsonInput,
                                onValueChange = {
                                    importJsonInput = it
                                    importError = null
                                },
                                placeholder = "Paste Nullgate backup JSON",
                                description = "Import backup JSON",
                                singleLine = false,
                                minLines = 3,
                                maxLines = 6,
                                minHeight = 88.dp,
                                maxHeight = 164.dp
                            )
                            importError?.let { err ->
                                Text(
                                    text = err,
                                    style = NullgateTextStyles.Caption,
                                    color = colors.coral
                                )
                            }
                            CalmPillButton(
                                text = "Apply backup",
                                onClick = {
                                    val trimmed = importJsonInput.trim()
                                    if (trimmed.isEmpty()) {
                                        importError = "Paste a Nullgate JSON backup first."
                                    } else if (onImportConfig(trimmed)) {
                                        importJsonInput = ""
                                        importError = null
                                        showImportForm = false
                                        focusManager.clearFocus()
                                    } else {
                                        importError = "That does not look like a valid Nullgate backup."
                                    }
                                },
                                containerColor = colors.surfaceElevated,
                                borderColor = colors.divider,
                                contentColor = colors.textPrimary,
                                height = 48.dp,
                                modifier = Modifier.fillMaxWidth(),
                                textStyle = NullgateTextStyles.ButtonSmall
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    CalmPillButton(
                        text = "Copy redacted diagnostics",
                        onClick = onCopyDiagnostics,
                        containerColor = colors.surfaceSubtle,
                        borderColor = colors.divider,
                        contentColor = colors.textPrimary,
                        height = 48.dp,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = NullgateTextStyles.ButtonSmall
                    )

                    CalmHairline(modifier = Modifier.padding(vertical = 16.dp))

                    // Honest Rule database, VPN service memory & App version readouts
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Rule database",
                            style = NullgateTextStyles.Caption,
                            color = colors.textSecondary
                        )
                        Text(
                            text = if (state.dbRules > 0L) {
                                "%s · %,d rules".format(
                                    SampleTelemetry.formatBytes(state.dbMmapBytes),
                                    state.dbRules
                                )
                            } else {
                                "Not compiled yet"
                            },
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
                            text = "VPN service memory",
                            style = NullgateTextStyles.Caption,
                            color = colors.textSecondary
                        )
                        Text(
                            text = if (state.engineRssMb > 0.0) {
                                "%.1f MB".format(state.engineRssMb)
                            } else {
                                "Standby"
                            },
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

internal data class ParsedCustomDnsEndpoint(
    val protocol: String,
    val address: String,
    val sni: String,
    val dohUrl: String
)

internal fun parseCustomDnsEndpoint(rawInput: String): ParsedCustomDnsEndpoint? {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) return null
    return if (trimmed.startsWith("https://", ignoreCase = true)) {
        val afterScheme = trimmed.substring(8)
        val authority = afterScheme.substringBefore('/').trim()
        val host = authority.substringBefore(':').trim()
        if (host.isEmpty() || !host.contains('.')) return null
        val port = authority.substringAfter(':', "443").toIntOrNull()?.takeIf { it in 1..65535 } ?: 443
        ParsedCustomDnsEndpoint(
            protocol = "doh",
            address = "$host:$port",
            sni = host,
            dohUrl = trimmed
        )
    } else {
        val cleaned = trimmed.removePrefix("tls://").substringBefore('/').trim()
        val host = cleaned.substringBefore(':').trim()
        if (host.isEmpty() || !host.contains('.')) return null
        val port = if (':' in cleaned) {
            cleaned.substringAfter(':').toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
        } else {
            853
        }
        ParsedCustomDnsEndpoint(
            protocol = "dot",
            address = "$host:$port",
            sni = host,
            dohUrl = ""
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
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange
            )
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
            onCheckedChange = null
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
            .padding(vertical = 4.dp),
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
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            CalmPillButton(
                text = "−",
                onClick = onDecrement,
                containerColor = colors.surfaceSubtle,
                borderColor = colors.divider,
                contentColor = colors.textPrimary,
                height = 48.dp,
                horizontalPadding = 0.dp,
                contentDescription = "Decrease $label",
                modifier = Modifier.width(48.dp)
            )
            Text(
                text = valueText,
                style = NullgateTextStyles.CaptionTnum,
                color = colors.textPrimary,
                modifier = Modifier.width(52.dp),
                textAlign = TextAlign.Center
            )
            CalmPillButton(
                text = "+",
                onClick = onIncrement,
                containerColor = colors.surfaceSubtle,
                borderColor = colors.divider,
                contentColor = colors.textPrimary,
                height = 48.dp,
                horizontalPadding = 0.dp,
                contentDescription = "Increase $label",
                modifier = Modifier.width(48.dp)
            )
        }
    }
}

@Composable
private fun SettingsTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    description: String,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minHeight: Dp = 48.dp,
    maxHeight: Dp = Dp.Unspecified,
    imeAction: ImeAction = ImeAction.Done,
    onDone: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    val resolvedMaxLines = if (singleLine) 1 else maxLines.coerceAtLeast(1)
    val resolvedMinLines = if (singleLine) 1 else minLines.coerceIn(1, resolvedMaxLines)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = minHeight, max = maxHeight)
            .clip(NullgateRadii.FieldShape)
            .background(colors.surfaceSubtle)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = NullgateTextStyles.BodySmall,
                color = colors.textMuted
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            minLines = resolvedMinLines,
            maxLines = resolvedMaxLines,
            textStyle = NullgateTextStyles.BodySmall.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.textPrimary),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                autoCorrectEnabled = false,
                imeAction = imeAction
            ),
            keyboardActions = KeyboardActions(
                onDone = { onDone() },
                onSearch = { onDone() }
            ),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = description }
        )
    }
}

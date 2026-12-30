package dev.nullgate.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.nullgate.app.data.SuggestedListCategory
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.state.NullgateViewModel
import dev.nullgate.app.ui.components.ActivityNavIcon
import dev.nullgate.app.ui.components.CalmHairline
import dev.nullgate.app.ui.components.HomeNavIcon
import dev.nullgate.app.ui.components.ListsNavIcon
import dev.nullgate.app.ui.components.PreVpnDisclosureCard
import dev.nullgate.app.ui.components.SettingsNavIcon
import dev.nullgate.app.ui.screens.ActivityScreen
import dev.nullgate.app.ui.screens.AnalyticsScreen
import dev.nullgate.app.ui.screens.AppsScreen
import dev.nullgate.app.ui.screens.HomeScreen
import dev.nullgate.app.ui.screens.RulesScreen
import dev.nullgate.app.ui.screens.SettingsScreen
import dev.nullgate.app.ui.theme.NullgateRadii
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme

enum class NullgateDestination(val label: String) {
    HOME("Home"),
    ACTIVITY("Activity"),
    LISTS("Lists"),
    SETTINGS("Settings")
}

@Composable
fun NullgateRootScreen(
    state: NullgateUiState,
    viewModel: NullgateViewModel,
    initialDestination: NullgateDestination = NullgateDestination.HOME,
    initialShowSummary: Boolean = false,
    initialShowApps: Boolean = false,
    onRequestArmVpn: () -> Unit = { viewModel.armGateNow() },
    onDisarmVpn: () -> Unit = { viewModel.disarmGate() },
    onPauseVpn: (Int) -> Unit = { viewModel.pauseForMinutes(it) },
    onResumeVpn: () -> Unit = { viewModel.resumeGateNow() },
    onFlushCache: () -> Unit = { viewModel.showMessage("Cleared local DNS cache") },
    onOpenNetworkSettings: () -> Unit = {},
    onOpenBatterySettings: () -> Unit = {},
    onCopyText: (label: String, text: String) -> Unit = { label, _ ->
        viewModel.showMessage("Copied $label")
    },
    onExportBackupFile: () -> Unit = {
        viewModel.showMessage("Saved Nullgate backup file")
    },
    onImportBackupFile: () -> Unit = {}
) {
    val colors = NullgateTheme.colors
    var currentTab by rememberSaveable(initialDestination) { mutableStateOf(initialDestination) }
    var showSummary by rememberSaveable(initialShowSummary) { mutableStateOf(initialShowSummary) }
    var showApps by rememberSaveable(initialShowApps) { mutableStateOf(initialShowApps) }
    var selectedSuggestedCategoryName by rememberSaveable { mutableStateOf<String?>(null) }
    var customRulesExpanded by rememberSaveable { mutableStateOf(false) }
    var settingsAdvancedExpanded by rememberSaveable { mutableStateOf(false) }
    val activityListState = rememberLazyListState()
    val rulesListState = rememberLazyListState()
    val settingsListState = rememberLazyListState()
    val selectedSuggestedCategory = remember(selectedSuggestedCategoryName) {
        selectedSuggestedCategoryName?.let { name ->
            SuggestedListCategory.entries.firstOrNull { it.name == name }
        }
    }
    val snackbarHostState = remember { SnackbarHostState() }

    val closeApps = {
        viewModel.setAppsSearchQuery("")
        showApps = false
    }

    // System Back navigation for Pre-VPN modal, Apps screen & Today's summary detail view
    BackHandler(enabled = showApps && !state.showPreVpnDisclosure) {
        closeApps()
    }
    BackHandler(enabled = showSummary && !showApps && !state.showPreVpnDisclosure) {
        showSummary = false
    }
    BackHandler(enabled = state.showPreVpnDisclosure) {
        viewModel.dismissPreVpnDisclosure()
    }

    LaunchedEffect(state.pendingUndo) {
        val undo = state.pendingUndo ?: return@LaunchedEffect
        snackbarHostState.currentSnackbarData?.dismiss()
        val verb = if (undo.newAction == "allow") "Allowed" else "Blocked"
        val result = snackbarHostState.showSnackbar(
            message = "$verb ${undo.domain}",
            actionLabel = "Undo",
            duration = SnackbarDuration.Long
        )
        if (result == SnackbarResult.ActionPerformed) {
            viewModel.undoLastOverride()
        } else {
            viewModel.clearPendingUndo()
        }
    }

    LaunchedEffect(state.pendingUndoRemovedList) {
        val removed = state.pendingUndoRemovedList ?: return@LaunchedEffect
        snackbarHostState.currentSnackbarData?.dismiss()
        val result = snackbarHostState.showSnackbar(
            message = "Removed ${removed.name}",
            actionLabel = "Undo",
            duration = SnackbarDuration.Long
        )
        if (result == SnackbarResult.ActionPerformed) {
            viewModel.undoRemoveFilterList()
        } else {
            viewModel.clearPendingUndoRemovedList()
        }
    }

    LaunchedEffect(state.transientMessage) {
        val msg = state.transientMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(
            message = msg,
            duration = SnackbarDuration.Short
        )
        viewModel.consumeTransientMessage()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            containerColor = colors.canvas,
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        shape = NullgateRadii.NoticeShape,
                        containerColor = colors.surfaceElevated,
                        contentColor = colors.textPrimary,
                        actionColor = colors.emerald
                    )
                }
            },
            bottomBar = {
                if (!showSummary && !showApps) {
                    NullgateBottomBar(
                        selected = currentTab,
                        onSelect = { currentTab = it }
                    )
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showApps) {
                    AppsScreen(
                        state = state,
                        onBack = closeApps,
                        onSearchChanged = { viewModel.setAppsSearchQuery(it) },
                        onSelectAppFilterMode = { viewModel.setAppFilterMode(it) },
                        onToggleShowSystemApps = { viewModel.setShowSystemApps(it) },
                        onToggleAppProtection = { viewModel.toggleAppProtection(it) }
                    )
                } else if (showSummary) {
                    AnalyticsScreen(
                        state = state,
                        onBack = { showSummary = false },
                        onCopyRedactedSummary = {
                            onCopyText("today's summary", viewModel.buildRedactedInsightsSummary())
                        },
                        onToggleDomainOverride = { domain ->
                            viewModel.toggleDomainOverrideByName(domain, historicallyBlocked = true)
                        }
                    )
                } else {
                    when (currentTab) {
                        NullgateDestination.HOME -> HomeScreen(
                            state = state,
                            onSelectOff = onDisarmVpn,
                            onSelectArmed = onRequestArmVpn,
                            onPauseDurationSelected = onPauseVpn,
                            onResumeNow = onResumeVpn,
                            onDismissFirstRun = { viewModel.dismissFirstRunBanner() },
                            onDismissBatteryBanner = { viewModel.dismissBatteryBanner() },
                            onRetrySync = { viewModel.triggerFilterSync() },
                            onOpenNetworkSettings = onOpenNetworkSettings,
                            onOpenBatterySettings = onOpenBatterySettings,
                            onSwitchFallbackUpstream = { viewModel.switchToFallbackUpstream() },
                            onOpenSummary = { showSummary = true }
                        )

                        NullgateDestination.ACTIVITY -> ActivityScreen(
                            state = state,
                            onSearchChanged = { viewModel.setActivitySearch(it) },
                            onFilterSelected = { viewModel.setActivityFilter(it) },
                            onTogglePrivacyBlur = { viewModel.togglePrivacyBlur() },
                            onToggleDomainOverride = { viewModel.toggleDomainOverride(it) },
                            onClearActivityLog = { viewModel.clearActivityLog() },
                            onResumeActivityLogging = { viewModel.setActivityLoggingEnabled(true) },
                            listState = activityListState
                        )

                        NullgateDestination.LISTS -> RulesScreen(
                            state = state,
                            onToggleFilterList = { viewModel.toggleFilterList(it) },
                            onAddSuggestedList = { viewModel.addSuggestedFilterList(it) },
                            onRemoveFilterList = { viewModel.removeFilterList(it) },
                            onSyncNow = { viewModel.triggerFilterSync() },
                            onAddCustomRule = { d, a, w -> viewModel.addCustomRule(d, a, w) },
                            onRemoveCustomRule = { viewModel.removeCustomRule(it) },
                            onAddCustomList = { n, u -> viewModel.addCustomFilterList(n, u) },
                            selectedCategory = selectedSuggestedCategory,
                            onSelectCategory = { cat -> selectedSuggestedCategoryName = cat?.name },
                            customRulesExpanded = customRulesExpanded,
                            onToggleCustomRules = { customRulesExpanded = !customRulesExpanded },
                            listState = rulesListState
                        )

                        NullgateDestination.SETTINGS -> SettingsScreen(
                            state = state,
                            onSelectUpstreamPreset = { viewModel.selectUpstreamPreset(it) },
                            onUpdateCustomUpstream = { proto, addr, sni, dohUrl ->
                                viewModel.updateCustomUpstream(proto, addr, sni, dohUrl)
                            },
                            onSelectBlockMode = { viewModel.selectBlockMode(it) },
                            onBlockTtlChanged = { viewModel.setBlockTtlSec(it) },
                            onToggleFastRejectDot853 = { viewModel.setFastRejectDot853(it) },
                            onToggleCacheEnabled = { viewModel.setCacheEnabled(it) },
                            onCacheMinTtlChanged = { viewModel.setCacheMinTtl(it) },
                            onCacheMaxTtlChanged = { viewModel.setCacheMaxTtl(it) },
                            onCacheNegativeTtlChanged = { viewModel.setCacheNegativeTtl(it) },
                            onCacheServeStaleChanged = { viewModel.setCacheServeStale(it) },
                            onFlushCache = onFlushCache,
                            onSelectThemeMode = { viewModel.setThemeMode(it) },
                            onToggleActivityLogging = { viewModel.setActivityLoggingEnabled(it) },
                            onToggleStartOnBoot = { viewModel.setStartOnBoot(it) },
                            onSelectAutoSyncInterval = { viewModel.setAutoSyncInterval(it) },
                            onToggleAutoSyncWifiOnly = { viewModel.setAutoSyncWifiOnly(it) },
                            onOpenApps = {
                                viewModel.refreshInstalledApps()
                                showApps = true
                            },
                            onDomainTestInputChanged = { viewModel.setDomainTestInput(it) },
                            onRunDomainTest = { viewModel.testDomainLookup() },
                            onExportBackupFile = onExportBackupFile,
                            onImportBackupFile = onImportBackupFile,
                            onExportConfig = {
                                onCopyText("Nullgate backup JSON", viewModel.exportFullBackupJson())
                            },
                            onImportConfig = { rawJson ->
                                viewModel.importBackupJson(rawJson)
                            },
                            onCopyDiagnostics = {
                                onCopyText("redacted diagnostics", viewModel.buildRedactedDiagnostics())
                            },
                            advancedExpanded = settingsAdvancedExpanded,
                            onToggleAdvanced = { settingsAdvancedExpanded = !settingsAdvancedExpanded },
                            listState = settingsListState
                        )
                    }
                }
            }
        }

        if (state.showPreVpnDisclosure) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .clickable { viewModel.dismissPreVpnDisclosure() }
                    .padding(20.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                PreVpnDisclosureCard(
                    onConfirm = onRequestArmVpn,
                    onDismiss = { viewModel.dismissPreVpnDisclosure() }
                )
            }
        }
    }
}

/**
 * 4 Calm Tabs on canvas (#121218 / #FAFAFC) with a whisper-thin 0.5dp top hairline
 * and understated active contrast (zero loud background boxes).
 */
@Composable
private fun NullgateBottomBar(
    selected: NullgateDestination,
    onSelect: (NullgateDestination) -> Unit
) {
    val colors = NullgateTheme.colors

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.canvas)
            .navigationBarsPadding()
    ) {
        CalmHairline()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            NullgateDestination.entries.forEach { dest ->
                val isSelected = dest == selected
                val interactionSource = remember { MutableInteractionSource() }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .semantics { this.selected = isSelected }
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Tab
                        ) { onSelect(dest) }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 56.dp, height = 30.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSelected) {
                                    if (colors.isDark) colors.surfaceElevated else colors.surfaceSubtle
                                } else {
                                    Color.Transparent
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        when (dest) {
                            NullgateDestination.HOME -> HomeNavIcon(active = isSelected)
                            NullgateDestination.ACTIVITY -> ActivityNavIcon(active = isSelected)
                            NullgateDestination.LISTS -> ListsNavIcon(active = isSelected)
                            NullgateDestination.SETTINGS -> SettingsNavIcon(active = isSelected)
                        }
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = dest.label,
                        style = NullgateTextStyles.NavLabel.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        color = if (isSelected) colors.textPrimary else colors.textMuted,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

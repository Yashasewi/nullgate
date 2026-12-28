package dev.nullgate.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.state.NullgateViewModel
import dev.nullgate.app.ui.components.ActivityNavIcon
import dev.nullgate.app.ui.components.GateNavIcon
import dev.nullgate.app.ui.components.InsightsNavIcon
import dev.nullgate.app.ui.components.PreVpnDisclosureCard
import dev.nullgate.app.ui.components.RulesNavIcon
import dev.nullgate.app.ui.components.SettingsNavIcon
import dev.nullgate.app.ui.screens.ActivityScreen
import dev.nullgate.app.ui.screens.AnalyticsScreen
import dev.nullgate.app.ui.screens.HomeScreen
import dev.nullgate.app.ui.screens.RulesScreen
import dev.nullgate.app.ui.screens.SettingsScreen
import dev.nullgate.app.ui.theme.NullgateRadii
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme

enum class NullgateDestination(val label: String) {
    GATE("Gate"),
    ACTIVITY("Activity"),
    RULES("Rules"),
    INSIGHTS("Insights"),
    SETTINGS("Settings")
}

@Composable
fun NullgateRootScreen(
    state: NullgateUiState,
    viewModel: NullgateViewModel,
    initialDestination: NullgateDestination = NullgateDestination.GATE,
    onRequestArmVpn: () -> Unit = { viewModel.armGateNow() },
    onDisarmVpn: () -> Unit = { viewModel.disarmGate() },
    onPauseVpn: (Int) -> Unit = { viewModel.pauseForMinutes(it) },
    onResumeVpn: () -> Unit = { viewModel.resumeGateNow() },
    onFlushCache: () -> Unit = { viewModel.showMessage("Cleared local DNS cache") },
    onOpenNetworkSettings: () -> Unit = {},
    onOpenBatterySettings: () -> Unit = {},
    onCopyText: (label: String, text: String) -> Unit = { label, _ ->
        viewModel.showMessage("Copied $label")
    }
) {
    val colors = NullgateTheme.colors
    var currentTab by remember(initialDestination) { mutableStateOf(initialDestination) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.pendingUndo) {
        val undo = state.pendingUndo ?: return@LaunchedEffect
        val verb = if (undo.newAction == "allow") "Allowed" else "Blocked"
        val result = snackbarHostState.showSnackbar(
            message = "$verb ${undo.domain}",
            actionLabel = "Undo",
            duration = SnackbarDuration.Short
        )
        if (result == SnackbarResult.ActionPerformed) {
            viewModel.undoLastOverride()
        } else {
            viewModel.clearPendingUndo()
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
            .background(colors.bgCanvas)
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            containerColor = colors.bgCanvas,
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        shape = NullgateRadii.BannerShape,
                        containerColor = colors.surfaceElevated,
                        contentColor = colors.textPrimary,
                        actionColor = colors.vaultVioletInk
                    )
                }
            },
            bottomBar = {
                NullgateBottomBar(
                    selected = currentTab,
                    onSelect = { currentTab = it }
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (currentTab) {
                    NullgateDestination.GATE -> HomeScreen(
                        state = state,
                        onSelectOff = onDisarmVpn,
                        onSelectArmed = onRequestArmVpn,
                        onTogglePausePicker = { viewModel.togglePausePicker() },
                        onPauseDurationSelected = onPauseVpn,
                        onResumeNow = onResumeVpn,
                        onDismissFirstRun = { viewModel.dismissFirstRunBanner() },
                        onOpenNetworkSettings = onOpenNetworkSettings,
                        onOpenBatterySettings = onOpenBatterySettings,
                        onSwitchFallbackUpstream = { viewModel.switchToFallbackUpstream() },
                        onNavigateToSettings = { currentTab = NullgateDestination.SETTINGS }
                    )

                    NullgateDestination.ACTIVITY -> ActivityScreen(
                        state = state,
                        onSearchChanged = { viewModel.setActivitySearch(it) },
                        onFilterSelected = { viewModel.setActivityFilter(it) },
                        onTogglePrivacyBlur = { viewModel.togglePrivacyBlur() },
                        onToggleDomainOverride = { viewModel.toggleDomainOverride(it) }
                    )

                    NullgateDestination.RULES -> RulesScreen(
                        state = state,
                        onToggleFilterList = { viewModel.toggleFilterList(it) },
                        onApplyPreset = { viewModel.applyStarterProfile(it) },
                        onSyncNow = { viewModel.triggerFilterSync() },
                        onAddCustomRule = { d, a, w -> viewModel.addCustomRule(d, a, w) },
                        onRemoveCustomRule = { viewModel.removeCustomRule(it) },
                        onAddCustomList = { n, u -> viewModel.addCustomFilterList(n, u) },
                        onToggleAppBypass = { viewModel.toggleAppBypass(it) },
                        onDomainTestInputChanged = { viewModel.setDomainTestInput(it) },
                        onRunDomainTest = { viewModel.testDomainLookup() }
                    )

                    NullgateDestination.INSIGHTS -> AnalyticsScreen(
                        state = state,
                        onTogglePrivacyBlur = { viewModel.togglePrivacyBlur() },
                        onCopyRedactedSummary = {
                            onCopyText("redacted summary", viewModel.buildRedactedInsightsSummary())
                        }
                    )

                    NullgateDestination.SETTINGS -> SettingsScreen(
                        state = state,
                        onSelectUpstreamPreset = { viewModel.selectUpstreamPreset(it) },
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
                        onToggleStartOnBoot = { viewModel.setStartOnBoot(it) },
                        onExportConfig = {
                            onCopyText("Nullgate JSON config", viewModel.exportConfigJson())
                        },
                        onImportConfigSample = {
                            viewModel.importConfigJson(viewModel.exportConfigJson())
                        },
                        onCopyDiagnostics = {
                            onCopyText("redacted diagnostics", viewModel.buildRedactedDiagnostics())
                        }
                    )
                }
            }
        }

        if (state.showPreVpnDisclosure) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .clickable { viewModel.dismissPreVpnDisclosure() }
                    .padding(16.dp),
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
 * Android 16 Material 3 Expressive × Proton VPN v6 Bottom Navigation Bar:
 * Clean `#1C1B24` / `#FFFFFF` bar, `1.dp` top hairline, soft Vault Violet `#6D4AFF @ 18%`
 * active pill behind the icon, crisp `#9A82FF` / `#6D4AFF` active tint.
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
            .background(colors.surface)
            .navigationBarsPadding()
    ) {
        HorizontalDivider(color = colors.hairline, thickness = 1.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .padding(horizontal = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            NullgateDestination.entries.forEach { dest ->
                val isSelected = dest == selected

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .semantics { this.selected = isSelected }
                        .clickable(role = Role.Tab) { onSelect(dest) }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (isSelected) colors.vaultVioletSoft
                                else Color.Transparent
                            )
                            .padding(horizontal = 18.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        when (dest) {
                            NullgateDestination.GATE -> GateNavIcon(active = isSelected)
                            NullgateDestination.ACTIVITY -> ActivityNavIcon(active = isSelected)
                            NullgateDestination.RULES -> RulesNavIcon(active = isSelected)
                            NullgateDestination.INSIGHTS -> InsightsNavIcon(active = isSelected)
                            NullgateDestination.SETTINGS -> SettingsNavIcon(active = isSelected)
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = dest.label,
                        style = NullgateTextStyles.Pill,
                        color = if (isSelected) colors.vaultVioletInk else colors.textMuted,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

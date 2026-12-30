package dev.nullgate.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nullgate.app.data.AppFilterMode
import dev.nullgate.app.data.AppIconCache
import dev.nullgate.app.state.InstalledAppItem
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.ui.components.CalmHairline
import dev.nullgate.app.ui.components.CalmLoadingSpinner
import dev.nullgate.app.ui.components.CalmNoticeSurface
import dev.nullgate.app.ui.components.CalmSearchField
import dev.nullgate.app.ui.components.CalmSegmentedControl
import dev.nullgate.app.ui.components.CalmSubscreenTopBar
import dev.nullgate.app.ui.components.CalmSwitch
import dev.nullgate.app.ui.components.NoticeTone
import dev.nullgate.app.ui.theme.NullgateSpacing
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme

/**
 * Dedicated calm minimal Tier 1 Per-App Split Tunnel screen (`Settings -> App exceptions`).
 *
 * Uses zero-overhead Android kernel split tunneling (`addDisallowedApplication` /
 * `addAllowedApplication`) so excluded or non-selected apps bypass Nullgate without touching
 * userspace. Real app icons load asynchronously in the UI process only (`0 B` `:vpn` overhead).
 */
@Composable
fun AppsScreen(
    state: NullgateUiState,
    onBack: () -> Unit,
    onSearchChanged: (String) -> Unit,
    onSelectAppFilterMode: (AppFilterMode) -> Unit,
    onToggleShowSystemApps: (Boolean) -> Unit,
    onToggleAppProtection: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    val focusManager = LocalFocusManager.current
    val mode = state.config.appFilterMode

    // Snapshot initially configured exceptions/selections once per mode so they surface first on
    // long 100+ app lists without jumping around mid-tap as the user toggles switches.
    val initialPriorityPackages = remember(mode) {
        when (mode) {
            AppFilterMode.PROTECT_ALL_EXCEPT -> state.config.bypassedPackages
            AppFilterMode.PROTECT_ONLY_SELECTED -> state.config.allowedPackages
        }
    }

    val filteredApps = remember(
        state.installedApps,
        state.appsSearchQuery,
        state.showSystemApps,
        initialPriorityPackages
    ) {
        val base = state.filteredInstalledApps()
        if (initialPriorityPackages.isEmpty() || state.appsSearchQuery.isNotBlank()) {
            base
        } else {
            base.sortedWith(
                compareByDescending<InstalledAppItem> { it.packageName in initialPriorityPackages }
                    .thenBy { it.isSystemApp }
                    .thenBy { it.label.lowercase() }
            )
        }
    }

    val systemAppCount = remember(state.installedApps) {
        state.installedApps.count { it.isSystemApp }
    }
    val showEmptyAllowlistNotice =
        mode == AppFilterMode.PROTECT_ONLY_SELECTED && state.config.allowedPackages.isEmpty()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
            .imePadding()
    ) {
        CalmSubscreenTopBar(
            title = "App exceptions",
            subtitle = state.appsHeaderCountLabel(),
            onBack = onBack
        )

        CalmSearchField(
            value = state.appsSearchQuery,
            onValueChange = onSearchChanged,
            placeholder = "Search apps",
            contentDescription = "Search installed apps",
            onSearch = { focusManager.clearFocus() },
            clearFocusOnClear = true,
            modifier = Modifier.padding(horizontal = NullgateSpacing.Lg)
        )

        Spacer(modifier = Modifier.height(NullgateSpacing.Xs))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = NullgateSpacing.Lg,
                    end = NullgateSpacing.Lg,
                    top = NullgateSpacing.Xs,
                    bottom = 56.dp
                )
            ) {
                // Split-tunnel mode selector: All except | Only selected
                item(key = "mode_selector") {
                    CalmSegmentedControl(
                        options = AppFilterMode.entries,
                        selected = mode,
                        labelFor = { it.label },
                        onSelect = onSelectAppFilterMode
                    )
                    if (!showEmptyAllowlistNotice) {
                        Spacer(modifier = Modifier.height(NullgateSpacing.Xs))
                        Text(
                            text = when (mode) {
                                AppFilterMode.PROTECT_ALL_EXCEPT ->
                                    "All apps are protected unless turned off below."
                                AppFilterMode.PROTECT_ONLY_SELECTED ->
                                    "Only apps turned on below are filtered by Nullgate."
                            },
                            style = NullgateTextStyles.Caption,
                            color = colors.textSecondary
                        )
                    }
                }

                // Honest fallback notice when user selects allowlist mode with 0 apps turned on
                if (showEmptyAllowlistNotice) {
                    item(key = "empty_allowlist_notice") {
                        Spacer(modifier = Modifier.height(NullgateSpacing.Sm))
                        CalmNoticeSurface(
                            title = "Choose apps to protect",
                            body = "Turn on at least one app below. Until then, protection still applies to all apps.",
                            tone = NoticeTone.NEUTRAL
                        )
                    }
                }

                // Quiet full-row system apps toggle
                if (systemAppCount > 0) {
                    item(key = "system_apps_toggle") {
                        Spacer(modifier = Modifier.height(NullgateSpacing.Xs))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 56.dp)
                                .toggleable(
                                    value = state.showSystemApps,
                                    role = Role.Switch,
                                    onValueChange = onToggleShowSystemApps
                                )
                                .padding(vertical = NullgateSpacing.Sm),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = NullgateSpacing.Md),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Show system apps",
                                    style = NullgateTextStyles.RowTitle,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = "$systemAppCount background Android services",
                                    style = NullgateTextStyles.CaptionTnum,
                                    color = colors.textSecondary
                                )
                            }
                            CalmSwitch(
                                checked = state.showSystemApps,
                                onCheckedChange = null
                            )
                        }
                    }
                }

                item(key = "apps_divider") {
                    Spacer(modifier = Modifier.height(NullgateSpacing.Xs))
                    CalmHairline()
                    Spacer(modifier = Modifier.height(NullgateSpacing.Xxs))
                }

                if (state.isLoadingApps && filteredApps.isEmpty()) {
                    item(key = "loading_state") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 52.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(NullgateSpacing.Sm)
                        ) {
                            CalmLoadingSpinner(
                                size = 22.dp,
                                strokeWidth = 2.2.dp,
                                color = colors.emerald,
                                trackColor = colors.divider
                            )
                            Text(
                                text = "Loading installed apps",
                                style = NullgateTextStyles.BodySmall,
                                color = colors.textSecondary
                            )
                        }
                    }
                } else if (filteredApps.isEmpty()) {
                    item(key = "empty_state") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (state.appsSearchQuery.isBlank()) {
                                    "No apps found on this device."
                                } else {
                                    "No apps match \"${state.appsSearchQuery.trim()}\"."
                                },
                                style = NullgateTextStyles.BodySmall,
                                color = colors.textSecondary
                            )
                        }
                    }
                } else {
                    itemsIndexed(
                        items = filteredApps,
                        key = { _, app -> app.packageName }
                    ) { index, app ->
                        if (index > 0) CalmHairline()
                        val isProtected = state.isAppProtected(app.packageName)
                        AppSplitTunnelRow(
                            app = app,
                            mode = mode,
                            isProtected = isProtected,
                            showSystemBadge = state.showSystemApps && app.isSystemApp,
                            onToggle = { onToggleAppProtection(app.packageName) }
                        )
                    }
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(44.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, colors.canvas)
                        )
                    )
            )
        }
    }
}

@Composable
private fun AppSplitTunnelRow(
    app: InstalledAppItem,
    mode: AppFilterMode,
    isProtected: Boolean,
    showSystemBadge: Boolean,
    onToggle: () -> Unit
) {
    val colors = NullgateTheme.colors
    val isExplicitBypass = mode == AppFilterMode.PROTECT_ALL_EXCEPT && !isProtected
    val isExplicitAllow = mode == AppFilterMode.PROTECT_ONLY_SELECTED && isProtected

    // Only label exceptions or system apps visually; default switches speak for themselves
    // while TalkBack always receives a full stateDescription.
    val visibleStatus: String? = when {
        isExplicitBypass && showSystemBadge -> "Bypassed, system"
        isExplicitBypass -> "Bypassed"
        isExplicitAllow && showSystemBadge -> "Protected, system"
        isExplicitAllow -> "Protected"
        showSystemBadge -> "System"
        else -> null
    }
    val visibleStatusColor = when {
        isExplicitBypass -> colors.amber
        isExplicitAllow -> colors.emerald
        else -> colors.textMuted
    }
    val spokenState = when {
        isExplicitBypass -> "Bypassed"
        isProtected -> "Protected"
        else -> "Not selected"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .semantics { stateDescription = spokenState }
            .toggleable(
                value = isProtected,
                role = Role.Switch,
                onValueChange = { onToggle() }
            )
            .padding(vertical = NullgateSpacing.Sm),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIconBadge(
            packageName = app.packageName,
            label = app.label
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = app.label,
                style = NullgateTextStyles.RowTitle,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (visibleStatus != null) {
                Text(
                    text = visibleStatus,
                    style = NullgateTextStyles.Caption,
                    color = visibleStatusColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        CalmSwitch(
            checked = isProtected,
            onCheckedChange = null
        )
    }
}

@Composable
private fun AppIconBadge(
    packageName: String,
    label: String
) {
    val colors = NullgateTheme.colors
    val context = LocalContext.current
    val iconSizePx = with(LocalDensity.current) { 36.dp.roundToPx() }
    var iconBitmap by remember(packageName) {
        mutableStateOf<ImageBitmap?>(AppIconCache.peek(packageName))
    }

    LaunchedEffect(packageName, iconSizePx) {
        if (iconBitmap == null) {
            iconBitmap = AppIconCache.load(context, packageName, sizePx = iconSizePx)
        }
    }

    val shape = RoundedCornerShape(10.dp)
    if (iconBitmap != null) {
        Image(
            bitmap = iconBitmap!!,
            contentDescription = null,
            modifier = Modifier
                .size(36.dp)
                .clip(shape)
        )
    } else {
        val initial = label.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "A"
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(shape)
                .background(colors.surfaceElevated),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initial,
                style = NullgateTextStyles.RowTitleStrong,
                color = colors.textSecondary
            )
        }
    }
}

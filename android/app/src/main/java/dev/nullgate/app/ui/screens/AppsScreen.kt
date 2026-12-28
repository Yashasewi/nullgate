package dev.nullgate.app.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nullgate.app.data.AppFilterMode
import dev.nullgate.app.data.AppIconCache
import dev.nullgate.app.state.InstalledAppItem
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.ui.components.BackChevronIcon
import dev.nullgate.app.ui.components.CalmHairline
import dev.nullgate.app.ui.components.CalmNoticeSurface
import dev.nullgate.app.ui.components.CalmSegmentedControl
import dev.nullgate.app.ui.components.CalmSwitch
import dev.nullgate.app.ui.components.NoticeTone
import dev.nullgate.app.ui.components.SearchGlyphIcon
import dev.nullgate.app.ui.theme.NullgateRadii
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

    val filteredApps = remember(
        state.installedApps,
        state.appsSearchQuery,
        state.showSystemApps
    ) {
        state.filteredInstalledApps()
    }

    val systemAppCount = remember(state.installedApps) {
        state.installedApps.count { it.isSystemApp }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
    ) {
        // Optically flush back chevron + Apps heading + quiet active count
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .offset(x = (-18).dp)
                        .size(48.dp)
                        .clip(CircleShape)
                        .semantics { contentDescription = "Back" }
                        .clickable(role = Role.Button, onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    BackChevronIcon(tint = colors.textPrimary)
                }
                Text(
                    text = "Apps",
                    style = NullgateTextStyles.TopBarTitle.copy(fontSize = 19.sp),
                    color = colors.textPrimary,
                    modifier = Modifier.offset(x = (-14).dp)
                )
            }

            Text(
                text = state.appsHeaderCountLabel(),
                style = NullgateTextStyles.Caption,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Clean >= 48dp rounded search bar matching ActivityScreen
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .defaultMinSize(minHeight = 48.dp)
                .clip(NullgateRadii.FieldShape)
                .background(colors.surfaceSubtle)
                .padding(start = 14.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            SearchGlyphIcon(tint = colors.textMuted)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 12.dp)
            ) {
                if (state.appsSearchQuery.isEmpty()) {
                    Text(
                        text = "Search apps",
                        style = NullgateTextStyles.BodySmall,
                        color = colors.textMuted
                    )
                }
                BasicTextField(
                    value = state.appsSearchQuery,
                    onValueChange = onSearchChanged,
                    singleLine = true,
                    textStyle = NullgateTextStyles.BodySmall.copy(color = colors.textPrimary),
                    cursorBrush = SolidColor(colors.emerald),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Search installed apps" }
                )
            }
            if (state.appsSearchQuery.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clickable(role = Role.Button) {
                            onSearchChanged("")
                            focusManager.clearFocus()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Clear",
                        style = NullgateTextStyles.Caption,
                        color = colors.textSecondary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Split-tunnel mode selector: All except | Only selected
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
        ) {
            CalmSegmentedControl(
                options = AppFilterMode.entries,
                selected = mode,
                labelFor = { it.label },
                onSelect = onSelectAppFilterMode
            )
            Spacer(modifier = Modifier.height(8.dp))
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

        // Honest fallback notice when user selects allowlist mode with 0 apps turned on
        if (mode == AppFilterMode.PROTECT_ONLY_SELECTED && state.config.allowedPackages.isEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            CalmNoticeSurface(
                title = "Choose apps to protect",
                body = "Turn on at least one app below. Until then, protection still applies to all apps.",
                tone = NoticeTone.NEUTRAL,
                modifier = Modifier.padding(horizontal = 24.dp)
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Quiet full-row system apps toggle
        if (systemAppCount > 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .defaultMinSize(minHeight = 56.dp)
                    .toggleable(
                        value = state.showSystemApps,
                        role = Role.Switch,
                        onValueChange = onToggleShowSystemApps
                    )
                    .padding(vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Show system apps",
                        style = NullgateTextStyles.RowTitle,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "$systemAppCount background Android services",
                        style = NullgateTextStyles.Caption,
                        color = colors.textSecondary
                    )
                }
                CalmSwitch(
                    checked = state.showSystemApps,
                    onCheckedChange = null
                )
            }
        }

        CalmHairline(modifier = Modifier.padding(horizontal = 24.dp))

        // Scrollable app list with gentle bottom canvas fade scrim
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            if (state.isLoadingApps && filteredApps.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Loading installed apps…",
                        style = NullgateTextStyles.BodySmall,
                        color = colors.textSecondary
                    )
                }
            } else if (filteredApps.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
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
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 24.dp,
                        end = 24.dp,
                        top = 4.dp,
                        bottom = 56.dp
                    )
                ) {
                    itemsIndexed(
                        items = filteredApps,
                        key = { _, app -> app.packageName }
                    ) { index, app ->
                        if (index > 0) CalmHairline()
                        val isProtected = state.isAppProtected(app.packageName)
                        AppSplitTunnelRow(
                            app = app,
                            isProtected = isProtected,
                            showPackageHint = state.showSystemApps || state.appsSearchQuery.isNotBlank(),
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
    isProtected: Boolean,
    showPackageHint: Boolean,
    onToggle: () -> Unit
) {
    val colors = NullgateTheme.colors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .toggleable(
                value = isProtected,
                role = Role.Switch,
                onValueChange = { onToggle() }
            )
            .padding(vertical = 12.dp),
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
            Text(
                text = when {
                    !isProtected -> "Bypassed"
                    showPackageHint && app.isSystemApp -> "Protected (System)"
                    else -> "Protected"
                },
                style = NullgateTextStyles.Caption,
                color = if (isProtected) colors.textSecondary else colors.amber,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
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
    var iconBitmap by remember(packageName) {
        mutableStateOf<ImageBitmap?>(AppIconCache.peek(packageName))
    }

    LaunchedEffect(packageName) {
        if (iconBitmap == null) {
            iconBitmap = AppIconCache.load(context, packageName)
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
                style = NullgateTextStyles.RowTitleStrong.copy(fontSize = 15.sp),
                color = colors.textSecondary
            )
        }
    }
}

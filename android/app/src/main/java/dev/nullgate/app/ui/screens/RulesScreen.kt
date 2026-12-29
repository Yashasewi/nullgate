package dev.nullgate.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nullgate.app.data.FilterListEntity
import dev.nullgate.app.data.SuggestedFilterCatalog
import dev.nullgate.app.data.SuggestedFilterList
import dev.nullgate.app.data.SuggestedListCategory
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.state.SyncProgressState
import dev.nullgate.app.state.SyncStage
import dev.nullgate.app.ui.components.CalmHairline
import dev.nullgate.app.ui.components.CalmLoadingSpinner
import dev.nullgate.app.ui.components.CalmPillButton
import dev.nullgate.app.ui.components.CalmProgressBar
import dev.nullgate.app.ui.components.CalmSwitch
import dev.nullgate.app.ui.components.DisclosureChevronIcon
import dev.nullgate.app.ui.components.SyncRefreshIcon
import dev.nullgate.app.ui.theme.NullgateRadii
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RulesScreen(
    state: NullgateUiState,
    onToggleFilterList: (Int) -> Unit,
    onAddSuggestedList: (SuggestedFilterList) -> Unit,
    onRemoveFilterList: (Int) -> Unit,
    onSyncNow: () -> Unit,
    onAddCustomRule: (domain: String, action: String, wildcard: Boolean) -> Unit,
    onRemoveCustomRule: (String) -> Unit,
    onAddCustomList: (name: String, url: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    val focusManager = LocalFocusManager.current
    var newRuleDomain by remember { mutableStateOf("") }
    var ruleError by remember { mutableStateOf<String?>(null) }
    var showAddListForm by remember { mutableStateOf(false) }
    var newListName by remember { mutableStateOf("") }
    var newListUrl by remember { mutableStateOf("") }
    var addListError by remember { mutableStateOf<String?>(null) }
    var selectedCategory by remember { mutableStateOf<SuggestedListCategory?>(null) }
    var customRulesExpanded by remember { mutableStateOf(false) }

    val sync = state.syncProgress
    val isInitialDownload = sync.isSyncing && state.dbRules == 0L && !sync.isCompileOnly
    val visibleSuggestions = remember(selectedCategory, state.filterLists) {
        SuggestedFilterCatalog.byCategory(selectedCategory).sortedBy { suggestion ->
            val targetUrl = SuggestedFilterCatalog.normalizedUrl(suggestion.url)
            val existing = state.filterLists.firstOrNull {
                it.id == suggestion.id || SuggestedFilterCatalog.normalizedUrl(it.url) == targetUrl
            }
            when {
                existing == null -> 0
                !existing.enabled -> 1
                else -> 2
            }
        }
    }

    val pullToRefreshState = rememberPullToRefreshState()

    PullToRefreshBox(
        isRefreshing = false,
        onRefresh = {
            if (!sync.isSyncing) {
                onSyncNow()
            }
        },
        state = pullToRefreshState,
        indicator = {
            if (pullToRefreshState.distanceFraction > 0.01f) {
                PullToRefreshDefaults.Indicator(
                    state = pullToRefreshState,
                    isRefreshing = false,
                    modifier = Modifier.align(Alignment.TopCenter),
                    containerColor = colors.surfaceElevated,
                    color = colors.emerald
                )
            }
        },
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 64.dp)
            ) {
                // Header: matches ActivityScreen (title + quiet 40dp circular action button, zero borders)
                item(key = "header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp)
                        ) {
                            Text(
                                text = "Lists",
                                style = NullgateTextStyles.ScreenTitle,
                                color = colors.textPrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = when {
                                    isInitialDownload -> "Setting up your filter lists"
                                    state.dbRules > 0L -> "%,d domains active".format(state.dbRules)
                                    else -> "No lists active"
                                },
                                style = NullgateTextStyles.CaptionTnum.copy(fontSize = 14.sp),
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        QuietRefreshIconButton(
                            isSyncing = sync.isSyncing,
                            onClick = onSyncNow
                        )
                    }
                }

                // Inline calm progress strip (no tinted glowing card, no borders)
                item(key = "sync_progress") {
                    AnimatedVisibility(
                        visible = sync.isSyncing && !isInitialDownload,
                        enter = expandVertically(animationSpec = tween(220)) + fadeIn(animationSpec = tween(180)),
                        exit = shrinkVertically(animationSpec = tween(200)) + fadeOut(animationSpec = tween(150))
                    ) {
                        Column {
                            Spacer(modifier = Modifier.height(18.dp))
                            SyncProgressStrip(sync = sync)
                        }
                    }
                }

                // Dedicated calm first-run loading view while initial lists download
                if (isInitialDownload) {
                    item(key = "initial_loading") {
                        InitialDownloadState(sync = sync)
                    }
                }

                // Section 1: Your lists (open canvas + 0.5dp hairlines, matching Settings & Activity)
                item(key = "your_lists") {
                    Spacer(modifier = Modifier.height(if (isInitialDownload) 16.dp else 28.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Your lists",
                            style = NullgateTextStyles.SectionTitle,
                            color = colors.textSecondary
                        )
                        Box(
                            modifier = Modifier
                                .offset(x = 8.dp)
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(role = Role.Button) {
                                    showAddListForm = !showAddListForm
                                    addListError = null
                                }
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            Text(
                                text = if (showAddListForm) "Cancel" else "Add URL",
                                style = NullgateTextStyles.ButtonSmall,
                                color = if (showAddListForm) colors.textPrimary else colors.textSecondary,
                                maxLines = 1
                            )
                        }
                    }

                    AnimatedVisibility(visible = showAddListForm) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp, bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CalmInlineField(
                                value = newListName,
                                onValueChange = {
                                    newListName = it
                                    addListError = null
                                },
                                placeholder = "List name",
                                description = "Filter list name",
                                imeAction = ImeAction.Next
                            )
                            CalmInlineField(
                                value = newListUrl,
                                onValueChange = {
                                    newListUrl = it
                                    addListError = null
                                },
                                placeholder = "https://example.com/list.txt",
                                description = "Filter list HTTPS URL",
                                imeAction = ImeAction.Done,
                                onDone = { focusManager.clearFocus() }
                            )
                            addListError?.let { errorMsg ->
                                Text(
                                    text = errorMsg,
                                    style = NullgateTextStyles.Caption,
                                    color = colors.coral
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                CalmPillButton(
                                    text = "Save list",
                                    onClick = {
                                        val cleanName = newListName.trim()
                                        val cleanUrl = newListUrl.trim()
                                        val isHttps = cleanUrl.startsWith("https://", ignoreCase = true)
                                        val hostPart = if (isHttps) {
                                            cleanUrl.substring(8).substringBefore('/')
                                        } else {
                                            ""
                                        }
                                        if (cleanName.isEmpty()) {
                                            addListError = "Enter a name for this filter list."
                                        } else if (!isHttps || !hostPart.contains('.')) {
                                            addListError = "Enter a valid https:// URL."
                                        } else {
                                            onAddCustomList(cleanName, cleanUrl)
                                            newListName = ""
                                            newListUrl = ""
                                            addListError = null
                                            showAddListForm = false
                                            focusManager.clearFocus()
                                        }
                                    },
                                    containerColor = colors.surfaceElevated,
                                    contentColor = colors.textPrimary,
                                    height = 48.dp,
                                    horizontalPadding = 20.dp,
                                    textStyle = NullgateTextStyles.ButtonSmall
                                )
                            }
                        }
                    }

                    if (state.filterLists.isEmpty()) {
                        Text(
                            text = "No lists added yet. Pick one below or add your own URL.",
                            style = NullgateTextStyles.Caption,
                            color = colors.textMuted,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    } else {
                        state.filterLists.forEachIndexed { idx, list ->
                            key(list.id) {
                                if (idx > 0) {
                                    CalmHairline()
                                }
                                val isDownloadingThis = sync.isSyncing &&
                                    (sync.activeListId == list.id ||
                                        (list.id in sync.pendingListIds && list.lastSyncedMs == 0L))

                                YourFilterListRow(
                                    list = list,
                                    isDownloading = isDownloadingThis,
                                    onToggle = { onToggleFilterList(list.id) },
                                    onRemove = { onRemoveFilterList(list.id) }
                                )
                            }
                        }
                    }
                }

                // Section 2: Suggested lists (generous external spacing, borderless pills & actions)
                item(key = "suggested_lists") {
                    Spacer(modifier = Modifier.height(32.dp))
                    Text(
                        text = "Suggested lists",
                        style = NullgateTextStyles.SectionTitle,
                        color = colors.textSecondary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Downloaded only when you add them",
                        style = NullgateTextStyles.Caption,
                        color = colors.textMuted
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    // Borderless category pills matching ActivityScreen 1:1 with quiet right fade
                    Box(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(end = 28.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SuggestedCategoryPill(
                                label = "All",
                                isSelected = selectedCategory == null,
                                onClick = { selectedCategory = null }
                            )
                            SuggestedListCategory.entries.forEach { category ->
                                SuggestedCategoryPill(
                                    label = category.shortLabel,
                                    isSelected = selectedCategory == category,
                                    onClick = { selectedCategory = category }
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .width(28.dp)
                                .height(48.dp)
                                .background(
                                    Brush.horizontalGradient(
                                        colors = listOf(Color.Transparent, colors.canvas)
                                    )
                                )
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    visibleSuggestions.forEachIndexed { idx, suggestion ->
                        key(suggestion.id) {
                            if (idx > 0) {
                                CalmHairline()
                            }
                            val targetUrl = SuggestedFilterCatalog.normalizedUrl(suggestion.url)
                            val existing = state.filterLists.firstOrNull {
                                it.id == suggestion.id || SuggestedFilterCatalog.normalizedUrl(it.url) == targetUrl
                            }
                            val isDownloadingThis = sync.isSyncing &&
                                (sync.activeListId == suggestion.id ||
                                    (suggestion.id in sync.pendingListIds && existing?.lastSyncedMs == 0L))
                            val isAddedAndActive = existing != null && existing.enabled && !isDownloadingThis
                            val isAddedButPaused = existing != null && !existing.enabled && !isDownloadingThis

                            SuggestedListRow(
                                suggestion = suggestion,
                                isDownloading = isDownloadingThis,
                                isAddedAndActive = isAddedAndActive,
                                isAddedButPaused = isAddedButPaused,
                                onAdd = { onAddSuggestedList(suggestion) }
                            )
                        }
                    }
                }

                // Section 3: Custom rules (hairline disclosure row identical to Settings -> Advanced)
                item(key = "custom_rules") {
                    Spacer(modifier = Modifier.height(24.dp))
                    CalmHairline()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 60.dp)
                            .semantics {
                                stateDescription = if (customRulesExpanded) "Expanded" else "Collapsed"
                            }
                            .clickable(role = Role.Button) { customRulesExpanded = !customRulesExpanded }
                            .padding(vertical = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "Custom rules",
                                style = NullgateTextStyles.RowTitleStrong,
                                color = colors.textPrimary
                            )
                            Text(
                                text = if (state.customRules.isEmpty()) {
                                    "Allow or block specific domains"
                                } else {
                                    "${state.customRules.size} active"
                                },
                                style = NullgateTextStyles.Caption,
                                color = colors.textSecondary
                            )
                        }
                        DisclosureChevronIcon(
                            expanded = customRulesExpanded,
                            tint = colors.textSecondary
                        )
                    }

                    AnimatedVisibility(visible = customRulesExpanded) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                        ) {
                            CalmInlineField(
                                value = newRuleDomain,
                                onValueChange = {
                                    newRuleDomain = it
                                    ruleError = null
                                },
                                placeholder = "example.com or *.tracker.com",
                                description = "Add custom domain rule",
                                imeAction = ImeAction.Done,
                                onDone = { focusManager.clearFocus() }
                            )

                            ruleError?.let { err ->
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = err,
                                    style = NullgateTextStyles.Caption,
                                    color = colors.coral
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CalmPillButton(
                                    text = "Block",
                                    onClick = {
                                        val trimmed = newRuleDomain.trim()
                                        val isWildcard = trimmed.startsWith("*.")
                                        val bare = trimmed.removePrefix("*.")
                                        if (bare.isEmpty() || !bare.contains('.')) {
                                            ruleError = "Enter a valid domain like example.com or *.tracker.com."
                                        } else {
                                            onAddCustomRule(trimmed, "deny", isWildcard)
                                            newRuleDomain = ""
                                            ruleError = null
                                            focusManager.clearFocus()
                                        }
                                    },
                                    containerColor = colors.surfaceSubtle,
                                    borderColor = colors.divider,
                                    contentColor = colors.coral,
                                    height = 48.dp,
                                    textStyle = NullgateTextStyles.ButtonSmall,
                                    modifier = Modifier.weight(1f)
                                )
                                CalmPillButton(
                                    text = "Allow",
                                    onClick = {
                                        val trimmed = newRuleDomain.trim()
                                        val isWildcard = trimmed.startsWith("*.")
                                        val bare = trimmed.removePrefix("*.")
                                        if (bare.isEmpty() || !bare.contains('.')) {
                                            ruleError = "Enter a valid domain like example.com or *.tracker.com."
                                        } else {
                                            onAddCustomRule(trimmed, "allow", isWildcard)
                                            newRuleDomain = ""
                                            ruleError = null
                                            focusManager.clearFocus()
                                        }
                                    },
                                    containerColor = colors.surfaceSubtle,
                                    borderColor = colors.divider,
                                    contentColor = colors.emerald,
                                    height = 48.dp,
                                    textStyle = NullgateTextStyles.ButtonSmall,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            if (state.customRules.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(12.dp))
                                state.customRules.forEachIndexed { idx, rule ->
                                    key(rule.domain) {
                                        if (idx > 0) {
                                            CalmHairline()
                                        }
                                        val isAllow = rule.action == "allow"
                                        val displayName = if (rule.wildcard) "*.${rule.domain}" else rule.domain
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .padding(vertical = 4.dp),
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Text(
                                                    text = displayName,
                                                    style = NullgateTextStyles.RowTitle,
                                                    color = colors.textPrimary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = if (isAllow) "Allowed" else "Blocked",
                                                    style = NullgateTextStyles.Caption,
                                                    color = if (isAllow) colors.emerald else colors.coral
                                                )
                                            }

                                            Box(
                                                modifier = Modifier
                                                    .offset(x = 8.dp)
                                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .semantics { contentDescription = "Remove $displayName" }
                                                    .clickable(role = Role.Button) { onRemoveCustomRule(rule.domain) }
                                                    .padding(horizontal = 8.dp),
                                                contentAlignment = Alignment.CenterEnd
                                            ) {
                                                Text(
                                                    text = "Remove",
                                                    style = NullgateTextStyles.ButtonSmall,
                                                    color = colors.textMuted
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Gentle bottom fade matching ActivityScreen & AppsScreen
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(40.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, colors.canvas)
                        )
                    )
            )
        }
    }
}

/**
 * Quiet 40dp circular refresh button inside a 48dp touch target (mirrors ActivityScreen's blur toggle).
 */
@Composable
private fun QuietRefreshIconButton(
    isSyncing: Boolean,
    onClick: () -> Unit
) {
    val colors = NullgateTheme.colors
    val rotation = if (isSyncing) {
        val infinite = rememberInfiniteTransition(label = "RefreshSpin")
        val deg by infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 950, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "RefreshSpinDeg"
        )
        deg
    } else {
        0f
    }

    Box(
        modifier = Modifier
            .offset(x = 4.dp)
            .size(48.dp)
            .clip(CircleShape)
            .semantics {
                contentDescription = if (isSyncing) "Updating filter lists" else "Refresh filter lists"
            }
            .clickable(
                enabled = !isSyncing,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (isSyncing) colors.surfaceElevated else colors.surfaceSubtle),
            contentAlignment = Alignment.Center
        ) {
            SyncRefreshIcon(
                tint = if (isSyncing) colors.textPrimary else colors.textSecondary,
                size = 17.dp,
                modifier = Modifier.graphicsLayer { rotationZ = rotation }
            )
        }
    }
}

/**
 * Serene borderless progress strip: plain status label, optional step counter, and a crisp 2.5dp bar.
 */
@Composable
private fun SyncProgressStrip(
    sync: SyncProgressState
) {
    val colors = NullgateTheme.colors
    val title = sync.statusText.ifBlank {
        when (sync.stage) {
            SyncStage.DOWNLOADING -> "Downloading lists"
            SyncStage.COMPILING -> "Building rule index"
            SyncStage.RELOADING -> "Applying updates"
            else -> "Checking for updates"
        }
    }
    val rightLabel = sync.detailText.ifBlank {
        when {
            sync.stage == SyncStage.DOWNLOADING && sync.totalLists > 1 ->
                "${(sync.completedLists + 1).coerceAtMost(sync.totalLists)} of ${sync.totalLists}"
            else -> ""
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = NullgateTextStyles.Caption.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.5.sp
                ),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp)
            )
            if (rightLabel.isNotBlank()) {
                Text(
                    text = rightLabel,
                    style = NullgateTextStyles.CaptionTnum,
                    color = colors.textSecondary,
                    maxLines = 1
                )
            }
        }
        CalmProgressBar(
            progress = sync.progress,
            height = 2.5.dp,
            color = colors.emerald,
            trackColor = colors.divider
        )
    }
}

/**
 * Calm initial loading state shown on fresh installs while the first filter list downloads.
 */
@Composable
private fun InitialDownloadState(
    sync: SyncProgressState
) {
    val colors = NullgateTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 36.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CalmLoadingSpinner(
            size = 24.dp,
            strokeWidth = 2.dp,
            color = colors.emerald,
            trackColor = colors.divider
        )
        Text(
            text = sync.statusText.ifBlank { "Downloading filter lists" },
            style = NullgateTextStyles.RowTitleStrong,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = "This only takes a few seconds.",
            style = NullgateTextStyles.Caption,
            color = colors.textSecondary
        )
        Spacer(modifier = Modifier.height(4.dp))
        CalmProgressBar(
            progress = sync.progress,
            height = 2.5.dp,
            color = colors.emerald,
            trackColor = colors.divider,
            modifier = Modifier.fillMaxWidth(0.64f)
        )
    }
}

@Composable
private fun YourFilterListRow(
    list: FilterListEntity,
    isDownloading: Boolean,
    onToggle: () -> Unit,
    onRemove: () -> Unit
) {
    val colors = NullgateTheme.colors

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 64.dp)
                .toggleable(
                    value = list.enabled,
                    role = Role.Switch,
                    onValueChange = { onToggle() }
                )
                .padding(
                    top = 14.dp,
                    bottom = if (list.enabled) 14.dp else 4.dp
                ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = list.name,
                    style = NullgateTextStyles.RowTitle,
                    color = if (list.enabled) colors.textPrimary else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (isDownloading) "Downloading…" else list.description,
                    style = NullgateTextStyles.Caption,
                    color = if (isDownloading) colors.emerald else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            CalmSwitch(
                checked = list.enabled,
                onCheckedChange = null
            )
        }

        AnimatedVisibility(visible = !list.enabled) {
            Box(
                modifier = Modifier
                    .offset(x = (-8).dp)
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .semantics { contentDescription = "Remove ${list.name}" }
                    .clickable(role = Role.Button, onClick = onRemove)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = "Remove list",
                    style = NullgateTextStyles.ButtonSmall,
                    color = colors.coral
                )
            }
        }
    }
}

@Composable
private fun SuggestedListRow(
    suggestion: SuggestedFilterList,
    isDownloading: Boolean,
    isAddedAndActive: Boolean,
    isAddedButPaused: Boolean,
    onAdd: () -> Unit
) {
    val colors = NullgateTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = suggestion.name,
                style = NullgateTextStyles.RowTitle,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = suggestion.description,
                style = NullgateTextStyles.Caption,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        when {
            isDownloading -> {
                Row(
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End
                ) {
                    CalmLoadingSpinner(
                        size = 14.dp,
                        strokeWidth = 1.6.dp,
                        color = colors.emerald,
                        trackColor = colors.divider
                    )
                }
            }

            isAddedAndActive -> {
                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .padding(start = 8.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Text(
                        text = "Added",
                        style = NullgateTextStyles.ButtonSmall,
                        color = colors.emerald,
                        maxLines = 1
                    )
                }
            }

            else -> {
                val actionLabel = if (isAddedButPaused) "Enable" else "Add"
                Box(
                    modifier = Modifier
                        .offset(x = 8.dp)
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .semantics { contentDescription = "$actionLabel ${suggestion.name}" }
                        .clickable(role = Role.Button, onClick = onAdd)
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Text(
                        text = actionLabel,
                        style = NullgateTextStyles.ButtonSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textPrimary,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun SuggestedCategoryPill(
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val colors = NullgateTheme.colors
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .clip(CircleShape)
            .semantics { selected = isSelected }
            .clickable(role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(if (isSelected) colors.textPrimary else colors.surfaceSubtle)
                .padding(horizontal = 15.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = NullgateTextStyles.ButtonSmall,
                color = if (isSelected) colors.canvas else colors.textSecondary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CalmInlineField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    description: String,
    imeAction: ImeAction = ImeAction.Done,
    onDone: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .clip(NullgateRadii.FieldShape)
            .background(colors.surfaceSubtle)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        contentAlignment = Alignment.CenterStart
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
            singleLine = true,
            textStyle = NullgateTextStyles.BodySmall.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.textPrimary),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                autoCorrectEnabled = false,
                imeAction = imeAction
            ),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = description }
        )
    }
}

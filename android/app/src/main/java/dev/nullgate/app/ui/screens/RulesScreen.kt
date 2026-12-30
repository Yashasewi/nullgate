package dev.nullgate.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nullgate.app.data.FilterListEntity
import dev.nullgate.app.data.SuggestedFilterCatalog
import dev.nullgate.app.data.SuggestedFilterList
import dev.nullgate.app.data.SuggestedListCategory
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.state.SyncProgressState
import dev.nullgate.app.state.SyncStage
import dev.nullgate.app.ui.components.CalmFilterChip
import dev.nullgate.app.ui.components.CalmHairline
import dev.nullgate.app.ui.components.CalmLoadingSpinner
import dev.nullgate.app.ui.components.CalmSegmentedControl
import dev.nullgate.app.ui.components.CalmPillButton
import dev.nullgate.app.ui.components.CalmProgressBar
import dev.nullgate.app.ui.components.CalmSwitch
import dev.nullgate.app.ui.components.CalmTabHeader
import dev.nullgate.app.ui.components.DisclosureChevronIcon
import dev.nullgate.app.ui.components.SyncRefreshIcon
import dev.nullgate.app.ui.components.formatRelativeTimeCompact
import dev.nullgate.app.ui.theme.NullgateRadii
import dev.nullgate.app.ui.theme.NullgateSpacing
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
    selectedCategory: SuggestedListCategory? = null,
    onSelectCategory: ((SuggestedListCategory?) -> Unit)? = null,
    customRulesExpanded: Boolean = false,
    onToggleCustomRules: (() -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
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
    var localSelectedCategory by remember { mutableStateOf(selectedCategory) }
    var localCustomRulesExpanded by remember { mutableStateOf(customRulesExpanded) }

    val activeCategory = if (onSelectCategory != null) selectedCategory else localSelectedCategory
    val updateCategory: (SuggestedListCategory?) -> Unit = { cat ->
        if (onSelectCategory != null) onSelectCategory(cat) else localSelectedCategory = cat
    }
    val isCustomRulesExpanded = if (onToggleCustomRules != null) customRulesExpanded else localCustomRulesExpanded
    val toggleCustomRules: () -> Unit = {
        if (onToggleCustomRules != null) onToggleCustomRules() else localCustomRulesExpanded = !localCustomRulesExpanded
    }

    val sync = state.syncProgress
    val isInitialDownload = sync.isSyncing && state.dbRules == 0L && !sync.isCompileOnly
    val chipListState = rememberLazyListState()
    val topScrimAlpha by animateFloatAsState(
        targetValue = if (listState.canScrollBackward) 1f else 0f,
        animationSpec = tween(160),
        label = "ListsTopScrim"
    )
    val leftChipFadeAlpha by animateFloatAsState(
        targetValue = if (chipListState.canScrollBackward) 1f else 0f,
        animationSpec = tween(160),
        label = "ListsChipFadeLeft"
    )
    val rightChipFadeAlpha by animateFloatAsState(
        targetValue = if (chipListState.canScrollForward) 1f else 0f,
        animationSpec = tween(160),
        label = "ListsChipFadeRight"
    )

    LaunchedEffect(activeCategory) {
        val targetIdx = if (activeCategory == null) {
            0
        } else {
            SuggestedListCategory.entries.indexOf(activeCategory) + 1
        }
        if (targetIdx >= SuggestedListCategory.entries.size - 1) {
            chipListState.animateScrollToItem(index = SuggestedListCategory.entries.size)
        } else if (targetIdx <= 1) {
            chipListState.animateScrollToItem(index = 0)
        } else {
            chipListState.animateScrollToItem(index = targetIdx - 1)
        }
    }

    // Deduplicate by ID, normalized URL, OR normalized name so legacy/migrated lists never appear twice.
    val visibleSuggestions = remember(activeCategory, state.filterLists) {
        SuggestedFilterCatalog.byCategory(activeCategory).filterNot { suggestion ->
            SuggestedFilterCatalog.isInList(suggestion, state.filterLists)
        }
    }

    LaunchedEffect(isCustomRulesExpanded) {
        if (isCustomRulesExpanded) {
            val targetIndex = if (isInitialDownload) 4 else 3
            listState.animateScrollToItem(index = targetIndex)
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
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = NullgateSpacing.Lg,
                    end = NullgateSpacing.Lg,
                    top = 0.dp,
                    bottom = 64.dp
                )
            ) {
                item(key = "header") {
                    val headerError = !sync.isSyncing && !sync.lastError.isNullOrBlank()
                    val headerSubtitle = when {
                        isInitialDownload -> "Setting up protection"
                        headerError && state.dbRules == 0L -> sync.lastError!!
                        state.dbRules > 0L -> "%,d domains active".format(state.dbRules)
                        else -> "No lists active"
                    }
                    CalmTabHeader(
                        title = "Lists",
                        subtitle = headerSubtitle,
                        subtitleColor = if (headerError && state.dbRules == 0L) colors.coral else colors.textSecondary,
                        subtitleTnum = true,
                        horizontalPadding = 0.dp,
                        bottomPadding = 0.dp,
                        actions = {
                            QuietRefreshIconButton(
                                isSyncing = sync.isSyncing,
                                showSpinner = sync.isSyncing && !isInitialDownload,
                                onClick = onSyncNow
                            )
                        }
                    )
                }

                // Inline borderless progress strip
                item(key = "sync_progress") {
                    AnimatedVisibility(
                        visible = sync.isSyncing && !isInitialDownload,
                        enter = expandVertically(animationSpec = tween(220)) + fadeIn(animationSpec = tween(180)),
                        exit = shrinkVertically(animationSpec = tween(200)) + fadeOut(animationSpec = tween(150))
                    ) {
                        Column {
                            Spacer(modifier = Modifier.height(NullgateSpacing.Md))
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

                // Section 1: Your lists
                item(key = "your_lists") {
                    Spacer(modifier = Modifier.height(if (isInitialDownload) NullgateSpacing.Md else NullgateSpacing.Lg))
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
                                .clip(NullgateRadii.ActionShape)
                                .clickable(role = Role.Button) {
                                    showAddListForm = !showAddListForm
                                    addListError = null
                                }
                                .padding(horizontal = NullgateSpacing.Xs),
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
                                .padding(top = NullgateSpacing.Xxs, bottom = NullgateSpacing.Md),
                            verticalArrangement = Arrangement.spacedBy(NullgateSpacing.Xs)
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
                                    color = colors.coral,
                                    modifier = Modifier.semantics {
                                        liveRegion = LiveRegionMode.Polite
                                    }
                                )
                            }
                            val canSubmitCustomList = newListName.isNotBlank() && newListUrl.isNotBlank()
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
                                        if (cleanName.isEmpty() && cleanUrl.isEmpty()) {
                                            addListError = "Enter a list name and an https:// URL."
                                        } else if (cleanName.isEmpty()) {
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
                                    containerColor = if (canSubmitCustomList) colors.surfaceElevated else colors.surfaceSubtle,
                                    contentColor = if (canSubmitCustomList) colors.textPrimary else colors.textMuted,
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
                            modifier = Modifier.padding(vertical = NullgateSpacing.Sm)
                        )
                    } else {
                        var expandedListId by remember { mutableStateOf<Int?>(null) }
                        state.filterLists.forEachIndexed { idx, list ->
                            key(list.id) {
                                if (idx > 0) {
                                    CalmHairline()
                                }
                                val isDownloadingThis = !isInitialDownload && sync.isSyncing &&
                                    (list.id in sync.activeListIds || sync.activeListId == list.id)
                                val isQueuedThis = !isDownloadingThis && !isInitialDownload &&
                                    sync.isSyncing && list.id in sync.pendingListIds
                                val hasListError = !isDownloadingThis && !isQueuedThis && !sync.isSyncing &&
                                    list.enabled && list.id in sync.failedListIds

                                YourFilterListRow(
                                    list = list,
                                    isDownloading = isDownloadingThis,
                                    isQueued = isQueuedThis,
                                    hasError = hasListError,
                                    expanded = expandedListId == list.id,
                                    onToggleExpand = {
                                        expandedListId = if (expandedListId == list.id) null else list.id
                                    },
                                    onToggle = { onToggleFilterList(list.id) },
                                    onRemove = {
                                        if (expandedListId == list.id) expandedListId = null
                                        onRemoveFilterList(list.id)
                                    },
                                    onRetry = onSyncNow
                                )
                            }
                        }
                    }
                }

                // Section 2: Custom rules
                item(key = "custom_rules") {
                    Spacer(modifier = Modifier.height(NullgateSpacing.Md))
                    CalmHairline()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 60.dp)
                            .semantics {
                                stateDescription = if (isCustomRulesExpanded) "Expanded" else "Collapsed"
                            }
                            .clickable(role = Role.Button, onClick = toggleCustomRules)
                            .padding(vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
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
                                style = if (state.customRules.isEmpty()) {
                                    NullgateTextStyles.Caption
                                } else {
                                    NullgateTextStyles.CaptionTnum
                                },
                                color = colors.textSecondary
                            )
                        }
                        DisclosureChevronIcon(
                            expanded = isCustomRulesExpanded,
                            tint = colors.textSecondary
                        )
                    }

                    AnimatedVisibility(visible = isCustomRulesExpanded) {
                        var newRuleAction by remember { mutableStateOf("deny") }
                        val canAddRule = newRuleDomain.isNotBlank()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = NullgateSpacing.Xxs, bottom = NullgateSpacing.Sm)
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
                                Spacer(modifier = Modifier.height(NullgateSpacing.Xs))
                                Text(
                                    text = err,
                                    style = NullgateTextStyles.Caption,
                                    color = colors.coral,
                                    modifier = Modifier.semantics {
                                        liveRegion = LiveRegionMode.Polite
                                    }
                                )
                            }

                            Spacer(modifier = Modifier.height(NullgateSpacing.Xs))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(NullgateSpacing.Xs),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CalmSegmentedControl(
                                    options = listOf("deny", "allow"),
                                    selected = newRuleAction,
                                    labelFor = { if (it == "deny") "Block" else "Allow" },
                                    onSelect = { newRuleAction = it },
                                    modifier = Modifier.weight(1f)
                                )
                                CalmPillButton(
                                    text = "Add rule",
                                    onClick = {
                                        val trimmed = newRuleDomain.trim()
                                        val isWildcard = trimmed.startsWith("*.")
                                        val bare = trimmed.removePrefix("*.")
                                        if (bare.isEmpty() || !bare.contains('.')) {
                                            ruleError = "Enter a valid domain like example.com or *.tracker.com."
                                        } else {
                                            onAddCustomRule(trimmed, newRuleAction, isWildcard)
                                            newRuleDomain = ""
                                            ruleError = null
                                            focusManager.clearFocus()
                                        }
                                    },
                                    containerColor = if (canAddRule) colors.surfaceElevated else colors.surfaceSubtle,
                                    contentColor = if (canAddRule) colors.textPrimary else colors.textMuted,
                                    height = 48.dp,
                                    horizontalPadding = 20.dp,
                                    textStyle = NullgateTextStyles.ButtonSmall
                                )
                            }

                            if (state.customRules.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(NullgateSpacing.Sm))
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
                                                .padding(vertical = NullgateSpacing.Xs),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .padding(vertical = NullgateSpacing.Xxs),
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
                                                    .clip(NullgateRadii.ActionShape)
                                                    .semantics { contentDescription = "Remove $displayName" }
                                                    .clickable(role = Role.Button) { onRemoveCustomRule(rule.domain) }
                                                    .padding(horizontal = NullgateSpacing.Xs),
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

                    CalmHairline()
                }

                // Section 3: Suggested lists
                item(key = "suggested_lists") {
                    Spacer(modifier = Modifier.height(NullgateSpacing.Lg))
                    Text(
                        text = "Suggested lists",
                        style = NullgateTextStyles.SectionTitle,
                        color = colors.textSecondary
                    )
                    Spacer(modifier = Modifier.height(NullgateSpacing.Xxs))
                    Text(
                        text = "Downloaded only when you add them",
                        style = NullgateTextStyles.Caption,
                        color = colors.textMuted
                    )
                    Spacer(modifier = Modifier.height(NullgateSpacing.Xs))

                    Box(modifier = Modifier.fillMaxWidth()) {
                        LazyRow(
                            state = chipListState,
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(end = NullgateSpacing.Md),
                            horizontalArrangement = Arrangement.spacedBy(NullgateSpacing.Xs)
                        ) {
                            item(key = "cat_all") {
                                CalmFilterChip(
                                    label = "All",
                                    isSelected = activeCategory == null,
                                    onClick = { updateCategory(null) }
                                )
                            }
                            SuggestedListCategory.entries.forEach { category ->
                                item(key = "cat_${category.name}") {
                                    CalmFilterChip(
                                        label = category.shortLabel,
                                        isSelected = activeCategory == category,
                                        onClick = { updateCategory(category) }
                                    )
                                }
                            }
                        }
                        if (leftChipFadeAlpha > 0.01f) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .width(18.dp)
                                    .height(48.dp)
                                    .alpha(leftChipFadeAlpha)
                                    .background(
                                        Brush.horizontalGradient(
                                            colors = listOf(colors.canvas, Color.Transparent)
                                        )
                                    )
                            )
                        }
                        if (rightChipFadeAlpha > 0.01f) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .width(18.dp)
                                    .height(48.dp)
                                    .alpha(rightChipFadeAlpha)
                                    .background(
                                        Brush.horizontalGradient(
                                            colors = listOf(Color.Transparent, colors.canvas)
                                        )
                                    )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(NullgateSpacing.Xxs))

                    if (visibleSuggestions.isEmpty()) {
                        val catLabel = activeCategory?.shortLabel?.lowercase() ?: "suggested"
                        Text(
                            text = "All $catLabel lists are already in your lists.",
                            style = NullgateTextStyles.Caption,
                            color = colors.textMuted,
                            modifier = Modifier.padding(vertical = NullgateSpacing.Md)
                        )
                    } else {
                        visibleSuggestions.forEachIndexed { idx, suggestion ->
                            key(suggestion.id) {
                                if (idx > 0) {
                                    CalmHairline()
                                }
                                SuggestedListRow(
                                    suggestion = suggestion,
                                    onAdd = { onAddSuggestedList(suggestion) }
                                )
                            }
                        }
                    }
                }
            }

            if (topScrimAlpha > 0.01f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(22.dp)
                        .alpha(topScrimAlpha)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(colors.canvas, Color.Transparent)
                            )
                        )
                )
            }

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
 * Quiet 40dp circular refresh button inside a 48dp touch target.
 */
@Composable
private fun QuietRefreshIconButton(
    isSyncing: Boolean,
    showSpinner: Boolean = isSyncing,
    onClick: () -> Unit
) {
    val colors = NullgateTheme.colors

    Box(
        modifier = Modifier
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
                .background(colors.surfaceSubtle),
            contentAlignment = Alignment.Center
        ) {
            if (showSpinner) {
                CalmLoadingSpinner(
                    size = 16.dp,
                    strokeWidth = 1.8.dp,
                    color = colors.emerald,
                    trackColor = colors.divider
                )
            } else {
                SyncRefreshIcon(
                    tint = if (isSyncing) colors.textMuted.copy(alpha = 0.45f) else colors.textSecondary,
                    size = 17.dp
                )
            }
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
            sync.stage == SyncStage.DOWNLOADING && sync.totalLists > 1 && sync.activeDownloadsCount <= 1 ->
                "${(sync.completedLists + 1).coerceAtMost(sync.totalLists)} of ${sync.totalLists}"
            sync.stage == SyncStage.DOWNLOADING && sync.totalLists > 1 && sync.completedLists > 0 ->
                "${sync.completedLists} of ${sync.totalLists} done"
            else -> ""
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(NullgateSpacing.Xs)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = NullgateTextStyles.Caption.copy(fontWeight = FontWeight.Medium),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = NullgateSpacing.Sm)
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
            .padding(top = NullgateSpacing.Xl, bottom = NullgateSpacing.Md),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(NullgateSpacing.Sm)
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
        if (sync.detailText.isNotBlank()) {
            Text(
                text = sync.detailText,
                style = NullgateTextStyles.CaptionTnum,
                color = colors.textSecondary,
                maxLines = 1
            )
        }
        Spacer(modifier = Modifier.height(NullgateSpacing.Xxs))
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
    isQueued: Boolean = false,
    hasError: Boolean = false,
    expanded: Boolean = false,
    onToggleExpand: () -> Unit = {},
    onToggle: () -> Unit,
    onRemove: () -> Unit,
    onRetry: () -> Unit = {}
) {
    val colors = NullgateTheme.colors
    val hasSyncedMetadata = !isDownloading && !isQueued && !hasError && list.enabled &&
        list.lastSyncedMs > 0L && list.ruleCount > 0
    val subtitleColor = when {
        isDownloading -> colors.emerald
        isQueued -> colors.textMuted
        hasError -> colors.coral
        else -> colors.textSecondary
    }
    val showRetryInline = hasError && list.enabled && !isDownloading

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 64.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NullgateSpacing.Sm)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .semantics {
                        stateDescription = if (expanded) "Expanded" else "Collapsed"
                    }
                    .clickable(role = Role.Button, onClick = onToggleExpand)
                    .padding(
                        top = 14.dp,
                        bottom = if (showRetryInline || expanded) 8.dp else 14.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = list.name,
                    style = NullgateTextStyles.RowTitle,
                    color = if (list.enabled) colors.textPrimary else colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (hasSyncedMetadata) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(NullgateSpacing.Sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "%,d domains".format(list.ruleCount),
                            style = NullgateTextStyles.CaptionTnum,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Text(
                            text = formatRelativeTimeCompact(list.lastSyncedMs),
                            style = NullgateTextStyles.CaptionTnum,
                            color = colors.textMuted,
                            maxLines = 1
                        )
                    }
                } else {
                    val subtitleText = when {
                        isDownloading -> "Downloading"
                        isQueued -> "Waiting"
                        hasError -> "Download failed"
                        else -> list.description
                    }
                    Text(
                        text = subtitleText,
                        style = NullgateTextStyles.Caption,
                        color = subtitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            CalmSwitch(
                checked = list.enabled,
                onCheckedChange = { onToggle() },
                modifier = Modifier.semantics {
                    contentDescription = if (list.enabled) "Disable ${list.name}" else "Enable ${list.name}"
                }
            )
        }

        AnimatedVisibility(visible = showRetryInline) {
            Box(
                modifier = Modifier
                    .padding(bottom = NullgateSpacing.Xxs)
                    .offset(x = (-8).dp)
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(NullgateRadii.ActionShape)
                    .semantics { contentDescription = "Retry ${list.name}" }
                    .clickable(role = Role.Button, onClick = onRetry)
                    .padding(horizontal = NullgateSpacing.Xs),
                contentAlignment = Alignment.CenterStart
            ) {
                Text(
                    text = "Retry download",
                    style = NullgateTextStyles.ButtonSmall,
                    color = colors.coral
                )
            }
        }

        AnimatedVisibility(visible = expanded) {
            val hostLabel = remember(list.url) {
                list.url
                    .removePrefix("https://")
                    .removePrefix("http://")
                    .substringBefore('/')
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = NullgateSpacing.Xs),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = hostLabel.ifBlank { list.description },
                    style = NullgateTextStyles.Caption,
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = NullgateSpacing.Sm)
                )
                Box(
                    modifier = Modifier
                        .offset(x = 8.dp)
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(NullgateRadii.ActionShape)
                        .semantics { contentDescription = "Remove ${list.name}" }
                        .clickable(role = Role.Button, onClick = onRemove)
                        .padding(horizontal = NullgateSpacing.Xs),
                    contentAlignment = Alignment.CenterEnd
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
}

@Composable
private fun SuggestedListRow(
    suggestion: SuggestedFilterList,
    onAdd: () -> Unit
) {
    val colors = NullgateTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "Add ${suggestion.name}"
            }
            .clickable(role = Role.Button, onClick = onAdd)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NullgateSpacing.Md)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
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

        Text(
            text = "Add",
            style = NullgateTextStyles.ButtonSmall.copy(fontWeight = FontWeight.SemiBold),
            color = colors.textPrimary,
            maxLines = 1
        )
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

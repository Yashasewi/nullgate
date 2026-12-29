package dev.nullgate.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nullgate.app.data.SuggestedFilterCatalog
import dev.nullgate.app.data.SuggestedFilterList
import dev.nullgate.app.data.SuggestedListCategory
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.state.RuleProfilePreset
import dev.nullgate.app.ui.components.CalmHairline
import dev.nullgate.app.ui.components.CalmPillButton
import dev.nullgate.app.ui.components.CalmSegmentedControl
import dev.nullgate.app.ui.components.CalmSwitch
import dev.nullgate.app.ui.components.DisclosureChevronIcon
import dev.nullgate.app.ui.theme.NullgateRadii
import dev.nullgate.app.ui.theme.NullgateTextStyles
import dev.nullgate.app.ui.theme.NullgateTheme

@Composable
fun RulesScreen(
    state: NullgateUiState,
    onToggleFilterList: (Int) -> Unit,
    onAddSuggestedList: (SuggestedFilterList) -> Unit,
    onRemoveFilterList: (Int) -> Unit,
    onApplyPreset: (RuleProfilePreset) -> Unit,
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

    val activePreset: RuleProfilePreset? = remember(state.filterLists) {
        val enabledCatalogIds = state.filterLists
            .filter { !it.isCustom && it.enabled }
            .map { it.id }
            .toSet()
        RuleProfilePreset.entries.firstOrNull { it.listIds == enabledCatalogIds }
    }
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

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 40.dp)
    ) {
        // Plain heading + quiet >= 48dp Update text button
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Lists",
                        style = NullgateTextStyles.ScreenTitle,
                        color = colors.textPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (state.syncProgress.isSyncing) {
                            "Updating filter lists…"
                        } else {
                            "%,d domains active".format(state.dbRules)
                        },
                        style = NullgateTextStyles.CaptionTnum.copy(fontSize = 14.sp),
                        color = colors.textSecondary
                    )
                }

                Box(
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clickable(
                            enabled = !state.syncProgress.isSyncing,
                            role = Role.Button,
                            onClick = onSyncNow
                        )
                        .padding(start = 12.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Text(
                        text = if (state.syncProgress.isSyncing) "Updating" else "Update",
                        style = NullgateTextStyles.Button.copy(fontSize = 14.5.sp),
                        color = colors.textPrimary
                    )
                }
            }
        }

        // Protection level: Monotonic Light | Standard | Strict (nullable active highlight)
        item {
            Spacer(modifier = Modifier.height(26.dp))
            Text(
                text = "Protection level",
                style = NullgateTextStyles.SectionTitle,
                color = colors.textSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))
            CalmSegmentedControl(
                options = RuleProfilePreset.entries,
                selected = activePreset,
                labelFor = { it.label },
                onSelect = onApplyPreset
            )
        }

        // Your active/added filter lists + Add custom HTTPS URL
        item {
            Spacer(modifier = Modifier.height(28.dp))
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
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .clickable(role = Role.Button) {
                            showAddListForm = !showAddListForm
                            addListError = null
                        },
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Text(
                        text = if (showAddListForm) "Cancel" else "Add URL",
                        style = NullgateTextStyles.ButtonSmall,
                        color = colors.textSecondary
                    )
                }
            }

            AnimatedVisibility(visible = showAddListForm) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 14.dp),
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
                            borderColor = colors.divider,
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
                    text = "No lists added yet. Pick from Suggested lists below or add a custom HTTPS URL.",
                    style = NullgateTextStyles.Caption,
                    color = colors.textMuted,
                    modifier = Modifier.padding(vertical = 14.dp)
                )
            } else {
                state.filterLists.forEachIndexed { idx, list ->
                    if (idx > 0) {
                        CalmHairline()
                    }
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 64.dp)
                                .toggleable(
                                    value = list.enabled,
                                    role = Role.Switch,
                                    onValueChange = { onToggleFilterList(list.id) }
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
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = list.description,
                                    style = NullgateTextStyles.Caption,
                                    color = colors.textSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            CalmSwitch(
                                checked = list.enabled,
                                onCheckedChange = null
                            )
                        }

                        if (!list.enabled) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Start
                            ) {
                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                        .semantics { contentDescription = "Remove ${list.name}" }
                                        .clickable(role = Role.Button) { onRemoveFilterList(list.id) }
                                        .padding(end = 12.dp),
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
                }
            }
        }

        // Curated Suggested lists catalog (downloaded on-device only when added — zero pre-built lists)
        item {
            Spacer(modifier = Modifier.height(28.dp))
            Text(
                text = "Suggested lists",
                style = NullgateTextStyles.SectionTitle,
                color = colors.textSecondary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Downloaded on your phone via HTTPS — nothing pre-built in the app",
                style = NullgateTextStyles.Caption,
                color = colors.textMuted
            )
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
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

            Spacer(modifier = Modifier.height(6.dp))

            visibleSuggestions.forEachIndexed { idx, suggestion ->
                if (idx > 0) {
                    CalmHairline()
                }
                val targetUrl = SuggestedFilterCatalog.normalizedUrl(suggestion.url)
                val existing = state.filterLists.firstOrNull {
                    it.id == suggestion.id || SuggestedFilterCatalog.normalizedUrl(it.url) == targetUrl
                }
                val isAddedAndActive = existing != null && existing.enabled
                val isAddedButPaused = existing != null && !existing.enabled

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 68.dp)
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = suggestion.name,
                                style = NullgateTextStyles.RowTitle,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (suggestion.recommended && existing == null) {
                                Text(
                                    text = "Recommended",
                                    style = NullgateTextStyles.Caption,
                                    color = colors.emerald,
                                    maxLines = 1
                                )
                            }
                        }
                        Text(
                            text = suggestion.description,
                            style = NullgateTextStyles.Caption,
                            color = colors.textSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${suggestion.category.shortLabel} · ${suggestion.sizeHint}",
                            style = NullgateTextStyles.CaptionTnum,
                            color = colors.textMuted,
                            maxLines = 1
                        )
                    }

                    if (isAddedAndActive) {
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .padding(horizontal = 4.dp),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            Text(
                                text = "Added",
                                style = NullgateTextStyles.ButtonSmall,
                                color = colors.emerald,
                                maxLines = 1
                            )
                        }
                    } else {
                        val actionLabel = if (isAddedButPaused) "Enable" else "Add"
                        Box(
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .semantics {
                                    contentDescription = "$actionLabel ${suggestion.name}"
                                }
                                .clickable(role = Role.Button) {
                                    onAddSuggestedList(suggestion)
                                },
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.surfaceSubtle)
                                    .border(1.dp, colors.divider, CircleShape)
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = actionLabel,
                                    style = NullgateTextStyles.ButtonSmall,
                                    color = colors.textPrimary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        // Custom rules (collapsed by default behind a clean disclosure row)
        item {
            Spacer(modifier = Modifier.height(22.dp))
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
                            "No custom rules"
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

                    // Unambiguous explicit Block & Allow actions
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

                    Spacer(modifier = Modifier.height(12.dp))

                    state.customRules.forEachIndexed { idx, rule ->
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
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .semantics { contentDescription = "Remove $displayName" }
                                    .clickable(role = Role.Button) { onRemoveCustomRule(rule.domain) }
                                    .padding(start = 12.dp),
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

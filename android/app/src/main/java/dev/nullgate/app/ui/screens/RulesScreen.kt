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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    var customRulesExpanded by remember { mutableStateOf(false) }

    val builtInLists = remember(state.filterLists) { state.filterLists.filter { !it.isCustom } }
    val activePreset: RuleProfilePreset? = remember(builtInLists) {
        val oisd = builtInLists.any { it.id == 0 && it.enabled }
        val hagezi = builtInLists.any { it.id == 1 && it.enabled }
        val steven = builtInLists.any { it.id == 2 && it.enabled }
        when {
            oisd && !hagezi && !steven -> RuleProfilePreset.MINIMAL
            oisd && hagezi && !steven -> RuleProfilePreset.BALANCED
            oisd && hagezi && steven -> RuleProfilePreset.STRICT
            else -> null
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

        // Filter lists (open hairline-divided full-row toggleable rows)
        item {
            Spacer(modifier = Modifier.height(28.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Filter lists",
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
                        text = if (showAddListForm) "Cancel" else "Add list",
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

            state.filterLists.forEachIndexed { idx, list ->
                if (idx > 0) {
                    CalmHairline()
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 64.dp)
                        .toggleable(
                            value = list.enabled,
                            role = Role.Switch,
                            onValueChange = { onToggleFilterList(list.id) }
                        )
                        .padding(vertical = 14.dp),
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

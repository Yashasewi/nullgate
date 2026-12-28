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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.state.RuleProfilePreset
import dev.nullgate.app.ui.components.CalmHairline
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
    onToggleAppBypass: (String) -> Unit,
    onDomainTestInputChanged: (String) -> Unit,
    onRunDomainTest: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    var newRuleDomain by remember { mutableStateOf("") }
    var newRuleAllow by remember { mutableStateOf(true) }
    var showAddListForm by remember { mutableStateOf(false) }
    var newListName by remember { mutableStateOf("") }
    var newListUrl by remember { mutableStateOf("") }
    var appsExpanded by remember { mutableStateOf(false) }

    val activePreset = when {
        state.filterLists.filter { !it.isCustom }.all { it.enabled } -> RuleProfilePreset.STRICT
        state.filterLists.any { it.id == 0 && it.enabled } &&
            state.filterLists.none { it.id != 0 && it.enabled } -> RuleProfilePreset.MINIMAL
        else -> RuleProfilePreset.BALANCED
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 32.dp)
    ) {
        // Plain heading + quiet Update text button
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

                Text(
                    text = if (state.syncProgress.isSyncing) "Updating" else "Update",
                    style = NullgateTextStyles.Button.copy(fontSize = 14.5.sp),
                    color = colors.textPrimary,
                    modifier = Modifier
                        .clickable(enabled = !state.syncProgress.isSyncing, onClick = onSyncNow)
                        .padding(start = 12.dp, top = 6.dp, bottom = 6.dp)
                )
            }
        }

        // Protection level (Standard / Strict / Light — NO rule counts inside buttons)
        item {
            Spacer(modifier = Modifier.height(22.dp))
            Text(
                text = "Protection level",
                style = NullgateTextStyles.SectionTitle,
                color = colors.textSecondary
            )
            Spacer(modifier = Modifier.height(10.dp))
            CalmSegmentedControl(
                options = RuleProfilePreset.entries,
                selected = activePreset,
                labelFor = { it.label },
                onSelect = onApplyPreset
            )
        }

        // Filter lists (open hairline-divided rows)
        item {
            Spacer(modifier = Modifier.height(26.dp))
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
                Text(
                    text = if (showAddListForm) "Cancel" else "Add list",
                    style = NullgateTextStyles.ButtonSmall,
                    color = colors.textSecondary,
                    modifier = Modifier
                        .clickable { showAddListForm = !showAddListForm }
                        .padding(vertical = 4.dp)
                )
            }

            AnimatedVisibility(visible = showAddListForm) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CalmInlineField(
                        value = newListName,
                        onValueChange = { newListName = it },
                        placeholder = "List name"
                    )
                    CalmInlineField(
                        value = newListUrl,
                        onValueChange = { newListUrl = it },
                        placeholder = "https://example.com/list.txt"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Text(
                            text = "Save list",
                            style = NullgateTextStyles.ButtonSmall,
                            color = colors.textPrimary,
                            modifier = Modifier
                                .clickable {
                                    onAddCustomList(newListName, newListUrl)
                                    newListName = ""
                                    newListUrl = ""
                                    showAddListForm = false
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            state.filterLists.forEachIndexed { idx, list ->
                if (idx > 0) {
                    CalmHairline()
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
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
                        onCheckedChange = { onToggleFilterList(list.id) }
                    )
                }
            }
        }

        // Custom rules (clean inline Add a domain input + minimal hairline list)
        item {
            Spacer(modifier = Modifier.height(24.dp))
            Text(
                text = "Custom rules",
                style = NullgateTextStyles.SectionTitle,
                color = colors.textSecondary
            )
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(NullgateRadii.FieldShape)
                    .background(colors.surfaceSubtle)
                    .padding(start = 14.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (newRuleDomain.isEmpty()) {
                        Text(
                            text = "Add a domain",
                            style = NullgateTextStyles.BodySmall,
                            color = colors.textMuted
                        )
                    }
                    BasicTextField(
                        value = newRuleDomain,
                        onValueChange = { newRuleDomain = it },
                        singleLine = true,
                        textStyle = NullgateTextStyles.BodySmall.copy(color = colors.textPrimary),
                        cursorBrush = SolidColor(colors.textPrimary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                    )
                }

                Text(
                    text = if (newRuleAllow) "Allow" else "Block",
                    style = NullgateTextStyles.ButtonSmall,
                    color = if (newRuleAllow) colors.emerald else colors.coral,
                    modifier = Modifier
                        .clickable { newRuleAllow = !newRuleAllow }
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                )

                Text(
                    text = "Add",
                    style = NullgateTextStyles.ButtonSmall,
                    color = if (newRuleDomain.isNotBlank()) colors.textPrimary else colors.textMuted,
                    modifier = Modifier
                        .clickable(enabled = newRuleDomain.isNotBlank()) {
                            onAddCustomRule(newRuleDomain, if (newRuleAllow) "allow" else "deny", false)
                            newRuleDomain = ""
                        }
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            state.customRules.forEachIndexed { idx, rule ->
                if (idx > 0) {
                    CalmHairline()
                }
                val isAllow = rule.action == "allow"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = if (rule.wildcard) "*.${rule.domain}" else rule.domain,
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

                    Text(
                        text = "Remove",
                        style = NullgateTextStyles.ButtonSmall,
                        color = colors.textMuted,
                        modifier = Modifier
                            .clickable { onRemoveCustomRule(rule.domain) }
                            .padding(start = 12.dp, top = 6.dp, bottom = 6.dp)
                    )
                }
            }
        }

        // Collapsible App exceptions & domain lookup (kept cleanly tucked away, zero functionality lost)
        item {
            Spacer(modifier = Modifier.height(14.dp))
            CalmHairline()

            val bypassedCount = state.installedApps.count { it.bypassed }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { appsExpanded = !appsExpanded }
                    .padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "App exceptions",
                        style = NullgateTextStyles.RowTitleStrong,
                        color = colors.textPrimary
                    )
                    Text(
                        text = if (bypassedCount == 1) {
                            "1 app bypasses protection"
                        } else {
                            "$bypassedCount apps bypass protection"
                        },
                        style = NullgateTextStyles.Caption,
                        color = colors.textSecondary
                    )
                }
                DisclosureChevronIcon(expanded = appsExpanded, tint = colors.textSecondary)
            }

            AnimatedVisibility(visible = appsExpanded) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Domain tester
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(NullgateRadii.FieldShape)
                            .background(colors.surfaceSubtle)
                            .padding(start = 14.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            if (state.domainTestInput.isEmpty()) {
                                Text(
                                    text = "Check a domain",
                                    style = NullgateTextStyles.BodySmall,
                                    color = colors.textMuted
                                )
                            }
                            BasicTextField(
                                value = state.domainTestInput,
                                onValueChange = onDomainTestInputChanged,
                                singleLine = true,
                                textStyle = NullgateTextStyles.BodySmall.copy(color = colors.textPrimary),
                                cursorBrush = SolidColor(colors.textPrimary),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp)
                            )
                        }
                        Text(
                            text = "Check",
                            style = NullgateTextStyles.ButtonSmall,
                            color = colors.textPrimary,
                            modifier = Modifier
                                .clickable(onClick = onRunDomainTest)
                                .padding(horizontal = 6.dp, vertical = 6.dp)
                        )
                    }

                    state.domainTestResult?.let { result ->
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (result.blocked) {
                                "Blocked by ${result.listName}"
                            } else {
                                "Allowed via ${state.config.activeProviderName()}"
                            },
                            style = NullgateTextStyles.Caption,
                            color = if (result.blocked) colors.coral else colors.emerald
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    state.installedApps.forEachIndexed { idx, app ->
                        if (idx > 0) CalmHairline()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = app.label,
                                    style = NullgateTextStyles.RowTitle,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = if (app.bypassed) "Bypasses Nullgate" else "Protected",
                                    style = NullgateTextStyles.Caption,
                                    color = colors.textSecondary
                                )
                            }
                            CalmSwitch(
                                checked = !app.bypassed,
                                onCheckedChange = { onToggleAppBypass(app.packageName) }
                            )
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
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(NullgateRadii.FieldShape)
            .background(colors.surfaceSubtle)
            .padding(horizontal = 14.dp, vertical = 11.dp)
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
            modifier = Modifier.fillMaxWidth()
        )
    }
}

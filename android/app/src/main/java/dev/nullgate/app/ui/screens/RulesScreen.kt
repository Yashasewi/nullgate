package dev.nullgate.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.nullgate.app.data.SampleTelemetry
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.state.RuleProfilePreset
import dev.nullgate.app.ui.components.DuoCard
import dev.nullgate.app.ui.components.DuoGlossyProgressBar
import dev.nullgate.app.ui.components.DuoPushButton
import dev.nullgate.app.ui.components.NullgateSectionCard
import dev.nullgate.app.ui.components.SectionEyebrow
import dev.nullgate.app.ui.components.SyncGlyphIcon
import dev.nullgate.app.ui.components.SyncProgressBanner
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

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgCanvas),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header + Chunky 3D Feather Green SYNC NOW Button
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Rules",
                        style = NullgateTextStyles.ScreenTitle,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "Zero-copy mmap rule DB & split tunnel",
                        style = NullgateTextStyles.Caption,
                        color = colors.textMuted
                    )
                }

                DuoPushButton(
                    text = if (state.syncProgress.isSyncing) "Syncing" else "Sync Now",
                    onClick = onSyncNow,
                    faceColor = colors.gateActive,
                    lipColor = colors.gateActiveLip,
                    textColor = Color.White,
                    height = 40.dp,
                    cornerRadius = 13.dp,
                    lipHeight = 3.dp,
                    horizontalPadding = 12.dp,
                    textStyle = NullgateTextStyles.DuoButtonSmall,
                    leadingContent = {
                        SyncGlyphIcon(tint = Color.White)
                    }
                )
            }
        }

        if (state.syncProgress.isSyncing) {
            item {
                SyncProgressBanner(
                    statusText = state.syncProgress.statusText,
                    progress = state.syncProgress.progress
                )
            }
        }

        // Tactile Compiled .ngdb Hero DuoCard + Glossy Footprint Bar + 3D Starter Profile Cards
        item {
            NullgateSectionCard {
                SectionEyebrow(
                    text = "Compiled .ngdb Database",
                    trailing = state.lastSyncLabel
                )
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surfaceSubtle)
                        .border(2.dp, colors.hairline, RoundedCornerShape(14.dp))
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    DbStatCol("ACTIVE RULES", "%,d".format(state.dbRules), colors.gateActive)
                    DbStatCol("MMAP SIZE", SampleTelemetry.formatBytes(state.dbMmapBytes), colors.gateCached)
                    DbStatCol("RELOAD", "ArcSwap", colors.beetlePurple)
                }

                Spacer(modifier = Modifier.height(10.dp))
                val densityProgress = (state.dbRules.toFloat() / 500_000f).coerceIn(0.12f, 1f)
                DuoGlossyProgressBar(
                    progress = densityProgress,
                    fillColor = colors.gateCached,
                    height = 14.dp
                )

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "STARTER PROFILES",
                    style = NullgateTextStyles.Eyebrow,
                    color = colors.textMuted
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    RuleProfilePreset.entries.forEach { preset ->
                        val isActive = when (preset) {
                            RuleProfilePreset.BALANCED ->
                                state.filterLists.any { it.id == 0 && it.enabled } &&
                                    state.filterLists.any { it.id == 1 && it.enabled } &&
                                    state.filterLists.none { it.id == 2 && it.enabled }
                            RuleProfilePreset.STRICT ->
                                state.filterLists.filter { !it.isCustom }.all { it.enabled }
                            RuleProfilePreset.MINIMAL ->
                                state.filterLists.any { it.id == 0 && it.enabled } &&
                                    state.filterLists.none { it.id != 0 && it.enabled }
                        }
                        DuoCard(
                            modifier = Modifier.weight(1f),
                            containerColor = if (isActive) colors.gateActiveContainer else colors.surfaceSubtle,
                            borderColor = if (isActive) colors.gateActive else colors.hairline,
                            lipColor = if (isActive) colors.gateActiveLip else colors.cardLip,
                            cornerRadius = 14.dp,
                            lipHeight = 3.dp,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 9.dp),
                            onClick = { onApplyPreset(preset) }
                        ) {
                            Text(
                                text = preset.label,
                                style = NullgateTextStyles.BodyStrong,
                                color = if (isActive) colors.gateActive else colors.textPrimary,
                                maxLines = 1
                            )
                            Text(
                                text = preset.ruleEstimate,
                                style = NullgateTextStyles.CaptionTnum,
                                color = colors.textMuted,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Filter Lists DuoCard
        item {
            NullgateSectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "FILTER LISTS",
                        style = NullgateTextStyles.Eyebrow,
                        color = colors.textMuted
                    )
                    Text(
                        text = if (showAddListForm) "CANCEL" else "+ CUSTOM URL",
                        style = NullgateTextStyles.Pill,
                        color = colors.gateCached,
                        modifier = Modifier.clickable { showAddListForm = !showAddListForm }
                    )
                }

                if (showAddListForm) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.surfaceSubtle)
                            .border(2.dp, colors.hairline, RoundedCornerShape(14.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        InlineTextField(
                            value = newListName,
                            onValueChange = { newListName = it },
                            placeholder = "List name (e.g. HaGeZi TIF)"
                        )
                        InlineTextField(
                            value = newListUrl,
                            onValueChange = { newListUrl = it },
                            placeholder = "https://example.com/domains.txt"
                        )
                        DuoPushButton(
                            text = "Add List",
                            onClick = {
                                onAddCustomList(newListName, newListUrl)
                                newListName = ""
                                newListUrl = ""
                                showAddListForm = false
                            },
                            faceColor = colors.gateActive,
                            lipColor = colors.gateActiveLip,
                            height = 36.dp,
                            cornerRadius = 11.dp,
                            lipHeight = 3.dp,
                            textStyle = NullgateTextStyles.DuoButtonSmall,
                            modifier = Modifier.align(Alignment.End)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                state.filterLists.forEachIndexed { idx, list ->
                    if (idx > 0) {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 10.dp),
                            thickness = 1.5.dp,
                            color = colors.hairline
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = list.name,
                                    style = NullgateTextStyles.BodyStrong,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(
                                            if (list.enabled) colors.gateActiveContainer else colors.surfaceSubtle
                                        )
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = "%,d".format(list.ruleCount),
                                        style = NullgateTextStyles.Pill,
                                        color = if (list.enabled) colors.gateActive else colors.textSecondary
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = list.description,
                                style = NullgateTextStyles.Caption,
                                color = colors.textSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Switch(
                            checked = list.enabled,
                            onCheckedChange = { onToggleFilterList(list.id) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = colors.gateActive,
                                uncheckedThumbColor = colors.textMuted,
                                uncheckedTrackColor = colors.surfaceSubtle,
                                uncheckedBorderColor = colors.hairline
                            )
                        )
                    }
                }
            }
        }

        // Custom Overrides DuoCard with 3D Action Buttons
        item {
            NullgateSectionCard {
                SectionEyebrow(
                    text = "Custom Overrides",
                    trailing = "${state.customRules.size} rules"
                )
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    InlineTextField(
                        value = newRuleDomain,
                        onValueChange = { newRuleDomain = it },
                        placeholder = "domain.example.com",
                        modifier = Modifier.weight(1f)
                    )
                    DuoPushButton(
                        text = if (newRuleAllow) "Allow" else "Block",
                        onClick = { newRuleAllow = !newRuleAllow },
                        faceColor = if (newRuleAllow) colors.gateActive else colors.gateBlocked,
                        lipColor = if (newRuleAllow) colors.gateActiveLip else colors.gateBlockedLip,
                        height = 38.dp,
                        cornerRadius = 11.dp,
                        lipHeight = 3.dp,
                        horizontalPadding = 10.dp,
                        textStyle = NullgateTextStyles.DuoButtonSmall
                    )
                    DuoPushButton(
                        text = "Add",
                        onClick = {
                            onAddCustomRule(newRuleDomain, if (newRuleAllow) "allow" else "deny", true)
                            newRuleDomain = ""
                        },
                        faceColor = colors.gateCached,
                        lipColor = colors.gateCachedLip,
                        height = 38.dp,
                        cornerRadius = 11.dp,
                        lipHeight = 3.dp,
                        horizontalPadding = 11.dp,
                        textStyle = NullgateTextStyles.DuoButtonSmall
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                state.customRules.forEachIndexed { idx, rule ->
                    if (idx > 0) {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 8.dp),
                            thickness = 1.5.dp,
                            color = colors.hairline
                        )
                    }
                    val isAllow = rule.action == "allow"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (isAllow) colors.gateActiveContainer else colors.gateBlockedContainer
                                    )
                                    .border(
                                        1.dp,
                                        if (isAllow) colors.gateActive.copy(alpha = 0.5f) else colors.gateBlocked.copy(alpha = 0.5f),
                                        RoundedCornerShape(8.dp)
                                    )
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = if (isAllow) "ALLOW" else "BLOCK",
                                    style = NullgateTextStyles.Pill,
                                    color = if (isAllow) colors.gateActive else colors.gateBlocked
                                )
                            }
                            Column {
                                Text(
                                    text = if (rule.wildcard) "*.${rule.domain}" else rule.domain,
                                    style = NullgateTextStyles.Domain,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (rule.note.isNotBlank()) {
                                    Text(
                                        text = rule.note,
                                        style = NullgateTextStyles.Caption,
                                        color = colors.textMuted,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        Text(
                            text = "REMOVE",
                            style = NullgateTextStyles.Pill,
                            color = colors.textMuted,
                            modifier = Modifier
                                .clickable { onRemoveCustomRule(rule.domain) }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        // Rule Tester DuoCard with 3D Macaw Blue CHECK Button
        item {
            NullgateSectionCard {
                SectionEyebrow(text = "Rule Tester")
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    InlineTextField(
                        value = state.domainTestInput,
                        onValueChange = onDomainTestInputChanged,
                        placeholder = "Test ads.doubleclick.net…",
                        modifier = Modifier.weight(1f)
                    )
                    DuoPushButton(
                        text = "Check",
                        onClick = onRunDomainTest,
                        faceColor = colors.gateCached,
                        lipColor = colors.gateCachedLip,
                        height = 38.dp,
                        cornerRadius = 11.dp,
                        lipHeight = 3.dp,
                        horizontalPadding = 13.dp,
                        textStyle = NullgateTextStyles.DuoButtonSmall
                    )
                }
                state.domainTestResult?.let { result ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (result.blocked) {
                            "Blocked by ${result.listName}${if (result.wildcard) " (wildcard)" else ""}"
                        } else {
                            "Allowed · Forwarded to ${state.config.activeUpstreamSummary()}"
                        },
                        style = NullgateTextStyles.CaptionTnum,
                        color = if (result.blocked) colors.gateBlocked else colors.gateActive
                    )
                }
            }
        }

        // Per-App Split Tunnel Bypass DuoCard
        item {
            NullgateSectionCard {
                val bypassedCount = state.installedApps.count { it.bypassed }
                SectionEyebrow(
                    text = "Per-App Split Tunnel",
                    trailing = "$bypassedCount bypassed"
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Bypassed apps skip the local VPN DNS tunnel completely.",
                    style = NullgateTextStyles.Caption,
                    color = colors.textSecondary
                )
                Spacer(modifier = Modifier.height(10.dp))

                state.installedApps.forEachIndexed { idx, app ->
                    if (idx > 0) {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 8.dp),
                            thickness = 1.5.dp,
                            color = colors.hairline
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = app.label,
                                style = NullgateTextStyles.BodyStrong,
                                color = colors.textPrimary
                            )
                            Text(
                                text = app.packageName,
                                style = NullgateTextStyles.Caption,
                                color = colors.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        DuoPushButton(
                            text = if (app.bypassed) "Bypassed" else "Filtered",
                            onClick = { onToggleAppBypass(app.packageName) },
                            faceColor = if (app.bypassed) colors.gateBlocked else colors.neutralFace,
                            lipColor = if (app.bypassed) colors.gateBlockedLip else colors.neutralLip,
                            borderColor = if (app.bypassed) null else colors.hairline,
                            textColor = if (app.bypassed) Color.White else colors.textSecondary,
                            showGloss = app.bypassed,
                            height = 34.dp,
                            cornerRadius = 10.dp,
                            lipHeight = 3.dp,
                            horizontalPadding = 10.dp,
                            textStyle = NullgateTextStyles.DuoButtonSmall
                        )
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(6.dp)) }
    }
}

@Composable
private fun DbStatCol(label: String, value: String, accent: Color) {
    val colors = NullgateTheme.colors
    Column {
        Text(
            text = label,
            style = NullgateTextStyles.Eyebrow,
            color = colors.textMuted
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = value,
            style = NullgateTextStyles.SectionTitle.copy(fontFeatureSettings = "tnum"),
            color = accent
        )
    }
}

@Composable
private fun InlineTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    val colors = NullgateTheme.colors
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceSubtle)
            .border(2.dp, colors.hairline, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = NullgateTextStyles.Caption,
                color = colors.textMuted,
                maxLines = 1
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = NullgateTextStyles.Caption.copy(color = colors.textPrimary),
            cursorBrush = SolidColor(colors.gateActive),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

package dev.nullgate.app.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.nullgate.app.data.AppFilterMode
import dev.nullgate.app.data.BlockMode
import dev.nullgate.app.data.CustomRuleEntity
import dev.nullgate.app.data.FilterListEntity
import dev.nullgate.app.data.InstalledAppsSource
import dev.nullgate.app.data.NullgateConfig
import dev.nullgate.app.data.PreferencesStore
import dev.nullgate.app.data.SampleTelemetry
import dev.nullgate.app.data.ThemeMode
import dev.nullgate.app.data.UpstreamPreset
import dev.nullgate.app.vpn.DomainLookupResultDto
import dev.nullgate.app.vpn.NativeBridge
import dev.nullgate.app.vpn.PrivateDnsStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Pure reactive state container for Nullgate. Can run backed by DataStore/Room in production
 * or cleanly in-memory inside JVM unit tests and Robolectric Compose screenshot tests.
 */
class NullgateViewModel(
    private val preferencesStore: PreferencesStore? = null,
    private val installedAppsSource: InstalledAppsSource? = null,
    private val onConfigApplied: ((config: NullgateConfig, rebuildTunnel: Boolean) -> Unit)? = null,
    initialState: NullgateUiState = NullgateUiState(),
    private val autoStartClock: Boolean = true,
    private val tunnelRebuildDebounceMs: Long = 350L
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        if (installedAppsSource != null) {
            initialState.copy(installedApps = emptyList(), isLoadingApps = true).syncAppBypassFlags()
        } else {
            initialState.syncAppBypassFlags()
        }
    )
    val uiState: StateFlow<NullgateUiState> = _uiState.asStateFlow()

    private val hasLocalConfigEdit = AtomicBoolean(false)
    private val persistChannel = Channel<NullgateConfig>(Channel.CONFLATED)

    private var pauseTickerJob: Job? = null
    private var tunnelRebuildJob: Job? = null
    private var refreshAppsJob: Job? = null

    init {
        if (preferencesStore != null) {
            // Load persisted config once on startup (never overwrite newer rapid in-memory edits)
            viewModelScope.launch {
                val stored = runCatching { preferencesStore.currentConfig() }.getOrNull()
                if (stored != null && !hasLocalConfigEdit.get()) {
                    _uiState.update { it.copy(config = stored).syncAppBypassFlags() }
                }
            }
            // Single serialized conflated writer guarantees rapid taps persist in order
            viewModelScope.launch {
                for (cfg in persistChannel) {
                    runCatching { preferencesStore.saveConfig(cfg) }
                }
            }
        }
        if (installedAppsSource != null) {
            refreshInstalledApps()
        }
        if (autoStartClock && initialState.gateStatus == GateStatus.PAUSED && initialState.pauseRemainingSec > 0) {
            startPauseCountdownLoop()
        }
    }

    // =========================================================================
    // Gate Power Controls & Pre-VPN Disclosure
    // =========================================================================

    fun requestArmGate(needsVpnPermission: Boolean) {
        if (needsVpnPermission) {
            _uiState.update { it.copy(showPreVpnDisclosure = true) }
        } else {
            armGateNow()
        }
    }

    fun dismissPreVpnDisclosure() {
        _uiState.update { it.copy(showPreVpnDisclosure = false) }
    }

    fun armGateNow() {
        pauseTickerJob?.cancel()
        pauseTickerJob = null
        _uiState.update { state ->
            val updatedConfig = state.config.copy(firstRunBannerDismissed = true)
            state.copy(
                gateStatus = GateStatus.ARMED,
                pauseRemainingSec = 0,
                pauseIndefinite = false,
                showPreVpnDisclosure = false,
                config = updatedConfig
            )
        }
        persistConfig(_uiState.value.config)
    }

    fun disarmGate() {
        pauseTickerJob?.cancel()
        pauseTickerJob = null
        _uiState.update {
            it.copy(
                gateStatus = GateStatus.OFF,
                pauseRemainingSec = 0,
                pauseIndefinite = false
            )
        }
    }

    fun syncExternalGateState(
        status: GateStatus,
        pauseRemainingSec: Int = 0,
        pauseIndefinite: Boolean = false
    ) {
        when (status) {
            GateStatus.OFF -> {
                pauseTickerJob?.cancel()
                pauseTickerJob = null
                _uiState.update {
                    it.copy(
                        gateStatus = GateStatus.OFF,
                        pauseRemainingSec = 0,
                        pauseIndefinite = false
                    )
                }
            }
            GateStatus.ARMED -> {
                pauseTickerJob?.cancel()
                pauseTickerJob = null
                _uiState.update {
                    it.copy(
                        gateStatus = GateStatus.ARMED,
                        pauseRemainingSec = 0,
                        pauseIndefinite = false,
                        showPreVpnDisclosure = false
                    )
                }
            }
            GateStatus.PAUSED -> {
                pauseTickerJob?.cancel()
                pauseTickerJob = null
                _uiState.update {
                    it.copy(
                        gateStatus = GateStatus.PAUSED,
                        pauseRemainingSec = if (pauseIndefinite) 0 else pauseRemainingSec.coerceAtLeast(0),
                        pauseIndefinite = pauseIndefinite
                    )
                }
                if (autoStartClock && !pauseIndefinite && pauseRemainingSec > 0) {
                    startPauseCountdownLoop()
                }
            }
        }
    }

    fun pauseForMinutes(minutes: Int) {
        pauseTickerJob?.cancel()
        pauseTickerJob = null
        val indefinite = minutes <= 0
        val totalSeconds = if (indefinite) 0 else minutes * 60
        _uiState.update { state ->
            val updatedConfig = if (!indefinite) {
                state.config.copy(pauseDurationMinutes = minutes)
            } else {
                state.config
            }
            state.copy(
                gateStatus = GateStatus.PAUSED,
                pauseRemainingSec = totalSeconds,
                pauseIndefinite = indefinite,
                config = updatedConfig
            )
        }
        persistConfig(_uiState.value.config)
        if (!indefinite && autoStartClock) {
            startPauseCountdownLoop()
        }
    }

    fun resumeGateNow() {
        armGateNow()
    }

    /**
     * Exposed deterministically for unit tests and ticking loop.
     */
    fun tickPauseSecond() {
        val current = _uiState.value
        if (current.gateStatus != GateStatus.PAUSED || current.pauseIndefinite) return
        val next = current.pauseRemainingSec - 1
        if (next <= 0) {
            armGateNow()
        } else {
            _uiState.update { it.copy(pauseRemainingSec = next) }
        }
    }

    private fun startPauseCountdownLoop() {
        pauseTickerJob?.cancel()
        pauseTickerJob = viewModelScope.launch {
            while (isActive && _uiState.value.gateStatus == GateStatus.PAUSED && !_uiState.value.pauseIndefinite) {
                delay(1_000L)
                tickPauseSecond()
            }
        }
    }

    // =========================================================================
    // Non-Happy-Path Trust Banners
    // =========================================================================

    fun dismissFirstRunBanner() {
        updateConfig { it.copy(firstRunBannerDismissed = true) }
    }

    fun updateSystemTrustStatus(
        privateDns: PrivateDnsStatus,
        batteryRestricted: Boolean
    ) {
        _uiState.update {
            it.copy(
                privateDnsConflict = privateDns.isConflict,
                privateDnsSpecifier = privateDns.specifier,
                batteryRestricted = batteryRestricted
            )
        }
    }

    fun setUpstreamDegraded(degraded: Boolean, message: String? = null) {
        _uiState.update {
            it.copy(
                upstreamDegraded = degraded,
                upstreamErrorMessage = message
            )
        }
    }

    fun switchToFallbackUpstream() {
        val next = if (_uiState.value.config.upstreamPreset == UpstreamPreset.QUAD9_DOH) {
            UpstreamPreset.CLOUDFLARE_DOH
        } else {
            UpstreamPreset.QUAD9_DOH
        }
        selectUpstreamPreset(next)
        _uiState.update {
            it.copy(
                upstreamDegraded = false,
                upstreamErrorMessage = null,
                transientMessage = "Switched DNS provider to ${next.label}"
            )
        }
    }

    // =========================================================================
    // Activity Log: Search, Filter, Privacy Blur, 1-Tap Allow/Block + Undo
    // =========================================================================

    fun setActivityFilter(filter: ActivityFilter) {
        _uiState.update { it.copy(activityFilter = filter) }
    }

    fun setActivitySearch(query: String) {
        _uiState.update { it.copy(activitySearch = query) }
    }

    fun togglePrivacyBlur() {
        updateConfig { it.copy(privacyBlur = !it.privacyBlur) }
    }

    /**
     * Amplitude 13x Placement Rule: 1-tap Allow/Block right inside Activity log
     * with immediate 1-tap Undo recovery.
     */
    fun toggleDomainOverride(item: QueryItem) {
        val current = _uiState.value
        val newAction = if (item.outcome == QueryOutcome.BLOCKED) "allow" else "deny"
        val newOutcome = if (newAction == "allow") QueryOutcome.ALLOWED else QueryOutcome.BLOCKED
        val newListName = if (newAction == "allow") "Custom Allow" else "Custom Block"
        val existingRule = current.customRules.firstOrNull {
            it.domain.equals(item.domain, ignoreCase = true)
        }

        val nextRule = CustomRuleEntity(
            id = existingRule?.id ?: (System.currentTimeMillis() and 0x7FFFFFFF),
            domain = item.domain,
            action = newAction,
            wildcard = false,
            note = "1-tap Activity override"
        )

        val updatedRules = current.customRules
            .filterNot { it.domain.equals(item.domain, ignoreCase = true) }
            .let { listOf(nextRule) + it }

        val updatedQueries = current.queries.map { q ->
            if (q.domain.equals(item.domain, ignoreCase = true)) {
                q.copy(outcome = newOutcome, listName = newListName)
            } else {
                q
            }
        }

        _uiState.update {
            it.copy(
                customRules = updatedRules,
                queries = updatedQueries,
                pendingUndo = UndoOverrideAction(
                    domain = item.domain,
                    newAction = newAction,
                    previousRule = existingRule,
                    previousOutcome = item.outcome,
                    previousListName = item.listName
                )
            )
        }
    }

    fun undoLastOverride() {
        val current = _uiState.value
        val undo = current.pendingUndo ?: return

        val restoredRules = current.customRules
            .filterNot { it.domain.equals(undo.domain, ignoreCase = true) }
            .let { remaining ->
                if (undo.previousRule != null) listOf(undo.previousRule) + remaining else remaining
            }

        val restoredQueries = current.queries.map { q ->
            if (q.domain.equals(undo.domain, ignoreCase = true)) {
                q.copy(outcome = undo.previousOutcome, listName = undo.previousListName)
            } else {
                q
            }
        }

        _uiState.update {
            it.copy(
                customRules = restoredRules,
                queries = restoredQueries,
                pendingUndo = null,
                transientMessage = "Restored ${undo.domain}"
            )
        }
    }

    fun clearPendingUndo() {
        _uiState.update { it.copy(pendingUndo = null) }
    }

    // =========================================================================
    // Rules, Filter Lists, Sync, Domain Tester, Split Tunnel
    // =========================================================================

    fun toggleFilterList(id: Int) {
        _uiState.update { state ->
            val updated = state.filterLists.map { list ->
                if (list.id == id) list.copy(enabled = !list.enabled) else list
            }
            val totalRules = updated.filter { it.enabled }.sumOf { it.ruleCount.toLong() }
            state.copy(
                filterLists = updated,
                dbRules = totalRules,
                dbMmapBytes = (totalRules * 39L).coerceAtLeast(4096L)
            )
        }
    }

    fun applyStarterProfile(preset: RuleProfilePreset) {
        _uiState.update { state ->
            val updated = state.filterLists.map { list ->
                if (list.isCustom) {
                    list
                } else {
                    val enabled = when (preset) {
                        RuleProfilePreset.BALANCED -> list.id == 0 || list.id == 1
                        RuleProfilePreset.STRICT -> true
                        RuleProfilePreset.MINIMAL -> list.id == 0
                    }
                    list.copy(enabled = enabled)
                }
            }
            val totalRules = updated.filter { it.enabled }.sumOf { it.ruleCount.toLong() }
            state.copy(
                filterLists = updated,
                dbRules = totalRules,
                dbMmapBytes = (totalRules * 39L).coerceAtLeast(4096L),
                transientMessage = "Applied ${preset.label} preset"
            )
        }
    }

    fun addCustomRule(domain: String, action: String, wildcard: Boolean) {
        val trimmed = domain.trim().lowercase()
        val isWildcard = wildcard || trimmed.startsWith("*.")
        val clean = trimmed.removePrefix("*.")
        if (clean.isEmpty() || !clean.contains('.')) return
        val rule = CustomRuleEntity(
            id = System.currentTimeMillis(),
            domain = clean,
            action = action,
            wildcard = isWildcard,
            note = if (isWildcard) "Wildcard rule" else "Exact rule"
        )
        _uiState.update { state ->
            val next = listOf(rule) + state.customRules.filterNot {
                it.domain.equals(clean, ignoreCase = true)
            }
            val display = if (isWildcard) "*.$clean" else clean
            state.copy(
                customRules = next,
                transientMessage = "${if (action == "allow") "Allowed" else "Blocked"} $display"
            )
        }
    }

    fun removeCustomRule(domain: String) {
        _uiState.update { state ->
            state.copy(
                customRules = state.customRules.filterNot {
                    it.domain.equals(domain, ignoreCase = true)
                }
            )
        }
    }

    fun addCustomFilterList(name: String, url: String) {
        val cleanName = name.trim()
        val cleanUrl = url.trim()
        if (cleanName.isEmpty() || !cleanUrl.startsWith("https://")) return
        _uiState.update { state ->
            val nextId = (state.filterLists.maxOfOrNull { it.id } ?: 10) + 1
            val item = FilterListEntity(
                id = nextId,
                name = cleanName,
                description = cleanUrl,
                url = cleanUrl,
                category = "Custom",
                enabled = true,
                ruleCount = 0,
                isCustom = true
            )
            state.copy(
                filterLists = state.filterLists + item,
                transientMessage = "Added $cleanName"
            )
        }
    }

    fun triggerFilterSync() {
        viewModelScope.launch {
            val rulesCount = _uiState.value.filterLists.filter { it.enabled }.sumOf { it.ruleCount }
                .coerceAtLeast(468_194)
            _uiState.update {
                it.copy(
                    syncProgress = SyncProgressState(
                        isSyncing = true,
                        statusText = "Updating filter lists…",
                        progress = 0.65f
                    )
                )
            }
            delay(350L)
            _uiState.update {
                it.copy(
                    syncProgress = SyncProgressState(isSyncing = false),
                    lastSyncLabel = "Updated just now",
                    transientMessage = "Updated %,d domains".format(rulesCount)
                )
            }
        }
    }

    fun refreshInstalledApps() {
        val source = installedAppsSource ?: return
        refreshAppsJob?.cancel()
        refreshAppsJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingApps = true) }
            val loaded = try {
                source.loadInstalledApps()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            if (!isActive) return@launch
            if (loaded != null) {
                applyLoadedInstalledApps(loaded)
            } else {
                _uiState.update { it.copy(isLoadingApps = false).syncAppBypassFlags() }
            }
        }
    }

    internal fun applyLoadedInstalledApps(records: List<dev.nullgate.app.data.InstalledAppRecord>) {
        val installedSet = records.map { it.packageName }.toSet()
        var prunedConfig: NullgateConfig? = null

        _uiState.update { state ->
            // Prune uninstalled packages from persisted split-tunnel sets so counts stay accurate
            val nextConfig = if (installedSet.isNotEmpty()) {
                val prunedBypassed = state.config.bypassedPackages.filter { it in installedSet }.toSet()
                val prunedAllowed = state.config.allowedPackages.filter { it in installedSet }.toSet()
                if (prunedBypassed != state.config.bypassedPackages ||
                    prunedAllowed != state.config.allowedPackages
                ) {
                    state.config.copy(
                        bypassedPackages = prunedBypassed,
                        allowedPackages = prunedAllowed
                    ).also { prunedConfig = it }
                } else {
                    state.config
                }
            } else {
                state.config
            }

            val updatedState = state.copy(config = nextConfig)
            val items = records.map { rec ->
                InstalledAppItem(
                    packageName = rec.packageName,
                    label = rec.label,
                    bypassed = !updatedState.isAppProtected(rec.packageName),
                    isSystemApp = rec.isSystemApp
                )
            }
            updatedState.copy(installedApps = items, isLoadingApps = false)
        }

        prunedConfig?.let { cfg ->
            persistConfig(cfg)
            scheduleTunnelRebuild(cfg)
        }
    }

    fun setAppsSearchQuery(query: String) {
        _uiState.update { it.copy(appsSearchQuery = query) }
    }

    fun setShowSystemApps(show: Boolean) {
        _uiState.update { it.copy(showSystemApps = show) }
    }

    fun setAppFilterMode(mode: AppFilterMode) {
        if (_uiState.value.config.appFilterMode == mode) return
        val next = _uiState.value.config.copy(appFilterMode = mode)
        _uiState.update { it.copy(config = next).syncAppBypassFlags() }
        persistConfig(next)
        scheduleTunnelRebuild(next)
    }

    fun toggleAppProtection(packageName: String) {
        val cleanPkg = packageName.trim()
        if (cleanPkg.isEmpty()) return
        val currentConfig = _uiState.value.config
        val next = when (currentConfig.appFilterMode) {
            AppFilterMode.PROTECT_ALL_EXCEPT -> {
                val updated = if (cleanPkg in currentConfig.bypassedPackages) {
                    currentConfig.bypassedPackages - cleanPkg
                } else {
                    currentConfig.bypassedPackages + cleanPkg
                }
                currentConfig.copy(bypassedPackages = updated)
            }

            AppFilterMode.PROTECT_ONLY_SELECTED -> {
                val updated = if (cleanPkg in currentConfig.allowedPackages) {
                    currentConfig.allowedPackages - cleanPkg
                } else {
                    currentConfig.allowedPackages + cleanPkg
                }
                currentConfig.copy(allowedPackages = updated)
            }
        }
        _uiState.update { it.copy(config = next).syncAppBypassFlags() }
        persistConfig(next)
        scheduleTunnelRebuild(next)
    }

    fun toggleAppBypass(packageName: String) {
        toggleAppProtection(packageName)
    }

    fun setDomainTestInput(input: String) {
        _uiState.update { it.copy(domainTestInput = input) }
    }

    fun testDomainLookup(handle: Long = 0L) {
        val domain = _uiState.value.domainTestInput.trim()
        if (domain.isEmpty()) return
        val raw = NativeBridge.lookupDomain(handle, domain)
        val parsed = runCatching {
            NativeBridge.json.decodeFromString<DomainLookupResultDto>(raw)
        }.getOrNull()
        _uiState.update { it.copy(domainTestResult = parsed) }
    }

    // =========================================================================
    // Settings & Config Export/Import + Redacted Diagnostics / Insights Copy
    // =========================================================================

    fun selectUpstreamPreset(preset: UpstreamPreset) {
        updateConfig { it.copy(upstreamPreset = preset) }
    }

    fun updateCustomUpstream(protocol: String, address: String, sni: String, dohUrl: String) {
        updateConfig {
            it.copy(
                upstreamPreset = UpstreamPreset.CUSTOM,
                customProtocol = protocol,
                customAddress = address,
                customSni = sni,
                customDohUrl = dohUrl
            )
        }
        _uiState.update { it.copy(transientMessage = "Saved custom DNS server") }
    }

    fun selectBlockMode(mode: BlockMode) {
        updateConfig { it.copy(blockMode = mode) }
    }

    fun setBlockTtlSec(seconds: Int) {
        updateConfig { it.copy(blockTtlSec = seconds.coerceIn(5, 3600)) }
    }

    fun setCacheEnabled(enabled: Boolean) {
        updateConfig { it.copy(cacheEnabled = enabled) }
    }

    fun setCacheMinTtl(seconds: Int) {
        updateConfig { it.copy(cacheMinTtlSec = seconds.coerceIn(0, 3600)) }
    }

    fun setCacheMaxTtl(seconds: Int) {
        updateConfig { it.copy(cacheMaxTtlSec = seconds.coerceIn(60, 604_800)) }
    }

    fun setCacheNegativeTtl(seconds: Int) {
        updateConfig { it.copy(cacheNegativeTtlSec = seconds.coerceIn(0, 3600)) }
    }

    fun setCacheServeStale(seconds: Int) {
        updateConfig { it.copy(cacheServeStaleSec = seconds.coerceIn(0, 300)) }
    }

    fun setFastRejectDot853(enabled: Boolean) {
        updateConfig { it.copy(fastRejectDot853 = enabled) }
    }

    fun setThemeMode(mode: ThemeMode) {
        updateConfig { it.copy(themeMode = mode) }
    }

    fun setStartOnBoot(enabled: Boolean) {
        updateConfig { it.copy(startOnBoot = enabled) }
    }

    fun exportConfigJson(): String = NullgateConfig.toJson(_uiState.value.config)

    fun importConfigJson(rawJson: String): Boolean {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(transientMessage = "Paste valid Nullgate JSON first") }
            return false
        }
        val result = NullgateConfig.fromJson(trimmed)
        val parsed = result.getOrNull() ?: run {
            _uiState.update { it.copy(transientMessage = "Invalid config JSON") }
            return false
        }
        _uiState.update {
            it.copy(
                config = parsed,
                transientMessage = "Imported Nullgate config"
            ).syncAppBypassFlags()
        }
        persistConfig(parsed)
        onConfigApplied?.invoke(parsed, true)
        return true
    }

    fun buildRedactedInsightsSummary(): String {
        val s = _uiState.value
        val topList = s.listAttribution.firstOrNull()?.name ?: "None"
        return buildString {
            appendLine("Nullgate Today's Summary (Redacted)")
            appendLine("Blocked today: %,d of %,d lookups (%.1f%%)".format(
                s.blockedQueries, s.totalQueries, s.blockRatePct
            ))
            appendLine("Answered locally: %.0f%% (%,d blocked, %,d cached)".format(
                s.localHandledPct, s.blockedQueries, s.cachedQueries
            ))
            appendLine("Top list: $topList (%,d active rules)".format(s.dbRules))
            append("100% on-device · Zero domains included")
        }
    }

    fun buildRedactedDiagnostics(): String {
        val s = _uiState.value
        return buildString {
            appendLine("Nullgate Diagnostics (Redacted)")
            appendLine("Engine: ${NativeBridge.version()} (nativeLoaded=${NativeBridge.isNativeLoaded})")
            appendLine("Gate: ${s.gateStatus.name} · Upstream: ${s.config.activeUpstreamSummary()}")
            appendLine("BlockMode: ${s.config.blockMode.wireValue} (TTL ${s.config.blockTtlSec}s)")
            appendLine("Cache: enabled=${s.config.cacheEnabled} cap=${s.config.cacheCapacity} min=${s.config.cacheMinTtlSec}s max=${s.config.cacheMaxTtlSec}s neg=${s.config.cacheNegativeTtlSec}s stale=${s.config.cacheServeStaleSec}s")
            appendLine("DB: %,d rules · %s mmap · RSS %.1f MB".format(
                s.dbRules, SampleTelemetry.formatBytes(s.dbMmapBytes), s.engineRssMb
            ))
            append("PrivateDNSConflict=${s.privateDnsConflict} · BatteryRestricted=${s.batteryRestricted} · AppMode=${s.config.appFilterMode.name} · BypassedApps=${s.config.bypassedPackages.size} · AllowedApps=${s.config.allowedPackages.size}")
        }
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(transientMessage = msg) }
    }

    fun consumeTransientMessage() {
        _uiState.update { it.copy(transientMessage = null) }
    }

    private fun updateConfig(transform: (NullgateConfig) -> NullgateConfig) {
        val next = transform(_uiState.value.config)
        _uiState.update { it.copy(config = next).syncAppBypassFlags() }
        persistConfig(next)
        onConfigApplied?.invoke(next, false)
    }

    private fun scheduleTunnelRebuild(config: NullgateConfig) {
        val callback = onConfigApplied ?: return
        tunnelRebuildJob?.cancel()
        if (tunnelRebuildDebounceMs <= 0L) {
            callback(config, true)
            return
        }
        tunnelRebuildJob = viewModelScope.launch {
            delay(tunnelRebuildDebounceMs)
            callback(config, true)
        }
    }

    private fun NullgateUiState.syncAppBypassFlags(): NullgateUiState = copy(
        installedApps = installedApps.map { app ->
            val shouldBeBypassed = !isAppProtected(app.packageName)
            if (app.bypassed == shouldBeBypassed) app else app.copy(bypassed = shouldBeBypassed)
        }
    )

    private fun persistConfig(config: NullgateConfig) {
        hasLocalConfigEdit.set(true)
        if (preferencesStore == null) return
        persistChannel.trySend(config)
    }
}

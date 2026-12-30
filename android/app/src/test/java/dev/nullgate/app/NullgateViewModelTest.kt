package dev.nullgate.app

import dev.nullgate.app.data.AppFilterMode
import dev.nullgate.app.data.AutoSyncInterval
import dev.nullgate.app.data.BlockMode
import dev.nullgate.app.data.FilterListEntity
import dev.nullgate.app.data.FilterSyncMode
import dev.nullgate.app.data.HourlyRollupEntity
import dev.nullgate.app.data.InstalledAppRecord
import dev.nullgate.app.data.NullgateBackupCodec
import dev.nullgate.app.data.NullgateConfig
import dev.nullgate.app.data.NullgateDatabase
import dev.nullgate.app.data.ParsedNullgateBackup
import dev.nullgate.app.data.QueryLogEntity
import dev.nullgate.app.data.SampleTelemetry
import dev.nullgate.app.data.SuggestedFilterCatalog
import dev.nullgate.app.data.SuggestedListCategory
import dev.nullgate.app.data.ThemeMode
import dev.nullgate.app.data.UpstreamPreset
import dev.nullgate.app.state.ActivityFilter
import dev.nullgate.app.state.GateStatus
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.state.NullgateViewModel
import dev.nullgate.app.state.QueryItem
import dev.nullgate.app.state.QueryOutcome
import dev.nullgate.app.state.SyncStage
import dev.nullgate.app.ui.components.formatDurationCompact
import dev.nullgate.app.ui.components.formatRelativeTimeCompact
import dev.nullgate.app.ui.components.middleEllipsizeDomain
import dev.nullgate.app.ui.screens.parseCustomDnsEndpoint
import dev.nullgate.app.vpn.AnalyticsSnapshotDto
import dev.nullgate.app.vpn.CompileListEntryDto
import dev.nullgate.app.vpn.CompileResultDto
import dev.nullgate.app.vpn.CompileSpecDto
import dev.nullgate.app.vpn.DomainLookupResultDto
import dev.nullgate.app.vpn.HourlyBucketDto
import dev.nullgate.app.vpn.NativeBridge
import dev.nullgate.app.vpn.PrivateDnsStatus
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NullgateViewModelTest {

    @Test
    fun gateStateTransitions_andFirstRunAutoDismiss() {
        val vm = NullgateViewModel(
            initialState = NullgateUiState(
                gateStatus = GateStatus.OFF,
                config = NullgateConfig(firstRunBannerDismissed = false)
            ),
            autoStartClock = false
        )

        assertEquals(GateStatus.OFF, vm.uiState.value.gateStatus)
        assertFalse(vm.uiState.value.config.firstRunBannerDismissed)

        // Pre-VPN disclosure opens before system dialog
        vm.requestArmGate(needsVpnPermission = true)
        assertTrue(vm.uiState.value.showPreVpnDisclosure)

        // Confirming arm transitions to ARMED & auto-dismisses first-run strip
        vm.armGateNow()
        assertEquals(GateStatus.ARMED, vm.uiState.value.gateStatus)
        assertFalse(vm.uiState.value.showPreVpnDisclosure)
        assertTrue(vm.uiState.value.config.firstRunBannerDismissed)

        // Disarming cleanly returns to OFF
        vm.disarmGate()
        assertEquals(GateStatus.OFF, vm.uiState.value.gateStatus)
    }

    @Test
    fun pauseCountdownTicksAndAutoResumes() {
        val vm = NullgateViewModel(
            initialState = NullgateUiState(gateStatus = GateStatus.ARMED),
            autoStartClock = false
        )

        vm.pauseForMinutes(15)
        assertEquals(GateStatus.PAUSED, vm.uiState.value.gateStatus)
        assertEquals("15:00", vm.uiState.value.formattedPauseClock)

        repeat(12) { vm.tickPauseSecond() }
        assertEquals("14:48", vm.uiState.value.formattedPauseClock)

        // Advance to zero -> automatically resumes gate
        repeat(14 * 60 + 48) { vm.tickPauseSecond() }
        assertEquals(GateStatus.ARMED, vm.uiState.value.gateStatus)
        assertEquals(0, vm.uiState.value.pauseRemainingSec)
    }

    @Test
    fun oneTapActivityOverride_andImmediateUndo() {
        val vm = NullgateViewModel(autoStartClock = false)
        val blockedQuery = vm.uiState.value.queries.first { it.outcome == QueryOutcome.BLOCKED }
        val originalRuleCount = vm.uiState.value.customRules.size

        // 1-tap Allow on a blocked domain adds persistent custom rule without mutating history
        vm.toggleDomainOverride(blockedQuery)

        val historicalQuery = vm.uiState.value.queries.first { it.id == blockedQuery.id }
        assertEquals(QueryOutcome.BLOCKED, historicalQuery.outcome)
        assertEquals("allow", vm.uiState.value.activeCustomRuleFor(blockedQuery.domain)?.action)
        val groupedAfterAllow = vm.uiState.value.groupedFilteredQueries.first {
            it.representative.domain == blockedQuery.domain
        }
        assertEquals("allow", groupedAfterAllow.activeOverrideAction)
        assertFalse(groupedAfterAllow.effectiveBlocked)
        assertEquals(originalRuleCount + 1, vm.uiState.value.customRules.size)
        assertNotNull(vm.uiState.value.pendingUndo)

        // Immediate Undo restores exact original state
        vm.undoLastOverride()

        assertNull(vm.uiState.value.activeCustomRuleFor(blockedQuery.domain))
        val groupedRestored = vm.uiState.value.groupedFilteredQueries.first {
            it.representative.domain == blockedQuery.domain
        }
        assertNull(groupedRestored.activeOverrideAction)
        assertTrue(groupedRestored.effectiveBlocked)
        assertEquals(originalRuleCount, vm.uiState.value.customRules.size)
        assertNull(vm.uiState.value.pendingUndo)
    }

    @Test
    fun privacyBlurTogglesAndRedactsDomains() {
        val vm = NullgateViewModel(autoStartClock = false)
        assertFalse(vm.uiState.value.config.privacyBlur)

        vm.togglePrivacyBlur()
        assertTrue(vm.uiState.value.config.privacyBlur)

        val redacted = SampleTelemetry.redactDomain("ads.doubleclick.net")
        assertFalse(redacted.contains("doubleclick"))
        assertTrue(redacted.endsWith(".net"))
        assertTrue(redacted.contains("•"))
    }

    @Test
    fun configJsonRoundTripPreservesAllSettings() {
        val vm = NullgateViewModel(autoStartClock = false)
        vm.selectUpstreamPreset(UpstreamPreset.MULLVAD_DOH)
        vm.selectBlockMode(BlockMode.NODATA_SOA)
        vm.setBlockTtlSec(300)
        vm.setCacheMinTtl(45)
        vm.setCacheMaxTtl(43_200)
        vm.setCacheNegativeTtl(90)
        vm.setCacheServeStale(60)
        vm.setFastRejectDot853(false)
        vm.setThemeMode(ThemeMode.LIGHT)
        vm.setStartOnBoot(true)
        vm.toggleAppBypass("org.thoughtcrime.securesms")

        val exported = vm.exportConfigJson()
        val freshVm = NullgateViewModel(autoStartClock = false)
        assertTrue(freshVm.importConfigJson(exported))

        val restored = freshVm.uiState.value.config
        assertEquals(UpstreamPreset.MULLVAD_DOH, restored.upstreamPreset)
        assertEquals(BlockMode.NODATA_SOA, restored.blockMode)
        assertEquals(300, restored.blockTtlSec)
        assertEquals(45, restored.cacheMinTtlSec)
        assertEquals(43_200, restored.cacheMaxTtlSec)
        assertEquals(90, restored.cacheNegativeTtlSec)
        assertEquals(60, restored.cacheServeStaleSec)
        assertFalse(restored.fastRejectDot853)
        assertEquals(ThemeMode.LIGHT, restored.themeMode)
        assertTrue(restored.startOnBoot)
        assertTrue("org.thoughtcrime.securesms" in restored.bypassedPackages)

        // Malformed JSON fails safely without crashing
        assertFalse(freshVm.importConfigJson("{not-valid-json"))
    }

    @Test
    fun privateDnsConflictAndBatteryRecoverySurfaceCorrectly() {
        val vm = NullgateViewModel(autoStartClock = false)
        vm.updateSystemTrustStatus(
            privateDns = PrivateDnsStatus(
                mode = "hostname",
                specifier = "dns.google",
                isConflict = true
            ),
            batteryRestricted = true
        )

        assertTrue(vm.uiState.value.privateDnsConflict)
        assertEquals("dns.google", vm.uiState.value.privateDnsSpecifier)
        assertTrue(vm.uiState.value.batteryRestricted)
    }

    @Test
    fun upstreamDegradedFallbackSwitchesPreset() {
        val vm = NullgateViewModel(autoStartClock = false)
        vm.selectUpstreamPreset(UpstreamPreset.CLOUDFLARE_DOH)
        vm.setUpstreamDegraded(true, "TLS handshake timeout")
        assertTrue(vm.uiState.value.upstreamDegraded)

        vm.switchToFallbackUpstream()
        assertFalse(vm.uiState.value.upstreamDegraded)
        assertEquals(UpstreamPreset.QUAD9_DOH, vm.uiState.value.config.upstreamPreset)
    }

    @Test
    fun nativeBridgeJvmFallbackNeverCrashes() {
        assertTrue(NativeBridge.version().startsWith("nullgate-core"))

        val specJson = NativeBridge.json.encodeToString(
            CompileSpecDto(
                lists = listOf(CompileListEntryDto(0, "OISD Big", "/nonexistent/oisd.txt"))
            )
        )
        val compileRaw = NativeBridge.compileLists(specJson, "")
        val compileRes = NativeBridge.json.decodeFromString<CompileResultDto>(compileRaw)
        assertTrue(compileRes.ok)
        assertTrue(compileRes.rules > 0)

        val handle = NativeBridge.createEngine("", "{}")
        assertTrue(handle > 0L)

        val analyticsRaw = NativeBridge.drainAnalyticsJson(handle, 64)
        val analytics = NativeBridge.json.decodeFromString<AnalyticsSnapshotDto>(analyticsRaw)
        assertTrue(analytics.dbRules > 0L)

        val lookupRaw = NativeBridge.lookupDomain(handle, "ads.doubleclick.net")
        val lookup = NativeBridge.json.decodeFromString<DomainLookupResultDto>(lookupRaw)
        assertTrue(lookup.blocked)
        assertEquals("OISD Big", lookup.listName)

        NativeBridge.destroyEngine(handle)
    }

    @Test
    fun redactedSummaryAndDiagnosticsLeakZeroDomains() {
        val vm = NullgateViewModel(autoStartClock = false)
        val summary = vm.buildRedactedInsightsSummary()
        val diag = vm.buildRedactedDiagnostics()

        assertTrue(summary.contains("Zero domains included"))
        assertFalse(summary.contains("doubleclick.net"))
        assertFalse(diag.contains("doubleclick.net"))
        assertTrue(diag.contains("Nullgate Diagnostics"))
    }

    @Test
    fun activityAllowedFilterIncludesCachedAndPlainProviderNames() {
        val vm = NullgateViewModel(autoStartClock = false)
        vm.setActivityFilter(ActivityFilter.ALLOWED)
        val allowed = vm.uiState.value.filteredQueries
        assertTrue(allowed.any { it.outcome == QueryOutcome.CACHED })
        assertTrue(allowed.any { it.outcome == QueryOutcome.ALLOWED })
        assertTrue(allowed.none { it.outcome == QueryOutcome.BLOCKED })

        assertEquals("Cloudflare", vm.uiState.value.config.activeProviderName())
        vm.selectUpstreamPreset(UpstreamPreset.QUAD9_DOH)
        assertEquals("Quad9", vm.uiState.value.config.activeProviderName())
    }

    @Test
    fun wildcardCustomRuleCreation_andExactRules() {
        val vm = NullgateViewModel(autoStartClock = false)
        vm.addCustomRule("*.tracker.example.com", action = "deny", wildcard = false)

        val added = vm.uiState.value.customRules.first()
        assertEquals("tracker.example.com", added.domain)
        assertEquals("deny", added.action)
        assertTrue(added.wildcard)

        // Exact rule preserves wildcard = false
        vm.addCustomRule("exact.example.com", action = "allow", wildcard = false)
        val exact = vm.uiState.value.customRules.first()
        assertEquals("exact.example.com", exact.domain)
        assertEquals("allow", exact.action)
        assertFalse(exact.wildcard)
    }

    @Test
    fun customDnsUpstreamAutoDetection_andUpdate() {
        val doh = parseCustomDnsEndpoint("https://dns.example.org/dns-query")
        assertNotNull(doh)
        assertEquals("doh", doh!!.protocol)
        assertEquals("dns.example.org:443", doh.address)
        assertEquals("dns.example.org", doh.sni)
        assertEquals("https://dns.example.org/dns-query", doh.dohUrl)

        val dot = parseCustomDnsEndpoint("dns.quad9.net:853")
        assertNotNull(dot)
        assertEquals("dot", dot!!.protocol)
        assertEquals("dns.quad9.net:853", dot.address)
        assertEquals("dns.quad9.net", dot.sni)
        assertEquals("", dot.dohUrl)

        val dotDefaultPort = parseCustomDnsEndpoint("one.one.one.one")
        assertNotNull(dotDefaultPort)
        assertEquals("one.one.one.one:853", dotDefaultPort!!.address)

        assertNull(parseCustomDnsEndpoint(""))
        assertNull(parseCustomDnsEndpoint("localhost"))
        assertNull(parseCustomDnsEndpoint("https://invalid"))

        val vm = NullgateViewModel(autoStartClock = false)
        vm.updateCustomUpstream(doh.protocol, doh.address, doh.sni, doh.dohUrl)
        assertEquals(UpstreamPreset.CUSTOM, vm.uiState.value.config.upstreamPreset)
        assertEquals("https://dns.example.org/dns-query", vm.uiState.value.config.customDohUrl)
    }

    @Test
    fun honestJsonImportValidationRejectsBlankAndMalformedInput() {
        val vm = NullgateViewModel(autoStartClock = false)
        vm.selectUpstreamPreset(UpstreamPreset.QUAD9_DOH)

        assertFalse(vm.importConfigJson(""))
        assertFalse(vm.importConfigJson("   "))
        assertFalse(vm.importConfigJson("{invalid json"))
        // Original config must remain untouched on failed import
        assertEquals(UpstreamPreset.QUAD9_DOH, vm.uiState.value.config.upstreamPreset)

        val valid = vm.exportConfigJson()
        val otherVm = NullgateViewModel(autoStartClock = false)
        assertTrue(otherVm.importConfigJson(valid))
        assertEquals(UpstreamPreset.QUAD9_DOH, otherVm.uiState.value.config.upstreamPreset)
    }

    @Test
    fun perAppSplitTunnelModesKeepSeparatePackageSetsAndTriggerTunnelRebuild() {
        var rebuildCount = 0
        var lastConfig: NullgateConfig? = null
        val vm = NullgateViewModel(
            onConfigApplied = { cfg, rebuild ->
                lastConfig = cfg
                if (rebuild) rebuildCount++
            },
            autoStartClock = false,
            tunnelRebuildDebounceMs = 0L
        )

        // Default: Protect all except
        assertEquals(AppFilterMode.PROTECT_ALL_EXCEPT, vm.uiState.value.config.appFilterMode)
        assertEquals("All apps protected", vm.uiState.value.appExceptionsSummary())

        // Bypass Signal in All-except mode
        vm.toggleAppProtection("org.thoughtcrime.securesms")
        assertFalse(vm.uiState.value.isAppProtected("org.thoughtcrime.securesms"))
        assertTrue(vm.uiState.value.isAppProtected("com.android.chrome"))
        assertEquals("1 app bypassed", vm.uiState.value.appExceptionsSummary())
        assertEquals(1, rebuildCount)

        // Switch to Only-selected mode: bypassed apps must NOT accidentally become the only protected apps
        vm.setAppFilterMode(AppFilterMode.PROTECT_ONLY_SELECTED)
        assertEquals(AppFilterMode.PROTECT_ONLY_SELECTED, vm.uiState.value.config.appFilterMode)
        assertTrue(vm.uiState.value.config.allowedPackages.isEmpty())
        assertEquals("No apps selected", vm.uiState.value.appExceptionsSummary())
        assertEquals(2, rebuildCount)

        // Turn on Chrome in Only-selected mode
        vm.toggleAppProtection("com.android.chrome")
        assertTrue(vm.uiState.value.isAppProtected("com.android.chrome"))
        assertFalse(vm.uiState.value.isAppProtected("org.thoughtcrime.securesms"))
        assertEquals("1 app protected", vm.uiState.value.appExceptionsSummary())
        assertEquals(3, rebuildCount)
        assertEquals(setOf("com.android.chrome"), lastConfig?.allowedPackages)

        // JSON export/import round-trips appFilterMode, bypassedPackages, and allowedPackages
        val exported = vm.exportConfigJson()
        val restored = NullgateConfig.fromJson(exported).getOrThrow()
        assertEquals(AppFilterMode.PROTECT_ONLY_SELECTED, restored.appFilterMode)
        assertEquals(setOf("org.thoughtcrime.securesms"), restored.bypassedPackages)
        assertEquals(setOf("com.android.chrome"), restored.allowedPackages)
    }

    @Test
    fun appSearchAndSystemAppFilterHideBackgroundServicesByDefault() {
        val vm = NullgateViewModel(
            initialState = NullgateUiState(
                installedApps = listOf(
                    dev.nullgate.app.state.InstalledAppItem("com.android.chrome", "Chrome", bypassed = false),
                    dev.nullgate.app.state.InstalledAppItem("com.bank.mobile", "Acme Bank", bypassed = false),
                    dev.nullgate.app.state.InstalledAppItem(
                        "com.google.android.gms",
                        "Google Play services",
                        bypassed = false,
                        isSystemApp = true
                    )
                )
            ),
            autoStartClock = false
        )

        // Default hides system apps
        val defaultList = vm.uiState.value.filteredInstalledApps()
        assertEquals(2, defaultList.size)
        assertTrue(defaultList.none { it.isSystemApp })

        // Enabling Show system apps reveals background Android services
        vm.setShowSystemApps(true)
        assertEquals(3, vm.uiState.value.filteredInstalledApps().size)

        // Search matches label or packageName case-insensitively
        vm.setAppsSearchQuery("gms")
        val matches = vm.uiState.value.filteredInstalledApps()
        assertEquals(1, matches.size)
        assertEquals("com.google.android.gms", matches.first().packageName)
    }

    @Test
    fun applyLoadedInstalledApps_prunesUninstalledPackagesAndTriggersRebuild() {
        var rebuilds = 0
        val vm = NullgateViewModel(
            initialState = NullgateUiState(
                config = NullgateConfig(
                    appFilterMode = AppFilterMode.PROTECT_ALL_EXCEPT,
                    bypassedPackages = setOf("com.android.chrome", "com.removed.app"),
                    allowedPackages = setOf("com.removed.app", "com.bank.mobile")
                )
            ),
            onConfigApplied = { _, rebuild -> if (rebuild) rebuilds++ },
            autoStartClock = false,
            tunnelRebuildDebounceMs = 0L
        )

        vm.applyLoadedInstalledApps(
            listOf(
                InstalledAppRecord("com.android.chrome", "Chrome", isSystemApp = false),
                InstalledAppRecord("com.bank.mobile", "Acme Bank", isSystemApp = false)
            )
        )

        assertEquals(setOf("com.android.chrome"), vm.uiState.value.config.bypassedPackages)
        assertEquals(setOf("com.bank.mobile"), vm.uiState.value.config.allowedPackages)
        assertEquals("1 app bypassed", vm.uiState.value.appExceptionsSummary())
        assertEquals(1, rebuilds)
        assertFalse(vm.uiState.value.isLoadingApps)
    }

    @Test
    fun freshInstallDefaultsToSingleLightweightListAndCatalogIsValid() {
        assertEquals(1, NullgateDatabase.DEFAULT_FILTER_LISTS.size)
        val starter = NullgateDatabase.DEFAULT_FILTER_LISTS.single()
        assertEquals(SuggestedFilterCatalog.OISD_BIG.id, starter.id)
        assertEquals("OISD Big", starter.name)
        assertTrue(starter.enabled)

        // Every suggested catalog entry must have unique ID < CUSTOM_LIST_MIN_ID and valid HTTPS URL
        val ids = SuggestedFilterCatalog.ALL.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.all { it in 0 until SuggestedFilterCatalog.CUSTOM_LIST_MIN_ID })
        assertTrue(SuggestedFilterCatalog.ALL.all { it.url.startsWith("https://") })
        assertTrue(SuggestedFilterCatalog.byCategory(SuggestedListCategory.SECURITY).isNotEmpty())
        assertTrue(SuggestedFilterCatalog.byCategory(SuggestedListCategory.TELEMETRY).isNotEmpty())
        assertTrue(SuggestedFilterCatalog.byCategory(SuggestedListCategory.CONTENT).isNotEmpty())
    }

    @Test
    fun suggestedCatalogAddRemoveAndCustomDeduplication() {
        val vm = NullgateViewModel(autoStartClock = false)

        // Fresh state starts with only OISD Big
        assertEquals(listOf(0), vm.uiState.value.filterLists.map { it.id })

        // Add Security suggestion -> added & enabled
        vm.addSuggestedFilterList(SuggestedFilterCatalog.HAGEZI_TIF_MEDIUM)
        assertTrue(
            vm.uiState.value.filterLists.any {
                it.id == SuggestedFilterCatalog.HAGEZI_TIF_MEDIUM.id && it.enabled
            }
        )

        // Adding the same suggestion twice is a safe no-op (no duplicate rows)
        val countAfterFirstAdd = vm.uiState.value.filterLists.size
        vm.addSuggestedFilterList(SuggestedFilterCatalog.HAGEZI_TIF_MEDIUM)
        assertEquals(countAfterFirstAdd, vm.uiState.value.filterLists.size)

        // Add custom URL -> gets non-colliding ID >= 100 and deduplicates normalized URL
        vm.addCustomFilterList("My List", "https://example.org/custom-hosts.txt")
        val custom = vm.uiState.value.filterLists.first { it.isCustom }
        assertTrue(custom.id >= SuggestedFilterCatalog.CUSTOM_LIST_MIN_ID)
        val sizeWithCustom = vm.uiState.value.filterLists.size
        vm.addCustomFilterList("Duplicate", "https://EXAMPLE.ORG/custom-hosts.txt/")
        assertEquals(sizeWithCustom, vm.uiState.value.filterLists.size)

        // Removing every list leaves clean 0-list state with 0 estimated rules
        vm.uiState.value.filterLists.map { it.id }.forEach { vm.removeFilterList(it) }
        assertTrue(vm.uiState.value.filterLists.isEmpty())
        assertEquals(0L, vm.uiState.value.dbRules)
    }

    @Test
    fun syncProgressLifecycle_reportsDownloadCompileReloadAndCompletion() {
        val requestedModes = mutableListOf<FilterSyncMode>()
        val vm = NullgateViewModel(
            onSyncRequested = { requestedModes += it },
            autoStartClock = false
        )

        // Adding a suggested list immediately enters optimistic DOWNLOADING state
        vm.addSuggestedFilterList(SuggestedFilterCatalog.HAGEZI_TIF_MEDIUM)
        assertTrue(vm.uiState.value.syncProgress.isSyncing)
        assertEquals(SyncStage.DOWNLOADING, vm.uiState.value.syncProgress.stage)
        assertEquals(SuggestedFilterCatalog.HAGEZI_TIF_MEDIUM.id, vm.uiState.value.syncProgress.activeListId)
        assertTrue(SuggestedFilterCatalog.HAGEZI_TIF_MEDIUM.id in vm.uiState.value.syncProgress.pendingListIds)

        // WorkManager ENQUEUED/PREPARING preserves optimistic state without flicker
        vm.onWorkSyncStateChanged(isSyncing = true, stage = SyncStage.PREPARING)
        assertEquals(SuggestedFilterCatalog.HAGEZI_TIF_MEDIUM.id, vm.uiState.value.syncProgress.activeListId)

        // WorkManager reports live download progress (list 2 of 3)
        vm.onWorkSyncStateChanged(
            isSyncing = true,
            stage = SyncStage.DOWNLOADING,
            activeListId = 12,
            activeListName = "HaGeZi Threat Intelligence",
            completedLists = 1,
            totalLists = 3
        )
        assertEquals("Downloading HaGeZi Threat Intelligence", vm.uiState.value.syncProgress.statusText)
        assertEquals("2 of 3", vm.uiState.value.syncProgress.detailText)
        assertNotNull(vm.uiState.value.syncProgress.progress)
        assertTrue(vm.uiState.value.syncProgress.progress!! in 0.35f..0.50f)

        // WorkManager reports native Rust compilation phase
        vm.onWorkSyncStateChanged(
            isSyncing = true,
            stage = SyncStage.COMPILING,
            completedLists = 3,
            totalLists = 3
        )
        assertEquals(SyncStage.COMPILING, vm.uiState.value.syncProgress.stage)
        assertEquals("Building rule index", vm.uiState.value.syncProgress.statusText)
        assertEquals(0.90f, vm.uiState.value.syncProgress.progress)

        // WorkManager reports live :vpn reload phase
        vm.onWorkSyncStateChanged(
            isSyncing = true,
            stage = SyncStage.RELOADING,
            completedLists = 3,
            totalLists = 3
        )
        assertEquals(SyncStage.RELOADING, vm.uiState.value.syncProgress.stage)
        assertEquals(0.96f, vm.uiState.value.syncProgress.progress)

        // Completion clears loading state and updates rules count
        vm.onWorkSyncStateChanged(
            isSyncing = false,
            succeeded = true,
            compiledRules = 460_175,
            compiledBytes = 19_500_000L,
            notifyCompletion = true
        )
        assertFalse(vm.uiState.value.syncProgress.isSyncing)
        assertEquals(460_175L, vm.uiState.value.dbRules)
        assertEquals("Updated just now", vm.uiState.value.lastSyncLabel)
        assertEquals("Updated 460,175 domains", vm.uiState.value.transientMessage)

        // Stale WorkInfo replay (notifyCompletion = false) does not re-emit toast
        vm.consumeTransientMessage()
        vm.onWorkSyncStateChanged(
            isSyncing = false,
            succeeded = true,
            compiledRules = 460_175,
            compiledBytes = 19_500_000L,
            notifyCompletion = false
        )
        assertNull(vm.uiState.value.transientMessage)

        // Manual refresh triggers full refresh callback and sets downloading state immediately
        vm.triggerFilterSync()
        assertEquals(listOf(FilterSyncMode.FULL_REFRESH), requestedModes)
        assertTrue(vm.uiState.value.syncProgress.isSyncing)
    }

    @Test
    fun chronologicalHourly24h_mapsUtcClockBucketsToCurrentHourSlotNow() {
        // 2026-04-06 15:48:00 UTC (21:18 IST) -> epochHour = 493_191, utcHour = 15
        val epochHour = 493_191L
        val nowMs = epochHour * 3_600_000L + 48L * 60_000L
        val liveHourly = listOf(
            HourlyBucketDto(hour = 15, blocked = 12, cached = 8, allowed = 5), // current UTC hour -> slot 23 (Now)
            HourlyBucketDto(hour = 14, blocked = 4, cached = 6, allowed = 2)   // 1h ago -> slot 22
        )
        val persistedRollups = listOf(
            HourlyRollupEntity(hourEpoch = epochHour - 23L, blockedCount = 3, cachedCount = 1, allowedCount = 2)
        )

        val points = NullgateViewModel.buildChronologicalHourly24h(liveHourly, persistedRollups, nowMs)
        assertEquals(24, points.size)
        assertEquals(12L, points[23].blocked)
        assertEquals(8L, points[23].cached)
        assertEquals(5L, points[23].allowed)
        assertEquals(4L, points[22].blocked)
        assertEquals(3L, points[0].blocked)
        assertEquals(0L, points[15].total) // Must NOT stay stuck at UTC clock index 15
    }

    @Test
    fun groupedFilteredQueries_collapsesBurstLookupsAndMiddleEllipsizesHostnames() {
        val baseMs = 1_775_000_000_000L
        val longHost = "f2d90c993c34e6f71be01a26c89d.safeframe.googlesyndication.com"
        val vm = NullgateViewModel(
            initialState = NullgateUiState(
                queries = listOf(
                    QueryItem(3L, longHost, "HTTPS", QueryOutcome.BLOCKED, "OISD Big", 40L, "12:00:02", baseMs + 2_000L),
                    QueryItem(2L, longHost, "AAAA", QueryOutcome.BLOCKED, "OISD Big", 38L, "12:00:01", baseMs + 1_000L),
                    QueryItem(1L, longHost, "A", QueryOutcome.BLOCKED, "OISD Big", 42L, "12:00:00", baseMs)
                ),
                customRules = emptyList()
            ),
            autoStartClock = false
        )

        val grouped = vm.uiState.value.groupedFilteredQueries
        assertEquals(1, grouped.size)
        assertEquals(3, grouped.single().count)
        assertEquals(listOf("HTTPS", "AAAA", "A"), grouped.single().qtypes)

        val shortened = middleEllipsizeDomain(longHost, maxChars = 34)
        assertTrue(shortened.length <= 34)
        assertTrue(shortened.contains("…"))
        assertTrue(shortened.endsWith("googlesyndication.com"))
    }

    @Test
    fun removeFilterListUndoAndBatteryBannerSnooze() {
        val vm = NullgateViewModel(
            initialState = NullgateUiState(batteryRestricted = true),
            autoStartClock = false
        )
        assertTrue(vm.uiState.value.isBatteryBannerVisible)
        vm.dismissBatteryBanner()
        assertFalse(vm.uiState.value.isBatteryBannerVisible)

        val oisd = vm.uiState.value.filterLists.single()
        vm.removeFilterList(oisd.id)
        assertTrue(vm.uiState.value.filterLists.isEmpty())
        assertEquals(oisd.id, vm.uiState.value.pendingUndoRemovedList?.id)

        vm.undoRemoveFilterList()
        assertEquals(listOf(oisd.id), vm.uiState.value.filterLists.map { it.id })
        assertNull(vm.uiState.value.pendingUndoRemovedList)
    }

    @Test
    fun partialDownloadFailureAndCustomRuleLookupLabelAreHonest() {
        val vm = NullgateViewModel(autoStartClock = false)
        vm.onWorkSyncStateChanged(
            isSyncing = false,
            succeeded = true,
            compiledRules = 0,
            downloadFailures = 1,
            failedListName = "OISD Big",
            notifyCompletion = true
        )
        assertEquals("Couldn't download OISD Big", vm.uiState.value.syncProgress.lastError)
        assertTrue(vm.uiState.value.transientMessage!!.contains("Couldn't download OISD Big"))

        vm.addCustomRule("ads.custom.test", action = "deny", wildcard = false)
        vm.setDomainTestInput("ads.custom.test")
        vm.testDomainLookup()
        val res = vm.uiState.value.domainTestResult
        assertNotNull(res)
        assertTrue(res!!.blocked)
        assertEquals("custom rule", res.listName)
    }

    @Test
    fun clearActivityLogPauseLoggingCaptivePortalAndPerListFailedIds() {
        val vm = NullgateViewModel(autoStartClock = false)
        assertTrue(vm.uiState.value.queries.isNotEmpty())
        assertTrue(vm.uiState.value.config.activityLoggingEnabled)

        // Pause activity logging and verify JSON round-trip preserves it
        vm.setActivityLoggingEnabled(false)
        assertFalse(vm.uiState.value.config.activityLoggingEnabled)
        val restored = NullgateConfig.fromJson(vm.exportConfigJson()).getOrThrow()
        assertFalse(restored.activityLoggingEnabled)

        // Clear activity log empties queries and top blocked domains immediately without a redundant toast
        vm.clearActivityLog()
        assertTrue(vm.uiState.value.queries.isEmpty())
        assertTrue(vm.uiState.value.topBlockedDomains.isEmpty())
        assertNull(vm.uiState.value.transientMessage)

        // Captive portal status surfaces via updateSystemTrustStatus
        vm.updateSystemTrustStatus(
            privateDns = PrivateDnsStatus(mode = "off", specifier = null, isConflict = false),
            batteryRestricted = false,
            captivePortal = true
        )
        assertTrue(vm.uiState.value.captivePortalDetected)

        // Per-list failedListIds track failing list IDs and clear on full success
        vm.onWorkSyncStateChanged(
            isSyncing = false,
            succeeded = true,
            compiledRules = 219_794,
            downloadFailures = 1,
            failedListName = "HaGeZi Threat Intelligence",
            failedListIds = setOf(12),
            notifyCompletion = true
        )
        assertEquals(setOf(12), vm.uiState.value.syncProgress.failedListIds)

        vm.onWorkSyncStateChanged(
            isSyncing = false,
            succeeded = true,
            compiledRules = 399_000,
            downloadFailures = 0,
            failedListIds = emptySet(),
            notifyCompletion = true
        )
        assertTrue(vm.uiState.value.syncProgress.failedListIds.isEmpty())
    }

    @Test
    fun autoSyncScheduleAndWifiConstraint_persistRoundTripAndNotifyScheduler() {
        val scheduledEvents = mutableListOf<Pair<AutoSyncInterval, Boolean>>()
        val vm = NullgateViewModel(
            onSyncScheduleChanged = { interval, wifiOnly ->
                scheduledEvents += interval to wifiOnly
            },
            autoStartClock = false
        )

        // Defaults match existing Wi-Fi-only daily schedule
        assertEquals(AutoSyncInterval.DAILY, vm.uiState.value.config.autoSyncInterval)
        assertTrue(vm.uiState.value.config.autoSyncWifiOnly)

        // Changing interval and Wi-Fi constraint updates state and notifies WorkManager scheduler
        vm.setAutoSyncInterval(AutoSyncInterval.THREE_DAYS)
        vm.setAutoSyncWifiOnly(false)
        assertEquals(AutoSyncInterval.THREE_DAYS, vm.uiState.value.config.autoSyncInterval)
        assertFalse(vm.uiState.value.config.autoSyncWifiOnly)
        assertEquals(
            listOf(
                AutoSyncInterval.THREE_DAYS to true,
                AutoSyncInterval.THREE_DAYS to false
            ),
            scheduledEvents
        )
        assertTrue(vm.buildRedactedDiagnostics().contains("AutoSync=THREE_DAYS(wifiOnly=false)"))

        // JSON export/import preserves schedule and reschedules on destination VM
        val exported = vm.exportConfigJson()
        val importedEvents = mutableListOf<Pair<AutoSyncInterval, Boolean>>()
        val freshVm = NullgateViewModel(
            onSyncScheduleChanged = { interval, wifiOnly ->
                importedEvents += interval to wifiOnly
            },
            autoStartClock = false
        )
        assertTrue(freshVm.importConfigJson(exported))
        assertEquals(AutoSyncInterval.THREE_DAYS, freshVm.uiState.value.config.autoSyncInterval)
        assertFalse(freshVm.uiState.value.config.autoSyncWifiOnly)
        assertEquals(listOf(AutoSyncInterval.THREE_DAYS to false), importedEvents)

        // Legacy JSON missing autoSync keys safely defaults to DAILY + Wi-Fi only
        val legacy = NullgateConfig.fromJson("""{"schemaVersion":1,"upstreamPreset":"QUAD9_DOH"}""").getOrThrow()
        assertEquals(AutoSyncInterval.DAILY, legacy.autoSyncInterval)
        assertTrue(legacy.autoSyncWifiOnly)
    }

    @Test
    fun parallelDownloadProgress_formatsActiveCountAndLiveBytes() {
        val vm = NullgateViewModel(autoStartClock = false)

        // Single list with live downloaded bytes
        vm.onWorkSyncStateChanged(
            isSyncing = true,
            stage = SyncStage.DOWNLOADING,
            activeListId = 0,
            activeListIds = setOf(0),
            activeListName = "OISD Big",
            activeDownloadsCount = 1,
            downloadedBytes = 1_572_864L, // 1.5 MB
            completedLists = 0,
            totalLists = 1
        )
        assertEquals("Downloading OISD Big", vm.uiState.value.syncProgress.statusText)
        assertEquals("1.5 MB", vm.uiState.value.syncProgress.detailText)
        assertEquals(setOf(0), vm.uiState.value.syncProgress.activeListIds)

        // Parallel downloads (2 active of 3 total, 1 completed) with cumulative bytes
        vm.onWorkSyncStateChanged(
            isSyncing = true,
            stage = SyncStage.DOWNLOADING,
            activeListId = 1,
            activeListIds = setOf(1, 12),
            activeListName = "StevenBlack",
            activeDownloadsCount = 2,
            downloadedBytes = 3_984_588L, // 3.8 MB
            completedLists = 1,
            totalLists = 3
        )
        assertEquals("Downloading 2 lists", vm.uiState.value.syncProgress.statusText)
        assertEquals("3.8 MB", vm.uiState.value.syncProgress.detailText)
        assertEquals(setOf(1, 12), vm.uiState.value.syncProgress.activeListIds)
        assertEquals(2, vm.uiState.value.syncProgress.activeDownloadsCount)
        assertEquals(3_984_588L, vm.uiState.value.syncProgress.downloadedBytes)

        // Transitioning to compiling clears active list IDs cleanly
        vm.onWorkSyncStateChanged(
            isSyncing = true,
            stage = SyncStage.COMPILING,
            completedLists = 3,
            totalLists = 3
        )
        assertTrue(vm.uiState.value.syncProgress.activeListIds.isEmpty())
        assertEquals(0, vm.uiState.value.syncProgress.activeDownloadsCount)
    }

    @Test
    fun fullBackupBundleRoundTrip_restoresSettingsListsAndCustomRules() {
        val sourceVm = NullgateViewModel(
            initialState = NullgateUiState(
                customRules = emptyList(),
                filterLists = NullgateDatabase.DEFAULT_FILTER_LISTS
            ),
            autoStartClock = false
        )
        sourceVm.selectUpstreamPreset(UpstreamPreset.QUAD9_DOH)
        sourceVm.selectBlockMode(BlockMode.NXDOMAIN)
        sourceVm.setStartOnBoot(true)
        sourceVm.setAutoSyncInterval(AutoSyncInterval.WEEKLY)
        sourceVm.setAutoSyncWifiOnly(false)
        sourceVm.toggleAppProtection("org.thoughtcrime.securesms")
        sourceVm.addSuggestedFilterList(SuggestedFilterCatalog.HAGEZI_TIF_MEDIUM)
        sourceVm.addCustomFilterList("Work List", "https://lists.example.org/work.txt")
        sourceVm.toggleFilterList(SuggestedFilterCatalog.OISD_BIG.id) // disable OISD Big
        sourceVm.addCustomRule("api.partner.example", action = "allow", wildcard = false)
        sourceVm.addCustomRule("*.ads.example", action = "deny", wildcard = true)

        val backupJson = sourceVm.exportFullBackupJson()
        assertTrue(backupJson.contains("\"nullgate-backup\""))
        assertFalse(backupJson.contains("doubleclick.net")) // query history is never exported

        var rebuilds = 0
        val scheduledEvents = mutableListOf<Pair<AutoSyncInterval, Boolean>>()
        val targetVm = NullgateViewModel(
            initialState = NullgateUiState(
                customRules = emptyList(),
                filterLists = NullgateDatabase.DEFAULT_FILTER_LISTS
            ),
            onConfigApplied = { _, rebuild -> if (rebuild) rebuilds++ },
            onSyncScheduleChanged = { interval, wifiOnly -> scheduledEvents += interval to wifiOnly },
            autoStartClock = false
        )

        assertTrue(targetVm.importBackupJson(backupJson))
        assertEquals(1, rebuilds)
        assertEquals(listOf(AutoSyncInterval.WEEKLY to false), scheduledEvents)

        val state = targetVm.uiState.value
        assertEquals(UpstreamPreset.QUAD9_DOH, state.config.upstreamPreset)
        assertEquals(BlockMode.NXDOMAIN, state.config.blockMode)
        assertTrue(state.config.startOnBoot)
        assertEquals(AutoSyncInterval.WEEKLY, state.config.autoSyncInterval)
        assertFalse(state.config.autoSyncWifiOnly)
        assertTrue("org.thoughtcrime.securesms" in state.config.bypassedPackages)

        assertEquals(3, state.filterLists.size)
        assertFalse(state.filterLists.first { it.id == SuggestedFilterCatalog.OISD_BIG.id }.enabled)
        assertTrue(state.filterLists.first { it.id == SuggestedFilterCatalog.HAGEZI_TIF_MEDIUM.id }.enabled)
        val restoredCustom = state.filterLists.first { it.isCustom }
        assertEquals("Work List", restoredCustom.name)
        assertEquals("https://lists.example.org/work.txt", restoredCustom.url)

        assertEquals(2, state.customRules.size)
        assertTrue(state.customRules.any { it.domain == "api.partner.example" && it.action == "allow" && !it.wildcard })
        assertTrue(state.customRules.any { it.domain == "ads.example" && it.action == "deny" && it.wildcard })
        assertEquals("Restored settings, 3 lists, and 2 rules", state.transientMessage)

        val filename = targetVm.suggestedBackupFilename(1_735_689_600_000L) // 2025-01-01 UTC
        assertTrue(filename.startsWith("nullgate-backup-"))
        assertTrue(filename.endsWith(".json"))
    }

    @Test
    fun backupDecoder_handlesLegacyConfigSanitizesUrlsAndRejectsUnrelatedJson() {
        val vm = NullgateViewModel(autoStartClock = false)
        vm.addSuggestedFilterList(SuggestedFilterCatalog.HAGEZI_TIF_MEDIUM)
        val originalLists = vm.uiState.value.filterLists
        val originalRules = vm.uiState.value.customRules

        // Legacy raw NullgateConfig JSON preserves existing lists & rules
        val legacyJson = NullgateConfig.toJson(NullgateConfig(upstreamPreset = UpstreamPreset.ADGUARD_DOH))
        assertTrue(NullgateBackupCodec.decode(legacyJson).getOrThrow() is ParsedNullgateBackup.LegacyConfigOnly)
        assertTrue(vm.importBackupJson(legacyJson))
        assertEquals(UpstreamPreset.ADGUARD_DOH, vm.uiState.value.config.upstreamPreset)
        assertEquals(originalLists, vm.uiState.value.filterLists)
        assertEquals(originalRules, vm.uiState.value.customRules)

        // Sanitizes unsafe URLs, duplicates, invalid rule actions, and out-of-range TTLs
        val dirtyBundle = """
            {
              "format": "nullgate-backup",
              "bundleVersion": 1,
              "config": { "blockTtlSec": 999999, "pauseDurationMinutes": 9999 },
              "filterLists": [
                { "id": 100, "name": "Insecure", "url": "http://insecure.example/hosts.txt", "enabled": true, "isCustom": true },
                { "id": 101, "name": "FileUri", "url": "file:///etc/hosts", "enabled": true, "isCustom": true },
                { "id": 999, "name": "OISD Copy", "url": "https://big.oisd.nl/domainswild/", "enabled": true, "isCustom": true },
                { "id": 102, "name": "Dup OISD", "url": "https://BIG.OISD.NL/domainswild", "enabled": false, "isCustom": true }
              ],
              "customRules": [
                { "domain": "*.TRACKER.Example.com", "action": "DENY", "wildcard": false },
                { "domain": "tracker.example.com", "action": "allow", "wildcard": false },
                { "domain": "bad.example", "action": "drop", "wildcard": false },
                { "domain": "localhost", "action": "deny", "wildcard": false }
              ]
            }
        """.trimIndent()
        val parsed = NullgateBackupCodec.decode(dirtyBundle).getOrThrow() as ParsedNullgateBackup.FullBundle
        assertEquals(3600, parsed.config.blockTtlSec)
        assertEquals(480, parsed.config.pauseDurationMinutes)
        assertEquals(1, parsed.filterLists.size)
        assertEquals(SuggestedFilterCatalog.OISD_BIG.id, parsed.filterLists.single().id)
        assertFalse(parsed.filterLists.single().isCustom)
        assertEquals(1, parsed.customRules.size)
        assertEquals("tracker.example.com", parsed.customRules.single().domain)
        assertEquals("deny", parsed.customRules.single().action)
        assertTrue(parsed.customRules.single().wildcard)

        // Unrelated JSON objects & arrays are rejected without modifying current config
        assertTrue(NullgateBackupCodec.decode("""{"hello": "world"}""").isFailure)
        assertTrue(NullgateBackupCodec.decode("{}").isFailure)
        assertTrue(NullgateBackupCodec.decode("[]").isFailure)
        assertFalse(vm.importBackupJson("""{"hello": "world"}"""))
        assertEquals(UpstreamPreset.ADGUARD_DOH, vm.uiState.value.config.upstreamPreset)
    }

    @Test
    fun suggestedCatalogDeduplicatesByNormalizedNameForMigratedLists() {
        val migratedUltimate = FilterListEntity(
            id = 2,
            name = "HaGeZi Ultimate",
            description = "Legacy mirror",
            url = "https://cdn.jsdelivr.net/gh/hagezi/dns-blocklists@latest/domains/ultimate.txt",
            category = "Ads",
            enabled = false,
            ruleCount = 0
        )
        assertTrue(
            SuggestedFilterCatalog.isInList(
                SuggestedFilterCatalog.HAGEZI_ULTIMATE,
                listOf(migratedUltimate)
            )
        )

        val vm = NullgateViewModel(
            initialState = NullgateUiState(filterLists = listOf(migratedUltimate)),
            autoStartClock = false
        )
        vm.addSuggestedFilterList(SuggestedFilterCatalog.HAGEZI_ULTIMATE)
        assertEquals(1, vm.uiState.value.filterLists.size)
        assertTrue(vm.uiState.value.filterLists.single().enabled)
    }

    @Test
    fun chronologicalHourly24h_fallsBackToRecentQueryLogsWhenRollupsAreEmpty() {
        val epochHour = 493_191L
        val nowMs = epochHour * 3_600_000L + 30L * 60_000L
        val logs = listOf(
            QueryLogEntity(1L, nowMs - 60_000L, "ads.example.com", "A", "blocked", 0, "OISD Big", 50L),
            QueryLogEntity(2L, nowMs - 120_000L, "api.example.com", "A", "allowed", -1, "Cloudflare", 12_000L),
            QueryLogEntity(3L, nowMs - 3_700_000L, "cdn.example.com", "AAAA", "cached", -1, "Cache", 25L)
        )

        val points = NullgateViewModel.buildChronologicalHourly24h(
            liveHourly = emptyList(),
            rollups = emptyList(),
            nowMs = nowMs,
            recentLogs = logs
        )
        assertEquals(24, points.size)
        assertEquals(1L, points[23].blocked)
        assertEquals(1L, points[23].allowed)
        assertEquals(1L, points[22].cached)
    }

    @Test
    fun compactFormattingHelpers_formatDurationAndRelativeTimeConsistently() {
        assertEquals("0s", formatDurationCompact(0))
        assertEquals("30s", formatDurationCompact(30))
        assertEquals("1m", formatDurationCompact(60))
        assertEquals("2m", formatDurationCompact(120))
        assertEquals("90s", formatDurationCompact(90))
        assertEquals("1h", formatDurationCompact(3_600))
        assertEquals("24h", formatDurationCompact(86_400))

        val now = 1_775_000_000_000L
        assertEquals("Just now", formatRelativeTimeCompact(now - 20_000L, nowMs = now))
        assertEquals("5m ago", formatRelativeTimeCompact(now - 5L * 60_000L, nowMs = now))
        assertEquals("3h ago", formatRelativeTimeCompact(now - 3L * 3_600_000L, nowMs = now))
        assertEquals("2d ago", formatRelativeTimeCompact(now - 2L * 86_400_000L, nowMs = now))
    }

    @Test
    fun concurrentDownloads_omitContradictoryOneOfNStepLabel() {
        val vm = NullgateViewModel(autoStartClock = false)
        vm.onWorkSyncStateChanged(
            isSyncing = true,
            stage = SyncStage.DOWNLOADING,
            activeListId = 1,
            activeListIds = setOf(1, 2),
            activeDownloadsCount = 2,
            completedLists = 0,
            totalLists = 2,
            downloadedBytes = 0L
        )
        assertEquals("Downloading 2 lists", vm.uiState.value.syncProgress.statusText)
        assertEquals("", vm.uiState.value.syncProgress.detailText)

        vm.onWorkSyncStateChanged(
            isSyncing = true,
            stage = SyncStage.DOWNLOADING,
            activeListId = 2,
            activeListIds = setOf(2, 3),
            activeDownloadsCount = 2,
            completedLists = 1,
            totalLists = 3,
            downloadedBytes = 0L
        )
        assertEquals("1 of 3 done", vm.uiState.value.syncProgress.detailText)
    }
}

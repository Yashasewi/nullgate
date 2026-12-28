package dev.nullgate.app

import dev.nullgate.app.data.BlockMode
import dev.nullgate.app.data.NullgateConfig
import dev.nullgate.app.data.SampleTelemetry
import dev.nullgate.app.data.ThemeMode
import dev.nullgate.app.data.UpstreamPreset
import dev.nullgate.app.state.ActivityFilter
import dev.nullgate.app.state.GateStatus
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.state.NullgateViewModel
import dev.nullgate.app.state.QueryOutcome
import dev.nullgate.app.state.RuleProfilePreset
import dev.nullgate.app.ui.screens.parseCustomDnsEndpoint
import dev.nullgate.app.vpn.AnalyticsSnapshotDto
import dev.nullgate.app.vpn.CompileListEntryDto
import dev.nullgate.app.vpn.CompileResultDto
import dev.nullgate.app.vpn.CompileSpecDto
import dev.nullgate.app.vpn.DomainLookupResultDto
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

        // 1-tap Allow on a blocked domain
        vm.toggleDomainOverride(blockedQuery)

        val updatedQuery = vm.uiState.value.queries.first { it.id == blockedQuery.id }
        assertEquals(QueryOutcome.ALLOWED, updatedQuery.outcome)
        assertEquals("Custom Allow", updatedQuery.listName)
        assertEquals(originalRuleCount + 1, vm.uiState.value.customRules.size)
        assertNotNull(vm.uiState.value.pendingUndo)

        // Immediate Undo restores exact original state
        vm.undoLastOverride()

        val restoredQuery = vm.uiState.value.queries.first { it.id == blockedQuery.id }
        assertEquals(QueryOutcome.BLOCKED, restoredQuery.outcome)
        assertEquals(blockedQuery.listName, restoredQuery.listName)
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
    fun wildcardCustomRuleCreation_andMonotonicPresets() {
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

        // Monotonic preset order: Light -> Standard -> Strict
        assertEquals(
            listOf("Light", "Standard", "Strict"),
            RuleProfilePreset.entries.map { it.label }
        )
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
}

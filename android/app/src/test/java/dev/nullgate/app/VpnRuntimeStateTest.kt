package dev.nullgate.app

import dev.nullgate.app.state.GateStatus
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.state.NullgateViewModel
import dev.nullgate.app.vpn.NullgateVpnService
import dev.nullgate.app.vpn.VpnRuntimeSnapshot
import dev.nullgate.app.vpn.resolveHonestGateStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VpnRuntimeStateTest {

    @Test
    fun freshInstallWithoutVpnConsentResolvesToOff() {
        val resolved = resolveHonestGateStatus(
            vpnPermissionGranted = false,
            hasActiveVpnTransport = false,
            snapshot = VpnRuntimeSnapshot(),
            nowMs = 1_000_000L,
            uptimeMs = 500_000L
        )
        assertEquals(GateStatus.OFF, resolved.status)
    }

    @Test
    fun revokedConsentAlwaysResolvesToOffEvenWithStaleArmedSnapshot() {
        val resolved = resolveHonestGateStatus(
            vpnPermissionGranted = false,
            hasActiveVpnTransport = true,
            snapshot = VpnRuntimeSnapshot(
                state = NullgateVpnService.STATE_ARMED,
                pauseUntilMs = 0L,
                updatedAtMs = 999_000L
            ),
            nowMs = 1_000_000L,
            uptimeMs = 500_000L
        )
        assertEquals(GateStatus.OFF, resolved.status)
    }

    @Test
    fun armedSnapshotRequiresLiveVpnTransport() {
        val dead = resolveHonestGateStatus(
            vpnPermissionGranted = true,
            hasActiveVpnTransport = false,
            snapshot = VpnRuntimeSnapshot(
                state = NullgateVpnService.STATE_ARMED,
                updatedAtMs = 990_000L
            ),
            nowMs = 1_000_000L,
            uptimeMs = 500_000L
        )
        assertEquals(GateStatus.OFF, dead.status)

        val live = resolveHonestGateStatus(
            vpnPermissionGranted = true,
            hasActiveVpnTransport = true,
            snapshot = VpnRuntimeSnapshot(
                state = NullgateVpnService.STATE_ARMED,
                updatedAtMs = 990_000L
            ),
            nowMs = 1_000_000L,
            uptimeMs = 500_000L
        )
        assertEquals(GateStatus.ARMED, live.status)
    }

    @Test
    fun inBootPauseRestoresCountdownAndStalePreBootPauseResetsToOff() {
        val timedPause = resolveHonestGateStatus(
            vpnPermissionGranted = true,
            hasActiveVpnTransport = false,
            snapshot = VpnRuntimeSnapshot(
                state = NullgateVpnService.STATE_PAUSED,
                pauseUntilMs = 1_300_000L,
                updatedAtMs = 900_000L
            ),
            nowMs = 1_000_000L,
            uptimeMs = 500_000L
        )
        assertEquals(GateStatus.PAUSED, timedPause.status)
        assertEquals(300, timedPause.pauseRemainingSec)
        assertFalse(timedPause.pauseIndefinite)

        val indefiniteThisBoot = resolveHonestGateStatus(
            vpnPermissionGranted = true,
            hasActiveVpnTransport = false,
            snapshot = VpnRuntimeSnapshot(
                state = NullgateVpnService.STATE_PAUSED,
                pauseUntilMs = 0L,
                updatedAtMs = 900_000L
            ),
            nowMs = 1_000_000L,
            uptimeMs = 500_000L
        )
        assertEquals(GateStatus.PAUSED, indefiniteThisBoot.status)
        assertTrue(indefiniteThisBoot.pauseIndefinite)

        // Snapshot older than current device uptime means device rebooted -> OFF
        val indefinitePreviousBoot = resolveHonestGateStatus(
            vpnPermissionGranted = true,
            hasActiveVpnTransport = false,
            snapshot = VpnRuntimeSnapshot(
                state = NullgateVpnService.STATE_PAUSED,
                pauseUntilMs = 0L,
                updatedAtMs = 100_000L
            ),
            nowMs = 1_000_000L,
            uptimeMs = 50_000L
        )
        assertEquals(GateStatus.OFF, indefinitePreviousBoot.status)
    }

    @Test
    fun syncExternalGateStateUpdatesUiWithoutTriggeringConfigCallbacks() {
        var configCalls = 0
        val vm = NullgateViewModel(
            initialState = NullgateUiState(gateStatus = GateStatus.OFF),
            autoStartClock = false,
            onConfigApplied = { _, _ -> configCalls++ }
        )

        vm.syncExternalGateState(GateStatus.ARMED)
        assertEquals(GateStatus.ARMED, vm.uiState.value.gateStatus)

        vm.syncExternalGateState(GateStatus.PAUSED, pauseRemainingSec = 420, pauseIndefinite = false)
        assertEquals(GateStatus.PAUSED, vm.uiState.value.gateStatus)
        assertEquals(420, vm.uiState.value.pauseRemainingSec)

        vm.syncExternalGateState(GateStatus.OFF)
        assertEquals(GateStatus.OFF, vm.uiState.value.gateStatus)
        assertEquals(0, configCalls)
    }
}

package dev.nullgate.app

import dev.nullgate.app.state.GateStatus
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.state.NullgateViewModel
import dev.nullgate.app.vpn.NullgateVpnService
import dev.nullgate.app.vpn.VpnRuntimeSnapshot
import dev.nullgate.app.vpn.resolveHonestGateStatus
import dev.nullgate.app.vpn.resolveNotificationContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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

    @Test
    fun notificationContentDedupMatchesWhenUnchangedAndDiffersOnStateChanges() {
        val baseline = resolveNotificationContent(
            paused = false,
            resumeEpochMs = 0L,
            blockedToday = 42L,
            privateDnsConflict = false,
            nowMs = 1_000_000L
        )
        val unchangedTick = resolveNotificationContent(
            paused = false,
            resumeEpochMs = 0L,
            blockedToday = 42L,
            privateDnsConflict = false,
            nowMs = 1_002_500L
        )
        assertEquals(baseline, unchangedTick)

        val incremented = resolveNotificationContent(
            paused = false,
            resumeEpochMs = 0L,
            blockedToday = 43L,
            privateDnsConflict = false,
            nowMs = 1_005_000L
        )
        assertNotEquals(baseline, incremented)

        val conflict = resolveNotificationContent(
            paused = false,
            resumeEpochMs = 0L,
            blockedToday = 42L,
            privateDnsConflict = true,
            nowMs = 1_005_000L
        )
        assertNotEquals(baseline, conflict)
        assertTrue(conflict.text.contains("Private DNS"))

        val captivePortal = resolveNotificationContent(
            paused = false,
            resumeEpochMs = 0L,
            blockedToday = 42L,
            privateDnsConflict = false,
            nowMs = 1_005_000L,
            captivePortal = true
        )
        assertNotEquals(baseline, captivePortal)
        assertTrue(captivePortal.text.contains("Wi-Fi sign-in"))

        val paused = resolveNotificationContent(
            paused = true,
            resumeEpochMs = 1_900_000L,
            blockedToday = 42L,
            privateDnsConflict = false,
            nowMs = 1_000_000L
        )
        assertNotEquals(baseline, paused)
        assertEquals("Nullgate paused", paused.title)
        assertTrue(paused.text.contains("16m"))
    }
}

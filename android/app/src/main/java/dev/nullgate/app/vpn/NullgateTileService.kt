package dev.nullgate.app.vpn

import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.nullgate.app.MainActivity

/**
 * 1-tap Android Quick Settings tile allowing instant Arm / Off / Resume without launching the UI.
 */
class NullgateTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) {
            unlockAndRun { handleTileClick() }
        } else {
            handleTileClick()
        }
    }

    private fun handleTileClick() {
        val state = readCurrentState()
        when (state) {
            NullgateVpnService.STATE_ARMED -> {
                val stopIntent = Intent(this, NullgateVpnService::class.java)
                    .setAction(NullgateVpnService.ACTION_STOP)
                runCatching { startService(stopIntent) }
                updateTile(Tile.STATE_INACTIVE, "Off")
            }
            NullgateVpnService.STATE_PAUSED -> {
                val resumeIntent = Intent(this, NullgateVpnService::class.java)
                    .setAction(NullgateVpnService.ACTION_RESUME)
                runCatching { startForegroundServiceCompat(resumeIntent) }
                updateTile(Tile.STATE_ACTIVE, "Protected")
            }
            else -> {
                val prepareIntent = VpnService.prepare(this)
                if (prepareIntent != null) {
                    // System VPN consent required once: open Nullgate UI for calm disclosure
                    val launchIntent = Intent(this, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        val pending = android.app.PendingIntent.getActivity(
                            this,
                            42,
                            launchIntent,
                            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
                        )
                        startActivityAndCollapse(pending)
                    } else {
                        @Suppress("DEPRECATION")
                        startActivityAndCollapse(launchIntent)
                    }
                } else {
                    val startIntent = Intent(this, NullgateVpnService::class.java)
                        .setAction(NullgateVpnService.ACTION_START)
                    runCatching { startForegroundServiceCompat(startIntent) }
                    updateTile(Tile.STATE_ACTIVE, "Protected")
                }
            }
        }
    }

    private fun refreshTile() {
        when (readCurrentState()) {
            NullgateVpnService.STATE_ARMED -> updateTile(Tile.STATE_ACTIVE, "Protected")
            NullgateVpnService.STATE_PAUSED -> updateTile(Tile.STATE_INACTIVE, "Paused")
            else -> updateTile(Tile.STATE_INACTIVE, "Off")
        }
    }

    private fun readCurrentState(): String {
        val resolved = NullgateVpnService.resolveCurrentGateStatus(applicationContext)
        return when (resolved.status) {
            dev.nullgate.app.state.GateStatus.ARMED -> NullgateVpnService.STATE_ARMED
            dev.nullgate.app.state.GateStatus.PAUSED -> NullgateVpnService.STATE_PAUSED
            dev.nullgate.app.state.GateStatus.OFF -> NullgateVpnService.STATE_OFF
        }
    }

    private fun updateTile(tileState: Int, subtitle: String) {
        val tile = qsTile ?: return
        tile.state = tileState
        tile.label = "Nullgate"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = subtitle
        }
        tile.updateTile()
    }

    private fun startForegroundServiceCompat(intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }
}

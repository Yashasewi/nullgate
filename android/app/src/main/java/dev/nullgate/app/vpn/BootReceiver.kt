package dev.nullgate.app.vpn

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import dev.nullgate.app.data.PreferencesStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Opt-in Start-on-Boot receiver. Only arms the local DNS gate if the user explicitly enabled
 * `startOnBoot` AND system VPN consent was previously granted.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_LOCKED_BOOT_COMPLETED) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val config = PreferencesStore(context.applicationContext).currentConfig()
                if (!config.startOnBoot) return@launch
                if (VpnService.prepare(context.applicationContext) != null) return@launch

                val startIntent = Intent(context.applicationContext, NullgateVpnService::class.java)
                    .setAction(NullgateVpnService.ACTION_START)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.applicationContext.startForegroundService(startIntent)
                } else {
                    context.applicationContext.startService(startIntent)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}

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
 * Opt-in Start-on-Boot & post-update recovery receiver. Arms the local DNS gate on boot when
 * `startOnBoot` is enabled, or restores an armed gate immediately after an in-place app update
 * (`ACTION_MY_PACKAGE_REPLACED`), provided system VPN consent was previously granted.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val isBoot = action == Intent.ACTION_BOOT_COMPLETED || action == ACTION_QUICKBOOT_POWERON
        val isPackageReplaced = action == Intent.ACTION_MY_PACKAGE_REPLACED
        if (!isBoot && !isPackageReplaced) {
            return
        }

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val config = runCatching {
                    PreferencesStore.readCrossProcessSnapshot(appContext)
                        ?: PreferencesStore(appContext).currentConfig()
                }.getOrNull() ?: return@launch

                val shouldStart = when {
                    isBoot -> config.startOnBoot
                    isPackageReplaced -> config.startOnBoot ||
                        NullgateVpnService.readCrossProcessRuntimeState(appContext).state ==
                        NullgateVpnService.STATE_ARMED
                    else -> false
                }
                if (!shouldStart) return@launch
                if (VpnService.prepare(appContext) != null) return@launch

                val startIntent = Intent(appContext, NullgateVpnService::class.java)
                    .setAction(NullgateVpnService.ACTION_START)
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        appContext.startForegroundService(startIntent)
                    } else {
                        appContext.startService(startIntent)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val ACTION_QUICKBOOT_POWERON = "android.intent.action.QUICKBOOT_POWERON"
    }
}

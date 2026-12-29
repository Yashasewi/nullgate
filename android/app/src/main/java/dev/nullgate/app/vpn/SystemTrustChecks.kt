package dev.nullgate.app.vpn

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

data class PrivateDnsStatus(
    val mode: String,
    val specifier: String?,
    val isConflict: Boolean
)

object SystemTrustChecks {

    /**
     * Reads Android's system Private DNS mode (`Settings.Global.private_dns_mode`).
     * When set to `"hostname"` (Strict DoT), Android routes DNS directly over TCP/853
     * bypassing the local VPN DNS server, causing queries to leak past Nullgate.
     */
    fun checkPrivateDns(context: Context): PrivateDnsStatus {
        return try {
            val resolver = context.contentResolver
            val mode = Settings.Global.getString(resolver, "private_dns_mode") ?: "off"
            val specifier = Settings.Global.getString(resolver, "private_dns_specifier")
            val isConflict = mode.equals("hostname", ignoreCase = true)
            PrivateDnsStatus(
                mode = mode,
                specifier = specifier?.takeIf { it.isNotBlank() },
                isConflict = isConflict
            )
        } catch (_: Exception) {
            PrivateDnsStatus(mode = "off", specifier = null, isConflict = false)
        }
    }

    /**
     * Checks whether Android is applying aggressive battery optimization / Doze restrictions
     * to Nullgate's `:vpn` process.
     */
    fun isBatteryRestricted(context: Context): Boolean {
        return try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (pm != null) !pm.isIgnoringBatteryOptimizations(context.packageName) else false
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Checks whether any active non-VPN network is currently gated behind a hotel/airport
     * Wi-Fi captive portal sign-in page.
     */
    fun isCaptivePortalDetected(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val activeCaps = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
            if (activeCaps != null && activeCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)) {
                return true
            }
            @Suppress("DEPRECATION")
            cm.allNetworks.any { network ->
                val caps = cm.getNetworkCapabilities(network) ?: return@any false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)
            }
        } catch (_: Exception) {
            false
        }
    }

    fun openNetworkSettingsIntent(): Intent =
        Intent(Settings.ACTION_WIRELESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun openBatteryOptimizationIntent(context: Context): Intent =
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            data = Uri.parse("package:${context.packageName}")
        }
}

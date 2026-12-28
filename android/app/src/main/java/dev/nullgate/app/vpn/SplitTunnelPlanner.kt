package dev.nullgate.app.vpn

import dev.nullgate.app.data.AppFilterMode
import dev.nullgate.app.data.NullgateConfig

/**
 * Pure, deterministic split-tunnel plan applied to Android's [android.net.VpnService.Builder].
 *
 * Android forbids mixing `addAllowedApplication` and `addDisallowedApplication` on the same
 * Builder instance, and Nullgate itself must NEVER be routed through its own tunnel.
 */
sealed interface SplitTunnelPlan {
    /** Protect every app EXCEPT [packages] (always includes Nullgate's own package). */
    data class DisallowApps(val packages: Set<String>) : SplitTunnelPlan

    /** Protect ONLY [packages] (guaranteed non-empty and never contains Nullgate itself). */
    data class AllowOnlyApps(val packages: Set<String>) : SplitTunnelPlan
}

fun planSplitTunnel(
    config: NullgateConfig,
    selfPackage: String
): SplitTunnelPlan = planSplitTunnel(
    mode = config.appFilterMode,
    bypassedPackages = config.bypassedPackages,
    allowedPackages = config.allowedPackages,
    selfPackage = selfPackage
)

fun planSplitTunnel(
    mode: AppFilterMode,
    bypassedPackages: Set<String>,
    allowedPackages: Set<String>,
    selfPackage: String
): SplitTunnelPlan {
    return when (mode) {
        AppFilterMode.PROTECT_ALL_EXCEPT -> {
            val disallowed = buildSet {
                if (selfPackage.isNotBlank()) add(selfPackage)
                for (pkg in bypassedPackages) {
                    val trimmed = pkg.trim()
                    if (trimmed.isNotEmpty()) add(trimmed)
                }
            }
            SplitTunnelPlan.DisallowApps(disallowed)
        }

        AppFilterMode.PROTECT_ONLY_SELECTED -> {
            val allowed = buildSet {
                for (pkg in allowedPackages) {
                    val trimmed = pkg.trim()
                    if (trimmed.isNotEmpty() && trimmed != selfPackage) add(trimmed)
                }
            }
            if (allowed.isNotEmpty()) {
                SplitTunnelPlan.AllowOnlyApps(allowed)
            } else {
                // Safe fallback when user hasn't picked any app yet: protect all apps while
                // keeping Nullgate excluded so Android never builds an unbounded routing loop.
                SplitTunnelPlan.DisallowApps(
                    if (selfPackage.isNotBlank()) setOf(selfPackage) else emptySet()
                )
            }
        }
    }
}

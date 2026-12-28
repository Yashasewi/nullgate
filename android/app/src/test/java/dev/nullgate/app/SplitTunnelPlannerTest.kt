package dev.nullgate.app

import dev.nullgate.app.data.AppFilterMode
import dev.nullgate.app.data.NullgateConfig
import dev.nullgate.app.vpn.SplitTunnelPlan
import dev.nullgate.app.vpn.planSplitTunnel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitTunnelPlannerTest {

    private val selfPkg = "dev.nullgate.app"

    @Test
    fun protectAllExcept_alwaysExcludesSelfAndBypassedPackages() {
        val config = NullgateConfig(
            appFilterMode = AppFilterMode.PROTECT_ALL_EXCEPT,
            bypassedPackages = setOf("org.thoughtcrime.securesms", "  ", "com.bank.app")
        )

        val plan = planSplitTunnel(config, selfPkg)
        assertTrue(plan is SplitTunnelPlan.DisallowApps)
        val disallowed = (plan as SplitTunnelPlan.DisallowApps).packages
        assertEquals(
            setOf(selfPkg, "org.thoughtcrime.securesms", "com.bank.app"),
            disallowed
        )
    }

    @Test
    fun protectOnlySelected_allowsOnlySelectedAndNeverIncludesSelf() {
        val config = NullgateConfig(
            appFilterMode = AppFilterMode.PROTECT_ONLY_SELECTED,
            bypassedPackages = setOf("com.bank.app"),
            allowedPackages = setOf("com.android.chrome", selfPkg, "com.instagram.android")
        )

        val plan = planSplitTunnel(config, selfPkg)
        assertTrue(plan is SplitTunnelPlan.AllowOnlyApps)
        val allowed = (plan as SplitTunnelPlan.AllowOnlyApps).packages
        assertEquals(setOf("com.android.chrome", "com.instagram.android"), allowed)
        assertFalse(selfPkg in allowed)
    }

    @Test
    fun protectOnlySelected_emptySelectionFallsBackSafelyToSelfExclusion() {
        val config = NullgateConfig(
            appFilterMode = AppFilterMode.PROTECT_ONLY_SELECTED,
            allowedPackages = emptySet()
        )

        val plan = planSplitTunnel(config, selfPkg)
        assertTrue(plan is SplitTunnelPlan.DisallowApps)
        val disallowed = (plan as SplitTunnelPlan.DisallowApps).packages
        assertEquals(setOf(selfPkg), disallowed)
    }

    @Test
    fun protectOnlySelected_onlySelfInAllowedSetFallsBackSafely() {
        val config = NullgateConfig(
            appFilterMode = AppFilterMode.PROTECT_ONLY_SELECTED,
            allowedPackages = setOf(selfPkg, "   ")
        )

        val plan = planSplitTunnel(config, selfPkg)
        assertTrue(plan is SplitTunnelPlan.DisallowApps)
        assertEquals(setOf(selfPkg), (plan as SplitTunnelPlan.DisallowApps).packages)
    }
}

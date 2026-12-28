package dev.nullgate.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.nullgate.app.data.NullgateConfig
import dev.nullgate.app.data.PackageManagerAppsSource
import dev.nullgate.app.data.PreferencesStore
import dev.nullgate.app.data.ThemeMode
import dev.nullgate.app.state.GateStatus
import dev.nullgate.app.state.NullgateViewModel
import dev.nullgate.app.ui.NullgateRootScreen
import dev.nullgate.app.ui.theme.NullgateTheme
import dev.nullgate.app.vpn.NullgateVpnService
import dev.nullgate.app.vpn.SystemTrustChecks

class MainActivity : ComponentActivity() {

    private lateinit var viewModel: NullgateViewModel

    private val vpnConsentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            startVpnServiceCommand(NullgateVpnService.ACTION_START)
            viewModel.armGateNow()
        } else {
            viewModel.dismissPreVpnDisclosure()
            viewModel.showMessage("VPN permission declined")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val store = PreferencesStore(applicationContext)
        val appsSource = PackageManagerAppsSource(applicationContext)
        viewModel = ViewModelProvider(
            this,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return NullgateViewModel(
                        preferencesStore = store,
                        installedAppsSource = appsSource,
                        onConfigApplied = { config, rebuildTunnel ->
                            syncLiveVpnConfig(config, rebuildTunnel)
                        }
                    ) as T
                }
            }
        )[NullgateViewModel::class.java]

        refreshTrustChecks()

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()

            val isSystemDark = isSystemInDarkTheme()
            val darkBar = when (state.config.themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemDark
            }
            LaunchedEffect(darkBar) {
                enableEdgeToEdge(
                    statusBarStyle = if (darkBar) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    },
                    navigationBarStyle = if (darkBar) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    }
                )
            }

            NullgateTheme(themeMode = state.config.themeMode) {
                NullgateRootScreen(
                    state = state,
                    viewModel = viewModel,
                    onRequestArmVpn = { handleArmRequest() },
                    onDisarmVpn = {
                        startVpnServiceCommand(NullgateVpnService.ACTION_STOP)
                        viewModel.disarmGate()
                    },
                    onPauseVpn = { minutes ->
                        val intent = Intent(this, NullgateVpnService::class.java).apply {
                            action = NullgateVpnService.ACTION_PAUSE
                            putExtra(NullgateVpnService.EXTRA_PAUSE_MINUTES, minutes)
                        }
                        startServiceCompat(intent)
                        viewModel.pauseForMinutes(minutes)
                    },
                    onResumeVpn = {
                        startVpnServiceCommand(NullgateVpnService.ACTION_RESUME)
                        viewModel.resumeGateNow()
                    },
                    onFlushCache = {
                        startVpnServiceCommand(NullgateVpnService.ACTION_FLUSH_CACHE)
                        viewModel.showMessage("Cleared local DNS cache")
                    },
                    onOpenNetworkSettings = {
                        runCatching { startActivity(SystemTrustChecks.openNetworkSettingsIntent()) }
                    },
                    onOpenBatterySettings = {
                        runCatching { startActivity(SystemTrustChecks.openBatteryOptimizationIntent(this)) }
                    },
                    onCopyText = { label, text ->
                        copyToClipboard(label, text)
                        viewModel.showMessage("Copied $label")
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshTrustChecks()
        notifyUiPresence(active = true)
    }

    override fun onPause() {
        notifyUiPresence(active = false)
        super.onPause()
    }

    private fun handleArmRequest() {
        val prepareIntent = VpnService.prepare(this)
        if (prepareIntent != null) {
            if (!viewModel.uiState.value.showPreVpnDisclosure) {
                viewModel.requestArmGate(needsVpnPermission = true)
            } else {
                viewModel.dismissPreVpnDisclosure()
                vpnConsentLauncher.launch(prepareIntent)
            }
        } else {
            startVpnServiceCommand(NullgateVpnService.ACTION_START)
            viewModel.armGateNow()
        }
    }

    private fun refreshTrustChecks() {
        val privateDns = SystemTrustChecks.checkPrivateDns(this)
        val batteryRestricted = SystemTrustChecks.isBatteryRestricted(this)
        viewModel.updateSystemTrustStatus(privateDns, batteryRestricted)
    }

    private fun notifyUiPresence(active: Boolean) {
        // Never spawn the :vpn process while protection is OFF
        if (!::viewModel.isInitialized || viewModel.uiState.value.gateStatus == GateStatus.OFF) {
            return
        }
        val intent = Intent(this, NullgateVpnService::class.java).apply {
            action = NullgateVpnService.ACTION_SET_UI_ACTIVE
            putExtra(NullgateVpnService.EXTRA_UI_ACTIVE, active)
        }
        runCatching { startService(intent) }
    }

    private fun syncLiveVpnConfig(config: NullgateConfig, rebuildTunnel: Boolean) {
        if (!::viewModel.isInitialized) return
        val status = viewModel.uiState.value.gateStatus
        if (status == GateStatus.OFF) return
        val action = when {
            status == GateStatus.ARMED && rebuildTunnel -> NullgateVpnService.ACTION_REBUILD_TUN
            else -> NullgateVpnService.ACTION_UPDATE_CONFIG
        }
        val intent = Intent(this, NullgateVpnService::class.java).apply {
            this.action = action
            putExtra(NullgateVpnService.EXTRA_CONFIG_JSON, NullgateConfig.toJson(config))
        }
        runCatching { startService(intent) }
    }

    private fun startVpnServiceCommand(action: String) {
        val intent = Intent(this, NullgateVpnService::class.java).apply {
            this.action = action
            if (::viewModel.isInitialized &&
                (action == NullgateVpnService.ACTION_START || action == NullgateVpnService.ACTION_RESUME)
            ) {
                putExtra(
                    NullgateVpnService.EXTRA_CONFIG_JSON,
                    NullgateConfig.toJson(viewModel.uiState.value.config)
                )
            }
        }
        if (action == NullgateVpnService.ACTION_START || action == NullgateVpnService.ACTION_RESUME) {
            startServiceCompat(intent)
        } else {
            runCatching { startService(intent) }
        }
    }

    private fun startServiceCompat(intent: Intent) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        }
    }

    private fun copyToClipboard(label: String, text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}

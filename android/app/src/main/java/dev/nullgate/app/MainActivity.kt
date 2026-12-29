package dev.nullgate.app

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.work.WorkInfo
import androidx.work.WorkManager
import dev.nullgate.app.data.FilterSyncWorker
import dev.nullgate.app.data.NullgateBackupBundle
import dev.nullgate.app.data.NullgateConfig
import dev.nullgate.app.data.NullgateDatabase
import dev.nullgate.app.data.PackageManagerAppsSource
import dev.nullgate.app.data.PreferencesStore
import dev.nullgate.app.data.ThemeMode
import dev.nullgate.app.state.GateStatus
import dev.nullgate.app.state.NullgateUiState
import dev.nullgate.app.state.NullgateViewModel
import dev.nullgate.app.state.SyncStage
import dev.nullgate.app.ui.NullgateRootScreen
import dev.nullgate.app.ui.theme.NullgateTheme
import dev.nullgate.app.vpn.DomainLookupResultDto
import dev.nullgate.app.vpn.NativeBridge
import dev.nullgate.app.vpn.NullgateVpnService
import dev.nullgate.app.vpn.SystemTrustChecks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

class MainActivity : ComponentActivity() {

    private lateinit var viewModel: NullgateViewModel
    private var lastLocalGateActionAtMs: Long = 0L

    private val vpnStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (!::viewModel.isInitialized) return
            if (intent?.action != NullgateVpnService.ACTION_STATE_CHANGED) return
            val state = intent.getStringExtra(NullgateVpnService.EXTRA_GATE_STATE) ?: return
            val pauseUntilMs = intent.getLongExtra(NullgateVpnService.EXTRA_PAUSE_UNTIL_MS, 0L)
            when (state) {
                NullgateVpnService.STATE_ARMED -> viewModel.syncExternalGateState(GateStatus.ARMED)
                NullgateVpnService.STATE_PAUSED -> {
                    if (pauseUntilMs <= 0L) {
                        viewModel.syncExternalGateState(GateStatus.PAUSED, pauseRemainingSec = 0, pauseIndefinite = true)
                    } else {
                        val remSec = ((pauseUntilMs - System.currentTimeMillis()) / 1_000L).toInt().coerceAtLeast(1)
                        viewModel.syncExternalGateState(GateStatus.PAUSED, pauseRemainingSec = remSec, pauseIndefinite = false)
                    }
                }
                else -> viewModel.syncExternalGateState(GateStatus.OFF)
            }
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            notifyUiPresence(active = true, forceNotificationRefresh = true)
        }
    }

    private val vpnConsentLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            lastLocalGateActionAtMs = SystemClock.elapsedRealtime()
            startVpnServiceCommand(NullgateVpnService.ACTION_START)
            viewModel.armGateNow()
            maybeRequestNotificationPermissionOnce()
        } else {
            viewModel.dismissPreVpnDisclosure()
            viewModel.showMessage("VPN permission declined")
        }
    }

    private val exportBackupFileLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null && ::viewModel.isInitialized) {
            writeBackupToUri(uri, viewModel.exportFullBackupJson())
        }
    }

    private val importBackupFileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && ::viewModel.isInitialized) {
            readAndImportBackupFromUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val store = PreferencesStore(applicationContext)
        val appsSource = PackageManagerAppsSource(applicationContext)
        val database = NullgateDatabase.getInstance(applicationContext)
        val resolvedGate = NullgateVpnService.resolveCurrentGateStatus(applicationContext)
        viewModel = ViewModelProvider(
            this,
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return NullgateViewModel(
                        preferencesStore = store,
                        installedAppsSource = appsSource,
                        database = database,
                        initialState = NullgateUiState(
                            gateStatus = resolvedGate.status,
                            pauseRemainingSec = resolvedGate.pauseRemainingSec,
                            pauseIndefinite = resolvedGate.pauseIndefinite
                        ),
                        onConfigApplied = { config, rebuildTunnel ->
                            syncLiveVpnConfig(config, rebuildTunnel)
                        },
                        onSyncRequested = { mode ->
                            FilterSyncWorker.enqueue(applicationContext, mode)
                        },
                        onSyncScheduleChanged = { interval, wifiOnly ->
                            FilterSyncWorker.schedulePeriodic(
                                context = applicationContext,
                                interval = interval,
                                wifiOnly = wifiOnly,
                                replaceExisting = true
                            )
                        },
                        onReadLiveStats = {
                            NullgateVpnService.readLiveStatsSnapshot(applicationContext) to
                                FilterSyncWorker.readDbMeta(applicationContext)
                        },
                        onLookupDomainNative = { domain ->
                            lookupDomainAgainstNgdb(domain)
                        },
                        onSeedFilterLists = { db ->
                            NullgateDatabase.seedAndMigrateDefaults(db.filterListDao(), applicationContext)
                        },
                        onFilterListRemoved = { listId ->
                            FilterSyncWorker.deleteCachedListFile(applicationContext, listId)
                        }
                    ) as T
                }
            }
        )[NullgateViewModel::class.java]

        observeFilterSyncWork()
        startForegroundTelemetryRefresh()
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
                        lastLocalGateActionAtMs = SystemClock.elapsedRealtime()
                        startVpnServiceCommand(NullgateVpnService.ACTION_STOP)
                        viewModel.disarmGate()
                    },
                    onPauseVpn = { minutes ->
                        lastLocalGateActionAtMs = SystemClock.elapsedRealtime()
                        val intent = Intent(this, NullgateVpnService::class.java).apply {
                            action = NullgateVpnService.ACTION_PAUSE
                            putExtra(NullgateVpnService.EXTRA_PAUSE_MINUTES, minutes)
                        }
                        startServiceCompat(intent)
                        viewModel.pauseForMinutes(minutes)
                    },
                    onResumeVpn = {
                        lastLocalGateActionAtMs = SystemClock.elapsedRealtime()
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
                    },
                    onExportBackupFile = {
                        runCatching {
                            exportBackupFileLauncher.launch(viewModel.suggestedBackupFilename())
                        }.onFailure {
                            viewModel.showMessage("No file picker available")
                        }
                    },
                    onImportBackupFile = {
                        runCatching {
                            importBackupFileLauncher.launch(
                                arrayOf("application/json", "text/plain", "*/*")
                            )
                        }.onFailure {
                            viewModel.showMessage("No file picker available")
                        }
                    }
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        ContextCompat.registerReceiver(
            this,
            vpnStateReceiver,
            IntentFilter(NullgateVpnService.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onStop() {
        runCatching { unregisterReceiver(vpnStateReceiver) }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        reconcileGateStatusIfNeeded()
        refreshTrustChecks()
        notifyUiPresence(active = true)
        if (::viewModel.isInitialized) {
            viewModel.refreshLiveTelemetry()
        }
    }

    private fun observeFilterSyncWork() {
        val seenActiveWorkIds = mutableSetOf<java.util.UUID>()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                WorkManager.getInstance(applicationContext)
                    .getWorkInfosForUniqueWorkFlow(FilterSyncWorker.IMMEDIATE_WORK_NAME)
                    .collect { infos ->
                        val info = infos.firstOrNull() ?: return@collect
                        when (info.state) {
                            WorkInfo.State.ENQUEUED -> {
                                if (info.runAttemptCount > 0) {
                                    // Retry backoff after a transient failure: don't stall UI progress or disable Refresh.
                                    seenActiveWorkIds.remove(info.id)
                                    viewModel.onWorkSyncStateChanged(isSyncing = false)
                                } else {
                                    seenActiveWorkIds.add(info.id)
                                    viewModel.onWorkSyncStateChanged(
                                        isSyncing = true,
                                        stage = SyncStage.PREPARING
                                    )
                                }
                            }
                            WorkInfo.State.RUNNING -> {
                                seenActiveWorkIds.add(info.id)
                                val p = info.progress
                                val stage = when (p.getString(FilterSyncWorker.KEY_PROGRESS_STAGE)) {
                                    FilterSyncWorker.STAGE_DOWNLOADING -> SyncStage.DOWNLOADING
                                    FilterSyncWorker.STAGE_COMPILING -> SyncStage.COMPILING
                                    FilterSyncWorker.STAGE_RELOADING -> SyncStage.RELOADING
                                    else -> SyncStage.PREPARING
                                }
                                val listId = p.getInt(FilterSyncWorker.KEY_PROGRESS_LIST_ID, -1)
                                    .takeIf { it >= 0 }
                                val activeIds = p.getIntArray(FilterSyncWorker.KEY_PROGRESS_ACTIVE_IDS)
                                    ?.toSet()
                                    .orEmpty()
                                val listName = p.getString(FilterSyncWorker.KEY_PROGRESS_LIST_NAME)
                                val activeCount = p.getInt(FilterSyncWorker.KEY_PROGRESS_ACTIVE_COUNT, 0)
                                val downloadedBytes = p.getLong(FilterSyncWorker.KEY_PROGRESS_BYTES, 0L)
                                val completed = p.getInt(FilterSyncWorker.KEY_PROGRESS_COMPLETED, 0)
                                val total = p.getInt(FilterSyncWorker.KEY_PROGRESS_TOTAL, 0)
                                val compileOnly = p.getBoolean(FilterSyncWorker.KEY_PROGRESS_COMPILE_ONLY, false)
                                viewModel.onWorkSyncStateChanged(
                                    isSyncing = true,
                                    stage = stage,
                                    activeListId = listId,
                                    activeListIds = activeIds,
                                    activeListName = listName,
                                    activeDownloadsCount = activeCount,
                                    downloadedBytes = downloadedBytes,
                                    completedLists = completed,
                                    totalLists = total,
                                    isCompileOnly = compileOnly
                                )
                            }
                            WorkInfo.State.SUCCEEDED -> {
                                val wasActive = seenActiveWorkIds.remove(info.id)
                                val rules = info.outputData.getInt(FilterSyncWorker.KEY_COMPILED_RULES, 0)
                                val bytes = info.outputData.getLong(FilterSyncWorker.KEY_COMPILED_BYTES, 0L)
                                val failures = info.outputData.getInt(FilterSyncWorker.KEY_DOWNLOAD_FAILURES, 0)
                                val failedListName = info.outputData.getString(FilterSyncWorker.KEY_FAILED_LIST_NAME)
                                val failedListIds = info.outputData
                                    .getIntArray(FilterSyncWorker.KEY_FAILED_LIST_IDS)
                                    ?.toSet()
                                    .orEmpty()
                                viewModel.onWorkSyncStateChanged(
                                    isSyncing = false,
                                    succeeded = true,
                                    compiledRules = rules,
                                    compiledBytes = bytes,
                                    downloadFailures = failures,
                                    failedListName = failedListName,
                                    failedListIds = failedListIds,
                                    notifyCompletion = wasActive
                                )
                            }
                            WorkInfo.State.FAILED -> {
                                val wasActive = seenActiveWorkIds.remove(info.id)
                                viewModel.onWorkSyncStateChanged(
                                    isSyncing = false,
                                    failed = true,
                                    notifyCompletion = wasActive
                                )
                            }
                            else -> {
                                seenActiveWorkIds.remove(info.id)
                                viewModel.onWorkSyncStateChanged(isSyncing = false)
                            }
                        }
                    }
            }
        }
    }

    private fun startForegroundTelemetryRefresh() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (isActive) {
                    viewModel.refreshLiveTelemetry()
                    delay(2_500L)
                }
            }
        }
    }

    private fun lookupDomainAgainstNgdb(domain: String): DomainLookupResultDto? {
        val ngdbFile = File(applicationContext.filesDir, FilterSyncWorker.NGDB_FILENAME)
        if (!NativeBridge.isNativeLoaded || !ngdbFile.exists() || ngdbFile.length() < 128L) {
            return runCatching {
                NativeBridge.json.decodeFromString<DomainLookupResultDto>(
                    NativeBridge.lookupDomain(0L, domain)
                )
            }.getOrNull()
        }
        val handle = NativeBridge.createEngine(ngdbFile.absolutePath, "{}")
        if (handle == 0L) return null
        return try {
            val raw = NativeBridge.lookupDomain(handle, domain)
            runCatching {
                NativeBridge.json.decodeFromString<DomainLookupResultDto>(raw)
            }.getOrNull()
        } finally {
            NativeBridge.destroyEngine(handle)
        }
    }

    override fun onPause() {
        notifyUiPresence(active = false)
        super.onPause()
    }

    private fun reconcileGateStatusIfNeeded() {
        if (!::viewModel.isInitialized) return
        val permissionRevoked = runCatching { VpnService.prepare(this) != null }.getOrDefault(false)
        if (permissionRevoked) {
            if (viewModel.uiState.value.gateStatus != GateStatus.OFF) {
                viewModel.syncExternalGateState(GateStatus.OFF)
            }
            return
        }
        // Avoid racing with an in-flight local consent/start/pause action just triggered milliseconds ago
        if (SystemClock.elapsedRealtime() - lastLocalGateActionAtMs < 2_500L) return
        val resolved = NullgateVpnService.resolveCurrentGateStatus(applicationContext)
        viewModel.syncExternalGateState(
            status = resolved.status,
            pauseRemainingSec = resolved.pauseRemainingSec,
            pauseIndefinite = resolved.pauseIndefinite
        )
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
            lastLocalGateActionAtMs = SystemClock.elapsedRealtime()
            startVpnServiceCommand(NullgateVpnService.ACTION_START)
            viewModel.armGateNow()
            maybeRequestNotificationPermissionOnce()
        }
    }

    private fun maybeRequestNotificationPermissionOnce() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val prefs = getSharedPreferences("nullgate_ui_prefs", Context.MODE_PRIVATE)
        if (prefs.getBoolean("notif_permission_prompted", false)) return
        prefs.edit().putBoolean("notif_permission_prompted", true).apply()
        runCatching {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun refreshTrustChecks() {
        val privateDns = SystemTrustChecks.checkPrivateDns(this)
        val batteryRestricted = SystemTrustChecks.isBatteryRestricted(this)
        val captivePortal = SystemTrustChecks.isCaptivePortalDetected(this)
        viewModel.updateSystemTrustStatus(privateDns, batteryRestricted, captivePortal)
    }

    private fun notifyUiPresence(active: Boolean, forceNotificationRefresh: Boolean = false) {
        // Never spawn the :vpn process while protection is OFF
        if (!::viewModel.isInitialized || viewModel.uiState.value.gateStatus == GateStatus.OFF) {
            return
        }
        val intent = Intent(this, NullgateVpnService::class.java).apply {
            action = NullgateVpnService.ACTION_SET_UI_ACTIVE
            putExtra(NullgateVpnService.EXTRA_UI_ACTIVE, active)
            if (forceNotificationRefresh) {
                putExtra(NullgateVpnService.EXTRA_FORCE_NOTIFICATION_REFRESH, true)
            }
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

    private fun writeBackupToUri(uri: Uri, backupJson: String) {
        lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val out = contentResolver.openOutputStream(uri, "wt")
                        ?: contentResolver.openOutputStream(uri)
                        ?: return@runCatching false
                    out.use { stream ->
                        stream.write(backupJson.toByteArray(Charsets.UTF_8))
                        stream.flush()
                    }
                    true
                }.getOrDefault(false)
            }
            if (::viewModel.isInitialized) {
                viewModel.showMessage(
                    if (saved) "Saved Nullgate backup file" else "Couldn't save backup file"
                )
            }
        }
    }

    private fun readAndImportBackupFromUri(uri: Uri) {
        lifecycleScope.launch {
            val content = withContext(Dispatchers.IO) {
                runCatching {
                    contentResolver.openInputStream(uri)?.use { input ->
                        val buffer = ByteArray(8192)
                        val out = ByteArrayOutputStream()
                        var total = 0
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            total += read
                            if (total > NullgateBackupBundle.MAX_BACKUP_BYTES) {
                                return@runCatching null
                            }
                            out.write(buffer, 0, read)
                        }
                        out.toString(Charsets.UTF_8.name())
                    }
                }.getOrNull()
            }
            if (!::viewModel.isInitialized) return@launch
            if (content == null) {
                viewModel.showMessage("Backup file is unreadable or too large")
            } else {
                viewModel.importBackupJson(content)
            }
        }
    }
}

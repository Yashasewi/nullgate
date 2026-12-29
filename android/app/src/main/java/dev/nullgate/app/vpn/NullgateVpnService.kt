package dev.nullgate.app.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.Debug
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.service.quicksettings.TileService
import androidx.core.app.NotificationCompat
import dev.nullgate.app.MainActivity
import dev.nullgate.app.R
import dev.nullgate.app.data.FilterSyncWorker
import dev.nullgate.app.data.HourlyRollupEntity
import dev.nullgate.app.data.NullgateConfig
import dev.nullgate.app.data.NullgateDatabase
import dev.nullgate.app.data.PreferencesStore
import dev.nullgate.app.data.QueryLogEntity
import dev.nullgate.app.state.GateStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

@Serializable
data class VpnRuntimeSnapshot(
    val state: String = NullgateVpnService.STATE_OFF,
    val pauseUntilMs: Long = 0L,
    val updatedAtMs: Long = 0L
)

data class ResolvedGateStatus(
    val status: GateStatus,
    val pauseRemainingSec: Int = 0,
    val pauseIndefinite: Boolean = false
)

internal data class NotificationContent(
    val paused: Boolean,
    val title: String,
    val text: String
)

internal fun resolveNotificationContent(
    paused: Boolean,
    resumeEpochMs: Long,
    blockedToday: Long,
    privateDnsConflict: Boolean,
    nowMs: Long = System.currentTimeMillis(),
    captivePortal: Boolean = false
): NotificationContent {
    val title = if (paused) "Nullgate paused" else "Nullgate armed · Local DNS"
    val text = if (paused) {
        if (resumeEpochMs > 0L) {
            val minsLeft = ((resumeEpochMs - nowMs).coerceAtLeast(0L) / 60_000L) + 1
            "Filtering suspended · Resumes in ${minsLeft}m"
        } else {
            "Filtering suspended until resumed"
        }
    } else {
        when {
            privateDnsConflict -> "Private DNS conflict detected · Tap to fix"
            captivePortal -> "Wi-Fi sign-in needed · Tap Pause 15m"
            blockedToday > 0L -> "%,d blocked · 100%% on-device".format(blockedToday)
            else -> "Filtering on-device · Zero remote VPN"
        }
    }
    return NotificationContent(paused = paused, title = title, text = text)
}

/**
 * Pure deterministic resolver for UI/Tile startup so fresh installs before VPN consent never show
 * "Protected", while active VPNs and in-boot pauses restore accurately across processes.
 */
fun resolveHonestGateStatus(
    vpnPermissionGranted: Boolean,
    hasActiveVpnTransport: Boolean,
    snapshot: VpnRuntimeSnapshot,
    nowMs: Long,
    uptimeMs: Long
): ResolvedGateStatus {
    if (!vpnPermissionGranted) {
        return ResolvedGateStatus(GateStatus.OFF)
    }
    return when (snapshot.state) {
        NullgateVpnService.STATE_ARMED -> {
            if (hasActiveVpnTransport) {
                ResolvedGateStatus(GateStatus.ARMED)
            } else {
                ResolvedGateStatus(GateStatus.OFF)
            }
        }
        NullgateVpnService.STATE_PAUSED -> {
            val writtenThisBoot = snapshot.updatedAtMs <= 0L ||
                (nowMs - snapshot.updatedAtMs) <= uptimeMs + 5_000L
            if (!writtenThisBoot) {
                ResolvedGateStatus(GateStatus.OFF)
            } else if (snapshot.pauseUntilMs == 0L) {
                ResolvedGateStatus(GateStatus.PAUSED, pauseRemainingSec = 0, pauseIndefinite = true)
            } else if (snapshot.pauseUntilMs > nowMs) {
                val remSec = ((snapshot.pauseUntilMs - nowMs) / 1_000L).toInt().coerceAtLeast(1)
                ResolvedGateStatus(GateStatus.PAUSED, pauseRemainingSec = remSec, pauseIndefinite = false)
            } else if (hasActiveVpnTransport) {
                ResolvedGateStatus(GateStatus.ARMED)
            } else {
                ResolvedGateStatus(GateStatus.OFF)
            }
        }
        else -> ResolvedGateStatus(GateStatus.OFF)
    }
}

/**
 * Headless DNS filtering VPN service running inside its own `:vpn` process
 * (`android:process=":vpn"`). When the user leaves the UI, Android can reclaim the entire
 * UI/Compose process while `:vpn` stays ultra-compact (~18–25 MiB RSS).
 */
class NullgateVpnService : VpnService(), VpnSocketProtector {

    @OptIn(ExperimentalCoroutinesApi::class)
    private val vpnDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val serviceScope = CoroutineScope(SupervisorJob() + vpnDispatcher)
    private lateinit var preferencesStore: PreferencesStore
    private lateinit var database: NullgateDatabase

    private val engineHandle = AtomicLong(0L)
    private val tunnelSessionId = AtomicLong(0L)
    private val isRunning = AtomicBoolean(false)
    private val isPaused = AtomicBoolean(false)
    private val isUiBound = AtomicBoolean(false)
    private val pendingStartCount = AtomicInteger(0)
    private val tunnelMutex = Mutex()

    @Volatile
    private var appliedSplitPlan: SplitTunnelPlan? = null

    @Volatile
    private var appliedEngineConfigJson: String? = null

    @Volatile
    private var tunInterface: ParcelFileDescriptor? = null

    @Volatile
    private var vpnLoopThread: Thread? = null

    @Volatile
    private var pauseResumeEpochMs: Long = 0L

    @Volatile
    private var lastPostedNotification: NotificationContent? = null

    @Volatile
    private var activityLoggingEnabled: Boolean = true

    @Volatile
    private var lastBlockedTodayCount: Long = 0L

    private var analyticsJob: Job? = null
    private var pauseTimerJob: Job? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    override fun onCreate() {
        super.onCreate()
        preferencesStore = PreferencesStore(applicationContext)
        database = NullgateDatabase.getInstance(applicationContext)
        ensureNotificationChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        val isGateActiveOrStarting = isRunning.get() || isPaused.get() || pendingStartCount.get() > 0

        when (action) {
            ACTION_START -> {
                pendingStartCount.incrementAndGet()
                serviceScope.launch {
                    try {
                        startGate(resolveConfig(intent))
                    } finally {
                        pendingStartCount.decrementAndGet()
                    }
                }
                return START_STICKY
            }
            ACTION_STOP -> {
                serviceScope.launch {
                    stopGate()
                    stopSelf(startId)
                }
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                val minutes = intent.getIntExtra(EXTRA_PAUSE_MINUTES, 15)
                pendingStartCount.incrementAndGet()
                serviceScope.launch {
                    try {
                        pauseGate(minutes)
                    } finally {
                        pendingStartCount.decrementAndGet()
                    }
                }
                return START_STICKY
            }
            ACTION_RESUME -> {
                pendingStartCount.incrementAndGet()
                serviceScope.launch {
                    try {
                        resumeGate(resolveConfig(intent))
                    } finally {
                        pendingStartCount.decrementAndGet()
                    }
                }
                return START_STICKY
            }
            ACTION_RELOAD_DB -> {
                if (!isGateActiveOrStarting) {
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                val path = intent.getStringExtra(EXTRA_NGDB_PATH)
                    ?: File(filesDir, FilterSyncWorker.NGDB_FILENAME).absolutePath
                serviceScope.launch {
                    tunnelMutex.withLock {
                        val handle = engineHandle.get()
                        if (handle != 0L && isRunning.get()) {
                            NativeBridge.reloadDb(handle, path)
                            drainAndPublishStats(handle, maxEvents = 0)
                        }
                    }
                }
                return START_STICKY
            }
            ACTION_UPDATE_CONFIG -> {
                if (!isGateActiveOrStarting) {
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                serviceScope.launch {
                    val config = resolveConfig(intent)
                    activityLoggingEnabled = config.activityLoggingEnabled
                    if (isRunning.get() && !isPaused.get()) {
                        val nextPlan = planSplitTunnel(config, packageName)
                        if (nextPlan != appliedSplitPlan) {
                            rebuildTunnel(config)
                        } else {
                            tunnelMutex.withLock {
                                val handle = engineHandle.get()
                                if (handle != 0L && isRunning.get()) {
                                    val dtoJson = NativeBridge.json.encodeToString(config.toEngineConfigDto())
                                    if (dtoJson != appliedEngineConfigJson) {
                                        NativeBridge.updateConfig(handle, dtoJson)
                                        appliedEngineConfigJson = dtoJson
                                    }
                                }
                            }
                        }
                    }
                }
                return START_STICKY
            }
            ACTION_REBUILD_TUN -> {
                if (!isGateActiveOrStarting) {
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                serviceScope.launch {
                    val config = resolveConfig(intent)
                    if (isRunning.get() && !isPaused.get()) {
                        rebuildTunnel(config)
                    }
                }
                return START_STICKY
            }
            ACTION_FLUSH_CACHE -> {
                if (!isGateActiveOrStarting) {
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                serviceScope.launch {
                    tunnelMutex.withLock {
                        val handle = engineHandle.get()
                        if (handle != 0L) {
                            NativeBridge.flushCache(handle)
                        }
                    }
                }
                return START_STICKY
            }
            ACTION_SET_UI_ACTIVE -> {
                val active = intent.getBooleanExtra(EXTRA_UI_ACTIVE, false)
                val forceNotificationRefresh = intent.getBooleanExtra(EXTRA_FORCE_NOTIFICATION_REFRESH, false)
                isUiBound.set(active)
                if (!isGateActiveOrStarting) {
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                if (active && isRunning.get()) {
                    serviceScope.launch {
                        val handle = engineHandle.get()
                        if (handle != 0L && isRunning.get()) {
                            drainAndPublishStats(
                                handle,
                                maxEvents = 256,
                                forceNotification = forceNotificationRefresh
                            )
                        }
                    }
                } else if (forceNotificationRefresh && isPaused.get()) {
                    serviceScope.launch {
                        postNotificationIfChanged(
                            paused = true,
                            resumeEpochMs = pauseResumeEpochMs,
                            blockedToday = 0L,
                            force = true
                        )
                    }
                }
                return START_STICKY
            }
            else -> {
                // System restart (Always-on VPN)
                pendingStartCount.incrementAndGet()
                serviceScope.launch {
                    try {
                        startGate(resolveConfig(null))
                    } finally {
                        pendingStartCount.decrementAndGet()
                    }
                }
                return START_STICKY
            }
        }
    }

    override fun protectFd(fd: Int): Boolean = protect(fd)

    private suspend fun resolveConfig(intent: Intent?): NullgateConfig {
        val raw = intent?.getStringExtra(EXTRA_CONFIG_JSON)
        if (!raw.isNullOrBlank()) {
            val parsed = NullgateConfig.fromJson(raw).getOrNull()
            if (parsed != null) return parsed
        }
        // Always prefer fresh atomic cross-process snapshot on disk over stale in-process caches
        PreferencesStore.readCrossProcessSnapshot(applicationContext)?.let { return it }
        return preferencesStore.currentConfig()
    }

    private suspend fun startGate(explicitConfig: NullgateConfig? = null) = tunnelMutex.withLock {
        if (isRunning.get() && !isPaused.get()) {
            publishRuntimeState(STATE_ARMED, 0L)
            return@withLock
        }

        pauseTimerJob?.cancel()
        pauseTimerJob = null
        isPaused.set(false)
        pauseResumeEpochMs = 0L

        val config = explicitConfig ?: resolveConfig(null)
        activityLoggingEnabled = config.activityLoggingEnabled
        val initialBlocked24h = runCatching {
            database.queryLogDao().getCountsSince(System.currentTimeMillis() - 86_400_000L).blockedCount
        }.getOrDefault(0L)
        lastBlockedTodayCount = initialBlocked24h
        startForegroundCompat(
            currentNotificationContent(
                paused = false,
                resumeEpochMs = 0L,
                blockedToday = initialBlocked24h
            )
        )

        val plan = planSplitTunnel(config, packageName)
        val pfd = establishTunnel(plan)
        if (pfd == null) {
            publishRuntimeState(STATE_OFF, 0L)
            stopSelf()
            return@withLock
        }
        tunInterface = pfd
        appliedSplitPlan = plan

        val ngdbFile = File(filesDir, FilterSyncWorker.NGDB_FILENAME)
        val ngdbPath = if (ngdbFile.exists()) ngdbFile.absolutePath else ""
        val configJson = NativeBridge.json.encodeToString(config.toEngineConfigDto())

        val handle = NativeBridge.createEngine(ngdbPath, configJson)
        if (handle == 0L) {
            closeTunnel()
            appliedSplitPlan = null
            appliedEngineConfigJson = null
            publishRuntimeState(STATE_OFF, 0L)
            stopSelf()
            return@withLock
        }
        engineHandle.set(handle)
        appliedEngineConfigJson = configJson
        isRunning.set(true)

        registerNetworkCallback()
        startAnalyticsBatchLoop()

        launchVpnLoopThread(handle, pfd.fd)
        drainAndPublishStats(handle, maxEvents = 0)
        publishRuntimeState(STATE_ARMED, 0L)
    }

    /**
     * Re-establishes `tun0` with updated per-app split-tunnel rules while keeping the native Rust
     * [engineHandle] (mmap `.ngdb` + LRU DNS cache + analytics) warm in memory.
     */
    private suspend fun rebuildTunnel(config: NullgateConfig) = tunnelMutex.withLock {
        activityLoggingEnabled = config.activityLoggingEnabled
        var handle = engineHandle.get()
        if (!isRunning.get() || isPaused.get() || handle == 0L) return@withLock

        val nextPlan = planSplitTunnel(config, packageName)
        val dtoJson = NativeBridge.json.encodeToString(config.toEngineConfigDto())
        if (nextPlan == appliedSplitPlan) {
            if (dtoJson != appliedEngineConfigJson) {
                NativeBridge.updateConfig(handle, dtoJson)
                appliedEngineConfigJson = dtoJson
            }
            return@withLock
        }

        // Invalidate the outgoing session before stopping the epoll loop so its `finally` block
        // recognizes an intentional warm rebuild and never clears `isRunning`.
        tunnelSessionId.incrementAndGet()

        // Stop epoll loop and wait past upstream timeout (3s) so two loops never contend on one handle
        NativeBridge.stopVpnLoop(handle)
        val oldThread = vpnLoopThread
        runCatching { oldThread?.join(5_000L) }
        vpnLoopThread = null
        closeTunnel()

        // Defensive fallback: if an old worker thread was still unwinding, open a fresh engine handle
        if (oldThread?.isAlive == true) {
            engineHandle.set(0L)
            NativeBridge.destroyEngine(handle)
            val ngdbFile = File(filesDir, FilterSyncWorker.NGDB_FILENAME)
            val ngdbPath = if (ngdbFile.exists()) ngdbFile.absolutePath else ""
            handle = NativeBridge.createEngine(ngdbPath, dtoJson)
            if (handle == 0L) {
                tearDownTunnelAndEngineLocked()
                publishRuntimeState(STATE_OFF, 0L)
                stopSelf()
                return@withLock
            }
            engineHandle.set(handle)
            appliedEngineConfigJson = dtoJson
        } else if (dtoJson != appliedEngineConfigJson) {
            // Apply engine config only after old loop stopped so we never wake TOKEN_CMD on shutdown
            NativeBridge.updateConfig(handle, dtoJson)
            appliedEngineConfigJson = dtoJson
        }

        val newPfd = establishTunnel(nextPlan)
        if (newPfd == null) {
            tearDownTunnelAndEngineLocked()
            publishRuntimeState(STATE_OFF, 0L)
            stopSelf()
            return@withLock
        }

        tunInterface = newPfd
        appliedSplitPlan = nextPlan
        isRunning.set(true)
        if (analyticsJob?.isActive != true) {
            startAnalyticsBatchLoop()
        }
        launchVpnLoopThread(handle, newPfd.fd)
    }

    private fun launchVpnLoopThread(handle: Long, tunFd: Int) {
        val sessionId = tunnelSessionId.incrementAndGet()
        vpnLoopThread = thread(name = "nullgate-epoll-loop", isDaemon = false) {
            try {
                NativeBridge.startVpnLoop(handle, tunFd, this@NullgateVpnService)
            } finally {
                if (
                    tunnelSessionId.get() == sessionId &&
                    isRunning.get() &&
                    !isPaused.get() &&
                    engineHandle.get() == handle &&
                    tunInterface?.fd == tunFd
                ) {
                    // Unexpected exit of the active session — clean up gracefully
                    isRunning.set(false)
                    publishRuntimeState(STATE_OFF, 0L)
                }
            }
        }
    }

    private suspend fun pauseGate(durationMinutes: Int) = tunnelMutex.withLock {
        tearDownTunnelAndEngineLocked()
        isPaused.set(true)
        isRunning.set(false)

        val resumeAt = if (durationMinutes > 0) {
            System.currentTimeMillis() + durationMinutes * 60_000L
        } else {
            0L // Until manual resume / restart
        }
        pauseResumeEpochMs = resumeAt

        startForegroundCompat(
            currentNotificationContent(
                paused = true,
                resumeEpochMs = resumeAt,
                blockedToday = 0L
            )
        )
        publishRuntimeState(STATE_PAUSED, resumeAt)

        pauseTimerJob?.cancel()
        if (resumeAt > 0L) {
            pauseTimerJob = serviceScope.launch {
                val waitMs = (resumeAt - System.currentTimeMillis()).coerceAtLeast(0L)
                delay(waitMs)
                if (isActive && isPaused.get()) {
                    startGate(resolveConfig(null))
                }
            }
        }
    }

    private suspend fun resumeGate(explicitConfig: NullgateConfig? = null) {
        startGate(explicitConfig)
    }

    private suspend fun stopGate() = tunnelMutex.withLock {
        pauseTimerJob?.cancel()
        pauseTimerJob = null
        isPaused.set(false)
        pauseResumeEpochMs = 0L
        tearDownTunnelAndEngineLocked()
        lastPostedNotification = null
        publishRuntimeState(STATE_OFF, 0L)
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun tearDownTunnelAndEngineLocked() {
        tunnelSessionId.incrementAndGet()
        isRunning.set(false)
        appliedSplitPlan = null
        appliedEngineConfigJson = null
        analyticsJob?.cancel()
        analyticsJob = null
        unregisterNetworkCallback()

        val handle = engineHandle.getAndSet(0L)
        if (handle != 0L) {
            NativeBridge.stopVpnLoop(handle)
            runCatching { vpnLoopThread?.join(5_000L) }
            vpnLoopThread = null
            NativeBridge.destroyEngine(handle)
        }
        closeTunnel()
    }

    private fun closeTunnel() {
        runCatching { tunInterface?.close() }
        tunInterface = null
    }

    /**
     * Configures a DNS-only TUN device so non-DNS app traffic stays natively in the Linux kernel
     * with zero userspace copy overhead.
     */
    private fun establishTunnel(plan: SplitTunnelPlan): ParcelFileDescriptor? {
        return try {
            val builder = Builder()
                .setSession("Nullgate DNS")
                .setMtu(1500)
                // IPv4 TUN + Virtual DNS resolver
                .addAddress(VPN_IPV4_ADDRESS, 30)
                .addDnsServer(VPN_IPV4_DNS)
                .addRoute(VPN_IPV4_DNS, 32)
                // IPv6 TUN + Virtual DNS resolver
                .addAddress(VPN_IPV6_ADDRESS, 126)
                .addDnsServer(VPN_IPV6_DNS)
                .addRoute(VPN_IPV6_DNS, 128)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                builder.setMetered(false)
            }
            // Track Android's active default network seamlessly across Wi-Fi <-> Cellular handoffs
            builder.setUnderlyingNetworks(null)

            when (plan) {
                is SplitTunnelPlan.DisallowApps -> {
                    for (pkg in plan.packages) {
                        try {
                            builder.addDisallowedApplication(pkg)
                        } catch (_: PackageManager.NameNotFoundException) {
                            // App uninstalled — ignore safely
                        }
                    }
                }

                is SplitTunnelPlan.AllowOnlyApps -> {
                    var addedCount = 0
                    for (pkg in plan.packages) {
                        if (pkg == packageName) continue
                        try {
                            builder.addAllowedApplication(pkg)
                            addedCount++
                        } catch (_: PackageManager.NameNotFoundException) {
                            // App uninstalled — ignore safely
                        }
                    }
                    // If every selected package was uninstalled, exclude Nullgate so we never loop
                    if (addedCount == 0) {
                        runCatching { builder.addDisallowedApplication(packageName) }
                    }
                }
            }

            builder.establish()
        } catch (_: Exception) {
            null
        }
    }

    private fun registerNetworkCallback() {
        unregisterNetworkCallback()
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()

        val callback = object : ConnectivityManager.NetworkCallback() {
            private var lastNetwork: Network? = null
            private var lastTransportBits: Int = 0
            private var lastLinkSignature: String? = null
            private var lastCaptivePortal: Boolean = false

            private fun transportBits(caps: NetworkCapabilities?): Int {
                if (caps == null) return 0
                var bits = 0
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) bits = bits or 1
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) bits = bits or 2
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) bits = bits or 4
                return bits
            }

            private fun notifyNetworkHandoff() {
                val handle = engineHandle.get()
                if (handle != 0L) {
                    NativeBridge.onNetworkChanged(handle)
                }
            }

            override fun onAvailable(network: Network) {
                if (lastNetwork != null && lastNetwork != network) {
                    notifyNetworkHandoff()
                }
                lastNetwork = network
                lastLinkSignature = null
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                val bits = transportBits(networkCapabilities)
                if (lastTransportBits != 0 && bits != 0 && bits != lastTransportBits) {
                    notifyNetworkHandoff()
                }
                if (bits != 0) {
                    lastTransportBits = bits
                }
                val isCaptive = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)
                if (isCaptive != lastCaptivePortal) {
                    lastCaptivePortal = isCaptive
                    if (isRunning.get() && !isPaused.get()) {
                        serviceScope.launch {
                            postNotificationIfChanged(
                                paused = false,
                                resumeEpochMs = 0L,
                                blockedToday = lastBlockedTodayCount
                            )
                        }
                    }
                }
            }

            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                val sig = linkProperties.linkAddresses
                    .mapNotNull { it.address?.hostAddress }
                    .sorted()
                    .joinToString(",")
                if (lastLinkSignature != null && sig != lastLinkSignature) {
                    notifyNetworkHandoff()
                }
                lastLinkSignature = sig
            }

            override fun onLost(network: Network) {
                if (network == lastNetwork) {
                    lastNetwork = null
                    lastLinkSignature = null
                }
                notifyNetworkHandoff()
            }
        }
        networkCallback = callback
        runCatching { cm.registerNetworkCallback(req, callback) }
    }

    private fun unregisterNetworkCallback() {
        val cb = networkCallback ?: return
        networkCallback = null
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        runCatching { cm.unregisterNetworkCallback(cb) }
    }

    /**
     * Batched JNI telemetry pull: drains every 2.5 seconds when UI is visible or every 60 seconds
     * in headless background mode — ZERO per-query JNI transitions!
     */
    private fun startAnalyticsBatchLoop() {
        analyticsJob?.cancel()
        analyticsJob = serviceScope.launch {
            var firstTick = true
            while (isActive && isRunning.get()) {
                val intervalMs = when {
                    firstTick && isUiBound.get() -> 1_200L
                    isUiBound.get() -> 2_500L
                    else -> 60_000L
                }
                firstTick = false
                delay(intervalMs)
                val handle = engineHandle.get()
                if (handle == 0L) continue
                drainAndPublishStats(handle, maxEvents = 256)
            }
        }
    }

    private suspend fun drainAndPublishStats(
        handle: Long,
        maxEvents: Int,
        forceNotification: Boolean = false
    ) {
        val raw = NativeBridge.drainAnalyticsJson(handle, maxEvents)
        val snapshot = runCatching {
            NativeBridge.json.decodeFromString<AnalyticsSnapshotDto>(raw)
        }.getOrNull() ?: return

        val pssKib = runCatching {
            val memInfo = Debug.MemoryInfo()
            Debug.getMemoryInfo(memInfo)
            memInfo.totalPss.toLong()
        }.getOrDefault(0L)
        val reportedMemKib = if (pssKib > 0L) pssKib else snapshot.processRssKib
        writeLiveStatsSnapshot(
            applicationContext,
            snapshot.copy(processRssKib = reportedMemKib, events = emptyList())
        )

        if (activityLoggingEnabled && snapshot.events.isNotEmpty()) {
            val entities = snapshot.events.map { evt ->
                QueryLogEntity(
                    timestampMs = evt.tsMs,
                    domain = evt.domain,
                    qtype = qtypeToLabel(evt.qtype),
                    outcome = evt.outcome,
                    listId = evt.listId,
                    listName = evt.listName,
                    latencyUs = evt.latencyUs,
                    uid = evt.uid
                )
            }
            database.queryLogDao().insertAll(entities)
            database.queryLogDao().trimToCapacity(25_000)
        }

        if (snapshot.hourly24h.isNotEmpty()) {
            val currentHourEpoch = System.currentTimeMillis() / 3_600_000L
            val currentUtcHour = ((currentHourEpoch % 24L) + 24L).toInt() % 24
            val rollups = snapshot.hourly24h.map { bucket ->
                val utcHour = bucket.hour.coerceIn(0, 23)
                val hoursAgo = (currentUtcHour - utcHour + 24) % 24
                HourlyRollupEntity(
                    hourEpoch = currentHourEpoch - hoursAgo,
                    blockedCount = bucket.blocked,
                    cachedCount = bucket.cached,
                    allowedCount = bucket.allowed
                )
            }
            database.hourlyRollupDao().upsertAll(rollups)
            database.hourlyRollupDao().trimOlderThan(currentHourEpoch - 24L * 30L)
        }

        val persistedBlocked24h = runCatching {
            database.queryLogDao().getCountsSince(System.currentTimeMillis() - 86_400_000L).blockedCount
        }.getOrDefault(0L)
        val notificationBlockedToday = maxOf(snapshot.blockedQueries, persistedBlocked24h)
        lastBlockedTodayCount = notificationBlockedToday

        postNotificationIfChanged(
            paused = isPaused.get(),
            resumeEpochMs = pauseResumeEpochMs,
            blockedToday = notificationBlockedToday,
            force = forceNotification
        )
    }

    private fun currentNotificationContent(
        paused: Boolean,
        resumeEpochMs: Long,
        blockedToday: Long
    ): NotificationContent {
        val privateDnsConflict = !paused && SystemTrustChecks.checkPrivateDns(this).isConflict
        val captivePortal = !paused && SystemTrustChecks.isCaptivePortalDetected(this)
        return resolveNotificationContent(
            paused = paused,
            resumeEpochMs = resumeEpochMs,
            blockedToday = blockedToday,
            privateDnsConflict = privateDnsConflict,
            captivePortal = captivePortal
        )
    }

    private fun postNotificationIfChanged(
        paused: Boolean,
        resumeEpochMs: Long,
        blockedToday: Long,
        force: Boolean = false
    ) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (!nm.areNotificationsEnabled()) {
            lastPostedNotification = null
            return
        }
        val content = currentNotificationContent(paused, resumeEpochMs, blockedToday)
        if (!force && content == lastPostedNotification) return
        nm.notify(NOTIFICATION_ID, buildNotification(content))
        lastPostedNotification = content
    }

    private fun startForegroundCompat(content: NotificationContent) {
        val notification = buildNotification(content)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        lastPostedNotification = if (nm?.areNotificationsEnabled() == true) content else null
    }

    private fun buildNotification(content: NotificationContent): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qs_tile)
            .setContentTitle(content.title)
            .setContentText(content.text)
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)

        if (content.paused) {
            val resumeIntent = Intent(this, NullgateVpnService::class.java).setAction(ACTION_RESUME)
            val resumePending = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                PendingIntent.getForegroundService(
                    this,
                    1,
                    resumeIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            } else {
                PendingIntent.getService(
                    this,
                    1,
                    resumeIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }
            builder.addAction(0, "Resume", resumePending)
        } else {
            val pausePending = PendingIntent.getService(
                this,
                2,
                Intent(this, NullgateVpnService::class.java)
                    .setAction(ACTION_PAUSE)
                    .putExtra(EXTRA_PAUSE_MINUTES, 15),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Pause 15m", pausePending)
        }

        return builder.build()
    }

    private fun publishRuntimeState(state: String, pauseUntilMs: Long) {
        val prefs = getSharedPreferences(RUNTIME_PREFS, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_GATE_STATE, state)
            .putLong(KEY_PAUSE_UNTIL_MS, pauseUntilMs)
            .apply()

        writeCrossProcessRuntimeState(
            applicationContext,
            VpnRuntimeSnapshot(
                state = state,
                pauseUntilMs = pauseUntilMs,
                updatedAtMs = System.currentTimeMillis()
            )
        )

        sendBroadcast(
            Intent(ACTION_STATE_CHANGED)
                .setPackage(packageName)
                .putExtra(EXTRA_GATE_STATE, state)
                .putExtra(EXTRA_PAUSE_UNTIL_MS, pauseUntilMs)
        )

        runCatching {
            TileService.requestListeningState(
                applicationContext,
                android.content.ComponentName(applicationContext, NullgateTileService::class.java)
            )
        }
    }

    override fun onRevoke() {
        serviceScope.launch {
            stopGate()
            stopSelf()
        }
        super.onRevoke()
    }

    override fun onDestroy() {
        // Non-blocking immediate signal to unwind native epoll loop cleanly without risking Main ANR
        tunnelSessionId.incrementAndGet()
        val handle = engineHandle.getAndSet(0L)
        isRunning.set(false)
        isPaused.set(false)
        lastPostedNotification = null
        publishRuntimeState(STATE_OFF, 0L)
        if (handle != 0L) {
            NativeBridge.stopVpnLoop(handle)
            val threadToJoin = vpnLoopThread
            vpnLoopThread = null
            thread(name = "nullgate-destroy-cleanup", isDaemon = true) {
                runCatching { threadToJoin?.join(2_000L) }
                NativeBridge.destroyEngine(handle)
            }
        }
        closeTunnel()
        unregisterNetworkCallback()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val VPN_IPV4_ADDRESS = "10.111.222.1"
        const val VPN_IPV4_DNS = "10.111.222.2"
        const val VPN_IPV6_ADDRESS = "fd00:111:222::1"
        const val VPN_IPV6_DNS = "fd00:111:222::2"

        const val NOTIFICATION_CHANNEL_ID = "nullgate_vpn_status"
        const val NOTIFICATION_ID = 1001

        const val ACTION_START = "dev.nullgate.app.action.START"
        const val ACTION_STOP = "dev.nullgate.app.action.STOP"
        const val ACTION_PAUSE = "dev.nullgate.app.action.PAUSE"
        const val ACTION_RESUME = "dev.nullgate.app.action.RESUME"
        const val ACTION_RELOAD_DB = "dev.nullgate.app.action.RELOAD_DB"
        const val ACTION_UPDATE_CONFIG = "dev.nullgate.app.action.UPDATE_CONFIG"
        const val ACTION_REBUILD_TUN = "dev.nullgate.app.action.REBUILD_TUN"
        const val ACTION_FLUSH_CACHE = "dev.nullgate.app.action.FLUSH_CACHE"
        const val ACTION_SET_UI_ACTIVE = "dev.nullgate.app.action.SET_UI_ACTIVE"
        const val ACTION_STATE_CHANGED = "dev.nullgate.app.action.STATE_CHANGED"

        const val EXTRA_PAUSE_MINUTES = "extra_pause_minutes"
        const val EXTRA_NGDB_PATH = "extra_ngdb_path"
        const val EXTRA_CONFIG_JSON = "extra_config_json"
        const val EXTRA_UI_ACTIVE = "extra_ui_active"
        const val EXTRA_FORCE_NOTIFICATION_REFRESH = "extra_force_notification_refresh"
        const val EXTRA_GATE_STATE = "extra_gate_state"
        const val EXTRA_PAUSE_UNTIL_MS = "extra_pause_until_ms"

        const val RUNTIME_PREFS = "nullgate_runtime_state"
        const val KEY_GATE_STATE = "gate_state"
        const val KEY_PAUSE_UNTIL_MS = "pause_until_ms"

        const val STATE_OFF = "off"
        const val STATE_ARMED = "armed"
        const val STATE_PAUSED = "paused"

        private const val RUNTIME_SNAPSHOT_FILENAME = "nullgate_runtime_state.json"
        private const val LIVE_STATS_FILENAME = "nullgate_live_stats.json"

        fun writeLiveStatsSnapshot(context: Context, snapshot: AnalyticsSnapshotDto) {
            runCatching {
                val target = File(context.filesDir, LIVE_STATS_FILENAME)
                val tmp = File(context.filesDir, "$LIVE_STATS_FILENAME.tmp")
                val payload = NativeBridge.json.encodeToString(snapshot).toByteArray(Charsets.UTF_8)
                FileOutputStream(tmp).use { out ->
                    out.write(payload)
                    out.flush()
                    runCatching { out.fd.sync() }
                }
                if (!tmp.renameTo(target)) {
                    target.writeBytes(payload)
                    tmp.delete()
                }
            }
        }

        fun readLiveStatsSnapshot(context: Context): AnalyticsSnapshotDto? {
            return runCatching {
                val file = File(context.filesDir, LIVE_STATS_FILENAME)
                if (!file.exists()) return null
                NativeBridge.json.decodeFromString<AnalyticsSnapshotDto>(file.readText(Charsets.UTF_8))
            }.getOrNull()
        }

        fun writeCrossProcessRuntimeState(context: Context, snapshot: VpnRuntimeSnapshot) {
            runCatching {
                val target = File(context.filesDir, RUNTIME_SNAPSHOT_FILENAME)
                val tmp = File(context.filesDir, "$RUNTIME_SNAPSHOT_FILENAME.tmp")
                val payload = NativeBridge.json.encodeToString(snapshot).toByteArray(Charsets.UTF_8)
                FileOutputStream(tmp).use { out ->
                    out.write(payload)
                    out.flush()
                    runCatching { out.fd.sync() }
                }
                if (!tmp.renameTo(target)) {
                    target.writeBytes(payload)
                    tmp.delete()
                }
            }
        }

        fun readCrossProcessRuntimeState(context: Context): VpnRuntimeSnapshot {
            return runCatching {
                val file = File(context.filesDir, RUNTIME_SNAPSHOT_FILENAME)
                if (!file.exists()) return VpnRuntimeSnapshot()
                NativeBridge.json.decodeFromString<VpnRuntimeSnapshot>(file.readText(Charsets.UTF_8))
            }.getOrDefault(VpnRuntimeSnapshot())
        }

        fun hasActiveVpnTransport(context: Context): Boolean {
            return runCatching {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                    ?: return false
                @Suppress("DEPRECATION")
                cm.allNetworks.any { network ->
                    cm.getNetworkCapabilities(network)
                        ?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
                }
            }.getOrDefault(false)
        }

        fun resolveCurrentGateStatus(context: Context): ResolvedGateStatus {
            val permissionGranted = runCatching { VpnService.prepare(context) == null }.getOrDefault(false)
            val vpnTransportUp = hasActiveVpnTransport(context)
            val snapshot = readCrossProcessRuntimeState(context)
            return resolveHonestGateStatus(
                vpnPermissionGranted = permissionGranted,
                hasActiveVpnTransport = vpnTransportUp,
                snapshot = snapshot,
                nowMs = System.currentTimeMillis(),
                uptimeMs = SystemClock.elapsedRealtime()
            )
        }

        fun ensureNotificationChannel(context: Context) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (nm.getNotificationChannel(NOTIFICATION_CHANNEL_ID) != null) return
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                context.getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.notification_channel_desc)
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }
}

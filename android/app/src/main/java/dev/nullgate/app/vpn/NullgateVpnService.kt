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
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

/**
 * Headless DNS filtering VPN service running inside its own `:vpn` process
 * (`android:process=":vpn"`). When the user leaves the UI, Android can reclaim the entire
 * UI/Compose process while `:vpn` stays ultra-compact (~18–25 MiB RSS).
 */
class NullgateVpnService : VpnService(), VpnSocketProtector {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var preferencesStore: PreferencesStore
    private lateinit var database: NullgateDatabase

    private val engineHandle = AtomicLong(0L)
    private val isRunning = AtomicBoolean(false)
    private val isPaused = AtomicBoolean(false)
    private val isUiBound = AtomicBoolean(false)

    @Volatile
    private var tunInterface: ParcelFileDescriptor? = null

    @Volatile
    private var vpnLoopThread: Thread? = null

    @Volatile
    private var pauseResumeEpochMs: Long = 0L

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
        when (intent?.action) {
            ACTION_START -> {
                serviceScope.launch { startGate() }
            }
            ACTION_STOP -> {
                stopGate()
                stopSelf()
            }
            ACTION_PAUSE -> {
                val minutes = intent.getIntExtra(EXTRA_PAUSE_MINUTES, 15)
                serviceScope.launch { pauseGate(minutes) }
            }
            ACTION_RESUME -> {
                serviceScope.launch { resumeGate() }
            }
            ACTION_RELOAD_DB -> {
                val path = intent.getStringExtra(EXTRA_NGDB_PATH)
                    ?: File(filesDir, FilterSyncWorker.NGDB_FILENAME).absolutePath
                val handle = engineHandle.get()
                if (handle != 0L) {
                    NativeBridge.reloadDb(handle, path)
                }
            }
            ACTION_UPDATE_CONFIG -> {
                serviceScope.launch {
                    val config = preferencesStore.currentConfig()
                    val handle = engineHandle.get()
                    if (handle != 0L) {
                        val dtoJson = NativeBridge.json.encodeToString(config.toEngineConfigDto())
                        NativeBridge.updateConfig(handle, dtoJson)
                    }
                }
            }
            ACTION_FLUSH_CACHE -> {
                val handle = engineHandle.get()
                if (handle != 0L) {
                    NativeBridge.flushCache(handle)
                }
            }
            ACTION_SET_UI_ACTIVE -> {
                val active = intent.getBooleanExtra(EXTRA_UI_ACTIVE, false)
                isUiBound.set(active)
            }
            else -> {
                // System restart (Always-on VPN)
                serviceScope.launch { startGate() }
            }
        }
        return START_STICKY
    }

    override fun protectFd(fd: Int): Boolean = protect(fd)

    private suspend fun startGate() {
        if (isRunning.get() && !isPaused.get()) {
            publishRuntimeState(STATE_ARMED, 0L)
            return
        }

        pauseTimerJob?.cancel()
        pauseTimerJob = null
        isPaused.set(false)
        pauseResumeEpochMs = 0L

        val config = preferencesStore.currentConfig()
        startForegroundCompat(buildNotification(paused = false, resumeEpochMs = 0L, blockedToday = 0L))

        val pfd = establishTunnel(config)
        if (pfd == null) {
            publishRuntimeState(STATE_OFF, 0L)
            stopSelf()
            return
        }
        tunInterface = pfd

        val ngdbFile = File(filesDir, FilterSyncWorker.NGDB_FILENAME)
        val ngdbPath = if (ngdbFile.exists()) ngdbFile.absolutePath else ""
        val configJson = NativeBridge.json.encodeToString(config.toEngineConfigDto())

        val handle = NativeBridge.createEngine(ngdbPath, configJson)
        if (handle == 0L) {
            closeTunnel()
            publishRuntimeState(STATE_OFF, 0L)
            stopSelf()
            return
        }
        engineHandle.set(handle)
        isRunning.set(true)

        registerNetworkCallback()
        startAnalyticsBatchLoop()

        val tunFd = pfd.fd
        vpnLoopThread = thread(name = "nullgate-epoll-loop", isDaemon = false) {
            try {
                NativeBridge.startVpnLoop(handle, tunFd, this@NullgateVpnService)
            } finally {
                if (isRunning.get() && !isPaused.get()) {
                    // Unexpected exit — clean up gracefully
                    isRunning.set(false)
                }
            }
        }

        publishRuntimeState(STATE_ARMED, 0L)
    }

    private suspend fun pauseGate(durationMinutes: Int) {
        tearDownTunnelAndEngine()
        isPaused.set(true)
        isRunning.set(false)

        val resumeAt = if (durationMinutes > 0) {
            System.currentTimeMillis() + durationMinutes * 60_000L
        } else {
            0L // Until manual resume / restart
        }
        pauseResumeEpochMs = resumeAt

        startForegroundCompat(buildNotification(paused = true, resumeEpochMs = resumeAt, blockedToday = 0L))
        publishRuntimeState(STATE_PAUSED, resumeAt)

        pauseTimerJob?.cancel()
        if (resumeAt > 0L) {
            pauseTimerJob = serviceScope.launch {
                val waitMs = (resumeAt - System.currentTimeMillis()).coerceAtLeast(0L)
                delay(waitMs)
                if (isActive && isPaused.get()) {
                    startGate()
                }
            }
        }
    }

    private suspend fun resumeGate() {
        startGate()
    }

    private fun stopGate() {
        pauseTimerJob?.cancel()
        pauseTimerJob = null
        isPaused.set(false)
        pauseResumeEpochMs = 0L
        tearDownTunnelAndEngine()
        publishRuntimeState(STATE_OFF, 0L)
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun tearDownTunnelAndEngine() {
        isRunning.set(false)
        analyticsJob?.cancel()
        analyticsJob = null
        unregisterNetworkCallback()

        val handle = engineHandle.getAndSet(0L)
        if (handle != 0L) {
            NativeBridge.stopVpnLoop(handle)
            runCatching { vpnLoopThread?.join(1500L) }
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
    private fun establishTunnel(config: NullgateConfig): ParcelFileDescriptor? {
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

            // Always exclude Nullgate itself to prevent any routing loop
            runCatching { builder.addDisallowedApplication(packageName) }

            // Per-app Split Tunnel bypass
            for (pkg in config.bypassedPackages) {
                if (pkg.isNotBlank() && pkg != packageName) {
                    try {
                        builder.addDisallowedApplication(pkg)
                    } catch (_: PackageManager.NameNotFoundException) {
                        // App uninstalled — ignore safely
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
            .build()

        val callback = object : ConnectivityManager.NetworkCallback() {
            private var lastNetwork: Network? = null

            override fun onAvailable(network: Network) {
                if (lastNetwork != null && lastNetwork != network) {
                    val handle = engineHandle.get()
                    if (handle != 0L) {
                        NativeBridge.onNetworkChanged(handle)
                    }
                }
                lastNetwork = network
            }

            override fun onLost(network: Network) {
                val handle = engineHandle.get()
                if (handle != 0L) {
                    NativeBridge.onNetworkChanged(handle)
                }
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
     * Batched JNI telemetry pull: drains every 3 seconds when UI is visible or every 60 seconds
     * in headless background mode — ZERO per-query JNI transitions!
     */
    private fun startAnalyticsBatchLoop() {
        analyticsJob?.cancel()
        analyticsJob = serviceScope.launch {
            while (isActive && isRunning.get()) {
                val intervalMs = if (isUiBound.get()) 3_000L else 60_000L
                delay(intervalMs)
                val handle = engineHandle.get()
                if (handle == 0L) continue

                val raw = NativeBridge.drainAnalyticsJson(handle, 256)
                val snapshot = runCatching {
                    NativeBridge.json.decodeFromString<AnalyticsSnapshotDto>(raw)
                }.getOrNull() ?: continue

                if (snapshot.events.isNotEmpty()) {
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
                    val rollups = snapshot.hourly24h.map { bucket ->
                        HourlyRollupEntity(
                            hourEpoch = currentHourEpoch - (23 - bucket.hour.coerceIn(0, 23)),
                            blockedCount = bucket.blocked,
                            cachedCount = bucket.cached,
                            allowedCount = bucket.allowed
                        )
                    }
                    database.hourlyRollupDao().upsertAll(rollups)
                    database.hourlyRollupDao().trimOlderThan(currentHourEpoch - 24L * 30L)
                }

                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.notify(
                    NOTIFICATION_ID,
                    buildNotification(
                        paused = isPaused.get(),
                        resumeEpochMs = pauseResumeEpochMs,
                        blockedToday = snapshot.blockedQueries
                    )
                )
            }
        }
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(
        paused: Boolean,
        resumeEpochMs: Long,
        blockedToday: Long
    ): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = if (paused) "Nullgate paused" else "Nullgate armed · Local DNS"
        val text = if (paused) {
            if (resumeEpochMs > 0L) {
                val minsLeft = ((resumeEpochMs - System.currentTimeMillis()).coerceAtLeast(0L) / 60_000L) + 1
                "Filtering suspended · Resumes in ${minsLeft}m"
            } else {
                "Filtering suspended until resumed"
            }
        } else {
            val privateDns = SystemTrustChecks.checkPrivateDns(this)
            when {
                privateDns.isConflict -> "Private DNS conflict detected · Tap to fix"
                blockedToday > 0L -> "%,d blocked · 100%% on-device".format(blockedToday)
                else -> "Filtering on-device · Zero remote VPN"
            }
        }

        val builder = NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qs_tile)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)

        if (paused) {
            val resumePending = PendingIntent.getService(
                this,
                1,
                Intent(this, NullgateVpnService::class.java).setAction(ACTION_RESUME),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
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
        stopGate()
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        tearDownTunnelAndEngine()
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
        const val ACTION_FLUSH_CACHE = "dev.nullgate.app.action.FLUSH_CACHE"
        const val ACTION_SET_UI_ACTIVE = "dev.nullgate.app.action.SET_UI_ACTIVE"
        const val ACTION_STATE_CHANGED = "dev.nullgate.app.action.STATE_CHANGED"

        const val EXTRA_PAUSE_MINUTES = "extra_pause_minutes"
        const val EXTRA_NGDB_PATH = "extra_ngdb_path"
        const val EXTRA_UI_ACTIVE = "extra_ui_active"
        const val EXTRA_GATE_STATE = "extra_gate_state"
        const val EXTRA_PAUSE_UNTIL_MS = "extra_pause_until_ms"

        const val RUNTIME_PREFS = "nullgate_runtime_state"
        const val KEY_GATE_STATE = "gate_state"
        const val KEY_PAUSE_UNTIL_MS = "pause_until_ms"

        const val STATE_OFF = "off"
        const val STATE_ARMED = "armed"
        const val STATE_PAUSED = "paused"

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

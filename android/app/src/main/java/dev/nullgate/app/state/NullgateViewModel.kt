package dev.nullgate.app.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import dev.nullgate.app.data.AppFilterMode
import dev.nullgate.app.data.AutoSyncInterval
import dev.nullgate.app.data.BlockMode
import dev.nullgate.app.data.CustomRuleEntity
import dev.nullgate.app.data.DbCompileMeta
import dev.nullgate.app.data.FilterListEntity
import dev.nullgate.app.data.FilterSyncMode
import dev.nullgate.app.data.HourlyRollupEntity
import dev.nullgate.app.data.InstalledAppsSource
import dev.nullgate.app.data.NullgateBackupCodec
import dev.nullgate.app.data.NullgateConfig
import dev.nullgate.app.data.NullgateDatabase
import dev.nullgate.app.data.ParsedNullgateBackup
import dev.nullgate.app.data.PreferencesStore
import dev.nullgate.app.data.QueryLogEntity
import dev.nullgate.app.data.SampleTelemetry
import dev.nullgate.app.data.SuggestedFilterCatalog
import dev.nullgate.app.data.SuggestedFilterList
import dev.nullgate.app.data.ThemeMode
import dev.nullgate.app.data.UpstreamPreset
import dev.nullgate.app.vpn.AnalyticsSnapshotDto
import dev.nullgate.app.vpn.DomainLookupResultDto
import dev.nullgate.app.vpn.HourlyBucketDto
import dev.nullgate.app.vpn.NativeBridge
import dev.nullgate.app.vpn.PrivateDnsStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Pure reactive state container for Nullgate. Can run backed by DataStore/Room in production
 * or cleanly in-memory inside JVM unit tests and Robolectric Compose screenshot tests.
 */
class NullgateViewModel(
    private val preferencesStore: PreferencesStore? = null,
    private val installedAppsSource: InstalledAppsSource? = null,
    private val database: NullgateDatabase? = null,
    private val onConfigApplied: ((config: NullgateConfig, rebuildTunnel: Boolean) -> Unit)? = null,
    private val onSyncRequested: ((mode: FilterSyncMode) -> Unit)? = null,
    private val onSyncScheduleChanged: ((interval: AutoSyncInterval, wifiOnly: Boolean) -> Unit)? = null,
    private val onReadLiveStats: (() -> Pair<AnalyticsSnapshotDto?, DbCompileMeta?>)? = null,
    private val onLookupDomainNative: ((String) -> DomainLookupResultDto?)? = null,
    private val onSeedFilterLists: (suspend (NullgateDatabase) -> Unit)? = null,
    private val onFilterListRemoved: ((Int) -> Unit)? = null,
    initialState: NullgateUiState = NullgateUiState(),
    private val autoStartClock: Boolean = true,
    private val tunnelRebuildDebounceMs: Long = 350L
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        run {
            var base = initialState
            if (database != null) {
                base = base.copy(
                    totalQueries = 0L,
                    blockedQueries = 0L,
                    cachedQueries = 0L,
                    allowedQueries = 0L,
                    dbRules = 0L,
                    dbMmapBytes = 0L,
                    engineRssMb = 0.0,
                    lastSyncLabel = "Not synced yet",
                    hourly24h = List(24) { HourlyTrafficPoint(it, 0L, 0L, 0L) },
                    queries = emptyList(),
                    customRules = emptyList(),
                    listAttribution = emptyList(),
                    topBlockedDomains = emptyList(),
                    qtypeCounts = emptyMap(),
                    latencyBuckets = emptyList()
                )
            }
            if (installedAppsSource != null) {
                base = base.copy(installedApps = emptyList(), isLoadingApps = true)
            }
            base.syncAppBypassFlags()
        }
    )
    val uiState: StateFlow<NullgateUiState> = _uiState.asStateFlow()

    private val hasLocalConfigEdit = AtomicBoolean(false)
    private val persistChannel = Channel<NullgateConfig>(Channel.CONFLATED)

    private var pauseTickerJob: Job? = null
    private var tunnelRebuildJob: Job? = null
    private var refreshAppsJob: Job? = null
    private var refreshTelemetryJob: Job? = null
    private val syncLock = Any()
    private var syncDebounceJob: Job? = null
    private var pendingSyncMode: FilterSyncMode? = null
    private var lastSyncedToastAtMs: Long = 0L

    init {
        if (preferencesStore != null) {
            // Load persisted config once on startup (never overwrite newer rapid in-memory edits)
            viewModelScope.launch {
                val stored = runCatching { preferencesStore.currentConfig() }.getOrNull()
                if (stored != null && !hasLocalConfigEdit.get()) {
                    _uiState.update { it.copy(config = stored).syncAppBypassFlags() }
                }
            }
            // Single serialized conflated writer guarantees rapid taps persist in order
            viewModelScope.launch {
                for (cfg in persistChannel) {
                    runCatching { preferencesStore.saveConfig(cfg) }
                }
            }
        }
        if (database != null) {
            viewModelScope.launch {
                withContext(Dispatchers.IO) {
                    runCatching {
                        if (onSeedFilterLists != null) {
                            onSeedFilterLists.invoke(database)
                        } else {
                            NullgateDatabase.seedAndMigrateDefaults(database.filterListDao())
                        }
                    }
                }
                database.filterListDao().observeAll().collect { lists ->
                    _uiState.update { it.copy(filterLists = lists) }
                }
            }
            viewModelScope.launch {
                database.customRuleDao().observeAll().collect { rules ->
                    _uiState.update { it.copy(customRules = rules) }
                }
            }
            refreshLiveTelemetry()
        }
        if (installedAppsSource != null) {
            refreshInstalledApps()
        }
        if (autoStartClock && initialState.gateStatus == GateStatus.PAUSED && initialState.pauseRemainingSec > 0) {
            startPauseCountdownLoop()
        }
    }

    /**
     * Pulls live Room queries/rollups and cross-process `:vpn` stats snapshot without
     * waking or binding `:vpn`. Safe to call on resume and on a gentle foreground timer.
     */
    fun refreshLiveTelemetry() {
        val db = database ?: return
        if (refreshTelemetryJob?.isActive == true) return
        refreshTelemetryJob = viewModelScope.launch(Dispatchers.IO) {
            val statsPair = runCatching { onReadLiveStats?.invoke() }.getOrNull()
            val liveStats = statsPair?.first
            val dbMeta = statsPair?.second
            val recentLogs = runCatching { db.queryLogDao().getRecent(250) }.getOrDefault(emptyList())
            val since24h = System.currentTimeMillis() - 86_400_000L
            val dailyCounts = runCatching { db.queryLogDao().getCountsSince(since24h) }.getOrNull()
            val topBlocked = runCatching { db.queryLogDao().getTopBlockedSince(since24h, 5) }
                .getOrDefault(emptyList())
            val rollups = runCatching { db.hourlyRollupDao().getRecentHours(24) }
                .getOrDefault(emptyList())

            val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)
            val queryItems = recentLogs.map { row ->
                val outcome = when (row.outcome.lowercase(Locale.US)) {
                    "blocked" -> QueryOutcome.BLOCKED
                    "cached" -> QueryOutcome.CACHED
                    else -> QueryOutcome.ALLOWED
                }
                QueryItem(
                    id = row.id,
                    domain = row.domain,
                    qtype = row.qtype,
                    outcome = outcome,
                    listName = row.listName.ifBlank {
                        when (outcome) {
                            QueryOutcome.BLOCKED -> if (row.listId < 0) "Custom rule" else "Filter list"
                            QueryOutcome.CACHED -> "Cache"
                            QueryOutcome.ALLOWED -> "Upstream"
                        }
                    },
                    latencyUs = row.latencyUs,
                    timeLabel = timeFmt.format(Date(row.timestampMs)),
                    timestampMs = row.timestampMs
                )
            }

            // Prefer persisted 24h Room aggregate so Pause -> Resume or engine restart
            // never resets "Blocked today" back to zero, while folding in live session counts.
            val roomTotal = dailyCounts?.totalCount ?: recentLogs.size.toLong()
            val roomBlocked = dailyCounts?.blockedCount
                ?: recentLogs.count { it.outcome.equals("blocked", ignoreCase = true) }.toLong()
            val roomCached = dailyCounts?.cachedCount
                ?: recentLogs.count { it.outcome.equals("cached", ignoreCase = true) }.toLong()
            val roomAllowed = (roomTotal - roomBlocked - roomCached).coerceAtLeast(0L)

            val sessionTotal = liveStats?.totalQueries ?: 0L
            val useSession = sessionTotal > roomTotal
            val total = if (useSession) sessionTotal else roomTotal
            val blocked = if (useSession) (liveStats?.blockedQueries ?: roomBlocked) else roomBlocked
            val cached = if (useSession) (liveStats?.cachedQueries ?: roomCached) else roomCached
            val allowed = if (useSession) (liveStats?.allowedQueries ?: roomAllowed) else roomAllowed

            val hasSyncedMeta = dbMeta != null && dbMeta.syncedAtMs > 0L
            val effectiveRules = liveStats?.dbRules?.takeIf { it > 0L }
                ?: dbMeta?.rules?.takeIf { it > 0L || hasSyncedMeta }
                ?: 0L
            val effectiveBytes = liveStats?.dbMmapBytes?.takeIf { it > 0L }
                ?: dbMeta?.fileBytes?.takeIf { it > 0L || hasSyncedMeta }
                ?: 0L
            val rssMb = liveStats?.processRssKib?.takeIf { it > 0L }?.let { it / 1024.0 } ?: 0.0

            val hourlyPoints = buildChronologicalHourly24h(
                liveHourly = liveStats?.hourly24h.orEmpty(),
                rollups = rollups,
                recentLogs = recentLogs
            )

            val totalListHits = liveStats?.listHits?.sumOf { it.hits }?.coerceAtLeast(1L) ?: 1L
            val attribution = liveStats?.listHits?.map { hit ->
                ListAttributionItem(
                    name = hit.name,
                    hits = hit.hits,
                    share = hit.hits.toFloat() / totalListHits.toFloat()
                )
            } ?: emptyList()

            val topDomains = topBlocked.map { agg ->
                TopDomainItem(
                    domain = agg.domain,
                    hits = agg.hits,
                    listName = agg.listName
                )
            }

            val syncLabel = when {
                dbMeta != null && dbMeta.syncedAtMs > 0L -> formatRelativeSync(dbMeta.syncedAtMs)
                effectiveRules > 0L -> "Synced"
                else -> "Waiting to sync"
            }

            _uiState.update { state ->
                state.copy(
                    totalQueries = total,
                    blockedQueries = blocked,
                    cachedQueries = cached,
                    allowedQueries = allowed,
                    dbRules = if (effectiveRules > 0L || hasSyncedMeta) effectiveRules else state.dbRules,
                    dbMmapBytes = if (effectiveBytes > 0L || hasSyncedMeta) effectiveBytes else state.dbMmapBytes,
                    engineRssMb = if (rssMb > 0.0) rssMb else state.engineRssMb,
                    lastSyncLabel = syncLabel,
                    hourly24h = hourlyPoints,
                    queries = queryItems,
                    listAttribution = attribution,
                    topBlockedDomains = topDomains,
                    qtypeCounts = liveStats?.qtypeCounts?.takeIf { it.isNotEmpty() } ?: state.qtypeCounts
                )
            }
        }
    }

    fun onWorkSyncStateChanged(
        isSyncing: Boolean,
        succeeded: Boolean = false,
        failed: Boolean = false,
        compiledRules: Int = 0,
        compiledBytes: Long = 0L,
        stage: SyncStage = SyncStage.PREPARING,
        activeListId: Int? = null,
        activeListIds: Set<Int> = emptySet(),
        activeListName: String? = null,
        activeDownloadsCount: Int = 0,
        downloadedBytes: Long = 0L,
        completedLists: Int = 0,
        totalLists: Int = 0,
        isCompileOnly: Boolean = false,
        downloadFailures: Int = 0,
        failedListName: String? = null,
        failedListIds: Set<Int> = emptySet(),
        notifyCompletion: Boolean = true
    ) {
        if (isSyncing) {
            _uiState.update { state ->
                val current = state.syncProgress
                val nextProgress: SyncProgressState = when (stage) {
                    SyncStage.DOWNLOADING -> {
                        val effectiveActiveIds = if (activeListIds.isNotEmpty()) {
                            activeListIds
                        } else {
                            setOfNotNull(activeListId)
                        }
                        val effectiveActiveCount = activeDownloadsCount
                            .coerceAtLeast(effectiveActiveIds.size)
                        val frac = if (totalLists > 0) {
                            val activeWeight = effectiveActiveCount.coerceAtLeast(1) * 0.25f
                            ((completedLists.toFloat() + activeWeight) / totalLists.toFloat()).coerceIn(0.08f, 0.85f)
                        } else {
                            null
                        }
                        val cleanName = activeListName?.takeIf { it.isNotBlank() }
                        val stepIndex = (completedLists + 1).coerceAtMost(totalLists.coerceAtLeast(1))
                        val stepPart = when {
                            totalLists <= 1 -> ""
                            effectiveActiveCount > 1 && completedLists > 0 -> "$completedLists of $totalLists done"
                            effectiveActiveCount > 1 -> ""
                            else -> "$stepIndex of $totalLists"
                        }
                        val bytesPart = if (downloadedBytes >= 1_024L) {
                            SampleTelemetry.formatBytes(downloadedBytes)
                        } else {
                            ""
                        }
                        val detail = if (bytesPart.isNotEmpty()) bytesPart else stepPart
                        val status = when {
                            effectiveActiveCount > 1 -> "Downloading $effectiveActiveCount lists"
                            cleanName != null -> "Downloading $cleanName"
                            else -> "Downloading lists"
                        }
                        SyncProgressState(
                            isSyncing = true,
                            stage = SyncStage.DOWNLOADING,
                            statusText = status,
                            detailText = detail,
                            progress = frac,
                            completedLists = completedLists,
                            totalLists = totalLists,
                            activeListId = activeListId ?: effectiveActiveIds.firstOrNull(),
                            activeListIds = effectiveActiveIds,
                            activeListName = cleanName,
                            activeDownloadsCount = effectiveActiveCount,
                            downloadedBytes = downloadedBytes,
                            pendingListIds = current.pendingListIds + effectiveActiveIds,
                            isCompileOnly = false
                        )
                    }

                    SyncStage.COMPILING -> SyncProgressState(
                        isSyncing = true,
                        stage = SyncStage.COMPILING,
                        statusText = if (isCompileOnly) {
                            "Updating rules"
                        } else {
                            "Building rule index"
                        },
                        detailText = "",
                        progress = if (isCompileOnly) null else 0.90f,
                        completedLists = completedLists,
                        totalLists = totalLists,
                        activeListId = null,
                        activeListIds = emptySet(),
                        activeListName = null,
                        activeDownloadsCount = 0,
                        downloadedBytes = downloadedBytes.coerceAtLeast(current.downloadedBytes),
                        pendingListIds = current.pendingListIds,
                        isCompileOnly = isCompileOnly
                    )

                    SyncStage.RELOADING -> SyncProgressState(
                        isSyncing = true,
                        stage = SyncStage.RELOADING,
                        statusText = "Applying updates",
                        detailText = "",
                        progress = 0.96f,
                        completedLists = completedLists,
                        totalLists = totalLists,
                        activeListId = null,
                        activeListIds = emptySet(),
                        activeListName = null,
                        activeDownloadsCount = 0,
                        downloadedBytes = downloadedBytes.coerceAtLeast(current.downloadedBytes),
                        pendingListIds = current.pendingListIds,
                        isCompileOnly = isCompileOnly
                    )

                    else -> {
                        // Preserve optimistic per-list state while WorkManager is transitioning ENQUEUED -> RUNNING
                        if (current.isSyncing && current.statusText.isNotBlank()) {
                            current
                        } else {
                            SyncProgressState(
                                isSyncing = true,
                                stage = SyncStage.PREPARING,
                                statusText = "Checking for updates",
                                detailText = "",
                                progress = null,
                                isCompileOnly = isCompileOnly
                            )
                        }
                    }
                }
                state.copy(syncProgress = nextProgress)
            }
            return
        }

        if (succeeded) {
            val now = System.currentTimeMillis()
            val showToast = notifyCompletion && (now - lastSyncedToastAtMs) > 2_000L
            if (showToast) {
                lastSyncedToastAtMs = now
            }
            val hasDownloadFailure = downloadFailures > 0
            val errorText = if (hasDownloadFailure) {
                if (!failedListName.isNullOrBlank()) {
                    "Couldn't download $failedListName"
                } else {
                    "Some lists couldn't download"
                }
            } else {
                null
            }
            val msg = when {
                hasDownloadFailure -> "$errorText. Tap refresh to retry"
                compiledRules > 0 -> "Updated %,d domains".format(compiledRules)
                else -> "Filter lists updated (0 active)"
            }
            _uiState.update {
                val suppressToastForUndo = !hasDownloadFailure &&
                    (it.pendingUndo != null || it.pendingUndoRemovedList != null)
                it.copy(
                    syncProgress = SyncProgressState(
                        isSyncing = false,
                        failedListIds = if (hasDownloadFailure) failedListIds else emptySet(),
                        lastError = errorText
                    ),
                    dbRules = compiledRules.toLong(),
                    dbMmapBytes = if (compiledBytes > 0L) compiledBytes else it.dbMmapBytes,
                    lastSyncLabel = if (notifyCompletion && !hasDownloadFailure) "Updated just now" else it.lastSyncLabel,
                    transientMessage = if (showToast && !suppressToastForUndo) msg else it.transientMessage
                )
            }
            refreshLiveTelemetry()
        } else if (failed) {
            _uiState.update {
                val effectiveFailedIds = failedListIds.ifEmpty {
                    it.filterLists.filter { list -> list.enabled }.map { list -> list.id }.toSet()
                }
                it.copy(
                    syncProgress = SyncProgressState(
                        isSyncing = false,
                        failedListIds = effectiveFailedIds,
                        lastError = "Couldn't download filter lists"
                    ),
                    transientMessage = if (notifyCompletion) {
                        "Filter list update failed. Check connection"
                    } else {
                        it.transientMessage
                    }
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    syncProgress = SyncProgressState(
                        isSyncing = false,
                        failedListIds = it.syncProgress.failedListIds,
                        lastError = it.syncProgress.lastError
                    )
                )
            }
        }
    }

    private fun formatRelativeSync(syncedAtMs: Long): String {
        val elapsedSec = ((System.currentTimeMillis() - syncedAtMs) / 1_000L).coerceAtLeast(0L)
        return when {
            elapsedSec < 60L -> "Updated just now"
            elapsedSec < 3_600L -> "Synced ${elapsedSec / 60L}m ago"
            elapsedSec < 86_400L -> "Synced ${elapsedSec / 3_600L}h ago"
            else -> "Synced ${elapsedSec / 86_400L}d ago"
        }
    }

    private fun scheduleRuleRecompile(mode: FilterSyncMode = FilterSyncMode.COMPILE_ONLY) {
        val trigger = onSyncRequested ?: return
        synchronized(syncLock) {
            pendingSyncMode = mergeSyncMode(pendingSyncMode, mode)
            syncDebounceJob?.cancel()
            syncDebounceJob = viewModelScope.launch {
                delay(250L)
                val effectiveMode = synchronized(syncLock) {
                    val m = pendingSyncMode ?: mode
                    pendingSyncMode = null
                    m
                }
                trigger(effectiveMode)
            }
        }
    }

    private fun mergeSyncMode(existing: FilterSyncMode?, incoming: FilterSyncMode): FilterSyncMode {
        if (existing == null) return incoming
        return when {
            existing == FilterSyncMode.FULL_REFRESH || incoming == FilterSyncMode.FULL_REFRESH ->
                FilterSyncMode.FULL_REFRESH
            existing == FilterSyncMode.DOWNLOAD_MISSING || incoming == FilterSyncMode.DOWNLOAD_MISSING ->
                FilterSyncMode.DOWNLOAD_MISSING
            else -> FilterSyncMode.COMPILE_ONLY
        }
    }

    // =========================================================================
    // Gate Power Controls & Pre-VPN Disclosure
    // =========================================================================

    fun requestArmGate(needsVpnPermission: Boolean) {
        if (needsVpnPermission) {
            _uiState.update { it.copy(showPreVpnDisclosure = true) }
        } else {
            armGateNow()
        }
    }

    fun dismissPreVpnDisclosure() {
        _uiState.update { it.copy(showPreVpnDisclosure = false) }
    }

    fun armGateNow() {
        pauseTickerJob?.cancel()
        pauseTickerJob = null
        _uiState.update { state ->
            val updatedConfig = state.config.copy(firstRunBannerDismissed = true)
            state.copy(
                gateStatus = GateStatus.ARMED,
                pauseRemainingSec = 0,
                pauseIndefinite = false,
                showPreVpnDisclosure = false,
                config = updatedConfig
            )
        }
        persistConfig(_uiState.value.config)
    }

    fun disarmGate() {
        pauseTickerJob?.cancel()
        pauseTickerJob = null
        _uiState.update {
            it.copy(
                gateStatus = GateStatus.OFF,
                pauseRemainingSec = 0,
                pauseIndefinite = false
            )
        }
    }

    fun syncExternalGateState(
        status: GateStatus,
        pauseRemainingSec: Int = 0,
        pauseIndefinite: Boolean = false
    ) {
        when (status) {
            GateStatus.OFF -> {
                pauseTickerJob?.cancel()
                pauseTickerJob = null
                _uiState.update {
                    it.copy(
                        gateStatus = GateStatus.OFF,
                        pauseRemainingSec = 0,
                        pauseIndefinite = false
                    )
                }
            }
            GateStatus.ARMED -> {
                pauseTickerJob?.cancel()
                pauseTickerJob = null
                _uiState.update {
                    it.copy(
                        gateStatus = GateStatus.ARMED,
                        pauseRemainingSec = 0,
                        pauseIndefinite = false,
                        showPreVpnDisclosure = false
                    )
                }
            }
            GateStatus.PAUSED -> {
                pauseTickerJob?.cancel()
                pauseTickerJob = null
                _uiState.update {
                    it.copy(
                        gateStatus = GateStatus.PAUSED,
                        pauseRemainingSec = if (pauseIndefinite) 0 else pauseRemainingSec.coerceAtLeast(0),
                        pauseIndefinite = pauseIndefinite
                    )
                }
                if (autoStartClock && !pauseIndefinite && pauseRemainingSec > 0) {
                    startPauseCountdownLoop()
                }
            }
        }
    }

    fun pauseForMinutes(minutes: Int) {
        pauseTickerJob?.cancel()
        pauseTickerJob = null
        val indefinite = minutes <= 0
        val totalSeconds = if (indefinite) 0 else minutes * 60
        _uiState.update { state ->
            val updatedConfig = if (!indefinite) {
                state.config.copy(pauseDurationMinutes = minutes)
            } else {
                state.config
            }
            state.copy(
                gateStatus = GateStatus.PAUSED,
                pauseRemainingSec = totalSeconds,
                pauseIndefinite = indefinite,
                config = updatedConfig
            )
        }
        persistConfig(_uiState.value.config)
        if (!indefinite && autoStartClock) {
            startPauseCountdownLoop()
        }
    }

    fun resumeGateNow() {
        armGateNow()
    }

    /**
     * Exposed deterministically for unit tests and ticking loop.
     */
    fun tickPauseSecond() {
        val current = _uiState.value
        if (current.gateStatus != GateStatus.PAUSED || current.pauseIndefinite) return
        val next = current.pauseRemainingSec - 1
        if (next <= 0) {
            armGateNow()
        } else {
            _uiState.update { it.copy(pauseRemainingSec = next) }
        }
    }

    private fun startPauseCountdownLoop() {
        pauseTickerJob?.cancel()
        pauseTickerJob = viewModelScope.launch {
            while (isActive && _uiState.value.gateStatus == GateStatus.PAUSED && !_uiState.value.pauseIndefinite) {
                delay(1_000L)
                tickPauseSecond()
            }
        }
    }

    // =========================================================================
    // Non-Happy-Path Trust Banners
    // =========================================================================

    fun dismissFirstRunBanner() {
        updateConfig { it.copy(firstRunBannerDismissed = true) }
    }

    fun dismissBatteryBanner() {
        val snoozeUntilMs = System.currentTimeMillis() + 7L * 86_400_000L
        updateConfig { it.copy(batteryBannerDismissedUntilMs = snoozeUntilMs) }
    }

    fun updateSystemTrustStatus(
        privateDns: PrivateDnsStatus,
        batteryRestricted: Boolean,
        captivePortal: Boolean = false
    ) {
        _uiState.update {
            it.copy(
                privateDnsConflict = privateDns.isConflict,
                privateDnsSpecifier = privateDns.specifier,
                batteryRestricted = batteryRestricted,
                captivePortalDetected = captivePortal
            )
        }
    }

    fun setUpstreamDegraded(degraded: Boolean, message: String? = null) {
        _uiState.update {
            it.copy(
                upstreamDegraded = degraded,
                upstreamErrorMessage = message
            )
        }
    }

    fun switchToFallbackUpstream() {
        val next = if (_uiState.value.config.upstreamPreset == UpstreamPreset.QUAD9_DOH) {
            UpstreamPreset.CLOUDFLARE_DOH
        } else {
            UpstreamPreset.QUAD9_DOH
        }
        selectUpstreamPreset(next)
        _uiState.update {
            it.copy(
                upstreamDegraded = false,
                upstreamErrorMessage = null,
                transientMessage = "Switched DNS provider to ${next.label}"
            )
        }
    }

    // =========================================================================
    // Activity Log: Search, Filter, Privacy Blur, 1-Tap Allow/Block + Undo
    // =========================================================================

    fun setActivityFilter(filter: ActivityFilter) {
        _uiState.update { it.copy(activityFilter = filter) }
    }

    fun setActivitySearch(query: String) {
        _uiState.update { it.copy(activitySearch = query) }
    }

    fun togglePrivacyBlur() {
        updateConfig { it.copy(privacyBlur = !it.privacyBlur) }
    }

    fun setActivityLoggingEnabled(enabled: Boolean) {
        updateConfig { it.copy(activityLoggingEnabled = enabled) }
    }

    fun clearActivityLog() {
        refreshTelemetryJob?.cancel()
        _uiState.update {
            it.copy(
                queries = emptyList(),
                topBlockedDomains = emptyList(),
                pendingUndo = null
            )
        }
        database?.let { db ->
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { db.queryLogDao().clearAll() }
            }
        }
    }

    /**
     * Amplitude 13x Placement Rule: 1-tap Allow/Block right inside Activity log
     * with immediate 1-tap Undo recovery. Overrides are driven directly by [customRules]
     * so historical log rows stay stable across live Room refreshes instead of vanishing
     * and snapping back.
     */
    fun toggleDomainOverride(item: QueryItem) {
        val current = _uiState.value
        val existingExact = current.customRules.firstOrNull {
            it.domain.equals(item.domain, ignoreCase = true)
        }
        val activeRule = existingExact ?: current.activeCustomRuleFor(item.domain)
        val currentlyBlocked = when (activeRule?.action) {
            "allow" -> false
            "deny" -> true
            else -> item.outcome == QueryOutcome.BLOCKED
        }
        val newAction = if (currentlyBlocked) "allow" else "deny"

        // If tapping reverses an existing exact override back to the row's original outcome,
        // simply remove the custom override rather than piling up redundant rules.
        val restoresOriginalOutcome = existingExact != null && (
            (existingExact.action == "allow" && item.outcome == QueryOutcome.BLOCKED) ||
                (existingExact.action == "deny" && item.outcome != QueryOutcome.BLOCKED)
            )

        val nextRule: CustomRuleEntity? = if (restoresOriginalOutcome) {
            null
        } else {
            CustomRuleEntity(
                id = existingExact?.id ?: (System.currentTimeMillis() and 0x7FFFFFFF),
                domain = item.domain,
                action = newAction,
                wildcard = false,
                note = "1-tap Activity override"
            )
        }

        val updatedRules = current.customRules
            .filterNot { it.domain.equals(item.domain, ignoreCase = true) }
            .let { remaining -> if (nextRule != null) listOf(nextRule) + remaining else remaining }

        _uiState.update {
            it.copy(
                customRules = updatedRules,
                pendingUndo = UndoOverrideAction(
                    domain = item.domain,
                    newAction = newAction,
                    previousRule = existingExact,
                    previousOutcome = item.outcome,
                    previousListName = item.listName
                )
            )
        }
        database?.let { db ->
            viewModelScope.launch(Dispatchers.IO) {
                runCatching {
                    if (nextRule != null) {
                        db.customRuleDao().upsert(nextRule)
                    } else {
                        db.customRuleDao().deleteByDomain(item.domain)
                    }
                }
                scheduleRuleRecompile(FilterSyncMode.COMPILE_ONLY)
            }
        }
    }

    fun toggleDomainOverrideByName(domain: String, historicallyBlocked: Boolean) {
        val synthetic = QueryItem(
            id = 0L,
            domain = domain,
            qtype = "A",
            outcome = if (historicallyBlocked) QueryOutcome.BLOCKED else QueryOutcome.ALLOWED,
            listName = if (historicallyBlocked) "Filter list" else "Upstream",
            latencyUs = 0L,
            timeLabel = ""
        )
        toggleDomainOverride(synthetic)
    }

    fun undoLastOverride() {
        val current = _uiState.value
        val undo = current.pendingUndo ?: return

        val restoredRules = current.customRules
            .filterNot { it.domain.equals(undo.domain, ignoreCase = true) }
            .let { remaining ->
                if (undo.previousRule != null) listOf(undo.previousRule) + remaining else remaining
            }

        _uiState.update {
            it.copy(
                customRules = restoredRules,
                pendingUndo = null
            )
        }
        database?.let { db ->
            viewModelScope.launch(Dispatchers.IO) {
                runCatching {
                    if (undo.previousRule != null) {
                        db.customRuleDao().upsert(undo.previousRule)
                    } else {
                        db.customRuleDao().deleteByDomain(undo.domain)
                    }
                }
                scheduleRuleRecompile(FilterSyncMode.COMPILE_ONLY)
            }
        }
    }

    fun clearPendingUndo() {
        _uiState.update { it.copy(pendingUndo = null) }
    }

    // =========================================================================
    // Rules, Filter Lists, Sync, Domain Tester, Split Tunnel
    // =========================================================================

    fun toggleFilterList(id: Int) {
        var newEnabled: Boolean? = null
        var toggledListName: String? = null
        var needsFreshDownload = false
        _uiState.update { state ->
            val updated = state.filterLists.map { list ->
                if (list.id == id) {
                    val nextEnabled = !list.enabled
                    newEnabled = nextEnabled
                    toggledListName = list.name
                    if (nextEnabled && list.lastSyncedMs == 0L) {
                        needsFreshDownload = true
                    }
                    list.copy(enabled = nextEnabled)
                } else {
                    list
                }
            }
            val totalRules = estimateLocalRuleCount(updated)
            val nextSync = if (onSyncRequested != null && newEnabled != null) {
                if (needsFreshDownload) {
                    SyncProgressState(
                        isSyncing = true,
                        stage = SyncStage.DOWNLOADING,
                        statusText = "Downloading ${toggledListName ?: "list"}",
                        detailText = "",
                        progress = null,
                        activeListId = id,
                        activeListName = toggledListName,
                        pendingListIds = state.syncProgress.pendingListIds + id,
                        isCompileOnly = false
                    )
                } else {
                    SyncProgressState(
                        isSyncing = true,
                        stage = SyncStage.COMPILING,
                        statusText = "Updating rules",
                        detailText = "",
                        progress = null,
                        pendingListIds = state.syncProgress.pendingListIds,
                        isCompileOnly = true
                    )
                }
            } else {
                state.syncProgress
            }
            state.copy(
                filterLists = updated,
                dbRules = if (database == null) totalRules else state.dbRules,
                dbMmapBytes = if (database == null) (totalRules * 39L).coerceAtLeast(4096L) else state.dbMmapBytes,
                syncProgress = nextSync
            )
        }
        val enabled = newEnabled
        if (database != null && enabled != null) {
            val mode = if (needsFreshDownload) {
                FilterSyncMode.DOWNLOAD_MISSING
            } else {
                FilterSyncMode.COMPILE_ONLY
            }
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { database.filterListDao().setEnabled(id, enabled) }
                scheduleRuleRecompile(mode)
            }
        }
    }

    fun addSuggestedFilterList(suggestion: SuggestedFilterList) {
        val targetUrl = SuggestedFilterCatalog.normalizedUrl(suggestion.url)
        val targetName = SuggestedFilterCatalog.normalizedName(suggestion.name)
        var addedEntity: FilterListEntity? = null
        var reenabledId: Int? = null
        var needsFreshDownload = false

        _uiState.update { state ->
            val existing = state.filterLists.firstOrNull {
                it.id == suggestion.id ||
                    SuggestedFilterCatalog.normalizedUrl(it.url) == targetUrl ||
                    SuggestedFilterCatalog.normalizedName(it.name) == targetName
            }
            when {
                existing != null && existing.enabled -> state
                existing != null -> {
                    reenabledId = existing.id
                    needsFreshDownload = existing.lastSyncedMs == 0L
                    val updated = state.filterLists.map {
                        if (it.id == existing.id) it.copy(enabled = true) else it
                    }
                    val totalRules = estimateLocalRuleCount(updated)
                    val nextSync = if (onSyncRequested != null) {
                        if (needsFreshDownload) {
                            SyncProgressState(
                                isSyncing = true,
                                stage = SyncStage.DOWNLOADING,
                                statusText = "Downloading ${existing.name}",
                                detailText = "",
                                progress = null,
                                activeListId = existing.id,
                                activeListName = existing.name,
                                pendingListIds = state.syncProgress.pendingListIds + existing.id,
                                isCompileOnly = false
                            )
                        } else {
                            SyncProgressState(
                                isSyncing = true,
                                stage = SyncStage.COMPILING,
                                statusText = "Updating rules",
                                detailText = "",
                                progress = null,
                                pendingListIds = state.syncProgress.pendingListIds,
                                isCompileOnly = true
                            )
                        }
                    } else {
                        state.syncProgress
                    }
                    state.copy(
                        filterLists = updated,
                        dbRules = if (database == null) totalRules else state.dbRules,
                        dbMmapBytes = if (database == null) (totalRules * 39L).coerceAtLeast(4096L) else state.dbMmapBytes,
                        syncProgress = nextSync
                    )
                }
                else -> {
                    val entity = suggestion.toEntity(enabled = true)
                    addedEntity = entity
                    needsFreshDownload = true
                    val updated = state.filterLists + entity
                    val totalRules = estimateLocalRuleCount(updated)
                    val nextSync = if (onSyncRequested != null) {
                        SyncProgressState(
                            isSyncing = true,
                            stage = SyncStage.DOWNLOADING,
                            statusText = "Downloading ${suggestion.name}",
                            detailText = "",
                            progress = null,
                            activeListId = entity.id,
                            activeListName = suggestion.name,
                            pendingListIds = state.syncProgress.pendingListIds + entity.id,
                            isCompileOnly = false
                        )
                    } else {
                        state.syncProgress
                    }
                    state.copy(
                        filterLists = updated,
                        dbRules = if (database == null) totalRules else state.dbRules,
                        dbMmapBytes = if (database == null) (totalRules * 39L).coerceAtLeast(4096L) else state.dbMmapBytes,
                        syncProgress = nextSync
                    )
                }
            }
        }

        if (database != null) {
            val entity = addedEntity
            val existingId = reenabledId
            when {
                entity != null -> {
                    viewModelScope.launch(Dispatchers.IO) {
                        runCatching { database.filterListDao().upsert(entity) }
                        scheduleRuleRecompile(FilterSyncMode.DOWNLOAD_MISSING)
                    }
                }
                existingId != null -> {
                    val mode = if (needsFreshDownload) {
                        FilterSyncMode.DOWNLOAD_MISSING
                    } else {
                        FilterSyncMode.COMPILE_ONLY
                    }
                    viewModelScope.launch(Dispatchers.IO) {
                        runCatching { database.filterListDao().setEnabled(existingId, true) }
                        scheduleRuleRecompile(mode)
                    }
                }
            }
        }
    }

    fun removeFilterList(id: Int) {
        var removedList: FilterListEntity? = null
        var previousPendingRemoved: FilterListEntity? = null
        _uiState.update { state ->
            val target = state.filterLists.firstOrNull { it.id == id } ?: return@update state
            removedList = target
            previousPendingRemoved = state.pendingUndoRemovedList
            val updated = state.filterLists.filterNot { it.id == id }
            val totalRules = estimateLocalRuleCount(updated)
            val nextSync = if (onSyncRequested != null) {
                SyncProgressState(
                    isSyncing = true,
                    stage = SyncStage.COMPILING,
                    statusText = "Updating rules",
                    detailText = "",
                    progress = null,
                    pendingListIds = state.syncProgress.pendingListIds - id,
                    isCompileOnly = true
                )
            } else {
                state.syncProgress
            }
            state.copy(
                filterLists = updated,
                dbRules = if (database == null) totalRules else state.dbRules,
                dbMmapBytes = if (database == null) (totalRules * 39L).coerceAtLeast(4096L) else state.dbMmapBytes,
                syncProgress = nextSync,
                pendingUndoRemovedList = target
            )
        }
        val removed = removedList ?: return
        if (database != null) {
            viewModelScope.launch(Dispatchers.IO) {
                previousPendingRemoved?.let { old ->
                    runCatching { onFilterListRemoved?.invoke(old.id) }
                }
                runCatching { database.filterListDao().deleteById(removed.id) }
                scheduleRuleRecompile(FilterSyncMode.COMPILE_ONLY)
            }
        }
    }

    fun undoRemoveFilterList() {
        val removed = _uiState.value.pendingUndoRemovedList ?: return
        _uiState.update { state ->
            val alreadyPresent = state.filterLists.any { it.id == removed.id }
            val updated = if (alreadyPresent) state.filterLists else state.filterLists + removed
            val totalRules = estimateLocalRuleCount(updated)
            state.copy(
                filterLists = updated,
                dbRules = if (database == null) totalRules else state.dbRules,
                dbMmapBytes = if (database == null) (totalRules * 39L).coerceAtLeast(4096L) else state.dbMmapBytes,
                pendingUndoRemovedList = null
            )
        }
        if (database != null) {
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { database.filterListDao().upsert(removed) }
                scheduleRuleRecompile(
                    if (removed.enabled && removed.lastSyncedMs == 0L) {
                        FilterSyncMode.DOWNLOAD_MISSING
                    } else {
                        FilterSyncMode.COMPILE_ONLY
                    }
                )
            }
        }
    }

    fun clearPendingUndoRemovedList() {
        val removed = _uiState.value.pendingUndoRemovedList ?: return
        _uiState.update { it.copy(pendingUndoRemovedList = null) }
        if (database != null) {
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { onFilterListRemoved?.invoke(removed.id) }
            }
        }
    }

    private fun estimateLocalRuleCount(lists: List<FilterListEntity>): Long =
        lists.filter { it.enabled }.sumOf { list ->
            val count = list.ruleCount.takeIf { it > 0 }
                ?: SuggestedFilterCatalog.byId(list.id)?.estimatedRules
                ?: 0
            count.toLong()
        }

    fun addCustomRule(domain: String, action: String, wildcard: Boolean) {
        val trimmed = domain.replace(Regex("\\s+"), "").lowercase()
        val isWildcard = wildcard || trimmed.startsWith("*.")
        val clean = trimmed.removePrefix("*.")
        if (clean.isEmpty() || !clean.contains('.')) return
        val rule = CustomRuleEntity(
            id = if (database != null) 0L else System.currentTimeMillis(),
            domain = clean,
            action = action,
            wildcard = isWildcard,
            note = if (isWildcard) "Wildcard rule" else "Exact rule"
        )
        _uiState.update { state ->
            val next = listOf(rule) + state.customRules.filterNot {
                it.domain.equals(clean, ignoreCase = true)
            }
            state.copy(customRules = next)
        }
        if (database != null) {
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { database.customRuleDao().upsert(rule) }
                scheduleRuleRecompile(FilterSyncMode.COMPILE_ONLY)
            }
        }
    }

    fun removeCustomRule(domain: String) {
        _uiState.update { state ->
            state.copy(
                customRules = state.customRules.filterNot {
                    it.domain.equals(domain, ignoreCase = true)
                }
            )
        }
        if (database != null) {
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { database.customRuleDao().deleteByDomain(domain) }
                scheduleRuleRecompile(FilterSyncMode.COMPILE_ONLY)
            }
        }
    }

    fun addCustomFilterList(name: String, url: String) {
        val cleanName = name.trim()
        val cleanUrl = url.trim()
        if (cleanName.isEmpty() || !cleanUrl.startsWith("https://")) return
        val normalizedTarget = SuggestedFilterCatalog.normalizedUrl(cleanUrl)
        var createdItem: FilterListEntity? = null
        _uiState.update { state ->
            val duplicate = state.filterLists.firstOrNull {
                SuggestedFilterCatalog.normalizedUrl(it.url) == normalizedTarget
            }
            if (duplicate != null) {
                return@update state.copy(transientMessage = "${duplicate.name} is already in your lists")
            }
            val nextId = maxOf(
                SuggestedFilterCatalog.CUSTOM_LIST_MIN_ID,
                (state.filterLists.maxOfOrNull { it.id } ?: (SuggestedFilterCatalog.CUSTOM_LIST_MIN_ID - 1)) + 1
            )
            val item = FilterListEntity(
                id = nextId,
                name = cleanName,
                description = cleanUrl,
                url = cleanUrl,
                category = "Custom",
                enabled = true,
                ruleCount = 0,
                isCustom = true
            )
            createdItem = item
            val nextSync = if (onSyncRequested != null) {
                SyncProgressState(
                    isSyncing = true,
                    stage = SyncStage.DOWNLOADING,
                    statusText = "Downloading $cleanName",
                    detailText = "",
                    progress = null,
                    activeListId = item.id,
                    activeListName = cleanName,
                    pendingListIds = state.syncProgress.pendingListIds + item.id,
                    isCompileOnly = false
                )
            } else {
                state.syncProgress
            }
            state.copy(
                filterLists = state.filterLists + item,
                syncProgress = nextSync
            )
        }
        val item = createdItem
        if (database != null && item != null) {
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { database.filterListDao().upsert(item) }
                scheduleRuleRecompile(FilterSyncMode.DOWNLOAD_MISSING)
            }
        }
    }

    fun triggerFilterSync() {
        val trigger = onSyncRequested
        val enabledLists = _uiState.value.filterLists.filter { it.enabled }
        val firstList = enabledLists.firstOrNull()
        if (trigger != null) {
            synchronized(syncLock) {
                syncDebounceJob?.cancel()
                pendingSyncMode = null
            }
            val initialActiveLists = enabledLists.take(dev.nullgate.app.data.FilterSyncWorker.MAX_CONCURRENT_DOWNLOADS)
            _uiState.update {
                it.copy(
                    syncProgress = SyncProgressState(
                        isSyncing = true,
                        stage = if (firstList != null) SyncStage.DOWNLOADING else SyncStage.COMPILING,
                        statusText = when {
                            initialActiveLists.size > 1 -> "Downloading ${initialActiveLists.size} lists"
                            firstList != null -> "Downloading ${firstList.name}"
                            else -> "Updating rules"
                        },
                        detailText = if (enabledLists.size > 1 && initialActiveLists.size <= 1) {
                            "1 of ${enabledLists.size}"
                        } else {
                            ""
                        },
                        progress = if (enabledLists.isNotEmpty()) 0.10f else null,
                        completedLists = 0,
                        totalLists = enabledLists.size,
                        activeListId = firstList?.id,
                        activeListIds = initialActiveLists.map { l -> l.id }.toSet(),
                        activeListName = firstList?.name,
                        activeDownloadsCount = initialActiveLists.size,
                        downloadedBytes = 0L,
                        pendingListIds = enabledLists.map { l -> l.id }.toSet(),
                        isCompileOnly = enabledLists.isEmpty()
                    )
                )
            }
            trigger(FilterSyncMode.FULL_REFRESH)
            return
        }
        viewModelScope.launch {
            val rulesCount = estimateLocalRuleCount(_uiState.value.filterLists)
                .coerceAtLeast(219_794L)
            _uiState.update {
                it.copy(
                    syncProgress = SyncProgressState(
                        isSyncing = true,
                        stage = SyncStage.DOWNLOADING,
                        statusText = if (firstList != null) {
                            "Downloading ${firstList.name}"
                        } else {
                            "Downloading lists"
                        },
                        detailText = if (enabledLists.size > 1) "1 of ${enabledLists.size}" else "",
                        progress = 0.45f,
                        completedLists = 0,
                        totalLists = enabledLists.size.coerceAtLeast(1),
                        activeListId = firstList?.id,
                        activeListName = firstList?.name
                    )
                )
            }
            delay(200L)
            _uiState.update {
                it.copy(
                    syncProgress = SyncProgressState(
                        isSyncing = true,
                        stage = SyncStage.COMPILING,
                        statusText = "Building rule index",
                        detailText = "",
                        progress = 0.90f,
                        completedLists = enabledLists.size.coerceAtLeast(1),
                        totalLists = enabledLists.size.coerceAtLeast(1)
                    )
                )
            }
            delay(180L)
            _uiState.update {
                it.copy(
                    syncProgress = SyncProgressState(isSyncing = false),
                    lastSyncLabel = "Updated just now",
                    transientMessage = "Updated %,d domains".format(rulesCount)
                )
            }
        }
    }

    fun refreshInstalledApps() {
        val source = installedAppsSource ?: return
        refreshAppsJob?.cancel()
        refreshAppsJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingApps = true) }
            val loaded = try {
                source.loadInstalledApps()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            if (!isActive) return@launch
            if (loaded != null) {
                applyLoadedInstalledApps(loaded)
            } else {
                _uiState.update { it.copy(isLoadingApps = false).syncAppBypassFlags() }
            }
        }
    }

    internal fun applyLoadedInstalledApps(records: List<dev.nullgate.app.data.InstalledAppRecord>) {
        val installedSet = records.map { it.packageName }.toSet()
        var prunedConfig: NullgateConfig? = null

        _uiState.update { state ->
            // Prune uninstalled packages from persisted split-tunnel sets so counts stay accurate
            val nextConfig = if (installedSet.isNotEmpty()) {
                val prunedBypassed = state.config.bypassedPackages.filter { it in installedSet }.toSet()
                val prunedAllowed = state.config.allowedPackages.filter { it in installedSet }.toSet()
                if (prunedBypassed != state.config.bypassedPackages ||
                    prunedAllowed != state.config.allowedPackages
                ) {
                    state.config.copy(
                        bypassedPackages = prunedBypassed,
                        allowedPackages = prunedAllowed
                    ).also { prunedConfig = it }
                } else {
                    state.config
                }
            } else {
                state.config
            }

            val updatedState = state.copy(config = nextConfig)
            val items = records.map { rec ->
                InstalledAppItem(
                    packageName = rec.packageName,
                    label = rec.label,
                    bypassed = !updatedState.isAppProtected(rec.packageName),
                    isSystemApp = rec.isSystemApp
                )
            }
            updatedState.copy(installedApps = items, isLoadingApps = false)
        }

        prunedConfig?.let { cfg ->
            persistConfig(cfg)
            scheduleTunnelRebuild(cfg)
        }
    }

    fun setAppsSearchQuery(query: String) {
        _uiState.update { it.copy(appsSearchQuery = query) }
    }

    fun setShowSystemApps(show: Boolean) {
        _uiState.update { it.copy(showSystemApps = show) }
    }

    fun setAppFilterMode(mode: AppFilterMode) {
        if (_uiState.value.config.appFilterMode == mode) return
        val next = _uiState.value.config.copy(appFilterMode = mode)
        _uiState.update { it.copy(config = next).syncAppBypassFlags() }
        persistConfig(next)
        scheduleTunnelRebuild(next)
    }

    fun toggleAppProtection(packageName: String) {
        val cleanPkg = packageName.trim()
        if (cleanPkg.isEmpty()) return
        val currentConfig = _uiState.value.config
        val next = when (currentConfig.appFilterMode) {
            AppFilterMode.PROTECT_ALL_EXCEPT -> {
                val updated = if (cleanPkg in currentConfig.bypassedPackages) {
                    currentConfig.bypassedPackages - cleanPkg
                } else {
                    currentConfig.bypassedPackages + cleanPkg
                }
                currentConfig.copy(bypassedPackages = updated)
            }

            AppFilterMode.PROTECT_ONLY_SELECTED -> {
                val updated = if (cleanPkg in currentConfig.allowedPackages) {
                    currentConfig.allowedPackages - cleanPkg
                } else {
                    currentConfig.allowedPackages + cleanPkg
                }
                currentConfig.copy(allowedPackages = updated)
            }
        }
        _uiState.update { it.copy(config = next).syncAppBypassFlags() }
        persistConfig(next)
        scheduleTunnelRebuild(next)
    }

    fun toggleAppBypass(packageName: String) {
        toggleAppProtection(packageName)
    }

    fun setDomainTestInput(input: String) {
        _uiState.update { it.copy(domainTestInput = input) }
    }

    fun testDomainLookup(handle: Long = 0L) {
        val domain = _uiState.value.domainTestInput.replace(Regex("\\s+"), "").lowercase()
        if (domain.isEmpty()) return
        val inMemoryCustom = _uiState.value.activeCustomRuleFor(domain)
        val nativeLookup = onLookupDomainNative
        if (nativeLookup != null) {
            viewModelScope.launch(Dispatchers.IO) {
                val parsed = runCatching { nativeLookup(domain) }.getOrNull()
                val effective = when {
                    inMemoryCustom != null -> DomainLookupResultDto(
                        blocked = inMemoryCustom.action == "deny",
                        matched = true,
                        wildcard = inMemoryCustom.wildcard,
                        listId = -1,
                        listName = "custom rule"
                    )
                    parsed != null && parsed.blocked && parsed.listName.isBlank() ->
                        parsed.copy(listName = "custom rule")
                    parsed != null && !parsed.blocked && parsed.matched && parsed.listName.isBlank() ->
                        parsed.copy(listName = "custom rule")
                    else -> parsed
                }
                _uiState.update { it.copy(domainTestResult = effective) }
            }
            return
        }
        if (inMemoryCustom != null) {
            _uiState.update {
                it.copy(
                    domainTestResult = DomainLookupResultDto(
                        blocked = inMemoryCustom.action == "deny",
                        matched = true,
                        wildcard = inMemoryCustom.wildcard,
                        listId = -1,
                        listName = "custom rule"
                    )
                )
            }
            return
        }
        val raw = NativeBridge.lookupDomain(handle, domain)
        val parsed = runCatching {
            NativeBridge.json.decodeFromString<DomainLookupResultDto>(raw)
        }.getOrNull()?.let { res ->
            if (res.matched && res.listName.isBlank()) res.copy(listName = "custom rule") else res
        }
        _uiState.update { it.copy(domainTestResult = parsed) }
    }

    // =========================================================================
    // Settings & Config Export/Import + Redacted Diagnostics / Insights Copy
    // =========================================================================

    fun selectUpstreamPreset(preset: UpstreamPreset) {
        updateConfig { it.copy(upstreamPreset = preset) }
    }

    fun updateCustomUpstream(protocol: String, address: String, sni: String, dohUrl: String) {
        updateConfig {
            it.copy(
                upstreamPreset = UpstreamPreset.CUSTOM,
                customProtocol = protocol,
                customAddress = address,
                customSni = sni,
                customDohUrl = dohUrl
            )
        }
        _uiState.update { it.copy(transientMessage = "Saved custom DNS server") }
    }

    fun selectBlockMode(mode: BlockMode) {
        updateConfig { it.copy(blockMode = mode) }
    }

    fun setBlockTtlSec(seconds: Int) {
        updateConfig { it.copy(blockTtlSec = seconds.coerceIn(5, 3600)) }
    }

    fun setCacheEnabled(enabled: Boolean) {
        updateConfig { it.copy(cacheEnabled = enabled) }
    }

    fun setCacheMinTtl(seconds: Int) {
        updateConfig { it.copy(cacheMinTtlSec = seconds.coerceIn(0, 3600)) }
    }

    fun setCacheMaxTtl(seconds: Int) {
        updateConfig { it.copy(cacheMaxTtlSec = seconds.coerceIn(60, 604_800)) }
    }

    fun setCacheNegativeTtl(seconds: Int) {
        updateConfig { it.copy(cacheNegativeTtlSec = seconds.coerceIn(0, 3600)) }
    }

    fun setCacheServeStale(seconds: Int) {
        updateConfig { it.copy(cacheServeStaleSec = seconds.coerceIn(0, 300)) }
    }

    fun setFastRejectDot853(enabled: Boolean) {
        updateConfig { it.copy(fastRejectDot853 = enabled) }
    }

    fun setThemeMode(mode: ThemeMode) {
        updateConfig { it.copy(themeMode = mode) }
    }

    fun setStartOnBoot(enabled: Boolean) {
        updateConfig { it.copy(startOnBoot = enabled) }
    }

    fun setAutoSyncInterval(interval: AutoSyncInterval) {
        if (_uiState.value.config.autoSyncInterval == interval) return
        updateConfig { it.copy(autoSyncInterval = interval) }
        val cfg = _uiState.value.config
        onSyncScheduleChanged?.invoke(cfg.autoSyncInterval, cfg.autoSyncWifiOnly)
    }

    fun setAutoSyncWifiOnly(enabled: Boolean) {
        if (_uiState.value.config.autoSyncWifiOnly == enabled) return
        updateConfig { it.copy(autoSyncWifiOnly = enabled) }
        val cfg = _uiState.value.config
        onSyncScheduleChanged?.invoke(cfg.autoSyncInterval, cfg.autoSyncWifiOnly)
    }

    fun exportConfigJson(): String = NullgateConfig.toJson(_uiState.value.config)

    fun exportFullBackupJson(): String {
        val state = _uiState.value
        return NullgateBackupCodec.encodeFullBackup(
            config = state.config,
            filterLists = state.filterLists,
            customRules = state.customRules
        )
    }

    fun suggestedBackupFilename(nowMs: Long = System.currentTimeMillis()): String {
        val dateStamp = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))
        return "nullgate-backup-$dateStamp.json"
    }

    fun importConfigJson(rawJson: String): Boolean = importBackupJson(rawJson)

    fun importBackupJson(rawJson: String): Boolean {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(transientMessage = "Select or paste a valid Nullgate backup first") }
            return false
        }
        val decoded = NullgateBackupCodec.decode(trimmed).getOrNull() ?: run {
            _uiState.update { it.copy(transientMessage = "Invalid Nullgate backup file") }
            return false
        }

        when (decoded) {
            is ParsedNullgateBackup.LegacyConfigOnly -> {
                val parsed = decoded.config
                _uiState.update {
                    it.copy(
                        config = parsed,
                        transientMessage = "Imported Nullgate config"
                    ).syncAppBypassFlags()
                }
                persistConfig(parsed)
                onConfigApplied?.invoke(parsed, true)
                onSyncScheduleChanged?.invoke(parsed.autoSyncInterval, parsed.autoSyncWifiOnly)
                return true
            }

            is ParsedNullgateBackup.FullBundle -> {
                val current = _uiState.value
                val existingByUrl = current.filterLists.associateBy {
                    SuggestedFilterCatalog.normalizedUrl(it.url)
                }
                val mergedLists = decoded.filterLists.map { restored ->
                    val existing = existingByUrl[SuggestedFilterCatalog.normalizedUrl(restored.url)]
                    if (existing != null && existing.id == restored.id) {
                        restored.copy(
                            ruleCount = existing.ruleCount,
                            lastSyncedMs = existing.lastSyncedMs,
                            etag = existing.etag,
                            lastModified = existing.lastModified
                        )
                    } else {
                        restored
                    }
                }
                val restoredRules = if (database == null) {
                    decoded.customRules.mapIndexed { idx, rule ->
                        rule.copy(id = (idx + 1).toLong())
                    }
                } else {
                    decoded.customRules
                }
                val removedListIds = current.filterLists
                    .map { it.id }
                    .toSet() - mergedLists.map { it.id }.toSet()

                val enabledRestored = mergedLists.filter { it.enabled }
                val needsDownload = enabledRestored.any { it.lastSyncedMs == 0L }
                val nextSync = if (onSyncRequested != null && (enabledRestored.isNotEmpty() || restoredRules.isNotEmpty())) {
                    if (needsDownload) {
                        val firstMissing = enabledRestored.firstOrNull { it.lastSyncedMs == 0L }
                        SyncProgressState(
                            isSyncing = true,
                            stage = SyncStage.DOWNLOADING,
                            statusText = if (firstMissing != null) {
                                "Downloading ${firstMissing.name}"
                            } else {
                                "Downloading lists"
                            },
                            detailText = "",
                            progress = null,
                            activeListId = firstMissing?.id,
                            activeListName = firstMissing?.name,
                            pendingListIds = enabledRestored.filter { it.lastSyncedMs == 0L }.map { it.id }.toSet(),
                            isCompileOnly = false
                        )
                    } else {
                        SyncProgressState(
                            isSyncing = true,
                            stage = SyncStage.COMPILING,
                            statusText = "Updating rules",
                            detailText = "",
                            progress = null,
                            isCompileOnly = true
                        )
                    }
                } else {
                    SyncProgressState(isSyncing = false)
                }

                val summaryMessage = buildRestoreSummary(
                    listCount = mergedLists.size,
                    ruleCount = restoredRules.size
                )
                val localRuleEstimate = estimateLocalRuleCount(mergedLists)

                _uiState.update { state ->
                    state.copy(
                        config = decoded.config,
                        filterLists = mergedLists,
                        customRules = restoredRules,
                        dbRules = if (database == null) localRuleEstimate else state.dbRules,
                        dbMmapBytes = if (database == null) {
                            (localRuleEstimate * 39L).coerceAtLeast(if (localRuleEstimate > 0L) 4096L else 0L)
                        } else {
                            state.dbMmapBytes
                        },
                        syncProgress = nextSync,
                        pendingUndo = null,
                        pendingUndoRemovedList = null,
                        transientMessage = summaryMessage
                    ).syncAppBypassFlags()
                }

                persistConfig(decoded.config)
                onConfigApplied?.invoke(decoded.config, true)
                onSyncScheduleChanged?.invoke(decoded.config.autoSyncInterval, decoded.config.autoSyncWifiOnly)

                val syncMode = if (needsDownload) {
                    FilterSyncMode.DOWNLOAD_MISSING
                } else {
                    FilterSyncMode.COMPILE_ONLY
                }
                if (database != null) {
                    viewModelScope.launch(Dispatchers.IO) {
                        runCatching {
                            database.withTransaction {
                                database.filterListDao().clearAll()
                                if (mergedLists.isNotEmpty()) {
                                    database.filterListDao().upsertAll(mergedLists)
                                }
                                database.customRuleDao().clearAll()
                                if (restoredRules.isNotEmpty()) {
                                    database.customRuleDao().upsertAll(restoredRules)
                                }
                            }
                        }
                        removedListIds.forEach { oldId ->
                            runCatching { onFilterListRemoved?.invoke(oldId) }
                        }
                        scheduleRuleRecompile(syncMode)
                    }
                } else {
                    scheduleRuleRecompile(syncMode)
                }
                return true
            }
        }
    }

    private fun buildRestoreSummary(listCount: Int, ruleCount: Int): String {
        val listPart = if (listCount == 1) "1 list" else "$listCount lists"
        val rulePart = if (ruleCount == 1) "1 rule" else "$ruleCount rules"
        return "Restored settings, $listPart, and $rulePart"
    }

    fun buildRedactedInsightsSummary(): String {
        val s = _uiState.value
        val topList = s.listAttribution.firstOrNull()?.name ?: "None"
        return buildString {
            appendLine("Nullgate Today's Summary (Redacted)")
            appendLine("Blocked today: %,d of %,d lookups (%.1f%%)".format(
                s.blockedQueries, s.totalQueries, s.blockRatePct
            ))
            appendLine("Answered locally: %.0f%% (%,d blocked, %,d cached)".format(
                s.localHandledPct, s.blockedQueries, s.cachedQueries
            ))
            appendLine("Top list: $topList (%,d active rules)".format(s.dbRules))
            append("100% on-device · Zero domains included")
        }
    }

    fun buildRedactedDiagnostics(): String {
        val s = _uiState.value
        return buildString {
            appendLine("Nullgate Diagnostics (Redacted)")
            appendLine("Engine: ${NativeBridge.version()} (nativeLoaded=${NativeBridge.isNativeLoaded})")
            appendLine("Gate: ${s.gateStatus.name} · Upstream: ${s.config.activeUpstreamSummary()}")
            appendLine("BlockMode: ${s.config.blockMode.wireValue} (TTL ${s.config.blockTtlSec}s)")
            appendLine("Cache: enabled=${s.config.cacheEnabled} cap=${s.config.cacheCapacity} min=${s.config.cacheMinTtlSec}s max=${s.config.cacheMaxTtlSec}s neg=${s.config.cacheNegativeTtlSec}s stale=${s.config.cacheServeStaleSec}s")
            appendLine("DB: %,d rules · %s mmap · RSS %.1f MB".format(
                s.dbRules, SampleTelemetry.formatBytes(s.dbMmapBytes), s.engineRssMb
            ))
            append("PrivateDNSConflict=${s.privateDnsConflict} · BatteryRestricted=${s.batteryRestricted} · AutoSync=${s.config.autoSyncInterval.name}(wifiOnly=${s.config.autoSyncWifiOnly}) · AppMode=${s.config.appFilterMode.name} · BypassedApps=${s.config.bypassedPackages.size} · AllowedApps=${s.config.allowedPackages.size}")
        }
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(transientMessage = msg) }
    }

    fun consumeTransientMessage() {
        _uiState.update { it.copy(transientMessage = null) }
    }

    private fun updateConfig(transform: (NullgateConfig) -> NullgateConfig) {
        val next = transform(_uiState.value.config)
        _uiState.update { it.copy(config = next).syncAppBypassFlags() }
        persistConfig(next)
        onConfigApplied?.invoke(next, false)
    }

    private fun scheduleTunnelRebuild(config: NullgateConfig) {
        val callback = onConfigApplied ?: return
        tunnelRebuildJob?.cancel()
        if (tunnelRebuildDebounceMs <= 0L) {
            callback(config, true)
            return
        }
        tunnelRebuildJob = viewModelScope.launch {
            delay(tunnelRebuildDebounceMs)
            callback(config, true)
        }
    }

    private fun NullgateUiState.syncAppBypassFlags(): NullgateUiState = copy(
        installedApps = installedApps.map { app ->
            val shouldBeBypassed = !isAppProtected(app.packageName)
            if (app.bypassed == shouldBeBypassed) app else app.copy(bypassed = shouldBeBypassed)
        }
    )

    private fun persistConfig(config: NullgateConfig) {
        hasLocalConfigEdit.set(true)
        if (preferencesStore == null) return
        persistChannel.trySend(config)
    }

    companion object {
        /**
         * Converts Rust's UTC-clock-indexed 24-hour ring (`bucket.hour = epoch_hour % 24`)
         * and persisted Room [HourlyRollupEntity] rows into chronological order:
         * slot `0` = 23 hours ago ... slot `23` = current hour (`Now`), independent of timezone.
         */
        internal fun buildChronologicalHourly24h(
            liveHourly: List<HourlyBucketDto>,
            rollups: List<HourlyRollupEntity>,
            nowMs: Long = System.currentTimeMillis(),
            recentLogs: List<QueryLogEntity> = emptyList()
        ): List<HourlyTrafficPoint> {
            val currentEpochHour = nowMs / 3_600_000L
            val oldestEpochHour = currentEpochHour - 23L
            val currentUtcHour = ((currentEpochHour % 24L) + 24L).toInt() % 24

            val merged = mutableMapOf<Long, Triple<Long, Long, Long>>()
            for (r in rollups) {
                if (r.hourEpoch in oldestEpochHour..currentEpochHour) {
                    merged[r.hourEpoch] = Triple(r.blockedCount, r.cachedCount, r.allowedCount)
                }
            }
            for (b in liveHourly) {
                val utcHour = b.hour.coerceIn(0, 23)
                val hoursAgo = (currentUtcHour - utcHour + 24) % 24
                val epochHour = currentEpochHour - hoursAgo
                val prev = merged[epochHour]
                merged[epochHour] = if (prev == null) {
                    Triple(b.blocked, b.cached, b.allowed)
                } else {
                    Triple(
                        maxOf(prev.first, b.blocked),
                        maxOf(prev.second, b.cached),
                        maxOf(prev.third, b.allowed)
                    )
                }
            }
            if (recentLogs.isNotEmpty()) {
                val logBuckets = mutableMapOf<Long, Triple<Long, Long, Long>>()
                for (row in recentLogs) {
                    val epochHour = row.timestampMs / 3_600_000L
                    if (epochHour in oldestEpochHour..currentEpochHour) {
                        val cur = logBuckets[epochHour] ?: Triple(0L, 0L, 0L)
                        logBuckets[epochHour] = when (row.outcome.lowercase(Locale.US)) {
                            "blocked" -> cur.copy(first = cur.first + 1L)
                            "cached" -> cur.copy(second = cur.second + 1L)
                            else -> cur.copy(third = cur.third + 1L)
                        }
                    }
                }
                for ((epochHour, counts) in logBuckets) {
                    val prev = merged[epochHour]
                    merged[epochHour] = if (prev == null) {
                        counts
                    } else {
                        Triple(
                            maxOf(prev.first, counts.first),
                            maxOf(prev.second, counts.second),
                            maxOf(prev.third, counts.third)
                        )
                    }
                }
            }

            return List(24) { slot ->
                val epochHour = oldestEpochHour + slot
                val counts = merged[epochHour]
                HourlyTrafficPoint(
                    hour = slot,
                    blocked = counts?.first ?: 0L,
                    cached = counts?.second ?: 0L,
                    allowed = counts?.third ?: 0L
                )
            }
        }
    }
}

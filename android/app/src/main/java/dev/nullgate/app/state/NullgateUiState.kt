package dev.nullgate.app.state

import dev.nullgate.app.data.AppFilterMode
import dev.nullgate.app.data.CustomRuleEntity
import dev.nullgate.app.data.FilterListEntity
import dev.nullgate.app.data.NullgateConfig
import dev.nullgate.app.data.NullgateDatabase
import dev.nullgate.app.data.SampleTelemetry
import dev.nullgate.app.vpn.DomainLookupResultDto

enum class GateStatus {
    OFF,
    ARMED,
    PAUSED
}

enum class QueryOutcome(val label: String) {
    BLOCKED("Blocked"),
    CACHED("Cached"),
    ALLOWED("Allowed")
}

enum class ActivityFilter(val label: String) {
    ALL("All"),
    BLOCKED("Blocked"),
    CACHED("Cached"),
    ALLOWED("Allowed")
}

enum class SyncStage {
    IDLE,
    PREPARING,
    DOWNLOADING,
    COMPILING,
    RELOADING
}

data class QueryItem(
    val id: Long,
    val domain: String,
    val qtype: String,
    val outcome: QueryOutcome,
    val listName: String,
    val latencyUs: Long,
    val timeLabel: String,
    val timestampMs: Long = 0L
)

data class GroupedQueryItem(
    val representative: QueryItem,
    val count: Int = 1,
    val qtypes: List<String> = listOf(representative.qtype),
    val activeOverrideAction: String? = null
) {
    val effectiveBlocked: Boolean
        get() = when (activeOverrideAction) {
            "allow" -> false
            "deny" -> true
            else -> representative.outcome == QueryOutcome.BLOCKED
        }
}

data class HourlyTrafficPoint(
    val hour: Int,
    val blocked: Long,
    val cached: Long,
    val allowed: Long
) {
    val total: Long get() = blocked + cached + allowed
}

data class ListAttributionItem(
    val name: String,
    val hits: Long,
    val share: Float
)

data class TopDomainItem(
    val domain: String,
    val hits: Long,
    val listName: String
)

data class LatencyBucket(
    val label: String,
    val count: Long,
    val isLocal: Boolean
)

data class InstalledAppItem(
    val packageName: String,
    val label: String,
    val bypassed: Boolean,
    val isSystemApp: Boolean = false
)

data class UndoOverrideAction(
    val domain: String,
    val newAction: String, // "allow" or "deny"
    val previousRule: CustomRuleEntity?,
    val previousOutcome: QueryOutcome,
    val previousListName: String
)

data class SyncProgressState(
    val isSyncing: Boolean = false,
    val stage: SyncStage = SyncStage.IDLE,
    val statusText: String = "",
    val detailText: String = "",
    val progress: Float? = null,
    val completedLists: Int = 0,
    val totalLists: Int = 0,
    val activeListId: Int? = null,
    val activeListIds: Set<Int> = emptySet(),
    val activeListName: String? = null,
    val activeDownloadsCount: Int = 0,
    val downloadedBytes: Long = 0L,
    val pendingListIds: Set<Int> = emptySet(),
    val failedListIds: Set<Int> = emptySet(),
    val isCompileOnly: Boolean = false,
    val lastError: String? = null
)

data class NullgateUiState(
    val gateStatus: GateStatus = GateStatus.ARMED,
    val pauseRemainingSec: Int = 0,
    val pauseIndefinite: Boolean = false,
    val showPreVpnDisclosure: Boolean = false,
    val config: NullgateConfig = NullgateConfig(),

    // Non-happy-path Trust Flags (SolCard 15 Status Screens discipline)
    val privateDnsConflict: Boolean = false,
    val privateDnsSpecifier: String? = null,
    val batteryRestricted: Boolean = false,
    val captivePortalDetected: Boolean = false,
    val upstreamDegraded: Boolean = false,
    val upstreamErrorMessage: String? = null,

    // Live Telemetry Counters
    val totalQueries: Long = 16_310L,
    val blockedQueries: Long = 4_962L,
    val cachedQueries: Long = 9_140L,
    val allowedQueries: Long = 2_208L,
    val dbRules: Long = 219_794L,
    val dbMmapBytes: Long = 8_940_000L,
    val engineRssMb: Double = 19.8,
    val medianLatencyMs: Double = 0.4,
    val p95LatencyMs: Double = 14.2,
    val lastSyncLabel: String = "Synced 18m ago",

    // Charts & Breakdowns
    val hourly24h: List<HourlyTrafficPoint> = SampleTelemetry.defaultHourly24h(),
    val queries: List<QueryItem> = SampleTelemetry.defaultQueries(),
    val activityFilter: ActivityFilter = ActivityFilter.ALL,
    val activitySearch: String = "",
    val filterLists: List<FilterListEntity> = NullgateDatabase.DEFAULT_FILTER_LISTS,
    val customRules: List<CustomRuleEntity> = SampleTelemetry.defaultCustomRules(),
    val installedApps: List<InstalledAppItem> = SampleTelemetry.defaultInstalledApps(),
    val appsSearchQuery: String = "",
    val showSystemApps: Boolean = false,
    val isLoadingApps: Boolean = false,
    val listAttribution: List<ListAttributionItem> = SampleTelemetry.defaultListAttribution(),
    val topBlockedDomains: List<TopDomainItem> = SampleTelemetry.defaultTopBlockedDomains(),
    val qtypeCounts: Map<String, Long> = mapOf(
        "A" to 7_410L,
        "AAAA" to 5_890L,
        "HTTPS" to 2_640L,
        "OTHER" to 370L
    ),
    val latencyBuckets: List<LatencyBucket> = SampleTelemetry.defaultLatencyBuckets(),

    // Interactive helpers
    val syncProgress: SyncProgressState = SyncProgressState(),
    val domainTestInput: String = "",
    val domainTestResult: DomainLookupResultDto? = null,
    val pendingUndo: UndoOverrideAction? = null,
    val pendingUndoRemovedList: FilterListEntity? = null,
    val transientMessage: String? = null
) {
    val isBatteryBannerVisible: Boolean
        get() = batteryRestricted && System.currentTimeMillis() >= config.batteryBannerDismissedUntilMs

    val hasActiveRules: Boolean
        get() = dbRules > 0L || customRules.isNotEmpty()
    val localHandledCount: Long
        get() = blockedQueries + cachedQueries

    val localHandledPct: Double
        get() = if (totalQueries == 0L) 0.0 else (localHandledCount * 100.0) / totalQueries

    val blockRatePct: Double
        get() = if (totalQueries == 0L) 0.0 else (blockedQueries * 100.0) / totalQueries

    val cacheHitPct: Double
        get() = if (totalQueries == 0L) 0.0 else (cachedQueries * 100.0) / totalQueries

    /**
     * Single source of truth for whether a package is routed through Nullgate DNS filtering.
     */
    fun isAppProtected(packageName: String): Boolean = when (config.appFilterMode) {
        AppFilterMode.PROTECT_ALL_EXCEPT -> packageName !in config.bypassedPackages
        AppFilterMode.PROTECT_ONLY_SELECTED -> packageName in config.allowedPackages
    }

    /**
     * Plain-English summary shown on Settings -> Protection -> App exceptions.
     */
    fun appExceptionsSummary(): String = when (config.appFilterMode) {
        AppFilterMode.PROTECT_ALL_EXCEPT -> when (val n = config.bypassedPackages.size) {
            0 -> "All apps protected"
            1 -> "1 app bypassed"
            else -> "$n apps bypassed"
        }

        AppFilterMode.PROTECT_ONLY_SELECTED -> when (val n = config.allowedPackages.size) {
            0 -> "No apps selected"
            1 -> "1 app protected"
            else -> "$n apps protected"
        }
    }

    /**
     * Short count badge shown in the top-right of the Apps screen.
     */
    fun appsHeaderCountLabel(): String = when (config.appFilterMode) {
        AppFilterMode.PROTECT_ALL_EXCEPT -> when (val n = config.bypassedPackages.size) {
            0 -> "All protected"
            else -> "$n bypassed"
        }

        AppFilterMode.PROTECT_ONLY_SELECTED -> when (val n = config.allowedPackages.size) {
            0 -> "None selected"
            else -> "$n protected"
        }
    }

    fun filteredInstalledApps(): List<InstalledAppItem> {
        val query = appsSearchQuery.trim()
        return installedApps.filter { app ->
            val passesSystem = showSystemApps || !app.isSystemApp
            val passesQuery = query.isEmpty() ||
                app.label.contains(query, ignoreCase = true) ||
                app.packageName.contains(query, ignoreCase = true)
            passesSystem && passesQuery
        }
    }

    /**
     * Every blocked or locally cached query avoids waking the cellular/Wi-Fi modem for a DNS
     * round-trip. Conservative Cohort-of-One estimate: 1 radio tail avoidance per ~3 local hits.
     */
    val radioWakeupsSaved: Long
        get() = ((blockedQueries + cachedQueries) * 0.34).toLong()

    val blockedFraction: Float
        get() = if (totalQueries == 0L) 0f else blockedQueries.toFloat() / totalQueries.toFloat()

    val cachedFraction: Float
        get() = if (totalQueries == 0L) 0f else cachedQueries.toFloat() / totalQueries.toFloat()

    val allowedFraction: Float
        get() = if (totalQueries == 0L) 0f else allowedQueries.toFloat() / totalQueries.toFloat()

    val formattedPauseClock: String
        get() {
            if (pauseIndefinite) return "Until restart"
            val mins = pauseRemainingSec / 60
            val secs = pauseRemainingSec % 60
            return "%02d:%02d".format(mins, secs)
        }

    fun activeCustomRuleFor(domain: String): CustomRuleEntity? {
        val normalized = domain.trim().lowercase()
        if (normalized.isEmpty()) return null
        return customRules.firstOrNull { rule ->
            val rDom = rule.domain.trim().lowercase()
            if (rule.wildcard) {
                normalized == rDom || normalized.endsWith(".$rDom")
            } else {
                normalized == rDom
            }
        }
    }

    val filteredQueries: List<QueryItem>
        get() {
            val q = activitySearch.trim().lowercase()
            return queries.filter { item ->
                val matchesFilter = when (activityFilter) {
                    ActivityFilter.ALL -> true
                    ActivityFilter.BLOCKED -> item.outcome == QueryOutcome.BLOCKED
                    ActivityFilter.CACHED -> item.outcome == QueryOutcome.CACHED
                    ActivityFilter.ALLOWED -> item.outcome == QueryOutcome.ALLOWED || item.outcome == QueryOutcome.CACHED
                }
                val matchesSearch = q.isEmpty() ||
                    item.domain.lowercase().contains(q) ||
                    item.listName.lowercase().contains(q)
                matchesFilter && matchesSearch
            }
        }

    val groupedFilteredQueries: List<GroupedQueryItem>
        get() {
            val items = filteredQueries
            if (items.isEmpty()) return emptyList()
            val result = mutableListOf<GroupedQueryItem>()
            var idx = 0
            while (idx < items.size) {
                val head = items[idx]
                val qtypes = linkedSetOf(head.qtype)
                var count = 1
                var nextIdx = idx + 1
                while (nextIdx < items.size) {
                    val candidate = items[nextIdx]
                    val sameDomain = candidate.domain.equals(head.domain, ignoreCase = true)
                    val sameOutcome = candidate.outcome == head.outcome
                    val sameList = candidate.listName.equals(head.listName, ignoreCase = true)
                    val closeInTime = head.timestampMs == 0L || candidate.timestampMs == 0L ||
                        kotlin.math.abs(head.timestampMs - candidate.timestampMs) <= 60_000L
                    if (sameDomain && sameOutcome && sameList && closeInTime) {
                        count++
                        qtypes += candidate.qtype
                        nextIdx++
                    } else {
                        break
                    }
                }
                val overrideAction = activeCustomRuleFor(head.domain)?.action
                result += GroupedQueryItem(
                    representative = head,
                    count = count,
                    qtypes = qtypes.toList(),
                    activeOverrideAction = overrideAction
                )
                idx = nextIdx
            }
            return result
        }
}

package dev.nullgate.app.vpn

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class CompileListEntryDto(
    val id: Int,
    val name: String,
    val path: String,
    val action: String = "deny"
)

@Serializable
data class CustomRuleDto(
    val domain: String,
    val action: String,
    val wildcard: Boolean = true
)

@Serializable
data class CompileSpecDto(
    val lists: List<CompileListEntryDto>,
    @SerialName("custom_rules")
    val customRules: List<CustomRuleDto> = emptyList()
)

@Serializable
data class CompileResultDto(
    val ok: Boolean,
    val rules: Int = 0,
    @SerialName("file_bytes")
    val fileBytes: Long = 0L,
    @SerialName("compile_ms")
    val compileMs: Long = 0L,
    val error: String? = null
)

@Serializable
data class EngineConfigDto(
    @SerialName("block_mode")
    val blockMode: String = "null_ip",
    @SerialName("block_ttl_sec")
    val blockTtlSec: Int = 120,
    @SerialName("cache_enabled")
    val cacheEnabled: Boolean = true,
    @SerialName("cache_capacity")
    val cacheCapacity: Int = 4096,
    @SerialName("cache_min_ttl_sec")
    val cacheMinTtlSec: Int = 30,
    @SerialName("cache_max_ttl_sec")
    val cacheMaxTtlSec: Int = 86400,
    @SerialName("cache_negative_ttl_sec")
    val cacheNegativeTtlSec: Int = 60,
    @SerialName("cache_serve_stale_sec")
    val cacheServeStaleSec: Int = 30,
    @SerialName("upstream_protocol")
    val upstreamProtocol: String = "doh",
    @SerialName("upstream_address")
    val upstreamAddress: String = "1.1.1.1:443",
    @SerialName("upstream_sni")
    val upstreamSni: String = "cloudflare-dns.com",
    @SerialName("upstream_doh_url")
    val upstreamDohUrl: String = "https://cloudflare-dns.com/dns-query",
    @SerialName("upstream_bootstrap_ips")
    val upstreamBootstrapIps: List<String> = listOf("1.1.1.1", "1.0.0.1"),
    @SerialName("fast_reject_dot_853")
    val fastRejectDot853: Boolean = true,
    @SerialName("analytics_ring_cap")
    val analyticsRingCap: Int = 4096
)

@Serializable
data class ListHitDto(
    val id: Int,
    val name: String,
    val hits: Long
)

@Serializable
data class HourlyBucketDto(
    val hour: Int,
    val blocked: Long,
    val cached: Long,
    val allowed: Long
)

@Serializable
data class QueryEventDto(
    @SerialName("ts_ms")
    val tsMs: Long,
    val domain: String,
    val qtype: Int,
    val outcome: String,
    @SerialName("list_id")
    val listId: Int = -1,
    @SerialName("list_name")
    val listName: String = "",
    @SerialName("latency_us")
    val latencyUs: Long = 0L,
    val uid: Int = 0
)

@Serializable
data class AnalyticsSnapshotDto(
    @SerialName("total_queries")
    val totalQueries: Long = 0L,
    @SerialName("blocked_queries")
    val blockedQueries: Long = 0L,
    @SerialName("cached_queries")
    val cachedQueries: Long = 0L,
    @SerialName("negative_cached_queries")
    val negativeCachedQueries: Long = 0L,
    @SerialName("allowed_queries")
    val allowedQueries: Long = 0L,
    @SerialName("upstream_errors")
    val upstreamErrors: Long = 0L,
    @SerialName("db_rules")
    val dbRules: Long = 0L,
    @SerialName("db_mmap_bytes")
    val dbMmapBytes: Long = 0L,
    @SerialName("process_rss_kib")
    val processRssKib: Long = 0L,
    @SerialName("latency_buckets")
    val latencyBuckets: List<Long> = emptyList(),
    @SerialName("qtype_counts")
    val qtypeCounts: Map<String, Long> = emptyMap(),
    @SerialName("list_hits")
    val listHits: List<ListHitDto> = emptyList(),
    @SerialName("hourly_24h")
    val hourly24h: List<HourlyBucketDto> = emptyList(),
    val events: List<QueryEventDto> = emptyList()
)

@Serializable
data class DomainLookupResultDto(
    val blocked: Boolean,
    val matched: Boolean,
    val wildcard: Boolean = false,
    @SerialName("list_id")
    val listId: Int = -1,
    @SerialName("list_name")
    val listName: String = ""
)

fun qtypeToLabel(qtype: Int): String = when (qtype) {
    1 -> "A"
    28 -> "AAAA"
    65 -> "HTTPS"
    64 -> "SVCB"
    5 -> "CNAME"
    16 -> "TXT"
    12 -> "PTR"
    33 -> "SRV"
    else -> "TYPE$qtype"
}

package dev.nullgate.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dev.nullgate.app.vpn.EngineConfigDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream

private val Context.nullgateDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "nullgate_preferences"
)

@Serializable
enum class UpstreamPreset(
    val label: String,
    val protocol: String,
    val protocolBadge: String,
    val address: String,
    val sni: String,
    val dohUrl: String,
    val bootstrapIps: List<String>,
    val subtitle: String
) {
    CLOUDFLARE_DOH(
        label = "Cloudflare",
        protocol = "doh",
        protocolBadge = "DoH",
        address = "1.1.1.1:443",
        sni = "cloudflare-dns.com",
        dohUrl = "https://cloudflare-dns.com/dns-query",
        bootstrapIps = listOf("1.1.1.1", "1.0.0.1", "2606:4700:4700::1111", "2606:4700:4700::1001"),
        subtitle = "1.1.1.1 · Anycast"
    ),
    QUAD9_DOH(
        label = "Quad9",
        protocol = "doh",
        protocolBadge = "DoH",
        address = "9.9.9.9:443",
        sni = "dns.quad9.net",
        dohUrl = "https://dns.quad9.net/dns-query",
        bootstrapIps = listOf("9.9.9.9", "149.112.112.112", "2620:fe::fe"),
        subtitle = "9.9.9.9 · Malware filter"
    ),
    MULLVAD_DOH(
        label = "Mullvad",
        protocol = "doh",
        protocolBadge = "DoH",
        address = "194.242.2.2:443",
        sni = "dns.mullvad.net",
        dohUrl = "https://dns.mullvad.net/dns-query",
        bootstrapIps = listOf("194.242.2.2", "2a07:e340::2"),
        subtitle = "Zero-log · Sweden"
    ),
    ADGUARD_DOH(
        label = "AdGuard",
        protocol = "doh",
        protocolBadge = "DoH",
        address = "94.140.14.14:443",
        sni = "dns.adguard-dns.com",
        dohUrl = "https://dns.adguard-dns.com/dns-query",
        bootstrapIps = listOf("94.140.14.14", "94.140.15.15", "2a10:50c0::ad1:ff"),
        subtitle = "94.140.14.14 · Clean"
    ),
    CLOUDFLARE_DOT(
        label = "Cloudflare DoT",
        protocol = "dot",
        protocolBadge = "DoT",
        address = "1.1.1.1:853",
        sni = "one.one.one.one",
        dohUrl = "",
        bootstrapIps = listOf("1.1.1.1", "1.0.0.1", "2606:4700:4700::1111", "2606:4700:4700::1001"),
        subtitle = "TLS 853 · Pooled"
    ),
    QUAD9_DOT(
        label = "Quad9 DoT",
        protocol = "dot",
        protocolBadge = "DoT",
        address = "9.9.9.9:853",
        sni = "dns.quad9.net",
        dohUrl = "",
        bootstrapIps = listOf("9.9.9.9", "149.112.112.112", "2620:fe::fe"),
        subtitle = "TLS 853 · Swiss"
    ),
    CUSTOM(
        label = "Custom",
        protocol = "doh",
        protocolBadge = "Custom",
        address = "1.1.1.1:443",
        sni = "cloudflare-dns.com",
        dohUrl = "https://cloudflare-dns.com/dns-query",
        bootstrapIps = listOf("1.1.1.1"),
        subtitle = "Custom DoH, DoT, or UDP endpoint"
    )
}

@Serializable
enum class BlockMode(
    val wireValue: String,
    val label: String,
    val detail: String
) {
    NULL_IP(
        wireValue = "null_ip",
        label = "0.0.0.0 Null IP",
        detail = "Instant zero-route (0.0.0.0 / ::) — avoids app retry storms"
    ),
    NXDOMAIN(
        wireValue = "nxdomain",
        label = "NXDOMAIN",
        detail = "RFC non-existent domain response"
    ),
    NODATA_SOA(
        wireValue = "nodata_soa",
        label = "NODATA SOA",
        detail = "Empty answer with synthetic SOA negative authority"
    )
}

@Serializable
enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    DARK("Dark"),
    LIGHT("Light")
}

@Serializable
enum class AppFilterMode(val label: String) {
    PROTECT_ALL_EXCEPT("All except"),
    PROTECT_ONLY_SELECTED("Only selected")
}

@Serializable
enum class AutoSyncInterval(val hours: Long, val label: String) {
    DAILY(24L, "Daily"),
    THREE_DAYS(72L, "3 days"),
    WEEKLY(168L, "Weekly")
}

@Serializable
data class NullgateConfig(
    val schemaVersion: Int = 1,
    val upstreamPreset: UpstreamPreset = UpstreamPreset.CLOUDFLARE_DOH,
    val customProtocol: String = "doh",
    val customAddress: String = "1.1.1.1:443",
    val customSni: String = "cloudflare-dns.com",
    val customDohUrl: String = "https://cloudflare-dns.com/dns-query",
    val blockMode: BlockMode = BlockMode.NULL_IP,
    val blockTtlSec: Int = 120,
    val cacheEnabled: Boolean = true,
    val cacheCapacity: Int = 4096,
    val cacheMinTtlSec: Int = 30,
    val cacheMaxTtlSec: Int = 86_400,
    val cacheNegativeTtlSec: Int = 60,
    val cacheServeStaleSec: Int = 30,
    val fastRejectDot853: Boolean = true,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val privacyBlur: Boolean = false,
    val activityLoggingEnabled: Boolean = true,
    val firstRunBannerDismissed: Boolean = false,
    val batteryBannerDismissedUntilMs: Long = 0L,
    val pauseDurationMinutes: Int = 15,
    val appFilterMode: AppFilterMode = AppFilterMode.PROTECT_ALL_EXCEPT,
    val bypassedPackages: Set<String> = emptySet(),
    val allowedPackages: Set<String> = emptySet(),
    val startOnBoot: Boolean = false,
    val autoSyncInterval: AutoSyncInterval = AutoSyncInterval.DAILY,
    val autoSyncWifiOnly: Boolean = true
) {
    fun toEngineConfigDto(): EngineConfigDto {
        val isCustom = upstreamPreset == UpstreamPreset.CUSTOM
        return EngineConfigDto(
            blockMode = blockMode.wireValue,
            blockTtlSec = blockTtlSec.coerceIn(5, 3600),
            cacheEnabled = cacheEnabled,
            cacheCapacity = cacheCapacity.coerceIn(256, 32_768),
            cacheMinTtlSec = cacheMinTtlSec.coerceIn(0, 3600),
            cacheMaxTtlSec = cacheMaxTtlSec.coerceIn(60, 604_800),
            cacheNegativeTtlSec = cacheNegativeTtlSec.coerceIn(0, 3600),
            cacheServeStaleSec = cacheServeStaleSec.coerceIn(0, 300),
            upstreamProtocol = if (isCustom) customProtocol else upstreamPreset.protocol,
            upstreamAddress = if (isCustom) customAddress else upstreamPreset.address,
            upstreamSni = if (isCustom) customSni else upstreamPreset.sni,
            upstreamDohUrl = if (isCustom) customDohUrl else upstreamPreset.dohUrl,
            upstreamBootstrapIps = upstreamPreset.bootstrapIps,
            fastRejectDot853 = fastRejectDot853,
            analyticsRingCap = 4096
        )
    }

    fun activeProviderName(): String = when (upstreamPreset) {
        UpstreamPreset.CLOUDFLARE_DOH, UpstreamPreset.CLOUDFLARE_DOT -> "Cloudflare"
        UpstreamPreset.QUAD9_DOH, UpstreamPreset.QUAD9_DOT -> "Quad9"
        UpstreamPreset.MULLVAD_DOH -> "Mullvad"
        UpstreamPreset.ADGUARD_DOH -> "AdGuard"
        UpstreamPreset.CUSTOM -> "Custom"
    }

    fun activeUpstreamSummary(): String {
        return if (upstreamPreset == UpstreamPreset.CUSTOM) {
            "Custom ${customProtocol.uppercase()} ($customSni)"
        } else {
            "${upstreamPreset.label} ${upstreamPreset.protocolBadge}"
        }
    }

    companion object {
        private val exportJsonCodec = Json {
            prettyPrint = true
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        fun toJson(config: NullgateConfig): String = exportJsonCodec.encodeToString(config)

        fun fromJson(raw: String): Result<NullgateConfig> = runCatching {
            val parsed = exportJsonCodec.decodeFromString<NullgateConfig>(raw)
            parsed.copy(
                blockTtlSec = parsed.blockTtlSec.coerceIn(5, 3600),
                cacheMinTtlSec = parsed.cacheMinTtlSec.coerceIn(0, 3600),
                cacheMaxTtlSec = parsed.cacheMaxTtlSec.coerceIn(60, 604_800),
                cacheNegativeTtlSec = parsed.cacheNegativeTtlSec.coerceIn(0, 3600),
                cacheServeStaleSec = parsed.cacheServeStaleSec.coerceIn(0, 300),
                pauseDurationMinutes = parsed.pauseDurationMinutes.coerceIn(1, 480)
            )
        }
    }
}

class PreferencesStore(private val context: Context) {

    private object Keys {
        val UPSTREAM_PRESET = stringPreferencesKey("upstream_preset")
        val CUSTOM_PROTOCOL = stringPreferencesKey("custom_protocol")
        val CUSTOM_ADDRESS = stringPreferencesKey("custom_address")
        val CUSTOM_SNI = stringPreferencesKey("custom_sni")
        val CUSTOM_DOH_URL = stringPreferencesKey("custom_doh_url")
        val BLOCK_MODE = stringPreferencesKey("block_mode")
        val BLOCK_TTL_SEC = intPreferencesKey("block_ttl_sec")
        val CACHE_ENABLED = booleanPreferencesKey("cache_enabled")
        val CACHE_CAPACITY = intPreferencesKey("cache_capacity")
        val CACHE_MIN_TTL = intPreferencesKey("cache_min_ttl")
        val CACHE_MAX_TTL = intPreferencesKey("cache_max_ttl")
        val CACHE_NEG_TTL = intPreferencesKey("cache_neg_ttl")
        val CACHE_SERVE_STALE = intPreferencesKey("cache_serve_stale")
        val FAST_REJECT_DOT_853 = booleanPreferencesKey("fast_reject_dot_853")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val PRIVACY_BLUR = booleanPreferencesKey("privacy_blur")
        val ACTIVITY_LOGGING_ENABLED = booleanPreferencesKey("activity_logging_enabled")
        val FIRST_RUN_DISMISSED = booleanPreferencesKey("first_run_dismissed")
        val BATTERY_BANNER_DISMISSED_UNTIL = longPreferencesKey("battery_banner_dismissed_until_ms")
        val PAUSE_DURATION_MIN = intPreferencesKey("pause_duration_min")
        val APP_FILTER_MODE = stringPreferencesKey("app_filter_mode")
        val BYPASSED_PACKAGES = stringSetPreferencesKey("bypassed_packages")
        val ALLOWED_PACKAGES = stringSetPreferencesKey("allowed_packages")
        val START_ON_BOOT = booleanPreferencesKey("start_on_boot")
        val AUTO_SYNC_INTERVAL = stringPreferencesKey("auto_sync_interval")
        val AUTO_SYNC_WIFI_ONLY = booleanPreferencesKey("auto_sync_wifi_only")
    }

    val configFlow: Flow<NullgateConfig> = context.nullgateDataStore.data.map { prefs ->
        NullgateConfig(
            upstreamPreset = prefs[Keys.UPSTREAM_PRESET]
                ?.let { runCatching { UpstreamPreset.valueOf(it) }.getOrNull() }
                ?: UpstreamPreset.CLOUDFLARE_DOH,
            customProtocol = prefs[Keys.CUSTOM_PROTOCOL] ?: "doh",
            customAddress = prefs[Keys.CUSTOM_ADDRESS] ?: "1.1.1.1:443",
            customSni = prefs[Keys.CUSTOM_SNI] ?: "cloudflare-dns.com",
            customDohUrl = prefs[Keys.CUSTOM_DOH_URL] ?: "https://cloudflare-dns.com/dns-query",
            blockMode = prefs[Keys.BLOCK_MODE]
                ?.let { runCatching { BlockMode.valueOf(it) }.getOrNull() }
                ?: BlockMode.NULL_IP,
            blockTtlSec = prefs[Keys.BLOCK_TTL_SEC] ?: 120,
            cacheEnabled = prefs[Keys.CACHE_ENABLED] ?: true,
            cacheCapacity = prefs[Keys.CACHE_CAPACITY] ?: 4096,
            cacheMinTtlSec = prefs[Keys.CACHE_MIN_TTL] ?: 30,
            cacheMaxTtlSec = prefs[Keys.CACHE_MAX_TTL] ?: 86_400,
            cacheNegativeTtlSec = prefs[Keys.CACHE_NEG_TTL] ?: 60,
            cacheServeStaleSec = prefs[Keys.CACHE_SERVE_STALE] ?: 30,
            fastRejectDot853 = prefs[Keys.FAST_REJECT_DOT_853] ?: true,
            themeMode = prefs[Keys.THEME_MODE]
                ?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.DARK,
            privacyBlur = prefs[Keys.PRIVACY_BLUR] ?: false,
            activityLoggingEnabled = prefs[Keys.ACTIVITY_LOGGING_ENABLED] ?: true,
            firstRunBannerDismissed = prefs[Keys.FIRST_RUN_DISMISSED] ?: false,
            batteryBannerDismissedUntilMs = prefs[Keys.BATTERY_BANNER_DISMISSED_UNTIL] ?: 0L,
            pauseDurationMinutes = prefs[Keys.PAUSE_DURATION_MIN] ?: 15,
            appFilterMode = prefs[Keys.APP_FILTER_MODE]
                ?.let { runCatching { AppFilterMode.valueOf(it) }.getOrNull() }
                ?: AppFilterMode.PROTECT_ALL_EXCEPT,
            bypassedPackages = prefs[Keys.BYPASSED_PACKAGES] ?: emptySet(),
            allowedPackages = prefs[Keys.ALLOWED_PACKAGES] ?: emptySet(),
            startOnBoot = prefs[Keys.START_ON_BOOT] ?: false,
            autoSyncInterval = prefs[Keys.AUTO_SYNC_INTERVAL]
                ?.let { runCatching { AutoSyncInterval.valueOf(it) }.getOrNull() }
                ?: AutoSyncInterval.DAILY,
            autoSyncWifiOnly = prefs[Keys.AUTO_SYNC_WIFI_ONLY] ?: true
        )
    }

    suspend fun currentConfig(): NullgateConfig = configFlow.first()

    suspend fun updateConfig(transform: (NullgateConfig) -> NullgateConfig) {
        val next = transform(currentConfig())
        saveConfig(next)
    }

    suspend fun saveConfig(config: NullgateConfig) {
        context.nullgateDataStore.edit { prefs ->
            prefs[Keys.UPSTREAM_PRESET] = config.upstreamPreset.name
            prefs[Keys.CUSTOM_PROTOCOL] = config.customProtocol
            prefs[Keys.CUSTOM_ADDRESS] = config.customAddress
            prefs[Keys.CUSTOM_SNI] = config.customSni
            prefs[Keys.CUSTOM_DOH_URL] = config.customDohUrl
            prefs[Keys.BLOCK_MODE] = config.blockMode.name
            prefs[Keys.BLOCK_TTL_SEC] = config.blockTtlSec
            prefs[Keys.CACHE_ENABLED] = config.cacheEnabled
            prefs[Keys.CACHE_CAPACITY] = config.cacheCapacity
            prefs[Keys.CACHE_MIN_TTL] = config.cacheMinTtlSec
            prefs[Keys.CACHE_MAX_TTL] = config.cacheMaxTtlSec
            prefs[Keys.CACHE_NEG_TTL] = config.cacheNegativeTtlSec
            prefs[Keys.CACHE_SERVE_STALE] = config.cacheServeStaleSec
            prefs[Keys.FAST_REJECT_DOT_853] = config.fastRejectDot853
            prefs[Keys.THEME_MODE] = config.themeMode.name
            prefs[Keys.PRIVACY_BLUR] = config.privacyBlur
            prefs[Keys.ACTIVITY_LOGGING_ENABLED] = config.activityLoggingEnabled
            prefs[Keys.FIRST_RUN_DISMISSED] = config.firstRunBannerDismissed
            prefs[Keys.BATTERY_BANNER_DISMISSED_UNTIL] = config.batteryBannerDismissedUntilMs
            prefs[Keys.PAUSE_DURATION_MIN] = config.pauseDurationMinutes
            prefs[Keys.APP_FILTER_MODE] = config.appFilterMode.name
            prefs[Keys.BYPASSED_PACKAGES] = config.bypassedPackages
            prefs[Keys.ALLOWED_PACKAGES] = config.allowedPackages
            prefs[Keys.START_ON_BOOT] = config.startOnBoot
            prefs[Keys.AUTO_SYNC_INTERVAL] = config.autoSyncInterval.name
            prefs[Keys.AUTO_SYNC_WIFI_ONLY] = config.autoSyncWifiOnly
        }
        writeCrossProcessSnapshot(context, config)
    }

    companion object {
        private const val SNAPSHOT_FILENAME = "nullgate_config_snapshot.json"
        private const val SNAPSHOT_TMP_FILENAME = "nullgate_config_snapshot.json.tmp"

        /**
         * Atomically persists a compact JSON mirror of [NullgateConfig] in `filesDir` so the
         * separate `:vpn` process always reads fresh settings on tile/boot/pause-timer resume
         * without relying on single-process DataStore in-memory caches.
         */
        fun writeCrossProcessSnapshot(context: Context, config: NullgateConfig) {
            runCatching {
                val appContext = context.applicationContext ?: context
                val dir = appContext.filesDir
                val tmp = File(dir, SNAPSHOT_TMP_FILENAME)
                val dest = File(dir, SNAPSHOT_FILENAME)
                val bytes = NullgateConfig.toJson(config).toByteArray(Charsets.UTF_8)
                FileOutputStream(tmp).use { out ->
                    out.write(bytes)
                    out.fd.sync()
                }
                if (!tmp.renameTo(dest)) {
                    dest.writeBytes(bytes)
                    tmp.delete()
                }
            }
        }

        fun readCrossProcessSnapshot(context: Context): NullgateConfig? {
            return runCatching {
                val appContext = context.applicationContext ?: context
                val file = File(appContext.filesDir, SNAPSHOT_FILENAME)
                if (!file.exists()) return null
                NullgateConfig.fromJson(file.readText(Charsets.UTF_8)).getOrNull()
            }.getOrNull()
        }
    }
}

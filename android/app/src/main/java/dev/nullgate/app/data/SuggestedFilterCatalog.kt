package dev.nullgate.app.data

enum class SuggestedListCategory(
    val label: String,
    val shortLabel: String
) {
    ESSENTIALS("Ads & Trackers", "Ads & Trackers"),
    SECURITY("Security & Malware", "Security"),
    TELEMETRY("Device Telemetry", "Telemetry"),
    CONTENT("Content Control", "Content")
}

/**
 * Curated HTTPS DNS filter list suggestion.
 *
 * Nullgate bundles ZERO pre-built blocklists in the APK: every entry here is pure
 * URL metadata (~1.5 KB total) downloaded on-device only when the user enables or adds it.
 */
data class SuggestedFilterList(
    val id: Int,
    val name: String,
    val description: String,
    val url: String,
    val category: SuggestedListCategory,
    val estimatedRules: Int,
    val sizeHint: String,
    val recommended: Boolean = false
) {
    fun toEntity(enabled: Boolean = true): FilterListEntity = FilterListEntity(
        id = id,
        name = name,
        description = description,
        url = url,
        category = category.shortLabel,
        enabled = enabled,
        ruleCount = 0,
        lastSyncedMs = 0L,
        isCustom = false,
        action = "deny"
    )
}

object SuggestedFilterCatalog {

    const val CUSTOM_LIST_MIN_ID = 100

    val OISD_BIG = SuggestedFilterList(
        id = 0,
        name = "OISD Big",
        description = "Everyday ads and trackers without breaking sites",
        url = "https://big.oisd.nl/domainswild",
        category = SuggestedListCategory.ESSENTIALS,
        estimatedRules = 220_000,
        sizeHint = "220k domains",
        recommended = true
    )

    val HAGEZI_ULTIMATE = SuggestedFilterList(
        id = 1,
        name = "HaGeZi Ultimate",
        description = "Strictest ad, tracker, and telemetry blocking",
        url = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/ultimate.txt",
        category = SuggestedListCategory.ESSENTIALS,
        estimatedRules = 310_000,
        sizeHint = "310k domains"
    )

    val STEVEN_BLACK = SuggestedFilterList(
        id = 2,
        name = "StevenBlack Hosts",
        description = "Unified adware and malware hosts list",
        url = "https://raw.githubusercontent.com/StevenBlack/hosts/master/hosts",
        category = SuggestedListCategory.ESSENTIALS,
        estimatedRules = 85_000,
        sizeHint = "85k domains"
    )

    val ADGUARD_DNS = SuggestedFilterList(
        id = 10,
        name = "AdGuard DNS Filter",
        description = "Lightweight ad and tracker protection",
        url = "https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt",
        category = SuggestedListCategory.ESSENTIALS,
        estimatedRules = 65_000,
        sizeHint = "65k domains"
    )

    val HAGEZI_PRO = SuggestedFilterList(
        id = 11,
        name = "HaGeZi Multi Pro",
        description = "Balanced ads, trackers, and telemetry",
        url = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/pro.txt",
        category = SuggestedListCategory.ESSENTIALS,
        estimatedRules = 230_000,
        sizeHint = "230k domains"
    )

    val HAGEZI_TIF_MEDIUM = SuggestedFilterList(
        id = 12,
        name = "HaGeZi Threat Intelligence",
        description = "Malware, phishing, and scam domains",
        url = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/tif.medium.txt",
        category = SuggestedListCategory.SECURITY,
        estimatedRules = 160_000,
        sizeHint = "160k domains"
    )

    val HAGEZI_BYPASS = SuggestedFilterList(
        id = 13,
        name = "DoH / VPN Bypass Block",
        description = "Stops apps from bypassing local DNS",
        url = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/doh-vpn-proxy-bypass.txt",
        category = SuggestedListCategory.SECURITY,
        estimatedRules = 3_000,
        sizeHint = "3k domains"
    )

    val HAGEZI_NATIVE_SAMSUNG = SuggestedFilterList(
        id = 14,
        name = "Samsung Telemetry",
        description = "Blocks native Samsung tracking and diagnostics",
        url = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/native.samsung.txt",
        category = SuggestedListCategory.TELEMETRY,
        estimatedRules = 200,
        sizeHint = "Lightweight"
    )

    val HAGEZI_NATIVE_XIAOMI = SuggestedFilterList(
        id = 15,
        name = "Xiaomi Telemetry",
        description = "Blocks Xiaomi, MIUI, and HyperOS tracking",
        url = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/native.xiaomi.txt",
        category = SuggestedListCategory.TELEMETRY,
        estimatedRules = 400,
        sizeHint = "Lightweight"
    )

    val HAGEZI_NATIVE_WINDOWS = SuggestedFilterList(
        id = 16,
        name = "Windows & Office Telemetry",
        description = "Blocks Microsoft Windows and Office diagnostics",
        url = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/native.winoffice.txt",
        category = SuggestedListCategory.TELEMETRY,
        estimatedRules = 300,
        sizeHint = "Lightweight"
    )

    val HAGEZI_NSFW = SuggestedFilterList(
        id = 17,
        name = "Adult Content",
        description = "Blocks adult and explicit domains",
        url = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/nsfw.txt",
        category = SuggestedListCategory.CONTENT,
        estimatedRules = 250_000,
        sizeHint = "250k domains"
    )

    val HAGEZI_GAMBLING = SuggestedFilterList(
        id = 18,
        name = "Gambling",
        description = "Blocks online betting and casino domains",
        url = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/gambling.txt",
        category = SuggestedListCategory.CONTENT,
        estimatedRules = 90_000,
        sizeHint = "90k domains"
    )

    val HAGEZI_SOCIAL = SuggestedFilterList(
        id = 19,
        name = "Social Media",
        description = "Blocks major social networks for focus",
        url = "https://raw.githubusercontent.com/hagezi/dns-blocklists/main/wildcard/social.txt",
        category = SuggestedListCategory.CONTENT,
        estimatedRules = 5_000,
        sizeHint = "5k domains"
    )

    val ALL: List<SuggestedFilterList> = listOf(
        OISD_BIG,
        ADGUARD_DNS,
        HAGEZI_PRO,
        HAGEZI_ULTIMATE,
        STEVEN_BLACK,
        HAGEZI_TIF_MEDIUM,
        HAGEZI_BYPASS,
        HAGEZI_NATIVE_SAMSUNG,
        HAGEZI_NATIVE_XIAOMI,
        HAGEZI_NATIVE_WINDOWS,
        HAGEZI_NSFW,
        HAGEZI_GAMBLING,
        HAGEZI_SOCIAL
    )

    fun byId(id: Int): SuggestedFilterList? = ALL.firstOrNull { it.id == id }

    fun byCategory(category: SuggestedListCategory?): List<SuggestedFilterList> =
        if (category == null) ALL else ALL.filter { it.category == category }

    fun normalizedUrl(url: String): String = url.trim().lowercase().trimEnd('/')

    fun normalizedName(name: String): String = name.trim().lowercase()

    fun isInList(suggestion: SuggestedFilterList, activeLists: List<FilterListEntity>): Boolean {
        val targetUrl = normalizedUrl(suggestion.url)
        val targetName = normalizedName(suggestion.name)
        return activeLists.any {
            it.id == suggestion.id ||
                normalizedUrl(it.url) == targetUrl ||
                normalizedName(it.name) == targetName
        }
    }
}

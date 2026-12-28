package dev.nullgate.app.data

import dev.nullgate.app.state.HourlyTrafficPoint
import dev.nullgate.app.state.InstalledAppItem
import dev.nullgate.app.state.LatencyBucket
import dev.nullgate.app.state.ListAttributionItem
import dev.nullgate.app.state.QueryItem
import dev.nullgate.app.state.QueryOutcome
import dev.nullgate.app.state.TopDomainItem

object SampleTelemetry {

    /**
     * Redacts a domain name cleanly for Privacy Blur mode while preserving visual rhythm.
     */
    fun redactDomain(domain: String): String {
        val labels = domain.split('.')
        if (labels.size < 2) return "••••••"
        val tld = labels.last()
        val masked = labels.dropLast(1).joinToString(".") { part ->
            when {
                part.length <= 2 -> "••"
                else -> "${part.first()}${"•".repeat((part.length - 1).coerceAtMost(6))}"
            }
        }
        return "$masked.$tld"
    }

    fun formatBytes(bytes: Long): String {
        return when {
            bytes >= 1_048_576L -> "%.1f MB".format(bytes / 1_048_576.0)
            bytes >= 1_024L -> "%.0f KB".format(bytes / 1_024.0)
            else -> "$bytes B"
        }
    }

    fun formatLatency(latencyUs: Long): String {
        return when {
            latencyUs < 1_000L -> "${latencyUs} µs"
            latencyUs < 10_000L -> "%.1f ms".format(latencyUs / 1_000.0)
            else -> "${latencyUs / 1_000L} ms"
        }
    }

    fun defaultHourly24h(): List<HourlyTrafficPoint> {
        // Realistic diurnal phone traffic rhythm (quiet overnight, morning peak, evening burst)
        val pattern = listOf(
            Triple(62L, 195L, 48L),   // 00h
            Triple(48L, 160L, 35L),   // 01h
            Triple(39L, 142L, 28L),   // 02h
            Triple(34L, 128L, 24L),   // 03h
            Triple(41L, 138L, 30L),   // 04h
            Triple(56L, 174L, 42L),   // 05h
            Triple(98L, 280L, 74L),   // 06h
            Triple(184L, 412L, 118L), // 07h
            Triple(268L, 534L, 152L), // 08h
            Triple(312L, 610L, 174L), // 09h
            Triple(246L, 520L, 146L), // 10h
            Triple(220L, 488L, 138L), // 11h
            Triple(294L, 592L, 164L), // 12h
            Triple(278L, 540L, 150L), // 13h
            Triple(235L, 476L, 132L), // 14h
            Triple(264L, 512L, 148L), // 15h
            Triple(308L, 588L, 166L), // 16h
            Triple(346L, 648L, 182L), // 17h
            Triple(392L, 712L, 196L), // 18h
            Triple(418L, 756L, 204L), // 19h (peak)
            Triple(374L, 682L, 184L), // 20h
            Triple(310L, 596L, 156L), // 21h
            Triple(218L, 464L, 120L), // 22h
            Triple(124L, 312L, 78L)   // 23h
        )
        return pattern.mapIndexed { idx, (b, c, a) ->
            HourlyTrafficPoint(hour = idx, blocked = b, cached = c, allowed = a)
        }
    }

    fun defaultQueries(): List<QueryItem> = listOf(
        QueryItem(
            id = 101L,
            domain = "ads.doubleclick.net",
            qtype = "HTTPS",
            outcome = QueryOutcome.BLOCKED,
            listName = "OISD Big",
            latencyUs = 18L,
            timeLabel = "12:53:42"
        ),
        QueryItem(
            id = 102L,
            domain = "app-measurement.com",
            qtype = "A",
            outcome = QueryOutcome.BLOCKED,
            listName = "HaGeZi Ultimate",
            latencyUs = 21L,
            timeLabel = "12:53:41"
        ),
        QueryItem(
            id = 103L,
            domain = "api.github.com",
            qtype = "AAAA",
            outcome = QueryOutcome.CACHED,
            listName = "Cache",
            latencyUs = 34L,
            timeLabel = "12:53:39"
        ),
        QueryItem(
            id = 104L,
            domain = "graph.instagram.com",
            qtype = "HTTPS",
            outcome = QueryOutcome.BLOCKED,
            listName = "HaGeZi Ultimate",
            latencyUs = 19L,
            timeLabel = "12:53:36"
        ),
        QueryItem(
            id = 105L,
            domain = "cloudflare-dns.com",
            qtype = "A",
            outcome = QueryOutcome.CACHED,
            listName = "Cache",
            latencyUs = 28L,
            timeLabel = "12:53:33"
        ),
        QueryItem(
            id = 106L,
            domain = "signal.org",
            qtype = "AAAA",
            outcome = QueryOutcome.ALLOWED,
            listName = "Upstream",
            latencyUs = 18_400L,
            timeLabel = "12:53:30"
        ),
        QueryItem(
            id = 107L,
            domain = "pixel.rubiconproject.com",
            qtype = "A",
            outcome = QueryOutcome.BLOCKED,
            listName = "StevenBlack",
            latencyUs = 22L,
            timeLabel = "12:53:28"
        ),
        QueryItem(
            id = 108L,
            domain = "crashlyticsreports-pa.googleapis.com",
            qtype = "HTTPS",
            outcome = QueryOutcome.BLOCKED,
            listName = "HaGeZi Ultimate",
            latencyUs = 17L,
            timeLabel = "12:53:25"
        ),
        QueryItem(
            id = 109L,
            domain = "cdn.jsdelivr.net",
            qtype = "HTTPS",
            outcome = QueryOutcome.CACHED,
            listName = "Cache",
            latencyUs = 31L,
            timeLabel = "12:53:21"
        ),
        QueryItem(
            id = 110L,
            domain = "analytics.s3.amazonaws.com",
            qtype = "A",
            outcome = QueryOutcome.BLOCKED,
            listName = "OISD Big",
            latencyUs = 16L,
            timeLabel = "12:53:18"
        ),
        QueryItem(
            id = 111L,
            domain = "matrix.org",
            qtype = "AAAA",
            outcome = QueryOutcome.ALLOWED,
            listName = "Upstream",
            latencyUs = 21_200L,
            timeLabel = "12:53:14"
        ),
        QueryItem(
            id = 112L,
            domain = "telemetry.sdk.qcloud.com",
            qtype = "A",
            outcome = QueryOutcome.BLOCKED,
            listName = "HaGeZi Ultimate",
            latencyUs = 20L,
            timeLabel = "12:53:09"
        )
    )

    fun defaultListAttribution(): List<ListAttributionItem> = listOf(
        ListAttributionItem(name = "OISD Big", hits = 2_498L, share = 0.503f),
        ListAttributionItem(name = "HaGeZi Ultimate", hits = 1_924L, share = 0.388f),
        ListAttributionItem(name = "StevenBlack Hosts", hits = 486L, share = 0.098f),
        ListAttributionItem(name = "Custom Rules", hits = 54L, share = 0.011f)
    )

    fun defaultTopBlockedDomains(): List<TopDomainItem> = listOf(
        TopDomainItem("app-measurement.com", 942L, "HaGeZi Ultimate"),
        TopDomainItem("ads.doubleclick.net", 718L, "OISD Big"),
        TopDomainItem("graph.instagram.com", 584L, "HaGeZi Ultimate"),
        TopDomainItem("crashlyticsreports-pa.googleapis.com", 491L, "HaGeZi Ultimate"),
        TopDomainItem("analytics.s3.amazonaws.com", 362L, "OISD Big")
    )

    fun defaultLatencyBuckets(): List<LatencyBucket> = listOf(
        LatencyBucket("<50µs", 9_140L, isLocal = true),
        LatencyBucket("<1ms", 4_312L, isLocal = true),
        LatencyBucket("1–10ms", 640L, isLocal = false),
        LatencyBucket("10–25ms", 1_420L, isLocal = false),
        LatencyBucket("25–50ms", 612L, isLocal = false),
        LatencyBucket("50ms+", 186L, isLocal = false)
    )

    fun defaultCustomRules(): List<CustomRuleEntity> = listOf(
        CustomRuleEntity(
            id = 1L,
            domain = "s.youtube.com",
            action = "allow",
            wildcard = false,
            note = "Preserve watch history sync"
        ),
        CustomRuleEntity(
            id = 2L,
            domain = "telemetry.mozilla.org",
            action = "deny",
            wildcard = true,
            note = "Wildcard telemetry drop"
        ),
        CustomRuleEntity(
            id = 3L,
            domain = "metrics.icloud.com",
            action = "deny",
            wildcard = true,
            note = "Drop background metrics"
        )
    )

    fun defaultInstalledApps(): List<InstalledAppItem> = listOf(
        InstalledAppItem("com.android.chrome", "Chrome", bypassed = false),
        InstalledAppItem("com.android.vending", "Google Play Store", bypassed = false),
        InstalledAppItem("com.google.android.apps.walletnfcrel", "Google Wallet", bypassed = false),
        InstalledAppItem("com.instagram.android", "Instagram", bypassed = false),
        InstalledAppItem("org.thoughtcrime.securesms", "Signal", bypassed = false),
        InstalledAppItem("com.spotify.music", "Spotify", bypassed = false),
        InstalledAppItem("com.whatsapp", "WhatsApp", bypassed = false),
        InstalledAppItem("com.google.android.youtube", "YouTube", bypassed = false),
        InstalledAppItem("com.google.android.ims", "Carrier Services", bypassed = false, isSystemApp = true),
        InstalledAppItem("com.google.android.gms", "Google Play services", bypassed = false, isSystemApp = true)
    )
}

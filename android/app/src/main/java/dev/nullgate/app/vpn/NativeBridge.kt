package dev.nullgate.app.vpn

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Callback invoked by Rust `libnullgate.so` whenever an upstream socket is created or rotated,
 * ensuring upstream DNS traffic bypasses the local VPN TUN device (`VpnService.protect(fd)`).
 */
interface VpnSocketProtector {
    fun protectFd(fd: Int): Boolean
}

/**
 * Exact JNI contract bridge to `rust/nullgate-ffi` (`libnullgate.so`).
 *
 * When `libnullgate.so` is absent (e.g. local JVM unit tests, Robolectric UI tests, Compose
 * previews), [isNativeLoaded] is `false` and the safe wrapper methods delegate to an internal
 * deterministic JVM simulation engine so tests and previews operate without `UnsatisfiedLinkError`.
 */
object NativeBridge {

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Volatile
    var isNativeLoaded: Boolean = false
        private set

    init {
        isNativeLoaded = try {
            System.loadLibrary("nullgate")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    // =========================================================================
    // Exact JNI external declarations (Java_dev_nullgate_app_vpn_NativeBridge_*)
    // =========================================================================

    @JvmStatic
    external fun nativeVersion(): String

    @JvmStatic
    external fun nativeCompileLists(specJson: String, outNgdbPath: String): String

    @JvmStatic
    external fun nativeCreateEngine(ngdbPath: String, configJson: String): Long

    @JvmStatic
    external fun nativeDestroyEngine(handle: Long)

    @JvmStatic
    external fun nativeReloadDb(handle: Long, ngdbPath: String): Boolean

    @JvmStatic
    external fun nativeUpdateConfig(handle: Long, configJson: String): Boolean

    @JvmStatic
    external fun nativeStartVpnLoop(handle: Long, tunFd: Int, protector: VpnSocketProtector): Int

    @JvmStatic
    external fun nativeStopVpnLoop(handle: Long)

    @JvmStatic
    external fun nativeOnNetworkChanged(handle: Long)

    @JvmStatic
    external fun nativeFlushCache(handle: Long)

    @JvmStatic
    external fun nativeDrainAnalyticsJson(handle: Long, maxEvents: Int): String

    @JvmStatic
    external fun nativeLookupDomain(handle: Long, domain: String): String

    // =========================================================================
    // Safe wrappers with deterministic JVM fallback when native lib is unloaded
    // =========================================================================

    fun version(): String = if (isNativeLoaded) {
        nativeVersion()
    } else {
        "nullgate-core 0.1.0 (jvm-sim)"
    }

    fun compileLists(specJson: String, outNgdbPath: String): String = if (isNativeLoaded) {
        nativeCompileLists(specJson, outNgdbPath)
    } else {
        JvmSimulationEngine.compileLists(specJson, outNgdbPath)
    }

    fun createEngine(ngdbPath: String, configJson: String): Long = if (isNativeLoaded) {
        nativeCreateEngine(ngdbPath, configJson)
    } else {
        JvmSimulationEngine.createEngine(ngdbPath, configJson)
    }

    fun destroyEngine(handle: Long) {
        if (handle == 0L) return
        if (isNativeLoaded) {
            nativeDestroyEngine(handle)
        } else {
            JvmSimulationEngine.destroyEngine(handle)
        }
    }

    fun reloadDb(handle: Long, ngdbPath: String): Boolean {
        if (handle == 0L) return false
        return if (isNativeLoaded) {
            nativeReloadDb(handle, ngdbPath)
        } else {
            JvmSimulationEngine.reloadDb(handle, ngdbPath)
        }
    }

    fun updateConfig(handle: Long, configJson: String): Boolean {
        if (handle == 0L) return false
        return if (isNativeLoaded) {
            nativeUpdateConfig(handle, configJson)
        } else {
            JvmSimulationEngine.updateConfig(handle, configJson)
        }
    }

    fun startVpnLoop(handle: Long, tunFd: Int, protector: VpnSocketProtector): Int {
        if (handle == 0L) return -1
        return if (isNativeLoaded) {
            nativeStartVpnLoop(handle, tunFd, protector)
        } else {
            JvmSimulationEngine.startVpnLoop(handle)
        }
    }

    fun stopVpnLoop(handle: Long) {
        if (handle == 0L) return
        if (isNativeLoaded) {
            nativeStopVpnLoop(handle)
        } else {
            JvmSimulationEngine.stopVpnLoop(handle)
        }
    }

    fun onNetworkChanged(handle: Long) {
        if (handle == 0L) return
        if (isNativeLoaded) {
            nativeOnNetworkChanged(handle)
        } else {
            JvmSimulationEngine.onNetworkChanged(handle)
        }
    }

    fun flushCache(handle: Long) {
        if (handle == 0L) return
        if (isNativeLoaded) {
            nativeFlushCache(handle)
        } else {
            JvmSimulationEngine.flushCache(handle)
        }
    }

    fun drainAnalyticsJson(handle: Long, maxEvents: Int): String {
        if (handle == 0L) return json.encodeToString(AnalyticsSnapshotDto())
        return if (isNativeLoaded) {
            nativeDrainAnalyticsJson(handle, maxEvents)
        } else {
            JvmSimulationEngine.drainAnalyticsJson(handle, maxEvents)
        }
    }

    fun lookupDomain(handle: Long, domain: String): String = if (isNativeLoaded && handle != 0L) {
        nativeLookupDomain(handle, domain)
    } else {
        JvmSimulationEngine.lookupDomain(domain)
    }

    /**
     * Deterministic, side-effect-safe fallback used strictly in JVM tests & previews.
     */
    private object JvmSimulationEngine {
        private val nextHandle = AtomicLong(1000L)
        private val runningHandles = ConcurrentHashMap<Long, AtomicBoolean>()
        private val blockedSuffixes = mapOf(
            "doubleclick.net" to (0 to "OISD Big"),
            "googlesyndication.com" to (0 to "OISD Big"),
            "google-analytics.com" to (0 to "OISD Big"),
            "app-measurement.com" to (1 to "HaGeZi Ultimate"),
            "graph.instagram.com" to (1 to "HaGeZi Ultimate"),
            "metrics.icloud.com" to (1 to "HaGeZi Ultimate"),
            "telemetry.sdk.qcloud.com" to (1 to "HaGeZi Ultimate"),
            "pixel.rubiconproject.com" to (2 to "StevenBlack Hosts"),
            "ads.tiktok.com" to (1 to "HaGeZi Ultimate"),
            "analytics.s3.amazonaws.com" to (0 to "OISD Big"),
            "crashlyticsreports-pa.googleapis.com" to (1 to "HaGeZi Ultimate")
        )

        fun compileLists(specJson: String, outNgdbPath: String): String {
            return try {
                val spec = json.decodeFromString<CompileSpecDto>(specJson)
                var ruleCount = spec.customRules.size
                spec.lists.forEach { entry ->
                    val file = File(entry.path)
                    ruleCount += if (file.exists()) {
                        file.useLines { seq ->
                            seq.count { line ->
                                val trimmed = line.trim()
                                trimmed.isNotEmpty() && !trimmed.startsWith("#") && !trimmed.startsWith("!")
                            }
                        }
                    } else {
                        156_000
                    }
                }
                if (outNgdbPath.isNotBlank()) {
                    val out = File(outNgdbPath)
                    out.parentFile?.mkdirs()
                    out.writeBytes("NGDB01\u0000\u0000".toByteArray())
                }
                val bytes = (ruleCount.coerceAtLeast(1) * 39L).coerceAtLeast(4096L)
                json.encodeToString(
                    CompileResultDto(
                        ok = true,
                        rules = ruleCount,
                        fileBytes = bytes,
                        compileMs = 84L
                    )
                )
            } catch (e: Exception) {
                json.encodeToString(CompileResultDto(ok = false, error = e.message ?: "compile error"))
            }
        }

        fun createEngine(ngdbPath: String, configJson: String): Long {
            val handle = nextHandle.incrementAndGet()
            runningHandles[handle] = AtomicBoolean(false)
            return handle
        }

        fun destroyEngine(handle: Long) {
            runningHandles.remove(handle)?.set(false)
        }

        fun reloadDb(handle: Long, ngdbPath: String): Boolean = runningHandles.containsKey(handle)

        fun updateConfig(handle: Long, configJson: String): Boolean = runningHandles.containsKey(handle)

        fun startVpnLoop(handle: Long): Int {
            val flag = runningHandles[handle] ?: return -1
            flag.set(true)
            while (flag.get()) {
                try {
                    Thread.sleep(50L)
                } catch (_: InterruptedException) {
                    break
                }
            }
            return 0
        }

        fun stopVpnLoop(handle: Long) {
            runningHandles[handle]?.set(false)
        }

        fun onNetworkChanged(handle: Long) = Unit

        fun flushCache(handle: Long) = Unit

        fun drainAnalyticsJson(handle: Long, maxEvents: Int): String {
            val snapshot = AnalyticsSnapshotDto(
                totalQueries = 14_820,
                blockedQueries = 4_298,
                cachedQueries = 8_612,
                negativeCachedQueries = 1_140,
                allowedQueries = 1_910,
                upstreamErrors = 0,
                dbRules = 468_194,
                dbMmapBytes = 18_432_000,
                processRssKib = 20_275,
                latencyBuckets = listOf(8_612, 4_298, 920, 510, 290, 140, 50),
                qtypeCounts = mapOf("A" to 6_920, "AAAA" to 5_410, "HTTPS" to 2_180, "OTHER" to 310),
                listHits = listOf(
                    ListHitDto(0, "OISD Big", 2_140),
                    ListHitDto(1, "HaGeZi Ultimate", 1_692),
                    ListHitDto(2, "StevenBlack Hosts", 466)
                ),
                hourly24h = List(24) { hour ->
                    HourlyBucketDto(
                        hour = hour,
                        blocked = (110 + (hour * 19) % 160).toLong(),
                        cached = (240 + (hour * 37) % 280).toLong(),
                        allowed = (55 + (hour * 11) % 90).toLong()
                    )
                },
                events = emptyList()
            )
            return json.encodeToString(snapshot)
        }

        fun lookupDomain(rawDomain: String): String {
            val clean = rawDomain.trim().lowercase().trimEnd('.')
            if (clean.isEmpty()) {
                return json.encodeToString(DomainLookupResultDto(blocked = false, matched = false))
            }
            val hit = blockedSuffixes.entries.firstOrNull { (suffix, _) ->
                clean == suffix || clean.endsWith(".$suffix")
            }
            val result = if (hit != null) {
                DomainLookupResultDto(
                    blocked = true,
                    matched = true,
                    wildcard = clean != hit.key,
                    listId = hit.value.first,
                    listName = hit.value.second
                )
            } else {
                DomainLookupResultDto(
                    blocked = false,
                    matched = false,
                    wildcard = false,
                    listId = -1,
                    listName = "Upstream"
                )
            }
            return json.encodeToString(result)
        }
    }
}

# Nullgate Rust ↔ Android JNI Contract (`libnullgate.so`)

Java class: `dev.nullgate.app.vpn.NativeBridge` (package `dev.nullgate.app.vpn`).
Native library name: `nullgate` (`libnullgate.so`, built from `rust/nullgate-ffi` as `cdylib`).

## Required JNI Methods on `dev.nullgate.app.vpn.NativeBridge`

All methods are `@JvmStatic external` on `object NativeBridge` (so Rust exports `Java_dev_nullgate_app_vpn_NativeBridge_<method>`).

1. `external fun nativeVersion(): String`
   - Returns engine version string (e.g. `"nullgate-core 0.1.0"`).

2. `external fun nativeCompileLists(specJson: String, outNgdbPath: String): String`
   - Compiles filter list files + custom rules into an atomic `.ngdb` mmap binary file (`outNgdbPath.tmp` -> rename to `outNgdbPath`).
   - `specJson` schema:
     ```json
     {
       "lists": [
         {"id": 0, "name": "OISD Big", "path": "/path/to/oisd.txt", "action": "deny"},
         {"id": 1, "name": "HaGeZi Ultimate", "path": "/path/to/hagezi.txt", "action": "deny"}
       ],
       "custom_rules": [
         {"domain": "example.com", "action": "allow", "wildcard": true}
       ]
     }
     ```
   - Returns JSON result:
     `{"ok":true,"rules":468194,"file_bytes":18432000,"compile_ms":112}` or `{"ok":false,"error":"..."}`.

3. `external fun nativeCreateEngine(ngdbPath: String, configJson: String): Long`
   - Opens `.ngdb` via read-only `mmap` (or empty engine if `ngdbPath` is empty), constructs `NullgateEngine` on the heap, and returns an opaque handle (`jlong`, `0` on failure).
   - `configJson` schema:
     ```json
     {
       "block_mode": "null_ip",
       "block_ttl_sec": 120,
       "cache_enabled": true,
       "cache_capacity": 4096,
       "cache_min_ttl_sec": 30,
       "cache_max_ttl_sec": 86400,
       "cache_negative_ttl_sec": 60,
       "cache_serve_stale_sec": 30,
       "upstream_protocol": "doh",
       "upstream_address": "1.1.1.1:443",
       "upstream_sni": "cloudflare-dns.com",
       "upstream_doh_url": "https://cloudflare-dns.com/dns-query",
       "upstream_bootstrap_ips": ["1.1.1.1", "1.0.0.1"],
       "fast_reject_dot_853": true,
       "analytics_ring_cap": 4096
     }
     ```

4. `external fun nativeDestroyEngine(handle: Long)`
   - Stops any running VPN loop cleanly and frees the engine handle.

5. `external fun nativeReloadDb(handle: Long, ngdbPath: String): Boolean`
   - Atomically swaps the `mmap`'d rule DB (`ArcSwap`) while the VPN loop is live with zero dropped packets.

6. `external fun nativeUpdateConfig(handle: Long, configJson: String): Boolean`
   - Updates block mode, block TTL, cache config, or upstream transport atomically.

7. `external fun nativeStartVpnLoop(handle: Long, tunFd: Int, protector: VpnSocketProtector): Int`
   - Blocking call intended for a dedicated Kotlin thread in `:vpn` process.
   - Runs the Linux `epoll` loop over `tunFd` + `eventfd` stop handle + upstream sockets.
   - Calls `protector.protectFd(fd: Int): Boolean` whenever opening/rotating an upstream socket.
   - Returns `0` on clean stop, non-zero error code on fault.

8. `external fun nativeStopVpnLoop(handle: Long)`
   - Signals the `eventfd` so `nativeStartVpnLoop` exits immediately (<1ms).

9. `external fun nativeOnNetworkChanged(handle: Long)`
   - Rebuilds pooled upstream sockets, flushes stale connections, and resets in-flight timers on Wi-Fi ↔ cellular handoff.

10. `external fun nativeFlushCache(handle: Long)`
    - Clears the DNS response cache.

11. `external fun nativeDrainAnalyticsJson(handle: Long, maxEvents: Int): String`
    - Batched JNI telemetry pull (called every few seconds or when UI is visible — ZERO per-query JNI hops!).
    - Returns JSON:
      ```json
      {
        "total_queries": 1420,
        "blocked_queries": 412,
        "cached_queries": 891,
        "negative_cached_queries": 124,
        "allowed_queries": 117,
        "upstream_errors": 0,
        "db_rules": 468194,
        "db_mmap_bytes": 18432000,
        "process_rss_kib": 20480,
        "latency_buckets": [950, 310, 42, 12, 5, 45, 56],
        "qtype_counts": {"A": 720, "AAAA": 510, "HTTPS": 160, "OTHER": 30},
        "list_hits": [{"id": 0, "name": "OISD Big", "hits": 240}, {"id": 1, "name": "HaGeZi Ultimate", "hits": 172}],
        "hourly_24h": [{"hour": 0, "blocked": 12, "cached": 34, "allowed": 8}],
        "events": [
          {"ts_ms": 1735390000000, "domain": "ads.doubleclick.net", "qtype": 1, "outcome": "blocked", "list_id": 0, "list_name": "OISD Big", "latency_us": 18, "uid": 10234}
        ]
      }
      ```

12. `external fun nativeLookupDomain(handle: Long, domain: String): String`
    - Utility for UI rule tester ("Test any domain"): returns `{"blocked":true,"matched":true,"wildcard":true,"list_id":0,"list_name":"OISD Big"}`.

## Callback Interface (`dev.nullgate.app.vpn.VpnSocketProtector`)
```kotlin
interface VpnSocketProtector {
    fun protectFd(fd: Int): Boolean
}
```
Rust calls `env.call_method(protector, "protectFd", "(I)Z", &[JValue::Int(fd)])`.

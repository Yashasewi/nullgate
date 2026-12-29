# Nullgate Head-to-Head Benchmarks

All measurements below were captured on the **same machine**, against the **same real-world filter corpora** (`OISD Big` + `HaGeZi Ultimate` + `StevenBlack Hosts` + `2,500` deterministic allow overrides = ~468k–472k active rules) and the **same external C UDP mock responder** (`mock_dns_server`).

> **Environment & Transparency Notes**
> - **Host:** 4-vCPU Intel Xeon (`x86_64` Linux), Rust `release` profile (`opt-level = 3`, LTO, `codegen-units = 1`).
> - **Honest mobile caveats:** These benchmarks measure x86_64 Linux engine performance, RSS, and kernel syscalls — **not** on-device ARM64 radio power draw. Additionally, Android's system `netd` DNS resolver already caches some repeated lookups before traffic reaches the VPN TUN, so real-world on-phone cache hit rates will be lower than the synthetic 50k Zipf trace (`89.42%`), though negative (`AAAA`/`HTTPS`) and app-direct DNS lookups still benefit heavily.

---

## 1. Summary Table — Nullgate (Rust + `.ngdb` mmap) vs DNSNet (Rust)

| Metric (468k–472k real rules) | DNSNet (Rust) | Nullgate (Owned) | Nullgate (`.ngdb` mmap) | Nullgate Edge |
|---|---:|---:|---:|---|
| **Cold process RSS** | 55.5 MiB (`56,812 KiB`) | 21.7 MiB (`22,200 KiB`) | **2.37 MiB (`2,424 KiB`)** | **23.4× lower cold RSS** |
| **Warm RSS after 100k lookups** | 55.5 MiB (HWM 76.7 MiB) | 21.7 MiB (HWM 43.4 MiB) | **27.4 MiB (`28,068 KiB`)** | **2.0×–2.8× lower RAM** |
| **Cold startup / DB open** | 153.0 ms (140.3 ms warm) | 116.5 ms (parse+merge) | **0.030 ms median** (0.107 ms cold) | **4,600× faster reopen** |
| **100k mixed lookups** | 332.6 ns/op (3.01 Mops) | 317.5 ns/op (3.15 Mops) | **298.8 ns/op (3.35 Mops)** | **1.11× faster + zero allow-race** |
| **Allow-override accuracy** | 57,555 blocked (race drops ~2.5k allows) | **54,999 blocked** (100% deterministic) | **54,999 blocked** (100% deterministic) | **Zero multi-list race bugs** |
| **10k blocked packets (`0.0.0.0`)** | 2,587.6 ns/pkt (386.5 kpps) | **159.8 ns/pkt (6,259.6 kpps)** | **159.8 ns/pkt (6,259.6 kpps)** | **16.2× faster** |
| **10k blocked packets (`NODATA+SOA`)** | 2,587.6 ns/pkt (386.5 kpps) | **163.8 ns/pkt (6,105.6 kpps)** | **163.8 ns/pkt (6,105.6 kpps)** | **15.8× faster** |
| **50k mobile Zipf upstream queries** | 32,608 upstream (`0%` cache) | **3,451 upstream (`89.42%` hit)** | **3,451 upstream (`89.42%` hit)** | **9.45× fewer radio wakeups** |
| **2k UDP loopback throughput (uncached)** | 14,726 QPS (`67.9 µs/q`) | **29,829 QPS (`33.5 µs/q`)** | — | **2.0× faster (w/ anti-spoofing)** |
| **2k UDP loopback throughput (cached)** | 14,726 QPS | **114,448 QPS (`8.7 µs/q`)** | — | **7.8× faster** |
| **`protect_fd()` IPC calls / 2k queries** | 2,000 calls | **8 calls** (rotating pool) | — | **250× fewer JNI/IPC trips** |
| **Linux kernel syscalls / 2k queries** | 16,075 syscalls | **6,122 uncached / 1,704 cached** | — | **2.6×–9.4× fewer syscalls** |

---

## 2. Syscall Breakdown (`strace -c` on 2,000 Loopback UDP Queries)

Why per-query sockets hurt battery and CPU on Android: every `protect_fd()` call crosses JNI into `VpnService.protect()` (a Binder IPC to `system_server` + `netd`).

| Syscall | DNSNet (socket-per-query) | Nullgate Uncached (8-sock pool) | Nullgate Cached + Pool |
|---|---:|---:|---:|
| `socket` | 2,000 | **8** | **8** |
| `bind` | 2,000 | **8** | **8** |
| `connect` | 0 | **8** | **8** |
| `epoll_ctl` | 4,000 | **0** | **0** |
| `close` | 2,006 | **13** | **13** |
| `sendto` | 2,000 | 2,000 | **531** |
| `recvfrom` | 2,000 | 2,000 | **531** |
| `getrandom` (CSPRNG TXIDs) | 3 | 19 (buffered) | 8 (buffered) |
| **Total syscalls** | **16,075** | **6,122** | **1,704** |

---

## 3. Security & Correctness Audit Tests (`cargo test --workspace`)

All 13 unit, security, and integration tests pass across consecutive runs with zero warnings:

1. **Anti-spoofing & cache-poisoning resistance:** Cryptographic CSPRNG TXIDs (`getrandom`), 8-socket rotating connected UDP pool, and strict `(peer_addr, socket_idx, socket_gen, txid, qname_lower, qtype, qclass)` reply verification — forged replies with mismatched question or peer are rejected and never cached.
2. **In-flight slot leak prevention:** Unanswered upstream queries expire via deadline reaper, emit `SERVFAIL`, and recycle slots (1,500 unanswered queries leave 0 leaked slots).
3. **Negative response caching (RFC 2308):** `NXDOMAIN` and `NODATA` (empty `AAAA`/`HTTPS`) responses extract SOA `MINIMUM` TTL and cache locally, avoiding repeated radio wakeups.
4. **Independent exact vs wildcard list attribution:** Exact allow rules never overwrite a wildcard rule's `list_id`.
5. **Sticky `@@||` exception precedence:** Later deny lists never overwrite an earlier `@@||` allow exception.
6. **TLD wildcard matching:** `||zip^` and `*.zip` correctly match `foo.zip` and `a.b.zip`.
7. **Doze-safe monotonic TTLs:** Uses `CLOCK_BOOTTIME` instead of wall clock / `CLOCK_MONOTONIC` so TTLs expire accurately across Android Doze sleep.
8. **EDNS0 + DNSSEC cache isolation:** Cache keys include `(qname_lower, qtype, qclass, edns_do, cd)` and preserve EDNS0 OPT UDP payload size (`1232`).
9. **Fast TCP/853 DoT reject:** Immediately synthesizes TCP `RST` for hardcoded port 853 attempts so apps fall back cleanly instead of hanging.
10. **Live TUN `epoll` loop + `ArcSwap` `.ngdb` reload:** Verified end-to-end over Linux `socketpair` with atomic zero-downtime rule database swap.
11. **Warm-engine TUN restart & generation isolation:** Verifies monotonic `loop_gen` (`AtomicU64`) guards `running` state across per-app split-tunnel `tun0` rebuilds and clears stale `config_changed` / `network_changed` flags on restart so no spurious `SERVFAIL` responses occur.

---

## 4. Android Native Binary Verification (NDK r27c)

| ABI | Binary | Size | ELF `LOAD` Page Alignment | Exported JNI Symbols |
|---|---|---:|---|---|
| `arm64-v8a` | `libnullgate.so` | **1.9 MiB** | `0x4000` (16 KiB Android 15/16 compliant) | 12 / 12 `NativeBridge` methods |
| `x86_64` | `libnullgate.so` | **2.2 MiB** | `0x4000` (16 KiB Android 15/16 compliant) | 12 / 12 `NativeBridge` methods |

---

## 5. Android 16 ARM64 Emulator Benchmarks (`v0.3.0-alpha-r14`, Debug APK)

> **Environment & Transparency Notes**
> - **Device:** Android 16 (API 36, `arm64-v8a`) `Medium_Phone_API_36.1` emulator running on Apple Silicon (HVF).
> - **Build:** Unminified **Debug APK** (`nullgate-v0.3.0-alpha-r14-debug.apk`, `isMinifyEnabled = false`), armed on live `tun0` with Cloudflare DoH (`10.111.222.2:53` / `fd00:111:222::2:53`).
> - **Honest caveats:** Emulator measurements reflect Android 16 ART + Linux `tun0` behavior on Apple Silicon HVF, **not** physical smartphone SoC timings or cellular/Wi-Fi modem battery drain. Debug builds carry unminified ART/Compose overhead compared to R8-shrunk release builds; `rules.ngdb` during this run was an empty `520 B` mmap header (`NGDB0001`).

| Metric | Measured Result (`v0.3.0-alpha-r14` Debug) | Notes |
|---|---:|---|
| **Headless `:vpn` idle CPU (15.014s)** | **0.00% (`0` ticks / `0 ms`)** | Pure `epoll_wait` sleep (`utime 84→84`, `stime 10→10`) |
| **Headless `:vpn` Native Heap PSS** | **3.56 MiB (`3,648 KB`)** | Rust engine + DoH/TLS + JNI; **0 KB Graphics** |
| **Headless `:vpn` Total PSS** | **66.3 MiB (`67,906 KB`)** | Unminified Debug ART/Room overhead (`Java Heap 12.7 MiB`, `Private Other 34.2 MiB`) |
| **UI Process Memory (`dev.nullgate.app`)** | **88.3 MiB open → 0 KB killed** | Killing UI reclaims 100% UI RAM; `:vpn` PID & `tun0` stay live |
| **Rust Positive Cache Hit (`query_log`)** | **13 µs (`0.013 ms`)** | Cold Cloudflare DoH `A` lookup: `61.9–76.3 ms` |
| **Negative Cache Hit (`ads.doubleclick.net`)** | **4–5 ms** (shell roundtrip) | Cold lookup `170 ms` → ~35× faster cached |
| **Warm `ACTION_REBUILD_TUN` Swap** | **13 ms** (`tun0` re-established) | `116 ms` to `CONNECTED`, `134 ms` validated; **6/6** swaps on same `:vpn` PID |
| **Compose Frame Pacing (`gfxinfo`, 412 frames)** | **4.61% jank (`19/412`)** | `0` missed Vsync, `0` slow bitmap uploads (`p50 17ms`, `p90 23ms`, `p95 29ms`, `p99 53ms`) |
| **Cold Start Latency (`am start -W`, 5 runs)** | **636 ms median** | Range `616–651 ms` (`bindApp` median `84 ms`), Debug APK |
| **Crash / Panic / ANR Audit** | **0 crashes / 0 ANRs / 0 panics** | Verified across fresh install, consent, 6 warm `tun0` swaps & UI kill/reopen |

---

## 6. Physical Smartphone Head-to-Head — Nothing Phone (2) (Android 16)

Measured head-to-head on the **exact same physical smartphone**, OS, 5G cellular network, and test harness, with **both apps running R8-minified Release APKs** (`DEBUGGABLE` not set).

> **Environment & Transparency Notes**
> - **Device:** Physical **Nothing Phone (2)** (`AIN065` / `Pong`), Qualcomm Snapdragon 8+ Gen 1 (`SM8475`, 8 cores), 12 GB RAM, 1080×2412 120 Hz OLED, Android 16 (API 36), `arm64-v8a`, `private_dns_mode=off`, live 5G dual-stack IPv4+IPv6 (`MOBILE[NR]`).
> - **Nullgate Build:** `v0.3.0-alpha` (`versionCode=3`, R8 Release, universal `arm64-v8a`+`x86_64`), **`428,940` active rules** (`OISD Big` + `HaGeZi Ultimate`, compiled in `200 ms` into `18.47 MiB` `rules.ngdb`), **encrypted Cloudflare DoH (`1.1.1.1:443`)**, `NULL_IP` (`0.0.0.0`) block mode.
> - **DNSNet Build:** `dev.clombardo.dnsnet` `v1.3.17` (`versionCode=78`, Release), **`351,821` active rules** (HaGeZi Ultimate + TIF Medium + StevenBlack + Allowlist), **unencrypted carrier UDP DNS** (`192.0.0.1` / `2405:200:800::11`, `Use servers from active network: ON`).
> - **Honest caveats:** DNSNet was benchmarked with its existing user configuration (unencrypted carrier UDP, `351,821` rules), whereas Nullgate ran encrypted Cloudflare DoH over TLS with `22%` more rules (`428,940`). Unencrypted carrier UDP naturally has lower cold-miss latency than remote TLS DoH; Nullgate's architectural wins on RAM, Native Heap, burst CPU, APK size, and GPU memory hold despite encrypting every upstream query and carrying more rules.

| Metric (Physical Nothing Phone (2), Android 16) | Nullgate (`v0.3.0-alpha` R8) | DNSNet (`v1.3.17` Release) | Nullgate Edge |
|---|---:|---:|---|
| **Active Filter Rules** | **428,940** (`18.47 MiB` mmap, `200 ms` compile) | 351,821 | **+22% more rules** |
| **Installed APK Size** | **5.57 MiB** (`5,844,619 B`, 2 ABIs) | 18.22 MiB (`19,104,739 B`) | **3.27× smaller APK** |
| **Process Architecture** | **2-process isolated** (`UI` + headless `:vpn`) | Single-process (`1` PID locks UI + VPN) | **Full UI reclaim (`0 KB` UI RAM)** |
| **Background VPN Total PSS** | **16.46 MiB** (`16,855 KB`, headless `:vpn`) | 92.33 MiB (`94,547 KB`) | **5.61× less RAM (`-75.9 MiB`)** |
| **Background VPN Private Dirty** | **7.11 MiB** (`7,276 KB`) | ~82+ MiB | **Ultra-low kernel dirty footprint** |
| **VPN Native Heap PSS** | **3.59 MiB** (`3,676 KB`, zero-copy mmap) | 60.30 MiB (`61,752 KB`, heap resident) | **16.8× less Native Heap** |
| **VPN Peak Memory (`VmHWM`)** | **108.5 MiB** (`111,092 kB`, `+0 kB` post-burst) | 587.9 MiB (`602,016 kB`) | **5.42× lower peak RAM** |
| **Background VPN Graphics RAM** | **0 KB** (zero UI objects in `:vpn`) | 4,068 KB (`86` bitmaps retained) | **Zero UI bloat in VPN** |
| **Combined UI Open + VPN Armed PSS** | **61.56 MiB** (`49.45` UI + `12.11` `:vpn`) | 104.29 MiB | **1.69× less RAM even with UI open** |
| **Cold Start Latency (`am start -W`)** | **288 ms** COLD median (`263 ms` 5-run median) | 312 ms median (`291–377 ms`) | **Faster launch** |
| **UI Frame Pacing (`gfxinfo`, 10-step scroll)** | **0.70% jank** (`5/714`, p50 `6 ms`, GPU `4.25 MB`) | 0.81% jank (`6/743`, p50 `8 ms`, GPU `54.45 MB`) | **Lower jank · 12.8× less GPU RAM** |
| **30 s Idle CPU (VPN Armed, Home)** | **0.133%** (`4` ticks / `40 ms`, `0.017%` of 8 cores) | 0.132% (`4` ticks / `40 ms`) | **Parity (negligible)** |
| **Ad Blocking Accuracy (5 roots + 50 burst)** | **100% (55/55 unique, 0 leaks)** | **100% (55/55 unique, 0 leaks)** | **100% parity** |
| **Blocked Resolution Median (50-q burst)** | **40.0 ms** (`23–52 ms`) | 42.0 ms (`25–52 ms`) | **Faster blocked reply** |
| **Cached Allowed Resolution (`dev_ms` / net)** | **71.5 ms** (`36.5 ms` minus ping RTT) | 86.5 ms (`44.8 ms` minus ping RTT) | **18% faster cached replies** |
| **Cold Allowed Lookup (`dev_ms - rtt`)** | 175.5 ms (**Encrypted Cloudflare DoH**) | **119.0 ms** (Plaintext carrier UDP) | **DoH encryption vs plaintext UDP** |
| **100-Query Stress Burst Wall Time** | **19.73 s** (`200/200` ok across 2 runs*) | 26.22 s (`100/100` ok) | **25% faster total burst** |
| **100-Query Stress Burst CPU** | **120 ms** (`1.20 ms/query`, `0.61%` of 1 core) | 420 ms (`4.20 ms/query`, `1.60%` of 1 core) | **3.50× less CPU per query** |
| **Post-Burst Memory Growth (`+200q`)** | **+388 KB Private Dirty** (`+1,080 KB` clean mmap) | +193 KB PSS (`95.9 MiB` total) | **Zero memory leaks (`VmHWM +0`)** |

*\*During Nullgate's first 100-query burst, a real incoming phone call transitioned the 5G cellular bearer mid-run — Nullgate maintained `100/100` DNS resolution (`0` failures, `0` leaks, `tun0` untouched). Clean post-call Run 2 metrics are shown above.*

### Phase 2 Real-Device Functional Stress Gauntlet (6/6 PASS)

1. **UI Kill → Reopen & Live Telemetry:** Killed UI process while `:vpn` (`PID 20178`) stayed live; cold reopen (`204 ms`) restored **`Protected`** immediately with real live Room counts (`135 Blocked today`, `46% Answered locally`), real Activity stream, real top blocked domains, and working Privacy Blur redaction.
2. **1-Tap Activity Override + Compile-Only Hot-Swap:** Tapping `Allow` on `assets.adobedtm.com` recompiled `428,940` rules in **`174 ms`**, hot-swapped `.ngdb` into `:vpn` with zero `tun0` drop, and immediately resolved `23.36.6.124`; removing the rule recompiled in **`205 ms`** and restored instant blocking.
3. **Live Native Domain Lookup (`Settings → Advanced → Check a domain`):** Verified `ads.doubleclick.net` → `Blocked by HaGeZi Ultimate` and `example.com` → `Allowed via Cloudflare` directly against `rules.ngdb`.
4. **Tier 1 Per-App Split Tunnel (4 Consecutive Warm `tun0` Rebuilds, Same `:vpn` PID `20178`):**
   - `All except` bypass Chrome (`UID 10163`): verified `10163` excluded from kernel `Uids` (`51 ms` validation).
   - Mode switch → `Only selected` (0 selected safe fallback): verified safe fallback (`80 ms` validation).
   - `Only selected` → allow ONLY Chrome: verified kernel `Uids` restricted exclusively to `<{10163-10163, 20163-20163}>` (**`29 ms` validation**, `66 ms` total `DISCONNECTED → validated`).
   - Restore `All except` + re-enable Chrome: restored full protection with `100%` blocking (`0.121 ms` blocked reply).
5. **Pause (`15 min`) → Real Bypass → Resume:** Verified `tun0` torn down, ad domains resolved to live upstream IPs (`192.178.193.113`, `142.251.150.155`), and `Resume protection` restored `tun0` + blocking on the same `:vpn` PID.
6. **Clean Disarm & Crash / ANR / R8 Audit:** **0** `FATAL EXCEPTION`, `AndroidRuntime`, `SIGSEGV`, `SIGABRT`, `ANR`, Rust `panicked at`, `NoSuchMethodError`, `ClassNotFoundException`, or `SerializationException` matches across the entire real-device session.

---

### `v0.3.0-alpha-r19` Follow-Up — Signed ARM64 Split, DoH/DoT Transport Pooling & Coalescing (Nothing Phone (2))

Re-verified on the same physical **Nothing Phone (2)** (`AIN065`, Android 16, 5G Cellular, `1.1.1.1` ICMP RTT `28.7 ms` avg) using the official CI-signed **`v0.3.0-alpha-r19`** `arm64-v8a` split APK (`versionCode=5`, `CN=Nullgate` 4096-bit RSA V2/V3) upgraded seamlessly in-place over `v0.3.0-alpha-r17` (`4 → 5`, `428,940` rules preserved).

| Metric (`v0.3.0-alpha-r19`, Signed `arm64-v8a`) | Measured Result | Delta vs Prior Nullgate / DNSNet |
|---|---:|---|
| **Signed `arm64-v8a` APK Size** | **3.37 MiB** (`3,532,740 B`) | **-39.5% vs universal (`5.57 MiB`) · 5.41× smaller than DNSNet (`18.22 MiB`)** |
| **100-Query Stress Burst (50 blocked + 50 allowed)** | **13.92 s** (`100/100` ok, `0` leaks) | **`-29.5%` faster vs `19.73 s` · `46.9%` faster vs DNSNet (`26.22 s`)** |
| **100-Query Burst `:vpn` CPU** | **230 ms** (`2.30 ms/q`, `1.65%` of 1 core) | **1.83× less CPU than DNSNet (`420 ms`)** |
| **Eager TLS 1.3 Pre-Warming (`/proc/net/tcp`)** | **4 `ESTABLISHED` sockets** to `1.1.1.1:443` (`1.5 s` post-arm) | **0 socket churn** across `<15 s` hot `ping -n` probes (`sqlite.org` `75.7 ms` net DoH) |
| **4× Parallel Coalescing (`python.org`)** | **4/4 identical IP** in **`10 ms` spread** (`346–366 ms` wall) | Single upstream DoH flight fanned out across 4 concurrent callers |
| **Cached Allowed / Blocked Median** | **`47.5 ms`** cached · **`43.0 ms`** blocked (`5/5`, `0` leaks) | Matches ~`47 ms` `ping`/`netd` shell process floor |
| **Cold 5G DoH `ping` Median (Set A)** | **`187.9 ms`** (`github.com` `104.6 ms` – `kernel.org` `257.0 ms`) | TLS handshakes eliminated; remaining latency is 5G RTT (`29 ms`) + upstream edge miss + `ping` reverse-PTR |
| **Headless `:vpn` Total PSS (4 TLS workers + 428k mmap)** | **18.41 MiB** (`18,854 KB`, `4.13 MiB` Native Heap, **`0 KB` Graphics**) | **5.02× less RAM** than DNSNet (`92.33 MiB`), `+1.95 MiB` for 2× wider pre-warmed TLS worker pool |
| **Signed Upgrade & Android 13+ Notification Prompt** | **PASS** (`4 → 5` in-place; non-blocking `POST_NOTIFICATIONS` dialog) | `tun0` already UP behind dialog; **0** crashes, ANRs, Rust panics, or R8 errors (`16/16` Rust + `34/34` Android tests) |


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

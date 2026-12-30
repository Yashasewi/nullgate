# Nullgate

**Ultra-low-memory, low-battery, on-device Android DNS blocker powered by a clean-room Rust `.ngdb` mmap engine, kernel-level per-app split tunneling, and a calm minimal Jetpack Compose UI (`v0.4.0-beta`).**

Nullgate filters ads, trackers, and telemetry locally on your Android device using a DNS-only `VpnService` — **zero cloud servers, zero telemetry, zero remote logs, and zero root required.**

---

## Screenshots

<p align="center">
  <img src="docs/screenshots/01-gate-dark.png" width="23%" alt="Home Protected — Quiet Obsidian Dark" />
  <img src="docs/screenshots/02-gate-light.png" width="23%" alt="Home Protected — Paper Mist Light" />
  <img src="docs/screenshots/03-gate-paused-trust.png" width="23%" alt="Paused Countdown & Android Private DNS Recovery" />
  <img src="docs/screenshots/04-activity-dark.png" width="23%" alt="Live Activity & 1-Tap Override" />
</p>
<p align="center">
  <img src="docs/screenshots/05-rules-dark.png" width="23%" alt="Lists & Suggested Catalog" />
  <img src="docs/screenshots/06-insights-dark.png" width="23%" alt="Today's Summary & 24-Hour Activity" />
  <img src="docs/screenshots/07-settings-dark.png" width="23%" alt="Settings, DNS Providers & App Exceptions" />
  <img src="docs/screenshots/08-apps-dark.png" width="23%" alt="Per-App Split Tunnel (All Except / Only Selected)" />
</p>

---

## Why Nullgate?

Most Android DNS blockers parse 400k+ filter rules into giant heap hash maps on every service restart, open a brand-new UDP socket + Binder `VpnService.protect()` call on every query, and keep the UI coupled to the VPN service process.

Nullgate splits filtering and presentation into two strictly isolated processes:

1. **Headless `:vpn` Engine (`nullgate-core` + `nullgate-ffi` in Rust):**
   - **Zero-copy `.ngdb` mmap database:** Compiles ~468k filter rules (`OISD Big` + `HaGeZi Ultimate` + `StevenBlack`) into a single `19.6 MiB` binary file with a flat lowercase string arena, 8-byte fingerprinted open-addressing hash table, and a 1 MiB cache-line blocked Bloom filter. Reopens in **`0.03 ms`** at **`2.37 MiB` cold RSS** and hot-swaps live via `ArcSwap` with zero dropped packets.
   - **Zero-allocation blocked-packet fast path:** Synthesizes IPv4/IPv6 + UDP `0.0.0.0`/`::`, `NXDOMAIN`, or RFC 2308 `NODATA+SOA` responses directly into stack buffers in **`~160 ns/packet`** (**16× faster** than baseline).
   - **Rotating connected UDP pool + positive/negative TTL cache:** Uses an 8-socket rotating connected pool (`8` `protect_fd()` calls instead of `2,000` per 2k queries), `CLOCK_BOOTTIME` Doze-safe TTLs, RFC 2308 negative `AAAA`/`HTTPS` caching, cryptographic `getrandom` TXIDs, and strict `(peer, sock, gen, txid, question)` anti-spoofing verification.
   - **Real per-app split tunneling (zero extra `:vpn` overhead):** Enforces per-app rules directly in Android's kernel routing table via `VpnService.Builder.addDisallowedApplication()` / `addAllowedApplication()` while remaining 100% DNS-only. Supports independent **`All except`** (bypass) and **`Only selected`** (allowlist) rule sets, always excludes `dev.nullgate.app`, syncs cleanly across processes via atomic config snapshots, and applies rule changes live via warm-engine `tun0` rebuild (`ACTION_REBUILD_TUN`) without tearing down `.ngdb` mmap or the DNS cache.
   - **Encrypted upstreams & Android 15/16 readiness:** Built-in DNS-over-HTTPS (RFC 8484) and DNS-over-TLS (RFC 7858) via `rustls` + `ring`, TCP/53 fallback, fast TCP/853 DoT `RST` so apps never stall, and `0x4000` (16 KiB) ELF page alignment for modern Android 15/16 devices.

2. **Isolated Calm Minimal UI (`android/`, Kotlin + Jetpack Compose, `v0.4.0-beta`):**
   - Runs in a **separate OS process** from `:vpn` so closing the UI reclaims 100% of UI memory (including the bounded `LruCache(64)` app-icon cache) while protection continues silently in the background.
   - Built with pure Jetpack Compose Canvas vector geometry (zero Lottie, zero GPU blur shaders, zero 60fps idle animations): Quiet Obsidian (`#121218`) & Paper Mist (`#FAFAFC`) canvases, `0.5.dp` hairlines, **DM Sans** typography with tabular numerals (`tnum`), WCAG AA contrast, 4 bottom tabs (`Home`, `Activity`, `Lists`, `Settings`), dedicated `Today's summary` and `Apps` screens, central 144 dp Shield Power Dial, 1-tap `Pause for 15 min`, 1-tap `Allow` / `Block` + Undo, optional activity-log pause & instant clear, parallel filter list sync with live byte progress & configurable cadence (`Daily`, `3 days`, `Weekly` + Wi-Fi-only toggle), full portable `.json` backup & restore via SAF (zero query history), and plain-English Android Private DNS & captive-portal recovery.

---

## Download & Verify

Pre-built, R8-minified, signed Android APKs are published automatically on [GitHub Releases](https://github.com/Yashasewi/nullgate/releases/latest) (prepared with **F-Droid** / **IzzyOnDroid** Fastlane metadata under `fastlane/metadata/android/`):

[![Get it on Obtainium](https://img.shields.io/badge/Get_it_on-Obtainium-2AE0B0?style=flat-square&labelColor=121218)](https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22dev.nullgate.app%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FYashasewi%2Fnullgate%22%2C%22author%22%3A%22Yashasewi%22%2C%22name%22%3A%22Nullgate%22%2C%22additionalSettings%22%3A%22%7B%5C%22autoApkFilterByArch%5C%22%3Atrue%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%7D%22%7D)

- **`nullgate-*-arm64-v8a.apk`** *(Recommended for modern Android phones)* — smallest download (`3.45 MiB`), 16 KiB ELF-aligned for Android 15/16.
- **`nullgate-*-universal.apk`** — supports both `arm64-v8a` and `x86_64` (`5.71 MiB`).
- **`SHA256SUMS.txt`** — SHA-256 checksums for every published APK.

**Install & auto-update via Obtainium:** tap the badge above for one-click setup with automatic architecture matching, or manually add `https://github.com/Yashasewi/nullgate` with `arm64-v8a\.apk$` (or `universal\.apk$`). All APKs omit Google Play's encrypted `dependenciesInfo` signing block (`includeInApk = false`) for clean F-Droid verification — see **[docs/DISTRIBUTION.md](docs/DISTRIBUTION.md)** for the F-Droid build recipe, IzzyOnDroid inclusion details, Obtainium JSON import, and release verification checklist.

**Official Release Signing Certificate (SHA-256):**
```text
3C:CD:33:27:C5:B9:F1:1B:9B:23:4D:4F:D3:D9:A7:E3:FA:12:48:79:99:66:A2:17:F0:BE:9C:9D:88:66:BE:74
```

---

## Real-Device Benchmark — Physical Nothing Phone (2) (Android 16)

Measured back-to-back on the same physical **Nothing Phone (2)** (Snapdragon 8+ Gen 1, 12 GB RAM, 120 Hz OLED, Android 16 API 36, live 5G NR) with **both apps running R8-minified Release APKs**. Nullgate ran **428,940** wildcard rules (`OISD Big` + `HaGeZi Ultimate`, compiled on-device in `200 ms`) over **encrypted Cloudflare DoH**, while DNSNet ran **351,821** rules over **unencrypted carrier UDP**. Full methodology, `dumpsys` logs, and 6/6 functional stress gauntlet results are in [docs/BENCHMARKS.md](docs/BENCHMARKS.md).

| Metric (Physical Nothing Phone (2), Android 16) | Nullgate (`v0.3.0-alpha` R8) | DNSNet (`v1.3.17` Release) | Nullgate Edge |
|---|---:|---:|---|
| **Process Architecture** | **2-process isolated** (`UI` + `:vpn`) | Single-process (`1` PID locked) | **Full UI reclaim (`0 KB` UI RAM)** |
| **Background VPN Total PSS** | **16.46 MiB** (`:vpn` headless) | 92.33 MiB | **5.61× less RAM (`-75.9 MiB`)** |
| **VPN Native Heap PSS** | **3.59 MiB** (zero-copy `.ngdb` mmap) | 60.30 MiB (heap-resident) | **16.8× less Native Heap** |
| **VPN Peak RSS (`VmHWM`)** | **108.5 MiB** (`+0 kB` post-burst) | 587.9 MiB | **5.42× lower peak RAM** |
| **Background VPN Graphics RAM** | **0 KB** (zero Compose/Skia in `:vpn`) | 4,068 KB (`86` bitmaps) | **Zero UI bloat in VPN** |
| **Combined UI Open + VPN Armed PSS** | **61.56 MiB** (`49.45` UI + `12.11` `:vpn`) | 104.29 MiB | **1.69× less RAM even with UI open** |
| **100-Query Stress Burst CPU** | **120 ms** (`1.20 ms/query`, `19.73 s`) | 420 ms (`4.20 ms/query`, `26.22 s`) | **3.50× less CPU · 25% faster** |
| **UI Frame Pacing (`120 Hz` scroll)** | **0.70% jank** (p50 `6 ms`, GPU `4.25 MB`) | 0.81% jank (p50 `8 ms`, GPU `54.45 MB`) | **Lower jank · 12.8× less GPU RAM** |
| **Cold Start Latency (`am start -W`)** | **288 ms** COLD median | 312 ms median | **Faster launch** |
| **Cached Allowed DNS (`dev_ms - rtt`)** | **36.5 ms** | 44.8 ms | **18.5% faster cached replies** |
| **Cold Upstream Lookup (`dev_ms - rtt`)** | 175.5 ms (**Encrypted Cloudflare DoH**) | **119.0 ms** (Plaintext carrier UDP) | **DoH encryption vs plaintext UDP** |
| **Ad Blocking Accuracy** | **100%** (`55/55` unique, `0` leaks) | **100%** (`55/55` unique, `0` leaks) | **100% parity (`+22%` more rules)** |

---

## Core Engine Benchmarks (Linux `x86_64` vs DNSNet Rust)

Measured on the same machine (`x86_64` Linux) against the same **~468k–472k rule corpus** (`OISD Big` + `HaGeZi Ultimate` + `StevenBlack` + `2,500` allow overrides) and external C UDP mock responder. See [docs/BENCHMARKS.md](docs/BENCHMARKS.md) for full `strace -c` syscall audits and security regression tests.

| Benchmark (468k–472k real rules) | DNSNet (Rust) | Nullgate (`.ngdb` mmap) | Improvement |
|---|---:|---:|---|
| **Cold process RSS** | 55.5 MiB | **2.37 MiB** | **23.4× lower cold RSS** |
| **Warm RSS (after 100k lookups)** | 55.5 MiB (HWM 76.7 MiB) | **27.4 MiB** | **2.0×–2.8× lower RAM** |
| **Database open / startup** | 153.0 ms | **0.030 ms** | **4,600× faster reopen** |
| **100k mixed lookups** | 332.6 ns/op (3.01 Mops) | **298.8 ns/op (3.35 Mops)** | **1.11× faster + zero allow-race** |
| **10k blocked packets (`0.0.0.0`)** | 2,587.6 ns/pkt | **159.8 ns/pkt (6.26 Mpps)** | **16.2× faster** |
| **10k blocked packets (`NODATA+SOA`)** | 2,587.6 ns/pkt | **163.8 ns/pkt (6.11 Mpps)** | **15.8× faster** |
| **50k mobile Zipf upstream queries** | 32,608 (`0%` cache) | **3,451 (`89.4%` cache)** | **9.45× fewer radio wakeups** |
| **2k UDP loopback (uncached)** | 14,726 QPS | **29,829 QPS** | **2.0× faster** |
| **2k UDP loopback (cached)** | 14,726 QPS | **114,448 QPS** | **7.8× faster** |
| **`protect_fd()` calls / 2k queries** | 2,000 | **8** | **250× fewer JNI/Binder calls** |
| **Linux syscalls / 2k queries (`strace`)** | 16,075 | **6,122 uncached / 1,704 cached** | **2.6×–9.4× fewer syscalls** |

---

## Architecture

```
nullgate/
├── rust/
│   ├── nullgate-core/          # Arena + Bloom + .ngdb mmap, DNS/IPv4/IPv6 packet engine,
│   │                           # positive/negative TTL cache, rotating pool, DoH/DoT,
│   │                           # generation-guarded epoll TUN loop (warm rebuild ready)
│   ├── nullgate-ffi/           # 12-method JNI bridge (libnullgate.so)
│   └── nullgate-bench/         # Reproducible RSS, lookup, packet, Zipf & loopback benchmarks
├── android/
│   └── app/src/main/java/dev/nullgate/app/
│       ├── vpn/                # Isolated :vpn NullgateVpnService, SplitTunnelPlanner,
│       │                       # NativeBridge, Quick Settings Tile, BootReceiver
│       ├── data/               # Room WAL (25k ring + 30d rollups), DataStore + atomic
│       │                       # cross-process snapshot, InstalledAppsRepository (UI-only)
│       ├── state/              # Reactive ViewModel, Pause countdown, Undo & split-tunnel state
│       └── ui/                 # Pure-Compose calm minimal UI (DM Sans, 4 tabs + Summary + Apps)
├── scripts/build-native.sh     # One-command Android NDK cross-compile (16 KiB ELF aligned)
└── docs/
    ├── BENCHMARKS.md           # Full benchmark tables, strace syscall audit & security tests
    ├── DESIGN_SYSTEM.md        # Calm minimal visual tokens, typography & accessibility spec
    ├── DISTRIBUTION.md         # F-Droid recipe, IzzyOnDroid, Obtainium JSON & launch kit
    ├── JNI_CONTRACT.md         # Exact Kotlin ↔ Rust JNI ABI specification
    └── screenshots/            # High-res rendered UI screenshots (12 screens)
```

---

## Building from Source

### Prerequisites
- **Rust** (`rustup target add aarch64-linux-android x86_64-linux-android`)
- **Android SDK** (API 36) + **Android NDK r27+** + **JDK 17**

### 1. Run Rust unit & security regression tests (17 tests)
```bash
cd rust
cargo test --workspace
```

### 2. Cross-compile `libnullgate.so` for Android (`arm64-v8a` & `x86_64`)
```bash
./scripts/build-native.sh "arm64-v8a x86_64"
```

### 3. Run Android unit/Compose tests (57 tests) & build R8 Release APKs
```bash
cd android
./gradlew testDebugUnitTest assembleRelease
# Outputs: android/app/build/outputs/apk/release/app-{arm64-v8a,x86_64,universal}-release.apk
```

To sign release APKs with your own keystore locally, set `NULLGATE_KEYSTORE_PATH`, `NULLGATE_KEYSTORE_PASSWORD`, `NULLGATE_KEY_ALIAS`, and `NULLGATE_KEY_PASSWORD` before running `assembleRelease`.

---

## Privacy, Permissions & Zero-Telemetry Guarantee

- **Zero analytics SDKs, zero crash reporters, zero ad libraries, zero remote servers.**
- All DNS activity logs stay strictly on-device in a capped 25,000-row Room SQLite database (`android:allowBackup="false"`) with one-tap privacy blur and instant clear.
- Upstream DNS connections go directly from your device to your chosen resolver (Cloudflare, Quad9, AdGuard, or any custom DoH/DoT endpoint).

| Android Permission | Why Nullgate Requests It |
|---|---|
| `BIND_VPN_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE` | Runs the local DNS-only `VpnService` in an isolated `:vpn` process. |
| `INTERNET` & `ACCESS_NETWORK_STATE` | Sends allowed DNS queries directly to your chosen upstream resolver and downloads filter list updates you enable. |
| `QUERY_ALL_PACKAGES` | Strictly UI-process only: populates the on-device **Apps** per-app split-tunnel picker (including internet-capable system services when toggled on). Installed app metadata never leaves your device. |
| `POST_NOTIFICATIONS` | Displays the ongoing protection status notification with Pause/Resume controls (Android 13+). |
| `RECEIVE_BOOT_COMPLETED` | Supports the opt-in **Start on boot** setting (disabled by default). |

---

## Contributing & Security

- Contributions are welcome under Apache-2.0 clean-room guidelines — see [CONTRIBUTING.md](CONTRIBUTING.md).
- To report a security vulnerability responsibly, see [SECURITY.md](SECURITY.md).

---

## License

Clean-room implementation licensed under the **Apache License 2.0** — see [LICENSE](LICENSE).

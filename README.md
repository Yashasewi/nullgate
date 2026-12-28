# Nullgate

**Ultra-low-memory, low-battery, on-device Android DNS blocker powered by a clean-room Rust `.ngdb` mmap engine, kernel-level per-app split tunneling, and a calm minimal Jetpack Compose UI (`v0.3.0-alpha`).**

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
  <img src="docs/screenshots/05-rules-dark.png" width="23%" alt="Lists & Protection Levels" />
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

2. **Isolated Calm Minimal UI (`android/`, Kotlin + Jetpack Compose, `v0.3.0-alpha`):**
   - Runs in a **separate OS process** from `:vpn` so closing the UI reclaims 100% of UI memory (including the bounded `LruCache(64)` app-icon cache) while protection continues silently in the background.
   - Built with pure Jetpack Compose Canvas vector geometry (zero Lottie, zero GPU blur shaders, zero 60fps idle animations): Quiet Obsidian (`#121218`) & Paper Mist (`#FAFAFC`) canvases, `0.5.dp` hairlines, **DM Sans** typography with tabular numerals (`tnum`), WCAG AA contrast, 4 bottom tabs (`Home`, `Activity`, `Lists`, `Settings`), dedicated `Today's summary` and `Apps` screens, central 144 dp Shield Power Dial, 1-tap `Pause for 15 min`, 1-tap `Allow` / `Block` + Undo, and plain-English Android Private DNS recovery.

---

## Head-to-Head Benchmarks (vs DNSNet Rust)

Measured on the same machine (`x86_64` Linux) against the same **~468k–472k rule corpus** (`OISD Big` + `HaGeZi Ultimate` + `StevenBlack` + `2,500` allow overrides) and external C UDP mock responder. See [docs/BENCHMARKS.md](docs/BENCHMARKS.md) for full `strace -c` syscall audits, security regression tests, and methodology caveats.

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
    ├── JNI_CONTRACT.md         # Exact Kotlin ↔ Rust JNI ABI specification
    └── screenshots/            # High-res rendered UI screenshots (8 screens)
```

---

## Building from Source

### Prerequisites
- **Rust** (`rustup target add aarch64-linux-android x86_64-linux-android`)
- **Android SDK** (API 35) + **Android NDK r27+** + **JDK 17**

### 1. Run Rust unit & security regression tests (13 tests)
```bash
cd rust
cargo test --workspace
```

### 2. Cross-compile `libnullgate.so` for Android (`arm64-v8a` & `x86_64`)
```bash
./scripts/build-native.sh "arm64-v8a x86_64"
```

### 3. Run Android unit/Compose tests (28 tests) & build Debug APK
```bash
cd android
./gradlew testDebugUnitTest assembleDebug
# Output: android/app/build/outputs/apk/debug/app-debug.apk
```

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

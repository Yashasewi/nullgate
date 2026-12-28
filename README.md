# Nullgate

**Ultra-low-memory, low-battery, on-device Android DNS blocker powered by a clean-room Rust `.ngdb` mmap engine and a calm minimal Jetpack Compose UI (`v0.3.0-alpha`).**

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
  <img src="docs/screenshots/07-settings-dark.png" width="23%" alt="Settings, DNS Providers & Collapsible Advanced" />
</p>

---

## Why Nullgate?

Most Android DNS blockers parse 400k+ filter rules into giant heap hash maps on every service restart, open a brand-new UDP socket + Binder `VpnService.protect()` call on every query, and leave the UI tied to the VPN process.

Nullgate splits the problem into two strictly isolated layers:

1. **Headless `:vpn` Engine (`nullgate-core` + `nullgate-ffi` in Rust):**
   - **Zero-copy `.ngdb` mmap database:** Compiles ~468k filter rules (`OISD Big` + `HaGeZi Ultimate` + `StevenBlack`) into a single `19.6 MiB` binary file with a flat lowercase string arena, 8-byte fingerprinted open-addressing hash table, and a 1 MiB cache-line blocked Bloom filter. Reopens in **`0.03 ms`** at **`2.37 MiB` cold RSS** and swaps live via `ArcSwap` with zero dropped packets.
   - **Zero-allocation blocked-packet fast path:** Constructs IPv4/IPv6 + UDP `0.0.0.0`/`::`, `NXDOMAIN`, or RFC 2308 `NODATA+SOA` responses directly into stack buffers in **`~160 ns/packet`** (**16× faster** than baseline).
   - **Rotating connected UDP pool + positive/negative TTL cache:** Uses an 8-socket rotating connected pool (`8` `protect_fd()` calls instead of `2,000` per 2k queries), `CLOCK_BOOTTIME` Doze-safe TTLs, RFC 2308 negative `AAAA`/`HTTPS` caching, cryptographic `getrandom` TXIDs, and strict `(peer, sock, gen, txid, question)` anti-spoofing verification.
   - **Encrypted upstreams & Android polish:** Built-in DNS-over-HTTPS (RFC 8484) and DNS-over-TLS (RFC 7858) via `rustls` + `ring`, TCP/53 fallback, fast TCP/853 DoT `RST` so apps never hang, and `0x4000` (16 KiB) ELF page alignment for Android 15/16 devices.

2. **Isolated Calm Minimal UI (`android/`, Kotlin + Jetpack Compose, `v0.3.0-alpha`):**
   - Runs in a **separate OS process** from `:vpn` so closing the UI unloads 100% of UI memory while protection continues silently in the background.
   - Built with pure Jetpack Compose Canvas vector geometry (zero Lottie, zero bitmaps, zero GPU blur shaders, zero 60fps idle animations): open Quiet Obsidian (`#121218`) & Paper Mist (`#FAFAFC`) canvases, whisper-thin `0.5.dp` hairlines, **DM Sans** typography with tabular numerals (`tnum`), WCAG AA verified contrast, 4 calm bottom tabs (`Home`, `Activity`, `Lists`, `Settings`) + 1-tap `Today's summary`, central 144 dp Shield Power Dial, immediate 1-tap `Pause for 15 min`, 1-tap `Allow` / `Block` + Undo, and plain-English Android Private DNS recovery.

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
│   │                           # positive/negative TTL cache, rotating pool, DoH/DoT, epoll TUN loop
│   ├── nullgate-ffi/           # 12-method JNI bridge (libnullgate.so)
│   └── nullgate-bench/         # Reproducible RSS, lookup, packet, Zipf & loopback benchmarks
├── android/
│   └── app/src/main/java/dev/nullgate/app/
│       ├── vpn/                # Isolated :vpn NullgateVpnService, NativeBridge, Quick Settings Tile
│       ├── data/               # Room WAL (25k ring + 30d rollups), DataStore, WorkManager sync
│       ├── state/              # Reactive ViewModel, Pause countdown, Undo & Trust states
│       └── ui/                 # Pure-Compose calm minimal UI (DM Sans, 4 tabs + Today's summary)
├── scripts/build-native.sh     # One-command Android NDK cross-compile (16KB ELF aligned)
└── docs/
    ├── BENCHMARKS.md           # Full benchmark tables, strace syscall audit & security tests
    ├── DESIGN_SYSTEM.md        # Calm minimal visual tokens, typography & accessibility spec
    ├── JNI_CONTRACT.md         # Exact Kotlin ↔ Rust JNI ABI specification
    └── screenshots/            # High-res rendered UI screenshots
```

---

## Building from Source

### Prerequisites
- **Rust** (`rustup target add aarch64-linux-android x86_64-linux-android`)
- **Android SDK** (API 35) + **Android NDK r27+** + **JDK 17**

### 1. Run Rust unit & security regression tests
```bash
cd rust
cargo test --workspace
```

### 2. Cross-compile `libnullgate.so` for Android (`arm64-v8a` & `x86_64`)
```bash
./scripts/build-native.sh "arm64-v8a x86_64"
```

### 3. Run Android unit/Compose tests & build Debug APK
```bash
cd android
./gradlew testDebugUnitTest assembleDebug
# Output: android/app/build/outputs/apk/debug/app-debug.apk
```

---

## Privacy & Zero-Telemetry Guarantee

- **Zero analytics SDKs, zero crash reporters, zero ad libraries.**
- All DNS activity logs stay strictly on-device in a capped 25,000-row Room SQLite database with one-tap privacy blur and instant clear.
- Upstream DNS connections go directly from your device to your chosen resolver (Cloudflare, Quad9, AdGuard, or any custom DoH/DoT endpoint).

---

## License

Clean-room implementation licensed under the **Apache License 2.0** — see [LICENSE](LICENSE).

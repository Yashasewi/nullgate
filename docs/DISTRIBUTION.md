# Nullgate Distribution & Release Guide (`v0.4.0-beta`)

This document is the single source of truth for submitting and maintaining **Nullgate** (`dev.nullgate.app`) across **F-Droid**, **IzzyOnDroid**, **Obtainium**, **OpenAPK**, **AlternativeTo**, **Awesome lists**, **`r/fossdroid`**, and **`Show HN`**.

All metrics, hashes, APK sizes, and toolchain versions below are verified against release **`v0.4.0-beta`** (`versionCode = 9`, commit `e58ce5f4959dfc4e8e236cad2bca8a18605b5dd0`) and [docs/BENCHMARKS.md](BENCHMARKS.md).

---

## 1. Release Readiness & Preflight Audit (`v0.4.0-beta`)

| Check | Status | Verified Detail |
|---|---|---|
| **Application ID & Version** | PASS | `dev.nullgate.app` · `versionName = "0.4.0-beta"` · `versionCode = 9` |
| **License** | PASS | Apache-2.0 (`LICENSE`, clean-room Rust + Kotlin implementation) |
| **Proprietary Dependencies** | PASS | Zero Play Services, Firebase, Crashlytics, Sentry, or ad SDKs (`android/gradle/libs.versions.toml`) |
| **Maven Repositories** | PASS | `google()`, `mavenCentral()`, `gradlePluginPortal()` only (`android/settings.gradle.kts`) |
| **Play Signing Block Stripped** | PASS | `dependenciesInfo { includeInApk = false; includeInBundle = false }` (`android/app/build.gradle.kts`) |
| **Network & Backup Hardening** | PASS | `android:allowBackup="false"`, no `usesCleartextTraffic`, no `REQUEST_INSTALL_PACKAGES` / self-updater |
| **Prebuilt Binaries in Git** | PASS | Zero `.so`, `.aar`, or `.apk` blobs committed (only standard `android/gradle/wrapper/gradle-wrapper.jar`) |
| **SDK & ELF Page Alignment** | PASS | `minSdk = 26`, `targetSdk = 36`, `compileSdk = 36`, `useLegacyPackaging = false`, `0x4000` (16 KiB) ELF alignment |
| **Fastlane Text Limits** | PASS | `title.txt` (8/30), `short_description.txt` (65/80), `full_description.txt` (1,181/4,000), `changelogs/8.txt` (449/500), `changelogs/9.txt` (463/500) |
| **Fastlane Store Graphics** | PASS | `icon.png` (`512×512` PNG), `featureGraphic.png` (`1024×500` PNG), `phoneScreenshots/1.png`–`6.png` (`1081×2401` PNG) |
| **Automated CI Verification** | PASS | 17 Rust `cargo test` tests + 57 Android JUnit/Robolectric/Compose tests passing on `main` |

### Official Signing Certificate & Release Artifacts (`v0.4.0-beta`)

- **Signer DN:** `CN=Nullgate, OU=Android Release, O=Nullgate, L=Unknown, ST=Unknown, C=IN`
- **APK Signature Schemes:** V2 + V3 (`enableV1Signing = false`, `enableV4Signing = false`)
- **Certificate SHA-256 (human-readable / IzzyOnDroid):**
  ```text
  3C:CD:33:27:C5:B9:F1:1B:9B:23:4D:4F:D3:D9:A7:E3:FA:12:48:79:99:66:A2:17:F0:BE:9C:9D:88:66:BE:74
  ```
- **Certificate SHA-256 (lowercase hex / F-Droid `AllowedAPKSigningKeys`):**
  ```text
  3ccd3327c5b9f11b9b234d4fd3d9a7e3fa1248799966a217f0be9c9d8866be74
  ```

| Asset (`v0.4.0-beta`) | Size | SHA-256 |
|---|---:|---|
| `nullgate-v0.4.0-beta-arm64-v8a.apk` | **3.45 MiB** (`3,614,352 B`) | `b72dfcfb6705afd61481fa7a35f849fd18a7891cf04276cba1d73d5cfe0dea8a` |
| `nullgate-v0.4.0-beta-universal.apk` | **5.71 MiB** (`5,989,567 B`) | `8da8ed6efdf565a03c784f5c8c955096b72df3bbc74434c2f5abc73e9e2fc048` |
| `nullgate-v0.4.0-beta-x86_64.apk` | **3.74 MiB** (`3,924,583 B`) | `7f8f8d0faf96f18f7e9d2f104c7ff9a0e0b10a22c0a71724dff790e24789b448` |

- **CI Build Toolchain (`v0.4.0-beta`):** `rustc 1.101.0`, Android NDK `27.3.13750724` (r27d, `ANDROID_API_LEVEL=28`), Temurin JDK 17, Gradle `8.10.2`, AGP `8.7.3`, Kotlin `2.0.21`.

---

## 2. F-Droid (`metadata/dev.nullgate.app.yml`)

Submit a Merge Request to [`fdroid/fdroiddata`](https://gitlab.com/fdroid/fdroiddata) adding `metadata/dev.nullgate.app.yml` (or open an RFP at [`fdroid/rfp`](https://gitlab.com/fdroid/rfp/-/issues) referencing this recipe).

### Ready-to-Submit `metadata/dev.nullgate.app.yml`

```yaml
Categories:
  - Internet
  - Security
License: Apache-2.0
AuthorName: Yashasewi
SourceCode: https://github.com/Yashasewi/nullgate
IssueTracker: https://github.com/Yashasewi/nullgate/issues
Changelog: https://github.com/Yashasewi/nullgate/releases

AutoName: Nullgate

RepoType: git
Repo: https://github.com/Yashasewi/nullgate.git

# Reproducible build verification against official CI-signed universal APK.
# (To target the smaller arm64-v8a split instead, see the ABI notes below.)
Binaries: https://github.com/Yashasewi/nullgate/releases/download/v%v/nullgate-v%v-universal.apk
AllowedAPKSigningKeys: 3ccd3327c5b9f11b9b234d4fd3d9a7e3fa1248799966a217f0be9c9d8866be74

Builds:
  - versionName: 0.4.0-beta
    versionCode: 9
    commit: v0.4.0-beta
    subdir: android/app
    gradle:
      - yes
    output: build/outputs/apk/release/app-universal-release.apk
    ndk: 27.3.13750724
    sudo:
      - apt-get update
      - apt-get install -y --no-install-recommends curl ca-certificates
    prebuild:
      - curl --proto '=https' --tlsv1.2 -sSf https://sh.rustup.rs | sh -s -- -y --profile minimal --default-toolchain 1.101.0
      - export PATH="$HOME/.cargo/bin:$PATH"
      - rustup target add aarch64-linux-android x86_64-linux-android
    build:
      - export PATH="$HOME/.cargo/bin:$PATH"
      - export ANDROID_NDK_HOME="$$NDK$$"
      - cd ../.. && ./scripts/build-native.sh "arm64-v8a x86_64"
    scandelete:
      - rust/target

AutoUpdateMode: Version v%v
UpdateCheckMode: Tags
CurrentVersion: 0.4.0-beta
CurrentVersionCode: 9
```

### F-Droid Recipe Notes (`srclibs`, `scandelete`, ABI Splits & Reproducibility)

1. **`Binaries:` — `universal` vs `arm64-v8a`:**
   - `android/app/build.gradle.kts` currently assigns the same `versionCode = 9` to `arm64-v8a`, `x86_64`, and `universal` APKs. F-Droid requires unique `versionCode` values if multiple ABI splits are published side-by-side, so the recipe above targets **`nullgate-v%v-universal.apk`** (`output: build/outputs/apk/release/app-universal-release.apk`), which covers both `arm64-v8a` and `x86_64` in one entry.
   - If you prefer shipping only `arm64-v8a` (or later add per-ABI `versionCode` offsets in Gradle), change:
     - `Binaries:` to `https://github.com/Yashasewi/nullgate/releases/download/v%v/nullgate-v%v-arm64-v8a.apk`
     - `output:` to `build/outputs/apk/release/app-arm64-v8a-release.apk`
     - `rustup target add aarch64-linux-android` and `./scripts/build-native.sh "arm64-v8a"`.
2. **`srclibs` notes:**
   - Nullgate requires **no external git `srclibs`**. All Rust dependencies live on `crates.io` and are pinned by `rust/Cargo.lock` (all FOSS licenses: Apache-2.0, MIT, ISC, BSD, MPL-2.0).
   - If F-Droid reviewers prefer `fdroiddata`'s shared `rustup` install snippet instead of `curl https://sh.rustup.rs` in `prebuild:`, swap `prebuild:` to F-Droid's current `rustup` `srclibs:` or Debian package pattern — `scripts/build-native.sh` only needs `cargo`, the Android target(s), and `ANDROID_NDK_HOME="$$NDK$$"`.
3. **`scandelete` notes:**
   - The git checkout contains zero prebuilt `.so`/`.aar`/`.apk` artifacts, so `fdroid scanner` passes cleanly out of the box (F-Droid handles `android/gradle/wrapper/gradle-wrapper.jar` automatically).
   - `scandelete: [rust/target]` ensures intermediate Cargo artifacts generated during `build:` are purged before the post-build scanner inspects the workspace.
4. **Reproducible-build verification tip (`Binaries:`):**
   - `dependenciesInfo { includeInApk = false; includeInBundle = false }` is already configured.
   - Because GitHub Actions builds in `/home/runner/work/nullgate/nullgate` while F-Droid builds in `/home/vagrant/build/dev.nullgate.app`, if `diffoscope` detects embedded path strings inside `libnullgate.so`, add `--remap-path-prefix` to `RUSTFLAGS` in `scripts/build-native.sh` and commit a `rust/rust-toolchain.toml` pinning the exact stable Rust release used by CI.
   - Test locally before opening the MR:
     ```bash
     fdroid scanner dev.nullgate.app
     fdroid build -v -l dev.nullgate.app
     ```

---

## 3. IzzyOnDroid Inclusion Issue (Codeberg)

Open a new **App Inclusion Request** at [`https://codeberg.org/IzzyOnDroid/repo/issues`](https://codeberg.org/IzzyOnDroid/repo/issues) (repo index: [`https://codeberg.org/IzzyOnDroid`](https://codeberg.org/IzzyOnDroid)) after verifying no duplicate issue exists.

### Copy-Paste Issue Body

```markdown
### App Details
- **App Name:** Nullgate
- **Application ID:** `dev.nullgate.app`
- **Source Repository:** https://github.com/Yashasewi/nullgate
- **Latest Release:** https://github.com/Yashasewi/nullgate/releases/tag/v0.4.0-beta
- **License:** Apache-2.0 (clean-room Rust + Kotlin implementation)
- **Suggested Categories:** Internet, Security
- **Minimum / Target Android SDK:** minSdk 26 (Android 8.0) / targetSdk 36 (Android 16)

### APK Details (`v0.4.0-beta`, `versionCode = 9`)
- **Recommended APK (`arm64-v8a`):** `nullgate-v0.4.0-beta-arm64-v8a.apk` — **3.45 MiB** (`3,614,352` bytes), 16 KiB ELF-aligned
  - SHA-256: `b72dfcfb6705afd61481fa7a35f849fd18a7891cf04276cba1d73d5cfe0dea8a`
- **Universal APK (`arm64-v8a` + `x86_64`):** `nullgate-v0.4.0-beta-universal.apk` — **5.71 MiB** (`5,989,567` bytes)
  - SHA-256: `8da8ed6efdf565a03c784f5c8c955096b72df3bbc74434c2f5abc73e9e2fc048`
- **Signing Scheme:** APK Signature Scheme V2 + V3 (`dependenciesInfo { includeInApk = false; includeInBundle = false }`)
- **Official Release Signing Certificate:**
  - DN: `CN=Nullgate, OU=Android Release, O=Nullgate, L=Unknown, ST=Unknown, C=IN`
  - SHA-256: `3C:CD:33:27:C5:B9:F1:1B:9B:23:4D:4F:D3:D9:A7:E3:FA:12:48:79:99:66:A2:17:F0:BE:9C:9D:88:66:BE:74`
  - Hex: `3ccd3327c5b9f11b9b234d4fd3d9a7e3fa1248799966a217f0be9c9d8866be74`

### Short Description
Ultra-low-RAM on-device DNS ad & tracker blocker powered by Rust.

### Privacy, Trackers & Permissions Summary
- **Zero proprietary libraries & zero trackers:** No Google Play Services, Firebase, Crashlytics, Sentry, analytics, or ad SDKs. Only standard AndroidX, Jetpack Compose, Room, DataStore, WorkManager, Kotlinx, and open-source Rust crates (`rustls`, `ring`, `memmap2`, `arc-swap`, `jni`).
- **No self-updater:** Does not request `REQUEST_INSTALL_PACKAGES` or download executable code.
- **On-device only:** Local DNS-only `VpnService` in an isolated headless `:vpn` process; `android:allowBackup="false"`; no `usesCleartextTraffic`; activity logs stay strictly local in a capped 25k-row Room DB with optional logging pause and 1-tap clear.
- **Permissions declared in `AndroidManifest.xml`:**
  - `BIND_VPN_SERVICE` / `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE`: Runs the local DNS-only VPN tunnel in the isolated `:vpn` process.
  - `INTERNET` / `ACCESS_NETWORK_STATE`: Forwards allowed DNS queries directly to the user's chosen upstream resolver (Cloudflare, Quad9, AdGuard, or custom DoH/DoT) and downloads user-enabled filter lists (OISD Big by default; optional lists downloaded only when added).
  - `QUERY_ALL_PACKAGES`: Strictly UI-process only, used solely to populate the on-device per-app split-tunnel picker (`All except` / `Only selected`, with optional system internet-capable apps toggle). Package data never leaves the device.
  - `POST_NOTIFICATIONS`: Shows the ongoing VPN protection notification with Pause/Resume actions (Android 13+).
  - `RECEIVE_BOOT_COMPLETED`: Supports the opt-in "Start on boot" preference (off by default).

### Fastlane Metadata Checklist (`fastlane/metadata/android/en-US/`)
- [x] `title.txt` (8 / 30 chars)
- [x] `short_description.txt` (65 / 80 chars)
- [x] `full_description.txt` (1,181 / 4,000 chars)
- [x] `changelogs/8.txt` (449 / 500 chars) & `changelogs/9.txt` (463 / 500 chars)
- [x] `images/icon.png` (`512×512` PNG)
- [x] `images/featureGraphic.png` (`1024×500` PNG)
- [x] `images/phoneScreenshots/1.png`–`6.png` (6 high-res screenshots)
- [x] Reproducible-build ready (`dependenciesInfo.includeInApk = false`, F-Droid metadata recipe documented in `docs/DISTRIBUTION.md`)

### Verification Notes
- GitHub Releases publishes `nullgate-v*-arm64-v8a.apk`, `nullgate-v*-universal.apk`, `nullgate-v*-x86_64.apk`, and `SHA256SUMS.txt` on every release.
- Please let us know if you prefer pulling `arm64-v8a` + `x86_64` or `universal`, or if anything in the Fastlane metadata needs adjustment.
```

---

## 4. Obtainium Configuration & One-Click Install

### One-Click Install Link

Users with [Obtainium](https://github.com/ImranR98/Obtainium) installed can tap this link to add Nullgate with automatic CPU-architecture APK selection (`arm64-v8a` on modern phones, `x86_64` on x86_64 devices):

```text
https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22dev.nullgate.app%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2FYashasewi%2Fnullgate%22%2C%22author%22%3A%22Yashasewi%22%2C%22name%22%3A%22Nullgate%22%2C%22additionalSettings%22%3A%22%7B%5C%22autoApkFilterByArch%5C%22%3Atrue%2C%5C%22fallbackToOlderReleases%5C%22%3Atrue%7D%22%7D
```

### Copy-Paste Import JSON (`Import / Export -> Import Obtainium App JSON`)

```json
{
  "id": "dev.nullgate.app",
  "url": "https://github.com/Yashasewi/nullgate",
  "author": "Yashasewi",
  "name": "Nullgate",
  "preferredApkIndex": 0,
  "additionalSettings": "{\"includePrereleases\":false,\"fallbackToOlderReleases\":true,\"filterReleaseTitlesByRegEx\":\"\",\"filterReleaseNotesByRegEx\":\"\",\"verifyLatestTag\":false,\"dontSortReleasesList\":false,\"useLatestAssetDateAsReleaseDate\":false,\"trackOnly\":false,\"versionExtractionRegEx\":\"\",\"matchGroupToUse\":\"\",\"versionDetection\":true,\"releaseDateAsVersion\":false,\"useVersionCodeAsOSVersion\":false,\"apkFilterRegEx\":\"\",\"invertAPKFilter\":false,\"autoApkFilterByArch\":true,\"appName\":\"Nullgate\",\"exemptFromBackgroundUpdates\":false,\"skipUpdateNotifications\":false,\"about\":\"Ultra-low-RAM on-device Android DNS ad & tracker blocker powered by Rust.\"}"
}
```

> **Manual filter option:** If you prefer pinning a specific asset instead of `autoApkFilterByArch`, set `apkFilterRegEx` to `arm64-v8a\.apk$` (recommended, `3.45 MiB`) or `universal\.apk$` (`5.71 MiB`).

### Crowdsourced Directory Criteria (`apps.obtainium.imranr.dev`)

The one-click redirect link and JSON import above work **immediately today** for any Obtainium user.

Before submitting a PR to list Nullgate in the official crowdsourced catalog at [`ImranR98/apps.obtainium.imranr.dev`](https://github.com/ImranR98/apps.obtainium.imranr.dev), note its published eligibility criteria (`APP_CRITERIA.md`):
- **GitHub Stars:** Repository must have **at least 100 stars**.
- **Repository Age:** Repository must be **at least 8 months old**.
- **Source & Maintenance:** Official GitHub release source only, English description, actively maintained within the last 12 months.

Once `Yashasewi/nullgate` crosses both the 100-star and 8-month milestones, submit the JSON above via PR to `ImranR98/apps.obtainium.imranr.dev`.

---

## 5. Directory Submissions & Launch Posts

Every post below uses strictly verified `v0.4.0-beta` release artifacts and physical Nothing Phone (2) (Android 16) measurements from [docs/BENCHMARKS.md](BENCHMARKS.md).

### 5.1 OpenAPK (`https://www.openapk.net/`)

- **App Name:** Nullgate
- **Package Name:** `dev.nullgate.app`
- **Source URL:** `https://github.com/Yashasewi/nullgate`
- **License:** Apache-2.0
- **Category:** Privacy / Tools / Networking
- **Short Summary:** Ultra-low-RAM on-device Android DNS ad & tracker blocker powered by a clean-room Rust `.ngdb` mmap engine.
- **Description:**
  > Nullgate (`v0.4.0-beta`) is a clean-room, open-source Android DNS ad and tracker blocker built around a headless Rust `.ngdb` mmap engine running in an isolated `:vpn` process (`~16.6 MiB` PSS, `0 KB` Graphics RAM on Android 16) and a calm minimal Jetpack Compose UI. It blocks ads, trackers, and telemetry locally via a DNS-only `VpnService` with no root, no cloud proxy, and zero telemetry. Features include encrypted DoH/DoT upstreams (`rustls` + `ring`), rotating connected UDP socket pooling, on-device TTL caching, parallel filter list sync with configurable auto-update cadence (compiled natively in `~142 ms` single-list to `200 ms` 428k dual-list), kernel-level per-app split tunneling (`All except` / `Only selected`), portable `.json` backup & restore via SAF (zero query history), 1-tap Activity overrides with Undo, optional Activity logging pause & instant clear, Quick Settings tile, and Android 15/16 16 KiB page alignment.

---

### 5.2 AlternativeTo (`https://alternativeto.net/`)

- **Name:** Nullgate
- **Website / GitHub:** `https://github.com/Yashasewi/nullgate`
- **Platform:** Android (`minSdk 26`, targets Android 16)
- **License:** Open Source (Apache-2.0), Free
- **Tags:** `ad-blocker`, `dns-blocker`, `privacy`, `rust`, `vpn`, `tracker-blocker`, `open-source`, `android`
- **Alternatives To:** AdAway, DNSNet, RethinkDNS, Blokada, NetGuard, PersonalDNSFilter
- **Description:**
  > Nullgate is an open-source, on-device Android DNS ad and tracker blocker written in Rust and Kotlin (Jetpack Compose) with zero root required, zero remote VPN servers, and zero telemetry. Unlike single-process VPN blockers that keep UI bitmaps and large rule hash maps resident in RAM, Nullgate isolates its zero-copy `.ngdb` mmap Rust engine in a headless `:vpn` process (`~16.6 MiB` PSS, `0 KB` Graphics RAM on a physical Nothing Phone (2) running Android 16) so closing the UI reclaims 100% of UI memory. Supports encrypted DoH/DoT upstreams (Cloudflare, Quad9, AdGuard, or custom), curated filter lists (OISD Big, HaGeZi, StevenBlack) with parallel sync & configurable update schedule, custom wildcard rules, kernel-level per-app split tunneling, portable `.json` config backup/restore, 1-tap Pause & Activity overrides, and Quick Settings integration.

---

### 5.3 Awesome Lists (`awesome-privacy`, `awesome-android-foss`, `awesome-foss-apps`)

**Markdown bullet (adapt formatting slightly to match each repo's `CONTRIBUTING.md`):**

```markdown
- [Nullgate](https://github.com/Yashasewi/nullgate) - Ultra-low-RAM on-device Android DNS ad & tracker blocker powered by a headless Rust `.ngdb` mmap engine, encrypted DoH/DoT upstreams, and kernel-level per-app split tunneling. (`Apache-2.0`, Android)
```

**PR checklist before opening:**
1. Confirm alphabetical placement under *Android → DNS / Ad Blocking / Network Firewalls*.
2. Confirm repository has a live signed release (`v0.4.0-beta`), Apache-2.0 `LICENSE`, screenshots in `README.md`, and zero trackers.
3. Reference the official signing certificate and `docs/BENCHMARKS.md` if maintainers ask for technical differentiation.

---

### 5.4 `r/fossdroid` Launch Post

**Title:**
```text
[Release] Nullgate v0.4.0-beta — Open-source on-device Android DNS blocker with a headless Rust .ngdb mmap engine (~16.6 MiB :vpn PSS, 0 KB Graphics, DoH/DoT, per-app split tunnel)
```

**Body:**
```markdown
Hi r/fossdroid,

I just published **Nullgate v0.4.0-beta** (Apache-2.0), a clean-room on-device Android DNS ad & tracker blocker written in Rust + Jetpack Compose — no root, no remote VPN server, no analytics/trackers, and no Play Services dependencies.

**Repo & Signed APKs:** https://github.com/Yashasewi/nullgate  
**Latest Release (`v0.4.0-beta`):** https://github.com/Yashasewi/nullgate/releases/tag/v0.4.0-beta

### Why I built it
Most local `VpnService` DNS blockers parse hundreds of thousands of filter rules into heap hash maps inside the same process as the UI, and open a fresh UDP socket + Binder `VpnService.protect()` call per query. Nullgate splits the app into two strictly isolated OS processes:

1. **Headless `:vpn` process (Rust `nullgate-core` + JNI):**
   - Compiles filter lists into a single zero-copy `.ngdb` mmap binary (flat lowercase string arena + 8-byte fingerprinted open-addressing table + 1 MiB cache-line blocked Bloom filter). Native compile takes **~142 ms** on the default OISD Big list (and **174–200 ms** for 428k dual-list rules), reopens in **0.03 ms**, and hot-swaps live via `ArcSwap` without dropping `tun0`.
   - Zero-allocation blocked-packet synthesis (`0.0.0.0`, `NXDOMAIN`, or RFC 2308 `NODATA+SOA`) directly on the stack (`~160 ns/packet`).
   - Built-in encrypted DoH (RFC 8484) and DoT (RFC 7858) via `rustls` + `ring` with pre-warmed TLS 1.3 workers, single-flight coalescing, Doze-safe `CLOCK_BOOTTIME` positive/negative TTL cache, and an 8-socket rotating connected UDP pool (`8` `protect_fd()` Binder calls per 2,000 queries instead of `2,000`).
   - Kernel-level per-app split tunneling (`All except` / `Only selected` with independent saved lists) enforced via `VpnService.Builder` with warm `tun0` rebuilds.

2. **Isolated Jetpack Compose UI process:**
   - When you close the UI, Android can reclaim 100% of UI memory while `:vpn` keeps running silently.
   - Quiet Obsidian dark & Paper Mist light themes, 1-tap `Pause for 15 min`, 1-tap `Allow`/`Block` + Undo in Activity, Settings toggle to pause/resume on-device domain logging + instant clear, parallel filter list sync with live byte progress & configurable cadence (`Daily` / `3 days` / `Weekly` + Wi-Fi-only toggle), full portable `.json` SAF backup & restore (zero query history), Quick Settings tile, and Android Private DNS / captive-portal recovery notices.

### Real-device numbers (Physical Nothing Phone 2, Android 16, R8 Release)
- **Headless `:vpn` memory:** **~16.6 MiB** Total PSS (`16.46 MiB` baseline / `18.41 MiB` with 4 pre-warmed TLS DoH workers, `3.59–4.13 MiB` Native Heap, **0 KB Graphics RAM**) — vs **92.33 MiB** PSS / `60.30 MiB` Native Heap / `4,068 KB` Graphics measured back-to-back on DNSNet (`v1.3.17`) on the same phone.
- **APK size (`v0.4.0-beta`):** **3.45 MiB** (`arm64-v8a`, 16 KiB ELF-aligned for Android 15/16) / **5.71 MiB** (`universal`).
- **100-query stress burst:** **13.92 s** (100/100 ok, 0 leaks over encrypted Cloudflare DoH) vs 26.22 s on DNSNet.
- Full methodology, raw `dumpsys` logs, and caveats (including where unencrypted carrier UDP has lower cold-miss latency than encrypted DoH) are documented in [`docs/BENCHMARKS.md`](https://github.com/Yashasewi/nullgate/blob/main/docs/BENCHMARKS.md).

### Installing & Updates
- **GitHub Releases + Obtainium:** Works directly with Obtainium (`autoApkFilterByArch` picks the `3.45 MiB` `arm64-v8a` APK automatically) — one-click link & signing cert SHA-256 are in the README.
- **IzzyOnDroid / F-Droid:** Fastlane metadata, store graphics, and `dependenciesInfo { includeInApk = false }` are all in place; submission recipes are in `docs/DISTRIBUTION.md`.

Would love feedback on edge cases — especially Wi-Fi ↔ 5G handoffs, captive portals, custom DoH/DoT providers, and per-app split tunneling across different OEM ROMs!
```

---

### 5.5 `Show HN` Launch Post

**Title:**
```text
Show HN: Nullgate – On-device Android DNS blocker with a headless Rust .ngdb mmap engine
```

**URL:** `https://github.com/Yashasewi/nullgate`

**First Comment (Author Context):**
```text
Hi HN,

I built Nullgate (v0.4.0-beta, Apache-2.0), a local, rootless Android DNS blocker designed around a simple question: how small, quiet, and fast can an on-device VpnService DNS filter be if you treat RAM, syscalls, and Binder IPCs as first-class constraints?

The usual Android DNS blocker pattern parses 300k–500k filter rules into heap hash maps inside the same OS process as the UI, retains UI/Skia graphics allocations while running in the background, and creates a new UDP socket + VpnService.protect() Binder IPC for every upstream query.

Nullgate takes a different architecture:

1. Zero-copy `.ngdb` mmap rule database (Rust):
   Filter lists compile natively on-device (~142 ms for OISD Big; 174–200 ms for 428k dual-list rules) into a single flat binary file containing a lowercase string arena, an 8-byte fingerprinted open-addressing hash table, and a 1 MiB cache-line blocked Bloom filter. Reopening the database is an mmap (~0.03 ms on Linux), and live list/override updates hot-swap atomically via ArcSwap without tearing down tun0.

2. Two strictly isolated Android processes (`UI` + headless `:vpn`):
   Compose UI, Room charts, and app icons live in the main process. The Rust JNI engine and tun0 epoll loop run in a separate headless `:vpn` process. Closing the UI lets Android reclaim 100% of UI memory while protection keeps running.

3. Low-syscall packet & upstream transport path:
   - Blocked DNS replies (0.0.0.0/::, NXDOMAIN, or RFC 2308 NODATA+SOA) are synthesized directly into stack buffers (~160 ns/packet in x86_64 benchmarks).
   - Plain UDP upstreams use an 8-socket rotating connected pool (8 protect_fd() JNI/Binder calls per 2,000 queries instead of 2,000; 2.6x–9.4x fewer Linux syscalls under strace), CSPRNG TXIDs via getrandom, and strict (peer, sock, gen, txid, question) verification.
   - Encrypted DoH (RFC 8484) and DoT (RFC 7858) use rustls + ring with pre-warmed TLS 1.3 workers, single-flight in-flight query coalescing, and CLOCK_BOOTTIME Doze-safe positive + RFC 2308 negative TTL caching.
   - Per-app split tunneling is enforced in Android's kernel routing table via VpnService.Builder (warm tun0 rebuild without dropping the mmap DB or DNS cache).

Measured on a physical Nothing Phone (2) (Snapdragon 8+ Gen 1, Android 16, R8 Release APK):
- Headless `:vpn` background memory: ~16.6 MiB Total PSS (16.46 MiB baseline; 18.41 MiB with 4 pre-warmed TLS 1.3 DoH workers), 3.59–4.13 MiB Native Heap, 0 KB Graphics RAM.
- For comparison on the same physical phone (DNSNet v1.3.17 Release): 92.33 MiB Total PSS, 60.30 MiB Native Heap, 4,068 KB Graphics RAM.
- Signed v0.4.0-beta arm64-v8a APK is 3.45 MiB (16 KiB ELF-aligned for Android 15/16) with zero Play Services, analytics, or crash-reporting SDKs.

Honest caveats (also documented in docs/BENCHMARKS.md):
- Android's system netd already caches some repeated lookups before packets reach tun0, so real-world on-phone cache hit rates are lower than synthetic Zipf traces (though negative AAAA/HTTPS and app-direct lookups still benefit).
- Cold misses over encrypted DoH naturally add TLS/remote-edge RTT compared to unencrypted carrier UDP DNS; pre-warmed TLS 1.3 workers eliminate handshake overhead on hot queries, and 100-query mixed bursts finish in 13.92 s (100/100 ok, 0 leaks).

Source, benchmarks, JNI contract, and signed APKs: https://github.com/Yashasewi/nullgate
Happy to answer questions on the .ngdb layout, Android VpnService quirks on Android 16, or Rust/JNI trade-offs!
```

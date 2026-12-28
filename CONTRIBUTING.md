# Contributing to Nullgate

Thanks for considering contributing to **Nullgate**!

## Clean-Room & Licensing Policy

Nullgate is a **clean-room Apache License 2.0** codebase. Please ensure all contributions are your own original work (or permissively licensed and compatible with Apache-2.0) and do not copy GPL/AGPL code from other DNS blockers or VPN apps. By submitting a pull request, you agree your contribution is licensed under [Apache-2.0](LICENSE).

## Core Engineering Principles

1. **Zero `:vpn` bloat:** Keep `NullgateVpnService` (`android:process=":vpn"`) headless, fast, and minimal. UI icons, Compose state, and `PackageManager` scans belong strictly in the UI process.
2. **Zero telemetry:** Never introduce analytics, crash reporting SDKs, tracking endpoints, or hidden network calls.
3. **16 KiB ELF alignment:** Native JNI builds must preserve `-Wl,-z,max-page-size=16384` for Android 15/16 compatibility.
4. **Calm minimal UI:** Follow [docs/DESIGN_SYSTEM.md](docs/DESIGN_SYSTEM.md) — plain human language, WCAG AA contrast, full-row touch/TalkBack semantics, and no unnecessary chrome or idle animations.

## Local Verification Before Opening a PR

```bash
# 1. Rust core & FFI tests
cd rust && cargo test --workspace

# 2. Rebuild Android native libs (if Rust changed)
./scripts/build-native.sh "arm64-v8a x86_64"

# 3. Android unit tests, Compose screenshot verification & Debug APK
cd android && ./gradlew testDebugUnitTest assembleDebug
```

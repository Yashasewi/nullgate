# Security Policy

Nullgate processes on-device DNS traffic and protects user privacy with zero telemetry. We take security issues — especially DNS spoofing, cache poisoning, memory safety in Rust FFI/JNI, VPN routing leaks, and Android permission boundaries — seriously.

## Supported Versions

Nullgate is currently in pre-release alpha (`0.3.x`). Security fixes land on `main` and are included in the next alpha release.

## Reporting a Vulnerability

Please **do not** open a public GitHub issue for suspected security vulnerabilities.

Instead, report vulnerabilities privately using **GitHub Security Advisories** ("Report a vulnerability" in the repository's **Security** tab), including:

1. Affected component (`nullgate-core`, `nullgate-ffi`, `NullgateVpnService`, Android UI, or build tooling).
2. Steps to reproduce, proof-of-concept packet/config, or minimal failing test.
3. Expected vs. observed impact.

We will acknowledge reports within 72 hours and coordinate a fix and disclosure timeline once reproduced.

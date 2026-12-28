# Nullgate Design System (Tim Gabe Level-4 Playbook)

Derived directly from the Tim Gabe design research archive (`/home/yash/Bloody/docs/tim-gabe/`, specifically `00`, `02`, `09`, `10`, `13`, `16`, and `SYNTHESIS.md`).

## 1. Point of View (One Unifying Concept)
**"Quiet Precision — a silent hardware-grade gate between your phone and tracker noise."**
- Nullgate is NOT a flashy "cyber shield" VPN. It feels like a bespoke Dieter Rams / Teenage Engineering / Holdout-grade pocket instrument: obsidian surfaces, hairline strokes, crisp tabular telemetry, zero hype, zero telemetry, zero dark patterns.
- **No AI slop tells:** Never use purple-to-blue gradients, generic glowing shields, fake security scores ("98% Protected!"), gamified streaks/XP/leaderboards, or "government form" multi-step onboarding wizards.

## 2. Color Tokens (Strict Semantic Restraint — Dark-First + Adaptive Light)
Never scatter ad-hoc hex codes or random opacity literals across screens. Every color comes from `NullgateColors`:

### Dark Theme (Default — OLED-Friendly Obsidian)
- `bgCanvas`: `#0B0D10` (deep obsidian, not pure `#000000` harshness)
- `surfaceBase`: `#13171D` (primary cards)
- `surfaceElevated`: `#1A2029` (raised pills, sheets, selected controls)
- `surfaceSubtle`: `#10141A` (recessed chart wells / tracks)
- `hairline`: `#252D38` (1dp subtle borders; crisp instrument separation)
- `textPrimary`: `#F2F5F8`
- `textSecondary`: `#94A0B2`
- `textMuted`: `#647082`
- `gateActive` (Signal Emerald — Gate Armed / Clean): `#22C58B` (`gateActiveContainer`: `#102921`)
- `gateBlocked` (Ember Amber — Blocked Tracker / Caution): `#F59E0B` (`gateBlockedContainer`: `#2B1F0D`)
- `gateCached` (Cool Slate Cyan — Local TTL Cache Hit / Radio Saved): `#38BDF8` (`gateCachedContainer`: `#0F2430`)
- `gateDanger` (Crisp Crimson — Error / Stop / Fault): `#EF4444` (`gateDangerContainer`: `#2D1418`)

### Light Theme (Adaptive Paper-Slate Precision)
- `bgCanvas`: `#F4F6F8`
- `surfaceBase`: `#FFFFFF`
- `surfaceElevated`: `#EDF1F5`
- `surfaceSubtle`: `#E8EDF2`
- `hairline`: `#D7DFE9`
- `textPrimary`: `#0F172A`
- `textSecondary`: `#475569`
- `textMuted`: `#7B8798`
- `gateActive`: `#0F9D6B` (`gateActiveContainer`: `#E5F7F0`)
- `gateBlocked`: `#C97A06` (`gateBlockedContainer`: `#FEF4E2`)
- `gateCached`: `#0284C7` (`gateCachedContainer`: `#E5F4FD`)
- `gateDanger`: `#DC2626` (`gateDangerContainer`: `#FEECEC`)

## 3. Geometry & Typography ("100th-Screen Consistency")
- **Concentric radii:**
  - Hero card / bottom sheet: `24.dp` (`padding = 16.dp`)
  - Standard section card: `16.dp` (`padding = 16.dp`)
  - Inline banner / status callout / tile: `12.dp` (`padding = 12.dp`)
  - Chips / pills / segmented inner item: `10.dp` (or `CircleShape` for status pills)
- **Tabular digits everywhere (`fontFeatureSettings = "tnum"`):** Every counter, latency (`0.4 ms`), percentage (`89.4%`), RAM (`19.8 MB`), countdown timer (`Paused · 14:22`), and rule count (`468,194`) MUST use tabular monospace/tnum figures so live updates never jitter horizontally.
- **Hierarchy:** Bold oversized hero metric (`32sp`–`36sp` tnum) + quiet uppercase tracked eyebrow labels (`11sp`, `0.08em` tracking) + crisp body (`14sp`).

## 4. Signature Element (Rule #2 — Only Nullgate Would Build This)
1. **The Gate Switch + Live Protection Ring (`GateStatusRing`):** A tactile segmented hero control (`Off` · `Armed` · `Paused`) paired with a bespoke `Canvas` precision ring showing the live 3-way split of your traffic (**Blocked** ember · **Cached locally** cyan · **Forwarded** slate) — marrying Nullgate's `0.0.0.0` gate emblem directly with live telemetry.
2. **Instant "Allow / Block" at the Point of Action (Amplitude 13× Placement):** In the Activity log, every domain row shows the exact rule list pill (`OISD`, `HaGeZi`, `StevenBlack`, `Cache`, `Upstream`) and a single tap toggles an instant Allow/Block override with an immediate **Undo** bar — never forcing the user to copy a domain and hunt through a Settings menu.
3. **1-Tap Forgiveness Pause with Ticking Clock:** Pressing `Pause` gives 1-tap `15m` / `1h` / `Until restart` with a live ticking countdown banner (`Gate paused · Resumes in 14:52`) and a 1-tap `Resume now` button.

## 5. Non-Happy-Path Trust Screens (SolCard "15 Status Screens" Discipline)
Every failure/warning state gets first-class craft, plain-English explanation, and a 1-tap recovery action:
1. **Zero-Wall First Launch (Granola Rule):** Opens straight onto the live Home screen with a single dismissible inline trust strip: *"100% local · Zero telemetry · Runs on-device. Tap Arm to start filtering."* — auto-dismisses the instant the gate is armed.
2. **Pre-VPN Permission Disclosure:** Before invoking Android's scary `VpnService.prepare()` system dialog, explain calmly in an inline sheet: *"Android uses a local VPN slot to filter DNS on-device. Zero traffic leaves through any remote VPN server."*
3. **Android Private DNS Conflict Detector:** If system Private DNS (DoT) is enabled, detect it and show an inline warning card explaining why queries bypass the gate + 1-tap **Open Network Settings** deep link.
4. **Battery Optimization / Doze Recovery:** If Android restricts background execution, show a calm inline card explaining why the gate could sleep + 1-tap **Allow Unrestricted** button.
5. **Upstream Outage / Fallback Banner:** If the primary DoH/DoT upstream fails health checks, surface a clear status pill (`Upstream degraded · Retrying` / `Switch preset`) instead of silently hanging internet access.
6. **Zero-Rule / Syncing State:** Show real progress (`Compiling 468,194 rules → mmap…`) and starter 1-tap presets (*Balanced · OISD + HaGeZi*, *Strict*, *Minimal*) when lists are empty.
7. **Privacy Redaction Toggle:** 1-tap eye button in Activity/Analytics blurs domain names for shoulder-surfing/screenshot safety.

## 6. Navigation (5 Clean, Uncluttered Destinations)
Bottom bar with 5 crisp icons & short labels (never shifting positions across screens):
1. **Gate** (`HomeScreen`): Power strip (`Off / Armed / Pause`), live protection ring, 4 key metrics (Blocked, Cache Hit %, Radio Saved, Engine RAM/Latency), 24h Canvas traffic chart, inline trust/status banners, active upstream + profile pill.
2. **Activity** (`ActivityScreen`): Real-time searchable & filterable query log (`All / Blocked / Cached / Allowed`), source list badge, latency µs, qtype (`A`, `AAAA`, `HTTPS`), 1-tap Allow/Block override + Undo snackbar, Privacy blur toggle.
3. **Rules** (`RulesScreen`): Compiled `.ngdb` summary card (`mmap` size, rule count, last sync), toggleable filter lists (OISD, HaGeZi, StevenBlack, Custom URL), 1-tap Sync Now, Custom Allow/Deny rules list, Per-App Bypass (Split Tunnel).
4. **Insights** (`AnalyticsScreen`): Strictly self-referential "Cohort of One" insights (zero guilt/streaks): 24h Blocked/Cached/Allowed breakdown, estimated cellular radio wakeups saved, Top Blocked Domains, Top Triggering Lists horizontal bars, Query Type breakdown (`A`/`AAAA`/`HTTPS`), Latency p50/p95 histogram, 1-tap **Copy Redacted Summary**.
5. **Settings** (`SettingsScreen`): Upstream DNS transport (`DoH`, `DoT`, `UDP`) + curated zero-log presets (Cloudflare, Quad9, Mullvad, AdGuard, Custom), Block Mode (`0.0.0.0 Null IP`, `NXDOMAIN`, `NODATA SOA`) + Block TTL slider (`5s–3600s`), Cache tuning (min/max TTL, negative cache, serve-stale), Theme (`System / Dark / Light`), Config Export/Import JSON, and Redacted Diagnostics copy.

# Nullgate Design System (`v0.3.0-alpha` — Radical Calm Minimalism)

## 1. Point of View
**"Vast silence, one clear focal point per screen, plain human language."**
- Nullgate avoids SaaS card-stacking, sysadmin jargon on consumer screens, ALL-CAPS eyebrows, and middle-dot chains (`A · B · C`).
- Screens breathe on an open canvas with generous vertical spacing (`24–32.dp`) and whisper-thin `0.5.dp` horizontal hairlines. Subtle surface fills are reserved exclusively for interactive pills, inputs, segmented controls, and system warnings.
- **Zero `:vpn` overhead:** pure Jetpack Compose Canvas vector geometry, zero Lottie, zero bitmaps/sprites, zero GPU `RenderEffect` blur shaders, and zero 60fps idle animations.

---

## 2. Typography — DM Sans (`tnum`)
- Embedded OFL **DM Sans** (`dm_sans_regular`, `dm_sans_medium`, `dm_sans_semibold`, `dm_sans_bold`).
- Conversational **sentence case** everywhere (`Blocked today`, `Encrypted DNS`, `Today's summary`, `Copy summary`, `App exceptions`, `Advanced`).
- 5-step non-fractional type scale (`40 / 28 / 18 / 15 / 13 / 12 sp`) and tabular figures (`fontFeatureSettings = "tnum"`) on every numeric metric, timer (`14:48`), percentage (`86%`), and count (`4,962`) so live updates never shift horizontally.

---

## 3. WCAG AA Color Tokens (`NullgateTheme.kt`)

### Quiet Obsidian (Dark)
| Token | Hex | Usage |
|---|---|---|
| `canvas` | `#121218` | Open screen & bottom-bar canvas |
| `surfaceSubtle` | `#1A1A24` | Search input, segmented tracks, borderless steppers, quiet pills |
| `surfaceElevated` | `#232331` | Snackbars, active inline actions, disclosure modal |
| `segmentActive` | `#2B2B3B` | Borderless active segment pill in `CalmSegmentedControl` |
| `divider` | `#282836` | `0.5.dp` horizontal hairlines |
| `controlOutline` | `#686882` | Unselected radio rings & OFF switch borders (`>= 3.5:1`) |
| `textPrimary` | `#F5F5F8` | Headings, domains, active labels |
| `textSecondary` | `#A8A8BE` | Subtitles, section titles, quiet routine `Block` actions |
| `textMuted` | `#8B8BA2` | Quiet captions & placeholders (`>= 4.8:1` WCAG AA) |
| `chartMuted` | `#5F5F7A` | Allowed traffic bars, legend dot, and routine Activity dots |

### Paper Mist (Light)
| Token | Hex | Usage |
|---|---|---|
| `canvas` | `#FAFAFC` | Open screen & bottom-bar canvas |
| `surfaceSubtle` | `#F1F1F6` | Inputs, segmented tracks, borderless steppers, quiet pills |
| `surfaceElevated` | `#E8E8F0` | Pressed / elevated neutral surfaces |
| `segmentActive` | `#FFFFFF` | Active segment pill in `CalmSegmentedControl` (`0.5.dp` hairline) |
| `divider` | `#DDDDE8` | `0.5.dp` horizontal hairlines |
| `controlOutline` | `#7A7A90` | Unselected radio rings & OFF switch borders (`>= 4.0:1`) |
| `textPrimary` | `#14141B` | Primary ink |
| `textSecondary` | `#4B4B5E` | Secondary ink, quiet routine `Block` actions |
| `textMuted` | `#646478` | Quiet captions (`>= 5.1:1` WCAG AA) |
| `chartMuted` | `#8D8DA6` | Allowed traffic bars, legend dot, and routine Activity dots |

### Unified Semantic Accents (One Signal at a Time)
| Semantic Role | Dark | Light | Where Used |
|---|---|---|---|
| **Protected / Active / Allow** (Emerald) | `#2AE0B0` | `#077D5E` | Armed Shield Power Dial, `Protected` state, ON switches, `Allow` actions, custom allow dots |
| **Blocked / Off** (Coral) | `#E85C68` | `#C5303F` | Blocked activity dot, destructive `Clear`/`Remove` actions, 24h Blocked bars & hero total, `Not protected` |
| **Action CTA** (Violet) | `#6E56CF` | `#5B43C7` | Primary CTA only when user must act (`Turn on protection`, `Resume protection`, `Allow VPN`, `Apply backup` when populated, `Open network settings` on conflict) |
| **Paused / Alert** (Amber) | `#F0AA4A` | `#9A5A00` | Paused dial & countdown (`14:48`), Android Private DNS / battery warning notices |

---

## 4. Navigation & Screen Architecture
**4 calm bottom tabs** (`Home`, `Activity`, `Lists`, `Settings`) with thin stroke icons and monochrome active contrast on the open canvas, plus dedicated **1-tap `Today's summary`** and **`Apps`** secondary screens (both `BackHandler` supported):

1. **Home:** Whisper-quiet `Ø Nullgate` top bar, centered 144 dp **Shield Power Dial** (power-ring arc + 12 o'clock stem + `Ø` shield emblem, `Role.Switch` semantics, soft static radial glow), honest 1-tap `Pause for 15 min` (`48.dp`), single `0.5.dp` hairline above `4,962 Blocked today` / `86% Answered locally` and `View today's summary >`.
   - **Paused:** Live `14:48` inside the amber dial (or minimal `||` bars when paused indefinitely), concise subtitle (`Resumes automatically` / `Until your phone restarts`), `Resume protection`, plus `1 hour` / `Until restart` / `Turn off` quick links. When Android Private DNS conflicts, `Open network settings` becomes the primary CTA inside a single calm amber notice.
2. **Activity:** Unified `CalmTabHeader` `(24.dp, 18.dp)` + Clear/Blur toggles, `Search domains` input, and 3 borderless filter pills (`All`, `Blocked`, `Allowed`) — all hidden when no activity exists yet, leaving a vertically centered empty state (plus a 1-tap `Clear filters` action on filtered-empty). Open hairline-divided rows use `chartMuted` dots and quiet `textSecondary` `Block` actions for routine allowed lookups so blocked rows (`coral` dot + `emerald` `Allow`) stand out cleanly, with inline `×count` and tap-to-expand details (full domain, QTYPE, timestamp, latency).
3. **Lists:** Unified `CalmTabHeader` + active domain count + quiet `40.dp` circular refresh button, pull-to-refresh, borderless `2.5.dp` live sync progress strip (truthful concurrent/sequential progress and `Downloading` vs `Waiting` row states), uniform-rhythm `Your lists` rows (tap row to expand host + `Remove list`, dedicated `48.dp` `CalmSwitch`, `Add URL` form), deduplicated `Suggested lists` with full-row clickability, and collapsible `Custom rules` with inline `Block | Allow` segmented toggle + `Add rule` button and wildcard (`*.`) support.
4. **Today's summary:** Pinned `CalmSubscreenTopBar` (`48.dp` back chevron + `Copy summary`), open Coral hero stat with two dot-free breakdown lines, open-canvas 24-hour sparkline (`100%` peak hairline, `50%` guide, `0%` baseline, honest empty state when zero lookups exist), and tappable top 5 blocked domains.
5. **Settings:** Unified `CalmTabHeader` with top/bottom scroll fade scrims, 4 hairline-divided `Encrypted DNS` radio rows (`Cloudflare`, `Quad9`, `AdGuard`, `Custom` with auto-detecting DoH/DoT form + `Save server`), borderless-dark `Appearance` segmented control (`System | Dark | Light`), `Protection` (`Device cache`, `Record activity log`, `Start on boot`, `App exceptions`), and collapsed `Advanced` housing power controls (borderless `CalmStepper` TTL capsules, plain-English `Block response`, `Check a domain`, split `Backup` with `Save backup`/`Restore file` pills + hairline `Copy JSON`/`Paste JSON` rows + input-gated `Apply backup`, and `Diagnostics` with quiet `Copy redacted diagnostics` + single-fact rows).
6. **App exceptions (Per-App Split Tunnel):** Pinned `CalmSubscreenTopBar` (`< App exceptions` + live count subtitle), `Search apps` input, `All except | Only selected` segmented control (separate persisted package sets), calm empty-allowlist notice when `Only selected` has zero selections, `Show system apps` toggle (filtered to `Manifest.permission.INTERNET` services), quiet single-line app rows surfacing only exceptions (`Bypassed`, `Protected` in `Only selected`, or `System` while keeping full TalkBack `stateDescription`), UI-only `LruCache(64)` app icons, `.imePadding()`, bottom fade scrim, and Android `BackHandler`.

---

## 5. Accessibility & Ergonomics
- All interactive controls meet `>= 48.dp` minimum touch bounds.
- Every toggle row uses full-row `Modifier.toggleable(role = Role.Switch)` so TalkBack announces label, subtitle, and state as one unit; radio rows use `Modifier.selectable(role = Role.RadioButton)`; tabs/segments expose `selected` semantics; steppers expose explicit `Decrease …` / `Increase …` content descriptions.
- System `BackHandler` closes `Today's summary`, `Apps`, and the Pre-VPN disclosure modal cleanly; modal interior taps never leak through to the backdrop scrim.

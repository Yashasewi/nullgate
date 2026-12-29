# Nullgate Design System (`v0.3.0-alpha` — Radical Calm Minimalism)

## 1. Point of View
**"Vast silence, one clear focal point per screen, plain human language."**
- Nullgate avoids SaaS card-stacking, sysadmin jargon on consumer screens, ALL-CAPS eyebrows, and middle-dot chains (`A · B · C`).
- Screens breathe on an open canvas with generous vertical spacing (`24–32.dp`) and whisper-thin `0.5.dp` horizontal hairlines. Subtle surface fills are reserved exclusively for interactive pills, inputs, segmented controls, and system warnings.
- **Zero `:vpn` overhead:** pure Jetpack Compose Canvas vector geometry, zero Lottie, zero bitmaps/sprites, zero GPU `RenderEffect` blur shaders, and zero 60fps idle animations.

---

## 2. Typography — DM Sans (`tnum`)
- Embedded OFL **DM Sans** (`dm_sans_regular`, `dm_sans_medium`, `dm_sans_semibold`, `dm_sans_bold`).
- Conversational **sentence case** everywhere (`Blocked today`, `Answered locally`, `Protection level`, `Filter lists`, `DNS provider`, `Advanced`).
- Tabular figures (`fontFeatureSettings = "tnum"`) on every numeric metric, timer (`14:48`), percentage (`86%`), and count (`4,962`) so live updates never shift horizontally.

---

## 3. WCAG AA Color Tokens (`NullgateTheme.kt`)

### Quiet Obsidian (Dark)
| Token | Hex | Usage |
|---|---|---|
| `canvas` | `#121218` | Open screen & bottom-bar canvas |
| `surfaceSubtle` | `#1A1A24` | Search input, segmented tracks, quiet pills |
| `surfaceElevated` | `#232331` | Active segment, snackbars, disclosure modal |
| `divider` | `#282836` | `0.5.dp` horizontal hairlines |
| `controlOutline` | `#686882` | Unselected radio rings & OFF switch borders (`>= 3.5:1`) |
| `textPrimary` | `#F5F5F8` | Headings, domains, active labels |
| `textSecondary` | `#A8A8BE` | Subtitles, section titles |
| `textMuted` | `#8B8BA2` | Quiet captions & placeholders (`>= 4.8:1` WCAG AA) |
| `chartMuted` | `#4F4F66` | Allowed traffic bars & legend dot |

### Paper Mist (Light)
| Token | Hex | Usage |
|---|---|---|
| `canvas` | `#FAFAFC` | Open screen & bottom-bar canvas |
| `surfaceSubtle` | `#F1F1F6` | Inputs, segmented tracks, quiet pills |
| `surfaceElevated` | `#E8E8F0` | Pressed / elevated neutral surfaces |
| `divider` | `#DDDDE8` | `0.5.dp` horizontal hairlines |
| `controlOutline` | `#7A7A90` | Unselected radio rings & OFF switch borders (`>= 4.0:1`) |
| `textPrimary` | `#14141B` | Primary ink |
| `textSecondary` | `#4B4B5E` | Secondary ink |
| `textMuted` | `#646478` | Quiet captions (`>= 5.1:1` WCAG AA) |
| `chartMuted` | `#C2C2D4` | Allowed traffic bars & legend dot |

### Unified Semantic Accents (One Signal at a Time)
| Semantic Role | Dark | Light | Where Used |
|---|---|---|---|
| **Protected / Active / Allow** (Emerald) | `#2AE0B0` | `#077D5E` | Armed Shield Power Dial, `Protected` state, ON switches, `Allow` actions |
| **Blocked / Off** (Coral) | `#E85C68` | `#C5303F` | Blocked activity dot, `Block` actions, 24h Blocked bars & hero total, `Not protected` |
| **Action CTA** (Violet) | `#6E56CF` | `#5B43C7` | Primary CTA only when user must act (`Turn on protection`, `Resume protection`, `Open network settings` on conflict) |
| **Paused / Alert** (Amber) | `#F0AA4A` | `#9A5A00` | Paused dial & countdown (`14:48`), Android Private DNS warning notice |

---

## 4. Navigation & Screen Architecture
**4 calm bottom tabs** (`Home`, `Activity`, `Lists`, `Settings`) with thin stroke icons and monochrome active contrast on the open canvas, plus dedicated **1-tap `Today's summary`** and **`Apps`** secondary screens (both `BackHandler` supported):

1. **Home:** Whisper-quiet `Ø Nullgate` top bar, centered 144 dp **Shield Power Dial** (power-ring arc + 12 o'clock stem + `Ø` shield emblem, `Role.Switch` semantics, soft static radial glow), honest 1-tap `Pause for 15 min` (`48.dp`), single `0.5.dp` hairline above `4,962 Blocked today` / `86% Answered locally` and `View today's summary >`.
   - **Paused:** Live `14:48` inside the amber dial (or minimal `||` bars when paused indefinitely), concise subtitle (`Resumes automatically` / `Until your phone restarts`), `Resume protection`, plus `1 hour` / `Until restart` / `Turn off` quick links. When Android Private DNS conflicts, `Open network settings` becomes the primary CTA inside a single calm amber notice.
2. **Activity:** Plain heading + `48.dp` Blur eye toggle, `Search domains` input, 3 filter pills (`All`, `Blocked`, `Allowed` with no counts), open hairline-divided rows (status dot, domain + plain-English reason, borderless `Allow`/`Block` text button + Undo snackbar) gliding under a gentle bottom canvas fade.
3. **Lists:** Plain heading + `219,794 domains active` + quiet `40.dp` circular refresh button (matching Activity's blur toggle), pull-to-refresh, borderless `2.5.dp` live sync progress strip (and calm centered initial-download view on fresh installs), full-row `toggleable` `Your lists` with sleek `44×26.dp` pure-Compose `CalmSwitch`es + `Add URL`, curated `Suggested lists` with borderless category pills and 1-tap text `Add`/`Added` actions (zero pre-built lists bundled in APK), and collapsible `Custom rules` with wildcard (`*.`) support.
4. **Today's summary:** Optically aligned `48.dp` back chevron + `Copy`, open `4,962` Coral hero stat (`Blocked today` + local battery-saving summary), open-canvas 24-hour sparkline (`Coral` Blocked + `Slate` Allowed), and top 5 blocked domains.
5. **Settings:** 4 hairline-divided `DNS provider` radio rows (`Cloudflare`, `Quad9`, `AdGuard`, `Custom` with inline auto-detecting DoH/DoT form), `Appearance` (`System | Dark | Light`), `Protection` (`Device cache` + `App exceptions` entry row with live plain-English summary and forward chevron), and collapsed `Advanced` housing power controls (`Prevent encrypted DNS bypass`, block response mode, TTL steppers, `Start on boot`, `Check a domain`, Export / real inline Import JSON, redacted diagnostics, engine RSS, and dynamic app version from `PackageManager`).
6. **Apps (Per-App Split Tunnel):** Pinned `< Apps` header with live exception count + full-bar `Search apps` input, `All except | Only selected` segmented control (with separate persisted package sets so switching modes never inverts choices), calm empty-allowlist notice when `Only selected` has zero selections, `Show system apps` toggle (filtered to `Manifest.permission.INTERNET` services), snapshot-sorted active exceptions surfaced first, neutral `Not selected` vs amber `Bypassed` status subtitles, UI-only `LruCache(64)` app icons, `.imePadding()`, bottom fade scrim, and Android `BackHandler` clearing search on close.

---

## 5. Accessibility & Ergonomics
- All interactive controls meet `>= 48.dp` minimum touch bounds.
- Every toggle row uses full-row `Modifier.toggleable(role = Role.Switch)` so TalkBack announces label, subtitle, and state as one unit; radio rows use `Modifier.selectable(role = Role.RadioButton)`; tabs/segments expose `selected` semantics; steppers expose explicit `Decrease …` / `Increase …` content descriptions.
- System `BackHandler` closes `Today's summary`, `Apps`, and the Pre-VPN disclosure modal cleanly; modal interior taps never leak through to the backdrop scrim.

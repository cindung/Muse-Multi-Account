# Design System — Muse Multi-Account Android

Documented from the Jetpack Compose Material 3 implementation in `app/src/main/java/com/masdien/musemulti/android/ui/`.

## 1. Visual World & Mode

- **Platform:** Native Android (`minSdk = 26`, `targetSdk = 35`) using Jetpack Compose + Material 3.
- **Mode:** **Operate** — focused operational precision, tonal hierarchy without decorative noise, strict `48×48 dp` minimum touch targets, `sp` typography, and native Android edge-to-edge WindowInsets (`enableEdgeToEdge()`) + IME resize support.
- **Anti-Slop Guarantees:**
  - Zero decorative gradients, glows, blurred glass panels, or drop-shadow halos.
  - Zero stacked card templates or kicker/eyebrow labels above headings.
  - Material Rounded icons exclusively in navigation/chrome (`Icons.Rounded.*` / `Icons.AutoMirrored.Rounded.*`); Unicode emoji restricted strictly to user/team Slack reactions.

## 2. Color Tokens (`ui/theme/Color.kt`)

### Dark Scheme (First-Class)
- `background`: `#0E1117` · `onBackground`: `#EDF1F8`
- `surface`: `#141922` · `surfaceContainerLow`: `#121720` · `surfaceContainer`: `#161C26` · `surfaceContainerHigh`: `#1E2634`
- `primary`: `#6C8CFF` · `onPrimary`: `#0A1636` · `primaryContainer`: `#1F3264`
- `secondary`: `#2BB3A3` · `tertiary`: `#E8A33D`
- `outline`: `#313B4E` · `outlineVariant`: `#232B3A` · `error`: `#FF6B6B`

### Light Scheme
- `background`: `#F6F8FC` · `onBackground`: `#131823`
- `surface`: `#FFFFFF` · `surfaceContainerLow`: `#F2F5FA` · `surfaceContainer`: `#ECF0F7` · `surfaceContainerHigh`: `#E5EAF3`
- `primary`: `#2F5BFF` · `onPrimary`: `#FFFFFF` · `primaryContainer`: `#DDE5FF`
- `secondary`: `#0F8B7C` · `tertiary`: `#B56E0C`
- `outline`: `#C2CCDE` · `outlineVariant`: `#DCE2EE` · `error`: `#BA1A1A`

### Semantic Status & Avatar Palette
- `SemanticSuccess`: `#2EAD65` (Socket Mode `Live`, healthy session)
- `SemanticWarning`: `#E59A2B` (reconnecting / standby)
- Account Avatar Swatches (`MuseConstants.AVATAR_COLORS`): `#6C8CFF`, `#2BB3A3`, `#E8A33D`, `#E05D7A`, `#9B7BFF`
- Team Member Role Badges (`MuseConstants.PARTICIPANTS`): Owner `#4F8BFF`, Muse (Manager) `#7C6CFF`, Aksara `#38BDF8`, Citra `#F472B6`, Kirana `#FB923C`, Gita `#34D399`, Tara `#FBBF24`, Anindya `#A78BFA`, Navya `#F87171`.

## 3. Typography (`ui/theme/Type.kt`)

Material 3 `FontFamily.SansSerif` hierarchy in `sp` units:
- `titleLarge`: `20.sp`, SemiBold (`26.sp` line height)
- `titleMedium`: `16.sp`, SemiBold (`22.sp`)
- `titleSmall`: `14.sp`, Medium (`20.sp`)
- `bodyLarge`: `15.sp` · `bodyMedium`: `14.sp` · `bodySmall`: `12.sp`
- `labelLarge`: `14.sp` · `labelMedium`: `12.sp` · `labelSmall`: `11.sp`

## 4. Navigation & Responsive Architecture (`ui/MuseApp.kt`)

- **Compact (< 840 dp):** Bottom `NavigationBar` (`Diskusi`, `Muse`, `Akun`, `Setelan`) with dynamic badges for unread Slack messages and account count.
- **Expanded / Tablet (>= 840 dp):** Left `NavigationRail` keeping content pane unobstructed.

## 5. Key Screens

1. **Diskusi (`DiscussionScreen.kt`):**
   - `TopAppBar` with `#channel` dropdown, Socket Mode pill (`Live` / `Sync` / `Offline`), inline search, refresh, and connection `ModalBottomSheet`.
   - Focused onboarding with 1-tap `Salin Manifest JSON`, `api.slack.com` link, `EncryptedSharedPreferences` token entry.
   - Chronological feed where tapping any parsed AI avatar/role badge jumps directly into that AI's isolated `Muse` WebView session; `FilterChip` reaction toggles; `ModalBottomSheet` thread viewer + live reply; sticky `imePadding()` composer with `Tag [Owner]` chip.
2. **Muse (`MuseWorkspaceScreen.kt`):**
   - Quick horizontal account `FilterChip` switcher + reload & external-browser actions.
   - Multi-Profile isolated `AndroidView(WebView)` per slot (`WebViewCompat.setProfile("muse_$slotId")`), HTTPS-only allowlist, popup OAuth dialog, `BackHandler` history navigation, isolated error recovery banner.
3. **Akun (`AccountsScreen.kt`):**
   - Typographic summary strip (`Total Akun`, `Kategori`, `Slot Kosong`), horizontal category chips, expandable chevron detail rows (default hidden), single primary `+` FAB, and confirmation dialog warning before removing isolated session profiles.
4. **Setelan (`SettingsScreen.kt`):**
   - Theme switcher (`Gelap` / `Terang` / `Sistem`), SAF JSON configuration backup/restore (`muse-config-backup-v1` compatible with Windows Desktop), and local encryption & safety summary.

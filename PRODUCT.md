# Muse Multi-Account Android

<!-- impeccable:product-schema 1 -->

## Platform

android

## Stack

Native Kotlin + Jetpack Compose (Material 3) + AndroidX WebKit Multi-Profile (`WebViewCompat.setProfile`) + OkHttp (Slack Web API & Socket Mode) + EncryptedSharedPreferences

## Users

Owner and mobile operators managing a 9-role team workflow (Owner + Muse Manager + 7 specialized AI Muse roles) directly from an Android phone or tablet while away from Windows Desktop.

## Product Purpose

Deliver fast, one-handed coordination between the team's live Slack Realtime workspace (`Socket Mode`) and up to 10 isolated persistent Muse.ai browser sessions on Android, maintaining 100% configuration compatibility with the Windows Desktop app (`muse-config-backup.json`).

## Positioning

Unlike standard mobile browsers or generic multi-space wrappers, Muse Multi-Account Android combines dedicated Multi-Profile WebView session isolation per slot (`acc-01..acc-10`), role-tagged Slack Realtime thread triage, and cross-device JSON configuration portability in a single Material 3 app.

## Operating Context

- **Primary mobile flow:** Owner monitors AI updates in Slack Realtime (`#all-muse-playgroud`), toggles emoji confirmations, replies inside threads, and taps an AI member's badge/name to jump directly to that isolated Muse.ai session.
- **Secondary flow:** Manage up to 10 accounts, roles/notes, nested categories, and import/export configuration backups (excluding sessions and tokens) seamlessly between Windows Desktop and Android.

## Capabilities and Constraints

- Up to 10 isolated account slots (`acc-01`..`acc-10`), each backed by a separate `WebViewCompat` profile (`muse_acc-01..muse_acc-10`) when supported by Android System WebView.
- Strict Muse.ai safety policy: no DOM scraping, no injected automation, no auto-prompting, no cookie/token extraction, and HTTPS-only navigation allowlist (`muse.ai` + verified OAuth hosts).
- Slack App-Level (`xapp-`) and Bot (`xoxb-`) tokens encrypted locally via Android Keystore AES-256-GCM (`EncryptedSharedPreferences`) and excluded from exported JSON backups.
- Cross-device configuration backup schema (`muse-multi-account-config-backup`, `schemaVersion: 1`, max 256 KB).

## Accessibility & Inclusion

- Material 3 dynamic/tonal light and dark themes (first-class dark mode, never inverted).
- All interactive controls >= 48x48 dp touch target with >= 8 dp spacing.
- System-respecting `sp` typography verified up to 1.3x font scale; full predictive back gesture and edge-to-edge WindowInsets + IME keyboard support.

# Muse Multi-Account Android

Aplikasi native Android (Kotlin + Jetpack Compose Material 3) untuk mengelola hingga **10 akun Muse.ai** secara terisolasi dan berkoordinasi dengan tim AI melalui **Slack Realtime (Socket Mode)** — kompatibel backup konfigurasi JSON (`muse-config-backup`) dengan aplikasi Windows Desktop.

> Repository ini **terpisah** dari repository Windows Desktop (`muse-multi-account-windows`).

## Fitur Utama

- **Ruang Diskusi Slack Realtime (Socket Mode):** WebSocket push `< 1 detik`, pemilih channel, pencarian, balasan dalam **Thread**, toggle reaksi emoji, dan parsing otomatis identitas `[Nama · Role]` (ketuk avatar AI untuk langsung membuka sesi Muse-nya).
- **Multi-Akun Muse.ai Terisolasi (`acc-01`..`acc-10`):** Memakai `androidx.webkit` `WebViewCompat.setProfile("muse_$slotId")` untuk memisahkan cookies & localStorage per slot (pada Android System WebView yang mendukung Multi-Profile), pembatasan navigasi HTTPS-only, popup OAuth aman, tanpa injeksi/scraping DOM.
- **Manajemen Akun & Kategori:** Role/catatan, warna avatar, keanggotaan kategori, detail expand/collapse per akun.
- **Backup & Restore Konfigurasi JSON:** Impor/ekspor via Android SAF — 100% kompatibel dengan file backup dari Windows Desktop, terpisah dari sesi login & token terenkripsi.
- **Keamanan Token Lokal:** App-Level Token (`xapp-`) dan Bot Token (`xoxb-`) dienkripsi di perangkat dengan `EncryptedSharedPreferences` (Android Keystore AES-256-GCM).

## Build Lokal

Prasyarat: **JDK 21** dan **Android SDK 35** (`platforms;android-35`, `build-tools;35.0.0`).

```powershell
# Jalankan unit test
.\gradlew.bat testDebugUnitTest

# Build APK debug
.\gradlew.bat assembleDebug
```

Output APK debug: `app/build/outputs/apk/debug/app-debug.apk`.

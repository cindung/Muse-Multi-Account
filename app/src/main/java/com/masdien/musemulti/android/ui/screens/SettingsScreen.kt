package com.masdien.musemulti.android.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.masdien.musemulti.android.BuildConfig
import com.masdien.musemulti.android.MainActivity
import com.masdien.musemulti.android.MuseUiState
import com.masdien.musemulti.android.MuseViewModel
import com.masdien.musemulti.android.data.AppUpdateManager
import com.masdien.musemulti.android.data.AppUpdateState
import com.masdien.musemulti.android.data.BackupParseResult
import com.masdien.musemulti.android.data.DiscussionNotifyWorker
import com.masdien.musemulti.android.data.MuseConstants
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    vm: MuseViewModel,
    state: MuseUiState,
) {
    val context = LocalContext.current
    var pendingImportJson by remember { mutableStateOf<String?>(null) }
    var pendingImportSummary by remember { mutableStateOf<BackupParseResult.Success?>(null) }
    var backupFeedback by remember { mutableStateOf("") }
    var installPermissionNotice by remember { mutableStateOf(false) }
    var showSnippetsSheet by rememberSaveable { mutableStateOf(false) }

    val notificationPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            vm.setDiscussionNotificationsEnabled(true)
        } else {
            vm.showMessage("Izin notifikasi ditolak sistem; notifikasi Ruang Diskusi tetap OFF.")
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val payload = vm.exportConfigBackup()
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(payload.toByteArray(Charsets.UTF_8))
            }
        }.onSuccess {
            backupFeedback = "Backup konfigurasi berhasil diekspor."
        }.onFailure { err ->
            backupFeedback = err.message ?: "Gagal mengekspor konfigurasi."
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val rawText = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val maxBytes = MuseConstants.MAX_CONFIG_BACKUP_BYTES
                val buffer = ByteArray(8192)
                val out = java.io.ByteArrayOutputStream()
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    if (out.size() + read > maxBytes) {
                        backupFeedback = "Ukuran file backup melebihi 256 KB."
                        return@rememberLauncherForActivityResult
                    }
                    out.write(buffer, 0, read)
                }
                String(out.toByteArray(), Charsets.UTF_8)
            }
        }.getOrNull() ?: return@rememberLauncherForActivityResult

        when (val parsed = vm.parseConfigBackup(rawText)) {
            is BackupParseResult.Success -> {
                pendingImportJson = rawText
                pendingImportSummary = parsed
            }
            is BackupParseResult.Failure -> {
                backupFeedback = parsed.error
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                title = { Text("Pengaturan", style = MaterialTheme.typography.titleMedium) },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // 1. Tampilan
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Tampilan Aplikasi", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "Pilih tema tampilan aplikasi. Mode Sistem membuat aplikasi & halaman Muse.ai mengikuti tema Gelap/Terang HP Anda.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("dark" to "Gelap", "light" to "Terang", "system" to "Sistem").forEach { (key, label) ->
                        FilterChip(
                            selected = state.config.theme == key,
                            onClick = { vm.setTheme(key) },
                            label = { Text(label) },
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // 2. Backup Konfigurasi (Kompatibel Windows Desktop)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Backup Konfigurasi (Terpisah dari Sesi)", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "Ekspor & impor daftar akun, role/catatan, warna, kategori, dan preferensi tampilan dalam format JSON yang kompatibel 100% dengan aplikasi Windows Desktop. Sesi login dan kredensial Google Drive tidak ikut diekspor.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                            exportLauncher.launch("muse-config-backup-$dateStr.json")
                        },
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text("Ekspor JSON")
                    }
                    Button(
                        onClick = { importLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text("Impor JSON")
                    }
                }
                if (backupFeedback.isNotEmpty()) {
                    Text(
                        text = backupFeedback,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // 2b. Sinkronisasi Konfigurasi via Google Drive
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Sinkronisasi Konfigurasi via Google Drive", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "Simpan atau tarik daftar akun, kategori, urutan, dan prompt cepat lewat file ${MuseConstants.CONFIG_SYNC_FILENAME} di Google Drive Anda (tanpa sesi login/cookies).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { vm.uploadConfigToDrive() },
                        enabled = state.driveConfig.connected && !state.driveSyncBusy,
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text("Simpan ke Drive")
                    }
                    Button(
                        onClick = { vm.fetchConfigFromDriveForPreview() },
                        enabled = state.driveConfig.connected && !state.driveSyncBusy,
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text("Tarik dari Drive")
                    }
                }
                if (!state.driveConfig.connected) {
                    Text(
                        text = "Hubungkan Google Drive di tab Diskusi terlebih dahulu untuk memakai sinkronisasi awan.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else if (state.driveSyncBusy) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text("Menghubungi Google Drive…", style = MaterialTheme.typography.bodySmall)
                    }
                }
                if (state.driveSyncFeedback.isNotEmpty()) {
                    Text(
                        text = state.driveSyncFeedback,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // 2c. Perpustakaan Prompt Cepat
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Perpustakaan Prompt Cepat (Snippet)", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "Simpan template perintah agar mudah disalin saat chat di Muse.ai atau dikirim ke Ruang Diskusi.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = { showSnippetsSheet = true },
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                ) {
                    Text("Kelola Prompt Cepat (${state.config.snippets.size} template)")
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // 2d. Notifikasi, Otomasi & Keamanan (Default OFF)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Notifikasi, Otomasi & Kunci Aplikasi", style = MaterialTheme.typography.titleSmall)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Auto Approve Muse.ai", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "Otomatis menyetujui tombol Allow / Always Allow di chat Muse.ai (default OFF). Tidak berjalan di halaman login, CAPTCHA, atau dialog hapus.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.config.autoApproveEnabled,
                        onCheckedChange = { enable -> vm.setAutoApproveEnabled(enable) },
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Notifikasi Ruang Diskusi", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "Cek pesan baru di BRIDGE.json secara berkala di latar belakang (default OFF).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.config.discussionNotificationsEnabled,
                        onCheckedChange = { enable ->
                            if (!enable) {
                                vm.setDiscussionNotificationsEnabled(false)
                            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                !DiscussionNotifyWorker.hasNotificationPermission(context)
                            ) {
                                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                vm.setDiscussionNotificationsEnabled(true)
                            }
                        },
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Kunci Sidik Jari / PIN HP", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "Minta sidik jari atau kunci layar HP saat aplikasi dibuka (default OFF).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.config.appLockEnabled,
                        onCheckedChange = { enable ->
                            if (!enable) {
                                vm.setAppLockEnabled(false)
                            } else {
                                val act = context as? FragmentActivity
                                if (act != null && !MainActivity.canAuthenticateDevice(act)) {
                                    vm.showMessage("Aktifkan sidik jari / PIN layar HP di Setelan Android terlebih dahulu.")
                                } else {
                                    vm.setAppLockEnabled(true)
                                }
                            }
                        },
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // 3. Pembaruan Aplikasi (GitHub Releases)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Pembaruan Aplikasi", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = "Versi terpasang: v${BuildConfig.VERSION_NAME} • Sumber: github.com/${AppUpdateManager.GITHUB_REPO}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                when (val upd = state.updateState) {
                    is AppUpdateState.Idle -> {
                        OutlinedButton(
                            onClick = { vm.checkForUpdates(force = true) },
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text("Periksa Update")
                        }
                    }
                    is AppUpdateState.Checking -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(
                                text = "Memeriksa pembaruan di GitHub…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    is AppUpdateState.UpToDate -> {
                        Text(
                            text = "Aplikasi sudah memakai versi terbaru (v${upd.currentVersion}).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        OutlinedButton(
                            onClick = { vm.checkForUpdates(force = true) },
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text("Periksa Lagi")
                        }
                    }
                    is AppUpdateState.Available -> {
                        Text(
                            text = "Versi baru tersedia: ${upd.info.tag}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (upd.info.releaseNotes.isNotBlank()) {
                            Text(
                                text = upd.info.releaseNotes,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (upd.info.apkDownloadUrl != null) {
                            Button(
                                onClick = { vm.downloadPendingUpdate() },
                                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                            ) {
                                Text("Unduh di Latar Belakang")
                            }
                        } else {
                            Button(
                                onClick = {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(upd.info.htmlUrl)))
                                },
                                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                            ) {
                                Text("Buka Halaman Rilis")
                            }
                        }
                    }
                    is AppUpdateState.Downloading -> {
                        LinearProgressIndicator(
                            progress = { (upd.progressPct / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(
                            text = "Mengunduh ${upd.info.tag} (${upd.progressPct}%)… Anda tetap bisa memakai Muse sambil menunggu.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    is AppUpdateState.ReadyToInstall -> {
                        Text(
                            text = "Unduhan ${upd.info.tag} selesai. Semua akun & sesi login tetap aman.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        if (installPermissionNotice) {
                            Text(
                                text = "Aktifkan izin 'Instal aplikasi tidak dikenal' untuk Muse Multi-Account, lalu ketuk Pasang Update lagi.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        Button(
                            onClick = {
                                if (context.packageManager.canRequestPackageInstalls()) {
                                    installPermissionNotice = false
                                    runCatching {
                                        context.startActivity(
                                            AppUpdateManager.buildInstallIntent(context, File(upd.apkPath)),
                                        )
                                    }.onFailure { err ->
                                        vm.showMessage(err.message ?: "Gagal membuka installer Android.")
                                    }
                                } else {
                                    installPermissionNotice = true
                                    runCatching {
                                        context.startActivity(
                                            Intent(
                                                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                                Uri.parse("package:${context.packageName}"),
                                            ),
                                        )
                                    }.onFailure { err ->
                                        vm.showMessage(err.message ?: "Buka Setelan HP untuk mengizinkan instalasi APK.")
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text("Pasang Update")
                        }
                    }
                    is AppUpdateState.Error -> {
                        Text(
                            text = upd.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        OutlinedButton(
                            onClick = { vm.checkForUpdates(force = true) },
                            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text("Coba Periksa Lagi")
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // 4. Keamanan & Tentang
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("Keamanan & Tentang", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "Versi Android ${BuildConfig.VERSION_NAME} • Maksimal ${MuseConstants.SLOTS.size} akun Muse.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Text(
                        text = "Kredensial OAuth Google Drive dienkripsi memakai Android Keystore AES-256-GCM. Aplikasi tidak menyuntikkan script, tidak membaca cookies autentikasi, hanya mengizinkan navigasi HTTPS, dan memverifikasi SHA-256 pada pembaruan APK.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    val summary = pendingImportSummary
    val rawToImport = pendingImportJson
    if (summary != null && rawToImport != null) {
        AlertDialog(
            onDismissRequest = {
                pendingImportJson = null
                pendingImportSummary = null
            },
            title = { Text("Konfirmasi Impor Konfigurasi") },
            text = {
                Text(
                    "Pulihkan ${summary.summary.accountCount} akun dan ${summary.summary.categoryCount} kategori (tema ${summary.summary.theme})?\n\nSesi login WebView dan koneksi Google Drive tidak akan diubah atau dihapus.",
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.applyConfigBackupImport(rawToImport)
                        pendingImportJson = null
                        pendingImportSummary = null
                        backupFeedback = "Konfigurasi berhasil dipulihkan."
                    },
                ) {
                    Text("Impor")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        pendingImportJson = null
                        pendingImportSummary = null
                    },
                ) {
                    Text("Batal")
                }
            },
        )
    }

    val driveSummary = state.pendingDriveSyncSummary
    if (driveSummary != null) {
        AlertDialog(
            onDismissRequest = { vm.dismissDriveConfigPreview() },
            title = { Text("Terapkan Konfigurasi dari Drive?") },
            text = {
                Text(
                    "Pulihkan ${driveSummary.accountCount} akun, ${driveSummary.categoryCount} kategori, dan ${driveSummary.snippetCount} prompt cepat dari Google Drive?\n\nSesi login WebView dan koneksi Google Drive tidak akan diubah.",
                )
            },
            confirmButton = {
                Button(onClick = { vm.confirmApplyDriveConfigSync() }) {
                    Text("Terapkan")
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.dismissDriveConfigPreview() }) {
                    Text("Batal")
                }
            },
        )
    }

    if (showSnippetsSheet) {
        ModalBottomSheet(onDismissRequest = { showSnippetsSheet = false }) {
            SnippetsSheetContent(
                snippets = state.config.snippets,
                onAddSnippet = vm::addSnippet,
                onUpdateSnippet = vm::updateSnippet,
                onDeleteSnippet = vm::deleteSnippet,
                onCopyToast = { msg -> vm.showMessage(msg) },
            )
        }
    }
}

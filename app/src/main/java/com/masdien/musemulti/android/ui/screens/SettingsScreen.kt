package com.masdien.musemulti.android.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.masdien.musemulti.android.BuildConfig
import com.masdien.musemulti.android.MuseUiState
import com.masdien.musemulti.android.MuseViewModel
import com.masdien.musemulti.android.data.BackupParseResult
import com.masdien.musemulti.android.data.MuseConstants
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
                val bytes = input.readBytes()
                if (bytes.size > MuseConstants.MAX_CONFIG_BACKUP_BYTES) {
                    backupFeedback = "Ukuran file backup melebihi 256 KB."
                    return@rememberLauncherForActivityResult
                }
                String(bytes, Charsets.UTF_8)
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
                    text = "Pilih tema antarmuka aplikasi. Tema Muse.ai di WebView mengikuti pengaturan di akun Muse masing-masing.",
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
                    text = "Ekspor & impor daftar akun, role/catatan, warna, kategori, dan preferensi tampilan dalam format JSON yang kompatibel 100% dengan aplikasi Windows Desktop. Sesi login dan token Slack tidak ikut diekspor.",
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
                        onClick = { importLauncher.launch(arrayOf("application/json", "text/plain")) },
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

            // 3. Keamanan & Tentang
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
                        text = "Token Slack dienkripsi memakai Android Keystore AES-256-GCM. Aplikasi tidak menyuntikkan script, tidak membaca cookies autentikasi, dan hanya mengizinkan navigasi HTTPS.",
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
                    "Pulihkan ${summary.summary.accountCount} akun dan ${summary.summary.categoryCount} kategori (tema ${summary.summary.theme})?\n\nSesi login WebView dan koneksi Slack tidak akan diubah atau dihapus.",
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
}

package com.masdien.musemulti.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.masdien.musemulti.android.AppDestination
import com.masdien.musemulti.android.data.AccountItem
import com.masdien.musemulti.android.data.AccountRuntimeStatus
import com.masdien.musemulti.android.data.CategoryItem
import com.masdien.musemulti.android.data.SlackMessage
import com.masdien.musemulti.android.data.SlackReaction
import com.masdien.musemulti.android.data.SlackSender
import com.masdien.musemulti.android.data.SocketStatus
import com.masdien.musemulti.android.ui.screens.AccountListRow
import com.masdien.musemulti.android.ui.screens.MetricReadout
import com.masdien.musemulti.android.ui.screens.SlackMessageBubble
import com.masdien.musemulti.android.ui.screens.SocketStatusPill
import com.masdien.musemulti.android.ui.theme.MuseMultiAccountTheme

private val sampleSlackMessages = listOf(
    SlackMessage(
        ts = "1765110000.000100",
        replyCount = 2,
        text = "[Owner] Tolong siapkan brief konten film horor Indonesia minggu ini ya tim.",
        cleanText = "Tolong siapkan brief konten film horor Indonesia minggu ini ya tim.",
        sender = SlackSender("owner", "Owner", "Pemilik", 0xFF4F8BFF, "O", true, ""),
        reactions = listOf(
            SlackReaction("white_check_mark", 3, me = true),
            SlackReaction("eyes", 2, me = false),
        ),
        createdAtMs = 1765110000000L,
    ),
    SlackMessage(
        ts = "1765110180.000200",
        replyCount = 1,
        text = "[Aksara · Brief] Siap Owner! 3 angle topik & verifikasi platform OTT sudah masuk draf brief.",
        cleanText = "Siap Owner! 3 angle topik & verifikasi platform OTT sudah masuk draf brief.",
        sender = SlackSender("ai-brief", "Aksara", "Brief", 0xFF38BDF8, "A", false, ""),
        reactions = listOf(SlackReaction("fire", 1, me = false)),
        createdAtMs = 1765110180000L,
    ),
    SlackMessage(
        ts = "1765110300.000300",
        replyCount = 0,
        text = "[Muse · Manager] Citra ambil brief slide 1-7, Gita siapkan hook Reels 30 detik.",
        cleanText = "Citra ambil brief slide 1-7, Gita siapkan hook Reels 30 detik.",
        sender = SlackSender("muse-manager", "Muse", "Manager", 0xFF7C6CFF, "M", false, ""),
        reactions = emptyList(),
        createdAtMs = 1765110300000L,
    ),
)

private val sampleAccounts = listOf(
    AccountItem("acc-01", "Muse", "muse@example.com", "Manager", colorIndex = 0),
    AccountItem("acc-02", "Aksara", "aksara@example.com", "Brief", colorIndex = 1),
    AccountItem("acc-03", "Citra", "citra@example.com", "Carousel 1", colorIndex = 3),
    AccountItem("acc-04", "Gita", "gita@example.com", "Reels 1", colorIndex = 2),
)

private val sampleCategories = listOf(
    CategoryItem("cat-01", "Tim Inti", accountIds = listOf("acc-01", "acc-02")),
    CategoryItem("cat-02", "Produksi", accountIds = listOf("acc-03", "acc-04")),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PreviewDiscussionContent(themeMode: String) {
    MuseMultiAccountTheme(themeMode = themeMode) {
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    title = {
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text("Ruang Diskusi", style = MaterialTheme.typography.titleMedium)
                                SocketStatusPill(status = SocketStatus.CONNECTED, connected = true)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "#all-muse-playgroud",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Icon(
                                    Icons.Rounded.ArrowDropDown,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = {}) { Icon(Icons.Rounded.Search, contentDescription = null) }
                        IconButton(onClick = {}) { Icon(Icons.Rounded.Refresh, contentDescription = null) }
                        IconButton(onClick = {}) { Icon(Icons.Rounded.Tune, contentDescription = null) }
                    },
                )
            },
            bottomBar = {
                MuseBottomBar(
                    current = AppDestination.DISCUSSION,
                    unreadDiscussion = 0,
                    accountCount = 8,
                    onSelect = {},
                )
            },
        ) { padding ->
            Column(modifier = Modifier.fillMaxSize().padding(padding)) {
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(sampleSlackMessages, key = { it.ts }) { msg ->
                        SlackMessageBubble(
                            message = msg,
                            onTapSender = {},
                            onToggleCheck = {},
                            onToggleReaction = {},
                            onOpenThread = {},
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = "",
                                onValueChange = {},
                                placeholder = { Text("Tulis pesan sebagai Owner…") },
                                modifier = Modifier.weight(1f),
                            )
                            FilledTonalButton(
                                onClick = {},
                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null)
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            FilterChip(selected = true, onClick = {}, label = { Text("Tag [Owner]") })
                            Text(
                                text = "Socket Mode real-time aktif",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Preview(name = "Diskusi Gelap", showSystemUi = true, device = "spec:width=411dp,height=891dp,dpi=420")
@Composable
fun DiscussionDarkPreview() {
    PreviewDiscussionContent(themeMode = "dark")
}

@Preview(name = "Diskusi Terang", showSystemUi = true, device = "spec:width=411dp,height=891dp,dpi=420")
@Composable
fun DiscussionLightPreview() {
    PreviewDiscussionContent(themeMode = "light")
}

@OptIn(ExperimentalMaterial3Api::class)
@Preview(name = "Akun Gelap", showSystemUi = true, device = "spec:width=411dp,height=891dp,dpi=420")
@Composable
fun AccountsDarkPreview() {
    MuseMultiAccountTheme(themeMode = "dark") {
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    title = { Text("Akun Muse (4/10)", style = MaterialTheme.typography.titleMedium) },
                    actions = {
                        IconButton(onClick = {}) { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null) }
                    },
                )
            },
            floatingActionButton = {
                FloatingActionButton(onClick = {}) { Icon(Icons.Rounded.Add, contentDescription = null) }
            },
            bottomBar = {
                MuseBottomBar(
                    current = AppDestination.ACCOUNTS,
                    unreadDiscussion = 2,
                    accountCount = 4,
                    onSelect = {},
                )
            },
        ) { padding ->
            Column(modifier = Modifier.fillMaxSize().padding(padding)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    MetricReadout("Total Akun", "4")
                    MetricReadout("Kategori", "2")
                    MetricReadout("Slot Kosong", "6")
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(selected = true, onClick = {}, label = { Text("Semua (4)") })
                    FilterChip(selected = false, onClick = {}, label = { Text("Tim Inti (2)") })
                    FilterChip(selected = false, onClick = {}, label = { Text("Produksi (2)") })
                }
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(sampleAccounts, key = { it.slotId }) { acc ->
                        AccountListRow(
                            account = acc,
                            categories = sampleCategories,
                            isActive = acc.slotId == "acc-01",
                            expanded = acc.slotId == "acc-01",
                            runtimeStatus = AccountRuntimeStatus.Online,
                            onOpen = {},
                            onToggleExpand = {},
                            onEdit = {},
                            onDelete = {},
                            onToggleCategory = { _, _ -> },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Preview(name = "Setelan Gelap", showSystemUi = true, device = "spec:width=411dp,height=891dp,dpi=420")
@Composable
fun SettingsDarkPreview() {
    MuseMultiAccountTheme(themeMode = "dark") {
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    title = { Text("Pengaturan", style = MaterialTheme.typography.titleMedium) },
                )
            },
            bottomBar = {
                MuseBottomBar(
                    current = AppDestination.SETTINGS,
                    unreadDiscussion = 0,
                    accountCount = 4,
                    onSelect = {},
                )
            },
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Tampilan Aplikasi", style = MaterialTheme.typography.titleSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = true, onClick = {}, label = { Text("Gelap") })
                        FilterChip(selected = false, onClick = {}, label = { Text("Terang") })
                        FilterChip(selected = false, onClick = {}, label = { Text("Sistem") })
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Backup Konfigurasi (Terpisah dari Sesi)", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "Ekspor & impor akun, role/catatan, warna, dan kategori yang kompatibel 100% dengan Windows Desktop.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {},
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text("Ekspor JSON")
                        }
                        Button(
                            onClick = {},
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text("Impor JSON")
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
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
                        Text("Versi Android 1.0.0 • Maksimal 10 akun Muse.", style = MaterialTheme.typography.bodySmall)
                        Text(
                            text = "Token Slack dienkripsi Android Keystore AES-256-GCM. Tanpa DOM scraping maupun injeksi script.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

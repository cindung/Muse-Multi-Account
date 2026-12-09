package com.masdien.musemulti.android.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.masdien.musemulti.android.MuseUiState
import com.masdien.musemulti.android.MuseViewModel
import com.masdien.musemulti.android.data.BridgeMessage
import com.masdien.musemulti.android.data.DriveBridgeProtocol
import com.masdien.musemulti.android.data.MuseConstants
import com.masdien.musemulti.android.data.TeamMember
import com.masdien.musemulti.android.ui.theme.SemanticSuccess

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscussionScreen(
    vm: MuseViewModel,
    state: MuseUiState,
) {
    val context = LocalContext.current
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var showConnSheet by rememberSaveable { mutableStateOf(false) }
    var showSnippetsSheet by rememberSaveable { mutableStateOf(false) }
    var composerText by rememberSaveable { mutableStateOf("") }
    var selectedTo by rememberSaveable { mutableStateOf("semua") }
    var selectedKind by rememberSaveable { mutableStateOf("pengumuman") }
    var showToMenu by remember { mutableStateOf(false) }
    var showKindMenu by remember { mutableStateOf(false) }

    val cfg = state.driveConfig
    val snapshot = state.bridge
    val listState = rememberLazyListState()

    val credLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val maxBytes = 256 * 1024
                val buffer = ByteArray(8192)
                val out = java.io.ByteArrayOutputStream()
                while (true) {
                    val read = input.read(buffer)
                    if (read == -1) break
                    if (out.size() + read > maxBytes) {
                        throw IllegalArgumentException("File credentials.json terlalu besar (maks 256 KB).")
                    }
                    out.write(buffer, 0, read)
                }
                String(out.toByteArray(), Charsets.UTF_8)
            } ?: throw IllegalStateException("Tidak dapat membaca file.")
        }.onSuccess { rawText ->
            vm.importDriveCredentialsJson(rawText)
        }.onFailure { err ->
            vm.showMessage(err.message ?: "Gagal membaca file credentials.json.")
        }
    }

    val allMessages = snapshot?.messages.orEmpty()
    val ownerLastRead = snapshot?.readPositions?.get(MuseConstants.DEFAULT_SENDER_ID) ?: 0
    val filteredMessages = remember(
        allMessages,
        state.discussionSearchQuery,
        state.discussionFilterMemberId,
        state.discussionFilterToOwner,
        state.discussionFilterUnreadOnly,
        ownerLastRead,
    ) {
        val q = state.discussionSearchQuery.trim()
        val fMember = state.discussionFilterMemberId
        allMessages.filter { m ->
            val memberMatch = fMember == null || m.from == fMember || m.to == fMember
            val toOwnerMatch = !state.discussionFilterToOwner || m.to == MuseConstants.DEFAULT_SENDER_ID
            val unreadMatch = !state.discussionFilterUnreadOnly || m.seq > ownerLastRead
            memberMatch && toOwnerMatch && unreadMatch && DriveBridgeProtocol.matchesSearchQuery(m, q)
        }
    }

    LaunchedEffect(filteredMessages.lastOrNull()?.seq) {
        if (filteredMessages.isNotEmpty()) {
            listState.animateScrollToItem(filteredMessages.lastIndex)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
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
                            DriveStatusPill(connected = cfg.connected)
                        }
                        if (cfg.connected) {
                            val sub = buildString {
                                append(cfg.email.ifBlank { "Google Drive BRIDGE.json" })
                                snapshot?.let { append(" · #${it.counter}") }
                            }
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                actions = {
                    if (cfg.connected) {
                        IconButton(onClick = {
                            showSearch = !showSearch
                            if (!showSearch) vm.setDiscussionSearchQuery("")
                        }) {
                            Icon(Icons.Rounded.Search, contentDescription = "Cari pesan")
                        }
                        IconButton(
                            onClick = { vm.refreshDiscussion(silent = false) },
                            enabled = !state.discussionLoading,
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Muat ulang BRIDGE.json")
                        }
                        IconButton(onClick = { showConnSheet = true }) {
                            Icon(Icons.Rounded.Tune, contentDescription = "Pengaturan Google Drive")
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (state.discussionError.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = state.discussionError,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                }
            }

            if (!cfg.connected) {
                DriveOnboardingView(
                    config = cfg,
                    connecting = state.discussionConnecting,
                    pendingAuthUrl = state.pendingOAuthUrl,
                    onPickCredentials = { credLauncher.launch(arrayOf("*/*")) },
                    onSaveManual = vm::saveDriveManualConfig,
                    onConnect = {
                        vm.connectGoogleDrive { authUrl ->
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(authUrl)))
                        }
                    },
                    onConnectIncognito = {
                        vm.connectGoogleDrive { authUrl ->
                            copyLinkToClipboard(context, authUrl)
                            vm.showMessage("Link login disalin! Buka Chrome -> Tab Incognito -> tempel link.")
                        }
                    },
                    onCopyPendingUrl = {
                        val url = state.pendingOAuthUrl
                        if (url.isNotEmpty()) {
                            copyLinkToClipboard(context, url)
                            vm.showMessage("Link login disalin ulang ke clipboard.")
                        }
                    },
                    onOpenPendingUrl = {
                        val url = state.pendingOAuthUrl
                        if (url.isNotEmpty()) {
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            }
                        }
                    },
                    onCancelConnect = vm::cancelGoogleDriveConnect,
                )
            } else {
                // Member & quick filter strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = state.discussionFilterMemberId == null &&
                            !state.discussionFilterToOwner &&
                            !state.discussionFilterUnreadOnly,
                        onClick = {
                            vm.setDiscussionFilterMember(null)
                            if (state.discussionFilterToOwner) vm.toggleDiscussionFilterToOwner()
                            if (state.discussionFilterUnreadOnly) vm.toggleDiscussionFilterUnreadOnly()
                        },
                        label = { Text("Semua (${allMessages.size})") },
                    )
                    FilterChip(
                        selected = state.discussionFilterToOwner,
                        onClick = { vm.toggleDiscussionFilterToOwner() },
                        label = { Text("Ke Owner") },
                    )
                    FilterChip(
                        selected = state.discussionFilterUnreadOnly,
                        onClick = { vm.toggleDiscussionFilterUnreadOnly() },
                        label = { Text("Belum Dibaca") },
                    )
                    for (member in MuseConstants.PARTICIPANTS) {
                        val unread = snapshot?.memberStats?.get(member.id)?.unreadCount ?: 0
                        FilterChip(
                            selected = state.discussionFilterMemberId == member.id,
                            onClick = {
                                val next = if (state.discussionFilterMemberId == member.id) null else member.id
                                vm.setDiscussionFilterMember(next)
                            },
                            label = {
                                Text(if (unread > 0) "${member.name} ($unread)" else member.name)
                            },
                        )
                    }
                }

                if (showSearch) {
                    OutlinedTextField(
                        value = state.discussionSearchQuery,
                        onValueChange = vm::setDiscussionSearchQuery,
                        placeholder = { Text("Cari teks, #seq, nama AI, atau role…") },
                        singleLine = true,
                        trailingIcon = {
                            if (state.discussionSearchQuery.isNotEmpty()) {
                                IconButton(onClick = { vm.setDiscussionSearchQuery("") }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Hapus pencarian")
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        state.discussionLoading && filteredMessages.isEmpty() -> {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        }
                        filteredMessages.isEmpty() -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(24.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (state.discussionSearchQuery.isBlank() && state.discussionFilterMemberId == null) {
                                        "Belum ada pesan di BRIDGE.json. Mulai diskusi dengan menulis pesan di bawah."
                                    } else {
                                        "Tidak ada pesan yang cocok dengan filter atau pencarian."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        else -> {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(filteredMessages, key = { it.seq }) { msg ->
                                    val readers = DriveBridgeProtocol.getMessageReaders(
                                        msg = msg,
                                        readPositions = snapshot?.readPositions.orEmpty(),
                                    )
                                    BridgeMessageBubble(
                                        message = msg,
                                        readers = readers,
                                        onTapSender = { vm.openMemberAccount(msg.from) },
                                        onCopyMessage = {
                                            copyTextToClipboard(context, "Pesan #${msg.seq}", msg.text)
                                            vm.showMessage("Pesan #${msg.seq} disalin.")
                                        },
                                        onReplyMessage = {
                                            selectedTo = if (msg.from == MuseConstants.DEFAULT_SENDER_ID || msg.from.isBlank()) {
                                                "semua"
                                            } else {
                                                msg.from
                                            }
                                            selectedKind = "balasan"
                                            val prefix = "Re #${msg.seq}: "
                                            if (!composerText.startsWith(prefix)) {
                                                composerText = prefix + composerText
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .imePadding()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box {
                                val targetLabel = if (selectedTo == "semua") {
                                    "Kepada: Semua"
                                } else {
                                    val m = DriveBridgeProtocol.PARTICIPANT_BY_ID[selectedTo]
                                    "Kepada: ${m?.name ?: selectedTo}"
                                }
                                FilterChip(
                                    selected = true,
                                    onClick = { showToMenu = true },
                                    label = { Text(targetLabel) },
                                )
                                DropdownMenu(
                                    expanded = showToMenu,
                                    onDismissRequest = { showToMenu = false },
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Semua anggota") },
                                        onClick = {
                                            selectedTo = "semua"
                                            showToMenu = false
                                        },
                                    )
                                    for (m in MuseConstants.AI_MEMBERS) {
                                        DropdownMenuItem(
                                            text = { Text("${m.name} (${m.role})") },
                                            onClick = {
                                                selectedTo = m.id
                                                showToMenu = false
                                            },
                                        )
                                    }
                                }
                            }
                            Box {
                                FilterChip(
                                    selected = false,
                                    onClick = { showKindMenu = true },
                                    label = { Text(kindLabel(selectedKind)) },
                                )
                                DropdownMenu(
                                    expanded = showKindMenu,
                                    onDismissRequest = { showKindMenu = false },
                                ) {
                                    for (k in MuseConstants.MESSAGE_KINDS) {
                                        DropdownMenuItem(
                                            text = { Text(kindLabel(k)) },
                                            onClick = {
                                                selectedKind = k
                                                showKindMenu = false
                                            },
                                        )
                                    }
                                }
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = composerText,
                                onValueChange = { composerText = it },
                                placeholder = { Text("Tulis pesan ke BRIDGE.json sebagai Owner…") },
                                maxLines = 4,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = { showSnippetsSheet = true },
                                modifier = Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 48.dp),
                            ) {
                                Icon(Icons.Rounded.Bolt, contentDescription = "Prompt cepat")
                            }
                            FilledTonalButton(
                                onClick = {
                                    val clean = composerText.trim()
                                    if (clean.isNotEmpty()) {
                                        vm.sendDiscussionMessage(selectedTo, selectedKind, clean)
                                        composerText = ""
                                    }
                                },
                                enabled = !state.discussionSending && composerText.isNotBlank(),
                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                if (state.discussionSending) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Kirim")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showConnSheet) {
        var editFileId by remember(cfg.fileId) { mutableStateOf(cfg.fileId) }
        ModalBottomSheet(onDismissRequest = { showConnSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        if (cfg.connected) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                        contentDescription = null,
                        tint = if (cfg.connected) SemanticSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text("Koneksi Google Drive (BRIDGE.json)", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = "Akun: ${cfg.email.ifEmpty { "Belum terhubung" }}\nClient ID: ${cfg.clientIdMasked.ifEmpty { "—" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = editFileId,
                    onValueChange = { editFileId = it },
                    label = { Text("Google Drive File ID (BRIDGE.json)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { vm.saveDriveManualConfig(editFileId, "", "") },
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text("Simpan File ID")
                    }
                    FilledTonalButton(
                        onClick = { credLauncher.launch(arrayOf("*/*")) },
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text("Ganti credentials")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = {
                            showConnSheet = false
                            vm.connectGoogleDrive { authUrl ->
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(authUrl)))
                            }
                        },
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text("Login Ulang")
                    }
                    OutlinedButton(
                        onClick = {
                            vm.disconnectGoogleDrive()
                            showConnSheet = false
                        },
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text("Putuskan", color = MaterialTheme.colorScheme.error)
                    }
                }
                OutlinedButton(
                    onClick = {
                        showConnSheet = false
                        vm.connectGoogleDrive { authUrl ->
                            copyLinkToClipboard(context, authUrl)
                            vm.showMessage("Link login disalin! Buka Chrome -> Tab Incognito -> tempel link.")
                        }
                    },
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                ) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Login Ulang via Incognito (Salin Link)")
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (showSnippetsSheet) {
        ModalBottomSheet(onDismissRequest = { showSnippetsSheet = false }) {
            SnippetsSheetContent(
                snippets = state.config.snippets,
                onAddSnippet = vm::addSnippet,
                onUpdateSnippet = vm::updateSnippet,
                onDeleteSnippet = vm::deleteSnippet,
                onCopyToast = { msg -> vm.showMessage(msg) },
                onUseInDiscussion = { body ->
                    composerText = if (composerText.isBlank()) body else "$composerText\n$body"
                    showSnippetsSheet = false
                },
            )
        }
    }
}

@Composable
internal fun DriveStatusPill(connected: Boolean) {
    val dotColor = if (connected) SemanticSuccess else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
    val label = if (connected) "Drive Aktif" else "Offline"
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DriveOnboardingView(
    config: com.masdien.musemulti.android.data.DrivePublicConfig,
    connecting: Boolean,
    pendingAuthUrl: String,
    onPickCredentials: () -> Unit,
    onSaveManual: (fileId: String, clientId: String, clientSecret: String) -> Unit,
    onConnect: () -> Unit,
    onConnectIncognito: () -> Unit,
    onCopyPendingUrl: () -> Unit,
    onOpenPendingUrl: () -> Unit,
    onCancelConnect: () -> Unit,
) {
    var fileId by remember(config.fileId) { mutableStateOf(config.fileId) }
    var clientId by remember { mutableStateOf("") }
    var clientSecret by remember { mutableStateOf("") }

    fun saveIfEdited() {
        if (fileId.trim() != config.fileId || clientId.isNotBlank() || clientSecret.isNotBlank()) {
            onSaveManual(fileId, clientId, clientSecret)
        }
    }

    val canConnect = !connecting && (config.hasClientId || clientId.trim().length >= 10)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Rounded.CloudQueue, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text("Hubungkan Google Drive BRIDGE.json", style = MaterialTheme.typography.titleLarge)
        }
        Text(
            text = "Ruang Diskusi memakai single source of truth BRIDGE.json yang sama persis dengan aplikasi Windows Desktop. Cukup impor file credentials.json, isi File ID BRIDGE.json, lalu login dengan akun Google yang memiliki akses.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        FilledTonalButton(
            onClick = onPickCredentials,
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
        ) {
            Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                if (config.hasClientId) "credentials.json terpasang (${config.clientIdMasked})"
                else "Impor credentials.json",
            )
        }

        OutlinedTextField(
            value = fileId,
            onValueChange = { fileId = it },
            label = { Text("Google Drive File ID (BRIDGE.json)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = clientId,
            onValueChange = { clientId = it },
            label = { Text("OAuth Client ID (opsional jika sudah impor JSON)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = clientSecret,
            onValueChange = { clientSecret = it },
            label = { Text("OAuth Client Secret (opsional)") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { onSaveManual(fileId, clientId, clientSecret) },
                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
            ) {
                Text("Simpan Konfig")
            }
            Button(
                onClick = {
                    saveIfEdited()
                    onConnect()
                },
                enabled = canConnect,
                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
            ) {
                if (connecting) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(6.dp))
                    Text("Menunggu Google…")
                } else {
                    Text("Hubungkan Drive")
                }
            }
        }

        FilledTonalButton(
            onClick = {
                saveIfEdited()
                onConnectIncognito()
            },
            enabled = canConnect,
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
        ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Salin Link Login (Tab Incognito)")
        }

        if (connecting && pendingAuthUrl.isNotEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Menunggu Login Google (maks 5 menit)",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Text(
                        text = "Buka Chrome → ketuk ⋮ → Tab penyamaran baru (Incognito) → tempel link yang sudah disalin → login akun Google Anda. Setelah berhasil, kembali ke Muse.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Button(
                            onClick = onCopyPendingUrl,
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 44.dp),
                        ) {
                            Text("Salin Link Lagi", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onOpenPendingUrl,
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 44.dp),
                        ) {
                            Text("Buka Browser", maxLines = 1)
                        }
                    }
                    OutlinedButton(
                        onClick = onCancelConnect,
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 44.dp),
                    ) {
                        Text("Batal", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

private fun copyLinkToClipboard(context: Context, url: String) {
    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cb.setPrimaryClip(ClipData.newPlainText("Google OAuth Login", url))
}

@Composable
internal fun BridgeMessageBubble(
    message: BridgeMessage,
    readers: List<TeamMember>,
    onTapSender: () -> Unit,
    onCopyMessage: () -> Unit = {},
    onReplyMessage: () -> Unit = {},
) {
    val sender = DriveBridgeProtocol.PARTICIPANT_BY_ID[message.from] ?: TeamMember(
        id = message.from,
        name = message.from.ifBlank { "AI" },
        role = "Anggota",
        colorHex = 0xFF6C8CFF,
        initial = message.from.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
        isOwner = false,
    )
    val recipient = if (message.to == "semua") null else DriveBridgeProtocol.PARTICIPANT_BY_ID[message.to]
    val toLabel = if (recipient != null) "→ ${recipient.name}" else "→ Semua"
    val containerColor = if (sender.isOwner) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(44.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color(sender.colorHex)),
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.clickable(enabled = !sender.isOwner) { onTapSender() },
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color(sender.colorHex)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = sender.initial,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                    }
                    Text(
                        text = sender.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            text = sender.role,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "#${message.seq} · ${formatShortWib(message.createdAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "$toLabel · ${kindLabel(message.kind)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (readers.isNotEmpty()) {
                        Text(
                            text = "Dibaca: ${readers.joinToString(", ") { it.name }}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        IconButton(
                            onClick = onCopyMessage,
                            modifier = Modifier.size(30.dp),
                        ) {
                            Icon(
                                Icons.Rounded.ContentCopy,
                                contentDescription = "Salin pesan #${message.seq}",
                                modifier = Modifier.size(15.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = onReplyMessage,
                            modifier = Modifier.size(30.dp),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Reply,
                                contentDescription = "Balas pesan #${message.seq}",
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun kindLabel(kind: String): String = when (kind) {
    "perintah" -> "Perintah"
    "permintaan" -> "Permintaan"
    "balasan" -> "Balasan"
    else -> "Pengumuman"
}

private fun formatShortWib(iso: String): String {
    val tIdx = iso.indexOf('T')
    if (tIdx < 0 || iso.length < tIdx + 6) return iso.ifEmpty { "—" }
    val hhmm = iso.substring(tIdx + 1, tIdx + 6).replace(':', '.')
    return "$hhmm WIB"
}

package com.masdien.musemulti.android.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AddReaction
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.masdien.musemulti.android.MuseUiState
import com.masdien.musemulti.android.MuseViewModel
import com.masdien.musemulti.android.data.MuseConstants
import com.masdien.musemulti.android.data.SlackMessage
import com.masdien.musemulti.android.data.SlackReaction
import com.masdien.musemulti.android.data.SlackSender
import com.masdien.musemulti.android.data.SocketStatus
import com.masdien.musemulti.android.ui.theme.MuseMultiAccountTheme
import com.masdien.musemulti.android.ui.theme.SemanticSuccess
import com.masdien.musemulti.android.ui.theme.SemanticWarning
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscussionScreen(
    vm: MuseViewModel,
    state: MuseUiState,
) {
    val context = LocalContext.current
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var showConnSheet by rememberSaveable { mutableStateOf(false) }
    var showChannelMenu by remember { mutableStateOf(false) }
    var composerText by rememberSaveable { mutableStateOf("") }
    var tagOwner by rememberSaveable { mutableStateOf(true) }

    val cfg = state.slackConfig
    val listState = rememberLazyListState()

    val filteredMessages = remember(state.slackMessages, state.slackSearchQuery) {
        val q = state.slackSearchQuery.trim().lowercase()
        if (q.isEmpty()) {
            state.slackMessages
        } else {
            state.slackMessages.filter { m ->
                m.text.lowercase().contains(q) ||
                    m.sender.name.lowercase().contains(q) ||
                    m.sender.role.lowercase().contains(q)
            }
        }
    }

    LaunchedEffect(filteredMessages.size, state.activeChannelId) {
        if (filteredMessages.isNotEmpty()) {
            listState.scrollToItem(filteredMessages.lastIndex)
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
                            Text(
                                text = "Ruang Diskusi",
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                            )
                            SocketStatusPill(status = cfg.socketStatus, connected = cfg.connected)
                        }
                        if (cfg.connected) {
                            val activeCh = state.slackChannels.firstOrNull { it.id == state.activeChannelId }
                            Box {
                                Row(
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 32.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable(enabled = state.slackChannels.isNotEmpty()) {
                                            showChannelMenu = true
                                        }
                                        .padding(end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = if (activeCh != null) "#${activeCh.name}" else "Memuat channel…",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Icon(
                                        Icons.Rounded.ArrowDropDown,
                                        contentDescription = "Pilih channel",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                DropdownMenu(
                                    expanded = showChannelMenu,
                                    onDismissRequest = { showChannelMenu = false },
                                ) {
                                    for (ch in state.slackChannels) {
                                        DropdownMenuItem(
                                            text = { Text("${if (ch.isPrivate) "[Privat] " else "#"}${ch.name}") },
                                            onClick = {
                                                showChannelMenu = false
                                                vm.selectSlackChannel(ch.id)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                },
                actions = {
                    if (cfg.connected) {
                        IconButton(onClick = {
                            showSearch = !showSearch
                            if (!showSearch) vm.setSlackSearchQuery("")
                        }) {
                            Icon(Icons.Rounded.Search, contentDescription = "Cari pesan")
                        }
                        IconButton(
                            onClick = { vm.loadSlackChannelsAndMessages() },
                            enabled = !state.slackLoading,
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Segarkan pesan")
                        }
                        IconButton(onClick = { showConnSheet = true }) {
                            Icon(Icons.Rounded.Tune, contentDescription = "Koneksi Slack")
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
            if (state.slackError.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = state.slackError,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                }
            }

            if (!cfg.connected) {
                SlackOnboardingView(
                    connecting = state.slackConnecting,
                    onCopyManifest = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Slack App Manifest", MuseConstants.SLACK_APP_MANIFEST_JSON))
                    },
                    onOpenSlackApps = {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://api.slack.com/apps"))
                        context.startActivity(intent)
                    },
                    onConnect = { appTok, botTok -> vm.connectSlack(appTok, botTok) },
                )
            } else {
                if (showSearch) {
                    OutlinedTextField(
                        value = state.slackSearchQuery,
                        onValueChange = vm::setSlackSearchQuery,
                        placeholder = { Text("Cari teks pesan, nama AI, atau role…") },
                        singleLine = true,
                        trailingIcon = {
                            if (state.slackSearchQuery.isNotEmpty()) {
                                IconButton(onClick = { vm.setSlackSearchQuery("") }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Hapus pencarian")
                                }
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when {
                        state.slackLoading && filteredMessages.isEmpty() -> {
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
                                    text = if (state.slackSearchQuery.isNotBlank()) {
                                        "Tidak ada pesan yang cocok dengan pencarian."
                                    } else {
                                        "Belum ada pesan di channel ini. Kirim arahan pertama sebagai Owner."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        else -> {
                            LazyColumn(
                                state = listState,
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                items(filteredMessages, key = { it.ts }) { msg ->
                                    SlackMessageBubble(
                                        message = msg,
                                        onTapSender = { vm.openSenderAccount(msg.sender) },
                                        onToggleCheck = {
                                            val hasMe = msg.reactions.any { it.name == "white_check_mark" && it.me }
                                            vm.toggleReaction(msg.ts, "white_check_mark", !hasMe)
                                        },
                                        onToggleReaction = { r ->
                                            vm.toggleReaction(msg.ts, r.name, !r.me)
                                        },
                                        onOpenThread = { vm.openThread(msg.ts) },
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .imePadding()
                        .navigationBarsPadding(),
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedTextField(
                                value = composerText,
                                onValueChange = { composerText = it },
                                placeholder = { Text("Tulis pesan sebagai Owner…") },
                                maxLines = 4,
                                modifier = Modifier.weight(1f),
                            )
                            FilledTonalButton(
                                onClick = {
                                    val msg = composerText.trim()
                                    if (msg.isNotEmpty()) {
                                        vm.sendChannelMessage(msg, asOwnerPrefix = tagOwner)
                                        composerText = ""
                                    }
                                },
                                enabled = !state.slackSending && composerText.isNotBlank(),
                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Kirim")
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            FilterChip(
                                selected = tagOwner,
                                onClick = { tagOwner = !tagOwner },
                                label = { Text("Tag [Owner]") },
                            )
                            Text(
                                text = when (cfg.socketStatus) {
                                    SocketStatus.CONNECTED -> "Socket Mode real-time aktif"
                                    SocketStatus.RECONNECTING, SocketStatus.CONNECTING -> "Menyambung ulang…"
                                    SocketStatus.DISCONNECTED -> "Siap"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    if (state.openThreadTs != null) {
        ModalBottomSheet(onDismissRequest = vm::closeThread) {
            ThreadSheetContent(
                messages = state.threadMessages,
                loading = state.threadLoading,
                sending = state.threadSending,
                onTapSender = vm::openSenderAccount,
                onSendReply = { text -> vm.sendThreadReply(text, asOwnerPrefix = tagOwner) },
            )
        }
    }

    if (showConnSheet) {
        ModalBottomSheet(onDismissRequest = { showConnSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Koneksi Slack Realtime", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Workspace: ${cfg.teamName.ifEmpty { "Terhubung" }}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = "App Token: ${cfg.appTokenMasked}\nBot Token: ${cfg.botTokenMasked}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(
                        onClick = {
                            vm.reconnectSlack()
                            showConnSheet = false
                        },
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text("Sambung Ulang")
                    }
                    OutlinedButton(
                        onClick = {
                            vm.disconnectSlack()
                            showConnSheet = false
                        },
                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text("Putuskan", color = MaterialTheme.colorScheme.error)
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
internal fun SocketStatusPill(status: SocketStatus, connected: Boolean) {
    val dotColor = when {
        !connected -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        status == SocketStatus.CONNECTED -> SemanticSuccess
        else -> SemanticWarning
    }
    val label = when {
        !connected -> "Offline"
        status == SocketStatus.CONNECTED -> "Live"
        else -> "Sync"
    }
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
internal fun SlackOnboardingView(
    connecting: Boolean,
    onCopyManifest: () -> Unit,
    onOpenSlackApps: () -> Unit,
    onConnect: (String, String) -> Unit,
) {
    var appToken by rememberSaveable { mutableStateOf("") }
    var botToken by rememberSaveable { mutableStateOf("") }
    var copiedNotice by remember { mutableStateOf(false) }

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
            Icon(Icons.Rounded.Tag, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text("Hubungkan Slack Realtime", style = MaterialTheme.typography.titleLarge)
        }
        Text(
            text = "Terhubung langsung ke Workspace Slack melalui Socket Mode (< 1 detik). Token dienkripsi lokal memakai Android Keystore dan tidak ikut dalam file backup konfigurasi.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            FilledTonalButton(
                onClick = {
                    onCopyManifest()
                    copiedNotice = true
                },
                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (copiedNotice) "Manifest Disalin" else "Salin Manifest JSON")
            }
            OutlinedButton(
                onClick = onOpenSlackApps,
                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
            ) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("api.slack.com")
            }
        }

        OutlinedTextField(
            value = appToken,
            onValueChange = { appToken = it },
            label = { Text("App-Level Token (xapp-...)") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = botToken,
            onValueChange = { botToken = it },
            label = { Text("Bot User OAuth Token (xoxb-...)") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )

        Button(
            onClick = { onConnect(appToken, botToken) },
            enabled = !connecting && appToken.isNotBlank() && botToken.isNotBlank(),
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
        ) {
            if (connecting) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("Memverifikasi token…")
            } else {
                Text("Hubungkan Slack Realtime")
            }
        }
    }
}

@Composable
internal fun SlackMessageBubble(
    message: SlackMessage,
    onTapSender: () -> Unit,
    onToggleCheck: () -> Unit,
    onToggleReaction: (SlackReaction) -> Unit,
    onOpenThread: () -> Unit,
) {
    val sender = message.sender
    val bubbleBg = if (sender.isOwner) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (sender.isOwner) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            color = bubbleBg,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.widthIn(max = 560.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = !sender.isOwner, onClick = onTapSender),
                ) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color(sender.colorHex)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = sender.initial,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                    }
                    Text(
                        text = sender.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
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
                        text = formatWibTime(message.createdAtMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Text(
                    text = message.cleanText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        for (r in message.reactions) {
                            val emoji = MuseConstants.SLACK_EMOJI_MAP[r.name] ?: ":${r.name}:"
                            FilterChip(
                                selected = r.me,
                                onClick = { onToggleReaction(r) },
                                label = { Text("$emoji ${r.count}") },
                            )
                        }
                        if (message.reactions.none { it.name == "white_check_mark" }) {
                            IconButton(onClick = onToggleCheck) {
                                Icon(
                                    Icons.Rounded.AddReaction,
                                    contentDescription = "Beri tanda centang",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                    FilledTonalButton(
                        onClick = onOpenThread,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Reply, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (message.replyCount > 0) "${message.replyCount} balasan" else "Thread")
                    }
                }
            }
        }
    }
}

@Composable
private fun ThreadSheetContent(
    messages: List<SlackMessage>,
    loading: Boolean,
    sending: Boolean,
    onTapSender: (SlackSender) -> Unit,
    onSendReply: (String) -> Unit,
) {
    var replyText by rememberSaveable { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "Thread (${(messages.size - 1).coerceAtLeast(0)} balasan)",
            style = MaterialTheme.typography.titleMedium,
        )
        if (loading && messages.isEmpty()) {
            Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().height(280.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(messages, key = { it.ts }) { item ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .clickable(enabled = !item.sender.isOwner) { onTapSender(item.sender) }
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${item.sender.name} (${item.sender.role})",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color(item.sender.colorHex),
                                )
                                Spacer(Modifier.weight(1f))
                                Text(
                                    text = formatWibTime(item.createdAtMs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(text = item.cleanText, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 16.dp),
        ) {
            OutlinedTextField(
                value = replyText,
                onValueChange = { replyText = it },
                placeholder = { Text("Balas di thread ini…") },
                maxLines = 3,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    val clean = replyText.trim()
                    if (clean.isNotEmpty()) {
                        onSendReply(clean)
                        replyText = ""
                    }
                },
                enabled = !sending && replyText.isNotBlank(),
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                Text("Balas")
            }
        }
    }
}

private fun formatWibTime(millis: Long): String {
    if (millis <= 0L) return "—"
    val fmt = SimpleDateFormat("dd/MM HH.mm", Locale("id", "ID")).apply {
        timeZone = TimeZone.getTimeZone("Asia/Jakarta")
    }
    return "${fmt.format(Date(millis))} WIB"
}

@Preview(showBackground = true)
@Composable
private fun PreviewSlackMessageLight() {
    MuseMultiAccountTheme(themeMode = "light") {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SlackMessageBubble(
                message = SlackMessage(
                    ts = "1765110000.000100",
                    replyCount = 2,
                    text = "[Aksara · Brief] Draft brief siap direview.",
                    cleanText = "Draft brief siap direview Owner.",
                    sender = SlackSender("ai-brief", "Aksara", "Brief", 0xFF38BDF8, "A", false, "Draft"),
                    reactions = listOf(SlackReaction("white_check_mark", 2, me = true)),
                    createdAtMs = 1765110000000L,
                ),
                onTapSender = {},
                onToggleCheck = {},
                onToggleReaction = {},
                onOpenThread = {},
            )
        }
    }
}

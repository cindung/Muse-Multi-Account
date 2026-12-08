package com.masdien.musemulti.android

import android.app.Application
import android.webkit.WebView
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewFeature
import com.masdien.musemulti.android.data.AccountItem
import com.masdien.musemulti.android.data.AccountRuntimeStatus
import com.masdien.musemulti.android.data.AppConfig
import com.masdien.musemulti.android.data.AppUpdateManager
import com.masdien.musemulti.android.data.AppUpdateState
import com.masdien.musemulti.android.data.BackupParseResult
import com.masdien.musemulti.android.data.ConfigStore
import com.masdien.musemulti.android.data.EncryptedTokenStore
import com.masdien.musemulti.android.data.MuseConstants
import com.masdien.musemulti.android.data.SlackChannel
import com.masdien.musemulti.android.data.SlackIdentityParser
import com.masdien.musemulti.android.data.SlackMessage
import com.masdien.musemulti.android.data.SlackPublicConfig
import com.masdien.musemulti.android.data.SlackReaction
import com.masdien.musemulti.android.data.SlackRealtimeClient
import com.masdien.musemulti.android.data.SlackRealtimeEvent
import com.masdien.musemulti.android.data.SlackSender
import com.masdien.musemulti.android.data.UpdateCheckResult
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

enum class AppDestination {
    DISCUSSION,
    ACCOUNTS,
    MUSE,
    SETTINGS,
}

data class MuseUiState(
    val destination: AppDestination = AppDestination.DISCUSSION,
    val accounts: List<AccountItem> = emptyList(),
    val config: AppConfig = AppConfig(),
    val activeSlotId: String? = null,
    val selectedCategoryId: String? = null,
    val runtimeStatuses: Map<String, AccountRuntimeStatus> = emptyMap(),
    val multiProfileSupported: Boolean = false,
    val slackConfig: SlackPublicConfig = SlackPublicConfig(),
    val slackChannels: List<SlackChannel> = emptyList(),
    val activeChannelId: String = "",
    val slackMessages: List<SlackMessage> = emptyList(),
    val slackLoading: Boolean = false,
    val slackConnecting: Boolean = false,
    val slackSending: Boolean = false,
    val slackSearchQuery: String = "",
    val slackError: String = "",
    val slackUnreadCount: Int = 0,
    val openThreadTs: String? = null,
    val threadMessages: List<SlackMessage> = emptyList(),
    val threadLoading: Boolean = false,
    val threadSending: Boolean = false,
    val updateState: AppUpdateState = AppUpdateState.Idle,
)

class MuseViewModel(application: Application) : AndroidViewModel(application) {
    private val store = ConfigStore(File(application.filesDir, "muse_config"))
    private val tokenStore = EncryptedTokenStore(application)
    private val updateManager = AppUpdateManager(application.cacheDir)
    private val slackClient = SlackRealtimeClient(tokenStore) { event ->
        handleRealtimeEvent(event)
    }

    private val channelMessageCache = mutableMapOf<String, LinkedHashMap<String, SlackMessage>>()
    private val webViewCache = mutableMapOf<String, WebView>()

    private val _uiState = MutableStateFlow(MuseUiState())
    val uiState: StateFlow<MuseUiState> = _uiState.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    init {
        val accounts = store.loadAccounts()
        val cfg = store.getConfig()
        val multiProfile = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
        val initialSlot = cfg.lastActiveSlotId?.takeIf { sid -> accounts.any { it.slotId == sid } }
            ?: accounts.firstOrNull()?.slotId

        _uiState.value = MuseUiState(
            accounts = accounts,
            config = cfg,
            activeSlotId = initialSlot,
            multiProfileSupported = multiProfile,
            slackConfig = slackClient.getPublicConfig(),
        )

        if (slackClient.hasCredentials()) {
            slackClient.connectSocket()
            loadSlackChannelsAndMessages()
        }
        checkForUpdates(force = false)
    }

    fun getOrCreateWebView(slotId: String, factory: () -> WebView): WebView {
        return webViewCache.getOrPut(slotId) { factory() }
    }

    fun updateRuntimeStatus(slotId: String, status: AccountRuntimeStatus) {
        _uiState.update { st ->
            st.copy(runtimeStatuses = st.runtimeStatuses + (slotId to status))
        }
    }

    fun reloadWebView(slotId: String) {
        val wv = webViewCache[slotId]
        if (wv != null) {
            updateRuntimeStatus(slotId, AccountRuntimeStatus.Loading)
            wv.reload()
        }
    }

    fun setDestination(dest: AppDestination) {
        _uiState.update { st ->
            val clearUnread = if (dest == AppDestination.DISCUSSION) 0 else st.slackUnreadCount
            st.copy(destination = dest, slackUnreadCount = clearUnread)
        }
    }

    fun openAccountInMuse(slotId: String) {
        _uiState.update { st ->
            st.copy(
                activeSlotId = slotId,
                destination = AppDestination.MUSE,
            )
        }
    }

    fun openSenderAccount(sender: SlackSender) {
        val matched = SlackIdentityParser.findMatchingAccount(sender, _uiState.value.accounts)
        if (matched != null) {
            openAccountInMuse(matched.slotId)
        } else {
            _snackbarEvents.tryEmit("Tambahkan akun Muse '${sender.name}' (${sender.role}) di tab Akun untuk membuka sesi.")
        }
    }

    // ---- Accounts & Categories ----

    private fun refreshStoreState() {
        val accounts = store.loadAccounts()
        val cfg = store.getConfig()
        _uiState.update { st ->
            val nextActive = st.activeSlotId?.takeIf { sid -> accounts.any { it.slotId == sid } }
                ?: accounts.firstOrNull()?.slotId
            st.copy(accounts = accounts, config = cfg, activeSlotId = nextActive)
        }
    }

    fun addAccount(name: String, email: String, note: String, colorIndex: Int) {
        val res = store.addAccount(name, email, note, colorIndex)
        res.onSuccess { created ->
            refreshStoreState()
            _uiState.update { it.copy(activeSlotId = created.slotId) }
            _snackbarEvents.tryEmit("Akun ${created.name} ditambahkan (${created.slotId}).")
        }.onFailure { err ->
            _snackbarEvents.tryEmit(err.message ?: "Gagal menambah akun.")
        }
    }

    fun updateAccount(slotId: String, name: String, email: String, note: String, colorIndex: Int) {
        if (store.updateAccount(slotId, name, email, note, colorIndex)) {
            refreshStoreState()
            _snackbarEvents.tryEmit("Profil akun diperbarui.")
        } else {
            _snackbarEvents.tryEmit("Nama akun wajib diisi.")
        }
    }

    fun deleteAccount(slotId: String) {
        val deletedName = _uiState.value.accounts.firstOrNull { it.slotId == slotId }?.name ?: slotId
        if (!store.removeAccount(slotId)) return

        webViewCache.remove(slotId)?.let { wv ->
            wv.stopLoading()
            wv.destroy()
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            runCatching { ProfileStore.getInstance().deleteProfile("muse_$slotId") }
        }
        refreshStoreState()
        _snackbarEvents.tryEmit("Akun $deletedName & profil sesinya dihapus.")
    }

    fun toggleAccountExpanded(slotId: String) {
        val prev = _uiState.value.config.sidebar.expandedDetailsByAccountId[slotId] ?: false
        store.setAccountExpanded(slotId, !prev)
        refreshStoreState()
    }

    fun createCategory(name: String, parentId: String? = null) {
        val created = store.createCategory(name, parentId)
        if (created != null) {
            refreshStoreState()
            _snackbarEvents.tryEmit("Kategori '${created.name}' dibuat.")
        }
    }

    fun deleteCategory(categoryId: String) {
        if (store.deleteCategory(categoryId)) {
            _uiState.update { st ->
                st.copy(selectedCategoryId = if (st.selectedCategoryId == categoryId) null else st.selectedCategoryId)
            }
            refreshStoreState()
        }
    }

    fun selectCategoryFilter(categoryId: String?) {
        _uiState.update { it.copy(selectedCategoryId = categoryId) }
    }

    fun toggleAccountInCategory(slotId: String, categoryId: String, member: Boolean) {
        if (store.setAccountCategory(slotId, categoryId, member)) {
            refreshStoreState()
        }
    }

    fun setTheme(theme: String) {
        store.setTheme(theme)
        refreshStoreState()
    }

    fun savePillPosition(fx: Float, fy: Float) {
        val updated = store.setPillPosition(fx, fy)
        _uiState.update { it.copy(config = updated) }
    }

    // ---- App Update (GitHub Releases) ----

    fun checkForUpdates(force: Boolean) {
        val current = _uiState.value.updateState
        if (current is AppUpdateState.Checking || current is AppUpdateState.Downloading) return
        if (force) {
            _uiState.update { it.copy(updateState = AppUpdateState.Checking) }
        }
        viewModelScope.launch {
            when (val res = updateManager.checkLatestRelease(BuildConfig.VERSION_NAME, force = force)) {
                is UpdateCheckResult.NotDue -> Unit
                is UpdateCheckResult.UpdateAvailable -> {
                    _uiState.update { it.copy(updateState = AppUpdateState.Available(res.info)) }
                    _snackbarEvents.tryEmit("Update tersedia: ${res.info.tag}")
                }
                is UpdateCheckResult.UpToDate -> {
                    if (force) {
                        _uiState.update {
                            it.copy(updateState = AppUpdateState.UpToDate(BuildConfig.VERSION_NAME, res.checkedAtMs))
                        }
                    }
                }
                is UpdateCheckResult.Failed -> {
                    if (force) {
                        _uiState.update { it.copy(updateState = AppUpdateState.Error(res.message)) }
                    }
                }
            }
        }
    }

    fun downloadPendingUpdate() {
        val avail = _uiState.value.updateState as? AppUpdateState.Available ?: return
        val info = avail.info
        viewModelScope.launch {
            _uiState.update {
                it.copy(updateState = AppUpdateState.Downloading(info, progressPct = 0, downloadedBytes = 0L, totalBytes = info.apkSizeBytes))
            }
            runCatching {
                updateManager.downloadApk(info) { pct, downloaded, total ->
                    _uiState.update { st ->
                        st.copy(
                            updateState = AppUpdateState.Downloading(
                                info = info,
                                progressPct = pct,
                                downloadedBytes = downloaded,
                                totalBytes = total,
                            ),
                        )
                    }
                }
            }.onSuccess { apkFile ->
                _uiState.update {
                    it.copy(updateState = AppUpdateState.ReadyToInstall(info, apkFile.absolutePath))
                }
                _snackbarEvents.tryEmit("Update ${info.tag} selesai diunduh. Buka Setelan untuk memasang.")
            }.onFailure { err ->
                _uiState.update {
                    it.copy(updateState = AppUpdateState.Error(err.message ?: "Gagal mengunduh APK update."))
                }
            }
        }
    }

    // ---- Backup & Restore (Compatible with Windows Desktop) ----

    fun exportConfigBackup(): String = store.exportConfigBackupJson(BuildConfig.VERSION_NAME)

    fun parseConfigBackup(rawJson: String): BackupParseResult = store.parseConfigBackup(rawJson)

    fun applyConfigBackupImport(rawJson: String) {
        when (val res = store.importConfigBackup(rawJson)) {
            is BackupParseResult.Success -> {
                val surviving = res.accounts.map { it.slotId }.toSet()
                val removed = webViewCache.keys.filter { it !in surviving }
                for (sid in removed) {
                    webViewCache.remove(sid)?.let {
                        it.stopLoading()
                        it.destroy()
                    }
                }
                refreshStoreState()
                _snackbarEvents.tryEmit(
                    "Konfigurasi dipulihkan (${res.summary.accountCount} akun, ${res.summary.categoryCount} kategori).",
                )
            }
            is BackupParseResult.Failure -> {
                _snackbarEvents.tryEmit(res.error)
            }
        }
    }

    // ---- Slack Realtime ----

    fun connectSlack(appToken: String, botToken: String) {
        if (_uiState.value.slackConnecting) return
        viewModelScope.launch {
            _uiState.update { it.copy(slackConnecting = true, slackError = "") }
            runCatching {
                slackClient.saveAndConnect(appToken, botToken)
            }.onSuccess { cfg ->
                _uiState.update { it.copy(slackConnecting = false, slackConfig = cfg) }
                loadSlackChannelsAndMessages()
                _snackbarEvents.tryEmit("Slack Realtime terhubung ke ${cfg.teamName.ifEmpty { "Workspace" }}.")
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        slackConnecting = false,
                        slackError = err.message ?: "Gagal menghubungkan ke Slack.",
                        slackConfig = slackClient.getPublicConfig(),
                    )
                }
            }
        }
    }

    fun reconnectSlack() {
        slackClient.forceReconnect()
        _uiState.update { it.copy(slackConfig = slackClient.getPublicConfig()) }
    }

    fun disconnectSlack() {
        val cfg = slackClient.disconnect()
        channelMessageCache.clear()
        _uiState.update {
            it.copy(
                slackConfig = cfg,
                slackChannels = emptyList(),
                activeChannelId = "",
                slackMessages = emptyList(),
                openThreadTs = null,
                threadMessages = emptyList(),
                slackError = "",
                slackUnreadCount = 0,
            )
        }
        _snackbarEvents.tryEmit("Koneksi Slack diputuskan.")
    }

    fun loadSlackChannelsAndMessages() {
        if (!slackClient.hasCredentials()) return
        viewModelScope.launch {
            _uiState.update { it.copy(slackLoading = true, slackError = "") }
            runCatching {
                slackClient.listChannels()
            }.onSuccess { (channels, selectedId) ->
                _uiState.update {
                    it.copy(
                        slackChannels = channels,
                        activeChannelId = selectedId,
                        slackConfig = slackClient.getPublicConfig(),
                    )
                }
                if (selectedId.isNotEmpty()) {
                    fetchChannelMessages(selectedId)
                } else {
                    _uiState.update { it.copy(slackLoading = false) }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        slackLoading = false,
                        slackError = err.message ?: "Gagal memuat channel Slack.",
                    )
                }
            }
        }
    }

    fun selectSlackChannel(channelId: String) {
        slackClient.selectChannel(channelId)
        _uiState.update {
            it.copy(
                activeChannelId = channelId,
                openThreadTs = null,
                threadMessages = emptyList(),
                slackMessages = getCachedMessages(channelId),
            )
        }
        fetchChannelMessages(channelId)
    }

    fun fetchChannelMessages(channelId: String = _uiState.value.activeChannelId) {
        if (channelId.isEmpty() || !slackClient.hasCredentials()) return
        viewModelScope.launch {
            _uiState.update { it.copy(slackLoading = true, slackError = "") }
            runCatching {
                slackClient.fetchMessages(channelId)
            }.onSuccess { list ->
                val map = LinkedHashMap<String, SlackMessage>()
                for (m in list) map[m.ts] = m
                channelMessageCache[channelId] = map
                _uiState.update { st ->
                    if (st.activeChannelId == channelId) {
                        st.copy(slackLoading = false, slackMessages = list)
                    } else {
                        st.copy(slackLoading = false)
                    }
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        slackLoading = false,
                        slackError = err.message ?: "Gagal memuat pesan Slack.",
                    )
                }
            }
        }
    }

    fun setSlackSearchQuery(q: String) {
        _uiState.update { it.copy(slackSearchQuery = q) }
    }

    fun sendChannelMessage(text: String, asOwnerPrefix: Boolean = true) {
        val channelId = _uiState.value.activeChannelId
        if (channelId.isEmpty() || _uiState.value.slackSending) return
        viewModelScope.launch {
            _uiState.update { it.copy(slackSending = true, slackError = "") }
            runCatching {
                slackClient.sendMessage(channelId, text, asOwnerPrefix = asOwnerPrefix)
            }.onSuccess { sent ->
                val map = channelMessageCache.getOrPut(channelId) { LinkedHashMap() }
                map[sent.ts] = sent
                _uiState.update { st ->
                    st.copy(
                        slackSending = false,
                        slackMessages = getCachedMessages(channelId),
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        slackSending = false,
                        slackError = err.message ?: "Gagal mengirim pesan ke Slack.",
                    )
                }
            }
        }
    }

    fun openThread(threadTs: String) {
        val channelId = _uiState.value.activeChannelId
        if (channelId.isEmpty() || !SlackIdentityParser.isValidSlackTs(threadTs)) return
        viewModelScope.launch {
            _uiState.update { it.copy(openThreadTs = threadTs, threadLoading = true, threadMessages = emptyList()) }
            runCatching {
                slackClient.fetchThread(channelId, threadTs)
            }.onSuccess { list ->
                _uiState.update { st ->
                    if (st.openThreadTs == threadTs) {
                        st.copy(threadLoading = false, threadMessages = list)
                    } else {
                        st.copy(threadLoading = false)
                    }
                }
            }.onFailure { err ->
                _uiState.update { it.copy(threadLoading = false) }
                _snackbarEvents.tryEmit(err.message ?: "Gagal membuka thread.")
            }
        }
    }

    fun closeThread() {
        _uiState.update { it.copy(openThreadTs = null, threadMessages = emptyList()) }
    }

    fun sendThreadReply(text: String, asOwnerPrefix: Boolean = true) {
        val channelId = _uiState.value.activeChannelId
        val threadTs = _uiState.value.openThreadTs ?: return
        if (channelId.isEmpty() || _uiState.value.threadSending) return
        viewModelScope.launch {
            _uiState.update { it.copy(threadSending = true) }
            runCatching {
                slackClient.sendMessage(channelId, text, threadTs = threadTs, asOwnerPrefix = asOwnerPrefix)
            }.onSuccess { sent ->
                _uiState.update { st ->
                    val nextThread = if (st.threadMessages.any { it.ts == sent.ts }) {
                        st.threadMessages
                    } else {
                        st.threadMessages + sent
                    }
                    val map = channelMessageCache[channelId]
                    val parent = map?.get(threadTs)
                    if (parent != null) {
                        map[threadTs] = parent.copy(replyCount = maxOf(parent.replyCount + 1, nextThread.size - 1))
                    }
                    st.copy(
                        threadSending = false,
                        threadMessages = nextThread,
                        slackMessages = getCachedMessages(channelId),
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(threadSending = false) }
                _snackbarEvents.tryEmit(err.message ?: "Gagal membalas thread.")
            }
        }
    }

    fun toggleReaction(ts: String, reactionName: String, add: Boolean) {
        val channelId = _uiState.value.activeChannelId
        if (channelId.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                slackClient.toggleReaction(channelId, ts, reactionName, add)
            }.onSuccess {
                fetchChannelMessages(channelId)
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.message ?: "Gagal mengubah reaksi.")
            }
        }
    }

    private fun getCachedMessages(channelId: String): List<SlackMessage> {
        val map = channelMessageCache[channelId] ?: return emptyList()
        return map.values.sortedBy { it.ts.toDoubleOrNull() ?: 0.0 }
    }

    private fun handleRealtimeEvent(event: SlackRealtimeEvent) {
        when (event) {
            is SlackRealtimeEvent.StatusChanged -> {
                _uiState.update { st ->
                    st.copy(slackConfig = slackClient.getPublicConfig())
                }
                if (event.resyncNeeded && _uiState.value.activeChannelId.isNotEmpty()) {
                    fetchChannelMessages(_uiState.value.activeChannelId)
                }
            }
            is SlackRealtimeEvent.MessageReceived -> {
                val msg = event.message
                val isReply = msg.threadTs.isNotEmpty() && msg.threadTs != msg.ts
                if (!isReply || msg.subtype == "thread_broadcast") {
                    val map = channelMessageCache.getOrPut(event.channelId) { LinkedHashMap() }
                    map[msg.ts] = msg
                }
                if (isReply) {
                    val map = channelMessageCache[event.channelId]
                    val parent = map?.get(msg.threadTs)
                    if (parent != null) {
                        map[msg.threadTs] = parent.copy(replyCount = parent.replyCount + 1)
                    }
                }
                _uiState.update { st ->
                    val updatedList = if (st.activeChannelId == event.channelId) {
                        getCachedMessages(event.channelId)
                    } else {
                        st.slackMessages
                    }
                    val updatedThread = if (isReply &&
                        st.activeChannelId == event.channelId &&
                        st.openThreadTs == msg.threadTs &&
                        st.threadMessages.none { it.ts == msg.ts }
                    ) {
                        st.threadMessages + msg
                    } else {
                        st.threadMessages
                    }
                    val nextUnread = if (st.destination != AppDestination.DISCUSSION && !msg.sender.isOwner) {
                        st.slackUnreadCount + 1
                    } else {
                        st.slackUnreadCount
                    }
                    st.copy(
                        slackMessages = updatedList,
                        threadMessages = updatedThread,
                        slackUnreadCount = nextUnread,
                    )
                }
            }
            is SlackRealtimeEvent.ReactionChanged -> {
                val map = channelMessageCache[event.channelId]
                val target = map?.get(event.ts) ?: return
                val nextReacts = target.reactions.toMutableList()
                val idx = nextReacts.indexOfFirst { it.name == event.reaction }
                if (event.added) {
                    if (idx >= 0) {
                        val r = nextReacts[idx]
                        if (event.userId !in r.users) {
                            nextReacts[idx] = r.copy(
                                count = r.count + 1,
                                users = r.users + event.userId,
                                me = r.me || event.isOwn,
                            )
                        }
                    } else {
                        nextReacts += SlackReaction(
                            name = event.reaction,
                            count = 1,
                            users = listOf(event.userId).filter { it.isNotEmpty() },
                            me = event.isOwn,
                        )
                    }
                } else if (idx >= 0) {
                    val r = nextReacts[idx]
                    val nextUsers = r.users.filterNot { it == event.userId }
                    val nextCount = (r.count - 1).coerceAtLeast(0)
                    if (nextCount == 0) {
                        nextReacts.removeAt(idx)
                    } else {
                        nextReacts[idx] = r.copy(
                            count = nextCount,
                            users = nextUsers,
                            me = if (event.isOwn) false else r.me,
                        )
                    }
                }
                map[event.ts] = target.copy(reactions = nextReacts)
                _uiState.update { st ->
                    if (st.activeChannelId == event.channelId) {
                        st.copy(slackMessages = getCachedMessages(event.channelId))
                    } else {
                        st
                    }
                }
            }
        }
    }

    override fun onCleared() {
        slackClient.dispose()
        webViewCache.values.forEach { wv ->
            wv.stopLoading()
            wv.destroy()
        }
        webViewCache.clear()
        super.onCleared()
    }
}

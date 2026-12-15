package com.masdien.musemulti.android

import android.app.Application
import android.content.Context
import android.content.MutableContextWrapper
import android.net.Uri
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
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
import com.masdien.musemulti.android.data.BackupSummary
import com.masdien.musemulti.android.data.BridgeSnapshot
import com.masdien.musemulti.android.data.ConfigStore
import com.masdien.musemulti.android.data.DiscussionNotifyWorker
import com.masdien.musemulti.android.data.DriveBridgeProtocol
import com.masdien.musemulti.android.data.DriveOAuthClient
import com.masdien.musemulti.android.data.DrivePublicConfig
import com.masdien.musemulti.android.data.EncryptedTokenStore
import com.masdien.musemulti.android.data.MuseAutoApproveScript
import com.masdien.musemulti.android.data.MuseConstants
import com.masdien.musemulti.android.data.OAuthKeepAliveService
import com.masdien.musemulti.android.data.PromptSnippet
import com.masdien.musemulti.android.data.UpdateCheckResult
import com.masdien.musemulti.android.data.UpdateReleaseInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class AppDestination {
    ACCOUNTS,
    MUSE,
    DISCUSSION,
    SETTINGS,
}

data class FileChooserRequest(
    val callback: ValueCallback<Array<Uri>>,
    val params: WebChromeClient.FileChooserParams?,
)

class WebViewHostBridge {
    var onOpenExternalUrl: ((Uri) -> Unit)? = null
    var onPopupRequest: ((WebView) -> Unit)? = null
    var onPopupClose: (() -> Unit)? = null
    var onShowFileChooser: ((FileChooserRequest) -> Boolean)? = null
    var onDownloadRequest: ((url: String, mimeType: String?) -> Unit)? = null

    fun clear() {
        onOpenExternalUrl = null
        onPopupRequest = null
        onPopupClose = null
        onShowFileChooser = null
        onDownloadRequest = null
    }
}

data class MuseUiState(
    val destination: AppDestination = AppDestination.ACCOUNTS,
    val accounts: List<AccountItem> = emptyList(),
    val config: AppConfig = AppConfig(),
    val activeSlotId: String? = null,
    val activeCategoryId: String? = null,
    val selectedCategoryId: String? = null,
    val runtimeStatuses: Map<String, AccountRuntimeStatus> = emptyMap(),
    val multiProfileSupported: Boolean = false,
    val driveConfig: DrivePublicConfig = DrivePublicConfig(),
    val bridge: BridgeSnapshot? = null,
    val discussionLoading: Boolean = false,
    val discussionConnecting: Boolean = false,
    val pendingOAuthUrl: String = "",
    val discussionSending: Boolean = false,
    val discussionSearchQuery: String = "",
    val discussionFilterMemberId: String? = null,
    val discussionFilterToOwner: Boolean = false,
    val discussionFilterUnreadOnly: Boolean = false,
    val discussionError: String = "",
    val discussionUnreadCount: Int = 0,
    val driveSyncBusy: Boolean = false,
    val driveSyncFeedback: String = "",
    val pendingDriveSyncJson: String? = null,
    val pendingDriveSyncSummary: BackupSummary? = null,
    val updateState: AppUpdateState = AppUpdateState.Idle,
    val webViewCacheGeneration: Int = 0,
)

class MuseViewModel(application: Application) : AndroidViewModel(application) {
    private val store = ConfigStore(File(application.filesDir, "muse_config"))
    private val tokenStore = EncryptedTokenStore(application)
    private val updateManager = AppUpdateManager(application.cacheDir)
    private val driveClient = DriveOAuthClient(tokenStore)

    val webViewBridge = WebViewHostBridge()

    private val webViewCache = LinkedHashMap<String, WebView>(8, 0.75f, true)
    private val loadedSlots = mutableSetOf<String>()
    private val lastUrlsBySlot = mutableMapOf<String, String>()
    private var pendingFileChooserCallback: ValueCallback<Array<Uri>>? = null
    private var pollingJob: Job? = null
    private var oauthJob: Job? = null
    private var isAppForeground: Boolean = true
    private var lastSeenCounter: Int = 0
    private var lastAvailableUpdate: UpdateReleaseInfo? = null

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
        val initialCategory = cfg.lastActiveCategoryId?.takeIf { cid -> cfg.categories.any { it.id == cid } }

        _uiState.value = MuseUiState(
            accounts = accounts,
            config = cfg,
            activeSlotId = initialSlot,
            activeCategoryId = initialCategory,
            multiProfileSupported = multiProfile,
        )

        viewModelScope.launch(Dispatchers.IO) {
            val driveCfg = driveClient.getPublicConfig()
            val connected = driveClient.isConnected()
            _uiState.update { it.copy(driveConfig = driveCfg) }
            if (connected) {
                refreshDiscussion(silent = false)
                startPolling()
            }
            DiscussionNotifyWorker.syncSchedule(application, cfg.discussionNotificationsEnabled)
            checkForUpdates(force = false)
        }
    }

    fun getInitialUrlForSlot(slotId: String): String =
        lastUrlsBySlot[slotId]?.takeIf { it.startsWith("https://", ignoreCase = true) }
            ?: MuseConstants.MUSE_URL

    fun recordLastUrl(slotId: String, url: String?) {
        val clean = url?.trim().orEmpty()
        if (MuseAutoApproveScript.isEligibleMuseChatUrl(clean)) {
            lastUrlsBySlot[slotId] = clean
        }
    }

    fun markSlotPageFinished(slotId: String) {
        loadedSlots.add(slotId)
    }

    fun getOrCreateWebView(slotId: String, factory: () -> WebView): WebView {
        val wv = webViewCache.getOrPut(slotId) { factory() }
        onWebViewActivated(slotId)
        return wv
    }

    fun onWebViewActivated(slotId: String) {
        for ((sid, wv) in webViewCache) {
            if (sid != slotId) {
                wv.onPause()
            }
        }
        webViewCache[slotId]?.let { wv ->
            wv.onResume()
            wv.resumeTimers()
            if (slotId in loadedSlots) {
                syncAutoApproveForWebView(slotId, wv)
            }
        }
        evictInactiveWebViews(maxKeep = MAX_LIVE_WEBVIEWS, protectSlotId = slotId)
    }

    fun syncAutoApproveForWebView(slotId: String, webView: WebView?) {
        if (webView == null || slotId !in loadedSlots) return
        MuseAutoApproveScript.applyToWebView(webView, _uiState.value.config.autoApproveEnabled)
    }

    fun pauseAllWebViews() {
        webViewCache.values.forEach { wv -> wv.onPause() }
    }

    fun resumeActiveWebViewIfNeeded() {
        if (!isAppForeground || _uiState.value.destination != AppDestination.MUSE) return
        val activeSlot = _uiState.value.activeSlotId ?: return
        onWebViewActivated(activeSlot)
    }

    fun trimInactiveWebViews(keepCount: Int) {
        val protected = if (_uiState.value.destination == AppDestination.MUSE) {
            _uiState.value.activeSlotId
        } else {
            null
        }
        evictInactiveWebViews(maxKeep = keepCount, protectSlotId = protected)
    }

    private fun evictInactiveWebViews(maxKeep: Int, protectSlotId: String?) {
        val floor = maxKeep.coerceAtLeast(if (protectSlotId != null) 1 else 0)
        val evictedIds = mutableListOf<String>()
        while (webViewCache.size > floor) {
            val victimKey = webViewCache.keys.firstOrNull { it != protectSlotId } ?: break
            val victim = webViewCache.remove(victimKey) ?: break
            recordLastUrl(victimKey, victim.url)
            (victim.parent as? ViewGroup)?.removeView(victim)
            victim.onPause()
            victim.stopLoading()
            victim.destroy()
            evictedIds.add(victimKey)
        }
        if (evictedIds.isNotEmpty()) {
            loadedSlots.removeAll(evictedIds.toSet())
            _uiState.update { st ->
                val nextStatuses = st.runtimeStatuses.toMutableMap()
                for (id in evictedIds) {
                    nextStatuses[id] = AccountRuntimeStatus.Unloaded
                }
                st.copy(
                    runtimeStatuses = nextStatuses,
                    webViewCacheGeneration = st.webViewCacheGeneration + 1,
                )
            }
        }
    }

    fun detachActivityContext(appContext: Context) {
        webViewCache.values.forEach { wv ->
            (wv.context as? MutableContextWrapper)?.baseContext = appContext
        }
    }

    fun replacePendingFileChooserCallback(callback: ValueCallback<Array<Uri>>) {
        pendingFileChooserCallback?.onReceiveValue(null)
        pendingFileChooserCallback = callback
    }

    fun consumePendingFileChooserCallback(): ValueCallback<Array<Uri>>? {
        val cb = pendingFileChooserCallback
        pendingFileChooserCallback = null
        return cb
    }

    fun cancelPendingFileChooserCallback() {
        pendingFileChooserCallback?.onReceiveValue(null)
        pendingFileChooserCallback = null
    }

    fun updateRuntimeStatus(slotId: String, status: AccountRuntimeStatus) {
        _uiState.update { st ->
            st.copy(runtimeStatuses = st.runtimeStatuses + (slotId to status))
        }
    }

    fun reloadWebView(slotId: String) {
        val wv = webViewCache[slotId]
        if (wv != null) {
            loadedSlots.remove(slotId)
            updateRuntimeStatus(slotId, AccountRuntimeStatus.Loading)
            wv.reload()
        }
    }

    fun setDestination(dest: AppDestination) {
        val prevDest = _uiState.value.destination
        if (prevDest == AppDestination.MUSE && dest != AppDestination.MUSE) {
            pauseAllWebViews()
        }
        _uiState.update { st ->
            val clearUnread = if (dest == AppDestination.DISCUSSION) 0 else st.discussionUnreadCount
            st.copy(destination = dest, discussionUnreadCount = clearUnread)
        }
        if (prevDest != dest && isAppForeground && (dest == AppDestination.DISCUSSION || prevDest == AppDestination.DISCUSSION)) {
            viewModelScope.launch {
                val connected = withContext(Dispatchers.IO) { driveClient.isConnected() }
                if (connected && isAppForeground) {
                    startPolling()
                }
            }
        }
    }

    fun openAccountInMuse(slotId: String, categoryId: String? = null) {
        val updatedCfg = store.setLastActiveSelection(slotId, categoryId)
        _uiState.update { st ->
            st.copy(
                config = updatedCfg,
                activeSlotId = updatedCfg.lastActiveSlotId ?: slotId,
                activeCategoryId = updatedCfg.lastActiveCategoryId,
                destination = AppDestination.MUSE,
            )
        }
    }

    fun toggleCategoryCollapsed(categoryId: String) {
        if (store.toggleCategoryCollapsed(categoryId)) {
            refreshStoreState()
        }
    }

    fun openMemberAccount(memberId: String) {
        val member = DriveBridgeProtocol.PARTICIPANT_BY_ID[memberId] ?: return
        if (member.isOwner) return
        val matched = DriveBridgeProtocol.findMatchingAccountForMember(member, _uiState.value.accounts)
        if (matched != null) {
            openAccountInMuse(matched.slotId)
        } else {
            _snackbarEvents.tryEmit(
                "Tambahkan akun Muse '${member.name}' (${member.role}) di tab Akun untuk membuka sesi.",
            )
        }
    }

    // ---- Accounts & Categories ----

    private fun refreshStoreState() {
        val accounts = store.loadAccounts()
        val cfg = store.getConfig()
        _uiState.update { st ->
            val nextActive = st.activeSlotId?.takeIf { sid -> accounts.any { it.slotId == sid } }
                ?: accounts.firstOrNull()?.slotId
            val nextActiveCat = st.activeCategoryId?.takeIf { cid -> cfg.categories.any { it.id == cid } }
            st.copy(
                accounts = accounts,
                config = cfg,
                activeSlotId = nextActive,
                activeCategoryId = nextActiveCat,
            )
        }
    }

    fun showMessage(message: String) {
        _snackbarEvents.tryEmit(message)
    }

    fun addAccount(
        name: String,
        email: String,
        note: String,
        colorIndex: Int,
        categoryIds: List<String> = emptyList(),
    ) {
        val res = store.addAccount(name, email, note, colorIndex)
        res.onSuccess { created ->
            for (catId in categoryIds) {
                store.setAccountCategory(created.slotId, catId, true)
            }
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

        loadedSlots.remove(slotId)
        lastUrlsBySlot.remove(slotId)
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

    fun renameCategory(categoryId: String, newName: String, parentId: String?) {
        if (store.renameCategory(categoryId, newName, parentId, updateParent = true)) {
            refreshStoreState()
            _snackbarEvents.tryEmit("Kategori diperbarui.")
        } else {
            _snackbarEvents.tryEmit("Nama atau induk kategori tidak valid.")
        }
    }

    fun moveCategoryOrder(categoryId: String, delta: Int) {
        if (store.moveCategoryOrder(categoryId, delta)) {
            refreshStoreState()
        }
    }

    fun setCategoryMembers(categoryId: String, slotIds: List<String>) {
        if (store.setCategoryMembers(categoryId, slotIds)) {
            refreshStoreState()
            _snackbarEvents.tryEmit("Anggota kategori diperbarui.")
        }
    }

    fun moveAccountOrder(slotId: String, delta: Int, categoryId: String?) {
        if (store.moveAccount(slotId, delta, categoryId)) {
            refreshStoreState()
        }
    }

    fun reorderAccounts(orderedSlotIds: List<String>, categoryId: String?) {
        if (store.reorderAccounts(orderedSlotIds, categoryId)) {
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
                    lastAvailableUpdate = res.info
                    val cachedApk = updateManager.findCachedApk(
                        version = res.info.version,
                        expectedSizeBytes = res.info.apkSizeBytes,
                        expectedSha256 = res.info.expectedSha256,
                    )?.takeIf { file ->
                        val ok = runCatching {
                            AppUpdateManager.verifyApkArchive(getApplication(), file)
                        }.isSuccess
                        if (!ok) runCatching { file.delete() }
                        ok
                    }
                    if (cachedApk != null) {
                        _uiState.update {
                            it.copy(updateState = AppUpdateState.ReadyToInstall(res.info, cachedApk.absolutePath))
                        }
                        _snackbarEvents.tryEmit("Update ${res.info.tag} siap dipasang di Setelan.")
                    } else {
                        _uiState.update { it.copy(updateState = AppUpdateState.Available(res.info)) }
                        _snackbarEvents.tryEmit("Update tersedia: ${res.info.tag}")
                    }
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
        val info = (_uiState.value.updateState as? AppUpdateState.Available)?.info
            ?: lastAvailableUpdate
            ?: return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    updateState = AppUpdateState.Downloading(
                        info = info,
                        progressPct = 0,
                        downloadedBytes = 0L,
                        totalBytes = info.apkSizeBytes,
                    ),
                )
            }
            runCatching {
                updateManager.downloadApk(
                    info = info,
                    verifyPackage = { file ->
                        AppUpdateManager.verifyApkArchive(getApplication(), file)
                    },
                ) { pct, downloaded, total ->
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

    // ---- Ruang Diskusi Google Drive (BRIDGE.json) ----

    fun setAppForeground(foreground: Boolean) {
        if (isAppForeground == foreground) return
        isAppForeground = foreground
        if (!foreground) {
            pollingJob?.cancel()
            pollingJob = null
            pauseAllWebViews()
        } else {
            resumeActiveWebViewIfNeeded()
            viewModelScope.launch {
                val connected = withContext(Dispatchers.IO) { driveClient.isConnected() }
                if (connected && isAppForeground) {
                    refreshDiscussion(silent = true)
                    startPolling()
                }
            }
        }
    }

    private fun startPolling() {
        pollingJob?.cancel()
        if (!isAppForeground) return
        pollingJob = viewModelScope.launch {
            while (isActive) {
                val intervalMs = if (_uiState.value.destination == AppDestination.DISCUSSION) {
                    POLL_ACTIVE_DISCUSSION_MS
                } else {
                    POLL_BACKGROUND_TAB_MS
                }
                delay(intervalMs)
                val connected = withContext(Dispatchers.IO) { driveClient.isConnected() }
                if (connected && isAppForeground) {
                    refreshDiscussion(silent = true)
                }
            }
        }
    }

    fun importDriveCredentialsJson(rawText: String) {
        runCatching {
            driveClient.importCredentialsJson(rawText)
        }.onSuccess { cfg ->
            _uiState.update { it.copy(driveConfig = cfg, discussionError = "") }
            _snackbarEvents.tryEmit("credentials.json dimuat (${cfg.clientIdMasked}). Ketuk Hubungkan Google Drive.")
        }.onFailure { err ->
            val msg = err.message ?: "Gagal membaca credentials.json."
            _uiState.update { it.copy(discussionError = msg) }
            _snackbarEvents.tryEmit(msg)
        }
    }

    fun saveDriveManualConfig(fileId: String, clientId: String, clientSecret: String) {
        runCatching {
            driveClient.saveManualConfig(fileId, clientId, clientSecret)
        }.onSuccess { cfg ->
            _uiState.update { it.copy(driveConfig = cfg, discussionError = "") }
            _snackbarEvents.tryEmit("Pengaturan Google Drive disimpan.")
        }.onFailure { err ->
            val msg = err.message ?: "Pengaturan Google Drive tidak valid."
            _uiState.update { it.copy(discussionError = msg) }
            _snackbarEvents.tryEmit(msg)
        }
    }

    fun connectGoogleDrive(onAuthUrlReady: (String) -> Unit) {
        if (_uiState.value.discussionConnecting) return
        oauthJob?.cancel()
        oauthJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    discussionConnecting = true,
                    pendingOAuthUrl = "",
                    discussionError = "",
                )
            }
            try {
                OAuthKeepAliveService.start(getApplication())
                val cfg = driveClient.connectOAuth { authUrl ->
                    _uiState.update { it.copy(pendingOAuthUrl = authUrl) }
                    onAuthUrlReady(authUrl)
                }
                _uiState.update {
                    it.copy(
                        discussionConnecting = false,
                        pendingOAuthUrl = "",
                        driveConfig = cfg,
                    )
                }
                refreshDiscussion(silent = false)
                startPolling()
                _snackbarEvents.tryEmit(
                    "Google Drive terhubung (${cfg.email.ifEmpty { "Akun Google" }}).",
                )
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        discussionConnecting = false,
                        pendingOAuthUrl = "",
                    )
                }
                _snackbarEvents.tryEmit("Login Google dibatalkan.")
            } catch (err: Throwable) {
                _uiState.update {
                    it.copy(
                        discussionConnecting = false,
                        pendingOAuthUrl = "",
                        driveConfig = driveClient.getPublicConfig(),
                        discussionError = err.message ?: "Gagal menghubungkan ke Google Drive.",
                    )
                }
            } finally {
                OAuthKeepAliveService.stop(getApplication())
            }
        }
    }

    fun cancelGoogleDriveConnect() {
        oauthJob?.cancel()
        oauthJob = null
        OAuthKeepAliveService.stop(getApplication())
        _uiState.update {
            it.copy(
                discussionConnecting = false,
                pendingOAuthUrl = "",
            )
        }
    }

    fun disconnectGoogleDrive() {
        pollingJob?.cancel()
        pollingJob = null
        lastSeenCounter = 0
        val cfg = driveClient.disconnect()
        _uiState.update {
            it.copy(
                driveConfig = cfg,
                bridge = null,
                discussionError = "",
                discussionUnreadCount = 0,
            )
        }
        _snackbarEvents.tryEmit("Koneksi Google Drive diputuskan.")
    }

    fun refreshDiscussion(silent: Boolean = false) {
        viewModelScope.launch {
            val connected = withContext(Dispatchers.IO) { driveClient.isConnected() }
            if (!connected) return@launch
            if (!silent) {
                _uiState.update { it.copy(discussionLoading = true, discussionError = "") }
            }
            runCatching {
                driveClient.fetchBridge()
            }.onSuccess { snapshot ->
                val pubCfg = withContext(Dispatchers.IO) { driveClient.getPublicConfig() }
                _uiState.update { st ->
                    val newMsgs = if (lastSeenCounter > 0 && snapshot.counter > lastSeenCounter) {
                        snapshot.counter - lastSeenCounter
                    } else {
                        0
                    }
                    lastSeenCounter = snapshot.counter
                    val nextUnread = if (st.destination == AppDestination.DISCUSSION) {
                        DiscussionNotifyWorker.markSeenCounter(getApplication(), snapshot.counter)
                        0
                    } else {
                        st.discussionUnreadCount + newMsgs
                    }
                    val unchanged = silent &&
                        st.driveConfig == pubCfg &&
                        st.bridge != null &&
                        st.bridge.counter == snapshot.counter &&
                        st.bridge.messages.size == snapshot.messages.size &&
                        st.bridge.readPositions == snapshot.readPositions &&
                        st.discussionUnreadCount == nextUnread &&
                        !st.discussionLoading &&
                        st.discussionError.isEmpty()
                    if (unchanged) {
                        return@update st
                    }
                    st.copy(
                        driveConfig = pubCfg,
                        bridge = snapshot,
                        discussionLoading = false,
                        discussionError = "",
                        discussionUnreadCount = nextUnread,
                    )
                }
            }.onFailure { err ->
                if (!silent) {
                    val pubCfg = withContext(Dispatchers.IO) { driveClient.getPublicConfig() }
                    _uiState.update {
                        it.copy(
                            discussionLoading = false,
                            driveConfig = pubCfg,
                            discussionError = err.message ?: "Gagal memuat BRIDGE.json.",
                        )
                    }
                }
            }
        }
    }

    fun sendDiscussionMessage(to: String, kind: String, text: String) {
        if (!driveClient.isConnected() || _uiState.value.discussionSending) return
        viewModelScope.launch {
            _uiState.update { it.copy(discussionSending = true, discussionError = "") }
            runCatching {
                driveClient.sendMessage(
                    from = "owner",
                    to = to,
                    kind = kind,
                    text = text,
                )
            }.onSuccess { (_, nextSnapshot) ->
                lastSeenCounter = nextSnapshot.counter
                _uiState.update {
                    it.copy(
                        discussionSending = false,
                        bridge = nextSnapshot,
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        discussionSending = false,
                        discussionError = err.message ?: "Gagal mengirim pesan ke Google Drive.",
                    )
                }
            }
        }
    }

    fun setDiscussionSearchQuery(q: String) {
        _uiState.update { it.copy(discussionSearchQuery = q) }
    }

    fun setDiscussionFilterMember(memberId: String?) {
        _uiState.update { it.copy(discussionFilterMemberId = memberId) }
    }

    fun toggleDiscussionFilterToOwner() {
        _uiState.update { it.copy(discussionFilterToOwner = !it.discussionFilterToOwner) }
    }

    fun toggleDiscussionFilterUnreadOnly() {
        _uiState.update { it.copy(discussionFilterUnreadOnly = !it.discussionFilterUnreadOnly) }
    }

    // ---- Snippets / Prompt Cepat ----

    fun addSnippet(title: String, body: String, tag: String = "") {
        store.addSnippet(title, body, tag).onSuccess { created ->
            refreshStoreState()
            _snackbarEvents.tryEmit("Prompt '${created.title}' ditambahkan.")
        }.onFailure { err ->
            _snackbarEvents.tryEmit(err.message ?: "Gagal menyimpan prompt.")
        }
    }

    fun updateSnippet(id: String, title: String, body: String, tag: String = "") {
        if (store.updateSnippet(id, title, body, tag)) {
            refreshStoreState()
            _snackbarEvents.tryEmit("Prompt diperbarui.")
        } else {
            _snackbarEvents.tryEmit("Judul dan isi prompt wajib diisi.")
        }
    }

    fun deleteSnippet(id: String) {
        if (store.deleteSnippet(id)) {
            refreshStoreState()
            _snackbarEvents.tryEmit("Prompt dihapus.")
        }
    }

    // ---- Toggles Keamanan & Notifikasi ----

    fun setAppLockEnabled(enabled: Boolean) {
        store.setAppLockEnabled(enabled)
        refreshStoreState()
        _snackbarEvents.tryEmit(
            if (enabled) "Kunci aplikasi (Sidik Jari / PIN) diaktifkan." else "Kunci aplikasi dimatikan.",
        )
    }

    fun setDiscussionNotificationsEnabled(enabled: Boolean) {
        store.setDiscussionNotificationsEnabled(enabled)
        DiscussionNotifyWorker.syncSchedule(getApplication(), enabled)
        _uiState.value.bridge?.let { snap ->
            if (enabled) DiscussionNotifyWorker.markSeenCounter(getApplication(), snap.counter)
        }
        refreshStoreState()
        _snackbarEvents.tryEmit(
            if (enabled) "Notifikasi Ruang Diskusi diaktifkan (cek latar belakang)." else "Notifikasi Ruang Diskusi dimatikan.",
        )
    }

    fun setAutoApproveEnabled(enabled: Boolean) {
        store.setAutoApproveEnabled(enabled)
        refreshStoreState()
        for ((sid, wv) in webViewCache) {
            if (sid in loadedSlots) {
                MuseAutoApproveScript.applyToWebView(wv, enabled)
            }
        }
        _snackbarEvents.tryEmit(
            if (enabled) {
                "Auto Approve ON — tombol Allow/Always Allow di chat Muse.ai otomatis disetujui."
            } else {
                "Auto Approve OFF."
            },
        )
    }

    // ---- Sinkronisasi Konfigurasi Google Drive (Terpisah dari Sesi) ----

    fun uploadConfigToDrive() {
        if (!driveClient.isConnected() || _uiState.value.driveSyncBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(driveSyncBusy = true, driveSyncFeedback = "") }
            runCatching {
                val payload = exportConfigBackup()
                driveClient.uploadConfigSyncJson(payload)
            }.onSuccess {
                val msg = "Konfigurasi akun, kategori & prompt berhasil diunggah ke Google Drive."
                _uiState.update { it.copy(driveSyncBusy = false, driveSyncFeedback = msg) }
                _snackbarEvents.tryEmit(msg)
            }.onFailure { err ->
                val msg = err.message ?: "Gagal mengunggah konfigurasi ke Google Drive."
                _uiState.update { it.copy(driveSyncBusy = false, driveSyncFeedback = msg) }
                _snackbarEvents.tryEmit(msg)
            }
        }
    }

    fun fetchConfigFromDriveForPreview() {
        if (!driveClient.isConnected() || _uiState.value.driveSyncBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(driveSyncBusy = true, driveSyncFeedback = "") }
            runCatching {
                driveClient.downloadConfigSyncJson()
            }.onSuccess { rawJson ->
                if (rawJson == null) {
                    val msg = "Belum ada file sinkronisasi di Google Drive. Ketuk 'Simpan ke Drive' dari perangkat asal lebih dulu."
                    _uiState.update { it.copy(driveSyncBusy = false, driveSyncFeedback = msg) }
                    _snackbarEvents.tryEmit(msg)
                    return@onSuccess
                }
                when (val parsed = store.parseConfigBackup(rawJson)) {
                    is BackupParseResult.Success -> {
                        _uiState.update {
                            it.copy(
                                driveSyncBusy = false,
                                pendingDriveSyncJson = rawJson,
                                pendingDriveSyncSummary = parsed.summary,
                            )
                        }
                    }
                    is BackupParseResult.Failure -> {
                        _uiState.update {
                            it.copy(driveSyncBusy = false, driveSyncFeedback = parsed.error)
                        }
                        _snackbarEvents.tryEmit(parsed.error)
                    }
                }
            }.onFailure { err ->
                val msg = err.message ?: "Gagal menarik konfigurasi dari Google Drive."
                _uiState.update { it.copy(driveSyncBusy = false, driveSyncFeedback = msg) }
                _snackbarEvents.tryEmit(msg)
            }
        }
    }

    fun confirmApplyDriveConfigSync() {
        val raw = _uiState.value.pendingDriveSyncJson ?: return
        _uiState.update {
            it.copy(
                pendingDriveSyncJson = null,
                pendingDriveSyncSummary = null,
                driveSyncFeedback = "Konfigurasi berhasil disinkronkan dari Google Drive.",
            )
        }
        applyConfigBackupImport(raw)
    }

    fun dismissDriveConfigPreview() {
        _uiState.update {
            it.copy(
                pendingDriveSyncJson = null,
                pendingDriveSyncSummary = null,
            )
        }
    }

    override fun onCleared() {
        pollingJob?.cancel()
        oauthJob?.cancel()
        OAuthKeepAliveService.stop(getApplication())
        cancelPendingFileChooserCallback()
        webViewBridge.clear()
        webViewCache.values.forEach { wv ->
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.onPause()
            wv.stopLoading()
            wv.destroy()
        }
        webViewCache.clear()
        loadedSlots.clear()
        lastUrlsBySlot.clear()
        super.onCleared()
    }

    companion object {
        private const val MAX_LIVE_WEBVIEWS = 4
        private const val POLL_ACTIVE_DISCUSSION_MS = 20_000L
        private const val POLL_BACKGROUND_TAB_MS = 90_000L
    }
}

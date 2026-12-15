package com.masdien.musemulti.android.ui.screens

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.MutableContextWrapper
import android.net.Uri
import android.os.Message
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.MimeTypeMap
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.masdien.musemulti.android.AppDestination
import com.masdien.musemulti.android.FileChooserRequest
import com.masdien.musemulti.android.MuseViewModel
import com.masdien.musemulti.android.WebViewHostBridge
import com.masdien.musemulti.android.data.AccountItem
import com.masdien.musemulti.android.data.AccountRuntimeStatus
import com.masdien.musemulti.android.data.AppConfig
import com.masdien.musemulti.android.data.AppUpdateState
import com.masdien.musemulti.android.data.CategoryItem
import com.masdien.musemulti.android.data.ConfigStore
import com.masdien.musemulti.android.data.MuseConstants
import kotlin.math.roundToInt

private val MUSE_CANVAS_DARK = Color(0xFF121212)
private val DOCK_BTN_BG = Color(0xE8181B22)
private val DOCK_PANEL_BG = Color(0xF516181F)
private val DOCK_TILE_BG = Color(0xFF1F232C)
private val DOCK_BORDER = Color(0x2BFFFFFF)
private val DOCK_TEXT_PRIMARY = Color(0xFFF5F7FA)
private val DOCK_TEXT_SECONDARY = Color(0xFF9AA0AE)
private val DOCK_GREEN = Color(0xFF34C759)

private val ALLOWED_REMOTE_HOSTS = setOf(
    "muse.ai",
    "meta.ai",
    "auth.meta.com",
    "accountscenter.meta.com",
    "accounts.google.com",
    "oauth2.googleapis.com",
    "apis.google.com",
    "myaccount.google.com",
    "consent.google.com",
    "gds.google.com",
    "www.google.com",
    "accounts.youtube.com",
    "appleid.apple.com",
    "github.com",
    "login.microsoftonline.com",
    "login.live.com",
    "challenges.cloudflare.com",
)

private fun isAllowedRemoteHost(host: String): Boolean {
    val clean = host.trim().lowercase()
    if (clean.isEmpty()) return false
    if (clean in ALLOWED_REMOTE_HOSTS) return true
    return clean.endsWith(".muse.ai") ||
        clean.endsWith(".meta.com") ||
        clean.endsWith(".google.com") ||
        clean.endsWith(".googleusercontent.com") ||
        clean.endsWith(".gstatic.com")
}

private fun handleWebViewNavigation(
    bridge: WebViewHostBridge,
    request: WebResourceRequest?,
): Boolean {
    val url = request?.url ?: return true
    val scheme = url.scheme.orEmpty().lowercase()
    if (scheme != "https") return true
    val host = url.host.orEmpty()
    if (isAllowedRemoteHost(host)) return false
    bridge.onOpenExternalUrl?.invoke(url)
    return true
}

private fun normalizeAcceptMimeTypes(acceptTypes: Array<String>?): List<String> {
    if (acceptTypes == null) return emptyList()
    val mimeMap = MimeTypeMap.getSingleton()
    val out = LinkedHashSet<String>()
    for (raw in acceptTypes) {
        for (part in raw.split(',')) {
            val token = part.trim().lowercase()
            if (token.isEmpty()) continue
            if (token == "*/*" || token == "*") return listOf("*/*")
            if (token.contains('/')) {
                out.add(token)
            } else {
                val ext = token.removePrefix(".")
                val resolved = mimeMap.getMimeTypeFromExtension(ext)
                if (!resolved.isNullOrBlank()) out.add(resolved)
            }
        }
    }
    return out.toList()
}

private fun buildFileChooserIntent(params: WebChromeClient.FileChooserParams?): Intent {
    val mimeTypes = normalizeAcceptMimeTypes(params?.acceptTypes)
    val allowMultiple = params?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
    return Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (allowMultiple) {
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        when {
            mimeTypes.isEmpty() || mimeTypes.contains("*/*") -> type = "*/*"
            mimeTypes.size == 1 -> type = mimeTypes.first()
            else -> {
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes.toTypedArray())
            }
        }
    }
}

private fun extractSelectedFileUris(resultCode: Int, data: Intent?): Array<Uri>? {
    if (resultCode != Activity.RESULT_OK || data == null) return null
    val clip = data.clipData
    if (clip != null && clip.itemCount > 0) {
        val uris = ArrayList<Uri>(clip.itemCount)
        for (i in 0 until clip.itemCount) {
            clip.getItemAt(i)?.uri?.let { uris.add(it) }
        }
        if (uris.isNotEmpty()) return uris.toTypedArray()
    }
    data.data?.let { single ->
        return arrayOf(single)
    }
    return WebChromeClient.FileChooserParams.parseResult(resultCode, data)
}

private fun ensureWebViewInputFocus(webView: WebView) {
    webView.isFocusable = true
    webView.isFocusableInTouchMode = true
    (webView.parent as? ViewGroup)?.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
    webView.onResume()
    webView.resumeTimers()
    if (!webView.hasFocus()) {
        webView.requestFocus()
    }
}

private fun hideKeyboardForView(view: View) {
    val imm = view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
    val token = view.windowToken ?: return
    imm.hideSoftInputFromWindow(token, 0)
}

@SuppressLint("ClickableViewAccessibility")
private fun attachPassiveTouchFocusHandler(webView: WebView) {
    webView.isFocusable = true
    webView.isFocusableInTouchMode = true
    webView.setOnTouchListener { view, event ->
        if (event.actionMasked == MotionEvent.ACTION_DOWN && !view.hasFocus()) {
            view.requestFocus()
        }
        false
    }
}

private fun accountAvatarColor(account: AccountItem, fallbackIndex: Int): Color {
    val idx = if (account.colorIndex in MuseConstants.AVATAR_COLORS.indices) {
        account.colorIndex
    } else {
        fallbackIndex.mod(MuseConstants.AVATAR_COLORS.size)
    }
    return Color(MuseConstants.AVATAR_COLORS[idx])
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MuseWorkspaceScreen(
    vm: MuseViewModel,
    accounts: List<AccountItem>,
    activeSlotId: String?,
    activeCategoryId: String?,
    config: AppConfig,
    runtimeStatuses: Map<String, AccountRuntimeStatus>,
    multiProfileSupported: Boolean,
    discussionUnreadCount: Int,
    updateState: AppUpdateState,
    webViewCacheGeneration: Int = 0,
) {
    val context = LocalContext.current
    val activeSlot = activeSlotId
    val activeIndex = accounts.indexOfFirst { it.slotId == activeSlot }.coerceAtLeast(0)
    val activeAcc = accounts.firstOrNull { it.slotId == activeSlot }
    var popupWebView by remember { mutableStateOf<WebView?>(null) }
    var showQuickSwitcher by rememberSaveable { mutableStateOf(false) }
    var showSnippetsSheet by rememberSaveable { mutableStateOf(false) }
    var multiProfileBannerDismissed by rememberSaveable { mutableStateOf(false) }

    val fileUploadLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val callback = vm.consumePendingFileChooserCallback() ?: return@rememberLauncherForActivityResult
        callback.onReceiveValue(extractSelectedFileUris(result.resultCode, result.data))
    }

    DisposableEffect(context, vm) {
        vm.webViewBridge.onOpenExternalUrl = { uri ->
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
        }
        vm.webViewBridge.onPopupRequest = { popup ->
            popupWebView = popup
        }
        vm.webViewBridge.onPopupClose = {
            popupWebView = null
        }
        vm.webViewBridge.onShowFileChooser = { req ->
            vm.replacePendingFileChooserCallback(req.callback)
            val intent = buildFileChooserIntent(req.params)
            runCatching {
                fileUploadLauncher.launch(intent)
                true
            }.getOrElse {
                vm.cancelPendingFileChooserCallback()
                vm.showMessage("Tidak dapat membuka pemilih file untuk upload.")
                false
            }
        }
        vm.webViewBridge.onDownloadRequest = { url, _ ->
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }.onFailure {
                vm.showMessage("Gagal membuka tautan unduhan file.")
            }
        }

        onDispose {
            vm.webViewBridge.clear()
            val activity = context as? Activity
            if (activity != null && (activity.isChangingConfigurations || activity.isFinishing)) {
                vm.detachActivityContext(context.applicationContext)
            }
        }
    }

    val activeWebView = if (activeAcc != null) {
        remember(activeAcc.slotId, webViewCacheGeneration) {
            vm.getOrCreateWebView(activeAcc.slotId) {
                createConfiguredWebView(
                    context = context,
                    slotId = activeAcc.slotId,
                    initialUrl = vm.getInitialUrlForSlot(activeAcc.slotId),
                    bridge = vm.webViewBridge,
                    onUrlCommitted = { url -> vm.recordLastUrl(activeAcc.slotId, url) },
                    onPageReady = { wv ->
                        vm.markSlotPageFinished(activeAcc.slotId)
                        vm.syncAutoApproveForWebView(activeAcc.slotId, wv)
                    },
                    onStatus = { status -> vm.updateRuntimeStatus(activeAcc.slotId, status) },
                )
            }
        }
    } else {
        null
    }

    BackHandler(enabled = activeAcc != null) {
        if (activeWebView?.canGoBack() == true) {
            activeWebView.goBack()
        } else {
            vm.setDestination(AppDestination.ACCOUNTS)
        }
    }

    DisposableEffect(activeAcc?.slotId, activeWebView) {
        if (activeAcc != null && activeWebView != null) {
            vm.onWebViewActivated(activeAcc.slotId)
            val wrapper = activeWebView.context as? MutableContextWrapper
            if (wrapper != null && wrapper.baseContext !== context) {
                wrapper.baseContext = context
            }
            if (!showQuickSwitcher && !showSnippetsSheet && popupWebView == null) {
                activeWebView.post { ensureWebViewInputFocus(activeWebView) }
            }
        }
        onDispose {
            if (activeWebView != null) {
                hideKeyboardForView(activeWebView)
                activeWebView.onPause()
            }
        }
    }

    LaunchedEffect(showQuickSwitcher, showSnippetsSheet, popupWebView, activeWebView) {
        if (!showQuickSwitcher && !showSnippetsSheet && popupWebView == null && activeWebView != null) {
            activeWebView.post { ensureWebViewInputFocus(activeWebView) }
        }
    }

    LaunchedEffect(config.autoApproveEnabled, activeAcc?.slotId, activeWebView) {
        if (activeAcc != null && activeWebView != null) {
            vm.syncAutoApproveForWebView(activeAcc.slotId, activeWebView)
        }
    }

    if (activeAcc == null || activeWebView == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "Belum ada akun Muse. Tambahkan atau impor akun di tab Akun / Setelan.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    } else {
        val rt = runtimeStatuses[activeAcc.slotId] ?: AccountRuntimeStatus.Unloaded
        val pillColor = accountAvatarColor(activeAcc, activeIndex)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MUSE_CANVAS_DARK)
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding(),
            ) {
                key(activeAcc.slotId) {
                    AndroidView(
                        factory = { _ ->
                            val wrapper = activeWebView.context as? MutableContextWrapper
                            if (wrapper != null && wrapper.baseContext !== context) {
                                wrapper.baseContext = context
                            }
                            (activeWebView.parent as? ViewGroup)?.removeView(activeWebView)
                            activeWebView.isFocusable = true
                            activeWebView.isFocusableInTouchMode = true
                            activeWebView.post {
                                (activeWebView.parent as? ViewGroup)?.descendantFocusability =
                                    ViewGroup.FOCUS_AFTER_DESCENDANTS
                                ensureWebViewInputFocus(activeWebView)
                            }
                            activeWebView
                        },
                        update = { view ->
                            val wrapper = view.context as? MutableContextWrapper
                            if (wrapper != null && wrapper.baseContext !== context) {
                                wrapper.baseContext = context
                            }
                            if (!view.isFocusable) view.isFocusable = true
                            if (!view.isFocusableInTouchMode) view.isFocusableInTouchMode = true
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                if (rt is AccountRuntimeStatus.Loading) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .align(Alignment.TopCenter),
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter),
                ) {
                    if (!multiProfileSupported && !multiProfileBannerDismissed) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.95f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Perbarui Android System WebView agar isolasi Multi-Profile berjalan penuh.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = { multiProfileBannerDismissed = true },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Tutup peringatan",
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }

                    if (rt is AccountRuntimeStatus.Error) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = "Gagal memuat halaman: ${rt.message}. Sesi akun lain tetap aman.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f),
                                )
                                Button(
                                    onClick = { vm.reloadWebView(activeAcc.slotId) },
                                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                                ) {
                                    Text("Muat Ulang")
                                }
                            }
                        }
                    }
                }
            }

            FloatingAccountPillOverlay(
                name = activeAcc.name,
                color = pillColor,
                hasUnread = discussionUnreadCount > 0,
                autoApproveEnabled = config.autoApproveEnabled,
                savedPosition = config.pillPosition,
                onSavePosition = vm::savePillPosition,
                onOpenMenu = { showQuickSwitcher = true },
            )
        }
    }

    if (showQuickSwitcher && activeAcc != null) {
        val updateNotice = when (val upd = updateState) {
            is AppUpdateState.Available -> "Update ${upd.info.tag} tersedia — buka Setelan"
            is AppUpdateState.ReadyToInstall -> "Update ${upd.info.tag} siap dipasang — buka Setelan"
            else -> null
        }
        val orderedAccounts = remember(accounts, config) {
            ConfigStore.orderedAccounts(accounts, config, null)
        }
        val orderedCategories = remember(config.categories) {
            ConfigStore.orderedCategoriesFlat(config.categories)
        }
        FloatingDockDialog(
            activeAccount = activeAcc,
            activeIndex = activeIndex,
            activeCategoryId = activeCategoryId,
            accounts = orderedAccounts,
            config = config,
            orderedCategories = orderedCategories,
            runtimeStatuses = runtimeStatuses,
            unreadDiscussion = discussionUnreadCount,
            updateNotice = updateNotice,
            onDismiss = { showQuickSwitcher = false },
            onReload = {
                vm.reloadWebView(activeAcc.slotId)
                showQuickSwitcher = false
            },
            onOpenBrowser = {
                val url = activeWebView?.url?.takeIf { it.startsWith("https://") } ?: MuseConstants.MUSE_URL
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                showQuickSwitcher = false
            },
            onToggleAutoApprove = {
                vm.setAutoApproveEnabled(!config.autoApproveEnabled)
            },
            onNavigate = { dest ->
                showQuickSwitcher = false
                vm.setDestination(dest)
            },
            onOpenSnippets = {
                showQuickSwitcher = false
                showSnippetsSheet = true
            },
            onSelectAccount = { slotId, catId ->
                showQuickSwitcher = false
                vm.openAccountInMuse(slotId, catId)
            },
        )
    }

    if (showSnippetsSheet) {
        ModalBottomSheet(onDismissRequest = { showSnippetsSheet = false }) {
            SnippetsSheetContent(
                snippets = config.snippets,
                onAddSnippet = vm::addSnippet,
                onUpdateSnippet = vm::updateSnippet,
                onDeleteSnippet = vm::deleteSnippet,
                onCopyToast = { msg ->
                    vm.showMessage(msg)
                    showSnippetsSheet = false
                },
            )
        }
    }

    popupWebView?.let { popup ->
        AlertDialog(
            onDismissRequest = {
                popup.destroy()
                popupWebView = null
            },
            title = { Text("Autentikasi Akun") },
            text = {
                Box(modifier = Modifier.fillMaxWidth().height(420.dp)) {
                    AndroidView(
                        factory = { popup },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    popup.destroy()
                    popupWebView = null
                }) {
                    Text("Tutup")
                }
            },
        )
    }
}

@Composable
private fun FloatingAccountPillOverlay(
    name: String,
    color: Color,
    hasUnread: Boolean,
    autoApproveEnabled: Boolean,
    savedPosition: com.masdien.musemulti.android.data.PillPositionConfig,
    onSavePosition: (Float, Float) -> Unit,
    onOpenMenu: () -> Unit,
) {
    val density = LocalDensity.current
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var pillSize by remember { mutableStateOf(IntSize.Zero) }
    var fx by remember { mutableFloatStateOf(savedPosition.fx) }
    var fy by remember { mutableFloatStateOf(savedPosition.fy) }

    LaunchedEffect(savedPosition) {
        fx = savedPosition.fx
        fy = savedPosition.fy
    }

    val edgeMarginPx = with(density) { 10.dp.roundToPx() }
    val currentContainer by rememberUpdatedState(containerSize)
    val currentPill by rememberUpdatedState(pillSize)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it },
    ) {
        if (containerSize.width > 0 && containerSize.height > 0) {
            AssistiveTouchDockButton(
                name = name,
                color = color,
                hasUnread = hasUnread,
                autoApproveEnabled = autoApproveEnabled,
                modifier = Modifier
                    .offset {
                        val maxX = (containerSize.width - pillSize.width - edgeMarginPx * 2).coerceAtLeast(0)
                        val maxY = (containerSize.height - pillSize.height - edgeMarginPx * 2).coerceAtLeast(0)
                        val xPx = edgeMarginPx + (fx.coerceIn(0f, 1f) * maxX).roundToInt()
                        val yPx = edgeMarginPx + (fy.coerceIn(0f, 1f) * maxY).roundToInt()
                        IntOffset(xPx, yPx)
                    }
                    .onSizeChanged { pillSize = it }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragEnd = {
                                val snappedFx = if (fx < 0.5f) 0f else 1f
                                val clampedFy = fy.coerceIn(0.06f, 0.92f)
                                fx = snappedFx
                                fy = clampedFy
                                onSavePosition(snappedFx, clampedFy)
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                val mx = (currentContainer.width - currentPill.width - edgeMarginPx * 2)
                                    .coerceAtLeast(1)
                                    .toFloat()
                                val my = (currentContainer.height - currentPill.height - edgeMarginPx * 2)
                                    .coerceAtLeast(1)
                                    .toFloat()
                                fx = (fx + dragAmount.x / mx).coerceIn(0f, 1f)
                                fy = (fy + dragAmount.y / my).coerceIn(0f, 1f)
                            },
                        )
                    },
                onClick = onOpenMenu,
            )
        }
    }
}

@Composable
private fun AssistiveTouchDockButton(
    name: String,
    color: Color,
    hasUnread: Boolean,
    autoApproveEnabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val initial = name.firstOrNull()?.uppercaseChar()?.toString() ?: "M"
    Surface(
        modifier = modifier
            .size(46.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = DOCK_BTN_BG,
        tonalElevation = 0.dp,
        shadowElevation = 4.dp,
        border = BorderStroke(1.dp, if (autoApproveEnabled) DOCK_GREEN.copy(alpha = 0.65f) else DOCK_BORDER),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color(0x18FFFFFF))
                    .border(1.5.dp, color.copy(alpha = 0.92f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = initial,
                    color = DOCK_TEXT_PRIMARY,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            if (hasUnread) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                        .border(1.dp, DOCK_BTN_BG, CircleShape),
                )
            }
            if (autoApproveEnabled) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(DOCK_GREEN)
                        .border(1.dp, DOCK_BTN_BG, CircleShape),
                )
            }
        }
    }
}

@Composable
private fun FloatingDockDialog(
    activeAccount: AccountItem,
    activeIndex: Int,
    activeCategoryId: String?,
    accounts: List<AccountItem>,
    config: AppConfig,
    orderedCategories: List<Pair<CategoryItem, Int>>,
    runtimeStatuses: Map<String, AccountRuntimeStatus>,
    unreadDiscussion: Int,
    updateNotice: String? = null,
    onDismiss: () -> Unit,
    onReload: () -> Unit,
    onOpenBrowser: () -> Unit,
    onToggleAutoApprove: () -> Unit,
    onNavigate: (AppDestination) -> Unit,
    onOpenSnippets: () -> Unit,
    onSelectAccount: (String, String?) -> Unit,
) {
    var selectedCatId by rememberSaveable(activeCategoryId) { mutableStateOf(activeCategoryId) }
    val visibleAccounts = remember(accounts, config, selectedCatId) {
        if (selectedCatId == null) accounts
        else ConfigStore.orderedAccounts(accounts, config, selectedCatId)
    }
    val activeColor = accountAvatarColor(activeAccount, activeIndex)
    val activeInitial = activeAccount.name.firstOrNull()?.uppercaseChar()?.toString() ?: "M"

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.90f)
                .widthIn(max = 340.dp),
            shape = RoundedCornerShape(22.dp),
            color = DOCK_PANEL_BG,
            tonalElevation = 0.dp,
            shadowElevation = 12.dp,
            border = BorderStroke(1.dp, DOCK_BORDER),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(activeColor),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = activeInitial,
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeAccount.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = DOCK_TEXT_PRIMARY,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val sub = activeAccount.note.ifBlank { "Akun aktif (${accounts.size} total)" }
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.bodySmall,
                            color = DOCK_TEXT_SECONDARY,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = onOpenBrowser,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = "Buka di Browser",
                            tint = DOCK_TEXT_SECONDARY,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Tutup Floating Dock",
                            tint = DOCK_TEXT_SECONDARY,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }

                if (!updateNotice.isNullOrEmpty()) {
                    Surface(
                        onClick = { onNavigate(AppDestination.SETTINGS) },
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = updateNotice,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        )
                    }
                }

                if (orderedCategories.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        item(key = "dock_cat_all") {
                            DockCategoryChip(
                                label = "Semua",
                                selected = selectedCatId == null,
                                onClick = { selectedCatId = null },
                            )
                        }
                        itemsIndexed(orderedCategories, key = { _, pair -> pair.first.id }) { _, (cat, _) ->
                            DockCategoryChip(
                                label = cat.name,
                                selected = selectedCatId == cat.id,
                                onClick = { selectedCatId = cat.id },
                            )
                        }
                    }
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    itemsIndexed(visibleAccounts, key = { _, acc -> acc.slotId }) { idx, acc ->
                        val isSelected = acc.slotId == activeAccount.slotId
                        val isOnline = runtimeStatuses[acc.slotId] is AccountRuntimeStatus.Online
                        val avatarBg = accountAvatarColor(acc, idx)
                        val accInit = acc.name.firstOrNull()?.uppercaseChar()?.toString() ?: "M"

                        Surface(
                            onClick = { onSelectAccount(acc.slotId, selectedCatId) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) Color(0x20FFFFFF) else Color.Transparent,
                            border = if (isSelected) {
                                BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.85f))
                            } else {
                                null
                            },
                            modifier = Modifier.width(66.dp),
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Box(contentAlignment = Alignment.BottomEnd) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(avatarBg),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = accInit,
                                            color = Color.White,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                    if (isOnline) {
                                        Box(
                                            modifier = Modifier
                                                .size(10.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFF34C759))
                                                .border(1.5.dp, DOCK_PANEL_BG, CircleShape),
                                        )
                                    }
                                }
                                Text(
                                    text = acc.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isSelected) DOCK_TEXT_PRIMARY else DOCK_TEXT_SECONDARY,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = Color(0x1EFFFFFF))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DockActionTile(
                            icon = Icons.Rounded.Refresh,
                            label = "Muat Ulang",
                            modifier = Modifier.weight(1f),
                            onClick = onReload,
                        )
                        DockActionTile(
                            icon = Icons.Rounded.Group,
                            label = "Akun (${accounts.size})",
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(AppDestination.ACCOUNTS) },
                        )
                        DockActionTile(
                            icon = Icons.Rounded.Bolt,
                            label = if (config.autoApproveEnabled) "Approve ON" else "Approve OFF",
                            highlighted = config.autoApproveEnabled,
                            accentColor = DOCK_GREEN,
                            modifier = Modifier.weight(1f),
                            onClick = onToggleAutoApprove,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DockActionTile(
                            icon = Icons.Rounded.Forum,
                            label = if (unreadDiscussion > 0) "Diskusi ($unreadDiscussion)" else "Diskusi",
                            highlighted = unreadDiscussion > 0,
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(AppDestination.DISCUSSION) },
                        )
                        DockActionTile(
                            icon = Icons.Rounded.Description,
                            label = "Prompt (${config.snippets.size})",
                            modifier = Modifier.weight(1f),
                            onClick = onOpenSnippets,
                        )
                        DockActionTile(
                            icon = Icons.Rounded.Settings,
                            label = "Setelan",
                            modifier = Modifier.weight(1f),
                            onClick = { onNavigate(AppDestination.SETTINGS) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DockCategoryChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else DOCK_TILE_BG,
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f) else Color(0x1CFFFFFF),
        ),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) DOCK_TEXT_PRIMARY else DOCK_TEXT_SECONDARY,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun DockActionTile(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (highlighted) accentColor.copy(alpha = 0.18f) else DOCK_TILE_BG,
        border = BorderStroke(
            1.dp,
            if (highlighted) accentColor.copy(alpha = 0.65f) else Color(0x1CFFFFFF),
        ),
        modifier = modifier.height(62.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (highlighted) accentColor else DOCK_TEXT_PRIMARY,
                modifier = Modifier.size(19.dp),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (highlighted) DOCK_TEXT_PRIMARY else DOCK_TEXT_SECONDARY,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun configureAccountProfileCookies(webView: WebView, slotId: String) {
    // Must be called before touching settings, CookieManager, WebViewClient, or loadUrl
    val profileCookies = if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
        runCatching {
            WebViewCompat.setProfile(webView, "muse_$slotId")
            WebViewCompat.getProfile(webView).cookieManager
        }.getOrElse { CookieManager.getInstance() }
    } else {
        CookieManager.getInstance()
    }
    profileCookies.setAcceptCookie(true)
    profileCookies.setAcceptThirdPartyCookies(webView, true)
}

private fun configureWebViewThemeAndSecurity(webView: WebView, supportMultipleWindows: Boolean) {
    webView.setBackgroundColor(android.graphics.Color.TRANSPARENT)
    webView.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        useWideViewPort = true
        loadWithOverviewMode = true
        allowFileAccess = false
        allowContentAccess = false
        setSupportMultipleWindows(supportMultipleWindows)
        javaScriptCanOpenWindowsAutomatically = supportMultipleWindows
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            runCatching { WebSettingsCompat.setAlgorithmicDarkeningAllowed(this, true) }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
private fun createConfiguredWebView(
    context: android.content.Context,
    slotId: String,
    initialUrl: String,
    bridge: WebViewHostBridge,
    onUrlCommitted: (String?) -> Unit,
    onPageReady: (WebView?) -> Unit,
    onStatus: (AccountRuntimeStatus) -> Unit,
): WebView {
    return WebView(MutableContextWrapper(context)).apply {
        configureAccountProfileCookies(this, slotId)
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        configureWebViewThemeAndSecurity(this, supportMultipleWindows = true)
        attachPassiveTouchFocusHandler(this)

        setDownloadListener { url, _, _, mimeType, _ ->
            if (url.startsWith("https://", ignoreCase = true)) {
                bridge.onDownloadRequest?.invoke(url, mimeType)
            }
        }

        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                return handleWebViewNavigation(bridge, request)
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                onStatus(AccountRuntimeStatus.Loading)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                onUrlCommitted(url)
                onPageReady(view)
                val lower = url.orEmpty().lowercase()
                val looksLogin = lower.contains("login") || lower.contains("signin") || lower.contains("/auth")
                onStatus(if (looksLogin) AccountRuntimeStatus.LoginRequired else AccountRuntimeStatus.Online)
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?,
            ) {
                if (request?.isForMainFrame == true) {
                    onStatus(AccountRuntimeStatus.Error(error?.description?.toString() ?: "Gangguan jaringan"))
                }
            }
        }

        webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?,
            ): Boolean {
                if (filePathCallback == null) return false
                val handled = bridge.onShowFileChooser?.invoke(
                    FileChooserRequest(filePathCallback, fileChooserParams),
                ) == true
                if (!handled) {
                    filePathCallback.onReceiveValue(null)
                }
                return handled
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?,
            ): Boolean {
                val hostCtx = (view?.context as? MutableContextWrapper)?.baseContext ?: view?.context ?: context
                val popup = WebView(MutableContextWrapper(hostCtx)).apply {
                    configureAccountProfileCookies(this, slotId)
                    configureWebViewThemeAndSecurity(this, supportMultipleWindows = false)
                    attachPassiveTouchFocusHandler(this)
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(v: WebView?, req: WebResourceRequest?): Boolean {
                            return handleWebViewNavigation(bridge, req)
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onCloseWindow(window: WebView?) {
                            bridge.onPopupClose?.invoke()
                        }
                    }
                }
                val transport = resultMsg?.obj as? WebView.WebViewTransport
                transport?.webView = popup
                resultMsg?.sendToTarget()
                bridge.onPopupRequest?.invoke(popup)
                return true
            }
        }

        loadUrl(initialUrl)
    }
}

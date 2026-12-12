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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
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
private val PILL_SURFACE_DARK = Color(0xE61F2229)
private val PILL_TEXT_LIGHT = Color(0xFFF3F4F6)
private val PILL_ICON_LIGHT = Color(0xB3F3F4F6)
private val PILL_BORDER_LIGHT = Color(0x33FFFFFF)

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
        remember(activeAcc.slotId) {
            vm.getOrCreateWebView(activeAcc.slotId) {
                createConfiguredWebView(
                    context = context,
                    slotId = activeAcc.slotId,
                    initialUrl = vm.getInitialUrlForSlot(activeAcc.slotId),
                    bridge = vm.webViewBridge,
                    onUrlCommitted = { url -> vm.recordLastUrl(activeAcc.slotId, url) },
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
        ModalBottomSheet(onDismissRequest = { showQuickSwitcher = false }) {
            val orderedAccounts = remember(accounts, config) {
                ConfigStore.orderedAccounts(accounts, config, null)
            }
            val orderedCategories = remember(config.categories) {
                ConfigStore.orderedCategoriesFlat(config.categories)
            }
            QuickSwitcherSheetContent(
                activeAccount = activeAcc,
                activeCategoryId = activeCategoryId,
                accounts = orderedAccounts,
                config = config,
                orderedCategories = orderedCategories,
                runtimeStatuses = runtimeStatuses,
                unreadDiscussion = discussionUnreadCount,
                updateNotice = updateNotice,
                onReload = {
                    vm.reloadWebView(activeAcc.slotId)
                    showQuickSwitcher = false
                },
                onOpenBrowser = {
                    val url = activeWebView?.url?.takeIf { it.startsWith("https://") } ?: MuseConstants.MUSE_URL
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                    showQuickSwitcher = false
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
            FloatingAccountPill(
                name = name,
                color = color,
                hasUnread = hasUnread,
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
private fun FloatingAccountPill(
    name: String,
    color: Color,
    hasUnread: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(50),
        color = PILL_SURFACE_DARK,
        tonalElevation = 4.dp,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, PILL_BORDER_LIGHT),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(color),
            )
            Text(
                text = name,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = PILL_TEXT_LIGHT,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (hasUnread) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
            Icon(
                imageVector = Icons.Rounded.UnfoldMore,
                contentDescription = "Ganti akun atau menu",
                tint = PILL_ICON_LIGHT,
                modifier = Modifier.size(15.dp),
            )
        }
    }
}

@Composable
private fun QuickSwitcherSheetContent(
    activeAccount: AccountItem,
    activeCategoryId: String?,
    accounts: List<AccountItem>,
    config: AppConfig,
    orderedCategories: List<Pair<CategoryItem, Int>>,
    runtimeStatuses: Map<String, AccountRuntimeStatus>,
    unreadDiscussion: Int,
    updateNotice: String? = null,
    onReload: () -> Unit,
    onOpenBrowser: () -> Unit,
    onNavigate: (AppDestination) -> Unit,
    onOpenSnippets: () -> Unit = {},
    onSelectAccount: (String, String?) -> Unit,
) {
    val uncategorized = remember(accounts, config.categories) {
        val catMemberIds = config.categories.flatMap { it.accountIds }.toSet()
        accounts.filterNot { it.slotId in catMemberIds }
    }
    val accountsByCategoryId = remember(accounts, config, orderedCategories) {
        orderedCategories.associate { (cat, _) ->
            cat.id to ConfigStore.orderedAccounts(accounts, config, cat.id)
        }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = activeAccount.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (activeAccount.note.isNotBlank()) {
                    Text(
                        text = activeAccount.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onReload) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Muat ulang")
            }
            IconButton(onClick = onOpenBrowser) {
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Buka di browser")
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilledTonalButton(
                onClick = { onNavigate(AppDestination.ACCOUNTS) },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 44.dp),
            ) {
                Icon(Icons.Rounded.Group, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "Akun (${accounts.size})",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                )
            }
            FilledTonalButton(
                onClick = { onNavigate(AppDestination.DISCUSSION) },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 44.dp),
            ) {
                Icon(Icons.Rounded.Forum, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (unreadDiscussion > 0) "Diskusi ($unreadDiscussion)" else "Diskusi",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                )
            }
            FilledTonalButton(
                onClick = { onNavigate(AppDestination.SETTINGS) },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 44.dp),
            ) {
                Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "Setelan",
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                )
            }
        }

        OutlinedButton(
            onClick = onOpenSnippets,
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 42.dp),
        ) {
            Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Prompt Cepat (${config.snippets.size})", style = MaterialTheme.typography.labelMedium)
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        if (!updateNotice.isNullOrEmpty()) {
            Surface(
                onClick = { onNavigate(AppDestination.SETTINGS) },
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = updateNotice,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                )
            }
        }

        Text(
            text = "Pindah Akun Muse",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 340.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (orderedCategories.isEmpty()) {
                itemsIndexed(accounts, key = { _, acc -> acc.slotId }) { idx, acc ->
                    QuickSwitcherAccountRow(
                        acc = acc,
                        idx = idx,
                        isActive = acc.slotId == activeAccount.slotId,
                        rtStatus = runtimeStatuses[acc.slotId],
                        onClick = { onSelectAccount(acc.slotId, null) },
                    )
                }
            } else {
                for ((cat, depth) in orderedCategories) {
                    val catAccounts = accountsByCategoryId[cat.id].orEmpty()
                    if (catAccounts.isEmpty()) continue
                    item(key = "qs_hdr_${cat.id}") {
                        Text(
                            text = "${if (depth > 0) "└ " else ""}${cat.name} (${catAccounts.size})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(start = (depth * 10 + 4).dp, top = 6.dp, bottom = 2.dp),
                        )
                    }
                    itemsIndexed(catAccounts, key = { _, acc -> "qs_${cat.id}_${acc.slotId}" }) { idx, acc ->
                        val isActive = acc.slotId == activeAccount.slotId &&
                            (activeCategoryId == cat.id || activeCategoryId == null)
                        QuickSwitcherAccountRow(
                            acc = acc,
                            idx = idx,
                            isActive = isActive,
                            rtStatus = runtimeStatuses[acc.slotId],
                            modifier = Modifier.padding(start = (depth * 10 + 6).dp),
                            onClick = { onSelectAccount(acc.slotId, cat.id) },
                        )
                    }
                }
                if (uncategorized.isNotEmpty()) {
                    item(key = "qs_hdr_uncat") {
                        Text(
                            text = "Tanpa Kategori (${uncategorized.size})",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 2.dp),
                        )
                    }
                    itemsIndexed(uncategorized, key = { _, acc -> "qs_uncat_${acc.slotId}" }) { idx, acc ->
                        QuickSwitcherAccountRow(
                            acc = acc,
                            idx = idx,
                            isActive = acc.slotId == activeAccount.slotId && activeCategoryId == null,
                            rtStatus = runtimeStatuses[acc.slotId],
                            modifier = Modifier.padding(start = 6.dp),
                            onClick = { onSelectAccount(acc.slotId, null) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickSwitcherAccountRow(
    acc: AccountItem,
    idx: Int,
    isActive: Boolean,
    rtStatus: AccountRuntimeStatus?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val badgeColor = accountAvatarColor(acc, idx)
    val initial = acc.name.firstOrNull()?.uppercaseChar()?.toString() ?: "M"
    val rtLabel = when (rtStatus) {
        is AccountRuntimeStatus.Online -> "Siap"
        is AccountRuntimeStatus.Loading -> "Memuat…"
        is AccountRuntimeStatus.LoginRequired -> "Perlu login"
        is AccountRuntimeStatus.Error -> "Gangguan"
        else -> "Belum dibuka"
    }

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = if (isActive) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        } else {
            Color.Transparent
        },
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(badgeColor),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = initial,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = acc.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val sub = if (acc.note.isNotBlank()) "${acc.note} · $rtLabel" else rtLabel
                Text(
                    text = sub,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (isActive) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Akun aktif",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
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
    webView.setBackgroundColor(0xFF121212.toInt())
    webView.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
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

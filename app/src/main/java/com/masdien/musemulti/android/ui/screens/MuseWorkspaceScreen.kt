package com.masdien.musemulti.android.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.masdien.musemulti.android.MuseUiState
import com.masdien.musemulti.android.MuseViewModel
import com.masdien.musemulti.android.data.AccountRuntimeStatus
import com.masdien.musemulti.android.data.MuseConstants

private val ALLOWED_REMOTE_HOSTS = setOf(
    "muse.ai",
    "meta.ai",
    "auth.meta.com",
    "accountscenter.meta.com",
    "accounts.google.com",
    "oauth2.googleapis.com",
    "appleid.apple.com",
    "github.com",
    "login.microsoftonline.com",
    "login.live.com",
    "slack.com",
    "app.slack.com",
)

private fun isAllowedRemoteHost(host: String): Boolean {
    val clean = host.trim().lowercase()
    if (clean.isEmpty()) return false
    if (clean in ALLOWED_REMOTE_HOSTS) return true
    return clean.endsWith(".muse.ai") ||
        clean.endsWith(".slack.com") ||
        clean.endsWith(".google.com") ||
        clean.endsWith(".googleusercontent.com") ||
        clean.endsWith(".gstatic.com")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MuseWorkspaceScreen(
    vm: MuseViewModel,
    state: MuseUiState,
) {
    val context = LocalContext.current
    val activeSlot = state.activeSlotId
    val activeAcc = state.accounts.firstOrNull { it.slotId == activeSlot }
    var popupWebView by remember { mutableStateOf<WebView?>(null) }

    val activeWebView = if (activeAcc != null) {
        remember(activeAcc.slotId) {
            vm.getOrCreateWebView(activeAcc.slotId) {
                createConfiguredWebView(
                    context = context,
                    slotId = activeAcc.slotId,
                    onStatus = { status -> vm.updateRuntimeStatus(activeAcc.slotId, status) },
                    onPopupRequest = { popup -> popupWebView = popup },
                    onPopupClose = { popupWebView = null },
                )
            }
        }
    } else {
        null
    }

    BackHandler(enabled = activeWebView?.canGoBack() == true) {
        activeWebView?.goBack()
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                title = {
                    Text(
                        text = activeAcc?.let {
                            if (it.note.isNotBlank()) "${it.name} · ${it.note}" else it.name
                        } ?: "Workspace Muse",
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                actions = {
                    if (activeAcc != null) {
                        IconButton(onClick = { vm.reloadWebView(activeAcc.slotId) }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Muat ulang")
                        }
                        IconButton(onClick = {
                            val url = activeWebView?.url?.takeIf { it.startsWith("https://") } ?: MuseConstants.MUSE_URL
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Buka di browser")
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
            if (state.accounts.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.accounts.forEachIndexed { idx, acc ->
                        val cIdx = if (acc.colorIndex in MuseConstants.AVATAR_COLORS.indices) {
                            acc.colorIndex
                        } else {
                            idx % MuseConstants.AVATAR_COLORS.size
                        }
                        FilterChip(
                            selected = acc.slotId == activeSlot,
                            onClick = { vm.openAccountInMuse(acc.slotId) },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(Color(MuseConstants.AVATAR_COLORS[cIdx])),
                                )
                            },
                            label = {
                                Text(if (acc.note.isNotBlank()) "${acc.name} · ${acc.note}" else acc.name)
                            },
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            if (!state.multiProfileSupported && activeAcc != null) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Perbarui Android System WebView di Play Store agar isolasi Multi-Profile berjalan penuh.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }

            if (activeAcc == null || activeWebView == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Belum ada akun Muse. Tambahkan akun terlebih dahulu di tab Akun.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                val rt = state.runtimeStatuses[activeAcc.slotId] ?: AccountRuntimeStatus.Unloaded
                if (rt is AccountRuntimeStatus.Loading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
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

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    key(activeAcc.slotId) {
                        AndroidView(
                            factory = { _ ->
                                (activeWebView.parent as? ViewGroup)?.removeView(activeWebView)
                                activeWebView
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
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

@SuppressLint("SetJavaScriptEnabled")
private fun createConfiguredWebView(
    context: android.content.Context,
    slotId: String,
    onStatus: (AccountRuntimeStatus) -> Unit,
    onPopupRequest: (WebView) -> Unit,
    onPopupClose: () -> Unit,
): WebView {
    return WebView(context).apply {
        configureAccountProfileCookies(this, slotId)
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.setSupportMultipleWindows(true)
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW

        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url ?: return true
                val scheme = url.scheme.orEmpty().lowercase()
                if (scheme != "https") return true
                val host = url.host.orEmpty()
                if (isAllowedRemoteHost(host)) return false
                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, url)) }
                return true
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                onStatus(AccountRuntimeStatus.Loading)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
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
            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?,
            ): Boolean {
                val popup = WebView(context).apply {
                    configureAccountProfileCookies(this, slotId)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(v: WebView?, req: WebResourceRequest?): Boolean {
                            return req?.url?.scheme?.lowercase() != "https"
                        }
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onCloseWindow(window: WebView?) {
                            onPopupClose()
                        }
                    }
                }
                val transport = resultMsg?.obj as? WebView.WebViewTransport
                transport?.webView = popup
                resultMsg?.sendToTarget()
                onPopupRequest(popup)
                return true
            }
        }

        loadUrl(MuseConstants.MUSE_URL)
    }
}

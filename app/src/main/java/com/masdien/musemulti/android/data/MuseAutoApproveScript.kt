package com.masdien.musemulti.android.data

import android.webkit.WebView
import java.net.URI

object MuseAutoApproveScript {
    private val BLOCKED_PATH_SEGMENTS = listOf(
        "/login",
        "/signin",
        "/signup",
        "/auth",
        "/oauth",
        "/billing",
        "/settings",
        "/checkout",
        "/delete",
        "/captcha",
    )

    fun isEligibleMuseChatUrl(rawUrl: String?): Boolean {
        val clean = rawUrl?.trim().orEmpty()
        if (clean.isEmpty()) return false
        val uri = runCatching { URI(clean) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        val host = uri.host?.trim()?.lowercase().orEmpty()
        if (host != "muse.ai" && !host.endsWith(".muse.ai")) return false
        val path = uri.path?.lowercase().orEmpty()
        return BLOCKED_PATH_SEGMENTS.none { seg -> path.contains(seg) }
    }

    fun applyToWebView(webView: WebView, enabled: Boolean) {
        if (!enabled) {
            webView.evaluateJavascript(
                "try{if(window.__museAutoApprove){window.__museAutoApprove.stop();}}catch(_){}",
                null,
            )
            return
        }
        val currentUrl = runCatching { webView.url }.getOrNull()
        if (!isEligibleMuseChatUrl(currentUrl)) {
            webView.evaluateJavascript(
                "try{if(window.__museAutoApprove){window.__museAutoApprove.stop();}}catch(_){}",
                null,
            )
            return
        }
        webView.evaluateJavascript(SCRIPT_BODY, null)
    }

    private const val SCRIPT_BODY = """
(function() {
  try {
    var host = (location.hostname || '').toLowerCase();
    var path = (location.pathname || '').toLowerCase();
    var blocked = ['/login','/signin','/signup','/auth','/oauth','/billing','/settings','/checkout','/delete','/captcha'];
    if (location.protocol !== 'https:' || (host !== 'muse.ai' && !host.endsWith('.muse.ai')) || blocked.some(function(p){ return path.indexOf(p) !== -1; })) {
      if (window.__museAutoApprove) window.__museAutoApprove.stop();
      return;
    }
    if (window.__museAutoApprove) {
      window.__museAutoApprove.start();
      return;
    }

    var PRIORITY_1 = ['always allow', 'allow always', 'allow all', 'approve all', 'selalu izinkan', 'izinkan semua', 'setujui semua'];
    var PRIORITY_2 = ['allow', 'allow once', 'approve', 'approve once', 'izinkan', 'setujui'];
    var DENY = ['delete', 'hapus', 'remove', 'revoke', 'sign out', 'log out', 'keluar', 'cancel', 'batal', 'deny', 'tolak', 'reject', 'pay', 'bayar', 'upgrade', 'subscribe', 'purchase', 'captcha', 'human', 'verify you are', 'cloudflare', 'cookie', 'sign in', 'log in'];

    var state = {
      active: false,
      observer: null,
      timer: null,
      lastClickAt: 0,
      clicked: new WeakSet()
    };

    function cleanText(raw) {
      return String(raw || '').replace(/\s+/g, ' ').trim().toLowerCase();
    }

    function isVisible(el) {
      if (!el || !el.isConnected) return false;
      if (el.disabled || el.getAttribute('aria-disabled') === 'true') return false;
      var style = window.getComputedStyle(el);
      if (!style || style.display === 'none' || style.visibility === 'hidden' || parseFloat(style.opacity || '1') < 0.1) return false;
      var rect = el.getBoundingClientRect();
      return rect.width > 12 && rect.height > 12;
    }

    function hasBlockedContext(el) {
      if (el.closest('header, nav, footer')) return true;
      var cur = el;
      for (var i = 0; i < 4 && cur; i++) {
        var ctx = cleanText(cur.innerText || cur.textContent);
        if (ctx.length <= 600) {
          for (var d = 0; d < DENY.length; d++) {
            if (ctx.indexOf(DENY[d]) !== -1) return true;
          }
        }
        cur = cur.parentElement;
      }
      return false;
    }

    function scanAndApprove() {
      state.timer = null;
      if (!state.active) return;
      var curHost = (location.hostname || '').toLowerCase();
      var curPath = (location.pathname || '').toLowerCase();
      if (location.protocol !== 'https:' || (curHost !== 'muse.ai' && !curHost.endsWith('.muse.ai')) || blocked.some(function(p){ return curPath.indexOf(p) !== -1; })) {
        state.stop();
        return;
      }
      var now = Date.now();
      if (now - state.lastClickAt < 1200) return;

      var nodes = document.querySelectorAll('button, [role="button"]');
      var pickP1 = null;
      var pickP2 = null;

      for (var i = 0; i < nodes.length; i++) {
        var btn = nodes[i];
        if (state.clicked.has(btn) || !isVisible(btn)) continue;
        var label = cleanText(btn.innerText || btn.textContent || btn.getAttribute('aria-label'));
        if (!label || label.length > 28) continue;
        var denied = false;
        for (var k = 0; k < DENY.length; k++) {
          if (label.indexOf(DENY[k]) !== -1) { denied = true; break; }
        }
        if (denied) continue;

        if (!pickP1 && PRIORITY_1.indexOf(label) !== -1 && !hasBlockedContext(btn)) {
          pickP1 = btn;
          break;
        }
        if (!pickP2 && PRIORITY_2.indexOf(label) !== -1 && !hasBlockedContext(btn)) {
          pickP2 = btn;
        }
      }

      var target = pickP1 || pickP2;
      if (target) {
        state.clicked.add(target);
        state.lastClickAt = Date.now();
        target.click();
      }
    }

    function scheduleScan() {
      if (!state.active || state.timer) return;
      state.timer = setTimeout(scanAndApprove, 450);
    }

    state.start = function() {
      if (state.active) {
        scheduleScan();
        return;
      }
      state.active = true;
      var root = document.body || document.documentElement;
      if (root && typeof MutationObserver !== 'undefined') {
        state.observer = new MutationObserver(scheduleScan);
        state.observer.observe(root, { childList: true, subtree: true });
      }
      scheduleScan();
    };

    state.stop = function() {
      state.active = false;
      if (state.timer) {
        clearTimeout(state.timer);
        state.timer = null;
      }
      if (state.observer) {
        state.observer.disconnect();
        state.observer = null;
      }
    };

    window.__museAutoApprove = state;
    state.start();
  } catch (_) {}
})();
"""
}

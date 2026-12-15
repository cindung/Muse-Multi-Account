package com.masdien.musemulti.android.data

import android.webkit.WebView
import java.net.URI
import java.util.Collections
import java.util.WeakHashMap

object MuseAutoApproveScript {
    private val injectedWebViews: MutableMap<WebView, Boolean> =
        Collections.synchronizedMap(WeakHashMap())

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
            if (injectedWebViews.remove(webView) == true) {
                webView.evaluateJavascript(
                    "try{if(window.__museAutoApprove){window.__museAutoApprove.stop();}}catch(_){}",
                    null,
                )
            }
            return
        }
        val currentUrl = runCatching { webView.url }.getOrNull()
        if (!isEligibleMuseChatUrl(currentUrl)) {
            if (injectedWebViews.remove(webView) == true) {
                webView.evaluateJavascript(
                    "try{if(window.__museAutoApprove){window.__museAutoApprove.stop();}}catch(_){}",
                    null,
                )
            }
            return
        }
        injectedWebViews[webView] = true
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

    var PRIORITY_1_RE = /^(always\s+allow|allow\s+always|allow\s+all|approve\s+all|allow\s+for\s+this\s+(chat|session|thread)|selalu\s+izinkan|izinkan\s+semua|setujui\s+semua)(\b|$)/;
    var PRIORITY_2_RE = /^(allow(\s+(once|this\s+time|&\s*continue|and\s+continue))?|yes,?\s*allow|approve(\s+(once|&\s*run|and\s+run|&\s*continue))?|confirm\s*&\s*allow|izinkan(\s+sekali)?|setujui)(\b|$)/;
    var BUTTON_DENY = ['delete', 'hapus', 'remove', 'revoke', 'sign out', 'log out', 'keluar', 'cancel', 'batal', 'deny', 'tolak', 'reject', 'decline', "don't allow", 'do not allow', 'never allow', 'jangan izinkan', 'pay', 'bayar', 'upgrade', 'subscribe', 'purchase', 'captcha', 'human', 'verify', 'cloudflare', 'cookie', 'sign in', 'log in'];
    var CONTEXT_DENY = ['cookie consent', 'accept cookies', 'we use cookies', 'verify you are human', 'cloudflare', 'turnstile', 'recaptcha', 'hcaptcha', 'delete account', 'delete your account', 'hapus akun', 'permanently delete', 'sign out', 'log out', 'checkout', 'credit card', 'payment method', 'billing address', 'upgrade plan'];

    var state = {
      active: false,
      observer: null,
      timer: null,
      lastClickAt: 0,
      clickedAt: typeof WeakMap !== 'undefined' ? new WeakMap() : null
    };

    function cleanText(raw) {
      return String(raw || '').replace(/[↵⏎↩]/g, ' ').replace(/\s+/g, ' ').trim().toLowerCase();
    }

    function isVisible(el) {
      if (!el || !el.isConnected) return false;
      if (el.disabled || el.getAttribute('aria-disabled') === 'true') return false;
      if (typeof window.getComputedStyle === 'function') {
        var style = window.getComputedStyle(el);
        if (!style || style.display === 'none' || style.visibility === 'hidden' || parseFloat(style.opacity || '1') < 0.1) return false;
      }
      if (typeof el.getBoundingClientRect === 'function') {
        var rect = el.getBoundingClientRect();
        return rect.width > 12 && rect.height > 12;
      }
      return true;
    }

    function hasBlockedContext(el) {
      if (typeof el.closest === 'function' && el.closest('header, nav, footer')) return true;
      var cur = el.parentElement;
      for (var i = 0; i < 4 && cur; i++) {
        var ctx = cleanText(cur.innerText || cur.textContent);
        if (ctx.length <= 600) {
          for (var d = 0; d < CONTEXT_DENY.length; d++) {
            if (ctx.indexOf(CONTEXT_DENY[d]) !== -1) return true;
          }
        }
        cur = cur.parentElement;
      }
      return false;
    }

    function triggerClick(target) {
      var rect = typeof target.getBoundingClientRect === 'function'
        ? target.getBoundingClientRect()
        : { left: 0, top: 0, width: 40, height: 24 };
      var cx = Math.round(rect.left + rect.width / 2);
      var cy = Math.round(rect.top + rect.height / 2);
      var common = { bubbles: true, cancelable: true, view: window, clientX: cx, clientY: cy, button: 0 };

      try {
        if (typeof window.PointerEvent === 'function' && typeof target.dispatchEvent === 'function') {
          target.dispatchEvent(new window.PointerEvent('pointerdown', Object.assign({ pointerId: 1, pointerType: 'mouse', isPrimary: true, buttons: 1 }, common)));
        }
      } catch (_) {}
      try {
        if (typeof window.MouseEvent === 'function' && typeof target.dispatchEvent === 'function') {
          target.dispatchEvent(new window.MouseEvent('mousedown', Object.assign({ buttons: 1 }, common)));
        }
      } catch (_) {}
      try {
        if (typeof window.PointerEvent === 'function' && typeof target.dispatchEvent === 'function') {
          target.dispatchEvent(new window.PointerEvent('pointerup', Object.assign({ pointerId: 1, pointerType: 'mouse', isPrimary: true, buttons: 0 }, common)));
        }
      } catch (_) {}
      try {
        if (typeof window.MouseEvent === 'function' && typeof target.dispatchEvent === 'function') {
          target.dispatchEvent(new window.MouseEvent('mouseup', Object.assign({ buttons: 0 }, common)));
        }
      } catch (_) {}
      try {
        if (target.isConnected && !target.disabled && typeof target.click === 'function') {
          target.click();
        }
      } catch (_) {}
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
      var sinceLast = now - state.lastClickAt;
      if (sinceLast < 1000) {
        scheduleScan(1020 - sinceLast);
        return;
      }

      var nodes = document.querySelectorAll('button, [role="button"], [role="menuitem"]');
      var pickP1 = null;
      var pickP2 = null;

      for (var i = 0; i < nodes.length; i++) {
        var btn = nodes[i];
        var prevClick = state.clickedAt ? state.clickedAt.get(btn) : 0;
        if (prevClick && now - prevClick < 2500) continue;
        if (!isVisible(btn)) continue;
        var label = cleanText(btn.innerText || btn.textContent || btn.getAttribute('aria-label'));
        if (!label || label.length > 48) continue;
        var denied = false;
        for (var k = 0; k < BUTTON_DENY.length; k++) {
          if (label.indexOf(BUTTON_DENY[k]) !== -1) { denied = true; break; }
        }
        if (denied) continue;

        if (!pickP1 && PRIORITY_1_RE.test(label) && !hasBlockedContext(btn)) {
          pickP1 = btn;
          break;
        }
        if (!pickP2 && PRIORITY_2_RE.test(label) && !hasBlockedContext(btn)) {
          pickP2 = btn;
        }
      }

      var target = pickP1 || pickP2;
      if (target) {
        if (state.clickedAt) state.clickedAt.set(target, now);
        state.lastClickAt = now;
        triggerClick(target);
      }
    }

    function scheduleScan(delayMs) {
      if (!state.active || state.timer) return;
      state.timer = setTimeout(scanAndApprove, typeof delayMs === 'number' ? delayMs : 350);
    }

    state.start = function() {
      if (state.active) {
        scheduleScan(200);
        return;
      }
      state.active = true;
      var root = document.body || document.documentElement;
      if (root && typeof MutationObserver !== 'undefined') {
        state.observer = new MutationObserver(function() { scheduleScan(350); });
        state.observer.observe(root, {
          childList: true,
          subtree: true,
          attributes: true,
          attributeFilter: ['disabled', 'aria-disabled', 'class', 'style', 'hidden']
        });
      }
      scheduleScan(200);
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

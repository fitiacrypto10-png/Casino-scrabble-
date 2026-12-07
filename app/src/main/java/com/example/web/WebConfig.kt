package com.example.web

import android.net.Uri
import java.net.URLDecoder

object WebConfig {
  const val HOME_URL = "https://mada-match-arena.lovable.app"
  const val HOME_HOST = "mada-match-arena.lovable.app"

  sealed interface UrlResolution {
    data class LoadInWebView(val url: String) : UrlResolution

    data class OpenExternal(val uri: Uri) : UrlResolution

    data object Ignore : UrlResolution
  }

  /**
   * Removes the Android WebView marker ("; wv") and standalone "Version/x.x" token so Google OAuth
   * treats the session as a standard modern mobile browser inside this app rather than blocking
   * with 403 disallowed_useragent or forcing Chrome.
   */
  fun buildInAppUserAgent(defaultUserAgent: String): String {
    if (defaultUserAgent.isBlank()) {
      return "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    }
    return defaultUserAgent
      .replace("; wv)", ")")
      .replace("; wv;", ";")
      .replace(Regex("\\sVersion/\\d+(\\.\\d+)*"), "")
      .replace(Regex("\\s{2,}"), " ")
      .trim()
  }

  /**
   * Resolves all navigation inside the app's WebView whenever possible, including intent:// URLs
   * that carry an HTTPS URL or browser_fallback_url (common in OAuth/social login flows).
   */
  fun resolveUrl(rawUrl: String?): UrlResolution {
    if (rawUrl.isNullOrBlank()) return UrlResolution.Ignore
    val trimmed = rawUrl.trim()
    val lower = trimmed.lowercase()

    if (
      lower.startsWith("http://") ||
        lower.startsWith("https://") ||
        lower == "about:blank" ||
        lower.startsWith("blob:") ||
        lower.startsWith("data:")
    ) {
      return UrlResolution.LoadInWebView(trimmed)
    }

    if (lower.startsWith("intent://")) {
      extractHttpsFromIntentUrl(trimmed)?.let { fallbackHttps ->
        return UrlResolution.LoadInWebView(fallbackHttps)
      }
      return UrlResolution.Ignore
    }

    if (lower.startsWith("mailto:") || lower.startsWith("tel:") || lower.startsWith("sms:")) {
      return UrlResolution.OpenExternal(Uri.parse(trimmed))
    }

    return UrlResolution.Ignore
  }

  fun extractHttpsFromIntentUrl(intentUrl: String): String? {
    val hashIndex = intentUrl.indexOf("#Intent;")
    val body = intentUrl.removePrefix("intent://")
    val pathPart =
      if (hashIndex >= 0) {
        intentUrl.substring("intent://".length, hashIndex)
      } else {
        body
      }
    val paramsPart =
      if (hashIndex >= 0) {
        intentUrl.substring(hashIndex + "#Intent;".length)
      } else {
        ""
      }

    val tokens = paramsPart.split(';')
    for (token in tokens) {
      if (token.startsWith("S.browser_fallback_url=")) {
        val encoded = token.removePrefix("S.browser_fallback_url=")
        val decoded = runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrDefault(encoded)
        if (decoded.startsWith("https://") || decoded.startsWith("http://")) {
          return decoded
        }
      }
    }

    val schemeToken = tokens.firstOrNull { it.startsWith("scheme=") }?.removePrefix("scheme=")
    if (schemeToken == "https" || schemeToken == "http") {
      return "$schemeToken://$pathPart"
    }

    return null
  }

  fun isGoogleAuthUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val host = runCatching { Uri.parse(url).host?.lowercase() }.getOrNull().orEmpty()
    return host.contains("accounts.google.") ||
      host.contains("apis.google.") ||
      (host.endsWith(".google.com") && url.contains("oauth", ignoreCase = true))
  }

  fun isArenaUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val host = runCatching { Uri.parse(url).host?.lowercase() }.getOrNull().orEmpty()
    return host == HOME_HOST || host.endsWith(".lovable.app")
  }

  fun isCriticalAssetUrl(url: String?): Boolean {
    if (url.isNullOrBlank()) return false
    val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
    val host = uri.host?.lowercase().orEmpty()
    if (host != HOME_HOST && !host.endsWith(".lovable.app")) return false
    val path = uri.path?.lowercase().orEmpty()
    return path.endsWith(".css") || path.endsWith(".js") || path.endsWith(".mjs")
  }

  fun displayHost(url: String?): String {
    if (url.isNullOrBlank()) return HOME_HOST
    return runCatching { Uri.parse(url).host?.takeIf { it.isNotBlank() } }.getOrNull() ?: HOME_HOST
  }

  fun isTransientHttpError(statusCode: Int): Boolean {
    return statusCode in 500..599 || statusCode == 429
  }

  fun isProxyErrorPageText(pageText: String?): Boolean {
    if (pageText.isNullOrBlank()) return false
    val normalized = pageText.trim().lowercase()
    if (normalized.length > 600) return false
    return normalized.contains("upstream connect error") ||
      normalized.contains("reset reason:") ||
      normalized.contains("local connection failure") ||
      normalized.contains("disconnect/reset before headers") ||
      normalized.contains("502 bad gateway") ||
      normalized.contains("503 service unavailable") ||
      normalized.contains("504 gateway timeout") ||
      normalized.contains("application failed to respond") ||
      normalized.contains("webpage not available") ||
      normalized.contains("page web non disponible") ||
      normalized.contains("net::err_")
  }

  fun formatFriendlyErrorMessage(rawError: String?, statusCode: Int? = null): String {
    val lower = rawError?.lowercase().orEmpty()
    return when {
      statusCode != null && statusCode >= 500 ->
        "Le serveur du site est momentanément indisponible (erreur $statusCode). Réessayez dans un instant."
      lower.contains("upstream connect error") ||
        lower.contains("local connection failure") ||
        lower.contains("reset reason") ->
        "Le serveur du site met du temps à répondre. Appuyez sur Réessayer pour relancer la connexion."
      lower.contains("err_internet_disconnected") || lower.contains("err_network_changed") ->
        "Aucune connexion Internet détectée. Vérifiez votre Wi-Fi ou vos données mobiles."
      lower.contains("err_name_not_resolved") ->
        "Impossible de joindre l'adresse du serveur. Vérifiez votre connexion Internet."
      lower.contains("timed_out") || lower.contains("timeout") ->
        "Délai d'attente dépassé lors du chargement. Veuillez réessayer."
      else ->
        "Une erreur de connexion est survenue lors du chargement de la page."
    }
  }

  val PROXY_ERROR_DETECTION_SCRIPT: String =
    """
    (function() {
      try {
        var text = (document.body ? (document.body.innerText || document.body.textContent || '') : '').trim();
        var lower = text.toLowerCase();
        if (lower.length > 0 && lower.length <= 600 && (
          lower.indexOf('upstream connect error') !== -1 ||
          lower.indexOf('reset reason:') !== -1 ||
          lower.indexOf('local connection failure') !== -1 ||
          lower.indexOf('disconnect/reset before headers') !== -1 ||
          lower.indexOf('502 bad gateway') !== -1 ||
          lower.indexOf('503 service unavailable') !== -1 ||
          lower.indexOf('504 gateway timeout') !== -1 ||
          lower.indexOf('application failed to respond') !== -1 ||
          lower.indexOf('webpage not available') !== -1 ||
          lower.indexOf('page web non disponible') !== -1 ||
          lower.indexOf('net::err_') !== -1
        )) {
          return 'PROXY_ERROR:' + text.substring(0, 160);
        }
        return 'OK';
      } catch (e) {
        return 'OK';
      }
    })();
    """
      .trimIndent()

  /**
   * Retries any stylesheet link that failed to download and polyfills oklch() colors / @layer
   * blocks on older Android System WebView versions so Tailwind v4 pages render with full colors.
   */
  val CSS_COMPAT_POLYFILL_SCRIPT: String =
    """
    (function() {
      try {
        var links = document.querySelectorAll('link[rel~="stylesheet"]');
        for (var i = 0; i < links.length; i++) {
          var lk = links[i];
          if (!lk.sheet && lk.href && !lk.dataset.madaRetried) {
            lk.dataset.madaRetried = '1';
            var clone = document.createElement('link');
            clone.rel = 'stylesheet';
            var sep = lk.href.indexOf('?') === -1 ? '?' : '&';
            clone.href = lk.href + sep + '_r=' + Date.now();
            if (lk.crossOrigin) clone.crossOrigin = lk.crossOrigin;
            if (lk.parentNode) lk.parentNode.insertBefore(clone, lk.nextSibling);
          }
        }

        var supportsOklch = !!(window.CSS && CSS.supports && CSS.supports('color', 'oklch(0.5 0.1 180)'));
        var supportsLayer = typeof window.CSSLayerBlockRule !== 'undefined';
        if (supportsOklch && supportsLayer) {
          return 'native-ok';
        }

        function clamp01(v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }
        function toSrgbByte(x) {
          var g = x <= 0.0031308 ? 12.92 * x : 1.055 * Math.pow(Math.max(0, x), 1 / 2.4) - 0.055;
          return Math.round(clamp01(g) * 255);
        }
        function convertOklchCss(cssText) {
          return cssText.replace(/oklch\(\s*([^\s,)]+)\s+([^\s,)]+)\s+([^\s,/)]+)(?:\s*\/\s*([^)]+))?\s*\)/gi,
            function(full, rawL, rawC, rawH, rawA) {
              if (rawL.indexOf('var(') !== -1 || rawC.indexOf('var(') !== -1 || rawH.indexOf('var(') !== -1 || rawL === 'from') {
                return full;
              }
              var L = rawL.indexOf('%') !== -1 ? parseFloat(rawL) / 100 : parseFloat(rawL);
              var C = rawC.indexOf('%') !== -1 ? (parseFloat(rawC) * 0.4) / 100 : parseFloat(rawC);
              var H = parseFloat(rawH);
              if (rawH.indexOf('rad') !== -1) H = (H * 180) / Math.PI;
              else if (rawH.indexOf('turn') !== -1) H = H * 360;
              if (isNaN(L) || isNaN(C) || isNaN(H)) return full;
              var hRad = (H * Math.PI) / 180;
              var a = C * Math.cos(hRad);
              var b = C * Math.sin(hRad);
              var l_ = L + 0.3963377774 * a + 0.2158037573 * b;
              var m_ = L - 0.1055613458 * a - 0.0638541728 * b;
              var s_ = L - 0.0894841775 * a - 1.2914855480 * b;
              var l = l_ * l_ * l_, m = m_ * m_ * m_, s = s_ * s_ * s_;
              var r = toSrgbByte(4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s);
              var g = toSrgbByte(-1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s);
              var bl = toSrgbByte(-0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s);
              if (rawA) {
                var al = rawA.indexOf('%') !== -1 ? parseFloat(rawA) / 100 : parseFloat(rawA);
                if (!isNaN(al)) return 'rgba(' + r + ',' + g + ',' + bl + ',' + clamp01(al) + ')';
              }
              return 'rgb(' + r + ',' + g + ',' + bl + ')';
            });
        }
        function unwrapAtLayers(cssText) {
          var out = cssText.replace(/@layer\s+[^;{}]+;/g, '');
          var result = '';
          var idx = 0;
          while (idx < out.length) {
            var pos = out.indexOf('@layer', idx);
            if (pos === -1) { result += out.slice(idx); break; }
            result += out.slice(idx, pos);
            var brace = out.indexOf('{', pos);
            if (brace === -1) { result += out.slice(pos); break; }
            var depth = 1, cur = brace + 1;
            while (cur < out.length && depth > 0) {
              if (out[cur] === '{') depth++;
              else if (out[cur] === '}') depth--;
              cur++;
            }
            result += out.slice(brace + 1, cur - 1);
            idx = cur;
          }
          return result;
        }
        function patchCssText(txt) {
          var patched = txt;
          if (!supportsLayer) patched = unwrapAtLayers(patched);
          if (!supportsOklch) patched = convertOklchCss(patched);
          return patched;
        }

        var head = document.head || document.documentElement;
        if (head && !document.getElementById('mada-compat-base')) {
          var base = document.createElement('style');
          base.id = 'mada-compat-base';
          base.textContent = 'html,body{background-color:#0A0C12;color:#F5F1E8;}a{color:inherit;text-decoration:none;}';
          head.appendChild(base);
        }

        var styleTags = document.querySelectorAll('style');
        for (var st = 0; st < styleTags.length; st++) {
          var tag = styleTags[st];
          if (tag.id === 'mada-compat-base' || tag.dataset.madaPatched) continue;
          if (tag.textContent && (tag.textContent.indexOf('oklch(') !== -1 || (!supportsLayer && tag.textContent.indexOf('@layer') !== -1))) {
            tag.dataset.madaPatched = '1';
            tag.textContent = patchCssText(tag.textContent);
          }
        }

        for (var j = 0; j < links.length; j++) {
          (function(linkEl) {
            if (!linkEl.href || linkEl.dataset.madaPolyfilled) return;
            if (linkEl.href.indexOf(window.location.origin) !== 0) return;
            linkEl.dataset.madaPolyfilled = '1';
            fetch(linkEl.href).then(function(res) {
              return res.ok ? res.text() : '';
            }).then(function(css) {
              if (!css || !head) return;
              var s = document.createElement('style');
              s.setAttribute('data-mada-polyfill', linkEl.href);
              s.textContent = patchCssText(css);
              head.appendChild(s);
            }).catch(function() {});
          })(links[j]);
        }
        return 'polyfilled';
      } catch (e) {
        return 'error:' + e;
      }
    })();
    """
      .trimIndent()

  /**
   * Ensures responsive viewport framing across all phone widths/notches and prevents horizontal
   * overflow, font-scale distortion, and double-tap zoom during gameplay.
   */
  val RESPONSIVE_ADAPTATION_SCRIPT: String =
    """
    (function() {
      try {
        var head = document.head || document.documentElement;
        if (!head) return 'no-head';
        var viewportContent = 'width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no, viewport-fit=cover';
        var meta = document.querySelector('meta[name="viewport"]');
        if (!meta) {
          meta = document.createElement('meta');
          meta.name = 'viewport';
          head.appendChild(meta);
        }
        if (meta.getAttribute('content') !== viewportContent) {
          meta.setAttribute('content', viewportContent);
        }
        var styleId = 'mada-responsive-style';
        if (!document.getElementById(styleId)) {
          var style = document.createElement('style');
          style.id = styleId;
          style.textContent = [
            'html, body { max-width: 100vw !important; overflow-x: hidden !important; -webkit-text-size-adjust: 100% !important; overscroll-behavior-y: contain; }',
            '* { -webkit-tap-highlight-color: transparent; box-sizing: border-box; }',
            'button, a, [role="button"], input, select { touch-action: manipulation; }',
            'img, svg, canvas, video { max-width: 100%; }'
          ].join(' ');
          head.appendChild(style);
        }
        return 'adapted';
      } catch (e) {
        return 'error:' + e;
      }
    })();
    """
      .trimIndent()

  /**
   * Injected CSS + DOM removal + MutationObserver to strip the bottom Lovable badge before the
   * WebView is revealed and keep it removed across React SPA route changes or delayed hydration.
   */
  val LOVABLE_CLEANUP_SCRIPT: String =
    """
    (function() {
      try {
        var styleId = 'mada-lovable-hide-style';
        if (!document.getElementById(styleId)) {
          var style = document.createElement('style');
          style.id = styleId;
          style.textContent = [
            '#lovable-badge',
            '#lovable-badge-close',
            '[id*="lovable-badge"]',
            '[class*="lovable-badge"]',
            '[data-lovable-badge]',
            'a[href*="lovable.dev"]',
            'a[href*="gptengineer.app"]',
            'iframe[src*="lovable.dev"]'
          ].join(', ') + ' { display: none !important; visibility: hidden !important; opacity: 0 !important; pointer-events: none !important; width: 0 !important; height: 0 !important; overflow: hidden !important; }';
          (document.head || document.documentElement).appendChild(style);
        }

        function isLovableElement(el) {
          if (!el || el.nodeType !== 1) return false;
          var id = (el.id || '').toLowerCase();
          var cls = (typeof el.className === 'string' ? el.className : '').toLowerCase();
          var href = (el.getAttribute && (el.getAttribute('href') || '')).toLowerCase();
          if (
            id === 'lovable-badge' ||
            id === 'lovable-badge-close' ||
            id.indexOf('lovable-badge') !== -1 ||
            cls.indexOf('lovable-badge') !== -1 ||
            (el.hasAttribute && el.hasAttribute('data-lovable-badge')) ||
            href.indexOf('lovable.dev') !== -1 ||
            href.indexOf('gptengineer.app') !== -1
          ) {
            return true;
          }
          try {
            var cs = window.getComputedStyle(el);
            if (cs && (cs.position === 'fixed' || cs.position === 'sticky')) {
              var rect = el.getBoundingClientRect();
              var nearBottom = rect.bottom >= (window.innerHeight - 160) && rect.height > 0 && rect.height < 140;
              if (nearBottom) {
                var txt = (el.innerText || el.textContent || '').trim().toLowerCase();
                var aria = (el.getAttribute('aria-label') || '').toLowerCase();
                var hasLovableLink = !!(el.querySelector && el.querySelector('a[href*="lovable.dev"], a[href*="gptengineer.app"]'));
                if (
                  hasLovableLink ||
                  txt.indexOf('edit with lovable') !== -1 ||
                  txt.indexOf('made with lovable') !== -1 ||
                  txt.indexOf('built with lovable') !== -1 ||
                  txt === 'lovable' ||
                  aria.indexOf('lovable') !== -1
                ) {
                  return true;
                }
              }
            }
          } catch (_) {}
          return false;
        }

        function sweepRoot(root) {
          if (!root || !root.querySelectorAll) return;
          var directMatches = root.querySelectorAll(
            '#lovable-badge, #lovable-badge-close, [id*="lovable-badge"], [class*="lovable-badge"], [data-lovable-badge], a[href*="lovable.dev"], a[href*="gptengineer.app"], iframe[src*="lovable.dev"]'
          );
          for (var i = 0; i < directMatches.length; i++) {
            try { directMatches[i].remove(); } catch (_) {}
          }
          var all = root.querySelectorAll('a, div, aside, footer, button, span');
          for (var j = 0; j < all.length; j++) {
            var node = all[j];
            if (isLovableElement(node)) {
              try { node.remove(); } catch (_) {}
            }
            if (node.shadowRoot) {
              sweepRoot(node.shadowRoot);
            }
          }
        }

        sweepRoot(document);

        if (!window.__madaLovableObserverAttached && document.documentElement) {
          window.__madaLovableObserverAttached = true;
          var observer = new MutationObserver(function(mutations) {
            for (var m = 0; m < mutations.length; m++) {
              var added = mutations[m].addedNodes;
              for (var k = 0; k < added.length; k++) {
                var n = added[k];
                if (n && n.nodeType === 1) {
                  if (isLovableElement(n)) {
                    try { n.remove(); } catch (_) {}
                  } else {
                    sweepRoot(n);
                  }
                }
              }
            }
          });
          observer.observe(document.documentElement, { childList: true, subtree: true });
        }
        return 'cleaned';
      } catch (e) {
        return 'error:' + e;
      }
    })();
    """
      .trimIndent()
}

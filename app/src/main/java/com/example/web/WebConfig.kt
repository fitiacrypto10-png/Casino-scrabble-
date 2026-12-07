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
      lower.contains("missing_css") || lower.contains("critical_asset") ->
        "L'affichage complet de la page n'a pas pu se charger (connexion lente ou cache expiré). Appuyez sur Réessayer."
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
   * Detects when external CSS stylesheets failed to load or returned an HTML fallback (leaving
   * raw black-on-black text and default blue underlined links as in slow/stale SPA loads).
   */
  val STYLESHEET_HEALTH_SCRIPT: String =
    """
    (function() {
      try {
        var links = document.querySelectorAll('link[rel~="stylesheet"]');
        if (links.length > 0) {
          var loadedLinks = 0;
          for (var i = 0; i < links.length; i++) {
            var s = links[i].sheet;
            if (s) {
              try {
                if (s.cssRules && s.cssRules.length > 0) loadedLinks++;
              } catch (e) {
                loadedLinks++;
              }
            }
          }
          if (loadedLinks === 0) {
            return 'MISSING_CSS:unloaded_links';
          }
        }
        var firstLink = document.querySelector('a[href]');
        if (firstLink && document.body) {
          var aStyle = window.getComputedStyle(firstLink);
          var bStyle = window.getComputedStyle(document.body);
          var defaultBlueLink =
            (aStyle.color === 'rgb(0, 0, 238)' || aStyle.color === 'rgb(85, 26, 139)') &&
            (aStyle.textDecorationLine || '').indexOf('underline') !== -1;
          var transparentBody =
            bStyle.backgroundColor === 'rgba(0, 0, 0, 0)' || bStyle.backgroundColor === 'transparent';
          if (defaultBlueLink && transparentBody && links.length > 0) {
            return 'MISSING_CSS:unstyled_dom';
          }
        }
        return 'OK';
      } catch (e) {
        return 'OK';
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

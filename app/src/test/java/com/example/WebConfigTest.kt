package com.example

import com.example.web.WebConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WebConfigTest {

  @Test
  fun `buildInAppUserAgent strips wv and Version markers`() {
    val raw =
      "Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/UP1A; wv) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Version/4.0 Chrome/131.0.6778.39 Mobile Safari/537.36"
    val sanitized = WebConfig.buildInAppUserAgent(raw)
    assertFalse(sanitized.contains("; wv"))
    assertFalse(sanitized.contains("Version/4.0"))
    assertTrue(sanitized.contains("Chrome/131.0.6778.39"))
  }

  @Test
  fun `resolveUrl keeps Google OAuth and site links in WebView`() {
    val siteResolution = WebConfig.resolveUrl(WebConfig.HOME_URL)
    val googleResolution =
      WebConfig.resolveUrl("https://accounts.google.com/o/oauth2/v2/auth?client_id=123")

    assertTrue(siteResolution is WebConfig.UrlResolution.LoadInWebView)
    assertTrue(googleResolution is WebConfig.UrlResolution.LoadInWebView)
    assertTrue(
      WebConfig.isGoogleAuthUrl("https://accounts.google.com/o/oauth2/v2/auth?client_id=123")
    )
  }

  @Test
  fun `extractHttpsFromIntentUrl converts intent fallback to in-app https`() {
    val intentUrl =
      "intent://accounts.google.com/signin#Intent;scheme=https;" +
        "S.browser_fallback_url=https%3A%2F%2Faccounts.google.com%2Fo%2Foauth2%2Fauth;end"
    val resolved = WebConfig.resolveUrl(intentUrl)
    assertEquals(
      WebConfig.UrlResolution.LoadInWebView("https://accounts.google.com/o/oauth2/auth"),
      resolved,
    )
  }

  @Test
  fun `lovable cleanup script targets lovable badge and observer`() {
    assertTrue(WebConfig.LOVABLE_CLEANUP_SCRIPT.contains("#lovable-badge"))
    assertTrue(WebConfig.LOVABLE_CLEANUP_SCRIPT.contains("MutationObserver"))
    assertTrue(WebConfig.LOVABLE_CLEANUP_SCRIPT.contains("lovable.dev"))
  }

  @Test
  fun `isProxyErrorPageText detects envoy upstream connect failure`() {
    val envoyText =
      "upstream connect error or disconnect/reset before headers. reset reason: local connection failure"
    assertTrue(WebConfig.isProxyErrorPageText(envoyText))
    assertTrue(WebConfig.isTransientHttpError(503))
    assertFalse(WebConfig.isTransientHttpError(200))
    assertFalse(WebConfig.isProxyErrorPageText("Bienvenue sur Mada Match Arena"))
    assertTrue(
      WebConfig.formatFriendlyErrorMessage(envoyText, 503).contains("serveur", ignoreCase = true)
    )
  }
}

package com.example.web

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.graphics.toColorInt
import kotlin.math.abs

object CasinoWebViewFactory {

  @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
  fun createMainWebView(
    context: Context,
    viewModel: BrowserViewModel,
    onShowFileChooser: (ValueCallback<Array<Uri>>?) -> Unit,
    onPullProgress: (Float) -> Unit,
    onPullRefreshTriggered: () -> Unit,
  ): WebView {
    val webView = WebView(context)
    configureCommonSettings(webView)
    webView.keepScreenOn = true

    attachTopPullToRefreshGesture(
      context = context,
      webView = webView,
      onPullProgress = onPullProgress,
      onPullRefreshTriggered = onPullRefreshTriggered,
    )

    webView.webViewClient =
      object : WebViewClient() {
        private var erroredInCurrentLoad = false
        private var criticalAssetFailed = false

        override fun shouldOverrideUrlLoading(
          view: WebView,
          request: WebResourceRequest,
        ): Boolean {
          val rawUrl = request.url?.toString()
          return handleUrlResolution(context, view, rawUrl, WebConfig.resolveUrl(rawUrl))
        }

        @Deprecated("Deprecated in Java")
        override fun shouldOverrideUrlLoading(view: WebView, url: String?): Boolean {
          return handleUrlResolution(context, view, url, WebConfig.resolveUrl(url))
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
          super.onPageStarted(view, url, favicon)
          if (url == "about:blank") return
          erroredInCurrentLoad = false
          criticalAssetFailed = false
          viewModel.onPageStarted(url, view)
          injectArenaEnhancements(view, url)
        }

        override fun onPageCommitVisible(view: WebView, url: String?) {
          super.onPageCommitVisible(view, url)
          if (url == "about:blank" || erroredInCurrentLoad) return
          injectArenaEnhancements(view, url)
        }

        override fun onPageFinished(view: WebView, url: String?) {
          super.onPageFinished(view, url)
          if (url == "about:blank" || erroredInCurrentLoad) return

          // Check whether an upstream proxy/CDN returned raw error text (e.g. Envoy 503).
          view.evaluateJavascript(WebConfig.PROXY_ERROR_DETECTION_SCRIPT) { result ->
            if (erroredInCurrentLoad) return@evaluateJavascript
            val unquoted = result?.trim('"').orEmpty()
            if (unquoted.startsWith("PROXY_ERROR:")) {
              erroredInCurrentLoad = true
              val detail = unquoted.removePrefix("PROXY_ERROR:")
              view.loadUrl("about:blank")
              viewModel.onMainFrameFailure(failedUrl = url, rawDescription = detail)
              return@evaluateJavascript
            }

            if (criticalAssetFailed) {
              erroredInCurrentLoad = true
              view.clearCache(true)
              view.loadUrl("about:blank")
              viewModel.onMainFrameFailure(failedUrl = url, rawDescription = "critical_asset")
              return@evaluateJavascript
            }

            if (WebConfig.isArenaUrl(url)) {
              view.evaluateJavascript(WebConfig.STYLESHEET_HEALTH_SCRIPT) { cssResult ->
                if (erroredInCurrentLoad) return@evaluateJavascript
                val cssStatus = cssResult?.trim('"').orEmpty()
                if (cssStatus.startsWith("MISSING_CSS:")) {
                  erroredInCurrentLoad = true
                  view.clearCache(true)
                  view.loadUrl("about:blank")
                  viewModel.onMainFrameFailure(failedUrl = url, rawDescription = cssStatus)
                } else {
                  finalizeHealthyPage(view, url, viewModel)
                }
              }
            } else {
              finalizeHealthyPage(view, url, viewModel)
            }
          }
        }

        override fun onReceivedHttpError(
          view: WebView,
          request: WebResourceRequest,
          errorResponse: WebResourceResponse,
        ) {
          super.onReceivedHttpError(view, request, errorResponse)
          val url = request.url?.toString()
          if (request.isForMainFrame && WebConfig.isTransientHttpError(errorResponse.statusCode)) {
            erroredInCurrentLoad = true
            view.stopLoading()
            view.loadUrl("about:blank")
            viewModel.onMainFrameFailure(
              failedUrl = url,
              statusCode = errorResponse.statusCode,
              rawDescription = errorResponse.reasonPhrase,
            )
          } else if (
            !request.isForMainFrame &&
              errorResponse.statusCode >= 400 &&
              WebConfig.isCriticalAssetUrl(url)
          ) {
            criticalAssetFailed = true
          }
        }

        override fun onReceivedError(
          view: WebView,
          request: WebResourceRequest,
          error: WebResourceError,
        ) {
          super.onReceivedError(view, request, error)
          val url = request.url?.toString()
          val desc = error.description?.toString()
          if (request.isForMainFrame && !isBenignCancellation(url, desc)) {
            erroredInCurrentLoad = true
            view.loadUrl("about:blank")
            viewModel.onMainFrameFailure(
              failedUrl = url,
              rawDescription = desc,
            )
          } else if (
            !request.isForMainFrame &&
              !isBenignCancellation(url, desc) &&
              WebConfig.isCriticalAssetUrl(url)
          ) {
            criticalAssetFailed = true
          }
        }

        override fun onRenderProcessGone(
          view: WebView,
          detail: RenderProcessGoneDetail,
        ): Boolean {
          erroredInCurrentLoad = true
          viewModel.onRenderProcessCrashed()
          return true
        }

        private fun finalizeHealthyPage(
          view: WebView,
          url: String?,
          vm: BrowserViewModel,
        ) {
          injectArenaEnhancements(view, url)
          view.postDelayed(
            {
              if (erroredInCurrentLoad) return@postDelayed
              injectArenaEnhancements(view, url)
              CookieManager.getInstance().flush()
              vm.onPageFinishedAndCleaned(url, view)
            },
            350L,
          )
        }
      }

    webView.webChromeClient =
      object : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
          super.onProgressChanged(view, newProgress)
          if (view.url == "about:blank") return
          viewModel.onProgressChanged(newProgress, view)
          if (newProgress >= 45) {
            injectArenaEnhancements(view, view.url)
          }
        }

        override fun onReceivedTitle(view: WebView, title: String?) {
          super.onReceivedTitle(view, title)
          if (view.url == "about:blank") return
          viewModel.onPageTitleChanged(title)
        }

        override fun onCreateWindow(
          view: WebView,
          isDialog: Boolean,
          isUserGesture: Boolean,
          resultMsg: Message?,
        ): Boolean {
          val popup = createPopupWebView(context, viewModel)
          viewModel.openPopup(popup)
          val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
          transport.webView = popup
          resultMsg.sendToTarget()
          return true
        }

        override fun onShowFileChooser(
          webView: WebView?,
          filePathCallback: ValueCallback<Array<Uri>>?,
          fileChooserParams: FileChooserParams?,
        ): Boolean {
          onShowFileChooser(filePathCallback)
          return true
        }

        override fun onPermissionRequest(request: PermissionRequest?) {
          if (request == null) return
          val resources = request.resources ?: emptyArray()
          if (resources.contains(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID)) {
            request.grant(arrayOf(PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID))
          } else {
            request.deny()
          }
        }
      }

    with(webView.settings) {
      setSupportZoom(false)
      builtInZoomControls = false
      displayZoomControls = false
    }
    viewModel.attachMainWebView(webView)
    webView.loadUrl(WebConfig.HOME_URL)
    return webView
  }

  /**
   * Triggers a clean pull-to-refresh ONLY when the WebView is already at the very top and the user
   * intentionally drags downward beyond a high threshold, avoiding accidental triggers during games.
   */
  @SuppressLint("ClickableViewAccessibility")
  private fun attachTopPullToRefreshGesture(
    context: Context,
    webView: WebView,
    onPullProgress: (Float) -> Unit,
    onPullRefreshTriggered: () -> Unit,
  ) {
    val density = context.resources.displayMetrics.density
    val triggerThresholdPx = 120f * density
    val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    var tracking = false
    var startX = 0f
    var startY = 0f
    var lastProgress = 0f

    webView.setOnTouchListener { _, event ->
      when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          tracking = webView.scrollY == 0 && !webView.canScrollVertically(-1)
          startX = event.x
          startY = event.y
          lastProgress = 0f
          onPullProgress(0f)
        }
        MotionEvent.ACTION_MOVE -> {
          if (tracking) {
            if (webView.scrollY > 0 || webView.canScrollVertically(-1)) {
              tracking = false
              lastProgress = 0f
              onPullProgress(0f)
            } else {
              val dx = abs(event.x - startX)
              val dy = event.y - startY
              if (dx > dy && dx > touchSlop) {
                tracking = false
                lastProgress = 0f
                onPullProgress(0f)
              } else if (dy > touchSlop * 2f) {
                lastProgress = ((dy - touchSlop * 2f) / triggerThresholdPx).coerceIn(0f, 1f)
                onPullProgress(lastProgress)
              }
            }
          }
        }
        MotionEvent.ACTION_UP,
        MotionEvent.ACTION_CANCEL -> {
          if (tracking && event.actionMasked == MotionEvent.ACTION_UP && lastProgress >= 1f) {
            onPullRefreshTriggered()
          }
          tracking = false
          lastProgress = 0f
          onPullProgress(0f)
        }
      }
      false
    }
  }

  @SuppressLint("SetJavaScriptEnabled")
  private fun createPopupWebView(context: Context, viewModel: BrowserViewModel): WebView {
    val popup = WebView(context)
    configureCommonSettings(popup)
    popup.keepScreenOn = true

    popup.webViewClient =
      object : WebViewClient() {
        private var erroredInCurrentLoad = false

        override fun shouldOverrideUrlLoading(
          view: WebView,
          request: WebResourceRequest,
        ): Boolean {
          val rawUrl = request.url?.toString()
          return handleUrlResolution(context, view, rawUrl, WebConfig.resolveUrl(rawUrl))
        }

        @Deprecated("Deprecated in Java")
        override fun shouldOverrideUrlLoading(view: WebView, url: String?): Boolean {
          return handleUrlResolution(context, view, url, WebConfig.resolveUrl(url))
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
          super.onPageStarted(view, url, favicon)
          if (url == "about:blank") return
          erroredInCurrentLoad = false
          viewModel.updatePopupState(url = url, canGoBack = view.canGoBack())
        }

        override fun onPageFinished(view: WebView, url: String?) {
          super.onPageFinished(view, url)
          if (url == "about:blank" || erroredInCurrentLoad) return

          view.evaluateJavascript(WebConfig.PROXY_ERROR_DETECTION_SCRIPT) { result ->
            if (erroredInCurrentLoad) return@evaluateJavascript
            val unquoted = result?.trim('"').orEmpty()
            if (unquoted.startsWith("PROXY_ERROR:")) {
              erroredInCurrentLoad = true
              val detail = unquoted.removePrefix("PROXY_ERROR:")
              view.loadUrl("about:blank")
              viewModel.onPopupFailure(failedUrl = url, rawDescription = detail)
            } else {
              CookieManager.getInstance().flush()
              viewModel.onPopupLoadedSuccess(url = url, canGoBack = view.canGoBack())
            }
          }
        }

        override fun onReceivedHttpError(
          view: WebView,
          request: WebResourceRequest,
          errorResponse: WebResourceResponse,
        ) {
          super.onReceivedHttpError(view, request, errorResponse)
          if (request.isForMainFrame && WebConfig.isTransientHttpError(errorResponse.statusCode)) {
            erroredInCurrentLoad = true
            view.stopLoading()
            view.loadUrl("about:blank")
            viewModel.onPopupFailure(
              failedUrl = request.url?.toString(),
              statusCode = errorResponse.statusCode,
              rawDescription = errorResponse.reasonPhrase,
            )
          }
        }

        override fun onReceivedError(
          view: WebView,
          request: WebResourceRequest,
          error: WebResourceError,
        ) {
          super.onReceivedError(view, request, error)
          val url = request.url?.toString()
          val desc = error.description?.toString()
          if (request.isForMainFrame && !isBenignCancellation(url, desc)) {
            erroredInCurrentLoad = true
            view.loadUrl("about:blank")
            viewModel.onPopupFailure(failedUrl = url, rawDescription = desc)
          }
        }

        override fun onRenderProcessGone(
          view: WebView,
          detail: RenderProcessGoneDetail,
        ): Boolean {
          erroredInCurrentLoad = true
          viewModel.retryPopup()
          return true
        }
      }

    popup.webChromeClient =
      object : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
          super.onProgressChanged(view, newProgress)
          if (view.url == "about:blank") return
          viewModel.updatePopupState(progress = newProgress, canGoBack = view.canGoBack())
        }

        override fun onReceivedTitle(view: WebView, title: String?) {
          super.onReceivedTitle(view, title)
          if (view.url == "about:blank") return
          viewModel.updatePopupState(title = title)
        }

        override fun onCloseWindow(window: WebView?) {
          super.onCloseWindow(window)
          CookieManager.getInstance().flush()
          viewModel.closePopup()
        }
      }

    return popup
  }

  @SuppressLint("SetJavaScriptEnabled")
  private fun configureCommonSettings(webView: WebView) {
    webView.layoutParams =
      ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT,
      )
    webView.setBackgroundColor("#0A0C12".toColorInt())
    webView.overScrollMode = WebView.OVER_SCROLL_IF_CONTENT_SCROLLS

    with(webView.settings) {
      javaScriptEnabled = true
      domStorageEnabled = true
      loadWithOverviewMode = true
      useWideViewPort = true
      layoutAlgorithm = WebSettings.LayoutAlgorithm.NORMAL
      textZoom = 100
      cacheMode = WebSettings.LOAD_DEFAULT
      javaScriptCanOpenWindowsAutomatically = true
      setSupportMultipleWindows(true)
      allowFileAccess = false
      allowContentAccess = true
      mediaPlaybackRequiresUserGesture = false
      mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
      userAgentString = WebConfig.buildInAppUserAgent(userAgentString)
      setSupportZoom(true)
      builtInZoomControls = true
      displayZoomControls = false
    }

    CookieManager.getInstance().apply {
      setAcceptCookie(true)
      setAcceptThirdPartyCookies(webView, true)
    }
  }

  private fun injectArenaEnhancements(webView: WebView, url: String?) {
    if (WebConfig.isArenaUrl(url)) {
      webView.evaluateJavascript(WebConfig.RESPONSIVE_ADAPTATION_SCRIPT, null)
    }
    webView.evaluateJavascript(WebConfig.LOVABLE_CLEANUP_SCRIPT, null)
  }

  private fun isBenignCancellation(url: String?, description: String?): Boolean {
    if (url.isNullOrBlank() || url == "about:blank") return true
    val lower = description?.lowercase().orEmpty()
    return lower.contains("err_aborted")
  }

  private fun handleUrlResolution(
    context: Context,
    view: WebView,
    rawUrl: String?,
    resolution: WebConfig.UrlResolution,
  ): Boolean {
    return when (resolution) {
      is WebConfig.UrlResolution.LoadInWebView -> {
        val wasRewritten = rawUrl != null && !rawUrl.equals(resolution.url, ignoreCase = false)
        if (wasRewritten) {
          view.loadUrl(resolution.url)
          true
        } else {
          false
        }
      }
      is WebConfig.UrlResolution.OpenExternal -> {
        runCatching {
          context.startActivity(
            Intent(Intent.ACTION_VIEW, resolution.uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
          )
        }
        true
      }
      WebConfig.UrlResolution.Ignore -> true
    }
  }
}

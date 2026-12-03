package com.example.web

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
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

object CasinoWebViewFactory {

  @SuppressLint("SetJavaScriptEnabled")
  fun createMainWebView(
    context: Context,
    viewModel: BrowserViewModel,
    onShowFileChooser: (ValueCallback<Array<Uri>>?) -> Unit,
  ): WebView {
    val webView = WebView(context)
    configureCommonSettings(webView)

    webView.webViewClient =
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
          viewModel.onPageStarted(url, view)
          injectLovableCleanup(view)
        }

        override fun onPageCommitVisible(view: WebView, url: String?) {
          super.onPageCommitVisible(view, url)
          if (url == "about:blank" || erroredInCurrentLoad) return
          injectLovableCleanup(view)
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
            } else {
              view.evaluateJavascript(WebConfig.LOVABLE_CLEANUP_SCRIPT) {
                view.postDelayed(
                  {
                    if (erroredInCurrentLoad) return@postDelayed
                    view.evaluateJavascript(WebConfig.LOVABLE_CLEANUP_SCRIPT) {
                      if (erroredInCurrentLoad) return@evaluateJavascript
                      CookieManager.getInstance().flush()
                      viewModel.onPageFinishedAndCleaned(url, view)
                    }
                  },
                  350L,
                )
              }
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
            viewModel.onMainFrameFailure(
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
            viewModel.onMainFrameFailure(
              failedUrl = url,
              rawDescription = desc,
            )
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
      }

    webView.webChromeClient =
      object : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
          super.onProgressChanged(view, newProgress)
          if (view.url == "about:blank") return
          viewModel.onProgressChanged(newProgress, view)
          if (newProgress >= 45) {
            injectLovableCleanup(view)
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
      }

    viewModel.attachMainWebView(webView)
    webView.loadUrl(WebConfig.HOME_URL)
    return webView
  }

  @SuppressLint("SetJavaScriptEnabled")
  private fun createPopupWebView(context: Context, viewModel: BrowserViewModel): WebView {
    val popup = WebView(context)
    configureCommonSettings(popup)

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

    with(webView.settings) {
      javaScriptEnabled = true
      domStorageEnabled = true
      loadWithOverviewMode = true
      useWideViewPort = true
      javaScriptCanOpenWindowsAutomatically = true
      setSupportMultipleWindows(true)
      allowFileAccess = true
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

  private fun injectLovableCleanup(webView: WebView) {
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

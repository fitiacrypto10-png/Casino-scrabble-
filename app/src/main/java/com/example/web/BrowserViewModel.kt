package com.example.web

import android.webkit.WebView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class IntroStage {
  ANIMATING,
  WAITING_FOR_SITE,
  CLEANING_BADGE,
  READY,
}

data class BrowserUiState(
  val currentUrl: String = WebConfig.HOME_URL,
  val pageTitle: String = "Mada Match Arena",
  val progress: Int = 0,
  val isLoading: Boolean = true,
  val canGoBack: Boolean = false,
  val canGoForward: Boolean = false,
  val isIntroVisible: Boolean = true,
  val introStage: IntroStage = IntroStage.ANIMATING,
  val minAnimationCompleted: Boolean = false,
  val pageReadyAndCleaned: Boolean = false,
  val isRetryingConnection: Boolean = false,
  val hasLoadError: Boolean = false,
  val errorMessage: String? = null,
  val popupWebView: WebView? = null,
  val popupUrl: String = "",
  val popupTitle: String = "Connexion Google",
  val popupProgress: Int = 0,
  val popupCanGoBack: Boolean = false,
  val popupIsRetrying: Boolean = false,
  val popupHasError: Boolean = false,
  val popupErrorMessage: String? = null,
)

class BrowserViewModel : ViewModel() {
  private val _uiState = MutableStateFlow(BrowserUiState())
  val uiState: StateFlow<BrowserUiState> = _uiState.asStateFlow()

  private var mainWebViewRef: WebView? = null
  private var mainAutoRetryCount = 0
  private var popupAutoRetryCount = 0
  private var mainRetryJob: Job? = null
  private var popupRetryJob: Job? = null

  init {
    startIntroTimers()
  }

  private fun startIntroTimers() {
    viewModelScope.launch {
      delay(1900L)
      _uiState.update { state ->
        val updatedStage =
          when {
            state.pageReadyAndCleaned || state.hasLoadError -> IntroStage.READY
            else -> IntroStage.WAITING_FOR_SITE
          }
        val shouldHideIntro =
          (state.pageReadyAndCleaned && !state.isRetryingConnection) || state.hasLoadError
        state.copy(
          minAnimationCompleted = true,
          introStage = updatedStage,
          isIntroVisible = !shouldHideIntro,
        )
      }
    }

    // Safety fallback so a slow third-party script never traps the user indefinitely once rendered,
    // while avoiding revealing an unstyled/incomplete page on slow mobile networks.
    viewModelScope.launch {
      delay(12000L)
      val current = _uiState.value
      if (current.isIntroVisible && !current.isRetryingConnection && !current.hasLoadError) {
        if (current.pageReadyAndCleaned || current.progress >= 90) {
          _uiState.update { state ->
            state.copy(
              minAnimationCompleted = true,
              pageReadyAndCleaned = true,
              introStage = IntroStage.READY,
              isIntroVisible = false,
            )
          }
        } else {
          delay(6000L)
          val latest = _uiState.value
          if (latest.isIntroVisible && !latest.isRetryingConnection && !latest.hasLoadError) {
            if (latest.pageReadyAndCleaned || latest.progress >= 90) {
              _uiState.update {
                it.copy(
                  minAnimationCompleted = true,
                  pageReadyAndCleaned = true,
                  introStage = IntroStage.READY,
                  isIntroVisible = false,
                )
              }
            } else {
              onMainFrameFailure(failedUrl = latest.currentUrl, rawDescription = "timeout")
            }
          }
        }
      }
    }
  }

  fun attachMainWebView(webView: WebView) {
    mainWebViewRef = webView
  }

  fun onPageStarted(url: String?, webView: WebView) {
    _uiState.update {
      it.copy(
        currentUrl = url ?: it.currentUrl,
        isLoading = true,
        hasLoadError = false,
        errorMessage = null,
        canGoBack = webView.canGoBack(),
        canGoForward = webView.canGoForward(),
      )
    }
  }

  fun onProgressChanged(newProgress: Int, webView: WebView) {
    _uiState.update {
      it.copy(
        progress = newProgress,
        isLoading = newProgress < 100,
        canGoBack = webView.canGoBack(),
        canGoForward = webView.canGoForward(),
      )
    }
  }

  fun onPageTitleChanged(title: String?) {
    if (!title.isNullOrBlank()) {
      _uiState.update { it.copy(pageTitle = title) }
    }
  }

  fun onPageFinishedAndCleaned(url: String?, webView: WebView) {
    mainRetryJob?.cancel()
    mainAutoRetryCount = 0
    _uiState.update { state ->
      val nextStage =
        if (state.minAnimationCompleted) IntroStage.READY else IntroStage.CLEANING_BADGE
      state.copy(
        currentUrl = url ?: state.currentUrl,
        isLoading = false,
        progress = 100,
        isRetryingConnection = false,
        hasLoadError = false,
        errorMessage = null,
        canGoBack = webView.canGoBack(),
        canGoForward = webView.canGoForward(),
        pageReadyAndCleaned = true,
        introStage = nextStage,
        isIntroVisible = !state.minAnimationCompleted,
      )
    }
  }

  fun onMainFrameFailure(
    failedUrl: String?,
    statusCode: Int? = null,
    rawDescription: String? = null,
  ) {
    val targetUrl = failedUrl?.takeIf { it.startsWith("http") } ?: _uiState.value.currentUrl
    if (mainAutoRetryCount < MAX_AUTO_RETRIES) {
      mainAutoRetryCount++
      val attempt = mainAutoRetryCount
      _uiState.update {
        it.copy(
          isLoading = true,
          isRetryingConnection = true,
          hasLoadError = false,
          errorMessage = null,
          introStage = IntroStage.WAITING_FOR_SITE,
        )
      }
      mainRetryJob?.cancel()
      mainRetryJob =
        viewModelScope.launch {
          delay(1200L * attempt)
          mainWebViewRef?.loadUrl(targetUrl)
        }
      return
    }

    _uiState.update { state ->
      state.copy(
        isLoading = false,
        isRetryingConnection = false,
        hasLoadError = true,
        errorMessage = WebConfig.formatFriendlyErrorMessage(rawDescription, statusCode),
        introStage = IntroStage.READY,
        isIntroVisible = false,
      )
    }
  }

  fun onRenderProcessCrashed() {
    mainAutoRetryCount = 0
    _uiState.update {
      it.copy(
        isLoading = true,
        isRetryingConnection = true,
        hasLoadError = false,
      )
    }
    mainRetryJob?.cancel()
    mainRetryJob =
      viewModelScope.launch {
        delay(600L)
        mainWebViewRef?.loadUrl(_uiState.value.currentUrl.ifBlank { WebConfig.HOME_URL })
      }
  }

  fun goBack() {
    val popup = _uiState.value.popupWebView
    if (popup != null) {
      if (popup.canGoBack()) {
        popup.goBack()
      } else {
        closePopup()
      }
      return
    }
    mainWebViewRef?.let { webView ->
      if (webView.canGoBack()) {
        webView.goBack()
      }
    }
  }

  fun reload() {
    val wasError = _uiState.value.hasLoadError
    mainRetryJob?.cancel()
    mainAutoRetryCount = 0
    _uiState.update {
      it.copy(
        hasLoadError = false,
        isRetryingConnection = false,
        errorMessage = null,
        isLoading = true,
      )
    }
    val target = _uiState.value.currentUrl.takeIf { it.startsWith("http") } ?: WebConfig.HOME_URL
    if (wasError) {
      mainWebViewRef?.clearCache(true)
    }
    mainWebViewRef?.loadUrl(target)
  }

  fun loadHome() {
    mainRetryJob?.cancel()
    mainAutoRetryCount = 0
    _uiState.update {
      it.copy(
        currentUrl = WebConfig.HOME_URL,
        hasLoadError = false,
        isRetryingConnection = false,
        errorMessage = null,
        isLoading = true,
      )
    }
    mainWebViewRef?.loadUrl(WebConfig.HOME_URL)
  }

  fun openPopup(popupWebView: WebView) {
    popupRetryJob?.cancel()
    popupAutoRetryCount = 0
    _uiState.update {
      it.copy(
        popupWebView = popupWebView,
        popupUrl = "",
        popupTitle = "Connexion Google",
        popupProgress = 10,
        popupCanGoBack = false,
        popupIsRetrying = false,
        popupHasError = false,
        popupErrorMessage = null,
      )
    }
  }

  fun updatePopupState(
    url: String? = null,
    title: String? = null,
    progress: Int? = null,
    canGoBack: Boolean? = null,
  ) {
    _uiState.update { state ->
      state.copy(
        popupUrl = url ?: state.popupUrl,
        popupTitle = title?.takeIf { it.isNotBlank() } ?: state.popupTitle,
        popupProgress = progress ?: state.popupProgress,
        popupCanGoBack = canGoBack ?: state.popupCanGoBack,
      )
    }
  }

  fun onPopupLoadedSuccess(url: String?, canGoBack: Boolean) {
    popupRetryJob?.cancel()
    popupAutoRetryCount = 0
    _uiState.update {
      it.copy(
        popupUrl = url ?: it.popupUrl,
        popupProgress = 100,
        popupCanGoBack = canGoBack,
        popupIsRetrying = false,
        popupHasError = false,
        popupErrorMessage = null,
      )
    }
  }

  fun onPopupFailure(
    failedUrl: String?,
    statusCode: Int? = null,
    rawDescription: String? = null,
  ) {
    val popup = _uiState.value.popupWebView ?: return
    val targetUrl = failedUrl?.takeIf { it.startsWith("http") } ?: _uiState.value.popupUrl
    if (popupAutoRetryCount < MAX_AUTO_RETRIES && targetUrl.startsWith("http")) {
      popupAutoRetryCount++
      val attempt = popupAutoRetryCount
      _uiState.update {
        it.copy(
          popupIsRetrying = true,
          popupHasError = false,
          popupErrorMessage = null,
        )
      }
      popupRetryJob?.cancel()
      popupRetryJob =
        viewModelScope.launch {
          delay(1200L * attempt)
          popup.loadUrl(targetUrl)
        }
      return
    }

    _uiState.update {
      it.copy(
        popupIsRetrying = false,
        popupHasError = true,
        popupErrorMessage = WebConfig.formatFriendlyErrorMessage(rawDescription, statusCode),
      )
    }
  }

  fun retryPopup() {
    val popup = _uiState.value.popupWebView ?: return
    popupRetryJob?.cancel()
    popupAutoRetryCount = 0
    _uiState.update {
      it.copy(
        popupIsRetrying = false,
        popupHasError = false,
        popupErrorMessage = null,
        popupProgress = 10,
      )
    }
    val target = _uiState.value.popupUrl
    if (target.startsWith("http")) {
      popup.loadUrl(target)
    } else {
      popup.reload()
    }
  }

  fun closePopup() {
    popupRetryJob?.cancel()
    popupAutoRetryCount = 0
    val popup = _uiState.value.popupWebView
    _uiState.update {
      it.copy(
        popupWebView = null,
        popupUrl = "",
        popupProgress = 0,
        popupCanGoBack = false,
        popupIsRetrying = false,
        popupHasError = false,
        popupErrorMessage = null,
      )
    }
    popup?.apply {
      stopLoading()
      destroy()
    }
  }

  override fun onCleared() {
    mainRetryJob?.cancel()
    popupRetryJob?.cancel()
    closePopup()
    mainWebViewRef = null
    super.onCleared()
  }

  companion object {
    private const val MAX_AUTO_RETRIES = 2
  }
}

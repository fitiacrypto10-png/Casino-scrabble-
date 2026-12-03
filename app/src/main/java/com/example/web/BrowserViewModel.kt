package com.example.web

import android.webkit.WebView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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
  val hasLoadError: Boolean = false,
  val errorMessage: String? = null,
  val popupWebView: WebView? = null,
  val popupUrl: String = "",
  val popupTitle: String = "Connexion Google",
  val popupProgress: Int = 0,
  val popupCanGoBack: Boolean = false,
)

class BrowserViewModel : ViewModel() {
  private val _uiState = MutableStateFlow(BrowserUiState())
  val uiState: StateFlow<BrowserUiState> = _uiState.asStateFlow()

  private var mainWebViewRef: WebView? = null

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
        val shouldHideIntro = state.pageReadyAndCleaned || state.hasLoadError
        state.copy(
          minAnimationCompleted = true,
          introStage = updatedStage,
          isIntroVisible = !shouldHideIntro,
        )
      }
    }

    // Safety fallback so a slow third-party script never traps the user indefinitely on the intro.
    viewModelScope.launch {
      delay(9500L)
      _uiState.update { state ->
        if (state.isIntroVisible) {
          state.copy(
            minAnimationCompleted = true,
            pageReadyAndCleaned = true,
            introStage = IntroStage.READY,
            isIntroVisible = false,
          )
        } else {
          state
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
    _uiState.update { state ->
      val nextStage =
        if (state.minAnimationCompleted) IntroStage.READY else IntroStage.CLEANING_BADGE
      state.copy(
        currentUrl = url ?: state.currentUrl,
        isLoading = false,
        progress = 100,
        canGoBack = webView.canGoBack(),
        canGoForward = webView.canGoForward(),
        pageReadyAndCleaned = true,
        introStage = nextStage,
        isIntroVisible = !state.minAnimationCompleted,
      )
    }
  }

  fun onMainFrameError(description: String?) {
    _uiState.update { state ->
      state.copy(
        isLoading = false,
        hasLoadError = true,
        errorMessage = description,
        introStage = IntroStage.READY,
        isIntroVisible = false,
      )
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
    _uiState.update { it.copy(hasLoadError = false, errorMessage = null, isLoading = true) }
    mainWebViewRef?.reload()
  }

  fun openPopup(popupWebView: WebView) {
    _uiState.update {
      it.copy(
        popupWebView = popupWebView,
        popupUrl = "",
        popupTitle = "Connexion Google",
        popupProgress = 10,
        popupCanGoBack = false,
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

  fun closePopup() {
    val popup = _uiState.value.popupWebView
    _uiState.update {
      it.copy(
        popupWebView = null,
        popupUrl = "",
        popupProgress = 0,
        popupCanGoBack = false,
      )
    }
    popup?.apply {
      stopLoading()
      destroy()
    }
  }

  override fun onCleared() {
    closePopup()
    mainWebViewRef = null
    super.onCleared()
  }
}

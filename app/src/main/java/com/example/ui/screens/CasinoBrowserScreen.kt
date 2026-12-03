package com.example.ui.screens

import android.net.Uri
import android.webkit.CookieManager
import android.webkit.ValueCallback
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.ui.components.CasinoIntroOverlay
import com.example.ui.components.InAppAuthDialog
import com.example.ui.components.UpdateFlowDialogs
import com.example.ui.theme.ChampagneGold
import com.example.ui.theme.GoldOutline
import com.example.ui.theme.MutedChampagne
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.VelvetNight
import com.example.ui.theme.VelvetRuby
import com.example.ui.theme.WarmIvory
import com.example.update.GitHubUpdater
import com.example.update.UpdateViewModel
import com.example.web.BrowserViewModel
import com.example.web.CasinoWebViewFactory

@Composable
fun CasinoBrowserScreen(
  browserViewModel: BrowserViewModel = viewModel(),
  updateViewModel: UpdateViewModel = viewModel(),
) {
  val uiState by browserViewModel.uiState.collectAsStateWithLifecycle()
  val updateState by updateViewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current

  var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
  val filePickerLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
      pendingFileCallback?.onReceiveValue(if (uris.isEmpty()) null else uris.toTypedArray())
      pendingFileCallback = null
    }

  val unknownSourcesLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
      updateViewModel.onUnknownSourcesPermissionResult()
    }

  LaunchedEffect(updateState.pendingInstallIntent) {
    val installIntent = updateState.pendingInstallIntent ?: return@LaunchedEffect
    runCatching { context.startActivity(installIntent) }
    updateViewModel.consumeInstallIntent()
  }

  val mainWebView = remember {
    CasinoWebViewFactory.createMainWebView(
      context = context,
      viewModel = browserViewModel,
      onShowFileChooser = { callback ->
        pendingFileCallback?.onReceiveValue(null)
        pendingFileCallback = callback
        filePickerLauncher.launch("*/*")
      },
    )
  }

  DisposableEffect(lifecycleOwner, mainWebView) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> {
          mainWebView.onResume()
          updateViewModel.checkForUpdatesOnResume()
        }
        Lifecycle.Event.ON_PAUSE -> {
          mainWebView.onPause()
          CookieManager.getInstance().flush()
        }
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      pendingFileCallback?.onReceiveValue(null)
      pendingFileCallback = null
      mainWebView.destroy()
    }
  }

  BackHandler(enabled = uiState.popupWebView != null || uiState.canGoBack) {
    browserViewModel.goBack()
  }

  Box(modifier = Modifier.fillMaxSize().background(ObsidianVoid)) {
    Box(
      modifier =
        Modifier.fillMaxSize()
          .statusBarsPadding()
          .navigationBarsPadding()
          .imePadding(),
    ) {
      val hideRawWebView = uiState.hasLoadError || uiState.isRetryingConnection
      AndroidView(
        factory = { mainWebView },
        modifier =
          Modifier.fillMaxSize()
            .alpha(if (hideRawWebView) 0f else 1f)
            .testTag("main_casino_webview"),
      )

      if (uiState.isRetryingConnection && !uiState.isIntroVisible) {
        ReconnectingOverlay()
      } else if (uiState.hasLoadError) {
        ConnectionErrorOverlay(
          errorDetail = uiState.errorMessage,
          onRetry = browserViewModel::reload,
          onHome = browserViewModel::loadHome,
        )
      }
    }

    uiState.popupWebView?.let { popup ->
      InAppAuthDialog(
        popupWebView = popup,
        popupTitle = uiState.popupTitle,
        popupUrl = uiState.popupUrl,
        popupProgress = uiState.popupProgress,
        canGoBack = uiState.popupCanGoBack,
        isRetrying = uiState.popupIsRetrying,
        hasError = uiState.popupHasError,
        errorMessage = uiState.popupErrorMessage,
        onBack = browserViewModel::goBack,
        onRetry = browserViewModel::retryPopup,
        onClose = browserViewModel::closePopup,
      )
    }

    if (!uiState.isIntroVisible) {
      UpdateFlowDialogs(
        phase = updateState.phase,
        currentVersion = updateState.currentVersion,
        onStartDownload = updateViewModel::startUpdateDownload,
        onCancelDownload = updateViewModel::cancelDownload,
        onDismissPrompt = updateViewModel::dismissUpdatePrompt,
        onRequestUnknownSourcesPermission = {
          unknownSourcesLauncher.launch(GitHubUpdater.buildUnknownSourcesSettingsIntent(context))
        },
      )
    }

    // Covers the WebView until BOTH the casino opening animation completes AND Lovable logo removal runs.
    CasinoIntroOverlay(
      isVisible = uiState.isIntroVisible,
      stage = uiState.introStage,
      loadProgress = uiState.progress,
    )
  }
}

@Composable
private fun ReconnectingOverlay() {
  Box(
    contentAlignment = Alignment.Center,
    modifier = Modifier.fillMaxSize().background(ObsidianVoid).padding(24.dp),
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      CircularProgressIndicator(color = ChampagneGold)
      Spacer(modifier = Modifier.height(14.dp))
      Text(
        text = stringResource(R.string.reconnecting_message),
        style = MaterialTheme.typography.bodyMedium,
        color = MutedChampagne,
        textAlign = TextAlign.Center,
      )
    }
  }
}

@Composable
private fun ConnectionErrorOverlay(
  errorDetail: String?,
  onRetry: () -> Unit,
  onHome: () -> Unit,
) {
  Box(
    contentAlignment = Alignment.Center,
    modifier = Modifier.fillMaxSize().background(ObsidianVoid).padding(24.dp),
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
      modifier =
        Modifier.widthIn(max = 380.dp)
          .fillMaxWidth()
          .clip(RoundedCornerShape(24.dp))
          .background(VelvetNight)
          .border(1.dp, GoldOutline, RoundedCornerShape(24.dp))
          .padding(28.dp),
    ) {
      Icon(
        imageVector = Icons.Rounded.WifiOff,
        contentDescription = null,
        tint = VelvetRuby,
        modifier = Modifier.size(48.dp),
      )
      Spacer(modifier = Modifier.height(16.dp))
      Text(
        text = stringResource(R.string.error_title),
        style = MaterialTheme.typography.headlineMedium,
        color = WarmIvory,
        textAlign = TextAlign.Center,
      )
      Spacer(modifier = Modifier.height(8.dp))
      Text(
        text = errorDetail ?: stringResource(R.string.error_subtitle),
        style = MaterialTheme.typography.bodyMedium,
        color = MutedChampagne,
        textAlign = TextAlign.Center,
      )
      Spacer(modifier = Modifier.height(24.dp))
      Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        OutlinedButton(
          onClick = onHome,
          modifier = Modifier.weight(1f).height(48.dp).testTag("home_after_error_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Home,
            contentDescription = null,
            tint = WarmIvory,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = stringResource(R.string.action_home),
            color = WarmIvory,
            style = MaterialTheme.typography.labelMedium,
          )
        }
        Button(
          onClick = onRetry,
          colors =
            ButtonDefaults.buttonColors(
              containerColor = ChampagneGold,
              contentColor = ObsidianVoid,
            ),
          modifier = Modifier.weight(1f).height(48.dp).testTag("retry_load_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.Refresh,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = stringResource(R.string.action_retry),
            style = MaterialTheme.typography.labelMedium,
          )
        }
      }
    }
  }
}

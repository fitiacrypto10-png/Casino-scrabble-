package com.example.update

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.BuildConfig
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface UpdatePhase {
  data object Idle : UpdatePhase

  data object Checking : UpdatePhase

  data class Available(val release: GitHubRelease) : UpdatePhase

  data class Downloading(val release: GitHubRelease, val progress: Int) : UpdatePhase

  data class NeedsUnknownSourcePermission(val release: GitHubRelease, val apkFile: File) :
    UpdatePhase

  data class Error(val message: String) : UpdatePhase
}

data class UpdateUiState(
  val repoSlug: String = BuildConfig.GITHUB_REPOSITORY.trim(),
  val currentVersion: String = BuildConfig.VERSION_NAME,
  val phase: UpdatePhase = UpdatePhase.Idle,
  val pendingInstallIntent: Intent? = null,
)

class UpdateViewModel(application: Application) : AndroidViewModel(application) {
  private val installedVersionName: String = readInstalledVersionName(application)

  private val _uiState =
    MutableStateFlow(UpdateUiState(currentVersion = installedVersionName))
  val uiState: StateFlow<UpdateUiState> = _uiState.asStateFlow()

  private var downloadJob: Job? = null
  private var lastCheckElapsedMs: Long = 0L

  init {
    val repoSlug = _uiState.value.repoSlug
    if (repoSlug.isNotBlank()) {
      checkForUpdates(repoSlug)
    }
  }

  fun checkForUpdatesOnResume() {
    val slug = _uiState.value.repoSlug
    if (slug.isBlank()) return
    if (_uiState.value.phase !is UpdatePhase.Idle) return
    val now = android.os.SystemClock.elapsedRealtime()
    if (now - lastCheckElapsedMs >= 30_000L) {
      checkForUpdates(slug)
    }
  }

  fun checkForUpdates(slugOverride: String? = null) {
    val slug = (slugOverride ?: _uiState.value.repoSlug).trim()
    if (slug.isBlank()) return
    lastCheckElapsedMs = android.os.SystemClock.elapsedRealtime()

    viewModelScope.launch {
      _uiState.update { it.copy(phase = UpdatePhase.Checking) }
      val release = runCatching { GitHubUpdater.fetchLatestRelease(slug) }.getOrNull()

      if (
        release != null &&
          GitHubUpdater.isNewerVersion(release.tagName, installedVersionName)
      ) {
        _uiState.update { it.copy(phase = UpdatePhase.Available(release)) }
      } else {
        _uiState.update { it.copy(phase = UpdatePhase.Idle) }
      }
    }
  }

  fun startUpdateDownload(release: GitHubRelease) {
    if (!GitHubUpdater.isNewerVersion(release.tagName, installedVersionName)) {
      _uiState.update { it.copy(phase = UpdatePhase.Idle) }
      return
    }

    downloadJob?.cancel()
    downloadJob =
      viewModelScope.launch {
        _uiState.update { it.copy(phase = UpdatePhase.Downloading(release, 0)) }
        val result =
          runCatching {
            GitHubUpdater.downloadApk(
              context = getApplication(),
              release = release,
              onProgress = { pct ->
                _uiState.update { it.copy(phase = UpdatePhase.Downloading(release, pct)) }
              },
            )
          }

        result.fold(
          onSuccess = { apkFile -> proceedWithInstall(release, apkFile) },
          onFailure = { err ->
            if (err is kotlinx.coroutines.CancellationException) throw err
            _uiState.update {
              it.copy(
                phase =
                  UpdatePhase.Error(
                    err.localizedMessage ?: "Erreur lors du téléchargement de la mise à jour."
                  )
              )
            }
          },
        )
      }
  }

  fun cancelDownload() {
    downloadJob?.cancel()
    downloadJob = null
    _uiState.update { it.copy(phase = UpdatePhase.Idle) }
  }

  fun dismissUpdatePrompt() {
    _uiState.update { it.copy(phase = UpdatePhase.Idle) }
  }

  fun onUnknownSourcesPermissionResult() {
    val phase = _uiState.value.phase
    if (phase is UpdatePhase.NeedsUnknownSourcePermission) {
      if (
        GitHubUpdater.isNewerVersion(phase.release.tagName, installedVersionName) &&
          GitHubUpdater.canInstallUnknownApps(getApplication())
      ) {
        launchApkInstaller(phase.apkFile)
      }
    }
  }

  fun consumeInstallIntent() {
    _uiState.update { it.copy(pendingInstallIntent = null) }
  }

  private fun proceedWithInstall(release: GitHubRelease, apkFile: File) {
    if (!GitHubUpdater.isNewerVersion(release.tagName, installedVersionName)) {
      _uiState.update { it.copy(phase = UpdatePhase.Idle) }
      return
    }
    val context = getApplication<Application>()
    if (GitHubUpdater.canInstallUnknownApps(context)) {
      launchApkInstaller(apkFile)
    } else {
      _uiState.update {
        it.copy(phase = UpdatePhase.NeedsUnknownSourcePermission(release, apkFile))
      }
    }
  }

  private fun launchApkInstaller(apkFile: File) {
    val intent = GitHubUpdater.buildInstallApkIntent(getApplication(), apkFile)
    _uiState.update {
      it.copy(
        phase = UpdatePhase.Idle,
        pendingInstallIntent = intent,
      )
    }
  }

  private fun readInstalledVersionName(application: Application): String {
    return runCatching {
        val pkgInfo =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            application.packageManager.getPackageInfo(
              application.packageName,
              PackageManager.PackageInfoFlags.of(0),
            )
          } else {
            @Suppress("DEPRECATION")
            application.packageManager.getPackageInfo(application.packageName, 0)
          }
        pkgInfo.versionName?.takeIf { it.isNotBlank() }
      }
      .getOrNull() ?: BuildConfig.VERSION_NAME
  }
}

package com.example.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class GitHubRelease(
  val tagName: String,
  val versionName: String,
  val releaseNotes: String,
  val apkDownloadUrl: String,
  val apkFileName: String,
  val apkSizeBytes: Long,
)

object GitHubUpdater {
  private const val CONNECT_TIMEOUT_MS = 12_000
  private const val READ_TIMEOUT_MS = 20_000
  private const val MAX_REDIRECTS = 6

  fun parseRepoSlug(rawInput: String): String? {
    val trimmed = rawInput.trim().removeSuffix("/")
    if (trimmed.isBlank()) return null

    val candidate =
      when {
        trimmed.startsWith("https://github.com/", ignoreCase = true) ->
          trimmed.substring("https://github.com/".length)
        trimmed.startsWith("http://github.com/", ignoreCase = true) ->
          trimmed.substring("http://github.com/".length)
        trimmed.startsWith("github.com/", ignoreCase = true) ->
          trimmed.substring("github.com/".length)
        else -> trimmed
      }.removeSuffix(".git").trim('/')

    val parts = candidate.split('/')
    if (parts.size < 2) return null
    val owner = parts[0]
    val repo = parts[1]
    val validPart = Regex("^[A-Za-z0-9._-]+$")
    return if (validPart.matches(owner) && validPart.matches(repo)) {
      "$owner/$repo"
    } else {
      null
    }
  }

  fun normalizeVersion(version: String): String {
    return version.trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+')
  }

  fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
    val remoteParts = normalizeVersion(remoteTag).split('.').map { it.toIntOrNull() ?: 0 }
    val currentParts = normalizeVersion(currentVersion).split('.').map { it.toIntOrNull() ?: 0 }
    val maxLen = maxOf(remoteParts.size, currentParts.size)
    for (i in 0 until maxLen) {
      val r = remoteParts.getOrElse(i) { 0 }
      val c = currentParts.getOrElse(i) { 0 }
      if (r > c) return true
      if (r < c) return false
    }
    return false
  }

  fun parseLatestReleaseJson(jsonBody: String): GitHubRelease? {
    val root = JSONObject(jsonBody)
    if (root.optBoolean("draft", false) || root.optBoolean("prerelease", false)) {
      return null
    }
    val tagName = root.optString("tag_name", "").trim()
    if (tagName.isBlank()) return null

    val assets = root.optJSONArray("assets") ?: return null
    var apkUrl: String? = null
    var apkName: String? = null
    var apkSize = 0L

    for (i in 0 until assets.length()) {
      val asset = assets.optJSONObject(i) ?: continue
      val name = asset.optString("name", "")
      val contentType = asset.optString("content_type", "")
      val downloadUrl = asset.optString("browser_download_url", "")
      if (
        downloadUrl.startsWith("https://") &&
          (name.endsWith(".apk", ignoreCase = true) ||
            contentType.equals("application/vnd.android.package-archive", ignoreCase = true))
      ) {
        apkUrl = downloadUrl
        apkName = name
        apkSize = asset.optLong("size", 0L)
        break
      }
    }

    val validUrl = apkUrl ?: return null
    val notes = root.optString("body", "").trim()
    return GitHubRelease(
      tagName = tagName,
      versionName = normalizeVersion(tagName),
      releaseNotes = notes,
      apkDownloadUrl = validUrl,
      apkFileName = apkName ?: "update.apk",
      apkSizeBytes = apkSize,
    )
  }

  fun extractTagFromRedirectUrl(locationOrUrl: String): String? {
    val marker = "/releases/tag/"
    val idx = locationOrUrl.indexOf(marker)
    if (idx < 0) return null
    val tag = locationOrUrl.substring(idx + marker.length).substringBefore('?').substringBefore('#').trim('/')
    return tag.takeIf { it.isNotBlank() }
  }

  fun parseExpandedAssetsApkUrl(html: String): Pair<String, String>? {
    val regex = Regex("""href=["'](/[^"']*?/releases/download/[^"']+?\.apk)["']""", RegexOption.IGNORE_CASE)
    val match = regex.find(html) ?: return null
    val relativePath = match.groupValues[1]
    val fileName = relativePath.substringAfterLast('/')
    return "https://github.com$relativePath" to fileName
  }

  suspend fun fetchLatestRelease(repoSlug: String): GitHubRelease? =
    withContext(Dispatchers.IO) {
      val apiRelease = runCatching { fetchViaGitHubApi(repoSlug) }.getOrNull()
      if (apiRelease != null) {
        return@withContext apiRelease
      }
      // Fallback to github.com web redirect + expanded_assets (immune to api.github.com IP rate limits).
      runCatching { fetchViaWebRedirect(repoSlug) }.getOrNull()
    }

  private fun fetchViaGitHubApi(repoSlug: String): GitHubRelease? {
    val url = URL("https://api.github.com/repos/$repoSlug/releases/latest")
    val conn =
      (url.openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = CONNECT_TIMEOUT_MS
        readTimeout = READ_TIMEOUT_MS
        setRequestProperty("Accept", "application/vnd.github+json")
        setRequestProperty("User-Agent", "MadaMatch-Android-Updater")
      }
    try {
      val code = conn.responseCode
      if (code == HttpURLConnection.HTTP_NOT_FOUND) {
        return null
      }
      if (code !in 200..299) {
        throw IOException("GitHub API HTTP $code")
      }
      val body = conn.inputStream.bufferedReader().use { it.readText() }
      return parseLatestReleaseJson(body)
    } finally {
      conn.disconnect()
    }
  }

  private fun fetchViaWebRedirect(repoSlug: String): GitHubRelease? {
    val latestUrl = URL("https://github.com/$repoSlug/releases/latest")
    val conn =
      (latestUrl.openConnection() as HttpURLConnection).apply {
        instanceFollowRedirects = false
        requestMethod = "GET"
        connectTimeout = CONNECT_TIMEOUT_MS
        readTimeout = READ_TIMEOUT_MS
        setRequestProperty("User-Agent", "MadaMatch-Android-Updater")
      }
    val tag =
      try {
        val code = conn.responseCode
        val location = conn.getHeaderField("Location").orEmpty()
        if (code in 300..399) {
          extractTagFromRedirectUrl(location)
        } else {
          null
        }
      } finally {
        conn.disconnect()
      } ?: return null

    val assetsUrl = URL("https://github.com/$repoSlug/releases/expanded_assets/$tag")
    val assetsConn =
      (assetsUrl.openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = CONNECT_TIMEOUT_MS
        readTimeout = READ_TIMEOUT_MS
        setRequestProperty("User-Agent", "MadaMatch-Android-Updater")
      }
    val (apkUrl, apkName) =
      try {
        val code = assetsConn.responseCode
        if (code in 200..299) {
          val html = assetsConn.inputStream.bufferedReader().use { it.readText() }
          parseExpandedAssetsApkUrl(html)
        } else {
          null
        }
      } finally {
        assetsConn.disconnect()
      } ?: ("https://github.com/$repoSlug/releases/download/$tag/mada-match-$tag.apk" to "mada-match-$tag.apk")

    return GitHubRelease(
      tagName = tag,
      versionName = normalizeVersion(tag),
      releaseNotes = "",
      apkDownloadUrl = apkUrl,
      apkFileName = apkName,
      apkSizeBytes = 0L,
    )
  }

  suspend fun downloadApk(
    context: Context,
    release: GitHubRelease,
    onProgress: (Int) -> Unit,
  ): File =
    withContext(Dispatchers.IO) {
      val apkDir = File(context.cacheDir, "apks").apply { mkdirs() }
      apkDir.listFiles()?.forEach { oldFile ->
        if (oldFile.isFile && oldFile.name.endsWith(".apk")) {
          oldFile.delete()
        }
      }

      val safeVersion = release.versionName.replace(Regex("[^A-Za-z0-9._-]"), "_")
      val targetFile = File(apkDir, "mada-match-$safeVersion.apk")

      val conn = openRedirectedConnection(release.apkDownloadUrl)
      try {
        val code = conn.responseCode
        if (code !in 200..299) {
          throw IOException("Téléchargement impossible (HTTP $code)")
        }

        val totalBytes =
          conn.contentLengthLong.takeIf { it > 0L } ?: release.apkSizeBytes.takeIf { it > 0L } ?: -1L
        var downloaded = 0L
        var lastReportedPercent = -1

        conn.inputStream.use { input ->
          FileOutputStream(targetFile).use { output ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
              currentCoroutineContext().ensureActive()
              val read = input.read(buffer)
              if (read <= 0) break
              output.write(buffer, 0, read)
              downloaded += read
              if (totalBytes > 0L) {
                val percent = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                if (percent != lastReportedPercent) {
                  lastReportedPercent = percent
                  onProgress(percent)
                }
              }
            }
            output.flush()
          }
        }

        if (!targetFile.exists() || targetFile.length() == 0L) {
          throw IOException("Fichier APK téléchargé vide.")
        }
        onProgress(100)
        targetFile
      } finally {
        conn.disconnect()
      }
    }

  private fun openRedirectedConnection(initialUrl: String): HttpURLConnection {
    var currentUrl = initialUrl
    repeat(MAX_REDIRECTS) {
      val conn =
        (URL(currentUrl).openConnection() as HttpURLConnection).apply {
          instanceFollowRedirects = false
          connectTimeout = CONNECT_TIMEOUT_MS
          readTimeout = READ_TIMEOUT_MS
          setRequestProperty("Accept", "application/octet-stream")
          setRequestProperty("User-Agent", "MadaMatch-Android-Updater")
        }
      val code = conn.responseCode
      if (
        code == HttpURLConnection.HTTP_MOVED_PERM ||
          code == HttpURLConnection.HTTP_MOVED_TEMP ||
          code == HttpURLConnection.HTTP_SEE_OTHER ||
          code == 307 ||
          code == 308
      ) {
        val location = conn.getHeaderField("Location")
        conn.disconnect()
        if (location.isNullOrBlank()) {
          throw IOException("Redirection invalide lors du téléchargement.")
        }
        currentUrl = URL(URL(currentUrl), location).toString()
      } else {
        return conn
      }
    }
    throw IOException("Trop de redirections lors du téléchargement de la mise à jour.")
  }

  fun canInstallUnknownApps(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      context.packageManager.canRequestPackageInstalls()
    } else {
      true
    }
  }

  fun buildUnknownSourcesSettingsIntent(context: Context): Intent {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      Intent(
        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
        Uri.parse("package:${context.packageName}"),
      )
    } else {
      Intent(Settings.ACTION_SECURITY_SETTINGS)
    }
  }

  fun buildInstallApkIntent(context: Context, apkFile: File): Intent {
    val apkUri =
      FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
    return Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(apkUri, "application/vnd.android.package-archive")
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
  }
}

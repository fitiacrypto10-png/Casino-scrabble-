package com.example

import com.example.update.GitHubUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GitHubUpdaterTest {

  @Test
  fun `parseRepoSlug normalizes slug and github urls`() {
    assertEquals("alice/mada-match", GitHubUpdater.parseRepoSlug("alice/mada-match"))
    assertEquals(
      "alice/mada-match",
      GitHubUpdater.parseRepoSlug("https://github.com/alice/mada-match.git"),
    )
    assertEquals(
      "alice/mada-match",
      GitHubUpdater.parseRepoSlug("https://github.com/alice/mada-match/"),
    )
    assertNull(GitHubUpdater.parseRepoSlug("invalid-repo"))
    assertNull(GitHubUpdater.parseRepoSlug(""))
  }

  @Test
  fun `isNewerVersion compares semantic versions accurately`() {
    assertTrue(GitHubUpdater.isNewerVersion("v1.0.1", "1.0.0"))
    assertTrue(GitHubUpdater.isNewerVersion("1.1.0", "1.0.9"))
    assertTrue(GitHubUpdater.isNewerVersion("v2.0.0", "1.9.9"))
    assertFalse(GitHubUpdater.isNewerVersion("v1.0.0", "1.0.0"))
    assertFalse(GitHubUpdater.isNewerVersion("v1.0.1", "1.0.1"))
    assertFalse(GitHubUpdater.isNewerVersion("v1.0.1+10001", "1.0.1"))
    assertFalse(GitHubUpdater.isNewerVersion("v0.9.9", "1.0.0"))
  }

  @Test
  fun `parseLatestReleaseJson extracts apk asset and notes`() {
    val json =
      """
      {
        "tag_name": "v1.2.0",
        "body": "Améliorations casino et stabilité.",
        "draft": false,
        "prerelease": false,
        "assets": [
          {
            "name": "mada-match-1.2.0.apk",
            "content_type": "application/vnd.android.package-archive",
            "browser_download_url": "https://github.com/alice/mada-match/releases/download/v1.2.0/mada-match-1.2.0.apk",
            "size": 10485760
          }
        ]
      }
      """
        .trimIndent()

    val release = GitHubUpdater.parseLatestReleaseJson(json)
    assertNotNull(release)
    assertEquals("1.2.0", release?.versionName)
    assertEquals("mada-match-1.2.0.apk", release?.apkFileName)
    assertEquals("Améliorations casino et stabilité.", release?.releaseNotes)
    assertEquals(10485760L, release?.apkSizeBytes)
  }

  @Test
  fun `fallback redirect and expanded_assets parsing extract tag and apk`() {
    val tag =
      GitHubUpdater.extractTagFromRedirectUrl(
        "https://github.com/fitiacrypto10-png/Casino-scrabble-app/releases/tag/v1.0.2"
      )
    assertEquals("v1.0.2", tag)

    val html =
      """
      <div>
        <a href="/fitiacrypto10-png/Casino-scrabble-app/releases/download/v1.0.2/mada-match-v1.0.2.apk">
          mada-match-v1.0.2.apk
        </a>
      </div>
      """
        .trimIndent()
    val parsed = GitHubUpdater.parseExpandedAssetsApkUrl(html)
    assertEquals(
      "https://github.com/fitiacrypto10-png/Casino-scrabble-app/releases/download/v1.0.2/mada-match-v1.0.2.apk",
      parsed?.first,
    )
    assertEquals("mada-match-v1.0.2.apk", parsed?.second)
  }
}

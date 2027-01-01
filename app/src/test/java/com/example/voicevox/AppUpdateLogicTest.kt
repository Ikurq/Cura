package com.example.voicevox

import org.junit.Assert.*
import org.junit.Test

class AppUpdateLogicTest {

    @Test
    fun extractVersionName_parsesStandardAndSuffixedTags() {
        assertEquals("2.47", AppUpdateLogic.extractVersionName("ver2.47-weekly-grid-and-updater"))
        assertEquals("2.46", AppUpdateLogic.extractVersionName("v2.46"))
        assertEquals("2.46.1", AppUpdateLogic.extractVersionName("ver2.46.1-hotfix"))
        assertEquals("2.45", AppUpdateLogic.extractVersionName("2.45"))
        assertEquals("", AppUpdateLogic.extractVersionName("release-latest"))
        assertEquals("", AppUpdateLogic.extractVersionName(""))
    }

    @Test
    fun compareVersions_handlesMultiDigitAndDifferentSegmentLengths() {
        assertTrue(AppUpdateLogic.compareVersions("2.47", "2.46") > 0)
        assertTrue(AppUpdateLogic.compareVersions("2.10", "2.9") > 0)
        assertTrue(AppUpdateLogic.compareVersions("2.47.1", "2.47") > 0)
        assertTrue(AppUpdateLogic.compareVersions("3.0", "2.99") > 0)
        assertEquals(0, AppUpdateLogic.compareVersions("2.47", "2.47"))
        assertEquals(0, AppUpdateLogic.compareVersions("2.47", "2.47.0"))
        assertTrue(AppUpdateLogic.compareVersions("2.46", "2.47") < 0)
    }

    @Test
    fun isNewerVersion_comparesTagAgainstCurrentVersion() {
        assertTrue(AppUpdateLogic.isNewerVersion("2.46", "ver2.47-weekly-grid-and-updater"))
        assertFalse(AppUpdateLogic.isNewerVersion("2.47", "ver2.47-weekly-grid-and-updater"))
        assertFalse(AppUpdateLogic.isNewerVersion("2.48", "ver2.47-weekly-grid-and-updater"))
        assertFalse(AppUpdateLogic.isNewerVersion("2.46", "invalid-tag"))
    }

    @Test
    fun parseLatestReleaseJson_prefersAppReleaseApkAndParsesMetadata() {
        val sampleJson = """
            {
              "tag_name": "ver2.47-weekly-grid-and-updater",
              "html_url": "https://github.com/Ikurq/Cura/releases/tag/ver2.47-weekly-grid-and-updater",
              "body": "### Added\n- アプリ内アップデート確認・ダウンロード機能を追加",
              "draft": false,
              "prerelease": false,
              "assets": [
                {
                  "name": "Cura_CareYou_v2.47.apk",
                  "size": 87452806,
                  "browser_download_url": "https://github.com/Ikurq/Cura/releases/download/ver2.47-weekly-grid-and-updater/Cura_CareYou_v2.47.apk"
                },
                {
                  "name": "app-release.apk",
                  "size": 87452574,
                  "browser_download_url": "https://github.com/Ikurq/Cura/releases/download/ver2.47-weekly-grid-and-updater/app-release.apk"
                }
              ]
            }
        """.trimIndent()

        val info = AppUpdateLogic.parseLatestReleaseJson(sampleJson)
        assertNotNull(info)
        assertEquals("ver2.47-weekly-grid-and-updater", info!!.tagName)
        assertEquals("2.47", info.versionName)
        assertEquals("app-release.apk", info.apkFileName)
        assertEquals(87452574L, info.apkSizeBytes)
        assertEquals(
            "https://github.com/Ikurq/Cura/releases/download/ver2.47-weekly-grid-and-updater/app-release.apk",
            info.apkDownloadUrl
        )
        assertTrue(info.releaseNotes.contains("アプリ内アップデート"))
    }

    @Test
    fun parseLatestReleaseJson_fallsBackToAnyHttpsApkAndRejectsDraftOrInvalid() {
        val customApkJson = """
            {
              "tag_name": "ver2.48-test",
              "html_url": "https://github.com/Ikurq/Cura/releases/tag/ver2.48-test",
              "body": "",
              "draft": false,
              "prerelease": false,
              "assets": [
                {
                  "name": "checksums.txt",
                  "size": 128,
                  "browser_download_url": "https://github.com/Ikurq/Cura/releases/download/ver2.48-test/checksums.txt"
                },
                {
                  "name": "Cura_v2.48.apk",
                  "size": 50000000,
                  "browser_download_url": "https://github.com/Ikurq/Cura/releases/download/ver2.48-test/Cura_v2.48.apk"
                }
              ]
            }
        """.trimIndent()

        val parsed = AppUpdateLogic.parseLatestReleaseJson(customApkJson)
        assertNotNull(parsed)
        assertEquals("Cura_v2.48.apk", parsed!!.apkFileName)

        // Draft release should be ignored
        val draftJson = customApkJson.replace("\"draft\": false", "\"draft\": true")
        assertNull(AppUpdateLogic.parseLatestReleaseJson(draftJson))

        // Prerelease should be ignored
        val prereleaseJson = customApkJson.replace("\"prerelease\": false", "\"prerelease\": true")
        assertNull(AppUpdateLogic.parseLatestReleaseJson(prereleaseJson))

        // Insecure http download URL should be rejected
        val httpJson = customApkJson.replace("https://github.com/Ikurq/Cura/releases/download", "http://example.com")
        assertNull(AppUpdateLogic.parseLatestReleaseJson(httpJson))

        // Malformed JSON returns null safely
        assertNull(AppUpdateLogic.parseLatestReleaseJson("{not valid json"))
    }

    @Test
    fun shouldPromptStartupUpdate_respectsVersionAndSkipState() {
        assertTrue(
            AppUpdateLogic.shouldPromptStartupUpdate(
                currentVersion = "2.46",
                latestVersion = "2.47",
                skippedVersion = null
            )
        )
        assertFalse(
            AppUpdateLogic.shouldPromptStartupUpdate(
                currentVersion = "2.47",
                latestVersion = "2.47",
                skippedVersion = null
            )
        )
        assertFalse(
            AppUpdateLogic.shouldPromptStartupUpdate(
                currentVersion = "2.46",
                latestVersion = "2.47",
                skippedVersion = "2.47"
            )
        )
        // New release after a previously skipped version should prompt again
        assertTrue(
            AppUpdateLogic.shouldPromptStartupUpdate(
                currentVersion = "2.46",
                latestVersion = "2.48",
                skippedVersion = "2.47"
            )
        )
    }

    @Test
    fun formatDownloadSize_andProgressPercent_formatAccurately() {
        assertEquals("", AppUpdateLogic.formatDownloadSize(0L))
        assertEquals("512 KB", AppUpdateLogic.formatDownloadSize(512L * 1024L))
        assertEquals("83.4 MB", AppUpdateLogic.formatDownloadSize(87452574L))

        assertEquals(-1, AppUpdateLogic.calculateProgressPercent(100L, 0L))
        assertEquals(0, AppUpdateLogic.calculateProgressPercent(0L, 1000L))
        assertEquals(50, AppUpdateLogic.calculateProgressPercent(500L, 1000L))
        assertEquals(100, AppUpdateLogic.calculateProgressPercent(1200L, 1000L))
    }
}

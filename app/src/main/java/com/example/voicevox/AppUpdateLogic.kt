package com.example.voicevox

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.Locale

data class AppReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseNotes: String,
    val apkDownloadUrl: String,
    val apkFileName: String,
    val apkSizeBytes: Long,
    val htmlUrl: String
)

object AppUpdateLogic {

    private const val PREFERRED_APK_NAME = "app-release.apk"
    private val VERSION_REGEX = Regex("""(\d+(?:\.\d+)+)""")

    private val jsonParser = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    @Serializable
    private data class GitHubReleaseDto(
        @SerialName("tag_name") val tagName: String = "",
        @SerialName("html_url") val htmlUrl: String = "",
        @SerialName("body") val body: String? = null,
        @SerialName("draft") val draft: Boolean = false,
        @SerialName("prerelease") val prerelease: Boolean = false,
        @SerialName("assets") val assets: List<GitHubAssetDto> = emptyList()
    )

    @Serializable
    private data class GitHubAssetDto(
        @SerialName("name") val name: String = "",
        @SerialName("size") val size: Long = 0L,
        @SerialName("browser_download_url") val browserDownloadUrl: String = ""
    )

    /**
     * リリースタグ等からドット区切りのバージョン番号を抽出する。
     * 例: "ver2.47-weekly-grid-and-updater" -> "2.47"
     */
    fun extractVersionName(raw: String): String {
        return VERSION_REGEX.find(raw)?.groupValues?.get(1) ?: ""
    }

    /**
     * ドット区切りバージョン文字列を数値セグメント単位で比較する。
     * v1 > v2 なら正、等しければ 0、v1 < v2 なら負を返す。
     */
    fun compareVersions(v1: String, v2: String): Int {
        val p1 = extractVersionName(v1).split(".").filter { it.isNotEmpty() }.mapNotNull { it.toIntOrNull() }
        val p2 = extractVersionName(v2).split(".").filter { it.isNotEmpty() }.mapNotNull { it.toIntOrNull() }
        if (p1.isEmpty() && p2.isEmpty()) return 0
        if (p1.isEmpty()) return -1
        if (p2.isEmpty()) return 1

        val maxLen = maxOf(p1.size, p2.size)
        for (i in 0 until maxLen) {
            val seg1 = p1.getOrElse(i) { 0 }
            val seg2 = p2.getOrElse(i) { 0 }
            if (seg1 != seg2) return seg1.compareTo(seg2)
        }
        return 0
    }

    fun isNewerVersion(currentVersion: String, latestVersionOrTag: String): Boolean {
        val latestNormalized = extractVersionName(latestVersionOrTag)
        if (latestNormalized.isEmpty()) return false
        return compareVersions(latestNormalized, currentVersion) > 0
    }

    fun shouldPromptStartupUpdate(
        currentVersion: String,
        latestVersion: String,
        skippedVersion: String?
    ): Boolean {
        val normalizedLatest = extractVersionName(latestVersion)
        if (normalizedLatest.isEmpty()) return false
        if (!isNewerVersion(currentVersion, normalizedLatest)) return false
        if (!skippedVersion.isNullOrBlank() && compareVersions(normalizedLatest, skippedVersion) <= 0) {
            return false
        }
        return true
    }

    /**
     * GitHub Releases API の JSON レスポンスを解析して最新リリース情報を返す。
     * ドラフト・プレリリース・HTTPS APK アセット不在の場合は null を返す。
     */
    fun parseLatestReleaseJson(jsonText: String): AppReleaseInfo? {
        val dto = try {
            jsonParser.decodeFromString<GitHubReleaseDto>(jsonText)
        } catch (_: Exception) {
            return null
        }

        if (dto.draft || dto.prerelease) return null

        val versionName = extractVersionName(dto.tagName)
        if (versionName.isEmpty()) return null

        val apkAssets = dto.assets.filter { asset ->
            asset.name.endsWith(".apk", ignoreCase = true) &&
                asset.browserDownloadUrl.startsWith("https://")
        }
        // CI で正規署名された app-release.apk を優先選択する
        val selectedAsset = apkAssets.firstOrNull { it.name.equals(PREFERRED_APK_NAME, ignoreCase = true) }
            ?: apkAssets.firstOrNull()
            ?: return null

        return AppReleaseInfo(
            tagName = dto.tagName,
            versionName = versionName,
            releaseNotes = dto.body?.trim().orEmpty(),
            apkDownloadUrl = selectedAsset.browserDownloadUrl,
            apkFileName = selectedAsset.name,
            apkSizeBytes = selectedAsset.size.coerceAtLeast(0L),
            htmlUrl = dto.htmlUrl
        )
    }

    fun formatDownloadSize(bytes: Long): String {
        if (bytes <= 0L) return ""
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            String.format(Locale.US, "%.1f MB", mb)
        } else {
            val kb = (bytes / 1024L).coerceAtLeast(1L)
            "$kb KB"
        }
    }

    fun calculateProgressPercent(downloadedBytes: Long, totalBytes: Long): Int {
        if (totalBytes <= 0L) return -1
        return ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
    }
}

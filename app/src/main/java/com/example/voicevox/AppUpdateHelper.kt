package com.example.voicevox

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.LayoutInflater
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.content.edit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import kotlin.coroutines.coroutineContext

object AppUpdateHelper {

    private const val TAG = "AppUpdateHelper"
    private const val GITHUB_REPO = "Ikurq/Cura"
    private const val RELEASES_API_URL = "https://api.github.com/repos/$GITHUB_REPO/releases/latest"
    private const val RELEASES_WEB_URL = "https://github.com/$GITHUB_REPO/releases/latest"
    private const val UPDATES_CACHE_DIR = "updates"
    private const val DOWNLOAD_APK_NAME = "cura_update.apk"
    private const val DOWNLOAD_BUFFER_BYTES = 16 * 1024
    private const val PROGRESS_UPDATE_INTERVAL_MS = 100L
    private const val STARTUP_CHECK_DELAY_MS = 900L

    private val apiClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val downloadClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    @Volatile
    private var hasCheckedOnStartup = false

    @Volatile
    private var pendingInstallApkPath: String? = null

    fun getCurrentVersion(context: Context): String {
        return try {
            val pInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            pInfo.versionName ?: "2.1"
        } catch (_: Exception) {
            "2.1"
        }
    }

    /**
     * アプリ起動時にバックグラウンドで最新リリースを確認し、新しい版があればダイアログを表示する。
     * プロセス内で1回だけ実行し、通信エラー時はサイレントに終了する。
     */
    fun checkOnStartup(activity: Activity, scope: CoroutineScope) {
        if (hasCheckedOnStartup) return
        hasCheckedOnStartup = true

        val appContext = activity.applicationContext
        scope.launch(Dispatchers.IO) {
            if (pendingInstallApkPath == null) {
                cleanupOldUpdateApks(appContext)
            }
            // 起動画面アニメーション完了後にダイアログを出すための待機
            delay(STARTUP_CHECK_DELAY_MS)

            val release = fetchLatestReleaseOrNull() ?: return@launch
            val currentVer = getCurrentVersion(appContext)
            val appPrefs = appContext.getSharedPreferences(CuraConstants.PREFS_APP, Context.MODE_PRIVATE)
            val skippedVer = appPrefs.getString(CuraConstants.KEY_SKIPPED_UPDATE_VERSION, null)

            if (!AppUpdateLogic.shouldPromptStartupUpdate(currentVer, release.versionName, skippedVer)) {
                return@launch
            }

            withContext(Dispatchers.Main) {
                if (!isUiAlive(activity)) return@withContext
                showUpdateAvailableDialog(
                    context = activity,
                    scope = scope,
                    release = release,
                    currentVer = currentVer,
                    isStartupCheck = true
                )
            }
        }
    }

    /**
     * 設定画面などから手動で最新バージョンを確認する。
     */
    fun checkAndPromptUpdate(context: Context, scope: CoroutineScope) {
        Toast.makeText(context, R.string.update_checking, Toast.LENGTH_SHORT).show()

        val appContext = context.applicationContext
        scope.launch(Dispatchers.IO) {
            val release = fetchLatestReleaseOrNull()
            val currentVer = getCurrentVersion(appContext)

            withContext(Dispatchers.Main) {
                if (!isUiAlive(context)) return@withContext
                if (release == null) {
                    showCheckFailedDialog(context)
                    return@withContext
                }

                if (AppUpdateLogic.isNewerVersion(currentVer, release.versionName)) {
                    showUpdateAvailableDialog(
                        context = context,
                        scope = scope,
                        release = release,
                        currentVer = currentVer,
                        isStartupCheck = false
                    )
                } else {
                    showUpToDateDialog(context, currentVer, release.htmlUrl)
                }
            }
        }
    }

    /**
     * 「不明なアプリのインストール許可」設定画面から戻った際、待機中のAPKインストールを再開する。
     */
    fun resumePendingInstallIfPermitted(activity: Activity) {
        val apkPath = pendingInstallApkPath ?: return
        pendingInstallApkPath = null

        val apkFile = File(apkPath)
        if (!apkFile.exists()) return

        if (canInstallPackages(activity)) {
            launchApkInstaller(activity, apkFile)
        } else {
            Toast.makeText(activity, R.string.update_install_permission_denied, Toast.LENGTH_SHORT).show()
        }
    }

    private fun fetchLatestReleaseOrNull(): AppReleaseInfo? {
        return try {
            val request = Request.Builder()
                .url(RELEASES_API_URL)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Cura-Android-App")
                .build()

            apiClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "GitHub release check failed: HTTP ${response.code}")
                    return null
                }
                val bodyStr = response.body?.string() ?: return null
                AppUpdateLogic.parseLatestReleaseJson(bodyStr)
            }
        } catch (e: Exception) {
            Log.w(TAG, "GitHub release check error", e)
            null
        }
    }

    private fun showUpdateAvailableDialog(
        context: Context,
        scope: CoroutineScope,
        release: AppReleaseInfo,
        currentVer: String,
        isStartupCheck: Boolean
    ) {
        val messageBuilder = StringBuilder().apply {
            append(context.getString(R.string.update_version_summary, currentVer, release.versionName))
            val sizeLabel = AppUpdateLogic.formatDownloadSize(release.apkSizeBytes)
            if (sizeLabel.isNotEmpty()) {
                append("\n")
                append(context.getString(R.string.update_size_label, sizeLabel))
            }
            if (release.releaseNotes.isNotEmpty()) {
                val trimmedNotes = if (release.releaseNotes.length > 400) {
                    release.releaseNotes.take(400) + "..."
                } else {
                    release.releaseNotes
                }
                append("\n\n【")
                append(context.getString(R.string.update_notes_header))
                append("】\n")
                append(trimmedNotes)
            }
        }

        val builder = AlertDialog.Builder(context)
            .setTitle(context.getString(R.string.update_available_title, release.versionName))
            .setMessage(messageBuilder.toString())
            .setPositiveButton(R.string.update_download_action) { _, _ ->
                startInAppDownload(context, scope, release)
            }

        if (isStartupCheck) {
            builder.setNeutralButton(R.string.update_skip_action) { _, _ ->
                val appPrefs = context.applicationContext.getSharedPreferences(
                    CuraConstants.PREFS_APP,
                    Context.MODE_PRIVATE
                )
                appPrefs.edit {
                    putString(CuraConstants.KEY_SKIPPED_UPDATE_VERSION, release.versionName)
                }
            }
            builder.setNegativeButton(R.string.update_later_action, null)
        } else {
            builder.setNeutralButton(R.string.update_open_github) { _, _ ->
                openExternalUrl(context, release.htmlUrl.ifBlank { RELEASES_WEB_URL })
            }
            builder.setNegativeButton(R.string.close, null)
        }

        builder.show()
    }

    private fun showUpToDateDialog(context: Context, currentVer: String, htmlUrl: String) {
        AlertDialog.Builder(context)
            .setTitle(R.string.update_up_to_date_title)
            .setMessage(context.getString(R.string.update_up_to_date_msg, currentVer))
            .setPositiveButton(R.string.ok, null)
            .setNeutralButton(R.string.update_open_github) { _, _ ->
                openExternalUrl(context, htmlUrl.ifBlank { RELEASES_WEB_URL })
            }
            .show()
    }

    private fun showCheckFailedDialog(context: Context) {
        AlertDialog.Builder(context)
            .setTitle(R.string.update_check_failed_title)
            .setMessage(R.string.update_check_failed_msg)
            .setPositiveButton(R.string.update_open_browser) { _, _ ->
                openExternalUrl(context, RELEASES_WEB_URL)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun startInAppDownload(
        context: Context,
        scope: CoroutineScope,
        release: AppReleaseInfo
    ) {
        if (!isUiAlive(context)) return

        val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_update_download, null)
        val fileNameText = dialogView.findViewById<TextView>(R.id.textUpdateFileName)
        val progressBar = dialogView.findViewById<ProgressBar>(R.id.progressUpdateDownload)
        val progressText = dialogView.findViewById<TextView>(R.id.textUpdateProgress)
        fileNameText.text = release.apkFileName

        var downloadJob: Job? = null
        var cancelledByUser = false
        val progressDialog = AlertDialog.Builder(context)
            .setTitle(R.string.update_downloading_title)
            .setView(dialogView)
            .setCancelable(false)
            .setNegativeButton(R.string.cancel) { dialog, _ ->
                cancelledByUser = true
                downloadJob?.cancel()
                dialog.dismiss()
            }
            .create()
        progressDialog.show()

        val appContext = context.applicationContext
        downloadJob = scope.launch(Dispatchers.IO) {
            try {
                val result = downloadApkFile(appContext, release) { downloaded, total, percent ->
                    withContext(Dispatchers.Main) {
                        if (!progressDialog.isShowing) return@withContext
                        if (percent >= 0) {
                            progressBar.isIndeterminate = false
                            progressBar.progress = percent
                            progressText.text = context.getString(
                                R.string.update_download_progress_known,
                                AppUpdateLogic.formatDownloadSize(downloaded),
                                AppUpdateLogic.formatDownloadSize(total),
                                percent
                            )
                        } else {
                            progressBar.isIndeterminate = true
                            progressText.text = context.getString(
                                R.string.update_download_progress_unknown,
                                AppUpdateLogic.formatDownloadSize(downloaded)
                            )
                        }
                    }
                }

                withContext(Dispatchers.Main) {
                    if (progressDialog.isShowing) {
                        progressDialog.dismiss()
                    }
                    if (!isUiAlive(context)) return@withContext

                    result.onSuccess { apkFile ->
                        handleDownloadedApk(context, apkFile)
                    }.onFailure { error ->
                        Log.w(TAG, "APK download failed", error)
                        showDownloadFailedDialog(context, scope, release)
                    }
                }
            } catch (ce: CancellationException) {
                withContext(NonCancellable + Dispatchers.Main) {
                    if (progressDialog.isShowing) {
                        progressDialog.dismiss()
                    }
                    if (cancelledByUser && isUiAlive(context)) {
                        Toast.makeText(context, R.string.update_download_cancelled, Toast.LENGTH_SHORT).show()
                    }
                }
                throw ce
            }
        }
    }

    private suspend fun downloadApkFile(
        appContext: Context,
        release: AppReleaseInfo,
        onProgress: suspend (downloadedBytes: Long, totalBytes: Long, percent: Int) -> Unit
    ): Result<File> {
        val updatesDir = File(appContext.cacheDir, UPDATES_CACHE_DIR).apply { mkdirs() }
        val partFile = File(updatesDir, "$DOWNLOAD_APK_NAME.part")
        val targetFile = File(updatesDir, DOWNLOAD_APK_NAME)
        if (partFile.exists()) partFile.delete()
        if (targetFile.exists()) targetFile.delete()

        return try {
            val request = Request.Builder()
                .url(release.apkDownloadUrl)
                .header("User-Agent", "Cura-Android-App")
                .build()

            downloadClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("HTTP ${response.code}")
                }
                val body = response.body ?: throw IllegalStateException("Empty APK body")
                val expectedBytes = body.contentLength().takeIf { it > 0L } ?: release.apkSizeBytes

                var downloadedBytes = 0L
                var lastUiUpdateMs = 0L
                val buffer = ByteArray(DOWNLOAD_BUFFER_BYTES)

                body.byteStream().use { input ->
                    FileOutputStream(partFile).use { output ->
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloadedBytes += read

                            val nowMs = System.currentTimeMillis()
                            if (nowMs - lastUiUpdateMs >= PROGRESS_UPDATE_INTERVAL_MS) {
                                lastUiUpdateMs = nowMs
                                val percent = AppUpdateLogic.calculateProgressPercent(downloadedBytes, expectedBytes)
                                onProgress(downloadedBytes, expectedBytes, percent)
                            }
                        }
                        output.flush()
                    }
                }

                if (downloadedBytes <= 0L) {
                    throw IllegalStateException("Downloaded APK is empty")
                }
                val contentLength = body.contentLength()
                if (contentLength > 0L && downloadedBytes != contentLength) {
                    throw IllegalStateException("Incomplete APK download: $downloadedBytes / $contentLength")
                }

                onProgress(downloadedBytes, expectedBytes, 100)
                if (!partFile.renameTo(targetFile)) {
                    partFile.copyTo(targetFile, overwrite = true)
                    partFile.delete()
                }
                Result.success(targetFile)
            }
        } catch (ce: CancellationException) {
            partFile.delete()
            throw ce
        } catch (e: Exception) {
            partFile.delete()
            Result.failure(e)
        }
    }

    private fun handleDownloadedApk(context: Context, apkFile: File) {
        if (canInstallPackages(context)) {
            launchApkInstaller(context, apkFile)
            return
        }

        pendingInstallApkPath = apkFile.absolutePath
        AlertDialog.Builder(context)
            .setTitle(R.string.update_install_permission_title)
            .setMessage(R.string.update_install_permission_msg)
            .setPositiveButton(R.string.alarm_permission_open_settings) { _, _ ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                        data = Uri.parse("package:${context.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    try {
                        context.startActivity(intent)
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed to open unknown app sources settings", e)
                        pendingInstallApkPath = null
                        Toast.makeText(context, R.string.update_install_launch_failed, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton(R.string.cancel) { _, _ ->
                pendingInstallApkPath = null
            }
            .show()
    }

    private fun launchApkInstaller(context: Context, apkFile: File) {
        try {
            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch APK installer", e)
            Toast.makeText(context, R.string.update_install_launch_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showDownloadFailedDialog(
        context: Context,
        scope: CoroutineScope,
        release: AppReleaseInfo
    ) {
        AlertDialog.Builder(context)
            .setTitle(R.string.update_download_failed_title)
            .setMessage(R.string.update_download_failed_msg)
            .setPositiveButton(R.string.update_retry_action) { _, _ ->
                startInAppDownload(context, scope, release)
            }
            .setNeutralButton(R.string.update_open_browser) { _, _ ->
                openExternalUrl(context, release.apkDownloadUrl)
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    private fun cleanupOldUpdateApks(appContext: Context) {
        try {
            val updatesDir = File(appContext.cacheDir, UPDATES_CACHE_DIR)
            if (updatesDir.exists()) {
                updatesDir.listFiles()?.forEach { it.delete() }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to cleanup old update APKs", e)
        }
    }

    private fun canInstallPackages(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    private fun openExternalUrl(context: Context, url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to open URL: $url", e)
        }
    }

    private fun isUiAlive(context: Context): Boolean {
        val activity = findActivity(context) ?: return true
        return !activity.isFinishing && !activity.isDestroyed
    }

    private fun findActivity(context: Context): Activity? {
        var current: Context? = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }
}

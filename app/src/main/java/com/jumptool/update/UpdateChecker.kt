package com.jumptool.update

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.coroutineContext

data class ReleaseUpdate(
    val tagName: String,
    val versionName: String,
    val notes: String,
    val releaseUrl: String,
    val apkUrl: String?,
    val apkName: String,
    val apkSizeBytes: Long,
)

sealed class UpdateCheckResult {
    data class Available(val update: ReleaseUpdate) : UpdateCheckResult()
    data object UpToDate : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

/**
 * 在线更新检查与 APK 下载安装器（对接 GitHub Releases，使用系统 DownloadManager 稳定下载）
 */
object UpdateChecker {
    private const val TAG = "UpdateChecker"
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/hihaboy/zzjump/releases/latest"
    const val RELEASES_PAGE_URL = "https://github.com/hihaboy/zzjump/releases"

    /**
     * 比较远端版本是否高于当前版本（支持 v1.0.2 / 1.0.2 / 1.1.0-beta 等格式）
     */
    fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
        val r = parseVersionParts(remoteTag)
        val c = parseVersionParts(currentVersion)
        if (r.isEmpty() || c.isEmpty()) return false
        val len = maxOf(r.size, c.size)
        for (i in 0 until len) {
            val rv = r.getOrElse(i) { 0 }
            val cv = c.getOrElse(i) { 0 }
            if (rv != cv) return rv > cv
        }
        return false
    }

    private fun parseVersionParts(raw: String): List<Int> {
        val cleaned = raw.trim().removePrefix("v").removePrefix("V")
        if (cleaned.isEmpty()) return emptyList()
        val mainPart = cleaned.substringBefore('-').substringBefore('+')
        return mainPart.split('.').mapNotNull { seg ->
            seg.takeWhile { it.isDigit() }.toIntOrNull()
        }
    }

    suspend fun checkLatestRelease(currentVersion: String): UpdateCheckResult = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "zzjump-android/$currentVersion")
            }
            val code = conn.responseCode
            if (code == 404) {
                return@withContext UpdateCheckResult.UpToDate
            }
            if (code !in 200..299) {
                return@withContext UpdateCheckResult.Error("HTTP $code")
            }

            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(body)
            val tagName = json.optString("tag_name", "").trim()
            if (tagName.isEmpty() || !isNewerVersion(tagName, currentVersion)) {
                return@withContext UpdateCheckResult.UpToDate
            }

            val releaseUrl = json.optString("html_url", RELEASES_PAGE_URL).ifBlank { RELEASES_PAGE_URL }
            val notes = json.optString("body", "").trim()
            val assets = json.optJSONArray("assets")
            var apkUrl: String? = null
            var apkName = "zzjump-${tagName}.apk"
            var apkSize = 0L
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        apkUrl = asset.optString("browser_download_url", "").ifBlank { null }
                        apkName = asset.optString("label", "").ifBlank { name }
                        apkSize = asset.optLong("size", 0L)
                        break
                    }
                }
            }

            UpdateCheckResult.Available(
                ReleaseUpdate(
                    tagName = tagName,
                    versionName = tagName.removePrefix("v").removePrefix("V"),
                    notes = notes,
                    releaseUrl = releaseUrl,
                    apkUrl = apkUrl,
                    apkName = apkName,
                    apkSizeBytes = apkSize,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "checkLatestRelease failed", e)
            UpdateCheckResult.Error(e.message ?: "network error")
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * 使用 Android 系统 DownloadManager 下载 APK 到应用专属外部下载目录（零存储权限，
     * 兼容移动网络/VPN 重连，同时在系统通知栏与弹窗同步展示实时进度）。
     */
    suspend fun downloadApk(
        context: Context,
        url: String,
        fileName: String,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager
            ?: return@withContext Result.failure(IllegalStateException("DownloadManager unavailable"))

        val downloadDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: return@withContext Result.failure(IllegalStateException("Storage unavailable"))
        downloadDir.mkdirs()

        // 清理历史旧版安装包，防止多版本 ~100MB 堆积
        downloadDir.listFiles()?.forEach { old ->
            if (old.name.endsWith(".apk", ignoreCase = true)) {
                runCatching { old.delete() }
            }
        }

        val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            .let { if (it.endsWith(".apk", ignoreCase = true)) it else "$it.apk" }
        val targetFile = File(downloadDir, safeName)
        if (targetFile.exists()) targetFile.delete()

        var downloadId = -1L
        try {
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setTitle(fileName)
                setMimeType("application/vnd.android.package-archive")
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setAllowedOverMetered(true)
                setAllowedOverRoaming(true)
                setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, safeName)
            }
            downloadId = dm.enqueue(request)

            val query = DownloadManager.Query().setFilterById(downloadId)
            while (true) {
                coroutineContext.ensureActive()
                var status = DownloadManager.STATUS_PENDING
                var reason = 0
                var downloaded = 0L
                var total = -1L

                dm.query(query)?.use { cursor ->
                    if (!cursor.moveToFirst()) {
                        return@withContext Result.failure(IllegalStateException("Download cancelled"))
                    }
                    val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
                    val reasonIdx = cursor.getColumnIndex(DownloadManager.COLUMN_REASON)
                    val dlIdx = cursor.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                    val totalIdx = cursor.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                    if (statusIdx >= 0) status = cursor.getInt(statusIdx)
                    if (reasonIdx >= 0) reason = cursor.getInt(reasonIdx)
                    if (dlIdx >= 0) downloaded = cursor.getLong(dlIdx)
                    if (totalIdx >= 0) total = cursor.getLong(totalIdx)
                }

                withContext(Dispatchers.Main) {
                    onProgress(downloaded, total)
                }

                when (status) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        if (targetFile.exists() && targetFile.length() > 0L) {
                            return@withContext Result.success(targetFile)
                        }
                        return@withContext Result.failure(IllegalStateException("APK file missing"))
                    }
                    DownloadManager.STATUS_FAILED -> {
                        return@withContext Result.failure(IllegalStateException(formatDmError(reason)))
                    }
                }
                delay(250L)
            }
        } catch (e: CancellationException) {
            if (downloadId >= 0L) runCatching { dm.remove(downloadId) }
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "downloadApk failed", e)
            if (downloadId >= 0L) runCatching { dm.remove(downloadId) }
            return@withContext Result.failure(e)
        }
        @Suppress("UNREACHABLE_CODE")
        Result.failure(IllegalStateException("Download aborted"))
    }

    private fun formatDmError(reason: Int): String = when (reason) {
        DownloadManager.ERROR_CANNOT_RESUME -> "cannot resume"
        DownloadManager.ERROR_DEVICE_NOT_FOUND -> "storage not found"
        DownloadManager.ERROR_FILE_ALREADY_EXISTS -> "file exists"
        DownloadManager.ERROR_FILE_ERROR -> "file I/O error"
        DownloadManager.ERROR_HTTP_DATA_ERROR -> "network data error"
        DownloadManager.ERROR_INSUFFICIENT_SPACE -> "insufficient space"
        DownloadManager.ERROR_TOO_MANY_REDIRECTS -> "too many redirects"
        DownloadManager.ERROR_UNHANDLED_HTTP_CODE -> "unhandled HTTP error"
        in 400..599 -> "HTTP $reason"
        else -> "code $reason"
    }

    /** Android 8+ 检查是否已授予“安装未知应用”权限 */
    fun canInstallApk(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    /** 跳转到本应用的“安装未知应用”系统授权页 */
    fun openUnknownSourcesSettings(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        try {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "openUnknownSourcesSettings failed", e)
        }
    }

    /** 唤起系统安装器安装已下载的 APK */
    fun installApk(context: Context, apkFile: File): Boolean {
        return try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile,
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.e(TAG, "installApk failed", e)
            false
        }
    }

    /** 在系统浏览器打开下载链接或 Releases 页面 */
    fun openInBrowser(context: Context, url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "openInBrowser failed", e)
        }
    }
}

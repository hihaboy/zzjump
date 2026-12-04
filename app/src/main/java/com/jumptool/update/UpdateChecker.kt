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
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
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
    private const val MAX_API_RESPONSE_BYTES = 512 * 1024
    private const val STALL_TIMEOUT_MS = 45_000L

    private val TRUSTED_HOSTS = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "github-releases.githubusercontent.com",
    )

    /**
     * 仅放行 HTTPS 且命中 GitHub Releases 官方域名的链接，防止开放重定向或恶意 Scheme 跳转
     */
    fun isTrustedUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        return try {
            val uri = URI(rawUrl.trim())
            val scheme = uri.scheme?.lowercase() ?: return false
            val host = uri.host?.lowercase() ?: return false
            scheme == "https" && host in TRUSTED_HOSTS
        } catch (_: Exception) {
            false
        }
    }

    internal fun sanitizeApkFileName(rawName: String): String {
        val cleaned = rawName.trim()
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .replace(Regex("\\.{2,}"), "_")
            .trimStart('.', '_')
            .ifBlank { "zzjump-update" }
        return if (cleaned.endsWith(".apk", ignoreCase = true)) cleaned else "$cleaned.apk"
    }

    internal fun isDownloadedFileValid(actualBytes: Long, expectedBytes: Long): Boolean {
        if (actualBytes <= 0L) return false
        return expectedBytes <= 0L || actualBytes == expectedBytes
    }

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
            if (code == 403) {
                return@withContext UpdateCheckResult.Error("HTTP 403 (rate limited)")
            }
            if (code !in 200..299) {
                return@withContext UpdateCheckResult.Error("HTTP $code")
            }

            val body = readLimitedUtf8(conn.inputStream, MAX_API_RESPONSE_BYTES)
            val json = JSONObject(body)
            val tagName = json.optString("tag_name", "").trim()
            if (tagName.isEmpty() || !isNewerVersion(tagName, currentVersion)) {
                return@withContext UpdateCheckResult.UpToDate
            }

            val rawReleaseUrl = json.optString("html_url", RELEASES_PAGE_URL).trim()
            val releaseUrl = if (isTrustedUrl(rawReleaseUrl)) rawReleaseUrl else RELEASES_PAGE_URL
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
                        val candidateUrl = asset.optString("browser_download_url", "").trim()
                        if (isTrustedUrl(candidateUrl)) {
                            apkUrl = candidateUrl
                            apkName = asset.optString("label", "").ifBlank { name }
                            apkSize = asset.optLong("size", 0L)
                            break
                        }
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

    private fun readLimitedUtf8(input: java.io.InputStream, maxBytes: Int): String {
        input.use { stream ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            var total = 0
            while (true) {
                val read = stream.read(buffer)
                if (read == -1) break
                total += read
                if (total > maxBytes) {
                    throw IllegalStateException("Response body exceeds limit ($maxBytes bytes)")
                }
                out.write(buffer, 0, read)
            }
            return out.toString(Charsets.UTF_8.name())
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
        expectedSizeBytes: Long = 0L,
        onPausedChange: (paused: Boolean) -> Unit = {},
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!isTrustedUrl(url)) {
            return@withContext Result.failure(IllegalArgumentException("Untrusted download URL"))
        }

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

        val safeName = sanitizeApkFileName(fileName)
        val targetFile = File(downloadDir, safeName)
        if (targetFile.exists()) targetFile.delete()

        var downloadId = -1L
        try {
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setTitle(fileName)
                setMimeType("application/vnd.android.package-archive")
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setAllowedOverMetered(true)
                setAllowedOverRoaming(false)
                setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, safeName)
            }
            downloadId = dm.enqueue(request)

            val query = DownloadManager.Query().setFilterById(downloadId)
            var lastDownloaded = -1L
            var lastProgressAtMs = System.currentTimeMillis()
            var lastPausedState = false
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

                val now = System.currentTimeMillis()
                if (downloaded != lastDownloaded) {
                    lastDownloaded = downloaded
                    lastProgressAtMs = now
                }
                val isPaused = status == DownloadManager.STATUS_PAUSED
                if (isPaused != lastPausedState) {
                    lastPausedState = isPaused
                    withContext(Dispatchers.Main) {
                        onPausedChange(isPaused)
                    }
                }

                withContext(Dispatchers.Main) {
                    onProgress(downloaded, total)
                }

                when (status) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        if (targetFile.exists() && isDownloadedFileValid(targetFile.length(), expectedSizeBytes)) {
                            return@withContext Result.success(targetFile)
                        }
                        runCatching { targetFile.delete() }
                        return@withContext Result.failure(IllegalStateException("APK integrity check failed"))
                    }
                    DownloadManager.STATUS_FAILED -> {
                        return@withContext Result.failure(IllegalStateException(formatDmError(reason)))
                    }
                    DownloadManager.STATUS_PAUSED, DownloadManager.STATUS_PENDING -> {
                        if (now - lastProgressAtMs >= STALL_TIMEOUT_MS) {
                            runCatching { dm.remove(downloadId) }
                            return@withContext Result.failure(
                                IllegalStateException("stalled: ${formatDmPausedReason(reason)}"),
                            )
                        }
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

    internal fun formatDmError(reason: Int): String = when (reason) {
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

    internal fun formatDmPausedReason(reason: Int): String = when (reason) {
        DownloadManager.PAUSED_WAITING_FOR_NETWORK -> "waiting for network"
        DownloadManager.PAUSED_WAITING_TO_RETRY -> "waiting to retry"
        DownloadManager.PAUSED_QUEUED_FOR_WIFI -> "waiting for Wi-Fi"
        else -> "paused ($reason)"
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

    /** 在系统浏览器打开可信下载链接或 Releases 页面 */
    fun openInBrowser(context: Context, url: String) {
        val safeUrl = if (isTrustedUrl(url)) url else RELEASES_PAGE_URL
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "openInBrowser failed", e)
        }
    }
}

package com.jumptool.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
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
 * 在线更新检查与 APK 下载安装器（对接 GitHub Releases，无额外第三方网络库依赖）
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
                connectTimeout = 8_000
                readTimeout = 8_000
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
     * 流式下载 APK 到应用私有缓存目录（下载前清理旧包，支持协程取消，进度回调切回主线程）
     */
    suspend fun downloadApk(
        context: Context,
        url: String,
        fileName: String,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        // 清理历史下载残留，避免多版本 ~100MB APK 堆积
        dir.listFiles()?.forEach { old ->
            runCatching { old.delete() }
        }

        val safeName = fileName.replace(Regex("[^A-Za-z0-9._ -]"), "_").ifBlank { "zzjump-update.apk" }
        val targetFile = File(dir, safeName)
        val partFile = File(dir, "$safeName.part")

        var currentUrl = url
        var conn: HttpURLConnection? = null
        try {
            var redirects = 0
            while (redirects < 6) {
                coroutineContext.ensureActive()
                conn?.disconnect()
                conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    requestMethod = "GET"
                    connectTimeout = 15_000
                    readTimeout = 30_000
                    setRequestProperty("User-Agent", "zzjump-android")
                }
                val code = conn.responseCode
                if (code in listOf(301, 302, 303, 307, 308)) {
                    val loc = conn.getHeaderField("Location") ?: break
                    currentUrl = URL(URL(currentUrl), loc).toString()
                    redirects++
                    continue
                }
                if (code !in 200..299) {
                    return@withContext Result.failure(IllegalStateException("HTTP $code"))
                }
                break
            }

            val activeConn = conn ?: return@withContext Result.failure(IllegalStateException("no connection"))
            val total = activeConn.contentLengthLong
            var downloaded = 0L
            var lastEmit = 0L

            activeConn.inputStream.use { input ->
                FileOutputStream(partFile).use { output ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= 120L) {
                            lastEmit = now
                            val snapDone = downloaded
                            withContext(Dispatchers.Main) {
                                onProgress(snapDone, total)
                            }
                        }
                    }
                    output.flush()
                }
            }
            val finalDone = downloaded
            withContext(Dispatchers.Main) {
                onProgress(finalDone, total)
            }

            if (targetFile.exists()) targetFile.delete()
            if (!partFile.renameTo(targetFile)) {
                partFile.copyTo(targetFile, overwrite = true)
                partFile.delete()
            }
            Result.success(targetFile)
        } catch (e: CancellationException) {
            partFile.delete()
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "downloadApk failed", e)
            partFile.delete()
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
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

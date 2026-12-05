package com.jumptool.update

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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext

data class ReleaseUpdate(
    val tagName: String,
    val versionName: String,
    val notes: String,
    val releaseUrl: String,
    val apkUrl: String?,
    val apkName: String,
    val apkSizeBytes: Long,
    val apkSha256: String? = null,
)

sealed class UpdateCheckResult {
    data class Available(val update: ReleaseUpdate) : UpdateCheckResult()
    data object UpToDate : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

/**
 * 在线更新检查与 APK 下载安装器（OkHttp 4 TLS 1.3 + HTTP/2 单流直连 + Range 断流续传，
 * 直接落盘至内部 UFS 缓存 cacheDir/updates 避开 Android FUSE 慢写，并通过 GitHub 官方 SHA-256 整包校验）
 */
object UpdateChecker {
    private const val TAG = "UpdateChecker"
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/hihaboy/zzjump/releases/latest"
    const val RELEASES_PAGE_URL = "https://github.com/hihaboy/zzjump/releases"
    private const val MAX_API_RESPONSE_BYTES = 512 * 1024
    private const val MAX_DOWNLOAD_ATTEMPTS = 5
    private const val MAX_REDIRECTS = 6
    private const val PROGRESS_EMIT_INTERVAL_MS = 150L
    private const val READ_BUFFER_BYTES = 128 * 1024
    private const val WRITE_BUFFER_BYTES = 256 * 1024

    private val TRUSTED_HOSTS = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "github-releases.githubusercontent.com",
    )

    // 共享 OkHttp 4 实例：复用连接池与 TLS 1.3 会话，手动逐跳重定向以严格校验域名白名单
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(true)
            .build()
    }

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

    /** 格式化下载进度与实时网速文案（避免 String.format 解析未转义的 '%'） */
    fun formatDownloadProgress(
        downloadedBytes: Long,
        totalBytes: Long,
        speedBytesPerSec: Long = 0L,
    ): String {
        val safeDone = downloadedBytes.coerceAtLeast(0L)
        val mbDone = safeDone / (1024f * 1024f)
        val base = if (totalBytes > 0L) {
            val pct = ((safeDone.toDouble() / totalBytes.toDouble()).coerceIn(0.0, 1.0) * 100).toInt()
            val mbTotal = totalBytes / (1024f * 1024f)
            "$pct% · " + String.format(Locale.US, "%.1f / %.1f MB", mbDone, mbTotal)
        } else {
            String.format(Locale.US, "%.1f MB", mbDone)
        }
        return if (speedBytesPerSec > 0L) {
            "$base · ${formatSpeed(speedBytesPerSec)}"
        } else {
            base
        }
    }

    private fun formatSpeed(bytesPerSec: Long): String {
        return if (bytesPerSec >= 1024L * 1024L) {
            String.format(Locale.US, "%.1f MB/s", bytesPerSec / (1024f * 1024f))
        } else {
            val kb = (bytesPerSec / 1024L).coerceAtLeast(1L)
            "$kb KB/s"
        }
    }

    /** 解析 GitHub Release asset.digest（格式如 "sha256:xxxx..."）为 64 位小写十六进制 */
    internal fun parseSha256Digest(rawDigest: String?): String? {
        if (rawDigest.isNullOrBlank()) return null
        val hex = rawDigest.trim().removePrefix("sha256:").removePrefix("SHA256:").lowercase()
        return if (hex.length == 64 && hex.all { it in '0'..'9' || it in 'a'..'f' }) hex else null
    }

    internal fun computeSha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(READ_BUFFER_BYTES)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun verifySha256(file: File, expectedSha256: String?): Boolean {
        if (expectedSha256.isNullOrBlank()) return true
        return computeSha256Hex(file).equals(expectedSha256, ignoreCase = true)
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
        try {
            val request = Request.Builder()
                .url(LATEST_RELEASE_API)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "zzjump-android/$currentVersion")
                .build()

            httpClient.newCall(request).execute().use { response ->
                val code = response.code
                if (code == 404) {
                    return@withContext UpdateCheckResult.UpToDate
                }
                if (code == 403) {
                    return@withContext UpdateCheckResult.Error("HTTP 403 (rate limited)")
                }
                if (code !in 200..299) {
                    return@withContext UpdateCheckResult.Error("HTTP $code")
                }

                val stream = response.body?.byteStream()
                    ?: return@withContext UpdateCheckResult.Error("Empty response")
                val body = readLimitedUtf8(stream, MAX_API_RESPONSE_BYTES)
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
                var apkSha256: String? = null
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
                                apkSha256 = parseSha256Digest(asset.optString("digest", ""))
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
                        apkSha256 = apkSha256,
                    ),
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "checkLatestRelease failed", e)
            UpdateCheckResult.Error(e.message ?: e::class.java.simpleName)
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
     * 使用 OkHttp 4（TLS 1.3 + HTTP/2）单流直连下载 APK 至应用内部高速缓存目录（cacheDir/updates），
     * 零存储权限、零 Android FUSE 损耗、零二次拷贝合并，支持断流 Range 自动续传与 SHA-256 整包校验。
     */
    suspend fun downloadApk(
        context: Context,
        url: String,
        fileName: String,
        expectedSizeBytes: Long = 0L,
        expectedSha256: String? = null,
        onProgress: (downloadedBytes: Long, totalBytes: Long, speedBytesPerSec: Long) -> Unit,
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!isTrustedUrl(url)) {
            return@withContext Result.failure(IllegalArgumentException("Untrusted download URL"))
        }

        val updateDir = File(context.cacheDir, "updates").apply { mkdirs() }
        val safeName = sanitizeApkFileName(fileName)
        val partName = "$safeName.part"

        // 清理 cacheDir/updates 下其他版本的旧包，保留当前版本 .part 便于断点续传
        updateDir.listFiles()?.forEach { old ->
            val name = old.name
            val isCurrent = name == safeName || name == partName
            val isUpdateArtifact = name.endsWith(".apk", ignoreCase = true) ||
                name.contains(".apk.part", ignoreCase = true)
            if (isUpdateArtifact && !isCurrent) {
                runCatching { old.delete() }
            }
        }
        // 顺手清理早期版本残留在外部 Download 目录的旧包，释放用户存储空间
        runCatching {
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.listFiles()?.forEach { old ->
                val name = old.name
                if (name.endsWith(".apk", ignoreCase = true) || name.contains(".apk.part", ignoreCase = true)) {
                    runCatching { old.delete() }
                }
            }
        }

        val targetFile = File(updateDir, safeName)
        downloadFileWithResume(
            url = url,
            targetFile = targetFile,
            expectedSizeBytes = expectedSizeBytes,
            expectedSha256 = expectedSha256,
            onProgress = { downloaded, total, speed ->
                withContext(Dispatchers.Main) {
                    onProgress(downloaded, total, speed)
                }
            },
        ).onFailure { err ->
            Log.e(TAG, "downloadApk failed: ${err.message}", err)
        }
    }

    internal suspend fun downloadFileWithResume(
        url: String,
        targetFile: File,
        expectedSizeBytes: Long = 0L,
        expectedSha256: String? = null,
        maxAttempts: Int = MAX_DOWNLOAD_ATTEMPTS,
        urlValidator: (String) -> Boolean = ::isTrustedUrl,
        onProgress: suspend (downloadedBytes: Long, totalBytes: Long, speedBytesPerSec: Long) -> Unit,
    ): Result<File> = coroutineScope {
        if (!urlValidator(url)) {
            return@coroutineScope Result.failure(IllegalArgumentException("Untrusted download URL"))
        }
        targetFile.parentFile?.mkdirs()

        // 若目标版本已完整下载且校验通过，直接复用
        if (targetFile.exists()) {
            if (isDownloadedFileValid(targetFile.length(), expectedSizeBytes) &&
                verifySha256(targetFile, expectedSha256)
            ) {
                onProgress(targetFile.length(), targetFile.length(), 0L)
                return@coroutineScope Result.success(targetFile)
            }
            runCatching { targetFile.delete() }
        }

        val partFile = File(targetFile.parentFile, "${targetFile.name}.part")
        if (partFile.exists() && expectedSizeBytes > 0L && partFile.length() > expectedSizeBytes) {
            runCatching { partFile.delete() }
        }

        var lastError: Throwable = IllegalStateException("Download failed")
        for (attempt in 1..maxAttempts.coerceAtLeast(1)) {
            coroutineContext.ensureActive()
            var activeCall: Call? = null
            var response: Response? = null
            try {
                var resumeOffset = if (partFile.exists()) partFile.length() else 0L
                if (expectedSizeBytes > 0L && resumeOffset == expectedSizeBytes) {
                    if (verifySha256(partFile, expectedSha256)) {
                        movePartToTarget(partFile, targetFile)
                        onProgress(expectedSizeBytes, expectedSizeBytes, 0L)
                        return@coroutineScope Result.success(targetFile)
                    }
                    runCatching { partFile.delete() }
                    resumeOffset = 0L
                }

                val opened = executeFollowingTrustedRedirects(
                    initialUrl = url,
                    rangeHeader = if (resumeOffset > 0L) "bytes=$resumeOffset-" else null,
                    urlValidator = urlValidator,
                    onCallCreated = { activeCall = it },
                )
                response = opened
                val code = opened.code

                if (code == 416) {
                    runCatching { partFile.delete() }
                    lastError = IOException("HTTP 416 range reset")
                    continue
                }
                if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                    val err = IOException("HTTP $code")
                    if (code in 500..599 || code == 429 || code == 408) {
                        lastError = err
                        if (attempt < maxAttempts) {
                            delay(attempt * 1000L)
                            continue
                        }
                    }
                    return@coroutineScope Result.failure(err)
                }

                val isPartial = code == HttpURLConnection.HTTP_PARTIAL && resumeOffset > 0L
                if (!isPartial) {
                    resumeOffset = 0L
                }
                val body = opened.body ?: throw IOException("Empty response body")
                val contentLength = body.contentLength()
                val totalBytes = resolveTotalBytes(
                    isPartial = isPartial,
                    resumeOffset = resumeOffset,
                    contentLength = contentLength,
                    contentRangeHeader = opened.header("Content-Range"),
                    expectedSizeBytes = expectedSizeBytes,
                )

                val downloadedCounter = AtomicLong(resumeOffset)
                // 从 0 字节开始下载时边下边算 SHA-256，完成后零额外读盘校验
                val inlineDigest = if (!isPartial && !expectedSha256.isNullOrBlank()) {
                    MessageDigest.getInstance("SHA-256")
                } else {
                    null
                }

                val reporter = launch {
                    var prevBytes = resumeOffset
                    var prevTimeMs = System.currentTimeMillis()
                    var emaSpeed = 0.0
                    onProgress(resumeOffset, totalBytes, 0L)
                    while (isActive) {
                        delay(PROGRESS_EMIT_INTERVAL_MS)
                        val nowMs = System.currentTimeMillis()
                        val curBytes = downloadedCounter.get()
                        val dtMs = (nowMs - prevTimeMs).coerceAtLeast(1L)
                        val delta = (curBytes - prevBytes).coerceAtLeast(0L)
                        val instSpeed = delta * 1000.0 / dtMs
                        emaSpeed = if (emaSpeed <= 0.0) instSpeed else emaSpeed * 0.65 + instSpeed * 0.35
                        prevBytes = curBytes
                        prevTimeMs = nowMs
                        onProgress(curBytes, totalBytes, emaSpeed.toLong())
                    }
                }

                try {
                    body.byteStream().use { input ->
                        BufferedOutputStream(FileOutputStream(partFile, isPartial), WRITE_BUFFER_BYTES).use { output ->
                            val buffer = ByteArray(READ_BUFFER_BYTES)
                            while (true) {
                                coroutineContext.ensureActive()
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                inlineDigest?.update(buffer, 0, read)
                                downloadedCounter.addAndGet(read.toLong())
                            }
                            output.flush()
                        }
                    }
                } finally {
                    reporter.cancel()
                }

                val downloaded = downloadedCounter.get()
                onProgress(downloaded, totalBytes, 0L)

                val targetTotal = if (expectedSizeBytes > 0L) expectedSizeBytes else totalBytes
                if (targetTotal > 0L && downloaded < targetTotal) {
                    throw EOFException("Incomplete download ($downloaded/$targetTotal)")
                }
                if (!isDownloadedFileValid(partFile.length(), expectedSizeBytes)) {
                    runCatching { partFile.delete() }
                    return@coroutineScope Result.failure(IllegalStateException("APK integrity check failed"))
                }

                val shaOk = if (inlineDigest != null && !expectedSha256.isNullOrBlank()) {
                    val actualHex = inlineDigest.digest().joinToString("") { "%02x".format(it) }
                    actualHex.equals(expectedSha256, ignoreCase = true)
                } else {
                    verifySha256(partFile, expectedSha256)
                }
                if (!shaOk) {
                    runCatching { partFile.delete() }
                    throw IOException("APK SHA-256 mismatch")
                }

                movePartToTarget(partFile, targetFile)
                return@coroutineScope Result.success(targetFile)
            } catch (e: CancellationException) {
                activeCall?.cancel()
                throw e
            } catch (e: SecurityException) {
                return@coroutineScope Result.failure(e)
            } catch (e: IOException) {
                lastError = e
                if (attempt < maxAttempts) {
                    delay(attempt * 1000L)
                }
            } catch (e: Exception) {
                return@coroutineScope Result.failure(e)
            } finally {
                runCatching { response?.close() }
            }
        }
        Result.failure(lastError)
    }

    private fun executeFollowingTrustedRedirects(
        initialUrl: String,
        rangeHeader: String?,
        urlValidator: (String) -> Boolean,
        onCallCreated: (Call) -> Unit,
    ): Response {
        var currentUrl = initialUrl
        for (hop in 0..MAX_REDIRECTS) {
            if (!urlValidator(currentUrl)) {
                throw SecurityException("Untrusted redirect URL")
            }
            val reqBuilder = Request.Builder()
                .url(currentUrl)
                .header("User-Agent", "zzjump-android")
                .header("Accept", "application/octet-stream, */*")
                // 禁用透明 gzip，确保 Content-Length 与字节续传偏移一致
                .header("Accept-Encoding", "identity")
            if (!rangeHeader.isNullOrBlank()) {
                reqBuilder.header("Range", rangeHeader)
            }
            val call = httpClient.newCall(reqBuilder.build())
            onCallCreated(call)
            val response = call.execute()
            val code = response.code
            if (code in setOf(301, 302, 303, 307, 308)) {
                val location = response.header("Location")
                val resolved = if (!location.isNullOrBlank()) {
                    response.request.url.resolve(location)?.toString()
                } else {
                    null
                }
                response.close()
                if (resolved.isNullOrBlank()) {
                    throw IOException("Redirect missing Location")
                }
                currentUrl = resolved
                continue
            }
            return response
        }
        throw IOException("Too many redirects")
    }

    internal fun parseContentRangeTotal(header: String?): Long {
        if (header.isNullOrBlank()) return -1L
        val totalPart = header.substringAfter('/', "").trim()
        return totalPart.toLongOrNull()?.takeIf { it > 0L } ?: -1L
    }

    private fun resolveTotalBytes(
        isPartial: Boolean,
        resumeOffset: Long,
        contentLength: Long,
        contentRangeHeader: String?,
        expectedSizeBytes: Long,
    ): Long {
        if (isPartial) {
            val fromRange = parseContentRangeTotal(contentRangeHeader)
            if (fromRange > 0L) return fromRange
            if (contentLength > 0L) return resumeOffset + contentLength
        } else if (contentLength > 0L) {
            return contentLength
        }
        return expectedSizeBytes.takeIf { it > 0L } ?: -1L
    }

    private fun movePartToTarget(partFile: File, targetFile: File) {
        if (targetFile.exists()) {
            targetFile.delete()
        }
        if (!partFile.renameTo(targetFile)) {
            partFile.copyTo(targetFile, overwrite = true)
            partFile.delete()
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

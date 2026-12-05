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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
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
 * 在线更新检查与 APK 下载安装器（对接 GitHub Releases，进程内流式下载 + Range 断点续传，复用应用自身 VPN/网络通道）
 */
object UpdateChecker {
    private const val TAG = "UpdateChecker"
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/hihaboy/zzjump/releases/latest"
    const val RELEASES_PAGE_URL = "https://github.com/hihaboy/zzjump/releases"
    private const val MAX_API_RESPONSE_BYTES = 512 * 1024
    private const val MAX_DOWNLOAD_ATTEMPTS = 5
    private const val MAX_REDIRECTS = 6
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val PROGRESS_EMIT_INTERVAL_MS = 150L
    private const val PARALLEL_CHUNKS = 4
    private const val MIN_PARALLEL_BYTES = 2L * 1024L * 1024L
    private const val READ_BUFFER_BYTES = 128 * 1024
    private const val WRITE_BUFFER_BYTES = 256 * 1024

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
        val buffer = ByteArray(32 * 1024)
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
     * 在应用进程内下载 APK 到应用专属外部下载目录（零存储权限，复用应用自身 VPN/代理通道）：
     * - 探测支持 Range 且文件 >= 2 MB 时自动启用 4 路并发分片下载，大幅提升跨境高延迟网络吞吐；
     * - 每片独立断点续传、256 KB 缓冲写盘、非阻塞实时进度与网速上报，最终做 SHA-256 整包校验。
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

        val downloadDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: return@withContext Result.failure(IllegalStateException("Storage unavailable"))
        downloadDir.mkdirs()

        val safeName = sanitizeApkFileName(fileName)
        val partPrefix = "$safeName.part"
        // 清理其他版本的残留安装包与分片，保留当前版本分片以便手动重试时断点续传
        downloadDir.listFiles()?.forEach { old ->
            val name = old.name
            val isCurrent = name == safeName || name == partPrefix || name.startsWith("$partPrefix.")
            val isUpdateArtifact = name.endsWith(".apk", ignoreCase = true) ||
                name.contains(".apk.part", ignoreCase = true)
            if (isUpdateArtifact && !isCurrent) {
                runCatching { old.delete() }
            }
        }

        val targetFile = File(downloadDir, safeName)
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

    private data class ProbeResult(
        val resolvedUrl: String,
        val supportsRange: Boolean,
        val totalBytes: Long,
    )

    internal suspend fun downloadFileWithResume(
        url: String,
        targetFile: File,
        expectedSizeBytes: Long = 0L,
        expectedSha256: String? = null,
        maxAttempts: Int = MAX_DOWNLOAD_ATTEMPTS,
        parallelChunks: Int = PARALLEL_CHUNKS,
        minParallelBytes: Long = MIN_PARALLEL_BYTES,
        urlValidator: (String) -> Boolean = ::isTrustedUrl,
        onProgress: suspend (downloadedBytes: Long, totalBytes: Long, speedBytesPerSec: Long) -> Unit,
    ): Result<File> {
        if (!urlValidator(url)) {
            return Result.failure(IllegalArgumentException("Untrusted download URL"))
        }
        targetFile.parentFile?.mkdirs()

        // 若目标版本已完整下载且校验通过，直接复用
        if (targetFile.exists()) {
            if (isDownloadedFileValid(targetFile.length(), expectedSizeBytes) &&
                verifySha256(targetFile, expectedSha256)
            ) {
                onProgress(targetFile.length(), targetFile.length(), 0L)
                return Result.success(targetFile)
            }
            runCatching { targetFile.delete() }
        }

        // 优先探测一次 302 直链与 Range 能力，满足条件走 4 路并发分片下载
        if (parallelChunks > 1) {
            val probe = try {
                probeDownloadSource(url, expectedSizeBytes, urlValidator)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                return Result.failure(e)
            } catch (_: Exception) {
                null
            }
            if (probe != null && probe.supportsRange && probe.totalBytes >= minParallelBytes) {
                val parallelResult = downloadParallelChunks(
                    initialUrl = url,
                    resolvedUrl = probe.resolvedUrl,
                    targetFile = targetFile,
                    totalBytes = probe.totalBytes,
                    expectedSizeBytes = expectedSizeBytes,
                    expectedSha256 = expectedSha256,
                    chunkCount = parallelChunks,
                    maxAttempts = maxAttempts,
                    urlValidator = urlValidator,
                    onProgress = onProgress,
                )
                if (parallelResult.isSuccess || parallelResult.exceptionOrNull() is SecurityException) {
                    return parallelResult
                }
                // 并发阶段若因极端服务端限制失败，清理分片并回退单流重试一次
                cleanupChunkFiles(targetFile, parallelChunks)
            }
        }

        return downloadSingleStream(
            url = url,
            targetFile = targetFile,
            expectedSizeBytes = expectedSizeBytes,
            expectedSha256 = expectedSha256,
            maxAttempts = maxAttempts,
            urlValidator = urlValidator,
            onProgress = onProgress,
        )
    }

    private fun probeDownloadSource(
        initialUrl: String,
        expectedSizeBytes: Long,
        urlValidator: (String) -> Boolean,
    ): ProbeResult? {
        val (resolvedUrl, conn) = openFollowingTrustedRedirects(
            initialUrl = initialUrl,
            rangeHeader = "bytes=0-0",
            urlValidator = urlValidator,
        )
        return try {
            val code = conn.responseCode
            when (code) {
                HttpURLConnection.HTTP_PARTIAL -> {
                    val rangeTotal = parseContentRangeTotal(conn.getHeaderField("Content-Range"))
                    val total = if (rangeTotal > 0L) rangeTotal else expectedSizeBytes
                    ProbeResult(resolvedUrl = resolvedUrl, supportsRange = total > 0L, totalBytes = total)
                }
                HttpURLConnection.HTTP_OK -> {
                    val total = conn.contentLengthLong.takeIf { it > 0L } ?: expectedSizeBytes
                    ProbeResult(resolvedUrl = resolvedUrl, supportsRange = false, totalBytes = total)
                }
                else -> null
            }
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun downloadParallelChunks(
        initialUrl: String,
        resolvedUrl: String,
        targetFile: File,
        totalBytes: Long,
        expectedSizeBytes: Long,
        expectedSha256: String?,
        chunkCount: Int,
        maxAttempts: Int,
        urlValidator: (String) -> Boolean,
        onProgress: suspend (downloadedBytes: Long, totalBytes: Long, speedBytesPerSec: Long) -> Unit,
    ): Result<File> = coroutineScope {
        val chunkSize = (totalBytes + chunkCount - 1L) / chunkCount
        val ranges = (0 until chunkCount).mapNotNull { idx ->
            val start = idx * chunkSize
            if (start >= totalBytes) {
                null
            } else {
                val end = minOf(totalBytes - 1L, start + chunkSize - 1L)
                Triple(idx, start, end)
            }
        }
        val chunkFiles = ranges.map { (idx, start, end) ->
            val file = File(targetFile.parentFile, "${targetFile.name}.part.$idx")
            val expectedLen = end - start + 1L
            if (file.exists() && file.length() > expectedLen) {
                runCatching { file.delete() }
            }
            file
        }

        val initialDone = chunkFiles.sumOf { if (it.exists()) it.length() else 0L }
        val downloadedCounter = AtomicLong(initialDone)

        val reporter = launch {
            var prevBytes = initialDone
            var prevTimeMs = System.currentTimeMillis()
            var emaSpeed = 0.0
            onProgress(initialDone, totalBytes, 0L)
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
            val jobs = ranges.mapIndexed { listIdx, (_, start, end) ->
                val chunkFile = chunkFiles[listIdx]
                async(Dispatchers.IO) {
                    downloadChunkWithRetry(
                        initialUrl = initialUrl,
                        resolvedUrl = resolvedUrl,
                        chunkFile = chunkFile,
                        rangeStart = start,
                        rangeEnd = end,
                        maxAttempts = maxAttempts,
                        urlValidator = urlValidator,
                        downloadedCounter = downloadedCounter,
                    )
                }
            }
            jobs.awaitAll()
            reporter.cancel()
            onProgress(totalBytes, totalBytes, 0L)

            // 流式拼接分片并同步计算 SHA-256，校验通过后再原子落盘
            val mergedPart = File(targetFile.parentFile, "${targetFile.name}.part")
            val digest = if (!expectedSha256.isNullOrBlank()) MessageDigest.getInstance("SHA-256") else null
            val copyBuf = ByteArray(READ_BUFFER_BYTES)
            BufferedOutputStream(FileOutputStream(mergedPart, false), WRITE_BUFFER_BYTES).use { out ->
                for (chunkFile in chunkFiles) {
                    FileInputStream(chunkFile).use { input ->
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(copyBuf)
                            if (read == -1) break
                            out.write(copyBuf, 0, read)
                            digest?.update(copyBuf, 0, read)
                        }
                    }
                }
                out.flush()
            }

            val sizeOk = isDownloadedFileValid(mergedPart.length(), expectedSizeBytes) &&
                mergedPart.length() == totalBytes
            val shaOk = if (digest != null && !expectedSha256.isNullOrBlank()) {
                val actualHex = digest.digest().joinToString("") { "%02x".format(it) }
                actualHex.equals(expectedSha256, ignoreCase = true)
            } else {
                true
            }
            if (!sizeOk || !shaOk) {
                runCatching { mergedPart.delete() }
                cleanupChunkFiles(targetFile, chunkCount)
                val msg = if (!shaOk) "APK SHA-256 mismatch" else "APK integrity check failed"
                return@coroutineScope Result.failure(IOException(msg))
            }

            movePartToTarget(mergedPart, targetFile)
            cleanupChunkFiles(targetFile, chunkCount)
            Result.success(targetFile)
        } catch (e: CancellationException) {
            reporter.cancel()
            throw e
        } catch (e: Exception) {
            reporter.cancel()
            Result.failure(e)
        }
    }

    private suspend fun downloadChunkWithRetry(
        initialUrl: String,
        resolvedUrl: String,
        chunkFile: File,
        rangeStart: Long,
        rangeEnd: Long,
        maxAttempts: Int,
        urlValidator: (String) -> Boolean,
        downloadedCounter: AtomicLong,
    ) {
        val expectedLen = rangeEnd - rangeStart + 1L
        var lastError: Throwable = IOException("Chunk download failed")
        for (attempt in 1..maxAttempts.coerceAtLeast(1)) {
            coroutineContext.ensureActive()
            var conn: HttpURLConnection? = null
            try {
                val existing = if (chunkFile.exists()) chunkFile.length() else 0L
                if (existing == expectedLen) return
                val curStart = rangeStart + existing
                // 首次优先直连已解析的 CDN 地址省去重复 302；重试时回到原始 URL 获取新鲜签名链接
                val targetUrl = if (attempt == 1) resolvedUrl else initialUrl
                val (_, opened) = openFollowingTrustedRedirects(
                    initialUrl = targetUrl,
                    rangeHeader = "bytes=$curStart-$rangeEnd",
                    urlValidator = urlValidator,
                )
                conn = opened
                val code = conn.responseCode
                if (code != HttpURLConnection.HTTP_PARTIAL) {
                    throw IOException("Chunk expected HTTP 206, got $code")
                }

                var chunkWritten = existing
                conn.inputStream.use { input ->
                    BufferedOutputStream(FileOutputStream(chunkFile, existing > 0L), WRITE_BUFFER_BYTES).use { out ->
                        val buffer = ByteArray(READ_BUFFER_BYTES)
                        while (chunkWritten < expectedLen) {
                            coroutineContext.ensureActive()
                            val toRead = minOf(buffer.size.toLong(), expectedLen - chunkWritten).toInt()
                            val read = input.read(buffer, 0, toRead)
                            if (read == -1) break
                            out.write(buffer, 0, read)
                            chunkWritten += read
                            downloadedCounter.addAndGet(read.toLong())
                        }
                        out.flush()
                    }
                }
                if (chunkWritten < expectedLen) {
                    throw EOFException("Incomplete chunk ($chunkWritten/$expectedLen)")
                }
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: SecurityException) {
                throw e
            } catch (e: IOException) {
                lastError = e
                if (attempt < maxAttempts) {
                    delay(attempt * 1000L)
                }
            } finally {
                conn?.disconnect()
            }
        }
        throw lastError
    }

    private fun cleanupChunkFiles(targetFile: File, chunkCount: Int) {
        for (idx in 0 until chunkCount) {
            val f = File(targetFile.parentFile, "${targetFile.name}.part.$idx")
            if (f.exists()) runCatching { f.delete() }
        }
    }

    private suspend fun downloadSingleStream(
        url: String,
        targetFile: File,
        expectedSizeBytes: Long,
        expectedSha256: String?,
        maxAttempts: Int,
        urlValidator: (String) -> Boolean,
        onProgress: suspend (downloadedBytes: Long, totalBytes: Long, speedBytesPerSec: Long) -> Unit,
    ): Result<File> = coroutineScope {
        val partFile = File(targetFile.parentFile, "${targetFile.name}.part")
        if (partFile.exists() && expectedSizeBytes > 0L && partFile.length() > expectedSizeBytes) {
            runCatching { partFile.delete() }
        }

        var lastError: Throwable = IllegalStateException("Download failed")
        for (attempt in 1..maxAttempts.coerceAtLeast(1)) {
            coroutineContext.ensureActive()
            var conn: HttpURLConnection? = null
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

                val (_, opened) = openFollowingTrustedRedirects(
                    initialUrl = url,
                    rangeHeader = if (resumeOffset > 0L) "bytes=$resumeOffset-" else null,
                    urlValidator = urlValidator,
                )
                conn = opened
                val code = conn.responseCode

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
                val contentLength = conn.contentLengthLong
                val totalBytes = resolveTotalBytes(
                    isPartial = isPartial,
                    resumeOffset = resumeOffset,
                    contentLength = contentLength,
                    contentRangeHeader = conn.getHeaderField("Content-Range"),
                    expectedSizeBytes = expectedSizeBytes,
                )

                val downloadedCounter = AtomicLong(resumeOffset)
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
                    conn.inputStream.use { input ->
                        BufferedOutputStream(FileOutputStream(partFile, isPartial), WRITE_BUFFER_BYTES).use { output ->
                            val buffer = ByteArray(READ_BUFFER_BYTES)
                            while (true) {
                                coroutineContext.ensureActive()
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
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
                if (!verifySha256(partFile, expectedSha256)) {
                    runCatching { partFile.delete() }
                    throw IOException("APK SHA-256 mismatch")
                }

                movePartToTarget(partFile, targetFile)
                return@coroutineScope Result.success(targetFile)
            } catch (e: CancellationException) {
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
                conn?.disconnect()
            }
        }
        Result.failure(lastError)
    }

    private fun openFollowingTrustedRedirects(
        initialUrl: String,
        rangeHeader: String?,
        urlValidator: (String) -> Boolean,
    ): Pair<String, HttpURLConnection> {
        var currentUrl = initialUrl
        for (hop in 0..MAX_REDIRECTS) {
            if (!urlValidator(currentUrl)) {
                throw SecurityException("Untrusted redirect URL")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", "zzjump-android")
                setRequestProperty("Accept", "application/octet-stream, */*")
                // 禁用透明 gzip，确保 Content-Length 与字节续传偏移一致
                setRequestProperty("Accept-Encoding", "identity")
                if (!rangeHeader.isNullOrBlank()) {
                    setRequestProperty("Range", rangeHeader)
                }
            }
            val code = conn.responseCode
            if (code in setOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IOException("Redirect missing Location")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
                continue
            }
            return currentUrl to conn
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

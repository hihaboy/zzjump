package com.jumptool.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

data class ReleaseUpdate(
    val tagName: String,
    val versionName: String,
    val notes: String,
    val releaseUrl: String,
    val apkUrl: String?,
    val apkSizeBytes: Long,
)

sealed class UpdateCheckResult {
    data class Available(val update: ReleaseUpdate) : UpdateCheckResult()
    data object UpToDate : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

/**
 * 在线版本检查器（对接 GitHub Releases，发现新版本后引导至系统浏览器下载 APK）
 */
object UpdateChecker {
    private const val TAG = "UpdateChecker"
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/hihaboy/zzjump/releases/latest"
    const val RELEASES_PAGE_URL = "https://github.com/hihaboy/zzjump/releases"
    private const val MAX_API_RESPONSE_BYTES = 512 * 1024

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
            var apkSize = 0L
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        val candidateUrl = asset.optString("browser_download_url", "").trim()
                        if (isTrustedUrl(candidateUrl)) {
                            apkUrl = candidateUrl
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
                    apkSizeBytes = apkSize,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "checkLatestRelease failed", e)
            UpdateCheckResult.Error(e.message ?: e::class.java.simpleName)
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

    /** 在系统浏览器打开可信 APK 下载链接或 Releases 页面 */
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

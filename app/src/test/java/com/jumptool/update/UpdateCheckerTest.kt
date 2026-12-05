package com.jumptool.update

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class UpdateCheckerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun isNewerVersion_handlesSemanticComparisons() {
        assertTrue(UpdateChecker.isNewerVersion("v1.0.2", "1.0.1"))
        assertTrue(UpdateChecker.isNewerVersion("v1.1.0", "1.0.9"))
        assertTrue(UpdateChecker.isNewerVersion("2.0.0", "1.9.9"))
        assertTrue(UpdateChecker.isNewerVersion("v1.0.1.1", "1.0.1"))
        assertTrue(UpdateChecker.isNewerVersion("v1.2.0-beta", "1.1.9"))

        assertFalse(UpdateChecker.isNewerVersion("v1.0.1", "1.0.1"))
        assertFalse(UpdateChecker.isNewerVersion("1.0.1", "v1.0.1"))
        assertFalse(UpdateChecker.isNewerVersion("v1.0.0", "1.0.1"))
        assertFalse(UpdateChecker.isNewerVersion("v0.9.9", "1.0.0"))
        assertFalse(UpdateChecker.isNewerVersion("", "1.0.1"))
    }

    @Test
    fun isTrustedUrl_allowsOnlyHttpsGithubReleaseHosts() {
        assertTrue(UpdateChecker.isTrustedUrl("https://github.com/hihaboy/zzjump/releases/tag/v1.0.3"))
        assertTrue(UpdateChecker.isTrustedUrl("https://objects.githubusercontent.com/github-production-release-asset/foo.apk"))
        assertTrue(UpdateChecker.isTrustedUrl("https://release-assets.githubusercontent.com/zzjump.apk"))

        assertFalse(UpdateChecker.isTrustedUrl("http://github.com/hihaboy/zzjump/releases"))
        assertFalse(UpdateChecker.isTrustedUrl("https://github.com.evil.com/zzjump.apk"))
        assertFalse(UpdateChecker.isTrustedUrl("https://evilgithub.com/zzjump.apk"))
        assertFalse(UpdateChecker.isTrustedUrl("file:///sdcard/zzjump.apk"))
        assertFalse(UpdateChecker.isTrustedUrl("javascript:alert(1)"))
        assertFalse(UpdateChecker.isTrustedUrl(""))
        assertFalse(UpdateChecker.isTrustedUrl(null))
        assertFalse(UpdateChecker.isTrustedUrl("not a url"))
    }

    @Test
    fun sanitizeApkFileName_removesUnsafePathCharactersAndAppendsSuffix() {
        assertEquals("zzjump_v1.0.3.apk", UpdateChecker.sanitizeApkFileName("zzjump v1.0.3.apk"))
        assertEquals("evil.apk", UpdateChecker.sanitizeApkFileName("../../evil.apk"))
        assertEquals("zzjump-1.0.4.apk", UpdateChecker.sanitizeApkFileName("zzjump-1.0.4"))
        assertEquals("zzjump-update.apk", UpdateChecker.sanitizeApkFileName("   "))
    }

    @Test
    fun isDownloadedFileValid_checksNonEmptyAndExpectedSize() {
        assertTrue(UpdateChecker.isDownloadedFileValid(actualBytes = 1024L, expectedBytes = 1024L))
        assertTrue(UpdateChecker.isDownloadedFileValid(actualBytes = 1024L, expectedBytes = 0L))
        assertFalse(UpdateChecker.isDownloadedFileValid(actualBytes = 0L, expectedBytes = 0L))
        assertFalse(UpdateChecker.isDownloadedFileValid(actualBytes = 512L, expectedBytes = 1024L))
        assertFalse(UpdateChecker.isDownloadedFileValid(actualBytes = -1L, expectedBytes = 1024L))
    }

    @Test
    fun parseContentRangeTotal_extractsTotalLengthSafely() {
        assertEquals(101_144_935L, UpdateChecker.parseContentRangeTotal("bytes 0-0/101144935"))
        assertEquals(500L, UpdateChecker.parseContentRangeTotal("bytes 100-199/500"))
        assertEquals(-1L, UpdateChecker.parseContentRangeTotal("bytes 0-10/*"))
        assertEquals(-1L, UpdateChecker.parseContentRangeTotal(null))
        assertEquals(-1L, UpdateChecker.parseContentRangeTotal("invalid"))
    }

    @Test
    fun parseSha256Digest_validatesHexAndPrefix() {
        val validHex = "a05ebd1bfae27cf3cf1d42f94385c7fb045ecc50085503d7c2b942895216b1c1"
        assertEquals(validHex, UpdateChecker.parseSha256Digest("sha256:$validHex"))
        assertEquals(validHex, UpdateChecker.parseSha256Digest("SHA256:${validHex.uppercase()}"))
        assertEquals(validHex, UpdateChecker.parseSha256Digest(validHex))
        assertEquals(null, UpdateChecker.parseSha256Digest("sha256:short"))
        assertEquals(null, UpdateChecker.parseSha256Digest("sha256:${"z".repeat(64)}"))
        assertEquals(null, UpdateChecker.parseSha256Digest(""))
        assertEquals(null, UpdateChecker.parseSha256Digest(null))
    }

    @Test
    fun formatDownloadProgress_formatsPercentageAndSizesSafely() {
        val total = 100L * 1024L * 1024L
        assertEquals("0% · 0.0 / 100.0 MB", UpdateChecker.formatDownloadProgress(0L, total))
        assertEquals("50% · 50.0 / 100.0 MB", UpdateChecker.formatDownloadProgress(total / 2, total))
        assertEquals("100% · 100.0 / 100.0 MB", UpdateChecker.formatDownloadProgress(total, total))
        assertEquals("12.5 MB", UpdateChecker.formatDownloadProgress((12.5 * 1024 * 1024).toLong(), -1L))
        assertEquals(
            "50% · 50.0 / 100.0 MB · 512 KB/s",
            UpdateChecker.formatDownloadProgress(total / 2, total, 512L * 1024L),
        )
        assertEquals(
            "50% · 50.0 / 100.0 MB · 4.5 MB/s",
            UpdateChecker.formatDownloadProgress(total / 2, total, (4.5 * 1024 * 1024).toLong()),
        )
    }

    private fun startMiniHttpServer(
        handler: (path: String, headers: Map<String, String>, out: OutputStream) -> Unit,
    ): Pair<ServerSocket, Thread> {
        val server = ServerSocket(0, 32, InetAddress.getByName("127.0.0.1"))
        val worker = thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = try {
                    server.accept()
                } catch (_: Exception) {
                    break
                }
                thread(isDaemon = true) {
                    try {
                        socket.use { s ->
                            val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.ISO_8859_1))
                            val requestLine = reader.readLine() ?: return@use
                            val path = requestLine.split(' ').getOrNull(1) ?: "/"
                            val headers = mutableMapOf<String, String>()
                            while (true) {
                                val line = reader.readLine() ?: break
                                if (line.isEmpty()) break
                                val idx = line.indexOf(':')
                                if (idx > 0) {
                                    headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
                                }
                            }
                            handler(path, headers, s.getOutputStream())
                            s.getOutputStream().flush()
                        }
                    } catch (_: Exception) {
                        // 测试端故意断流或关闭时忽略
                    }
                }
            }
        }
        return server to worker
    }

    @Test
    fun downloadFileWithResume_followsRedirectAndResumesAfterMidStreamCut() = runBlocking {
        val payload = ByteArray(128 * 1024) { i -> (i * 31 + 7).toByte() }
        val cutAt = 48 * 1024
        val assetHits = AtomicInteger(0)

        var port = 0
        val (server, _) = startMiniHttpServer { path, headers, out ->
            when (path) {
                "/release.apk" -> {
                    val resp = "HTTP/1.1 302 Found\r\n" +
                        "Location: http://127.0.0.1:$port/cdn/signed.apk\r\n" +
                        "Content-Length: 0\r\n" +
                        "Connection: close\r\n\r\n"
                    out.write(resp.toByteArray(Charsets.ISO_8859_1))
                }
                "/cdn/signed.apk" -> {
                    val hit = assetHits.incrementAndGet()
                    if (hit == 1) {
                        // 首次故意只发前 48KB 就断开连接，模拟跨境 VPN 断流
                        val resp = "HTTP/1.1 200 OK\r\n" +
                            "Content-Length: ${payload.size}\r\n" +
                            "Connection: close\r\n\r\n"
                        out.write(resp.toByteArray(Charsets.ISO_8859_1))
                        out.write(payload, 0, cutAt)
                    } else {
                        val rangeHeader = headers["range"]
                        val start = rangeHeader
                            ?.removePrefix("bytes=")
                            ?.substringBefore('-')
                            ?.toIntOrNull() ?: 0
                        val remaining = payload.size - start
                        val resp = "HTTP/1.1 206 Partial Content\r\n" +
                            "Content-Range: bytes $start-${payload.size - 1}/${payload.size}\r\n" +
                            "Content-Length: $remaining\r\n" +
                            "Connection: close\r\n\r\n"
                        out.write(resp.toByteArray(Charsets.ISO_8859_1))
                        out.write(payload, start, remaining)
                    }
                }
            }
        }
        port = server.localPort
        try {
            val target = File(tempFolder.root, "zzjump.v1.0.5.apk")
            var lastDone = 0L
            var lastTotal = 0L
            val result = UpdateChecker.downloadFileWithResume(
                url = "http://127.0.0.1:$port/release.apk",
                targetFile = target,
                expectedSizeBytes = payload.size.toLong(),
                maxAttempts = 3,
                parallelChunks = 1,
                urlValidator = { it.startsWith("http://127.0.0.1:$port/") },
            ) { done, total, _ ->
                lastDone = done
                lastTotal = total
            }
            assertTrue("断点续传应最终成功，实际=$result", result.isSuccess)
            assertEquals(2, assetHits.get())
            assertEquals(payload.size.toLong(), lastDone)
            assertEquals(payload.size.toLong(), lastTotal)
            assertArrayEquals(payload, target.readBytes())
            assertFalse(File(tempFolder.root, "zzjump.v1.0.5.apk.part").exists())
        } finally {
            server.close()
        }
    }

    @Test
    fun downloadFileWithResume_blocksUntrustedRedirectHost() = runBlocking {
        val (server, _) = startMiniHttpServer { _, _, out ->
            val resp = "HTTP/1.1 302 Found\r\n" +
                "Location: https://evil.example.com/fake.apk\r\n" +
                "Content-Length: 0\r\n" +
                "Connection: close\r\n\r\n"
            out.write(resp.toByteArray(Charsets.ISO_8859_1))
        }
        val port = server.localPort
        try {
            val target = File(tempFolder.root, "blocked.apk")
            val result = UpdateChecker.downloadFileWithResume(
                url = "http://127.0.0.1:$port/release.apk",
                targetFile = target,
                urlValidator = { it.startsWith("http://127.0.0.1:$port/") },
            ) { _, _, _ -> }
            assertTrue("跳转到非白名单域名必须失败", result.isFailure)
            assertTrue(result.exceptionOrNull() is SecurityException)
            assertFalse(target.exists())
        } finally {
            server.close()
        }
    }

    @Test
    fun downloadFileWithResume_verifiesSha256AndRejectsCorruptedPayload() = runBlocking {
        val payload = ByteArray(16 * 1024) { i -> (i * 17 + 3).toByte() }
        val expectedSha = MessageDigest.getInstance("SHA-256").digest(payload)
            .joinToString("") { "%02x".format(it) }

        val (server, _) = startMiniHttpServer { _, _, out ->
            val resp = "HTTP/1.1 200 OK\r\n" +
                "Content-Length: ${payload.size}\r\n" +
                "Connection: close\r\n\r\n"
            out.write(resp.toByteArray(Charsets.ISO_8859_1))
            out.write(payload)
        }
        val port = server.localPort
        try {
            val okTarget = File(tempFolder.root, "ok.apk")
            val okRes = UpdateChecker.downloadFileWithResume(
                url = "http://127.0.0.1:$port/ok.apk",
                targetFile = okTarget,
                expectedSizeBytes = payload.size.toLong(),
                expectedSha256 = expectedSha,
                maxAttempts = 1,
                parallelChunks = 1,
                urlValidator = { it.startsWith("http://127.0.0.1:$port/") },
            ) { _, _, _ -> }
            assertTrue(okRes.isSuccess)
            assertArrayEquals(payload, okTarget.readBytes())

            val badTarget = File(tempFolder.root, "bad.apk")
            val badRes = UpdateChecker.downloadFileWithResume(
                url = "http://127.0.0.1:$port/bad.apk",
                targetFile = badTarget,
                expectedSizeBytes = payload.size.toLong(),
                expectedSha256 = "0".repeat(64),
                maxAttempts = 1,
                parallelChunks = 1,
                urlValidator = { it.startsWith("http://127.0.0.1:$port/") },
            ) { _, _, _ -> }
            assertTrue("SHA-256 不匹配必须失败", badRes.isFailure)
            assertFalse(badTarget.exists())
            assertFalse(File(tempFolder.root, "bad.apk.part").exists())
        } finally {
            server.close()
        }
    }

    @Test
    fun downloadFileWithResume_fourWayParallelChunksWithSingleChunkRetryAndSha256() = runBlocking {
        val payload = ByteArray(256 * 1024 + 137) { i -> (i * 29 + 11).toByte() }
        val expectedSha = MessageDigest.getInstance("SHA-256").digest(payload)
            .joinToString("") { "%02x".format(it) }
        val chunkRequests = AtomicInteger(0)
        val injectedCut = AtomicInteger(0)

        var port = 0
        val (server, _) = startMiniHttpServer { path, headers, out ->
            when (path) {
                "/release.apk" -> {
                    val resp = "HTTP/1.1 302 Found\r\n" +
                        "Location: http://127.0.0.1:$port/cdn/signed.apk\r\n" +
                        "Content-Length: 0\r\n" +
                        "Connection: close\r\n\r\n"
                    out.write(resp.toByteArray(Charsets.ISO_8859_1))
                }
                "/cdn/signed.apk" -> {
                    val rangeHeader = headers["range"] ?: "bytes=0-${payload.size - 1}"
                    val parts = rangeHeader.removePrefix("bytes=").split('-')
                    val start = parts[0].toInt()
                    val end = parts.getOrNull(1)?.takeIf { it.isNotBlank() }?.toInt() ?: (payload.size - 1)
                    val len = end - start + 1
                    val isProbe = start == 0 && end == 0
                    if (!isProbe) {
                        chunkRequests.incrementAndGet()
                    }
                    // 对第一个非探测大块注入中途断流，验证单分片断点续传
                    val shouldCut = !isProbe && len > 1024 && injectedCut.compareAndSet(0, 1)
                    val resp = "HTTP/1.1 206 Partial Content\r\n" +
                        "Content-Range: bytes $start-$end/${payload.size}\r\n" +
                        "Content-Length: $len\r\n" +
                        "Connection: close\r\n\r\n"
                    out.write(resp.toByteArray(Charsets.ISO_8859_1))
                    if (shouldCut) {
                        out.write(payload, start, len / 2)
                    } else {
                        out.write(payload, start, len)
                    }
                }
            }
        }
        port = server.localPort
        try {
            val target = File(tempFolder.root, "parallel.apk")
            val res = UpdateChecker.downloadFileWithResume(
                url = "http://127.0.0.1:$port/release.apk",
                targetFile = target,
                expectedSizeBytes = payload.size.toLong(),
                expectedSha256 = expectedSha,
                maxAttempts = 3,
                parallelChunks = 4,
                minParallelBytes = 64 * 1024L,
                urlValidator = { it.startsWith("http://127.0.0.1:$port/") },
            ) { _, _, _ -> }
            assertTrue("4 路并发分片下载+断流续传+SHA256 应全部通过，实际=$res", res.isSuccess)
            // 4 个分片 + 1 次被注入断流的重试 = 至少 5 次块请求
            assertTrue("应触发 4 路并发与单段续传，实际块请求数=${chunkRequests.get()}", chunkRequests.get() >= 5)
            assertArrayEquals(payload, target.readBytes())
            for (i in 0 until 4) {
                assertFalse("完成后应清理分片 .part.$i", File(tempFolder.root, "parallel.apk.part.$i").exists())
            }
        } finally {
            server.close()
        }
    }
}

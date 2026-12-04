package com.jumptool.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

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
}

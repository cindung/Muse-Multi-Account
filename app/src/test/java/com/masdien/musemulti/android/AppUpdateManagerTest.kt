package com.masdien.musemulti.android

import com.masdien.musemulti.android.data.AppUpdateManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class AppUpdateManagerTest {
    @Test
    fun versionNormalizationAndComparisonWorkAcrossSegments() {
        assertEquals("1.0.4", AppUpdateManager.normalizeVersion("v1.0.4-android"))
        assertEquals(0, AppUpdateManager.compareVersions("v1.0.3", "1.0.3"))
        assertTrue(AppUpdateManager.isNewer("v1.10.0", "1.2.0"))
        assertTrue(AppUpdateManager.isNewer("v1.0.4", "1.0.3"))
        assertFalse(AppUpdateManager.isNewer("v1.0.3", "1.0.3"))
        assertFalse(AppUpdateManager.isNewer("v1.0.2", "1.0.3"))
    }

    @Test
    fun allowlistAcceptsOnlyHttpsGitHubHosts() {
        assertTrue(AppUpdateManager.isAllowedDownloadUrl("https://github.com/cindung/Muse-Multi-Account/releases/download/v1.0.4/app.apk"))
        assertTrue(AppUpdateManager.isAllowedDownloadUrl("https://objects.githubusercontent.com/github-production-release-asset/foo.apk"))
        assertTrue(AppUpdateManager.isAllowedDownloadUrl("https://release-assets.githubusercontent.com/bar.apk"))
        assertTrue(AppUpdateManager.isAllowedHost("https", "release-assets.githubusercontent.com"))
        assertFalse(AppUpdateManager.isAllowedHost("http", "release-assets.githubusercontent.com"))
        assertFalse(AppUpdateManager.isAllowedDownloadUrl("http://github.com/cindung/Muse-Multi-Account/app.apk"))
        assertFalse(AppUpdateManager.isAllowedDownloadUrl("https://evil.example.com/app.apk"))
        assertFalse(AppUpdateManager.isAllowedDownloadUrl(""))
    }

    @Test
    fun parseReleaseJsonExtractsApkAssetHandlesNullBodyAndFallbacksSafely() {
        val withApkAndNullBody = """
            {
              "tag_name": "v1.0.4",
              "body": null,
              "html_url": "https://github.com/cindung/Muse-Multi-Account/releases/tag/v1.0.4",
              "assets": [
                {
                  "name": "muse-multi-account-v1.0.4.apk",
                  "browser_download_url": "https://github.com/cindung/Muse-Multi-Account/releases/download/v1.0.4/muse.apk",
                  "size": 18459753
                }
              ]
            }
        """.trimIndent()
        val parsed = AppUpdateManager.parseReleaseJson(withApkAndNullBody)
        assertNotNull(parsed)
        assertEquals("v1.0.4", parsed!!.tag)
        assertEquals("1.0.4", parsed.version)
        assertEquals("", parsed.releaseNotes)
        assertEquals(18459753L, parsed.apkSizeBytes)
        assertEquals(
            "https://github.com/cindung/Muse-Multi-Account/releases/download/v1.0.4/muse.apk",
            parsed.apkDownloadUrl,
        )

        val withoutApk = """
            {
              "tag_name": "v1.0.5",
              "body": "Catatan rilis",
              "html_url": "https://github.com/cindung/Muse-Multi-Account/releases/tag/v1.0.5",
              "assets": []
            }
        """.trimIndent()
        val parsedNoApk = AppUpdateManager.parseReleaseJson(withoutApk)
        assertNotNull(parsedNoApk)
        assertNull(parsedNoApk!!.apkDownloadUrl)
        assertEquals("https://github.com/cindung/Muse-Multi-Account/releases/tag/v1.0.5", parsedNoApk.htmlUrl)

        assertNull(AppUpdateManager.parseReleaseJson("""{"tag_name": ""}"""))
    }

    @Test
    fun hasValidApkMagicAndFindCachedApkVerifyZipHeader() {
        val cacheDir = Files.createTempDirectory("muse-upd-cache-").toFile()
        try {
            val updatesDir = File(cacheDir, "updates").apply { mkdirs() }
            val mgr = AppUpdateManager(cacheDir)

            val htmlFile = File(updatesDir, AppUpdateManager.apkFileNameForVersion("1.0.8"))
            htmlFile.writeText("<html>404</html>")
            assertFalse(AppUpdateManager.hasValidApkMagic(htmlFile))
            assertNull(mgr.findCachedApk("1.0.8"))

            val shortFile = File(updatesDir, "short.apk")
            shortFile.writeBytes(byteArrayOf(0x50, 0x4B))
            assertFalse(AppUpdateManager.hasValidApkMagic(shortFile))

            htmlFile.writeBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00))
            assertTrue(AppUpdateManager.hasValidApkMagic(htmlFile))
            assertEquals(htmlFile.absolutePath, mgr.findCachedApk("1.0.8")?.absolutePath)
        } finally {
            cacheDir.deleteRecursively()
        }
    }
}

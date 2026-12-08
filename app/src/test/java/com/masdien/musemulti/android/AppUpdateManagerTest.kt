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
                  "size": 18459753,
                  "digest": "sha256:0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
                },
                {
                  "name": "muse-multi-account-v1.0.4.apk.sha256",
                  "browser_download_url": "https://github.com/cindung/Muse-Multi-Account/releases/download/v1.0.4/muse.apk.sha256",
                  "size": 80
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
        assertEquals("0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef", parsed.expectedSha256)
        assertEquals(
            "https://github.com/cindung/Muse-Multi-Account/releases/download/v1.0.4/muse.apk.sha256",
            parsed.sha256AssetUrl,
        )

        val withBodyShaFallback = """
            {
              "tag_name": "v1.0.9",
              "body": "Perbaikan keamanan\nSHA256: AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
              "html_url": "https://github.com/cindung/Muse-Multi-Account/releases/tag/v1.0.9",
              "assets": [
                {
                  "name": "app-debug.apk",
                  "browser_download_url": "https://github.com/cindung/Muse-Multi-Account/releases/download/v1.0.9/app-debug.apk",
                  "size": 123456
                }
              ]
            }
        """.trimIndent()
        val parsedBodySha = AppUpdateManager.parseReleaseJson(withBodyShaFallback)
        assertNotNull(parsedBodySha)
        assertEquals("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", parsedBodySha!!.expectedSha256)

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
    fun hasValidApkMagicAndFindCachedApkVerifyZipHeaderSizeAndSha256() {
        val cacheDir = Files.createTempDirectory("muse-upd-cache-").toFile()
        try {
            val updatesDir = File(cacheDir, "updates").apply { mkdirs() }
            val mgr = AppUpdateManager(cacheDir)

            val htmlFile = File(updatesDir, AppUpdateManager.apkFileNameForVersion("1.0.8"))
            htmlFile.writeText("<html>404</html>")
            assertFalse(AppUpdateManager.hasValidApkMagic(htmlFile))
            assertNull(mgr.findCachedApk("1.0.8"))
            assertFalse(htmlFile.exists())

            val shortFile = File(updatesDir, "short.apk")
            shortFile.writeBytes(byteArrayOf(0x50, 0x4B))
            assertFalse(AppUpdateManager.hasValidApkMagic(shortFile))

            val validBytes = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00)
            htmlFile.writeBytes(validBytes)
            val realSha = AppUpdateManager.computeSha256(htmlFile)
            assertEquals(64, realSha.length)
            assertTrue(AppUpdateManager.hasValidApkMagic(htmlFile))
            assertEquals(
                htmlFile.absolutePath,
                mgr.findCachedApk("1.0.8", expectedSizeBytes = validBytes.size.toLong(), expectedSha256 = realSha)?.absolutePath,
            )

            // Wrong expected size deletes cache and returns null
            assertNull(mgr.findCachedApk("1.0.8", expectedSizeBytes = 999L, expectedSha256 = realSha))
            assertFalse(htmlFile.exists())

            // Wrong expected sha deletes cache and returns null
            htmlFile.writeBytes(validBytes)
            assertNull(
                mgr.findCachedApk(
                    "1.0.8",
                    expectedSizeBytes = validBytes.size.toLong(),
                    expectedSha256 = "0000000000000000000000000000000000000000000000000000000000000000",
                ),
            )
            assertFalse(htmlFile.exists())
        } finally {
            cacheDir.deleteRecursively()
        }
    }

    @Test
    fun parseSha256HexSupportsPrefixedSidecarAndRejectsInvalid() {
        val hex = "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789"
        assertEquals(hex, AppUpdateManager.parseSha256Hex("sha256:$hex"))
        assertEquals(hex, AppUpdateManager.parseSha256Hex("$hex  app-debug.apk"))
        assertEquals(hex, AppUpdateManager.parseSha256Hex("SHA256: ${hex.uppercase()}"))
        assertNull(AppUpdateManager.parseSha256Hex("not-a-sha"))
        assertNull(AppUpdateManager.parseSha256Hex(null))
    }
}

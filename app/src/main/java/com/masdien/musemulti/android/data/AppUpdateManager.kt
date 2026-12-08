package com.masdien.musemulti.android.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class UpdateReleaseInfo(
    val tag: String,
    val version: String,
    val releaseNotes: String,
    val apkDownloadUrl: String?,
    val htmlUrl: String,
    val apkSizeBytes: Long = 0L,
    val expectedSha256: String? = null,
    val sha256AssetUrl: String? = null,
)

sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data object Checking : AppUpdateState
    data class UpToDate(val currentVersion: String, val checkedAtMs: Long) : AppUpdateState
    data class Available(val info: UpdateReleaseInfo) : AppUpdateState
    data class Downloading(
        val info: UpdateReleaseInfo,
        val progressPct: Int,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : AppUpdateState

    data class ReadyToInstall(val info: UpdateReleaseInfo, val apkPath: String) : AppUpdateState
    data class Error(val message: String) : AppUpdateState
}

@Serializable
private data class GitHubAssetDto(
    val name: String = "",
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
    val size: Long = 0L,
    val digest: String? = null,
)

@Serializable
private data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    val body: String = "",
    @SerialName("html_url") val htmlUrl: String = "",
    val assets: List<GitHubAssetDto> = emptyList(),
)

@Serializable
private data class UpdateCheckCacheDto(
    val lastCheckMs: Long = 0L,
    val tag: String = "",
    val version: String = "",
    val releaseNotes: String = "",
    val apkDownloadUrl: String? = null,
    val htmlUrl: String = "",
    val apkSizeBytes: Long = 0L,
    val expectedSha256: String? = null,
    val sha256AssetUrl: String? = null,
)

sealed interface UpdateCheckResult {
    data object NotDue : UpdateCheckResult
    data class UpToDate(val info: UpdateReleaseInfo, val checkedAtMs: Long) : UpdateCheckResult
    data class UpdateAvailable(val info: UpdateReleaseInfo) : UpdateCheckResult
    data class Failed(val message: String) : UpdateCheckResult
}

class AppUpdateManager(private val cacheDir: File) {
    private val cacheFile = File(cacheDir, "update-check.json")
    private val updatesDir = File(cacheDir, "updates")

    private val apiClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val downloadClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(5, TimeUnit.MINUTES)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun findCachedApk(
        version: String,
        expectedSizeBytes: Long = 0L,
        expectedSha256: String? = null,
    ): File? {
        val target = File(updatesDir, apkFileNameForVersion(version))
        if (!target.isFile) return null
        if (!hasValidApkMagic(target)) {
            target.delete()
            return null
        }
        if (expectedSizeBytes > 0L && target.length() != expectedSizeBytes) {
            target.delete()
            return null
        }
        val cleanHash = parseSha256Hex(expectedSha256)
        if (cleanHash != null) {
            val actualHash = runCatching { computeSha256(target) }.getOrNull()
            if (!cleanHash.equals(actualHash, ignoreCase = true)) {
                target.delete()
                return null
            }
        }
        return target
    }

    suspend fun checkLatestRelease(currentVersion: String, force: Boolean): UpdateCheckResult =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val cached = readCache()
            if (!force && cached != null && cached.lastCheckMs > 0L && (now - cached.lastCheckMs) < CHECK_INTERVAL_MS) {
                return@withContext UpdateCheckResult.NotDue
            }

            val req = Request.Builder()
                .url(LATEST_RELEASE_API)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "Muse-Android/$currentVersion")
                .build()

            val response = runCatching { apiClient.newCall(req).execute() }.getOrElse { err ->
                return@withContext UpdateCheckResult.Failed(err.message ?: "Tidak dapat terhubung ke GitHub.")
            }

            response.use { res ->
                if (!res.isSuccessful) {
                    val msg = if (res.code == 404) {
                        "Belum ada rilis publik di GitHub $GITHUB_REPO (pastikan repo Public & sudah ada Release)."
                    } else {
                        "GitHub API HTTP ${res.code}"
                    }
                    return@withContext UpdateCheckResult.Failed(msg)
                }
                val rawBody = res.body?.string().orEmpty()
                val info = parseReleaseJson(rawBody)
                    ?: return@withContext UpdateCheckResult.Failed("Respons rilis GitHub tidak valid.")

                writeCache(
                    UpdateCheckCacheDto(
                        lastCheckMs = now,
                        tag = info.tag,
                        version = info.version,
                        releaseNotes = info.releaseNotes,
                        apkDownloadUrl = info.apkDownloadUrl,
                        htmlUrl = info.htmlUrl,
                        apkSizeBytes = info.apkSizeBytes,
                        expectedSha256 = info.expectedSha256,
                        sha256AssetUrl = info.sha256AssetUrl,
                    ),
                )

                return@withContext if (isNewer(info.tag, currentVersion)) {
                    UpdateCheckResult.UpdateAvailable(info)
                } else {
                    UpdateCheckResult.UpToDate(info, now)
                }
            }
        }

    private fun fetchSha256FromUrl(url: String, currentVersion: String): String? {
        if (!isAllowedDownloadUrl(url)) return null
        val req = Request.Builder()
            .url(url)
            .header("Accept-Encoding", "identity")
            .header("User-Agent", "Muse-Android/$currentVersion")
            .build()
        return runCatching {
            downloadClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                if (!isAllowedHost(res.request.url.scheme, res.request.url.host)) return@use null
                val body = res.body ?: return@use null
                val contentLen = body.contentLength()
                if (contentLen > 4096L) return@use null
                val rawText = body.byteStream().use { input ->
                    val buf = ByteArray(1024)
                    val n = input.read(buf)
                    if (n <= 0) "" else String(buf, 0, n, Charsets.UTF_8)
                }
                parseSha256Hex(rawText)
            }
        }.getOrNull()
    }

    suspend fun downloadApk(
        info: UpdateReleaseInfo,
        verifyPackage: ((File) -> Unit)? = null,
        onProgress: (pct: Int, downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val url = info.apkDownloadUrl?.takeIf { isAllowedDownloadUrl(it) }
            ?: throw IllegalArgumentException("Tautan unduhan APK tidak tersedia atau tidak diizinkan.")

        updatesDir.mkdirs()
        updatesDir.listFiles()?.forEach { old ->
            if (old.isFile && (old.name.endsWith(".apk") || old.name.endsWith(".part"))) {
                old.delete()
            }
        }

        val apkName = apkFileNameForVersion(info.version)
        val partFile = File(updatesDir, "$apkName.part")
        val finalFile = File(updatesDir, apkName)

        val expectedSha256 = parseSha256Hex(info.expectedSha256)
            ?: info.sha256AssetUrl?.let { fetchSha256FromUrl(it, info.version) }

        val req = Request.Builder()
            .url(url)
            .header("Accept-Encoding", "identity")
            .header("User-Agent", "Muse-Android")
            .build()

        val actualSha256: String = downloadClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) {
                throw IllegalStateException("Gagal mengunduh APK (HTTP ${res.code}).")
            }
            if (!isAllowedHost(res.request.url.scheme, res.request.url.host)) {
                throw SecurityException("Pengalihan URL unduhan di luar domain GitHub tepercaya.")
            }

            val body = res.body ?: throw IllegalStateException("Body unduhan APK kosong.")
            val contentLen = body.contentLength()
            val total = contentLen.takeIf { it > 0L } ?: info.apkSizeBytes.coerceAtLeast(0L)
            var downloaded = 0L
            var lastReportedPct = -1
            val digest = MessageDigest.getInstance("SHA-256")

            body.byteStream().use { input ->
                FileOutputStream(partFile).use { out ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read == -1) break
                        if (read == 0) continue
                        digest.update(buf, 0, read)
                        out.write(buf, 0, read)
                        downloaded += read
                        val pct = if (total > 0L) ((downloaded * 100L) / total).toInt().coerceIn(0, 100) else 0
                        if (pct != lastReportedPct) {
                            lastReportedPct = pct
                            onProgress(pct, downloaded, total)
                        }
                    }
                    out.flush()
                }
            }

            if (!hasValidApkMagic(partFile)) {
                partFile.delete()
                throw IllegalStateException("File unduhan bukan paket APK yang valid.")
            }
            if (total > 0L && downloaded != total) {
                partFile.delete()
                throw IllegalStateException("Ukuran file unduhan tidak lengkap ($downloaded/$total byte).")
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }

        if (expectedSha256 != null && !expectedSha256.equals(actualSha256, ignoreCase = true)) {
            partFile.delete()
            throw SecurityException("Sidik jari SHA-256 APK tidak cocok — file mungkin rusak atau diubah.")
        }

        if (verifyPackage != null) {
            try {
                verifyPackage(partFile)
            } catch (err: Throwable) {
                partFile.delete()
                throw err
            }
        }

        if (finalFile.exists()) finalFile.delete()
        if (!partFile.renameTo(finalFile)) {
            partFile.copyTo(finalFile, overwrite = true)
            partFile.delete()
        }
        onProgress(100, finalFile.length(), finalFile.length())
        finalFile
    }

    private fun readCache(): UpdateCheckCacheDto? {
        if (!cacheFile.exists()) return null
        return runCatching {
            json.decodeFromString<UpdateCheckCacheDto>(cacheFile.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    private fun writeCache(dto: UpdateCheckCacheDto) {
        runCatching {
            cacheDir.mkdirs()
            cacheFile.writeText(json.encodeToString(dto), Charsets.UTF_8)
        }
    }

    companion object {
        const val GITHUB_REPO = "cindung/Muse-Multi-Account"
        const val LATEST_RELEASE_API = "https://api.github.com/repos/$GITHUB_REPO/releases/latest"
        const val CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L

        private val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
        }

        fun apkFileNameForVersion(version: String): String {
            val safeVer = version.ifBlank { "latest" }.replace(Regex("[^0-9A-Za-z._-]"), "_")
            return "muse-update-$safeVer.apk"
        }

        fun hasValidApkMagic(file: File): Boolean {
            if (!file.isFile || file.length() < 4L) return false
            val header = ByteArray(4)
            return runCatching {
                FileInputStream(file).use { input ->
                    val n = input.read(header)
                    n == 4 &&
                        header[0] == 0x50.toByte() &&
                        header[1] == 0x4B.toByte() &&
                        header[2] == 0x03.toByte() &&
                        header[3] == 0x04.toByte()
                }
            }.getOrDefault(false)
        }

        fun normalizeVersion(raw: String): String =
            raw.trim().removePrefix("v").removePrefix("V").substringBefore('-')

        fun compareVersions(a: String, b: String): Int {
            val pa = normalizeVersion(a).split('.')
            val pb = normalizeVersion(b).split('.')
            val count = maxOf(pa.size, pb.size)
            for (i in 0 until count) {
                val x = pa.getOrNull(i)?.toIntOrNull() ?: 0
                val y = pb.getOrNull(i)?.toIntOrNull() ?: 0
                if (x != y) return if (x < y) -1 else 1
            }
            return 0
        }

        fun isNewer(latestTag: String, currentVersion: String): Boolean {
            val cleanLatest = normalizeVersion(latestTag)
            if (cleanLatest.isEmpty()) return false
            return compareVersions(cleanLatest, normalizeVersion(currentVersion)) > 0
        }

        fun isAllowedHost(scheme: String, host: String): Boolean {
            if (!scheme.equals("https", ignoreCase = true)) return false
            val clean = host.trim().lowercase()
            if (clean.isEmpty()) return false
            return clean == "github.com" ||
                clean.endsWith(".github.com") ||
                clean == "githubusercontent.com" ||
                clean.endsWith(".githubusercontent.com")
        }

        fun isAllowedDownloadUrl(url: String): Boolean {
            val parsed = runCatching { URI(url.trim()) }.getOrNull() ?: return false
            return isAllowedHost(parsed.scheme.orEmpty(), parsed.host.orEmpty())
        }

        fun parseSha256Hex(raw: String?): String? {
            val s = raw?.trim().orEmpty()
            if (s.isEmpty()) return null
            val m = Regex("(?i)(?:sha-?256\\s*[:=]?\\s*)?\\b([0-9a-f]{64})\\b").find(s) ?: return null
            return m.groupValues[1].lowercase()
        }

        fun extractSha256FromReleaseBody(body: String): String? {
            if (body.isBlank()) return null
            val m = Regex("(?i)sha-?256\\s*[:=]\\s*([0-9a-f]{64})\\b").find(body) ?: return null
            return m.groupValues[1].lowercase()
        }

        fun computeSha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n == -1) break
                    if (n > 0) digest.update(buf, 0, n)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }

        private fun getArchivePackageInfo(pm: PackageManager, apkFile: File): PackageInfo? {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageArchiveInfo(
                    apkFile.absolutePath,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNATURES)
            }
        }

        private fun getInstalledPackageInfo(pm: PackageManager, packageName: String): PackageInfo? {
            return runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(
                        packageName,
                        PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
                    )
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
                }
            }.getOrNull()
        }

        private fun extractCertSha256Digests(info: PackageInfo): Set<String> {
            val out = LinkedHashSet<String>()
            val sigBytesList: List<ByteArray> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val signingInfo = info.signingInfo
                val modern = signingInfo?.apkContentsSigners?.map { it.toByteArray() }
                    ?: signingInfo?.signingCertificateHistory?.map { it.toByteArray() }
                modern ?: @Suppress("DEPRECATION") info.signatures?.map { it.toByteArray() }.orEmpty()
            } else {
                @Suppress("DEPRECATION")
                info.signatures?.map { it.toByteArray() }.orEmpty()
            }
            for (raw in sigBytesList) {
                val hex = MessageDigest.getInstance("SHA-256")
                    .digest(raw)
                    .joinToString("") { "%02x".format(it) }
                out.add(hex)
            }
            return out
        }

        fun verifyApkArchive(context: Context, apkFile: File) {
            val pm = context.packageManager
            val archiveInfo = getArchivePackageInfo(pm, apkFile)
                ?: throw IllegalStateException("File APK rusak atau manifest paket tidak dapat dibaca.")
            if (archiveInfo.packageName != context.packageName) {
                throw SecurityException("ID paket APK (${archiveInfo.packageName}) tidak cocok.")
            }
            val installedInfo = getInstalledPackageInfo(pm, context.packageName)
            if (installedInfo != null) {
                val archiveVer = PackageInfoCompat.getLongVersionCode(archiveInfo)
                val installedVer = PackageInfoCompat.getLongVersionCode(installedInfo)
                if (archiveVer < installedVer) {
                    throw SecurityException("Versi APK ($archiveVer) lebih rendah daripada aplikasi terpasang ($installedVer).")
                }
                val archiveCerts = extractCertSha256Digests(archiveInfo)
                val installedCerts = extractCertSha256Digests(installedInfo)
                if (archiveCerts.isNotEmpty() && installedCerts.isNotEmpty() && archiveCerts.intersect(installedCerts).isEmpty()) {
                    throw SecurityException("Tanda tangan APK tidak cocok dengan aplikasi yang terpasang.")
                }
            }
        }

        fun parseReleaseJson(rawJson: String): UpdateReleaseInfo? {
            val dto = runCatching {
                json.decodeFromString<GitHubReleaseDto>(rawJson)
            }.getOrNull() ?: return null

            val tag = dto.tagName.trim()
            if (tag.isEmpty()) return null
            val cleanVersion = normalizeVersion(tag)
            if (cleanVersion.isEmpty()) return null

            val apkAsset = dto.assets.firstOrNull { asset ->
                asset.name.trim().lowercase().endsWith(".apk") &&
                    isAllowedDownloadUrl(asset.browserDownloadUrl)
            }
            val shaAsset = dto.assets.firstOrNull { asset ->
                asset.name.trim().lowercase().endsWith(".sha256") &&
                    isAllowedDownloadUrl(asset.browserDownloadUrl)
            }

            val expectedSha256 = parseSha256Hex(apkAsset?.digest)
                ?: extractSha256FromReleaseBody(dto.body)

            val htmlUrl = dto.htmlUrl.trim().takeIf { isAllowedDownloadUrl(it) }
                ?: "https://github.com/$GITHUB_REPO/releases"

            return UpdateReleaseInfo(
                tag = tag,
                version = cleanVersion,
                releaseNotes = dto.body.trim().take(600),
                apkDownloadUrl = apkAsset?.browserDownloadUrl?.trim(),
                htmlUrl = htmlUrl,
                apkSizeBytes = apkAsset?.size ?: 0L,
                expectedSha256 = expectedSha256,
                sha256AssetUrl = shaAsset?.browserDownloadUrl?.trim(),
            )
        }

        fun buildInstallIntent(context: Context, apkFile: File): Intent {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
            return Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }
}

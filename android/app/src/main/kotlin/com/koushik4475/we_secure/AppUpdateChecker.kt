package com.koushik4475.we_secure

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.CancellationException
import java.util.concurrent.atomic.AtomicBoolean

class AppUpdateChecker(
    private val context: Context,
    private val dbProvider: (() -> WeSecureDatabase)? = null
) {

    private val db: WeSecureDatabase? get() = dbProvider?.invoke()

    @Volatile
    private var cachedInfo: AppUpdateInfo? = null

    @Volatile
    private var lastCheckedAtMs: Long = 0L

    @Synchronized
    fun clearCache() {
        cachedInfo = null
        lastCheckedAtMs = 0L
        runCatching { db?.clearCachedUpdateInfo() }
    }

    @Synchronized
    fun checkForUpdate(force: Boolean): AppUpdateInfo {
        val now = System.currentTimeMillis()
        val installed = readInstalledVersion()
        val cached = cachedInfo ?: runCatching { db?.getCachedUpdateInfo() }.getOrNull()?.also {
            cachedInfo = it
            lastCheckedAtMs = it.checkedAtMs
        }
        val cacheAge = now - lastCheckedAtMs
        if (!force &&
            cached != null &&
            cached.error == null &&
            cached.currentVersion == installed.display &&
            cacheAge in 0 until CACHE_TTL_MS
        ) {
            return cached
        }

        var connection: HttpURLConnection? = null

        return try {
            val url = URL(LATEST_RELEASE_API)
            connection = (url.openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "we-secure-android")
            }

            val responseCode = connection.responseCode
            if (responseCode != 200) {
                val msg = if (responseCode == 403 || responseCode == 429) {
                    "Update check rate limited. Try again later."
                } else {
                    "Update check unavailable (HTTP $responseCode)."
                }
                return fallbackOrError(installed, msg)
            }

            val body = connection.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    if (output.size() + count > MAX_RESPONSE_BYTES) throw IllegalArgumentException("Response too large")
                    output.write(buffer, 0, count)
                }
                output.toString(Charsets.UTF_8.name())
            }
            val checkedAt = System.currentTimeMillis()
            val info = parseReleaseResponse(body, installed.display, installed.code, checkedAt)

            cachedInfo = info
            lastCheckedAtMs = checkedAt
            runCatching { db?.saveCachedUpdateInfo(info) }
            info
        } catch (_: Exception) {
            fallbackOrError(installed, "Update check unavailable. Check your connection and retry.")
        } finally {
            connection?.disconnect()
        }
    }

    fun openUpdateReleasePage(url: String): Boolean {
        if (!isTrustedGitHubReleaseUrl(url)) {
            return false
        }
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun downloadVerifyAndInstall(
        downloadUrl: String,
        sha256Url: String,
        latestTag: String,
        cancelFlag: AtomicBoolean,
        onProgress: (UpdateInstallProgress) -> Unit
    ) {
        val updatesDir = File(context.cacheDir, "updates")
        val partFile = File(updatesDir, "app-release.apk.part")
        val finalApk = File(updatesDir, "we-secure-update.apk")

        try {
            if (cancelFlag.get()) throw CancellationException("Update cancelled.")
            if (parseBuildNumber(latestTag) == null) {
                throw IllegalArgumentException("Invalid release tag.")
            }
            val encodedTag = latestTag.replace("+", "%2B")
            val expectedApkRaw = "https://github.com/koushik4475/we-secure/releases/download/$latestTag/app-release.apk"
            val expectedApkEnc = "https://github.com/koushik4475/we-secure/releases/download/$encodedTag/app-release.apk"
            val expectedShaRaw = "https://github.com/koushik4475/we-secure/releases/download/$latestTag/app-release.apk.sha256"
            val expectedShaEnc = "https://github.com/koushik4475/we-secure/releases/download/$encodedTag/app-release.apk.sha256"

            if (!isTrustedGitHubReleaseUrl(downloadUrl) ||
                (downloadUrl != expectedApkRaw && downloadUrl != expectedApkEnc)
            ) {
                throw SecurityException("Untrusted update package URL.")
            }
            if (!isTrustedGitHubReleaseUrl(sha256Url) ||
                (sha256Url != expectedShaRaw && sha256Url != expectedShaEnc)
            ) {
                throw SecurityException("Untrusted checksum URL.")
            }

            updatesDir.mkdirs()
            if (partFile.exists()) partFile.delete()

            onProgress(
                UpdateInstallProgress(
                    stage = "downloading",
                    progress = 0.0,
                    message = "Fetching SHA-256 checksum...",
                    done = false,
                    needsInstallPermission = false,
                    error = null
                )
            )

            val expectedShaHex = downloadSha256Sidecar(sha256Url, cancelFlag)
            val expectedDigest = hexToBytes(expectedShaHex)

            if (cancelFlag.get()) throw CancellationException("Update cancelled.")

            onProgress(
                UpdateInstallProgress(
                    stage = "downloading",
                    progress = 0.02,
                    message = "Downloading update package...",
                    done = false,
                    needsInstallPermission = false,
                    error = null
                )
            )

            val actualDigest = streamApkWithSha256(downloadUrl, partFile, cancelFlag, onProgress)

            if (cancelFlag.get()) throw CancellationException("Update cancelled.")

            onProgress(
                UpdateInstallProgress(
                    stage = "verifying",
                    progress = 0.94,
                    message = "Verifying package checksum...",
                    done = false,
                    needsInstallPermission = false,
                    error = null
                )
            )

            if (!MessageDigest.isEqual(actualDigest, expectedDigest)) {
                throw SecurityException("APK checksum verification failed.")
            }

            onProgress(
                UpdateInstallProgress(
                    stage = "verifying",
                    progress = 0.97,
                    message = "Verifying package signature...",
                    done = false,
                    needsInstallPermission = false,
                    error = null
                )
            )

            verifyApkPackageAndSigner(partFile)

            if (cancelFlag.get()) throw CancellationException("Update cancelled.")

            if (finalApk.exists()) finalApk.delete()
            if (!partFile.renameTo(finalApk)) {
                partFile.copyTo(finalApk, overwrite = true)
                partFile.delete()
            }

            if (!context.packageManager.canRequestPackageInstalls()) {
                onProgress(
                    UpdateInstallProgress(
                        stage = "permission_required",
                        progress = 1.0,
                        message = "Allow We-Secure to install app updates in Settings, then tap Update & Install again.",
                        done = true,
                        needsInstallPermission = true,
                        error = null
                    )
                )
                return
            }

            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                finalApk
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)

            onProgress(
                UpdateInstallProgress(
                    stage = "installing",
                    progress = 1.0,
                    message = "Installer launched. Follow Android's prompt to complete the update.",
                    done = true,
                    needsInstallPermission = false,
                    error = null
                )
            )
        } catch (_: CancellationException) {
            onProgress(
                UpdateInstallProgress(
                    stage = "cancelled",
                    progress = 0.0,
                    message = "Update cancelled.",
                    done = true,
                    needsInstallPermission = false,
                    error = null
                )
            )
        } catch (e: Exception) {
            onProgress(
                UpdateInstallProgress(
                    stage = "error",
                    progress = 0.0,
                    message = e.message ?: "Update failed.",
                    done = true,
                    needsInstallPermission = false,
                    error = e.message ?: "Update failed."
                )
            )
        } finally {
            if (partFile.exists()) {
                runCatching { partFile.delete() }
            }
        }
    }

    private fun downloadSha256Sidecar(sha256Url: String, cancelFlag: AtomicBoolean): String {
        val connection = openTrustedConnection(sha256Url, cancelFlag)
        try {
            val contentLength = connection.contentLengthLong
            if (contentLength > MAX_SHA256_BYTES) {
                throw SecurityException("Checksum file exceeds size limit.")
            }
            val text = connection.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(1024)
                while (true) {
                    if (cancelFlag.get()) throw CancellationException("Update cancelled.")
                    val n = input.read(buf)
                    if (n < 0) break
                    if (out.size() + n > MAX_SHA256_BYTES) {
                        throw SecurityException("Checksum file exceeds 4 KiB limit.")
                    }
                    out.write(buf, 0, n)
                }
                out.toString(Charsets.UTF_8.name())
            }
            return parseSha256Sidecar(text)
        } finally {
            connection.disconnect()
        }
    }

    private fun streamApkWithSha256(
        downloadUrl: String,
        partFile: File,
        cancelFlag: AtomicBoolean,
        onProgress: (UpdateInstallProgress) -> Unit
    ): ByteArray {
        val connection = openTrustedConnection(downloadUrl, cancelFlag)
        try {
            val totalBytes = connection.contentLengthLong
            if (totalBytes > MAX_APK_BYTES) {
                throw SecurityException("Update APK exceeds 200 MB limit.")
            }

            val digest = MessageDigest.getInstance("SHA-256")
            val header = ByteArray(4)
            var headerRead = 0
            var bytesRead = 0L
            var lastReportedPct = -1
            var lastReportMs = 0L

            connection.inputStream.use { input ->
                FileOutputStream(partFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        if (cancelFlag.get()) throw CancellationException("Update cancelled.")
                        val count = input.read(buffer)
                        if (count < 0) break
                        bytesRead += count
                        if (bytesRead > MAX_APK_BYTES) {
                            throw SecurityException("Update APK exceeds 200 MB limit.")
                        }
                        if (headerRead < 4) {
                            val toCopy = minOf(4 - headerRead, count)
                            System.arraycopy(buffer, 0, header, headerRead, toCopy)
                            headerRead += toCopy
                        }
                        digest.update(buffer, 0, count)
                        output.write(buffer, 0, count)

                        val now = System.currentTimeMillis()
                        val pct = if (totalBytes > 0) ((bytesRead * 100) / totalBytes).toInt() else -1
                        if (pct != lastReportedPct && (pct % 2 == 0 || now - lastReportMs >= 250L)) {
                            lastReportedPct = pct
                            lastReportMs = now
                            val fraction = if (totalBytes > 0) {
                                0.02 + 0.88 * (bytesRead.toDouble() / totalBytes.toDouble()).coerceIn(0.0, 1.0)
                            } else {
                                0.1
                            }
                            val mb = bytesRead / (1024.0 * 1024.0)
                            val label = if (totalBytes > 0) {
                                val totalMb = totalBytes / (1024.0 * 1024.0)
                                String.format(Locale.US, "Downloading update... %.1f / %.1f MB", mb, totalMb)
                            } else {
                                String.format(Locale.US, "Downloading update... %.1f MB", mb)
                            }
                            onProgress(
                                UpdateInstallProgress(
                                    stage = "downloading",
                                    progress = fraction,
                                    message = label,
                                    done = false,
                                    needsInstallPermission = false,
                                    error = null
                                )
                            )
                        }
                    }
                    output.fd.sync()
                }
            }

            if (headerRead < 4 ||
                header[0] != 0x50.toByte() ||
                header[1] != 0x4B.toByte() ||
                header[2] != 0x03.toByte() ||
                header[3] != 0x04.toByte()
            ) {
                throw SecurityException("Downloaded file is not a valid APK archive.")
            }

            return digest.digest()
        } finally {
            connection.disconnect()
        }
    }

    private fun openTrustedConnection(initialUrl: String, cancelFlag: AtomicBoolean): HttpURLConnection {
        var currentUrl = initialUrl
        var hops = 0
        while (true) {
            if (cancelFlag.get()) throw CancellationException("Update cancelled.")
            if (!isTrustedDownloadRedirectUrl(currentUrl)) {
                throw SecurityException("Untrusted download host.")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                requestMethod = "GET"
                connectTimeout = DOWNLOAD_TIMEOUT_MS
                readTimeout = DOWNLOAD_TIMEOUT_MS
                setRequestProperty("User-Agent", "we-secure-android")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (hops >= MAX_REDIRECT_HOPS) {
                    throw SecurityException("Too many redirects while downloading update.")
                }
                if (location.isNullOrBlank()) {
                    throw IllegalStateException("Redirect missing Location header.")
                }
                val resolved = URI(currentUrl).resolve(location).toString()
                if (!isTrustedDownloadRedirectUrl(resolved)) {
                    throw SecurityException("Redirected to untrusted host.")
                }
                currentUrl = resolved
                hops++
                continue
            }
            if (code != 200) {
                conn.disconnect()
                throw IllegalStateException("Download failed (HTTP $code).")
            }
            return conn
        }
    }

    private fun verifyApkPackageAndSigner(apkFile: File) {
        val pm = context.packageManager
        val archiveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(
                apkFile.absolutePath,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(apkFile.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
        } ?: throw SecurityException("Unable to inspect downloaded APK package.")

        if (archiveInfo.packageName != context.packageName) {
            throw SecurityException("Update package ID mismatch.")
        }

        val installed = readInstalledVersion()
        if (archiveInfo.longVersionCode <= installed.code) {
            throw SecurityException("Update build is not newer than the installed version.")
        }

        val installedInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        }

        val installedSigners = signerSet(installedInfo)
        val archiveSigners = signerSet(archiveInfo)
        if (installedSigners.isEmpty() || archiveSigners != installedSigners) {
            throw SecurityException("Update signing certificate does not match the installed app.")
        }
    }

    private fun signerSet(packageInfo: PackageInfo?): String {
        val signers = packageInfo?.signingInfo?.apkContentsSigners ?: return ""
        if (signers.isEmpty()) return ""
        return SignerIdentity.currentSet(signers.map { it.toByteArray() })
    }

    private data class InstalledVersion(
        val display: String,
        val name: String,
        val code: Long
    )

    private fun readInstalledVersion(): InstalledVersion {
        return try {
            val pm = context.packageManager
            val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            val versionName = packageInfo.versionName ?: "0.0.0"
            val versionCode = packageInfo.longVersionCode
            InstalledVersion("$versionName+$versionCode", versionName, versionCode)
        } catch (_: Exception) {
            InstalledVersion("0.0.0+0", "0.0.0", 0L)
        }
    }

    private fun fallbackOrError(installed: InstalledVersion, message: String): AppUpdateInfo {
        val cached = cachedInfo ?: runCatching { db?.getCachedUpdateInfo() }.getOrNull()
        if (cached != null && cached.latestVersion != null) {
            val available = isNewerBuild(installed.name, installed.code, cached.latestVersion)
            return cached.copy(
                currentVersion = installed.display,
                updateAvailable = available,
                error = "$message Showing cached update info."
            )
        }
        return errorInfo(currentVersion = installed.display, message = message)
    }

    private fun errorInfo(currentVersion: String, message: String): AppUpdateInfo {
        return AppUpdateInfo(
            currentVersion = currentVersion,
            latestVersion = null,
            updateAvailable = false,
            releaseUrl = null,
            downloadUrl = null,
            sha256Url = null,
            checkedAtMs = System.currentTimeMillis(),
            error = message
        )
    }

    companion object {
        private const val LATEST_RELEASE_API =
            "https://api.github.com/repos/koushik4475/we-secure/releases/latest"
        private const val CACHE_TTL_MS = 5 * 60 * 1000L
        private const val TIMEOUT_MS = 5_000
        private const val DOWNLOAD_TIMEOUT_MS = 20_000
        private const val MAX_REDIRECT_HOPS = 5
        private const val MAX_RESPONSE_BYTES = 512 * 1024
        private const val MAX_SHA256_BYTES = 4 * 1024
        private const val MAX_APK_BYTES = 200L * 1024L * 1024L

        private val TAG_PATTERN = Regex("^v([0-9]+)\\.([0-9]+)\\.([0-9]+)\\+([1-9][0-9]*)$")
        private val SEMVER_PATTERN = Regex("^v?([0-9]+)\\.([0-9]+)\\.([0-9]+)(?:[+-].*)?$")
        private val SHA256_HEX_PATTERN = Regex("^[0-9a-f]{64}$")
        private val TRUSTED_REDIRECT_HOSTS = setOf(
            "github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com"
        )

        fun parseBuildNumber(tag: String): Long? {
            return TAG_PATTERN.matchEntire(tag)?.groupValues?.get(4)?.toLongOrNull()
        }

        fun isNewerBuild(currentVersionCode: Long, latestTag: String): Boolean {
            return (parseBuildNumber(latestTag) ?: 0L) > currentVersionCode
        }

        fun isNewerBuild(currentVersionName: String, currentVersionCode: Long, latestTag: String): Boolean {
            val latestMatch = TAG_PATTERN.matchEntire(latestTag) ?: return false
            val latestMajor = latestMatch.groupValues[1].toLongOrNull() ?: return false
            val latestMinor = latestMatch.groupValues[2].toLongOrNull() ?: return false
            val latestPatch = latestMatch.groupValues[3].toLongOrNull() ?: return false
            val latestBuild = latestMatch.groupValues[4].toLongOrNull() ?: return false

            val currentMatch = SEMVER_PATTERN.matchEntire(currentVersionName.trim())
                ?: return latestBuild > currentVersionCode
            val curMajor = currentMatch.groupValues[1].toLongOrNull() ?: return latestBuild > currentVersionCode
            val curMinor = currentMatch.groupValues[2].toLongOrNull() ?: return latestBuild > currentVersionCode
            val curPatch = currentMatch.groupValues[3].toLongOrNull() ?: return latestBuild > currentVersionCode

            if (latestMajor != curMajor) return latestMajor > curMajor
            if (latestMinor != curMinor) return latestMinor > curMinor
            if (latestPatch != curPatch) return latestPatch > curPatch
            return latestBuild > currentVersionCode
        }

        fun isTrustedRedirectHost(host: String?): Boolean {
            if (host.isNullOrBlank()) return false
            return host.lowercase(Locale.ROOT) in TRUSTED_REDIRECT_HOSTS
        }

        fun isTrustedDownloadRedirectUrl(url: String?): Boolean {
            if (url.isNullOrBlank()) return false
            return try {
                val uri = URI(url)
                uri.scheme == "https" &&
                    isTrustedRedirectHost(uri.host) &&
                    uri.port == -1 &&
                    uri.rawUserInfo == null
            } catch (_: Exception) {
                false
            }
        }

        fun isTrustedGitHubReleaseUrl(url: String?): Boolean {
            if (url == null) return false
            return try {
                val uri = URI(url)
                uri.scheme == "https" && uri.host == "github.com" && uri.port == -1 &&
                    uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null &&
                    uri.rawPath != null &&
                    (Regex("^/koushik4475/we-secure/releases/tag/v[0-9]+\\.[0-9]+\\.[0-9]+(?:\\+|%2B)[1-9][0-9]*$").matches(uri.rawPath) ||
                        Regex("^/koushik4475/we-secure/releases/download/v[0-9]+\\.[0-9]+\\.[0-9]+(?:\\+|%2B)[1-9][0-9]*/app-release\\.apk(\\.sha256)?$").matches(uri.rawPath))
            } catch (_: Exception) { false }
        }

        internal fun parseSha256Sidecar(content: String): String {
            val token = content.trim().split(Regex("\\s+")).firstOrNull()?.lowercase(Locale.ROOT) ?: ""
            require(SHA256_HEX_PATTERN.matches(token)) { "Invalid SHA-256 checksum file." }
            return token
        }

        private fun hexToBytes(hex: String): ByteArray {
            require(SHA256_HEX_PATTERN.matches(hex)) { "Invalid SHA-256 digest." }
            return ByteArray(32) { i ->
                hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
        }

        fun parseReleaseResponse(body: String, currentVersion: String, currentVersionCode: Long, checkedAt: Long): AppUpdateInfo {
            val json = JSONObject(body)
            require(json.has("draft") && json.has("prerelease")) { "Missing release status" }
            require(!json.optBoolean("draft") && !json.optBoolean("prerelease")) { "Unstable release" }
            val tag = json.optString("tag_name")
            require(parseBuildNumber(tag) != null) { "Invalid release tag" }
            val encodedTag = tag.replace("+", "%2B")
            val releaseUrl = json.optString("html_url")
            require(releaseUrl == "https://github.com/koushik4475/we-secure/releases/tag/$encodedTag" ||
                releaseUrl == "https://github.com/koushik4475/we-secure/releases/tag/$tag") { "Invalid release URL" }
            val assets = json.optJSONArray("assets") ?: throw IllegalArgumentException("Missing release assets")
            var apk: String? = null
            var sha: String? = null
            for (i in 0 until assets.length()) {
                val item = assets.optJSONObject(i) ?: continue
                val name = item.optString("name")
                val url = item.optString("browser_download_url")
                val expected = "https://github.com/koushik4475/we-secure/releases/download/$encodedTag/$name"
                val unencoded = "https://github.com/koushik4475/we-secure/releases/download/$tag/$name"
                if ((url != expected && url != unencoded) || !isTrustedGitHubReleaseUrl(url)) continue
                when (name) {
                    "app-release.apk" -> { require(apk == null) { "Duplicate APK" }; apk = url }
                    "app-release.apk.sha256" -> { require(sha == null) { "Duplicate checksum" }; sha = url }
                }
            }
            require(apk != null && sha != null) { "Missing release assets" }
            return AppUpdateInfo(
                currentVersion,
                tag,
                isNewerBuild(currentVersion, currentVersionCode, tag),
                releaseUrl,
                apk,
                sha,
                checkedAt,
                null
            )
        }
    }
}

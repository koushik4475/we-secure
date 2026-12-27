package com.koushik4475.we_secure

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

class AppUpdateChecker(private val context: Context) {

    @Volatile
    private var cachedInfo: AppUpdateInfo? = null

    @Volatile
    private var lastCheckedAtMs: Long = 0L

    @Synchronized
    fun checkForUpdate(force: Boolean): AppUpdateInfo {
        val now = System.currentTimeMillis()
        val cached = cachedInfo
        if (!force && cached != null && (now - lastCheckedAtMs) < CACHE_TTL_MS) {
            return cached
        }

        val (currentVersion, currentVersionCode) = readInstalledVersion()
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
                return errorInfo(
                    currentVersion = currentVersion,
                    message = if (responseCode == 403 || responseCode == 429) "Update check rate limited. Try again later." else "Update check unavailable (HTTP $responseCode)."
                )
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
            val info = parseReleaseResponse(body, currentVersion, currentVersionCode, checkedAt)

            cachedInfo = info
            lastCheckedAtMs = checkedAt
            info
        } catch (e: Exception) {
            errorInfo(
                currentVersion = currentVersion,
                message = "Update check unavailable. Check your connection and retry."
            )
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

    private fun readInstalledVersion(): Pair<String, Long> {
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
            "$versionName+$versionCode" to versionCode
        } catch (_: Exception) {
            "0.0.0+0" to 0L
        }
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
        private const val MAX_RESPONSE_BYTES = 512 * 1024
        private val TAG_PATTERN = Regex("^v([0-9]+)\\.([0-9]+)\\.([0-9]+)\\+([1-9][0-9]*)$")

        fun parseBuildNumber(tag: String): Long? {
            return TAG_PATTERN.matchEntire(tag)?.groupValues?.get(4)?.toLongOrNull()
        }

        fun isNewerBuild(currentVersionCode: Long, latestTag: String): Boolean {
            return (parseBuildNumber(latestTag) ?: 0L) > currentVersionCode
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
            return AppUpdateInfo(currentVersion, tag, isNewerBuild(currentVersionCode, tag), releaseUrl, apk, sha, checkedAt, null)
        }
    }
}

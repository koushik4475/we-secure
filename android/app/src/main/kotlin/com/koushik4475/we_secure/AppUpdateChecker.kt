package com.koushik4475.we_secure

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import org.json.JSONObject
import java.net.HttpURLConnection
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
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "we-secure-android")
            }

            val responseCode = connection.responseCode
            if (responseCode !in 200..299) {
                return errorInfo(
                    currentVersion = currentVersion,
                    message = "GitHub API returned HTTP $responseCode"
                )
            }

            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(body)

            val tagName = json.optString("tag_name").takeIf { it.isNotBlank() }
            val releaseUrl = json.optString("html_url").takeIf { isTrustedGitHubReleaseUrl(it) }

            var downloadUrl: String? = null
            var sha256Url: String? = null
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val assetName = asset.optString("name")
                    val assetUrl = asset.optString("browser_download_url")
                        .takeIf { isTrustedGitHubReleaseUrl(it) }
                    when (assetName) {
                        "app-release.apk" -> downloadUrl = assetUrl
                        "app-release.apk.sha256" -> sha256Url = assetUrl
                    }
                }
            }

            val checkedAt = System.currentTimeMillis()
            val updateAvailable = tagName != null && isNewerBuild(currentVersionCode, tagName)
            val info = AppUpdateInfo(
                currentVersion = currentVersion,
                latestVersion = tagName,
                updateAvailable = updateAvailable,
                releaseUrl = releaseUrl,
                downloadUrl = downloadUrl,
                sha256Url = sha256Url,
                checkedAtMs = checkedAt,
                error = null
            )

            cachedInfo = info
            lastCheckedAtMs = checkedAt
            info
        } catch (e: Exception) {
            errorInfo(
                currentVersion = currentVersion,
                message = e.message ?: e.javaClass.simpleName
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
        private const val TRUSTED_URL_PREFIX = "https://github.com/koushik4475/we-secure/"
        private const val CACHE_TTL_MS = 5 * 60 * 1000L
        private const val TIMEOUT_MS = 5_000

        fun parseBuildNumber(tag: String): Long? {
            val plusIndex = tag.lastIndexOf('+')
            if (plusIndex == -1 || plusIndex == tag.lastIndex) {
                return null
            }
            return tag.substring(plusIndex + 1).trim().toLongOrNull()
        }

        fun isNewerBuild(currentVersionCode: Long, latestTag: String): Boolean {
            return (parseBuildNumber(latestTag) ?: 0L) > currentVersionCode
        }

        fun isTrustedGitHubReleaseUrl(url: String?): Boolean {
            return url != null && url.startsWith(TRUSTED_URL_PREFIX)
        }
    }
}

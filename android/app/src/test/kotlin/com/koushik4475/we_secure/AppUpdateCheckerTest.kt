package com.koushik4475.we_secure

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckerTest {

    @Test
    fun parseBuildNumber_extractsBuildNumberFromValidTags() {
        assertEquals(4L, AppUpdateChecker.parseBuildNumber("v1.0.0+4"))
        assertEquals(105L, AppUpdateChecker.parseBuildNumber("v2.3.1+105"))
    }

    @Test
    fun parseBuildNumber_returnsNullWhenMissingOrInvalid() {
        assertNull(AppUpdateChecker.parseBuildNumber("v1.0.0"))
        assertNull(AppUpdateChecker.parseBuildNumber("v1.0.0+"))
        assertNull(AppUpdateChecker.parseBuildNumber("v1.0.0+abc"))
        assertNull(AppUpdateChecker.parseBuildNumber(""))
        assertNull(AppUpdateChecker.parseBuildNumber("1.0.0+12"))
        assertNull(AppUpdateChecker.parseBuildNumber("v1.0.0+4junk"))
        assertNull(AppUpdateChecker.parseBuildNumber("v1.0.0+-1"))
    }

    @Test
    fun isNewerBuild_comparesBuildNumbersCorrectly() {
        assertTrue(AppUpdateChecker.isNewerBuild(3L, "v1.0.0+4"))
        assertTrue(AppUpdateChecker.isNewerBuild(0L, "v1.0.0+1"))
        assertFalse(AppUpdateChecker.isNewerBuild(4L, "v1.0.0+4"))
        assertFalse(AppUpdateChecker.isNewerBuild(5L, "v1.0.0+4"))
        assertFalse(AppUpdateChecker.isNewerBuild(0L, "v1.0.0"))
        assertFalse(AppUpdateChecker.isNewerBuild(1L, "v1.0.0"))
    }

    @Test
    fun isNewerBuild_comparesSemverThenBuildNumber() {
        // Higher semver wins even if build number is smaller
        assertTrue(AppUpdateChecker.isNewerBuild("1.0.0", 10L, "v1.1.0+1"))
        assertTrue(AppUpdateChecker.isNewerBuild("1.0.0", 10L, "v2.0.0+1"))
        assertTrue(AppUpdateChecker.isNewerBuild("1.0.0", 10L, "v1.0.1+1"))

        // Lower semver is never newer even if build number is larger
        assertFalse(AppUpdateChecker.isNewerBuild("1.1.0", 1L, "v1.0.9+99"))
        assertFalse(AppUpdateChecker.isNewerBuild("2.0.0", 1L, "v1.9.9+999"))

        // Equal semver compares build numbers
        assertTrue(AppUpdateChecker.isNewerBuild("1.0.0+3", 3L, "v1.0.0+4"))
        assertTrue(AppUpdateChecker.isNewerBuild("v1.0.0", 3L, "v1.0.0+4"))
        assertFalse(AppUpdateChecker.isNewerBuild("1.0.0", 4L, "v1.0.0+4"))
        assertFalse(AppUpdateChecker.isNewerBuild("1.0.0", 5L, "v1.0.0+4"))

        // Invalid latest tag returns false
        assertFalse(AppUpdateChecker.isNewerBuild("1.0.0", 1L, "v1.0.1"))
    }

    @Test
    fun isTrustedRedirectHost_allowsOnlyGitHubDownloadHosts() {
        assertTrue(AppUpdateChecker.isTrustedRedirectHost("github.com"))
        assertTrue(AppUpdateChecker.isTrustedRedirectHost("objects.githubusercontent.com"))
        assertTrue(AppUpdateChecker.isTrustedRedirectHost("release-assets.githubusercontent.com"))
        assertTrue(AppUpdateChecker.isTrustedRedirectHost("OBJECTS.GITHUBUSERCONTENT.COM"))

        assertFalse(AppUpdateChecker.isTrustedRedirectHost(null))
        assertFalse(AppUpdateChecker.isTrustedRedirectHost(""))
        assertFalse(AppUpdateChecker.isTrustedRedirectHost("evil.com"))
        assertFalse(AppUpdateChecker.isTrustedRedirectHost("objects.githubusercontent.com.evil.com"))
        assertFalse(AppUpdateChecker.isTrustedRedirectHost("raw.githubusercontent.com"))
    }

    @Test
    fun isTrustedDownloadRedirectUrl_validatesSchemeHostPortAndUserInfo() {
        assertTrue(
            AppUpdateChecker.isTrustedDownloadRedirectUrl(
                "https://objects.githubusercontent.com/github-production-release-asset-2e65be/123/app-release.apk?X-Amz-Signature=abc"
            )
        )
        assertTrue(
            AppUpdateChecker.isTrustedDownloadRedirectUrl(
                "https://release-assets.githubusercontent.com/github-production-release-asset/123/app-release.apk?se=1"
            )
        )
        assertTrue(
            AppUpdateChecker.isTrustedDownloadRedirectUrl(
                "https://github.com/koushik4475/we-secure/releases/download/v1.0.0+4/app-release.apk"
            )
        )

        assertFalse(AppUpdateChecker.isTrustedDownloadRedirectUrl(null))
        assertFalse(AppUpdateChecker.isTrustedDownloadRedirectUrl(""))
        assertFalse(AppUpdateChecker.isTrustedDownloadRedirectUrl("http://objects.githubusercontent.com/a.apk"))
        assertFalse(AppUpdateChecker.isTrustedDownloadRedirectUrl("https://evil.com/a.apk"))
        assertFalse(AppUpdateChecker.isTrustedDownloadRedirectUrl("https://objects.githubusercontent.com:8443/a.apk"))
        assertFalse(AppUpdateChecker.isTrustedDownloadRedirectUrl("https://user@objects.githubusercontent.com/a.apk"))
    }

    @Test
    fun isTrustedGitHubReleaseUrl_acceptsOnlyExpectedRepoPrefix() {
        assertTrue(
            AppUpdateChecker.isTrustedGitHubReleaseUrl(
                "https://github.com/koushik4475/we-secure/releases/tag/v1.0.0+4"
            )
        )
        assertTrue(
            AppUpdateChecker.isTrustedGitHubReleaseUrl(
                "https://github.com/koushik4475/we-secure/releases/download/v1.0.0+4/app-release.apk"
            )
        )
        assertTrue(AppUpdateChecker.isTrustedGitHubReleaseUrl(
            "https://github.com/koushik4475/we-secure/releases/download/v1.0.0%2B4/app-release.apk.sha256"
        ))

        assertFalse(AppUpdateChecker.isTrustedGitHubReleaseUrl(null))
        assertFalse(AppUpdateChecker.isTrustedGitHubReleaseUrl(""))
        assertFalse(
            AppUpdateChecker.isTrustedGitHubReleaseUrl(
                "http://github.com/koushik4475/we-secure/releases/tag/v1.0.0+4"
            )
        )
        assertFalse(
            AppUpdateChecker.isTrustedGitHubReleaseUrl(
                "https://github.com/other/we-secure/releases/tag/v1.0.0+4"
            )
        )
        assertFalse(
            AppUpdateChecker.isTrustedGitHubReleaseUrl(
                "https://github.com.evil.com/koushik4475/we-secure/releases/tag/v1.0.0+4"
            )
        )
        for (url in listOf(
            "https://github.com@evil.com/koushik4475/we-secure/releases/tag/v1.0.0+4",
            "https://github.com/koushik4475/we-secure/releases/tag/v1.0.0+4/../bad",
            "https://github.com/koushik4475/we-secure/releases/tag/v1.0.0+4?download=1",
            "https://github.com/koushik4475/we-secure/releases/tag/%76%31.0.0+4",
            "https://github.com/koushik4475/we-secure/releases/download/v1.0.0+4/other.apk"
        )) assertFalse(url, AppUpdateChecker.isTrustedGitHubReleaseUrl(url))
    }

    private fun release(tag: String = "v1.0.0+4", apkTag: String = tag, draft: Boolean = false, includeSha: Boolean = true): String {
        val sidecar = if (includeSha) """,{"name":"app-release.apk.sha256","browser_download_url":"https://github.com/koushik4475/we-secure/releases/download/$tag/app-release.apk.sha256"}""" else ""
        return """{"tag_name":"$tag","html_url":"https://github.com/koushik4475/we-secure/releases/tag/$tag","draft":$draft,"prerelease":false,"assets":[{"name":"app-release.apk","browser_download_url":"https://github.com/koushik4475/we-secure/releases/download/$apkTag/app-release.apk"}$sidecar]}"""
    }

    @Test
    fun releaseParser_requiresStableMatchingAssets() {
        val valid = AppUpdateChecker.parseReleaseResponse(release(), "1.0.0+3", 3, 100)
        assertTrue(valid.updateAvailable)
        assertEquals("v1.0.0+4", valid.latestVersion)
        val semverBump = AppUpdateChecker.parseReleaseResponse(release(tag = "v1.1.0+1"), "1.0.0+5", 5, 100)
        assertTrue(semverBump.updateAvailable)
        val encoded = release().replace("v1.0.0+4", "v1.0.0%2B4")
            .replace("\"tag_name\":\"v1.0.0%2B4\"", "\"tag_name\":\"v1.0.0+4\"")
        assertTrue(AppUpdateChecker.parseReleaseResponse(encoded, "1.0.0+3", 3, 100).updateAvailable)
        for (body in listOf(release(apkTag = "v1.0.0+3"), release(draft = true), release(includeSha = false), release(tag = "bad"))) {
            try {
                AppUpdateChecker.parseReleaseResponse(body, "1.0.0+3", 3, 100)
                throw AssertionError("Accepted invalid release: $body")
            } catch (_: IllegalArgumentException) { }
        }
    }

    @Test
    fun parseSha256Sidecar_extractsValid64HexDigest() {
        val digest = "a".repeat(64)
        assertEquals(digest, AppUpdateChecker.parseSha256Sidecar("$digest  app-release.apk\n"))
        assertEquals(digest, AppUpdateChecker.parseSha256Sidecar("  ${digest.uppercase()}  "))
    }
}

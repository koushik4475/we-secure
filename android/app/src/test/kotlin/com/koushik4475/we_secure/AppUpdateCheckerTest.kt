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
            "https://github.com/koushik4475/we-secure/releases/tag/%76%31.0.0+4"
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
}

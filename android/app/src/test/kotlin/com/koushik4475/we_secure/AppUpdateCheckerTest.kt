package com.koushik4475.we_secure

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUpdateCheckerTest {

    @Test
    fun parseBuildNumber_extractsBuildNumberFromTaggedAndUntaggedVersions() {
        assertEquals(4L, AppUpdateChecker.parseBuildNumber("v1.0.0+4"))
        assertEquals(12L, AppUpdateChecker.parseBuildNumber("1.0.0+12"))
        assertEquals(105L, AppUpdateChecker.parseBuildNumber("v2.3.1+105"))
    }

    @Test
    fun parseBuildNumber_returnsNullWhenMissingOrInvalid() {
        assertNull(AppUpdateChecker.parseBuildNumber("v1.0.0"))
        assertNull(AppUpdateChecker.parseBuildNumber("v1.0.0+"))
        assertNull(AppUpdateChecker.parseBuildNumber("v1.0.0+abc"))
        assertNull(AppUpdateChecker.parseBuildNumber(""))
    }

    @Test
    fun isNewerBuild_comparesBuildNumbersCorrectly() {
        assertTrue(AppUpdateChecker.isNewerBuild(3L, "v1.0.0+4"))
        assertTrue(AppUpdateChecker.isNewerBuild(0L, "1.0.0+1"))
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
    }
}

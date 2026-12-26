package com.koushik4475.we_secure

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RiskRulesTest {

    private fun baseApp(
        packageName: String = "com.example.app",
        label: String = "Example App",
        certificateHash: String = "cert_abc123",
        isKnownStore: Boolean = true,
        isSystem: Boolean = false,
        hasLauncher: Boolean = true,
        hasAccessibility: Boolean = false,
        hasNotificationAccess: Boolean = false,
        isDeviceAdmin: Boolean = false,
        hasOverlay: Boolean = false,
        overlayRuntimeConfirmed: Boolean = true,
        hasAllFiles: Boolean = false,
        allFilesRuntimeConfirmed: Boolean = true,
        hasCamera: Boolean = false,
        hasMic: Boolean = false,
        hasLocation: Boolean = false,
        privilegedStateConfirmed: Boolean = true
    ) = RiskRules.AppSignals(
        packageName = packageName,
        label = label,
        certificateHash = certificateHash,
        installSource = if (isKnownStore) "com.android.vending" else null,
        isKnownStore = isKnownStore,
        isSystem = isSystem,
        hasLauncher = hasLauncher,
        hasAccessibility = hasAccessibility,
        hasNotificationAccess = hasNotificationAccess,
        isDeviceAdmin = isDeviceAdmin,
        hasOverlay = hasOverlay,
        overlayRuntimeConfirmed = overlayRuntimeConfirmed,
        hasAllFiles = hasAllFiles,
        allFilesRuntimeConfirmed = allFilesRuntimeConfirmed,
        hasCamera = hasCamera,
        hasMic = hasMic,
        hasLocation = hasLocation,
        privilegedStateConfirmed = privilegedStateConfirmed
    )

    @Test
    fun versionIsOne() {
        assertEquals(1, RiskRules.VERSION)
    }

    @Test
    fun unknownSourceWithAccessibility_isHighConfirmed() {
        val app = baseApp(isKnownStore = false, hasAccessibility = true, privilegedStateConfirmed = true)
        val result = RiskRules.evaluateApp("scan1", app)

        assertEquals(1, result.findings.size)
        val finding = result.findings.first()
        assertEquals(Severity.HIGH, finding.severity)
        assertEquals(Confidence.CONFIRMED, finding.confidence)
        assertEquals(RiskRules.RULE_HIGH_UNKNOWN_PRIVILEGED, finding.ruleId)
        assertEquals(RiskRules.FIX_ACCESSIBILITY_SETTINGS, finding.fixAction)
    }

    @Test
    fun unknownSourceWithDeviceAdminUnconfirmed_isHighLikely() {
        val app = baseApp(isKnownStore = false, isDeviceAdmin = true, privilegedStateConfirmed = false)
        val result = RiskRules.evaluateApp("scan1", app)

        assertEquals(1, result.findings.size)
        val finding = result.findings.first()
        assertEquals(Severity.HIGH, finding.severity)
        assertEquals(Confidence.LIKELY, finding.confidence)
        assertEquals(RiskRules.RULE_HIGH_UNKNOWN_PRIVILEGED, finding.ruleId)
        assertEquals(RiskRules.FIX_APP_DETAILS, finding.fixAction)
    }

    @Test
    fun unknownSourceWithNoLauncherAndSensor_isHighLikely() {
        val app = baseApp(isKnownStore = false, hasLauncher = false, hasMic = true)
        val result = RiskRules.evaluateApp("scan1", app)

        assertEquals(1, result.findings.size)
        val finding = result.findings.first()
        assertEquals(Severity.HIGH, finding.severity)
        assertEquals(Confidence.LIKELY, finding.confidence)
        assertEquals(RiskRules.RULE_HIGH_HIDDEN_SENSOR, finding.ruleId)
    }

    @Test
    fun playStoreAppsWithPowerfulAccess_neverRankHigh() {
        val app = baseApp(
            isKnownStore = true,
            hasLauncher = false,
            hasAccessibility = true,
            hasNotificationAccess = true,
            isDeviceAdmin = true,
            hasOverlay = true,
            hasAllFiles = true,
            hasCamera = true,
            hasMic = true,
            hasLocation = true
        )
        val result = RiskRules.evaluateApp("scan1", app)

        assertTrue(result.findings.isNotEmpty())
        assertTrue(result.findings.none { it.severity == Severity.HIGH || it.severity == Severity.CRITICAL })
        assertTrue(result.findings.all { it.severity == Severity.MEDIUM })
        assertEquals(5, result.findings.size)
    }

    @Test
    fun overlayAndAllFilesUnreadableAppOps_areMediumPossible() {
        val app = baseApp(
            isKnownStore = true,
            hasOverlay = true,
            overlayRuntimeConfirmed = false,
            hasAllFiles = true,
            allFilesRuntimeConfirmed = false
        )
        val result = RiskRules.evaluateApp("scan1", app)

        assertEquals(2, result.findings.size)
        assertTrue(result.findings.all { it.severity == Severity.MEDIUM && it.confidence == Confidence.POSSIBLE })
    }

    @Test
    fun normalPermissionsAlone_neverFlaggedAsMalware() {
        val app = baseApp(
            isKnownStore = true,
            hasLauncher = true,
            hasCamera = true,
            hasMic = true,
            hasLocation = true
        )
        val result = RiskRules.evaluateApp("scan1", app)
        assertTrue(result.findings.isEmpty())

        val sideloadedWithLauncher = baseApp(
            isKnownStore = false,
            hasLauncher = true,
            hasCamera = true,
            hasMic = true,
            hasLocation = true
        )
        val result2 = RiskRules.evaluateApp("scan1", sideloadedWithLauncher)
        assertTrue(result2.findings.isEmpty())
    }

    @Test
    fun trustedApp_suppressesFindingsWhenCertAndPermissionsMatch() {
        val app = baseApp(
            isKnownStore = false,
            hasAccessibility = true,
            certificateHash = "cert_v1"
        )
        val trusted = TrustedApp(
            packageName = app.packageName,
            label = app.label,
            certificateHash = "cert_v1",
            permissions = RiskRules.powerfulPermissionSignature(app),
            trustedAtMs = 1000L
        )

        val result = RiskRules.evaluateApp("scan1", app, trusted)
        assertTrue(result.isEffectivelyTrusted)
        assertFalse(result.trustInvalidated)
        assertTrue(result.findings.isEmpty())
    }

    @Test
    fun trustedApp_reflaggedWhenCertificateChanges() {
        val app = baseApp(
            isKnownStore = false,
            hasAccessibility = true,
            certificateHash = "cert_v2_tampered"
        )
        val trusted = TrustedApp(
            packageName = app.packageName,
            label = app.label,
            certificateHash = "cert_v1",
            permissions = RiskRules.powerfulPermissionSignature(app),
            trustedAtMs = 1000L
        )

        val result = RiskRules.evaluateApp("scan1", app, trusted)
        assertFalse(result.isEffectivelyTrusted)
        assertTrue(result.trustInvalidated)
        assertEquals(1, result.findings.size)
        assertEquals(Severity.HIGH, result.findings.first().severity)
    }

    @Test
    fun trustedApp_reflaggedWhenPermissionsChange() {
        val appBefore = baseApp(
            isKnownStore = true,
            hasNotificationAccess = true,
            certificateHash = "cert_v1"
        )
        val trusted = TrustedApp(
            packageName = appBefore.packageName,
            label = appBefore.label,
            certificateHash = "cert_v1",
            permissions = RiskRules.powerfulPermissionSignature(appBefore),
            trustedAtMs = 1000L
        )

        val appAfter = appBefore.copy(hasAccessibility = true)
        val result = RiskRules.evaluateApp("scan1", appAfter, trusted)
        assertFalse(result.isEffectivelyTrusted)
        assertTrue(result.trustInvalidated)
        assertEquals(2, result.findings.size)
    }

    @Test
    fun weakDeviceSettings_produceLowConfirmedFindings() {
        val settings = RiskRules.DeviceSettingsSignals(
            noScreenLock = true,
            developerOptionsEnabled = true,
            usbDebuggingEnabled = true,
            oldSecurityPatchDays = 120L
        )
        val findings = RiskRules.evaluateDeviceSettings("scan1", settings)

        assertEquals(4, findings.size)
        assertTrue(findings.all { it.severity == Severity.LOW && it.confidence == Confidence.CONFIRMED })
        assertTrue(findings.none { it.canTrust })
    }

    @Test
    fun securityPatch90DaysOrLess_notFlagged() {
        val settings = RiskRules.DeviceSettingsSignals(oldSecurityPatchDays = 90L)
        val findings = RiskRules.evaluateDeviceSettings("scan1", settings)
        assertTrue(findings.isEmpty())
    }
}

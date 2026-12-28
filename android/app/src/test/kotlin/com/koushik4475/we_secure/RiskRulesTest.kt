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
        hasBackgroundLocation: Boolean = false,
        hasMediaAccess: Boolean = false,
        hasSmsAccess: Boolean = false,
        evidence: Map<String, String> = emptyMap(),
        firstInstalledAtMs: Long = 0L,
        installSource: String? = if (isKnownStore) "com.android.vending" else null,
        privilegedStateConfirmed: Boolean = true
    ) = RiskRules.AppSignals(
        packageName = packageName,
        label = label,
        certificateHash = certificateHash,
        installSource = installSource,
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
        hasBackgroundLocation = hasBackgroundLocation,
        hasMediaAccess = hasMediaAccess,
        hasSmsAccess = hasSmsAccess,
        evidence = evidence,
        firstInstalledAtMs = firstInstalledAtMs,
        privilegedStateConfirmed = privilegedStateConfirmed
    )

    private fun baseAuditedApp(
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
        hasAllFiles: Boolean = false,
        hasCamera: Boolean = false,
        hasMic: Boolean = false,
        hasLocation: Boolean = false,
        hasBackgroundLocation: Boolean = false,
        hasMediaAccess: Boolean = false,
        hasSmsAccess: Boolean = false,
        evidence: Map<String, String> = emptyMap(),
        firstInstalledAtMs: Long = 0L,
        isTrusted: Boolean = false
    ) = AuditedApp(
        packageName = packageName,
        label = label,
        certificateHash = certificateHash,
        versionCode = 1L,
        versionName = "1.0",
        installSource = if (isKnownStore) "com.android.vending" else null,
        isKnownStore = isKnownStore,
        isSystem = isSystem,
        hasLauncher = hasLauncher,
        hasAccessibility = hasAccessibility,
        hasNotificationAccess = hasNotificationAccess,
        isDeviceAdmin = isDeviceAdmin,
        hasOverlay = hasOverlay,
        hasAllFiles = hasAllFiles,
        hasCamera = hasCamera,
        hasMic = hasMic,
        hasLocation = hasLocation,
        hasBackgroundLocation = hasBackgroundLocation,
        hasMediaAccess = hasMediaAccess,
        hasSmsAccess = hasSmsAccess,
        evidence = evidence,
        firstInstalledAtMs = firstInstalledAtMs,
        isTrusted = isTrusted,
        updatedAtMs = 1000L
    )

    @Test
    fun versionIsTwo() {
        assertEquals(2, RiskRules.VERSION)
    }

    @Test
    fun unknownSourceWithAccessibility_isMediumWithoutVerifiedInstall() {
        val app = baseApp(isKnownStore = false, hasAccessibility = true, privilegedStateConfirmed = true)
        val result = RiskRules.evaluateApp("scan1", app)

        assertEquals(1, result.findings.size)
        val finding = result.findings.first()
        assertEquals(Severity.MEDIUM, finding.severity)
        assertEquals(Confidence.CONFIRMED, finding.confidence)
        assertEquals(RiskRules.RULE_MEDIUM_ACCESSIBILITY, finding.ruleId)
        assertEquals(RiskRules.FIX_ACCESSIBILITY_SETTINGS, finding.fixAction)
    }

    @Test
    fun verifiedRecentOtherSourceWithEnabledAccessibility_isHighReview() {
        val app = baseApp(
            isKnownStore = false,
            installSource = "com.example.installer",
            firstInstalledAtMs = System.currentTimeMillis() - 60_000,
            hasAccessibility = true
        )
        val findings = RiskRules.evaluateApp("scan1", app).findings
        assertTrue(findings.any { it.ruleId == RiskRules.RULE_HIGH_UNKNOWN_PRIVILEGED && it.severity == Severity.HIGH })
    }

    @Test
    fun unknownPreviousGrantDoesNotCreateConfirmedChange() {
        val previous = baseAuditedApp(evidence = mapOf("CAMERA" to "unknown"), firstInstalledAtMs = 100)
        val current = baseApp(hasCamera = true, evidence = mapOf("CAMERA" to "granted"), firstInstalledAtMs = 100)
        assertTrue(RiskRules.detectNewlyGainedAccesses(previous, current).isEmpty())
    }

    @Test
    fun unknownSourceWithDeviceAdmin_isMediumWithoutVerifiedInstall() {
        val app = baseApp(isKnownStore = false, isDeviceAdmin = true, privilegedStateConfirmed = false)
        val result = RiskRules.evaluateApp("scan1", app)

        assertEquals(1, result.findings.size)
        val finding = result.findings.first()
        assertEquals(Severity.MEDIUM, finding.severity)
        assertEquals(Confidence.CONFIRMED, finding.confidence)
        assertEquals(RiskRules.RULE_MEDIUM_DEVICE_ADMIN, finding.ruleId)
        assertEquals(RiskRules.FIX_APP_DETAILS, finding.fixAction)
    }

    @Test
    fun unknownSourceWithNoLauncherAndSensor_isMediumGrantReview() {
        val app = baseApp(isKnownStore = false, hasLauncher = false, hasMic = true)
        val result = RiskRules.evaluateApp("scan1", app)

        assertEquals(1, result.findings.size)
        val finding = result.findings.first()
        assertEquals(Severity.MEDIUM, finding.severity)
        assertEquals(Confidence.CONFIRMED, finding.confidence)
        assertEquals(RiskRules.RULE_MEDIUM_SENSOR_ACCESS, finding.ruleId)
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
        assertEquals(6, result.findings.size)
    }

    @Test
    fun overlayAndAllFilesUnreadableAppOps_areCoverageGapsNotConfirmedAccess() {
        val app = baseApp(
            isKnownStore = true,
            hasOverlay = false,
            overlayRuntimeConfirmed = false,
            hasAllFiles = false,
            allFilesRuntimeConfirmed = false
        )
        val result = RiskRules.evaluateApp("scan1", app)

        assertTrue(result.findings.isNotEmpty())
        assertTrue(result.findings.all { it.confidence == Confidence.POSSIBLE })
        assertTrue(result.findings.none { it.severity == Severity.HIGH || it.severity == Severity.CRITICAL })
    }

    @Test
    fun sensorGrantsTriggerReviewWithoutMalwareClaim() {
        val app = baseApp(
            isKnownStore = true,
            hasLauncher = true,
            hasCamera = true,
            hasMic = true,
            hasLocation = true
        )
        val result = RiskRules.evaluateApp("scan1", app)
        assertEquals(1, result.findings.size)
        assertEquals(Severity.MEDIUM, result.findings.first().severity)
        assertTrue(result.findings.first().evidence.contains("not observed"))

        val sideloadedWithLauncher = baseApp(
            isKnownStore = false,
            hasLauncher = true,
            hasCamera = true,
            hasMic = true,
            hasLocation = true
        )
        val result2 = RiskRules.evaluateApp("scan1", sideloadedWithLauncher)
        assertEquals(1, result2.findings.size)
        assertTrue(result2.findings.none { it.severity == Severity.HIGH })
    }

    @Test
    fun trustedApp_doesNotSuppressUnrelatedFindings() {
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
        assertTrue(result.findings.any { it.ruleId == RiskRules.RULE_MEDIUM_ACCESSIBILITY })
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
        assertEquals(Severity.MEDIUM, result.findings.first().severity)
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

    @Test
    fun qs6_7_8_backgroundLocationAndSmsAreMedium_mediaAloneNotFlagged() {
        val app = baseApp(
            isKnownStore = true,
            hasBackgroundLocation = true,
            hasMediaAccess = true,
            hasSmsAccess = true
        )
        val result = RiskRules.evaluateApp("scan1", app)

        assertEquals(2, result.findings.size)
        assertTrue(result.findings.all { it.severity == Severity.MEDIUM })
        val ruleIds = result.findings.map { it.ruleId }.toSet()
        assertTrue(ruleIds.contains(RiskRules.RULE_MEDIUM_BACKGROUND_LOCATION))
        assertTrue(ruleIds.contains(RiskRules.RULE_MEDIUM_SMS_ACCESS))
        val smsFinding = result.findings.first { it.ruleId == RiskRules.RULE_MEDIUM_SMS_ACCESS }
        assertTrue(smsFinding.evidence.contains("not observed", ignoreCase = true))

        val mediaOnly = baseApp(isKnownStore = false, hasMediaAccess = true)
        assertTrue(RiskRules.evaluateApp("scan1", mediaOnly).findings.isEmpty())
    }

    @Test
    fun powerfulPermissionSignature_includesNewCapabilities() {
        val app = baseApp(
            hasBackgroundLocation = true,
            hasMediaAccess = true,
            hasSmsAccess = true
        )
        val sig = RiskRules.powerfulPermissionSignature(app)
        assertTrue(sig.contains("ACCESS_BACKGROUND_LOCATION"))
        assertTrue(sig.contains("MEDIA_ACCESS"))
        assertTrue(sig.contains("SMS_ACCESS"))
    }

    @Test
    fun al3_newlyGainedPowerfulAccess_producesFindingAndReportsGained() {
        val previous = baseAuditedApp(
            packageName = "com.example.chat",
            label = "Chat App",
            hasAccessibility = false,
            hasSmsAccess = false,
            evidence = mapOf("ACCESSIBILITY" to "disabled", "READ_SMS" to "denied"),
            firstInstalledAtMs = 100L
        )
        val current = baseApp(
            packageName = "com.example.chat",
            label = "Chat App",
            hasAccessibility = true,
            hasSmsAccess = true,
            evidence = mapOf("ACCESSIBILITY" to "enabled", "READ_SMS" to "granted"),
            firstInstalledAtMs = 100L
        )

        val result = RiskRules.evaluateApp("scan2", current, trustedApp = null, previousApp = previous)
        assertEquals(listOf("Accessibility Service", "SMS Access"), result.newlyGainedAccesses)
        val al3 = result.findings.firstOrNull { it.ruleId == RiskRules.RULE_AL3_ACCESS_GAINED }
        assertTrue(al3 != null)
        assertEquals(Severity.HIGH, al3!!.severity)
        assertEquals(Confidence.CONFIRMED, al3.confidence)
        assertTrue(al3.evidence.contains("Accessibility Service"))
        assertTrue(al3.evidence.contains("SMS Access"))
    }

    @Test
    fun al3_trustedAppGainingNewAccess_invalidatesTrustAndFlagsAl3() {
        val previous = baseAuditedApp(
            packageName = "com.example.trusted",
            label = "Trusted App",
            certificateHash = "cert_v1",
            hasNotificationAccess = true,
            evidence = mapOf("READ_SMS" to "denied"),
            firstInstalledAtMs = 100L,
            isTrusted = true
        )
        val trusted = TrustedApp(
            packageName = previous.packageName,
            label = previous.label,
            certificateHash = "cert_v1",
            permissions = RiskRules.powerfulPermissionSignature(previous),
            trustedAtMs = 500L
        )
        val current = baseApp(
            packageName = previous.packageName,
            label = previous.label,
            certificateHash = "cert_v1",
            hasNotificationAccess = true,
            hasSmsAccess = true,
            evidence = mapOf("READ_SMS" to "granted"),
            firstInstalledAtMs = 100L
        )

        val result = RiskRules.evaluateApp("scan2", current, trustedApp = trusted, previousApp = previous)
        assertTrue(result.trustInvalidated)
        assertFalse(result.isEffectivelyTrusted)
        assertEquals(listOf("SMS Access"), result.newlyGainedAccesses)
        assertTrue(result.findings.any { it.ruleId == RiskRules.RULE_AL3_ACCESS_GAINED })
    }

    @Test
    fun systemApp_assessedSeparatelyNeverHighAndPrefixed() {
        val sysApp = baseApp(
            packageName = "com.android.systemui",
            label = "System UI",
            isKnownStore = false,
            isSystem = true,
            hasLauncher = false,
            hasAccessibility = true,
            hasMic = true,
            hasSmsAccess = true
        )
        val previous = baseAuditedApp(
            packageName = "com.android.systemui",
            label = "System UI",
            isKnownStore = false,
            isSystem = true,
            hasLauncher = false,
            hasAccessibility = false
        )

        val result = RiskRules.evaluateApp("scan1", sysApp, previousApp = previous)
        assertTrue(result.findings.isNotEmpty())
        assertTrue(result.findings.none { it.severity == Severity.HIGH || it.severity == Severity.CRITICAL })
        assertTrue(result.findings.all { it.severity == Severity.MEDIUM })
        assertTrue(result.findings.all { it.title.startsWith("[System App] ") })
    }

    @Test
    fun failedCheckReporting_recordsDescriptiveReasonOnNullOrException() {
        val skipped = LinkedHashSet<String>()
        skipped.add(DeviceAuditScanner.SKIP_PHASE3_APK_HASH)
        skipped.add(DeviceAuditScanner.SKIP_PHASE3_USER_FILES)

        val nullResult = DeviceAuditScanner.runCheckOrSkip("Notification listener check", skipped, emptySet<String>()) {
            null
        }
        assertTrue(nullResult.isEmpty())

        val errorResult = DeviceAuditScanner.runCheckOrSkip("Screen lock check", skipped, false) {
            throw SecurityException("Permission denied")
        }
        assertFalse(errorResult)

        assertEquals(4, skipped.size)
        assertTrue(skipped.any { it.contains("Installed APK files were not checked") })
        assertTrue(skipped.any { it.contains("Personal files were not scanned") })
        assertTrue(skipped.any { it.contains("Notification listener check") && it.contains("null") })
        assertTrue(skipped.any { it.contains("Screen lock check") && it.contains("provider error") })
    }

    @Test
    fun acknowledgementOnlyAppliesToTheReviewedEvidenceAndInstallation() {
        val app = baseAuditedApp(hasAccessibility = true, firstInstalledAtMs = 100L,
            evidence = mapOf("ACCESSIBILITY" to "enabled"))
        val finding = RiskRules.evaluateApp("first", baseApp(hasAccessibility = true)).findings.first()
        val key = requireNotNull(Acknowledgement.key(app, finding))
        assertEquals(key, Acknowledgement.key(app, finding.copy(scanId = "second")))
        assertTrue(key != Acknowledgement.key(app.copy(versionCode = 2), finding))
        assertTrue(key != Acknowledgement.key(app.copy(firstInstalledAtMs = 101), finding))
        assertTrue(key != Acknowledgement.key(app.copy(certificateHash = "other"), finding))
        assertTrue(key != Acknowledgement.key(app, finding.copy(ruleId = "OTHER")))
        assertTrue(key != Acknowledgement.key(app.copy(evidence = mapOf("CAMERA" to "granted")), finding))
        assertEquals(null, Acknowledgement.key(app.copy(certificateHash = ""), finding))
        assertEquals(null, Acknowledgement.key(app, finding.copy(severity = Severity.CRITICAL)))
    }
}

package com.koushik4475.we_secure

/**
 * Pure Kotlin risk evaluation engine (no Android Context dependency) for unit-testable
 * security auditing rules.
 */
object RiskRules {
    const val VERSION = 2

    const val FIX_ACCESSIBILITY_SETTINGS = "accessibility_settings"
    const val FIX_NOTIFICATION_LISTENER_SETTINGS = "notification_listener_settings"
    const val FIX_APP_DETAILS = "app_details"
    const val FIX_OVERLAY_PERMISSION = "overlay_permission"
    const val FIX_ALL_FILES_PERMISSION = "all_files_permission"
    const val FIX_SECURITY_SETTINGS = "security_settings"
    const val FIX_DEVELOPMENT_SETTINGS = "development_settings"

    const val RULE_HIGH_UNKNOWN_PRIVILEGED = "HIGH_UNKNOWN_SOURCE_PRIVILEGED"
    const val RULE_HIGH_HIDDEN_SENSOR = "HIGH_HIDDEN_SENSOR_APP"
    const val RULE_MEDIUM_ACCESSIBILITY = "MEDIUM_ACCESSIBILITY_ACCESS"
    const val RULE_MEDIUM_NOTIFICATION = "MEDIUM_NOTIFICATION_ACCESS"
    const val RULE_MEDIUM_DEVICE_ADMIN = "MEDIUM_DEVICE_ADMIN"
    const val RULE_MEDIUM_OVERLAY = "MEDIUM_OVERLAY_ACCESS"
    const val RULE_MEDIUM_ALL_FILES = "MEDIUM_ALL_FILES_ACCESS"
    const val RULE_MEDIUM_BACKGROUND_LOCATION = "MEDIUM_BACKGROUND_LOCATION"
    const val RULE_MEDIUM_SMS_ACCESS = "MEDIUM_SMS_ACCESS"
    const val RULE_MEDIUM_SENSOR_ACCESS = "MEDIUM_SENSOR_GRANTS"
    const val RULE_AL3_ACCESS_GAINED = "AL3_NEW_POWERFUL_ACCESS"
    const val RULE_SIGNER_CHANGED = "SIGNER_CHANGED"
    const val RULE_LOW_UNKNOWN_INSTALLER_NO_LAUNCHER = "LOW_UNKNOWN_INSTALLER_NO_LAUNCHER"
    const val RULE_LOW_NO_SCREEN_LOCK = "LOW_NO_SCREEN_LOCK"
    const val RULE_LOW_DEVELOPER_OPTIONS = "LOW_DEVELOPER_OPTIONS"
    const val RULE_LOW_USB_DEBUGGING = "LOW_USB_DEBUGGING"
    const val RULE_LOW_OLD_SECURITY_PATCH = "LOW_OLD_SECURITY_PATCH"

    data class AppSignals(
        val packageName: String,
        val label: String,
        val certificateHash: String,
        val installSource: String? = null,
        val installSourceUnavailable: Boolean = false,
        val isKnownStore: Boolean,
        val isSystem: Boolean = false,
        val hasLauncher: Boolean = true,
        val hasAccessibility: Boolean = false,
        val hasNotificationAccess: Boolean = false,
        val isDeviceAdmin: Boolean = false,
        val hasOverlay: Boolean = false,
        val overlayRuntimeConfirmed: Boolean = true,
        val overlayDeclaredUnconfirmed: Boolean = false,
        val hasAllFiles: Boolean = false,
        val allFilesRuntimeConfirmed: Boolean = true,
        val allFilesDeclaredUnconfirmed: Boolean = false,
        val hasCamera: Boolean = false,
        val hasMic: Boolean = false,
        val hasLocation: Boolean = false,
        val hasBackgroundLocation: Boolean = false,
        val hasMediaAccess: Boolean = false,
        val hasSmsAccess: Boolean = false,
        val evidence: Map<String, String> = emptyMap(),
        val firstInstalledAtMs: Long = 0,
        /**
         * True when accessibility/admin is actively enabled on the device (yields CONFIRMED).
         * False if only declared/inferred without active state (yields LIKELY).
         */
        val privilegedStateConfirmed: Boolean = true,
        val signerHashes: List<String> = emptyList(),
        val signingHistoryHashes: List<String> = emptyList(),
        val hasPastSigningCertificates: Boolean = false,
        val hasMultipleSigners: Boolean = false
    )

    data class DeviceSettingsSignals(
        val noScreenLock: Boolean = false,
        val developerOptionsEnabled: Boolean = false,
        val usbDebuggingEnabled: Boolean = false,
        val oldSecurityPatchDays: Long? = null
    )

    data class AppEvaluationResult(
        val findings: List<FindingItem>,
        val isEffectivelyTrusted: Boolean,
        val trustInvalidated: Boolean,
        val newlyGainedAccesses: List<String> = emptyList()
    )

    /**
     * Canonical list of powerful permissions/capabilities tracked for trust invalidation.
     */
    fun powerfulPermissionSignature(app: AppSignals): List<String> {
        val perms = mutableListOf<String>()
        if (app.hasAccessibility) perms.add("ACCESSIBILITY")
        if (app.hasNotificationAccess) perms.add("NOTIFICATION_ACCESS")
        if (app.isDeviceAdmin) perms.add("DEVICE_ADMIN")
        if (app.hasOverlay) perms.add("SYSTEM_ALERT_WINDOW")
        if (app.hasAllFiles) perms.add("MANAGE_EXTERNAL_STORAGE")
        if (app.hasCamera) perms.add("CAMERA")
        if (app.hasMic) perms.add("RECORD_AUDIO")
        if (app.hasLocation) perms.add("LOCATION")
        if (app.hasBackgroundLocation) perms.add("ACCESS_BACKGROUND_LOCATION")
        if (app.hasMediaAccess) perms.add("MEDIA_ACCESS")
        if (app.hasSmsAccess) perms.add("SMS_ACCESS")
        return perms.sorted()
    }

    fun powerfulPermissionSignature(app: AuditedApp): List<String> {
        return powerfulPermissionSignature(
            AppSignals(
                packageName = app.packageName,
                label = app.label,
                certificateHash = app.certificateHash,
                installSource = app.installSource,
                isKnownStore = app.isKnownStore,
                isSystem = app.isSystem,
                hasLauncher = app.hasLauncher,
                hasAccessibility = app.hasAccessibility,
                hasNotificationAccess = app.hasNotificationAccess,
                isDeviceAdmin = app.isDeviceAdmin,
                hasOverlay = app.hasOverlay,
                hasAllFiles = app.hasAllFiles,
                hasCamera = app.hasCamera,
                hasMic = app.hasMic,
                hasLocation = app.hasLocation,
                hasBackgroundLocation = app.hasBackgroundLocation,
                hasMediaAccess = app.hasMediaAccess,
                hasSmsAccess = app.hasSmsAccess
            )
        )
    }

    fun detectNewlyGainedAccesses(previous: AuditedApp?, current: AppSignals): List<String> {
        if (previous == null) return emptyList()
        if (previous.certificateHash.isBlank() || current.certificateHash.isBlank() ||
            previous.certificateHash != current.certificateHash ||
            previous.firstInstalledAtMs == 0L || current.firstInstalledAtMs == 0L ||
            previous.firstInstalledAtMs != current.firstInstalledAtMs) return emptyList()
        val before = previous.evidence.orEmpty()
        val after = current.evidence
        val gained = mutableListOf<String>()
        val special = mapOf("ACCESSIBILITY" to "Accessibility Service", "NOTIFICATION_ACCESS" to "Notification Access", "DEVICE_ADMIN" to "Device Admin", "SYSTEM_ALERT_WINDOW" to "Display Over Other Apps", "MANAGE_EXTERNAL_STORAGE" to "All-Files Access")
        for ((key, label) in special) if (before[key] == "disabled" && after[key] == "enabled") gained.add(label)
        val grants = mapOf(
            "CAMERA" to "Camera", "RECORD_AUDIO" to "Microphone",
            "ACCESS_COARSE_LOCATION" to "Approximate Location", "ACCESS_FINE_LOCATION" to "Precise Location",
            "ACCESS_BACKGROUND_LOCATION" to "Background Location",
            "READ_MEDIA_IMAGES" to "Photos", "READ_MEDIA_VIDEO" to "Videos",
            "READ_MEDIA_AUDIO" to "Audio Files", "READ_MEDIA_VISUAL_USER_SELECTED" to "Selected Photos and Videos",
            "READ_EXTERNAL_STORAGE" to "Legacy Media Access",
            "READ_SMS" to "SMS Access", "RECEIVE_SMS" to "SMS Access",
            "RECEIVE_MMS" to "SMS Access", "RECEIVE_WAP_PUSH" to "SMS Access"
        )
        for ((key, label) in grants) if (before[key] == "denied" && after[key] == "granted" && label !in gained) gained.add(label)
        return gained
    }

    fun isTrustInvalidated(app: AppSignals, trustedApp: TrustedApp?): Boolean {
        if (trustedApp == null) return false
        if (app.certificateHash.isBlank() || trustedApp.certificateHash.isBlank() || trustedApp.certificateHash != app.certificateHash) return true
        val currentPerms = powerfulPermissionSignature(app)
        val trustedPerms = trustedApp.permissions.sorted()
        return currentPerms != trustedPerms
    }

    private fun manualFixStepsForAppRule(ruleId: String, appLabel: String): String {
        return when (ruleId) {
            RULE_MEDIUM_ACCESSIBILITY, RULE_HIGH_UNKNOWN_PRIVILEGED ->
                "Open Android Settings > Accessibility > Installed apps, select $appLabel, and review or turn off its Accessibility service."
            RULE_MEDIUM_NOTIFICATION ->
                "Open Android Settings > Apps > Special app access > Notification access, select $appLabel, and disable notification access."
            RULE_MEDIUM_OVERLAY ->
                "Open Android Settings > Apps > Special app access > Display over other apps, select $appLabel, and turn off 'Allow display over other apps'."
            RULE_MEDIUM_ALL_FILES ->
                "Open Android Settings > Apps > Special app access > All files access, select $appLabel, and turn off 'Allow access to manage all files'."
            RULE_MEDIUM_DEVICE_ADMIN ->
                "Open Android Settings > Security & privacy > More security settings > Device admin apps, select $appLabel, and deactivate Device Admin."
            RULE_SIGNER_CHANGED ->
                "Open Android Settings > Apps > $appLabel to check its installer, version, and permissions, or uninstall it if the signing change is unexpected."
            RULE_LOW_UNKNOWN_INSTALLER_NO_LAUNCHER ->
                "Open Android Settings > Apps > See all apps > $appLabel (enable 'Show system' if needed) to verify why it is installed and uninstall if unrecognized."
            else ->
                "Open Android Settings > Apps > $appLabel > Permissions to review and revoke any permissions you do not expect."
        }
    }

    private fun normalizeSigners(raw: List<String>?, fallbackHash: String): List<String> {
        val cleaned = raw?.map { it.trim() }?.filter { it.isNotBlank() }?.distinct()?.sorted().orEmpty()
        if (cleaned.isNotEmpty()) return cleaned
        return fallbackHash.split(",").map { it.trim() }.filter { it.isNotBlank() }.distinct().sorted()
    }

    fun evaluateApp(
        scanId: String,
        app: AppSignals,
        trustedApp: TrustedApp? = null,
        previousApp: AuditedApp? = null,
        observedAtMs: Long = System.currentTimeMillis()
    ): AppEvaluationResult {
        val trustInvalidated = isTrustInvalidated(app, trustedApp)
        val isEffectivelyTrusted = trustedApp != null && !trustInvalidated

        val findings = mutableListOf<FindingItem>()
        val verifiedRecentOtherSource = !app.isKnownStore && !app.installSource.isNullOrBlank() &&
            !app.installSourceUnavailable &&
            app.firstInstalledAtMs > 0 && System.currentTimeMillis() - app.firstInstalledAtMs in 0..604800000L
        val trustNote = if (trustInvalidated) {
            " Trust was invalidated because the app certificate or powerful permission set changed."
        } else {
            ""
        }
        val sourceLabel = when {
            !app.installSource.isNullOrBlank() -> app.installSource
            app.installSourceUnavailable -> "unavailable (lookup failed)"
            else -> "unknown"
        }
        val prefix = if (app.isSystem) "[System App] " else ""
        val systemNote = if (app.isSystem) "Preinstalled system app. " else ""

        var accessibilityFlaggedHigh = false
        var deviceAdminFlaggedHigh = false

        // High rules apply only to non-system apps (never rank preinstalled system apps High solely for system permissions)
        if (!app.isSystem) {
            // High Rule 1: Unknown install source AND (accessibility enabled OR device admin active)
            if (verifiedRecentOtherSource && (app.hasAccessibility || app.isDeviceAdmin)) {
                val capabilities = mutableListOf<String>()
                if (app.hasAccessibility) {
                    capabilities.add("Accessibility Service")
                    accessibilityFlaggedHigh = true
                }
                if (app.isDeviceAdmin) {
                    capabilities.add("Device Admin")
                    deviceAdminFlaggedHigh = true
                }
                val confidence = if (app.privilegedStateConfirmed) Confidence.CONFIRMED else Confidence.LIKELY
                val fixAction = if (app.hasAccessibility) FIX_ACCESSIBILITY_SETTINGS else FIX_APP_DETAILS
                findings.add(
                    FindingItem(
                        id = "${scanId}_${app.packageName}_$RULE_HIGH_UNKNOWN_PRIVILEGED",
                        scanId = scanId,
                        target = app.label,
                        packageName = app.packageName,
                        ruleId = RULE_HIGH_UNKNOWN_PRIVILEGED,
                        severity = Severity.HIGH,
                        confidence = confidence,
                        title = "${app.label} has enabled privileged access after a recent non-store install",
                        evidence = "Install source $sourceLabel; first installed within seven days; ${capabilities.joinToString(" and ")} enabled. This does not establish misuse.$trustNote",
                        fixAction = fixAction,
                        hasFixAction = true,
                        canTrust = true,
                        status = FindingStatus.OPEN,
                        observedAtMs = observedAtMs,
                        manualFixSteps = manualFixStepsForAppRule(RULE_HIGH_UNKNOWN_PRIVILEGED, app.label)
                    )
                )
            }

        }

        // A permission grant does not establish that a sensor was used.
        if (app.hasCamera || app.hasMic || app.hasLocation) {
            val granted = buildList {
                if (app.hasCamera) add("camera")
                if (app.hasMic) add("microphone")
                if (app.hasLocation) add("location")
            }
            findings.add(FindingItem(
                id = "${scanId}_${app.packageName}_$RULE_MEDIUM_SENSOR_ACCESS",
                scanId = scanId,
                target = app.label,
                packageName = app.packageName,
                ruleId = RULE_MEDIUM_SENSOR_ACCESS,
                severity = Severity.MEDIUM,
                confidence = Confidence.CONFIRMED,
                title = "${prefix}${app.label} has sensor permissions granted",
                evidence = "${systemNote}Granted: ${granted.joinToString(", ")}. Actual use was not observed.$trustNote",
                fixAction = FIX_APP_DETAILS,
                hasFixAction = true,
                canTrust = true,
                status = FindingStatus.OPEN,
                observedAtMs = observedAtMs,
                manualFixSteps = manualFixStepsForAppRule(RULE_MEDIUM_SENSOR_ACCESS, app.label)
            ))
        }

        // Medium Rules: Verified privileged access.
        if (app.hasAccessibility && !accessibilityFlaggedHigh) {
            findings.add(
                FindingItem(
                    id = "${scanId}_${app.packageName}_$RULE_MEDIUM_ACCESSIBILITY",
                    scanId = scanId,
                    target = app.label,
                    packageName = app.packageName,
                    ruleId = RULE_MEDIUM_ACCESSIBILITY,
                    severity = Severity.MEDIUM,
                    confidence = Confidence.CONFIRMED,
                    title = "${prefix}${app.label} has Accessibility access",
                    evidence = "${systemNote}Accessibility Service is enabled for ${app.packageName}, allowing screen reading and UI interaction.$trustNote",
                    fixAction = FIX_ACCESSIBILITY_SETTINGS,
                    hasFixAction = true,
                    canTrust = true,
                    status = FindingStatus.OPEN,
                    observedAtMs = observedAtMs,
                    manualFixSteps = manualFixStepsForAppRule(RULE_MEDIUM_ACCESSIBILITY, app.label)
                )
            )
        }

        if (app.hasNotificationAccess) {
            findings.add(
                FindingItem(
                    id = "${scanId}_${app.packageName}_$RULE_MEDIUM_NOTIFICATION",
                    scanId = scanId,
                    target = app.label,
                    packageName = app.packageName,
                    ruleId = RULE_MEDIUM_NOTIFICATION,
                    severity = Severity.MEDIUM,
                    confidence = Confidence.CONFIRMED,
                    title = "${prefix}${app.label} can read notifications",
                    evidence = "${systemNote}Notification listener access is enabled for ${app.packageName}, which can expose OTPs and messages.$trustNote",
                    fixAction = FIX_NOTIFICATION_LISTENER_SETTINGS,
                    hasFixAction = true,
                    canTrust = true,
                    status = FindingStatus.OPEN,
                    observedAtMs = observedAtMs,
                    manualFixSteps = manualFixStepsForAppRule(RULE_MEDIUM_NOTIFICATION, app.label)
                )
            )
        }

        if (app.isDeviceAdmin && !deviceAdminFlaggedHigh) {
            findings.add(
                FindingItem(
                    id = "${scanId}_${app.packageName}_$RULE_MEDIUM_DEVICE_ADMIN",
                    scanId = scanId,
                    target = app.label,
                    packageName = app.packageName,
                    ruleId = RULE_MEDIUM_DEVICE_ADMIN,
                    severity = Severity.MEDIUM,
                    confidence = Confidence.CONFIRMED,
                    title = "${prefix}${app.label} is an active Device Admin",
                    evidence = "${systemNote}Device Administrator privileges are active for ${app.packageName}, which can restrict uninstallation or lock the device.$trustNote",
                    fixAction = FIX_APP_DETAILS,
                    hasFixAction = true,
                    canTrust = true,
                    status = FindingStatus.OPEN,
                    observedAtMs = observedAtMs,
                    manualFixSteps = manualFixStepsForAppRule(RULE_MEDIUM_DEVICE_ADMIN, app.label)
                )
            )
        }

        val overlayUnconfirmed = app.overlayDeclaredUnconfirmed || !app.overlayRuntimeConfirmed
        if (app.hasOverlay || overlayUnconfirmed) {
            val confirmed = app.hasOverlay && !overlayUnconfirmed
            val confidence = if (confirmed) Confidence.CONFIRMED else Confidence.POSSIBLE
            val title = if (confirmed) {
                "${prefix}${app.label} can draw over other apps"
            } else {
                "${prefix}${app.label}: Overlay requested • state unavailable"
            }
            val stateDesc = if (confirmed) {
                "Display over other apps (SYSTEM_ALERT_WINDOW) is allowed at runtime"
            } else {
                "Display over other apps (SYSTEM_ALERT_WINDOW) is declared in the manifest, but runtime app-op state could not be verified because OS restricted reading app-ops"
            }
            findings.add(
                FindingItem(
                    id = "${scanId}_${app.packageName}_$RULE_MEDIUM_OVERLAY",
                    scanId = scanId,
                    target = app.label,
                    packageName = app.packageName,
                    ruleId = RULE_MEDIUM_OVERLAY,
                    severity = Severity.MEDIUM,
                    confidence = confidence,
                    title = title,
                    evidence = "${systemNote}$stateDesc.$trustNote",
                    fixAction = FIX_OVERLAY_PERMISSION,
                    hasFixAction = true,
                    canTrust = true,
                    status = FindingStatus.OPEN,
                    observedAtMs = observedAtMs,
                    manualFixSteps = manualFixStepsForAppRule(RULE_MEDIUM_OVERLAY, app.label)
                )
            )
        }

        val allFilesUnconfirmed = app.allFilesDeclaredUnconfirmed || !app.allFilesRuntimeConfirmed
        if (app.hasAllFiles || allFilesUnconfirmed) {
            val confirmed = app.hasAllFiles && !allFilesUnconfirmed
            val confidence = if (confirmed) Confidence.CONFIRMED else Confidence.POSSIBLE
            val title = if (confirmed) {
                "${prefix}${app.label} has All-Files access"
            } else {
                "${prefix}${app.label}: All-files access requested • state unavailable"
            }
            val stateDesc = if (confirmed) {
                "All-files access (MANAGE_EXTERNAL_STORAGE) is allowed at runtime"
            } else {
                "All-files access (MANAGE_EXTERNAL_STORAGE) is declared in the manifest, but runtime app-op state could not be verified because OS restricted reading app-ops"
            }
            findings.add(
                FindingItem(
                    id = "${scanId}_${app.packageName}_$RULE_MEDIUM_ALL_FILES",
                    scanId = scanId,
                    target = app.label,
                    packageName = app.packageName,
                    ruleId = RULE_MEDIUM_ALL_FILES,
                    severity = Severity.MEDIUM,
                    confidence = confidence,
                    title = title,
                    evidence = "${systemNote}$stateDesc.$trustNote",
                    fixAction = FIX_ALL_FILES_PERMISSION,
                    hasFixAction = true,
                    canTrust = true,
                    status = FindingStatus.OPEN,
                    observedAtMs = observedAtMs,
                    manualFixSteps = manualFixStepsForAppRule(RULE_MEDIUM_ALL_FILES, app.label)
                )
            )
        }

        if (app.hasBackgroundLocation) {
            findings.add(
                FindingItem(
                    id = "${scanId}_${app.packageName}_$RULE_MEDIUM_BACKGROUND_LOCATION",
                    scanId = scanId,
                    target = app.label,
                    packageName = app.packageName,
                    ruleId = RULE_MEDIUM_BACKGROUND_LOCATION,
                    severity = Severity.MEDIUM,
                    confidence = Confidence.CONFIRMED,
                    title = "${prefix}${app.label} can access location in the background",
                    evidence = "${systemNote}ACCESS_BACKGROUND_LOCATION was granted at this audit. Actual location use was not observed.$trustNote",
                    fixAction = FIX_APP_DETAILS,
                    hasFixAction = true,
                    canTrust = true,
                    status = FindingStatus.OPEN,
                    observedAtMs = observedAtMs,
                    manualFixSteps = manualFixStepsForAppRule(RULE_MEDIUM_BACKGROUND_LOCATION, app.label)
                )
            )
        }

        if (app.hasSmsAccess) {
            findings.add(
                FindingItem(
                    id = "${scanId}_${app.packageName}_$RULE_MEDIUM_SMS_ACCESS",
                    scanId = scanId,
                    target = app.label,
                    packageName = app.packageName,
                    ruleId = RULE_MEDIUM_SMS_ACCESS,
                    severity = Severity.MEDIUM,
                    confidence = Confidence.CONFIRMED,
                    title = "${prefix}${app.label} has SMS access",
                    evidence = "${systemNote}An SMS permission was granted at this audit. Message access or use was not observed.$trustNote",
                    fixAction = FIX_APP_DETAILS,
                    hasFixAction = true,
                    canTrust = true,
                    status = FindingStatus.OPEN,
                    observedAtMs = observedAtMs,
                    manualFixSteps = manualFixStepsForAppRule(RULE_MEDIUM_SMS_ACCESS, app.label)
                )
            )
        }

        if (previousApp != null) {
            val prevSigners = normalizeSigners(previousApp.signerHashes, previousApp.certificateHash)
            val currSigners = normalizeSigners(app.signerHashes, app.certificateHash)
            if (prevSigners.isNotEmpty() && currSigners.isNotEmpty() && prevSigners != currSigners) {
                val isLinkedRotation = app.hasPastSigningCertificates &&
                    prevSigners.all { it in app.signingHistoryHashes }
                val severity = if (app.isSystem || isLinkedRotation) Severity.MEDIUM else Severity.HIGH
                val title = if (isLinkedRotation) {
                    "${prefix}${app.label} rotated its signing certificate"
                } else {
                    "${prefix}${app.label} signing certificate changed"
                }
                val historyNote = if (isLinkedRotation) {
                    "Previous signer appears in SigningInfo certificate rotation history. Verify this update."
                } else {
                    "Previous signer is not linked in SigningInfo rotation history."
                }
                findings.add(
                    FindingItem(
                        id = "${scanId}_${app.packageName}_$RULE_SIGNER_CHANGED",
                        scanId = scanId,
                        target = app.label,
                        packageName = app.packageName,
                        ruleId = RULE_SIGNER_CHANGED,
                        severity = severity,
                        confidence = Confidence.CONFIRMED,
                        title = title,
                        evidence = "${systemNote}Signer set changed since the previous audit (${prevSigners.joinToString(", ")} -> ${currSigners.joinToString(", ")}). $historyNote$trustNote",
                        fixAction = FIX_APP_DETAILS,
                        hasFixAction = true,
                        canTrust = true,
                        status = FindingStatus.OPEN,
                        observedAtMs = observedAtMs,
                        manualFixSteps = manualFixStepsForAppRule(RULE_SIGNER_CHANGED, app.label)
                    )
                )
            }
        }

        val newlyGained = detectNewlyGainedAccesses(previousApp, app)
        if (newlyGained.isNotEmpty()) {
            findings.add(
                FindingItem(
                    id = "${scanId}_${app.packageName}_$RULE_AL3_ACCESS_GAINED",
                    scanId = scanId,
                    target = app.label,
                    packageName = app.packageName,
                    ruleId = RULE_AL3_ACCESS_GAINED,
                    severity = if (app.isSystem) Severity.MEDIUM else Severity.HIGH,
                    confidence = Confidence.CONFIRMED,
                    title = "${prefix}${app.label} newly gained powerful access",
                    evidence = "${systemNote}Since the last audit, ${app.packageName} gained: ${newlyGained.joinToString(", ")}.$trustNote",
                    fixAction = FIX_APP_DETAILS,
                    hasFixAction = true,
                    canTrust = true,
                    status = FindingStatus.OPEN,
                    observedAtMs = observedAtMs,
                    manualFixSteps = manualFixStepsForAppRule(RULE_AL3_ACCESS_GAINED, app.label)
                )
            )
        }

        if (!app.isSystem && !app.isKnownStore && app.installSource.isNullOrBlank() &&
            !app.installSourceUnavailable && !app.hasLauncher && findings.isEmpty()
        ) {
            findings.add(
                FindingItem(
                    id = "${scanId}_${app.packageName}_$RULE_LOW_UNKNOWN_INSTALLER_NO_LAUNCHER",
                    scanId = scanId,
                    target = app.label,
                    packageName = app.packageName,
                    ruleId = RULE_LOW_UNKNOWN_INSTALLER_NO_LAUNCHER,
                    severity = Severity.LOW,
                    confidence = Confidence.CONFIRMED,
                    title = "${app.label}: Unknown installer and missing launcher only",
                    evidence = "No installer package was recorded and no launcher activity was found for ${app.packageName}. This is informational only and does not indicate malware or misuse.$trustNote",
                    fixAction = FIX_APP_DETAILS,
                    hasFixAction = true,
                    canTrust = true,
                    status = FindingStatus.OPEN,
                    observedAtMs = observedAtMs,
                    manualFixSteps = manualFixStepsForAppRule(RULE_LOW_UNKNOWN_INSTALLER_NO_LAUNCHER, app.label)
                )
            )
        }

        return AppEvaluationResult(
            findings = findings,
            isEffectivelyTrusted = isEffectivelyTrusted,
            trustInvalidated = trustInvalidated,
            newlyGainedAccesses = newlyGained
        )
    }

    fun evaluateDeviceSettings(
        scanId: String,
        settings: DeviceSettingsSignals,
        observedAtMs: Long = System.currentTimeMillis()
    ): List<FindingItem> {
        val findings = mutableListOf<FindingItem>()

        if (settings.noScreenLock) {
            findings.add(
                FindingItem(
                    id = "${scanId}_device_$RULE_LOW_NO_SCREEN_LOCK",
                    scanId = scanId,
                    target = "Device Settings",
                    packageName = null,
                    ruleId = RULE_LOW_NO_SCREEN_LOCK,
                    severity = Severity.LOW,
                    confidence = Confidence.CONFIRMED,
                    title = "No secure screen lock configured",
                    evidence = "KeyguardManager reports the device has no PIN, pattern, password, or biometric lock.",
                    fixAction = FIX_SECURITY_SETTINGS,
                    hasFixAction = true,
                    canTrust = false,
                    status = FindingStatus.OPEN,
                    observedAtMs = observedAtMs,
                    manualFixSteps = "Open Android Settings > Security & privacy > Device unlock > Screen lock, and set a PIN, pattern, or password."
                )
            )
        }

        if (settings.developerOptionsEnabled) {
            findings.add(
                FindingItem(
                    id = "${scanId}_device_$RULE_LOW_DEVELOPER_OPTIONS",
                    scanId = scanId,
                    target = "Device Settings",
                    packageName = null,
                    ruleId = RULE_LOW_DEVELOPER_OPTIONS,
                    severity = Severity.LOW,
                    confidence = Confidence.CONFIRMED,
                    title = "Developer options enabled",
                    evidence = "Settings.Global.DEVELOPMENT_SETTINGS_ENABLED is active.",
                    fixAction = FIX_DEVELOPMENT_SETTINGS,
                    hasFixAction = true,
                    canTrust = false,
                    status = FindingStatus.OPEN,
                    observedAtMs = observedAtMs,
                    manualFixSteps = "Open Android Settings > System > Developer options and turn off 'Use developer options'."
                )
            )
        }

        if (settings.usbDebuggingEnabled) {
            findings.add(
                FindingItem(
                    id = "${scanId}_device_$RULE_LOW_USB_DEBUGGING",
                    scanId = scanId,
                    target = "Device Settings",
                    packageName = null,
                    ruleId = RULE_LOW_USB_DEBUGGING,
                    severity = Severity.LOW,
                    confidence = Confidence.CONFIRMED,
                    title = "USB debugging (ADB) enabled",
                    evidence = "Settings.Global.ADB_ENABLED is active, allowing ADB access over USB.",
                    fixAction = FIX_DEVELOPMENT_SETTINGS,
                    hasFixAction = true,
                    canTrust = false,
                    status = FindingStatus.OPEN,
                    observedAtMs = observedAtMs,
                    manualFixSteps = "Open Android Settings > System > Developer options and turn off 'USB debugging'."
                )
            )
        }

        val patchDays = settings.oldSecurityPatchDays
        if (patchDays != null && patchDays > 90) {
            findings.add(
                FindingItem(
                    id = "${scanId}_device_$RULE_LOW_OLD_SECURITY_PATCH",
                    scanId = scanId,
                    target = "Device Settings",
                    packageName = null,
                    ruleId = RULE_LOW_OLD_SECURITY_PATCH,
                    severity = Severity.LOW,
                    confidence = Confidence.CONFIRMED,
                    title = "Android security patch is over 90 days old",
                    evidence = "Current security patch level is $patchDays days old (threshold: 90 days).",
                    fixAction = FIX_SECURITY_SETTINGS,
                    hasFixAction = true,
                    canTrust = false,
                    status = FindingStatus.OPEN,
                    observedAtMs = observedAtMs,
                    manualFixSteps = "Open Android Settings > System > Software update and check for available Android security updates."
                )
            )
        }

        return findings
    }
}

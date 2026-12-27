package com.koushik4475.we_secure

/**
 * Pure Kotlin risk evaluation engine (no Android Context dependency) for unit-testable
 * security auditing rules.
 */
object RiskRules {
    const val VERSION = 1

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
    const val RULE_AL3_ACCESS_GAINED = "AL3_NEW_POWERFUL_ACCESS"
    const val RULE_LOW_NO_SCREEN_LOCK = "LOW_NO_SCREEN_LOCK"
    const val RULE_LOW_DEVELOPER_OPTIONS = "LOW_DEVELOPER_OPTIONS"
    const val RULE_LOW_USB_DEBUGGING = "LOW_USB_DEBUGGING"
    const val RULE_LOW_OLD_SECURITY_PATCH = "LOW_OLD_SECURITY_PATCH"

    data class AppSignals(
        val packageName: String,
        val label: String,
        val certificateHash: String,
        val installSource: String? = null,
        val isKnownStore: Boolean,
        val isSystem: Boolean = false,
        val hasLauncher: Boolean = true,
        val hasAccessibility: Boolean = false,
        val hasNotificationAccess: Boolean = false,
        val isDeviceAdmin: Boolean = false,
        val hasOverlay: Boolean = false,
        val overlayRuntimeConfirmed: Boolean = true,
        val hasAllFiles: Boolean = false,
        val allFilesRuntimeConfirmed: Boolean = true,
        val hasCamera: Boolean = false,
        val hasMic: Boolean = false,
        val hasLocation: Boolean = false,
        val hasBackgroundLocation: Boolean = false,
        val hasMediaAccess: Boolean = false,
        val hasSmsAccess: Boolean = false,
        /**
         * True when accessibility/admin is actively enabled on the device (yields CONFIRMED).
         * False if only declared/inferred without active state (yields LIKELY).
         */
        val privilegedStateConfirmed: Boolean = true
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
        val gained = mutableListOf<String>()
        if (!previous.hasAccessibility && current.hasAccessibility) gained.add("Accessibility Service")
        if (!previous.hasNotificationAccess && current.hasNotificationAccess) gained.add("Notification Access")
        if (!previous.isDeviceAdmin && current.isDeviceAdmin) gained.add("Device Admin")
        if (!previous.hasOverlay && current.hasOverlay) gained.add("Display Over Other Apps")
        if (!previous.hasAllFiles && current.hasAllFiles) gained.add("All-Files Access")
        if (!previous.hasSmsAccess && current.hasSmsAccess) gained.add("SMS Access")
        if (!previous.hasBackgroundLocation && current.hasBackgroundLocation) gained.add("Background Location")
        return gained
    }

    fun isTrustInvalidated(app: AppSignals, trustedApp: TrustedApp?): Boolean {
        if (trustedApp == null) return false
        if (trustedApp.certificateHash != app.certificateHash) return true
        val currentPerms = powerfulPermissionSignature(app)
        val trustedPerms = trustedApp.permissions.sorted()
        return currentPerms != trustedPerms
    }

    fun evaluateApp(
        scanId: String,
        app: AppSignals,
        trustedApp: TrustedApp? = null,
        previousApp: AuditedApp? = null
    ): AppEvaluationResult {
        val trustInvalidated = isTrustInvalidated(app, trustedApp)
        val isEffectivelyTrusted = trustedApp != null && !trustInvalidated

        if (isEffectivelyTrusted) {
            return AppEvaluationResult(
                findings = emptyList(),
                isEffectivelyTrusted = true,
                trustInvalidated = false,
                newlyGainedAccesses = emptyList()
            )
        }

        val findings = mutableListOf<FindingItem>()
        val unknownSource = !app.isKnownStore
        val trustNote = if (trustInvalidated) {
            " Trust was invalidated because the app certificate or powerful permission set changed."
        } else {
            ""
        }
        val sourceLabel = app.installSource ?: "unknown/sideloaded source"
        val prefix = if (app.isSystem) "[System App] " else ""
        val systemNote = if (app.isSystem) "Preinstalled system app. " else ""

        var accessibilityFlaggedHigh = false
        var deviceAdminFlaggedHigh = false

        // High rules apply only to non-system apps (never rank preinstalled system apps High solely for system permissions)
        if (!app.isSystem) {
            // High Rule 1: Unknown install source AND (accessibility enabled OR device admin active)
            if (unknownSource && (app.hasAccessibility || app.isDeviceAdmin)) {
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
                        title = "${app.label} has privileged control from an unknown source",
                        evidence = "Installed from $sourceLabel with ${capabilities.joinToString(" and ")} enabled.$trustNote",
                        fixAction = fixAction,
                        hasFixAction = true,
                        canTrust = true,
                        status = FindingStatus.OPEN
                    )
                )
            }

            // High Rule 2: Unknown install source AND no launcher icon AND (mic OR camera OR location)
            if (unknownSource && !app.hasLauncher && (app.hasMic || app.hasCamera || app.hasLocation)) {
                val sensors = mutableListOf<String>()
                if (app.hasMic) sensors.add("microphone")
                if (app.hasCamera) sensors.add("camera")
                if (app.hasLocation) sensors.add("location")
                findings.add(
                    FindingItem(
                        id = "${scanId}_${app.packageName}_$RULE_HIGH_HIDDEN_SENSOR",
                        scanId = scanId,
                        target = app.label,
                        packageName = app.packageName,
                        ruleId = RULE_HIGH_HIDDEN_SENSOR,
                        severity = Severity.HIGH,
                        confidence = Confidence.LIKELY,
                        title = "${app.label} is a hidden app with sensor access",
                        evidence = "Installed from $sourceLabel with no launcher icon and access to ${sensors.joinToString(", ")}.$trustNote",
                        fixAction = FIX_APP_DETAILS,
                        hasFixAction = true,
                        canTrust = true,
                        status = FindingStatus.OPEN
                    )
                )
            }
        }

        // Medium Rules: Any one powerful access on an app not effectively trusted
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
                    status = FindingStatus.OPEN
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
                    status = FindingStatus.OPEN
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
                    status = FindingStatus.OPEN
                )
            )
        }

        if (app.hasOverlay) {
            val confidence = if (app.overlayRuntimeConfirmed) Confidence.CONFIRMED else Confidence.POSSIBLE
            val stateDesc = if (app.overlayRuntimeConfirmed) {
                "Display over other apps (SYSTEM_ALERT_WINDOW) is allowed at runtime"
            } else {
                "Display over other apps (SYSTEM_ALERT_WINDOW) is declared; runtime app-op state was restricted by the OS"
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
                    title = "${prefix}${app.label} can draw over other apps",
                    evidence = "${systemNote}$stateDesc.$trustNote",
                    fixAction = FIX_OVERLAY_PERMISSION,
                    hasFixAction = true,
                    canTrust = true,
                    status = FindingStatus.OPEN
                )
            )
        }

        if (app.hasAllFiles) {
            val confidence = if (app.allFilesRuntimeConfirmed) Confidence.CONFIRMED else Confidence.POSSIBLE
            val stateDesc = if (app.allFilesRuntimeConfirmed) {
                "All-files access (MANAGE_EXTERNAL_STORAGE) is allowed at runtime"
            } else {
                "All-files access (MANAGE_EXTERNAL_STORAGE) is declared; runtime app-op state was restricted by the OS"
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
                    title = "${prefix}${app.label} has All-Files access",
                    evidence = "${systemNote}$stateDesc.$trustNote",
                    fixAction = FIX_ALL_FILES_PERMISSION,
                    hasFixAction = true,
                    canTrust = true,
                    status = FindingStatus.OPEN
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
                    confidence = Confidence.LIKELY,
                    title = "${prefix}${app.label} can access location in the background",
                    evidence = "${systemNote}App declares ACCESS_BACKGROUND_LOCATION, allowing continuous location tracking even when not in use.$trustNote",
                    fixAction = FIX_APP_DETAILS,
                    hasFixAction = true,
                    canTrust = true,
                    status = FindingStatus.OPEN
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
                    confidence = Confidence.LIKELY,
                    title = "${prefix}${app.label} has SMS access",
                    evidence = "${systemNote}App declares SMS permissions (READ_SMS / RECEIVE_SMS / MMS / WAP_PUSH), which can expose SMS messages and OTP codes (OTP theft risk).$trustNote",
                    fixAction = FIX_APP_DETAILS,
                    hasFixAction = true,
                    canTrust = true,
                    status = FindingStatus.OPEN
                )
            )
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
                    status = FindingStatus.OPEN
                )
            )
        }

        return AppEvaluationResult(
            findings = findings,
            isEffectivelyTrusted = false,
            trustInvalidated = trustInvalidated,
            newlyGainedAccesses = newlyGained
        )
    }

    fun evaluateDeviceSettings(
        scanId: String,
        settings: DeviceSettingsSignals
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
                    status = FindingStatus.OPEN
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
                    status = FindingStatus.OPEN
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
                    status = FindingStatus.OPEN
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
                    status = FindingStatus.OPEN
                )
            )
        }

        return findings
    }
}

package com.koushik4475.we_secure

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

class DeviceAuditScanner(
    private val context: Context,
    private val db: WeSecureDatabase
) {
    companion object {
        val KNOWN_STORES = setOf(
            "com.android.vending",
            "com.amazon.venezia",
            "com.sec.android.app.samsungapps",
            "com.xiaomi.mipicks",
            "com.heytap.market",
            "com.oppo.market",
            "com.vivo.appstore"
        )

        const val SKIP_APP_OPS_RESTRICTED =
            "Overlay & all-files runtime state (OS restricted reading other apps' app-ops)"
        const val SKIP_QUERY_ALL_PACKAGES =
            "Full package inventory (QUERY_ALL_PACKAGES permission denied; some installed apps may not be visible)"
        const val SKIP_INSTALL_SOURCE_UNAVAILABLE =
            "Install source lookup unavailable for one or more packages (OS/provider error)"
        const val SKIP_PHASE3_APK_HASH =
            "Installed APK files were not checked against malware indicators"
        const val SKIP_PHASE3_USER_FILES =
            "Personal files were not scanned"

        internal fun <T> runCheckOrSkip(
            checkName: String,
            skippedChecks: MutableSet<String>,
            fallback: T,
            block: () -> T?
        ): T {
            return try {
                val result = block()
                if (result == null) {
                    skippedChecks.add("$checkName (unavailable / returned null)")
                    fallback
                } else {
                    result
                }
            } catch (_: Exception) {
                skippedChecks.add("$checkName (provider error)")
                fallback
            }
        }
    }

    fun runScan(
        scanId: String,
        type: ScanType,
        cancelRequested: AtomicBoolean,
        onProgress: (ScanProgressEvent) -> Unit
    ): ScanSummary {
        val startedAt = System.currentTimeMillis()
        val skippedChecks = LinkedHashSet<String>()
        skippedChecks.add(SKIP_PHASE3_APK_HASH)
        skippedChecks.add(SKIP_PHASE3_USER_FILES)

        val initialSummary = ScanSummary(
            id = scanId,
            type = type,
            startedAtMs = startedAt,
            finishedAtMs = null,
            status = "running",
            skippedChecks = skippedChecks.toList(),
            criticalCount = 0,
            highCount = 0,
            mediumCount = 0,
            lowCount = 0
        )
        db.upsertScan(initialSummary)

        onProgress(
            ScanProgressEvent(
                scanId = scanId,
                step = "QS-1",
                progress = 0.05,
                currentLabel = "Enumerating installed packages...",
                done = false,
                error = null,
                processedCount = 0L,
                totalCount = 0L
            )
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            context.checkSelfPermission(android.Manifest.permission.QUERY_ALL_PACKAGES) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            skippedChecks.add(SKIP_QUERY_ALL_PACKAGES)
        }

        val pm = context.packageManager
        val flags = PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES
        val allPackages: List<PackageInfo> = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(flags)
            }
        } catch (e: Exception) {
            val failed = initialSummary.copy(
                finishedAtMs = System.currentTimeMillis(),
                status = "failed",
                skippedChecks = skippedChecks.toList()
            )
            db.upsertScan(failed)
            onProgress(
                ScanProgressEvent(
                    scanId = scanId,
                    step = "ERROR",
                    progress = 1.0,
                    currentLabel = "Failed to enumerate packages",
                    done = true,
                    error = "Package enumeration failed",
                    processedCount = 0L,
                    totalCount = 0L
                )
            )
            return failed
        }

        if (cancelRequested.get()) {
            return finishCancelled(initialSummary, skippedChecks, onProgress)
        }

        // QS-2: Privileged runtime capabilities
        onProgress(
            ScanProgressEvent(
                scanId = scanId,
                step = "QS-2",
                progress = 0.15,
                currentLabel = "Checking accessibility, notification listeners, and device admins...",
                done = false,
                error = null,
                processedCount = 0L,
                totalCount = 0L
            )
        )
        val accessibilityPackages = getEnabledAccessibilityPackages(skippedChecks)
        val notificationPackages = getEnabledNotificationListenerPackages(skippedChecks)
        val deviceAdminPackages = getActiveDeviceAdminPackages(skippedChecks)
        val accessibilitySkipped = skippedChecks.any { it.startsWith("Accessibility services check") }
        val notificationSkipped = skippedChecks.any { it.startsWith("Notification listener check") }
        val deviceAdminSkipped = skippedChecks.any { it.startsWith("Device admin check") }
        val privilegedStateConfirmed = !accessibilitySkipped && !notificationSkipped && !deviceAdminSkipped

        val trustedMap = db.getTrustedAppsMap()
        val previousAppsMap = db.getAppsMap()

        val packagesToAudit = allPackages.filter { pkg ->
            val appInfo = pkg.applicationInfo ?: return@filter false
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            type == ScanType.COMPLETE || !isSystem || pkg.packageName in accessibilityPackages ||
                pkg.packageName in notificationPackages || pkg.packageName in deviceAdminPackages
        }

        val auditedApps = mutableListOf<AuditedApp>()
        val allFindings = mutableListOf<FindingItem>()
        val invalidatedPackages = mutableSetOf<String>()
        val totalCountLong = packagesToAudit.size.toLong()
        val total = packagesToAudit.size.coerceAtLeast(1)
        val appOpsManager = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager

        for ((index, pkg) in packagesToAudit.withIndex()) {
            if (cancelRequested.get()) {
                return finishCancelled(
                    initialSummary,
                    skippedChecks,
                    onProgress,
                    processedCount = index.toLong(),
                    totalCount = totalCountLong
                )
            }

            val appInfo = pkg.applicationInfo ?: continue
            val packageName = pkg.packageName
            val label = try {
                pm.getApplicationLabel(appInfo).toString().ifBlank { packageName }
            } catch (_: Exception) {
                packageName
            }

            if (index % 5 == 0 || index == packagesToAudit.lastIndex) {
                val fraction = 0.20 + (0.65 * (index + 1).toDouble() / total.toDouble())
                onProgress(
                    ScanProgressEvent(
                        scanId = scanId,
                        step = "QS-3",
                        progress = fraction,
                        currentLabel = "Auditing $label",
                        done = false,
                        error = null,
                        processedCount = (index + 1).toLong(),
                        totalCount = totalCountLong
                    )
                )
            }

            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val signerInfo = computeSignerInfo(pkg)
            val certHash = signerInfo.certificateHash
            val versionCode = pkg.longVersionCode
            val versionName = pkg.versionName ?: ""

            // QS-4: Install source
            val installSourceResult = lookupInstallSource(pm, packageName, skippedChecks)
            val installSource = installSourceResult.installSource
            val isKnownStore = installSource != null && KNOWN_STORES.contains(installSource)

            val hasLauncher = pm.getLaunchIntentForPackage(packageName) != null
            val evidence = PermissionEvidenceCollector.collect(
                pkg.requestedPermissions, pkg.requestedPermissionsFlags,
                Build.VERSION.SDK_INT, appInfo.targetSdkVersion
            ).toMutableMap()
            val requestedPerms = pkg.requestedPermissions?.toSet() ?: emptySet()
            val hasCamera = PermissionEvidenceCollector.isGranted(evidence, "CAMERA")
            val hasMic = PermissionEvidenceCollector.isGranted(evidence, "RECORD_AUDIO")
            val hasLocation = PermissionEvidenceCollector.isGranted(evidence, "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION")
            val hasBackgroundLocation = PermissionEvidenceCollector.isGranted(evidence, "ACCESS_BACKGROUND_LOCATION")
            val hasMediaAccess = PermissionEvidenceCollector.isGranted(
                evidence, "READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO", "READ_MEDIA_AUDIO",
                "READ_MEDIA_VISUAL_USER_SELECTED", "READ_EXTERNAL_STORAGE"
            )
            val hasSmsAccess = PermissionEvidenceCollector.isGranted(
                evidence, "READ_SMS", "RECEIVE_SMS", "RECEIVE_MMS", "RECEIVE_WAP_PUSH"
            )

            val hasAccessibility = accessibilityPackages.contains(packageName)
            val hasNotificationAccess = notificationPackages.contains(packageName)
            val isDeviceAdmin = deviceAdminPackages.contains(packageName)

            // QS-3: Overlay & All-Files app-op spike
            val declaredOverlay = requestedPerms.contains(android.Manifest.permission.SYSTEM_ALERT_WINDOW)
            val declaredAllFiles = requestedPerms.contains("android.permission.MANAGE_EXTERNAL_STORAGE")

            var hasOverlay = false
            var overlayConfirmed = true
            var overlayDeclaredUnconfirmed = false
            if (declaredOverlay) {
                val opState = checkAppOpState(
                    appOpsManager,
                    AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW,
                    appInfo.uid,
                    packageName
                )
                when (opState) {
                    AppOpCheckResult.ALLOWED -> {
                        hasOverlay = true
                        overlayConfirmed = true
                    }
                    AppOpCheckResult.DENIED -> {
                        hasOverlay = false
                        overlayConfirmed = true
                    }
                    AppOpCheckResult.RESTRICTED -> {
                        hasOverlay = false
                        overlayConfirmed = false
                        overlayDeclaredUnconfirmed = true
                        skippedChecks.add(SKIP_APP_OPS_RESTRICTED)
                    }
                }
            }

            var hasAllFiles = false
            var allFilesConfirmed = true
            var allFilesDeclaredUnconfirmed = false
            if (declaredAllFiles) {
                val opState = checkAppOpState(
                    appOpsManager,
                    "android:manage_external_storage",
                    appInfo.uid,
                    packageName
                )
                when (opState) {
                    AppOpCheckResult.ALLOWED -> {
                        hasAllFiles = true
                        allFilesConfirmed = true
                    }
                    AppOpCheckResult.DENIED -> {
                        hasAllFiles = false
                        allFilesConfirmed = true
                    }
                    AppOpCheckResult.RESTRICTED -> {
                        hasAllFiles = false
                        allFilesConfirmed = false
                        allFilesDeclaredUnconfirmed = true
                        skippedChecks.add(SKIP_APP_OPS_RESTRICTED)
                    }
                }
            }

            evidence["ACCESSIBILITY"] = if (accessibilitySkipped) "unknown" else if (hasAccessibility) "enabled" else "disabled"
            evidence["NOTIFICATION_ACCESS"] = if (notificationSkipped) "unknown" else if (hasNotificationAccess) "enabled" else "disabled"
            evidence["DEVICE_ADMIN"] = if (deviceAdminSkipped) "unknown" else if (isDeviceAdmin) "enabled" else "disabled"
            if (declaredOverlay) evidence["SYSTEM_ALERT_WINDOW"] = if (!overlayConfirmed) "unknown" else if (hasOverlay) "enabled" else "disabled"
            if (declaredAllFiles) evidence["MANAGE_EXTERNAL_STORAGE"] = if (!allFilesConfirmed) "unknown" else if (hasAllFiles) "enabled" else "disabled"
            evidence["INSTALL_SOURCE_STATUS"] = when {
                installSourceResult.unavailable -> "unavailable"
                installSource != null -> "available"
                else -> "unknown"
            }
            if (signerInfo.hasPastSigningCertificates) evidence["SIGNER_HAS_PAST_CERTS"] = "true"
            if (signerInfo.hasMultipleSigners) evidence["SIGNER_HAS_MULTIPLE"] = "true"

            val observedAtMs = System.currentTimeMillis()
            val signals = RiskRules.AppSignals(
                packageName = packageName,
                label = label,
                certificateHash = certHash,
                installSource = installSource,
                installSourceUnavailable = installSourceResult.unavailable,
                isKnownStore = isKnownStore,
                isSystem = isSystem,
                hasLauncher = hasLauncher,
                hasAccessibility = hasAccessibility,
                hasNotificationAccess = hasNotificationAccess,
                isDeviceAdmin = isDeviceAdmin,
                hasOverlay = hasOverlay,
                overlayRuntimeConfirmed = overlayConfirmed,
                overlayDeclaredUnconfirmed = overlayDeclaredUnconfirmed,
                hasAllFiles = hasAllFiles,
                allFilesRuntimeConfirmed = allFilesConfirmed,
                allFilesDeclaredUnconfirmed = allFilesDeclaredUnconfirmed,
                hasCamera = hasCamera,
                hasMic = hasMic,
                hasLocation = hasLocation,
                hasBackgroundLocation = hasBackgroundLocation,
                hasMediaAccess = hasMediaAccess,
                hasSmsAccess = hasSmsAccess,
                evidence = evidence,
                firstInstalledAtMs = pkg.firstInstallTime,
                privilegedStateConfirmed = privilegedStateConfirmed,
                signerHashes = signerInfo.signerHashes,
                signingHistoryHashes = signerInfo.historyHashes,
                hasPastSigningCertificates = signerInfo.hasPastSigningCertificates,
                hasMultipleSigners = signerInfo.hasMultipleSigners
            )

            val trustedRecord = trustedMap[packageName]
            val previousRecord = previousAppsMap[packageName]
            val eval = RiskRules.evaluateApp(scanId, signals, trustedRecord, previousRecord, observedAtMs)
            if (eval.trustInvalidated && trustedRecord != null) invalidatedPackages.add(packageName)
            allFindings.addAll(eval.findings)

            auditedApps.add(
                AuditedApp(
                    packageName = packageName,
                    label = label,
                    certificateHash = certHash,
                    versionCode = versionCode,
                    versionName = versionName,
                    installSource = installSource,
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
                    firstInstalledAtMs = pkg.firstInstallTime,
                    signerHashes = signerInfo.signerHashes,
                    isTrusted = eval.isEffectivelyTrusted,
                    updatedAtMs = observedAtMs
                )
            )
        }

        if (cancelRequested.get()) {
            return finishCancelled(
                initialSummary,
                skippedChecks,
                onProgress,
                processedCount = totalCountLong,
                totalCount = totalCountLong
            )
        }

        // QS-5: Device settings audit
        onProgress(
            ScanProgressEvent(
                scanId = scanId,
                step = "QS-5",
                progress = 0.90,
                currentLabel = "Checking device security settings...",
                done = false,
                error = null,
                processedCount = totalCountLong,
                totalCount = totalCountLong
            )
        )
        val deviceSignals = readDeviceSettingsSignals(skippedChecks)
        val finishedAt = System.currentTimeMillis()
        allFindings.addAll(RiskRules.evaluateDeviceSettings(scanId, deviceSignals, finishedAt))

        val criticalCount = allFindings.count { it.severity == Severity.CRITICAL && it.status == FindingStatus.OPEN }.toLong()
        val highCount = allFindings.count { it.severity == Severity.HIGH && it.status == FindingStatus.OPEN }.toLong()
        val mediumCount = allFindings.count { it.severity == Severity.MEDIUM && it.status == FindingStatus.OPEN }.toLong()
        val lowCount = allFindings.count { it.severity == Severity.LOW && it.status == FindingStatus.OPEN }.toLong()

        val finalSummary = ScanSummary(
            id = scanId,
            type = type,
            startedAtMs = startedAt,
            finishedAtMs = finishedAt,
            status = "completed",
            skippedChecks = skippedChecks.toList(),
            criticalCount = criticalCount,
            highCount = highCount,
            mediumCount = mediumCount,
            lowCount = lowCount
        )

        if (cancelRequested.get()) {
            return finishCancelled(
                initialSummary,
                skippedChecks,
                onProgress,
                processedCount = totalCountLong,
                totalCount = totalCountLong
            )
        }
        db.commitScan(finalSummary, auditedApps, allFindings, invalidatedPackages)

        onProgress(
            ScanProgressEvent(
                scanId = scanId,
                step = "DONE",
                progress = 1.0,
                currentLabel = "Scan complete",
                done = true,
                error = null,
                processedCount = totalCountLong,
                totalCount = totalCountLong
            )
        )

        return finalSummary
    }

    fun recheckFinding(findingId: String): RecheckResult {
        val finding = db.getFindingById(findingId)
            ?: return RecheckResult(
                findingId = findingId,
                state = "unable_to_verify",
                message = "Finding was not found.",
                updatedFinding = null
            )

        val pkgName = finding.packageName
        if (pkgName == null) {
            return recheckDeviceSettingFinding(finding)
        }

        val pm = context.packageManager
        val flags = PackageManager.GET_PERMISSIONS or PackageManager.GET_SIGNING_CERTIFICATES
        val pkgInfo = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(pkgName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkgName, flags)
            }
        } catch (_: PackageManager.NameNotFoundException) {
            db.markFindingResolved(finding.id)
            val resolved = finding.copy(status = FindingStatus.RESOLVED)
            return RecheckResult(
                findingId = findingId,
                state = "app_removed",
                message = "${finding.target} is no longer installed.",
                updatedFinding = resolved
            )
        } catch (e: Exception) {
            return RecheckResult(
                findingId = findingId,
                state = "unable_to_verify",
                message = "Could not inspect ${finding.target}: ${e.message ?: "package query failed"}.",
                updatedFinding = finding
            )
        }

        val appInfo = pkgInfo.applicationInfo
            ?: return RecheckResult(
                findingId = findingId,
                state = "unable_to_verify",
                message = "Application metadata is unavailable for ${finding.target}.",
                updatedFinding = finding
            )

        val skipped = LinkedHashSet<String>()
        val appOpsManager = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
        val evidence = PermissionEvidenceCollector.collect(
            pkgInfo.requestedPermissions,
            pkgInfo.requestedPermissionsFlags,
            Build.VERSION.SDK_INT,
            appInfo.targetSdkVersion
        )
        val requestedPerms = pkgInfo.requestedPermissions?.toSet() ?: emptySet()

        fun resolve(): RecheckResult {
            db.markFindingResolved(finding.id)
            val resolved = finding.copy(status = FindingStatus.RESOLVED)
            return RecheckResult(
                findingId = findingId,
                state = "resolved",
                message = "${finding.target}: access is no longer active.",
                updatedFinding = resolved
            )
        }

        fun stillEnabled(detail: String): RecheckResult = RecheckResult(
            findingId = findingId,
            state = "still_enabled",
            message = detail,
            updatedFinding = finding
        )

        fun unableToVerify(reason: String): RecheckResult = RecheckResult(
            findingId = findingId,
            state = "unable_to_verify",
            message = reason,
            updatedFinding = finding
        )

        return when (finding.ruleId) {
            RiskRules.RULE_MEDIUM_ACCESSIBILITY -> {
                val active = getEnabledAccessibilityPackages(skipped)
                when {
                    skipped.isNotEmpty() -> unableToVerify("Accessibility status could not be checked.")
                    pkgName in active -> stillEnabled("Accessibility Service is still enabled for ${finding.target}.")
                    else -> resolve()
                }
            }
            RiskRules.RULE_MEDIUM_NOTIFICATION -> {
                val active = getEnabledNotificationListenerPackages(skipped)
                when {
                    skipped.isNotEmpty() -> unableToVerify("Notification listener status could not be checked.")
                    pkgName in active -> stillEnabled("Notification access is still enabled for ${finding.target}.")
                    else -> resolve()
                }
            }
            RiskRules.RULE_MEDIUM_DEVICE_ADMIN -> {
                val active = getActiveDeviceAdminPackages(skipped)
                when {
                    skipped.isNotEmpty() -> unableToVerify("Device admin status could not be checked.")
                    pkgName in active -> stillEnabled("${finding.target} is still an active Device Admin.")
                    else -> resolve()
                }
            }
            RiskRules.RULE_HIGH_UNKNOWN_PRIVILEGED -> {
                val a11y = getEnabledAccessibilityPackages(skipped)
                val admin = getActiveDeviceAdminPackages(skipped)
                when {
                    skipped.isNotEmpty() -> unableToVerify("Privileged access status could not be fully verified.")
                    pkgName in a11y || pkgName in admin ->
                        stillEnabled("Privileged access is still active for ${finding.target}.")
                    else -> resolve()
                }
            }
            RiskRules.RULE_MEDIUM_OVERLAY -> {
                if (android.Manifest.permission.SYSTEM_ALERT_WINDOW !in requestedPerms) {
                    resolve()
                } else {
                    when (checkAppOpState(appOpsManager, AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, appInfo.uid, pkgName)) {
                        AppOpCheckResult.ALLOWED -> stillEnabled("Display over other apps is still allowed for ${finding.target}.")
                        AppOpCheckResult.DENIED -> resolve()
                        AppOpCheckResult.RESTRICTED -> unableToVerify("OS restricted checking overlay state for ${finding.target}.")
                    }
                }
            }
            RiskRules.RULE_MEDIUM_ALL_FILES -> {
                if ("android.permission.MANAGE_EXTERNAL_STORAGE" !in requestedPerms) {
                    resolve()
                } else {
                    when (checkAppOpState(appOpsManager, "android:manage_external_storage", appInfo.uid, pkgName)) {
                        AppOpCheckResult.ALLOWED -> stillEnabled("All-files access is still allowed for ${finding.target}.")
                        AppOpCheckResult.DENIED -> resolve()
                        AppOpCheckResult.RESTRICTED -> unableToVerify("OS restricted checking all-files access for ${finding.target}.")
                    }
                }
            }
            RiskRules.RULE_MEDIUM_SENSOR_ACCESS -> {
                if ("_permissions_status" in evidence) {
                    unableToVerify("Permission flags were unavailable for ${finding.target}.")
                } else {
                    val sensorKeys = listOf("CAMERA", "RECORD_AUDIO", "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION")
                    when {
                        PermissionEvidenceCollector.isGranted(evidence, *sensorKeys.toTypedArray()) ->
                            stillEnabled("Sensor permissions are still granted to ${finding.target}.")
                        sensorKeys.any { evidence[it] == "unknown" } ->
                            unableToVerify("Sensor permission state could not be confirmed for ${finding.target}.")
                        else -> resolve()
                    }
                }
            }
            RiskRules.RULE_MEDIUM_BACKGROUND_LOCATION -> {
                when {
                    "_permissions_status" in evidence || evidence["ACCESS_BACKGROUND_LOCATION"] == "unknown" ->
                        unableToVerify("Background location state could not be confirmed for ${finding.target}.")
                    PermissionEvidenceCollector.isGranted(evidence, "ACCESS_BACKGROUND_LOCATION") ->
                        stillEnabled("Background location is still granted to ${finding.target}.")
                    else -> resolve()
                }
            }
            RiskRules.RULE_MEDIUM_SMS_ACCESS -> {
                val smsKeys = listOf("READ_SMS", "RECEIVE_SMS", "RECEIVE_MMS", "RECEIVE_WAP_PUSH")
                when {
                    "_permissions_status" in evidence ->
                        unableToVerify("SMS permission flags were unavailable for ${finding.target}.")
                    PermissionEvidenceCollector.isGranted(evidence, *smsKeys.toTypedArray()) ->
                        stillEnabled("SMS access is still granted to ${finding.target}.")
                    smsKeys.any { evidence[it] == "unknown" } ->
                        unableToVerify("SMS permission state could not be confirmed for ${finding.target}.")
                    else -> resolve()
                }
            }
            RiskRules.RULE_LOW_UNKNOWN_INSTALLER_NO_LAUNCHER -> {
                val sourceResult = lookupInstallSource(pm, pkgName, skipped)
                val hasLauncher = pm.getLaunchIntentForPackage(pkgName) != null
                when {
                    sourceResult.unavailable -> unableToVerify("Install source could not be checked for ${finding.target}.")
                    sourceResult.installSource.isNullOrBlank() && !hasLauncher ->
                        stillEnabled("${finding.target} still has an unknown installer and no launcher icon.")
                    else -> resolve()
                }
            }
            else -> unableToVerify("Run a Quick Scan to re-evaluate this historical comparison finding.")
        }
    }

    private fun recheckDeviceSettingFinding(finding: FindingItem): RecheckResult {
        val skipped = LinkedHashSet<String>()
        return when (finding.ruleId) {
            RiskRules.RULE_LOW_NO_SCREEN_LOCK -> {
                val noLock = runCheckOrSkip("Screen lock check", skipped, null as Boolean?) {
                    val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                        ?: return@runCheckOrSkip null
                    !km.isDeviceSecure
                }
                when {
                    noLock == null || skipped.isNotEmpty() -> RecheckResult(
                        findingId = finding.id,
                        state = "unable_to_verify",
                        message = "Screen lock status could not be checked.",
                        updatedFinding = finding
                    )
                    noLock -> RecheckResult(
                        findingId = finding.id,
                        state = "still_enabled",
                        message = "No secure screen lock is configured.",
                        updatedFinding = finding
                    )
                    else -> {
                        db.markFindingResolved(finding.id)
                        RecheckResult(
                            findingId = finding.id,
                            state = "resolved",
                            message = "A secure screen lock is now configured.",
                            updatedFinding = finding.copy(status = FindingStatus.RESOLVED)
                        )
                    }
                }
            }
            RiskRules.RULE_LOW_OLD_SECURITY_PATCH -> {
                val patchDays = runCheckOrSkip("Security patch level check", skipped, null) {
                    val patchStr = Build.VERSION.SECURITY_PATCH
                    if (patchStr.isNullOrBlank()) null
                    else ChronoUnit.DAYS.between(LocalDate.parse(patchStr), LocalDate.now())
                }
                when {
                    patchDays == null || skipped.isNotEmpty() -> RecheckResult(
                        findingId = finding.id,
                        state = "unable_to_verify",
                        message = "Security patch level could not be verified.",
                        updatedFinding = finding
                    )
                    patchDays > 90 -> RecheckResult(
                        findingId = finding.id,
                        state = "still_enabled",
                        message = "Security patch level is still $patchDays days old.",
                        updatedFinding = finding
                    )
                    else -> {
                        db.markFindingResolved(finding.id)
                        RecheckResult(
                            findingId = finding.id,
                            state = "resolved",
                            message = "Security patch level is within 90 days.",
                            updatedFinding = finding.copy(status = FindingStatus.RESOLVED)
                        )
                    }
                }
            }
            else -> RecheckResult(
                findingId = finding.id,
                state = "unable_to_verify",
                message = "Android restricts ordinary apps from verifying this developer setting directly.",
                updatedFinding = finding
            )
        }
    }

    fun openFix(findingId: String): Boolean {
        val finding = db.getFindingById(findingId) ?: return false
        val fixAction = finding.fixAction ?: return false
        val pkg = finding.packageName

        val intent: Intent = when (fixAction) {
            RiskRules.FIX_ACCESSIBILITY_SETTINGS -> Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            RiskRules.FIX_NOTIFICATION_LISTENER_SETTINGS -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            RiskRules.FIX_APP_DETAILS -> {
                if (pkg != null) {
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))
                } else {
                    Intent(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS)
                }
            }
            RiskRules.FIX_OVERLAY_PERMISSION -> {
                if (pkg != null) {
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.fromParts("package", pkg, null))
                } else {
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
                }
            }
            RiskRules.FIX_ALL_FILES_PERMISSION -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    if (pkg != null) {
                        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.fromParts("package", pkg, null))
                    } else {
                        Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    }
                } else if (pkg != null) {
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))
                } else {
                    Intent(Settings.ACTION_SETTINGS)
                }
            }
            RiskRules.FIX_SECURITY_SETTINGS -> Intent(Settings.ACTION_SECURITY_SETTINGS)
            RiskRules.FIX_DEVELOPMENT_SETTINGS -> Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
            else -> return false
        }

        if (intent.resolveActivity(context.packageManager) == null) {
            return false
        }

        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun finishCancelled(
        initialSummary: ScanSummary,
        skippedChecks: Set<String>,
        onProgress: (ScanProgressEvent) -> Unit,
        processedCount: Long = 0L,
        totalCount: Long = 0L
    ): ScanSummary {
        val cancelled = initialSummary.copy(
            finishedAtMs = System.currentTimeMillis(),
            status = "cancelled",
            skippedChecks = skippedChecks.toList()
        )
        db.upsertScan(cancelled)
        onProgress(
            ScanProgressEvent(
                scanId = initialSummary.id,
                step = "CANCELLED",
                progress = 1.0,
                currentLabel = "Scan cancelled",
                done = true,
                error = null,
                processedCount = processedCount,
                totalCount = totalCount
            )
        )
        return cancelled
    }

    private fun getEnabledAccessibilityPackages(skippedChecks: MutableSet<String>): Set<String> {
        return runCheckOrSkip("Accessibility services check", skippedChecks, emptySet()) {
            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
                ?: return@runCheckOrSkip null
            am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .mapNotNull { it.resolveInfo?.serviceInfo?.packageName }
                .toSet()
        }
    }

    private fun getEnabledNotificationListenerPackages(skippedChecks: MutableSet<String>): Set<String> {
        return runCheckOrSkip("Notification listener check", skippedChecks, emptySet()) {
            val raw = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: ""
            raw.split(":")
                .mapNotNull { ComponentName.unflattenFromString(it.trim())?.packageName }
                .toSet()
        }
    }

    private fun getActiveDeviceAdminPackages(skippedChecks: MutableSet<String>): Set<String> {
        return runCheckOrSkip("Device admin check", skippedChecks, emptySet()) {
            val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
                ?: return@runCheckOrSkip null
            val admins = dpm.activeAdmins ?: emptyList()
            admins.map { it.packageName }.toSet()
        }
    }

    private enum class AppOpCheckResult {
        ALLOWED,
        DENIED,
        RESTRICTED
    }

    private fun checkAppOpState(
        appOpsManager: AppOpsManager?,
        op: String,
        uid: Int,
        packageName: String
    ): AppOpCheckResult {
        if (appOpsManager == null) return AppOpCheckResult.RESTRICTED
        return try {
            val mode = appOpsManager.unsafeCheckOpNoThrow(op, uid, packageName)
            when (mode) {
                AppOpsManager.MODE_ALLOWED -> AppOpCheckResult.ALLOWED
                AppOpsManager.MODE_IGNORED, AppOpsManager.MODE_ERRORED -> AppOpCheckResult.DENIED
                else -> AppOpCheckResult.RESTRICTED
            }
        } catch (_: SecurityException) {
            AppOpCheckResult.RESTRICTED
        } catch (_: Exception) {
            AppOpCheckResult.RESTRICTED
        }
    }

    private data class InstallSourceResult(
        val installSource: String?,
        val unavailable: Boolean
    )

    private fun lookupInstallSource(
        pm: PackageManager,
        packageName: String,
        skippedChecks: MutableSet<String>
    ): InstallSourceResult {
        return try {
            val source = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(packageName).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(packageName)
            }?.takeIf { it.isNotBlank() }
            InstallSourceResult(installSource = source, unavailable = false)
        } catch (_: Exception) {
            skippedChecks.add(SKIP_INSTALL_SOURCE_UNAVAILABLE)
            InstallSourceResult(installSource = null, unavailable = true)
        }
    }

    internal fun computeSignerInfo(pkg: PackageInfo): SignerIdentity.Info {
        val signingInfo = pkg.signingInfo ?: return SignerIdentity.Info("", emptyList())
        val signers = signingInfo.apkContentsSigners?.map { it.toByteArray() } ?: emptyList()
        val history = signingInfo.signingCertificateHistory?.map { it.toByteArray() } ?: emptyList()
        if (signers.isEmpty()) return SignerIdentity.Info("", emptyList())
        return try {
            SignerIdentity.fromCertificates(
                apkContentsSigners = signers,
                signingCertificateHistory = history,
                hasPastSigningCertificates = signingInfo.hasPastSigningCertificates(),
                hasMultipleSigners = signingInfo.hasMultipleSigners()
            )
        } catch (_: Exception) {
            SignerIdentity.Info("", emptyList())
        }
    }

    internal fun computeCertificateHash(pkg: PackageInfo): String {
        return computeSignerInfo(pkg).certificateHash
    }

    private fun readDeviceSettingsSignals(skippedChecks: MutableSet<String>): RiskRules.DeviceSettingsSignals {
        val noScreenLock = runCheckOrSkip("Screen lock check", skippedChecks, false) {
            val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                ?: return@runCheckOrSkip null
            !km.isDeviceSecure
        }

        // Android returns redacted zeroes to ordinary third-party callers.
        skippedChecks.add("Developer options and USB debugging cannot be verified by this app")
        val patchDays: Long? = runCheckOrSkip("Security patch level check", skippedChecks, null) {
            val patchStr = Build.VERSION.SECURITY_PATCH
            if (patchStr.isNullOrBlank()) {
                null
            } else {
                val patchDate = LocalDate.parse(patchStr)
                ChronoUnit.DAYS.between(patchDate, LocalDate.now())
            }
        }

        return RiskRules.DeviceSettingsSignals(
            noScreenLock = noScreenLock,
            oldSecurityPatchDays = patchDays
        )
    }

    fun newScanId(): String = UUID.randomUUID().toString()
}

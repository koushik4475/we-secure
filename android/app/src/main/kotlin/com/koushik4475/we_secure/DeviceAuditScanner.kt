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
import java.security.MessageDigest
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
        const val SKIP_PHASE3_APK_HASH =
            "APK & file malware hash scan (Phase 3)"
        const val SKIP_PHASE3_USER_FILES =
            "User-accessible file scan (Phase 3)"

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
            } catch (e: Exception) {
                skippedChecks.add("$checkName failed (${e.message ?: e.javaClass.simpleName})")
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
                error = null
            )
        )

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
                status = "failed"
            )
            db.upsertScan(failed)
            onProgress(
                ScanProgressEvent(
                    scanId = scanId,
                    step = "ERROR",
                    progress = 1.0,
                    currentLabel = "Failed to enumerate packages",
                    done = true,
                    error = e.message ?: "Package enumeration failed"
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
                error = null
            )
        )
        val accessibilityPackages = getEnabledAccessibilityPackages(skippedChecks)
        val notificationPackages = getEnabledNotificationListenerPackages(skippedChecks)
        val deviceAdminPackages = getActiveDeviceAdminPackages(skippedChecks)

        val trustedMap = db.getTrustedAppsMap()
        val previousAppsMap = db.getAppsMap()

        val packagesToAudit = allPackages.filter { pkg ->
            val appInfo = pkg.applicationInfo ?: return@filter false
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            type == ScanType.COMPLETE || !isSystem
        }

        val auditedApps = mutableListOf<AuditedApp>()
        val allFindings = mutableListOf<FindingItem>()
        val total = packagesToAudit.size.coerceAtLeast(1)
        val appOpsManager = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager

        for ((index, pkg) in packagesToAudit.withIndex()) {
            if (cancelRequested.get()) {
                return finishCancelled(initialSummary, skippedChecks, onProgress)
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
                        error = null
                    )
                )
            }

            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val certHash = computeCertificateHash(pkg)
            val versionCode = pkg.longVersionCode
            val versionName = pkg.versionName ?: ""

            // QS-4: Install source
            val installSource = getInstallSource(pm, packageName)
            val isKnownStore = installSource != null && KNOWN_STORES.contains(installSource)

            val hasLauncher = pm.getLaunchIntentForPackage(packageName) != null
            val requestedPerms = pkg.requestedPermissions?.toSet() ?: emptySet()
            val hasCamera = requestedPerms.contains(android.Manifest.permission.CAMERA)
            val hasMic = requestedPerms.contains(android.Manifest.permission.RECORD_AUDIO)
            val hasLocation = requestedPerms.contains(android.Manifest.permission.ACCESS_FINE_LOCATION) ||
                requestedPerms.contains(android.Manifest.permission.ACCESS_COARSE_LOCATION)
            val hasBackgroundLocation = requestedPerms.contains("android.permission.ACCESS_BACKGROUND_LOCATION")
            val hasMediaAccess = requestedPerms.contains("android.permission.READ_MEDIA_IMAGES") ||
                requestedPerms.contains("android.permission.READ_MEDIA_VIDEO") ||
                requestedPerms.contains("android.permission.READ_MEDIA_AUDIO") ||
                requestedPerms.contains(android.Manifest.permission.READ_EXTERNAL_STORAGE) ||
                requestedPerms.contains(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
            val hasSmsAccess = requestedPerms.contains(android.Manifest.permission.READ_SMS) ||
                requestedPerms.contains(android.Manifest.permission.RECEIVE_SMS) ||
                requestedPerms.contains(android.Manifest.permission.RECEIVE_MMS) ||
                requestedPerms.contains(android.Manifest.permission.RECEIVE_WAP_PUSH)

            val hasAccessibility = accessibilityPackages.contains(packageName)
            val hasNotificationAccess = notificationPackages.contains(packageName)
            val isDeviceAdmin = deviceAdminPackages.contains(packageName)

            // QS-3: Overlay & All-Files app-op spike
            val declaredOverlay = requestedPerms.contains(android.Manifest.permission.SYSTEM_ALERT_WINDOW)
            val declaredAllFiles = requestedPerms.contains("android.permission.MANAGE_EXTERNAL_STORAGE")

            var hasOverlay = false
            var overlayConfirmed = true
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
                        hasOverlay = true
                        overlayConfirmed = false
                        skippedChecks.add(SKIP_APP_OPS_RESTRICTED)
                    }
                }
            }

            var hasAllFiles = false
            var allFilesConfirmed = true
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
                        hasAllFiles = true
                        allFilesConfirmed = false
                        skippedChecks.add(SKIP_APP_OPS_RESTRICTED)
                    }
                }
            }

            val signals = RiskRules.AppSignals(
                packageName = packageName,
                label = label,
                certificateHash = certHash,
                installSource = installSource,
                isKnownStore = isKnownStore,
                isSystem = isSystem,
                hasLauncher = hasLauncher,
                hasAccessibility = hasAccessibility,
                hasNotificationAccess = hasNotificationAccess,
                isDeviceAdmin = isDeviceAdmin,
                hasOverlay = hasOverlay,
                overlayRuntimeConfirmed = overlayConfirmed,
                hasAllFiles = hasAllFiles,
                allFilesRuntimeConfirmed = allFilesConfirmed,
                hasCamera = hasCamera,
                hasMic = hasMic,
                hasLocation = hasLocation,
                hasBackgroundLocation = hasBackgroundLocation,
                hasMediaAccess = hasMediaAccess,
                hasSmsAccess = hasSmsAccess,
                privilegedStateConfirmed = true
            )

            val trustedRecord = trustedMap[packageName]
            val previousRecord = previousAppsMap[packageName]
            val eval = RiskRules.evaluateApp(scanId, signals, trustedRecord, previousRecord)
            if (eval.trustInvalidated && trustedRecord != null) {
                db.untrustApp(packageName)
                db.logEvent(
                    "TRUST_INVALIDATED",
                    packageName,
                    "Certificate or powerful permission set changed since trust"
                )
            }
            if (eval.newlyGainedAccesses.isNotEmpty()) {
                db.logEvent(
                    "ACCESS_GAINED",
                    packageName,
                    "Newly gained powerful access: ${eval.newlyGainedAccesses.joinToString(", ")}"
                )
            }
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
                    isTrusted = eval.isEffectivelyTrusted,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
        }

        if (cancelRequested.get()) {
            return finishCancelled(initialSummary, skippedChecks, onProgress)
        }

        // QS-5: Device settings audit
        onProgress(
            ScanProgressEvent(
                scanId = scanId,
                step = "QS-5",
                progress = 0.90,
                currentLabel = "Checking device security settings...",
                done = false,
                error = null
            )
        )
        val deviceSignals = readDeviceSettingsSignals(skippedChecks)
        allFindings.addAll(RiskRules.evaluateDeviceSettings(scanId, deviceSignals))

        val finishedAt = System.currentTimeMillis()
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

        db.upsertApps(auditedApps)
        db.replaceFindingsForScan(scanId, allFindings)
        db.upsertScan(finalSummary)
        db.setLastScanTimeMs(finishedAt)
        db.logEvent("SCAN_COMPLETED", null, "Scan $scanId (${type.name}) finished with ${allFindings.size} findings")

        onProgress(
            ScanProgressEvent(
                scanId = scanId,
                step = "DONE",
                progress = 1.0,
                currentLabel = "Scan complete",
                done = true,
                error = null
            )
        )

        return finalSummary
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
        onProgress: (ScanProgressEvent) -> Unit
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
                error = null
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
            val raw = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
                ?: return@runCheckOrSkip null
            raw.split(":")
                .mapNotNull { ComponentName.unflattenFromString(it.trim())?.packageName }
                .toSet()
        }
    }

    private fun getActiveDeviceAdminPackages(skippedChecks: MutableSet<String>): Set<String> {
        return runCheckOrSkip("Device admin check", skippedChecks, emptySet()) {
            val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
                ?: return@runCheckOrSkip null
            val admins = dpm.activeAdmins ?: return@runCheckOrSkip null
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

    private fun getInstallSource(pm: PackageManager, packageName: String): String? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(packageName).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(packageName)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun computeCertificateHash(pkg: PackageInfo): String {
        val signingInfo = pkg.signingInfo ?: return ""
        val signers = if (signingInfo.hasMultipleSigners()) {
            signingInfo.apkContentsSigners
        } else {
            signingInfo.signingCertificateHistory
        }
        val firstCert = signers?.firstOrNull() ?: return ""
        return try {
            val digest = MessageDigest.getInstance("SHA-256").digest(firstCert.toByteArray())
            digest.joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            ""
        }
    }

    private fun readDeviceSettingsSignals(skippedChecks: MutableSet<String>): RiskRules.DeviceSettingsSignals {
        val noScreenLock = runCheckOrSkip("Screen lock check", skippedChecks, false) {
            val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                ?: return@runCheckOrSkip null
            !km.isDeviceSecure
        }

        val devEnabled = runCheckOrSkip("Developer options check", skippedChecks, false) {
            Settings.Global.getInt(
                context.contentResolver,
                Settings.Global.DEVELOPMENT_SETTINGS_ENABLED
            ) == 1
        }

        val adbEnabled = runCheckOrSkip("USB debugging (ADB) check", skippedChecks, false) {
            Settings.Global.getInt(
                context.contentResolver,
                Settings.Global.ADB_ENABLED
            ) == 1
        }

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
            developerOptionsEnabled = devEnabled,
            usbDebuggingEnabled = adbEnabled,
            oldSecurityPatchDays = patchDays
        )
    }

    fun newScanId(): String = UUID.randomUUID().toString()
}

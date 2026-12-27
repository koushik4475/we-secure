package com.koushik4475.we_secure

import android.Manifest
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : FlutterActivity(), WeSecureHostApi {

    private lateinit var db: WeSecureDatabase
    private lateinit var scanner: DeviceAuditScanner
    private lateinit var updateChecker: AppUpdateChecker

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scanExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private val scanRunning = AtomicBoolean(false)
    private val cancelRequested = AtomicBoolean(false)

    @Volatile
    private var progressSink: PigeonEventSink<ScanProgressEvent>? = null

    private val progressStreamHandler = object : StreamProgressStreamHandler() {
        override fun onListen(p0: Any?, sink: PigeonEventSink<ScanProgressEvent>) {
            progressSink = sink
        }

        override fun onCancel(p0: Any?) {
            progressSink = null
        }
    }

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        db = WeSecureDatabase(applicationContext)
        scanner = DeviceAuditScanner(applicationContext, db)
        updateChecker = AppUpdateChecker(applicationContext)

        val messenger = flutterEngine.dartExecutor.binaryMessenger
        WeSecureHostApi.setUp(messenger, this)
        StreamProgressStreamHandler.register(messenger, progressStreamHandler)
    }

    override fun onDestroy() {
        cancelRequested.set(true)
        scanExecutor.shutdownNow()
        if (::db.isInitialized) {
            db.close()
        }
        super.onDestroy()
    }

    override fun startScan(type: ScanType, callback: (Result<String>) -> Unit) {
        if (!scanRunning.compareAndSet(false, true)) {
            callback(Result.failure(FlutterError("SCAN_IN_PROGRESS", "A scan is already running", null)))
            return
        }

        val scanId = scanner.newScanId()
        cancelRequested.set(false)
        callback(Result.success(scanId))

        scanExecutor.execute {
            try {
                scanner.runScan(scanId, type, cancelRequested) { event ->
                    mainHandler.post {
                        progressSink?.success(event)
                    }
                }
            } catch (e: Exception) {
                mainHandler.post {
                    progressSink?.success(
                        ScanProgressEvent(
                            scanId = scanId,
                            step = "ERROR",
                            progress = 1.0,
                            currentLabel = "Scan failed",
                            done = true,
                            error = e.message ?: "Unknown scan error"
                        )
                    )
                }
            } finally {
                scanRunning.set(false)
            }
        }
    }

    override fun cancelScan(callback: (Result<Unit>) -> Unit) {
        cancelRequested.set(true)
        callback(Result.success(Unit))
    }

    override fun getLatestScan(callback: (Result<ScanSummary?>) -> Unit) {
        callback(Result.success(db.getLatestScan()))
    }

    override fun getLatestCompletedScan(callback: (Result<ScanSummary?>) -> Unit) {
        callback(Result.success(db.getLatestCompletedScan()))
    }

    override fun getScanHistory(callback: (Result<List<ScanSummary>>) -> Unit) {
        callback(Result.success(db.getScanHistory()))
    }

    override fun getFindings(scanId: String?, callback: (Result<List<FindingItem>>) -> Unit) {
        callback(Result.success(db.getFindings(scanId)))
    }

    override fun getApps(callback: (Result<List<AuditedApp>>) -> Unit) {
        callback(Result.success(db.getApps()))
    }

    override fun getTrustedApps(callback: (Result<List<TrustedApp>>) -> Unit) {
        callback(Result.success(db.getTrustedApps()))
    }

    override fun trustApp(packageName: String, callback: (Result<Unit>) -> Unit) {
        val app = db.getApp(packageName)
        if (app == null) {
            callback(Result.failure(FlutterError("NOT_FOUND", "App $packageName not found in audit database", null)))
            return
        }
        val trusted = TrustedApp(
            packageName = app.packageName,
            label = app.label,
            certificateHash = app.certificateHash,
            permissions = RiskRules.powerfulPermissionSignature(app),
            trustedAtMs = System.currentTimeMillis()
        )
        db.trustApp(trusted)
        callback(Result.success(Unit))
    }

    override fun untrustApp(packageName: String, callback: (Result<Unit>) -> Unit) {
        db.untrustApp(packageName)
        callback(Result.success(Unit))
    }

    override fun openFix(findingId: String, callback: (Result<Boolean>) -> Unit) {
        val opened = scanner.openFix(findingId)
        callback(Result.success(opened))
    }

    override fun getWatchStatus(callback: (Result<WatchStatus>) -> Unit) {
        val enabled = db.isWatchEnabled()
        callback(
            Result.success(
                WatchStatus(
                    enabled = enabled,
                    supportedInBuild = false,
                    statusText = if (enabled) {
                        "Background watch preference saved (available in Phase 2)"
                    } else {
                        "Background watch is available in Phase 2"
                    }
                )
            )
        )
    }

    override fun setWatch(enabled: Boolean, callback: (Result<WatchStatus>) -> Unit) {
        db.setWatchEnabled(enabled)
        callback(
            Result.success(
                WatchStatus(
                    enabled = enabled,
                    supportedInBuild = false,
                    statusText = if (enabled) {
                        "Background watch preference saved (available in Phase 2)"
                    } else {
                        "Background watch disabled"
                    }
                )
            )
        )
    }

    override fun getPermissionStatus(callback: (Result<PermissionStatusSummary>) -> Unit) {
        val queryAllGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.QUERY_ALL_PACKAGES
        ) == PackageManager.PERMISSION_GRANTED

        val notificationsGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.areNotificationsEnabled() ?: true
        }

        val usageAccessGranted = try {
            val appOps = getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            val mode = appOps?.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                android.os.Process.myUid(),
                packageName
            )
            mode == AppOpsManager.MODE_ALLOWED
        } catch (_: Exception) {
            false
        }

        val allFilesGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }

        callback(
            Result.success(
                PermissionStatusSummary(
                    queryAllPackagesGranted = queryAllGranted,
                    notificationsGranted = notificationsGranted,
                    usageAccessGranted = usageAccessGranted,
                    allFilesAccessGranted = allFilesGranted
                )
            )
        )
    }

    override fun hasAcknowledgedFirstRun(callback: (Result<Boolean>) -> Unit) {
        callback(Result.success(db.hasAcknowledgedFirstRun()))
    }

    override fun setFirstRunAcknowledged(callback: (Result<Unit>) -> Unit) {
        db.setFirstRunAcknowledged()
        callback(Result.success(Unit))
    }

    override fun deleteAllData(callback: (Result<Unit>) -> Unit) {
        db.deleteAllData()
        callback(Result.success(Unit))
    }

    override fun checkForUpdate(force: Boolean, callback: (Result<AppUpdateInfo>) -> Unit) {
        scanExecutor.execute {
            try {
                val info = updateChecker.checkForUpdate(force)
                mainHandler.post {
                    callback(Result.success(info))
                }
            } catch (e: Exception) {
                mainHandler.post {
                    callback(Result.failure(e))
                }
            }
        }
    }

    override fun openUpdateReleasePage(url: String, callback: (Result<Boolean>) -> Unit) {
        mainHandler.post {
            callback(Result.success(updateChecker.openUpdateReleasePage(url)))
        }
    }
}

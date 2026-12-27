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
import android.app.Activity
import android.content.Intent
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import java.util.function.Consumer

class MainActivity : FlutterActivity(), WeSecureHostApi {

    private val coordinator by lazy { AuditCoordinator.get(applicationContext) }
    private val db get() = coordinator.db
    private val scanner get() = coordinator.scanner
    private lateinit var updateChecker: AppUpdateChecker
    private val mainHandler = Handler(Looper.getMainLooper())
    private var receiver: ((ScanProgressEvent) -> Unit)? = null
    private var capture: Activity.ScreenCaptureCallback? = null
    private var recording: Consumer<Int>? = null

    private fun <T> background(callback: (Result<T>) -> Unit, task: () -> T) {
        coordinator.queue.execute {
            val outcome = runCatching(task)
            mainHandler.post { if (!isDestroyed) callback(outcome) }
        }
    }

    private val progressStreamHandler = object : StreamProgressStreamHandler() {
        override fun onListen(p0: Any?, sink: PigeonEventSink<ScanProgressEvent>) {
            val emit: (ScanProgressEvent) -> Unit = { sink.success(it) }
            receiver = emit
            coordinator.attach(emit)
        }

        override fun onCancel(p0: Any?) {
            detach()
        }
    }

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= 31) runCatching { window.setHideOverlayWindows(true) }
        updateChecker = AppUpdateChecker(applicationContext)

        val messenger = flutterEngine.dartExecutor.binaryMessenger
        WeSecureHostApi.setUp(messenger, this)
        StreamProgressStreamHandler.register(messenger, progressStreamHandler)
    }

    private fun detach() {
        if (coordinator.listener === receiver) coordinator.listener = null
        receiver = null
    }

    override fun onStart() {
        super.onStart()
        if (Build.VERSION.SDK_INT >= 34) {
            val cb = Activity.ScreenCaptureCallback {
                Toast.makeText(this, "Android reported a screenshot of We-Secure", Toast.LENGTH_LONG).show()
            }
            runCatching { registerScreenCaptureCallback(mainExecutor, cb); capture = cb }
        }
        if (Build.VERSION.SDK_INT >= 35) {
            val cb = Consumer<Int> { state ->
                if (state == WindowManager.SCREEN_RECORDING_STATE_VISIBLE) {
                    Toast.makeText(this, "We-Secure is visible in a screen recording", Toast.LENGTH_LONG).show()
                }
            }
            runCatching {
                val current = windowManager.addScreenRecordingCallback(mainExecutor, cb)
                recording = cb
                cb.accept(current)
            }
        }
    }

    override fun onStop() {
        if (Build.VERSION.SDK_INT >= 34) capture?.let { runCatching { unregisterScreenCaptureCallback(it) } }
        if (Build.VERSION.SDK_INT >= 35) recording?.let { runCatching { windowManager.removeScreenRecordingCallback(it) } }
        capture = null
        recording = null
        super.onStop()
    }

    override fun onDestroy() {
        detach()
        super.onDestroy()
    }

    override fun startScan(type: ScanType, callback: (Result<String>) -> Unit) {
        callback(runCatching { coordinator.start(type) })
    }

    override fun cancelScan(callback: (Result<Unit>) -> Unit) {
        coordinator.cancel()
        background(callback) { /* Wait for the scanner to finish cancelling. */ }
    }

    override fun getLatestScan(callback: (Result<ScanSummary?>) -> Unit) =
        background(callback) { db.getLatestScan() }

    override fun getLatestCompletedScan(callback: (Result<ScanSummary?>) -> Unit) =
        background(callback) { db.getLatestCompletedScan() }

    override fun getScanHistory(callback: (Result<List<ScanSummary>>) -> Unit) =
        background(callback) { db.getScanHistory() }

    override fun getFindings(scanId: String?, callback: (Result<List<FindingItem>>) -> Unit) =
        background(callback) { db.getFindings(scanId) }

    override fun getApps(callback: (Result<List<AuditedApp>>) -> Unit) =
        background(callback) { db.getApps() }

    override fun getTrustedApps(callback: (Result<List<TrustedApp>>) -> Unit) =
        background(callback) { db.getTrustedApps() }

    override fun acknowledgeFinding(findingId: String, callback: (Result<Unit>) -> Unit) =
        background(callback) {
            db.acknowledge(findingId) { app ->
                @Suppress("DEPRECATION")
                val pkg = packageManager.getPackageInfo(app.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                pkg.firstInstallTime == app.firstInstalledAtMs && pkg.longVersionCode == app.versionCode &&
                    scanner.computeCertificateHash(pkg) == app.certificateHash
            }
        }

    override fun trustApp(packageName: String, callback: (Result<Unit>) -> Unit) {
        callback(Result.failure(IllegalStateException("Select an individual finding")))
    }

    override fun untrustApp(packageName: String, callback: (Result<Unit>) -> Unit) =
        background(callback) { db.untrustApp(packageName) }

    override fun openPrivacySettings(callback: (Result<Unit>) -> Unit) {
        callback(runCatching { startActivity(Intent(Settings.ACTION_PRIVACY_SETTINGS)) })
    }

    override fun openFix(findingId: String, callback: (Result<Boolean>) -> Unit) {
        callback(runCatching { scanner.openFix(findingId) })
    }

    override fun getWatchStatus(callback: (Result<WatchStatus>) -> Unit) =
        background(callback) { coordinator.status() }

    override fun setWatch(enabled: Boolean, callback: (Result<WatchStatus>) -> Unit) {
        if (!enabled) coordinator.suspendWatch()
        if (enabled && Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 75)
        }
        background(callback) {
            coordinator.configure(enabled)
            coordinator.status()
        }
    }

    override fun getPermissionStatus(callback: (Result<PermissionStatusSummary>) -> Unit) {
        val queryAllGranted = Build.VERSION.SDK_INT < 30 || ContextCompat.checkSelfPermission(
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
        background(callback) { db.hasAcknowledgedFirstRun() }
    }

    override fun setFirstRunAcknowledged(callback: (Result<Unit>) -> Unit) {
        background(callback) { db.setFirstRunAcknowledged() }
    }

    override fun deleteAllData(callback: (Result<Unit>) -> Unit) {
        coordinator.beginReset()
        background(callback) { coordinator.reset() }
    }

    override fun checkForUpdate(force: Boolean, callback: (Result<AppUpdateInfo>) -> Unit) {
        background(callback) { updateChecker.checkForUpdate(force) }
    }

    override fun openUpdateReleasePage(url: String, callback: (Result<Boolean>) -> Unit) {
        mainHandler.post {
            callback(Result.success(updateChecker.openUpdateReleasePage(url)))
        }
    }
}

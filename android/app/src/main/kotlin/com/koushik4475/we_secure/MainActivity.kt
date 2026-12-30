package com.koushik4475.we_secure

import android.Manifest
import android.app.Activity
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.function.Consumer

class MainActivity : FlutterActivity(), WeSecureHostApi {

    companion object {
        private const val REQUEST_CODE_NOTIFICATIONS = 75
        private const val DEFAULT_ACK_DURATION_HOURS = 24 * 7
    }

    private val coordinator by lazy { AuditCoordinator.get(applicationContext) }
    private val db get() = coordinator.db
    private val scanner get() = coordinator.scanner
    private val liveWatchManagerDelegate = lazy { LiveWatchManager.get(applicationContext, db) }
    private val liveWatchManager get() = liveWatchManagerDelegate.value
    private lateinit var updateChecker: AppUpdateChecker
    private val mainHandler = Handler(Looper.getMainLooper())
    private val readExecutor = Executors.newCachedThreadPool()
    private val updateExecutor = Executors.newSingleThreadExecutor()
    private val updateCancelFlag = AtomicBoolean(false)
    private val updateInProgress = AtomicBoolean(false)
    private var receiver: ((ScanProgressEvent) -> Unit)? = null
    @Volatile private var updateReceiver: ((UpdateInstallProgress) -> Unit)? = null
    @Volatile private var lastUpdateProgress: UpdateInstallProgress? = null
    @Volatile private var pendingTerminalUpdateProgress: UpdateInstallProgress? = null
    private var pendingWatchCallback: ((Result<WatchStatus>) -> Unit)? = null
    private var capture: Activity.ScreenCaptureCallback? = null
    private var recording: Consumer<Int>? = null
    private val pendingNavRoute = AtomicReference<String?>(null)
    private val screenCaptureNotice = AtomicReference<String?>(null)

    private fun captureNavRoute(intent: Intent?) {
        val route = intent?.getStringExtra(AuditCoordinator.EXTRA_NAV_ROUTE)
        if (!route.isNullOrBlank()) {
            pendingNavRoute.set(route)
            intent.removeExtra(AuditCoordinator.EXTRA_NAV_ROUTE)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            @Suppress("DEPRECATION")
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            @Suppress("DEPRECATION")
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
        }
        window.isStatusBarContrastEnforced = false
        window.isNavigationBarContrastEnforced = false
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        captureNavRoute(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureNavRoute(intent)
    }

    private fun <T> background(callback: (Result<T>) -> Unit, task: () -> T) {
        coordinator.queue.execute {
            val outcome = runCatching(task)
            mainHandler.post { if (!isDestroyed) callback(outcome) }
        }
    }

    private fun <T> readBackground(callback: (Result<T>) -> Unit, task: () -> T) {
        readExecutor.execute {
            val outcome = runCatching(task)
            mainHandler.post { if (!isDestroyed) callback(outcome) }
        }
    }

    private fun applyScreenShield(enabled: Boolean) {
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        if (Build.VERSION.SDK_INT >= 31) {
            runCatching { window.setHideOverlayWindows(enabled) }
        }
    }

    private fun verifyAppIdentity(app: AuditedApp): Boolean {
        val pkg = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getPackageInfo(
                app.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(app.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        }
        return pkg.firstInstallTime == app.firstInstalledAtMs &&
            pkg.longVersionCode == app.versionCode &&
            scanner.computeCertificateHash(pkg) == app.certificateHash
    }

    private fun dispatchUpdateProgress(event: UpdateInstallProgress) {
        mainHandler.post {
            if (event.done) {
                lastUpdateProgress = null
                val currentReceiver = updateReceiver
                if (!isDestroyed && currentReceiver != null) {
                    pendingTerminalUpdateProgress = null
                    currentReceiver.invoke(event)
                } else {
                    pendingTerminalUpdateProgress = event
                }
            } else {
                lastUpdateProgress = event
                if (!isDestroyed) {
                    updateReceiver?.invoke(event)
                }
            }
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

    private val updateProgressStreamHandler = object : StreamUpdateProgressStreamHandler() {
        override fun onListen(p0: Any?, sink: PigeonEventSink<UpdateInstallProgress>) {
            val emit: (UpdateInstallProgress) -> Unit = { sink.success(it) }
            updateReceiver = emit
            val active = lastUpdateProgress
            val terminal = pendingTerminalUpdateProgress
            if (active != null) {
                emit(active)
            } else if (terminal != null) {
                pendingTerminalUpdateProgress = null
                emit(terminal)
            }
        }

        override fun onCancel(p0: Any?) {
            updateReceiver = null
        }
    }

    private val hardwareChangesStreamHandler = object : StreamHardwareChangesStreamHandler() {
        override fun onListen(p0: Any?, sink: PigeonEventSink<HardwareChangeEvent>) {
            liveWatchManager.attachHardwareListener { event ->
                if (!isDestroyed) sink.success(event)
            }
        }

        override fun onCancel(p0: Any?) {
            liveWatchManager.detachHardwareListener()
        }
    }

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        readBackground({ outcome ->
            if (!isDestroyed) {
                applyScreenShield(outcome.getOrDefault(false))
            }
        }) {
            db.isScreenShieldEnabled()
        }
        updateChecker = AppUpdateChecker(applicationContext) { coordinator.db }

        val messenger = flutterEngine.dartExecutor.binaryMessenger
        WeSecureHostApi.setUp(messenger, this)
        StreamProgressStreamHandler.register(messenger, progressStreamHandler)
        StreamUpdateProgressStreamHandler.register(messenger, updateProgressStreamHandler)
        StreamHardwareChangesStreamHandler.register(messenger, hardwareChangesStreamHandler)
    }

    private fun detach() {
        if (coordinator.listener === receiver) coordinator.listener = null
        receiver = null
    }

    override fun onStart() {
        super.onStart()
        if (Build.VERSION.SDK_INT >= 34) {
            val cb = Activity.ScreenCaptureCallback {
                val msg = "Screenshot attempt detected on We-Secure"
                screenCaptureNotice.set(msg)
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            }
            runCatching { registerScreenCaptureCallback(mainExecutor, cb); capture = cb }
        }
        if (Build.VERSION.SDK_INT >= 35) {
            val cb = Consumer<Int> { state ->
                if (state == WindowManager.SCREEN_RECORDING_STATE_VISIBLE) {
                    val msg = "We-Secure is visible in a screen recording"
                    screenCaptureNotice.set(msg)
                    Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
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
        if (liveWatchManagerDelegate.isInitialized()) {
            runCatching { liveWatchManager.stopVisibleWatchQuietly() }
        }
        super.onStop()
    }

    override fun onDestroy() {
        detach()
        if (liveWatchManagerDelegate.isInitialized()) {
            runCatching {
                liveWatchManager.detachHardwareListener()
                liveWatchManager.stopVisibleWatchQuietly()
            }
        }
        updateReceiver = null
        pendingWatchCallback?.invoke(Result.failure(IllegalStateException("Activity destroyed")))
        pendingWatchCallback = null
        readExecutor.shutdown()
        updateExecutor.shutdown()
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_CODE_NOTIFICATIONS) {
            val cb = pendingWatchCallback
            pendingWatchCallback = null
            if (cb != null) {
                background(cb) {
                    coordinator.configure(true)
                    coordinator.status()
                }
            }
        }
    }

    override fun startScan(type: ScanType, callback: (Result<String>) -> Unit) {
        callback(runCatching { coordinator.start(type) })
    }

    override fun cancelScan(callback: (Result<Unit>) -> Unit) {
        coordinator.cancel()
        background(callback) { /* Wait for the scanner to finish cancelling. */ }
    }

    override fun getLatestScan(callback: (Result<ScanSummary?>) -> Unit) =
        readBackground(callback) { db.getLatestScan() }

    override fun getLatestCompletedScan(callback: (Result<ScanSummary?>) -> Unit) =
        readBackground(callback) { db.getLatestCompletedScan() }

    override fun getScanHistory(callback: (Result<List<ScanSummary>>) -> Unit) =
        readBackground(callback) { db.getScanHistory() }

    override fun getFindings(scanId: String?, callback: (Result<List<FindingItem>>) -> Unit) =
        readBackground(callback) { db.getFindings(scanId) }

    override fun getApps(callback: (Result<List<AuditedApp>>) -> Unit) =
        readBackground(callback) { db.getApps() }

    override fun getTrustedApps(callback: (Result<List<TrustedApp>>) -> Unit) =
        readBackground(callback) { db.getTrustedApps() }

    override fun acknowledgeFinding(findingId: String, callback: (Result<Unit>) -> Unit) =
        background(callback) {
            db.acknowledge(findingId, DEFAULT_ACK_DURATION_HOURS, ::verifyAppIdentity)
        }

    override fun acknowledgeFindingForHours(
        findingId: String,
        durationHours: Long,
        callback: (Result<Unit>) -> Unit
    ) = background(callback) {
        require(durationHours in 1L..Int.MAX_VALUE.toLong()) { "Duration must be positive" }
        db.acknowledge(findingId, durationHours.toInt(), ::verifyAppIdentity)
    }

    override fun unacknowledgeFinding(findingId: String, callback: (Result<Unit>) -> Unit) =
        background(callback) { db.unacknowledgeFinding(findingId) }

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

    override fun recheckFinding(findingId: String, callback: (Result<RecheckResult>) -> Unit) =
        readBackground(callback) { scanner.recheckFinding(findingId) }

    override fun getWatchStatus(callback: (Result<WatchStatus>) -> Unit) =
        readBackground(callback) { coordinator.status() }

    override fun setWatch(enabled: Boolean, callback: (Result<WatchStatus>) -> Unit) {
        if (!enabled) {
            pendingWatchCallback?.invoke(Result.failure(IllegalStateException("Cancelled")))
            pendingWatchCallback = null
            coordinator.suspendWatch()
            background(callback) {
                coordinator.configure(false)
                coordinator.status()
            }
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingWatchCallback?.invoke(Result.failure(IllegalStateException("Superseded by a newer request")))
            pendingWatchCallback = callback
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_CODE_NOTIFICATIONS)
            return
        }
        background(callback) {
            coordinator.configure(true)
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
        readBackground(callback) { db.hasAcknowledgedFirstRun() }
    }

    override fun setFirstRunAcknowledged(callback: (Result<Unit>) -> Unit) {
        background(callback) { db.setFirstRunAcknowledged() }
    }

    override fun getScreenShieldEnabled(callback: (Result<Boolean>) -> Unit) =
        readBackground(callback) { db.isScreenShieldEnabled() }

    override fun setScreenShieldEnabled(enabled: Boolean, callback: (Result<Unit>) -> Unit) {
        coordinator.queue.execute {
            val outcome = runCatching { db.setScreenShieldEnabled(enabled) }
            mainHandler.post {
                if (!isDestroyed) {
                    if (outcome.isSuccess) {
                        applyScreenShield(enabled)
                    }
                    callback(outcome)
                }
            }
        }
    }

    override fun getDiscreetNotificationsEnabled(callback: (Result<Boolean>) -> Unit) =
        readBackground(callback) { db.isDiscreetNotificationsEnabled() }

    override fun setDiscreetNotificationsEnabled(enabled: Boolean, callback: (Result<Unit>) -> Unit) =
        background(callback) { db.setDiscreetNotificationsEnabled(enabled) }

    override fun getDataRetentionDays(callback: (Result<Long>) -> Unit) =
        readBackground(callback) { db.getDataRetentionDays().toLong() }

    override fun setDataRetentionDays(days: Long, callback: (Result<Unit>) -> Unit) =
        background(callback) {
            require(days in 1L..Int.MAX_VALUE.toLong()) { "Data retention days must be positive" }
            db.setDataRetentionDays(days.toInt())
        }

    override fun deleteAllData(callback: (Result<Unit>) -> Unit) {
        coordinator.beginReset()
        background(callback) {
            liveWatchManager.deleteWatchHistory()
            coordinator.reset()
            updateChecker.clearCache()
        }
    }

    override fun checkForUpdate(force: Boolean, callback: (Result<AppUpdateInfo>) -> Unit) {
        readBackground(callback) { updateChecker.checkForUpdate(force) }
    }

    override fun openUpdateReleasePage(url: String, callback: (Result<Boolean>) -> Unit) {
        mainHandler.post {
            callback(Result.success(updateChecker.openUpdateReleasePage(url)))
        }
    }

    override fun startOneTapUpdate(
        downloadUrl: String,
        sha256Url: String,
        latestTag: String,
        callback: (Result<Unit>) -> Unit
    ) {
        if (!updateInProgress.compareAndSet(false, true)) {
            callback(Result.failure(IllegalStateException("An update download is already in progress.")))
            return
        }
        updateCancelFlag.set(false)
        lastUpdateProgress = null
        pendingTerminalUpdateProgress = null
        updateExecutor.execute {
            try {
                updateChecker.downloadVerifyAndInstall(
                    downloadUrl = downloadUrl,
                    sha256Url = sha256Url,
                    latestTag = latestTag,
                    cancelFlag = updateCancelFlag,
                    onProgress = ::dispatchUpdateProgress
                )
            } finally {
                updateInProgress.set(false)
            }
        }
        callback(Result.success(Unit))
    }

    override fun cancelOneTapUpdate(callback: (Result<Unit>) -> Unit) {
        updateCancelFlag.set(true)
        callback(Result.success(Unit))
    }

    override fun canRequestPackageInstalls(callback: (Result<Boolean>) -> Unit) {
        callback(runCatching { packageManager.canRequestPackageInstalls() })
    }

    override fun openInstallUnknownAppsSettings(callback: (Result<Unit>) -> Unit) {
        callback(
            runCatching {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:$packageName")
                    )
                )
            }
        )
    }

    override fun getCoverage(callback: (Result<WatchCoverage>) -> Unit) =
        readBackground(callback) { liveWatchManager.getCoverage() }

    override fun getActivityPage(
        beforeMs: Long?,
        limit: Long,
        categoryFilter: String?,
        classificationFilter: WatchClassification?,
        packageNameFilter: String?,
        callback: (Result<WatchActivityPage>) -> Unit
    ) = readBackground(callback) {
        liveWatchManager.getActivityPage(
            beforeMs = beforeMs,
            limit = limit,
            categoryFilter = categoryFilter,
            classificationFilter = classificationFilter,
            packageNameFilter = packageNameFilter
        )
    }

    override fun getTrafficSummary(windowDays: Long, callback: (Result<WatchTrafficSummary>) -> Unit) =
        readBackground(callback) { liveWatchManager.getTrafficSummary(windowDays) }

    override fun startVisibleWatch(callback: (Result<WatchCoverage>) -> Unit) =
        readBackground(callback) { liveWatchManager.startVisibleWatch() }

    override fun stopVisibleWatch(callback: (Result<WatchCoverage>) -> Unit) =
        readBackground(callback) { liveWatchManager.stopVisibleWatch() }

    override fun reviewWatchTraffic(
        packageName: String,
        networkType: String,
        action: WatchReviewAction,
        callback: (Result<Unit>) -> Unit
    ) = background(callback) {
        liveWatchManager.reviewWatchTraffic(packageName, networkType, action)
    }

    override fun deleteWatchHistory(callback: (Result<Unit>) -> Unit) =
        background(callback) { liveWatchManager.deleteWatchHistory() }

    override fun setBackgroundWatchSummaries(enabled: Boolean, callback: (Result<Boolean>) -> Unit) =
        background(callback) { liveWatchManager.setBackgroundWatchSummaries(enabled) }

    override fun openUsageAccessSettings(callback: (Result<Boolean>) -> Unit) {
        callback(
            runCatching {
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                true
            }
        )
    }

    override fun openPrivacyDashboard(callback: (Result<Boolean>) -> Unit) {
        callback(
            runCatching {
                val action = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    "android.intent.action.REVIEW_PRIVACY_DASHBOARD"
                } else {
                    Settings.ACTION_PRIVACY_SETTINGS
                }
                startActivity(Intent(action))
                true
            }
        )
    }

    override fun openAppDataUsage(packageName: String, callback: (Result<Boolean>) -> Unit) {
        callback(
            runCatching {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
                startActivity(intent)
                true
            }
        )
    }

    override fun consumePendingRoute(callback: (Result<String?>) -> Unit) {
        callback(Result.success(pendingNavRoute.getAndSet(null)))
    }

    override fun consumeScreenCaptureNotice(callback: (Result<String?>) -> Unit) {
        callback(Result.success(screenCaptureNotice.getAndSet(null)))
    }
}

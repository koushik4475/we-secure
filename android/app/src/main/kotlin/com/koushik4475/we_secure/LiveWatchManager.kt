package com.koushik4475.we_secure

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class LiveWatchManager private constructor(
    private val context: Application,
    private val db: WeSecureDatabase
) {
    companion object {
        private const val USAGE_POLL_INTERVAL_SECONDS = 15L
        private const val MAX_ACTIVITY_PAGE_SIZE = 50

        @Volatile private var instance: LiveWatchManager? = null

        fun get(context: Context, db: WeSecureDatabase): LiveWatchManager =
            instance ?: synchronized(this) {
                instance ?: LiveWatchManager(context.applicationContext as Application, db)
                    .also { instance = it }
            }
    }

    private val usageCollector = UsageStatsCollector(context)
    private val hardwareMonitor = HardwareMonitor(context)
    private val cameraMonitor = CameraAvailabilityMonitor(context)
    private val networkCollector = NetworkStatsCollector(context, db, usageCollector)

    private val scheduler = Executors.newSingleThreadScheduledExecutor()
    private val workerExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val generation = AtomicLong(0L)
    private val visibleWatchRunning = AtomicBoolean(false)

    @Volatile private var pollFuture: ScheduledFuture<*>? = null
    @Volatile private var hardwareStreamListener: ((HardwareChangeEvent) -> Unit)? = null
    @Volatile private var lastUsageStatus: WatchStatusCode = WatchStatusCode.AVAILABLE
    @Volatile private var lastUsageGap: String? = null

    init {
        val forwardHardwareEvent: (HardwareChangeEvent) -> Unit = { event ->
            val currentListener = hardwareStreamListener
            if (visibleWatchRunning.get() && currentListener != null) {
                mainHandler.post {
                    if (visibleWatchRunning.get() && hardwareStreamListener === currentListener) {
                        currentListener.invoke(event)
                    }
                }
            }
        }
        hardwareMonitor.setListener(forwardHardwareEvent)
        cameraMonitor.setListener(forwardHardwareEvent)
    }

    fun attachHardwareListener(listener: (HardwareChangeEvent) -> Unit) {
        hardwareStreamListener = listener
        if (visibleWatchRunning.get()) {
            for (ev in hardwareMonitor.recentEvents()) {
                mainHandler.post {
                    if (visibleWatchRunning.get()) {
                        listener.invoke(ev)
                    }
                }
            }
        }
    }

    fun detachHardwareListener() {
        hardwareStreamListener = null
    }

    @Synchronized
    fun startVisibleWatch(): WatchCoverage {
        if (!visibleWatchRunning.compareAndSet(false, true)) {
            return getCoverage()
        }
        val opGen = generation.get()

        runCatching { hardwareMonitor.start() }
        runCatching { cameraMonitor.start() }

        runCatching { pollUsageOnce(opGen) }

        pollFuture?.cancel(false)
        pollFuture = scheduler.scheduleWithFixedDelay(
            {
                if (!visibleWatchRunning.get() || generation.get() != opGen) return@scheduleWithFixedDelay
                pollUsageOnce(opGen)
            },
            USAGE_POLL_INTERVAL_SECONDS,
            USAGE_POLL_INTERVAL_SECONDS,
            TimeUnit.SECONDS
        )

        workerExecutor.execute {
            if (!visibleWatchRunning.get() || generation.get() != opGen) return@execute
            runCatching {
                networkCollector.refreshIfNeeded(
                    force = false,
                    expectedGeneration = opGen,
                    generationProvider = { generation.get() }
                )
            }
        }

        return getCoverage()
    }

    @Synchronized
    fun stopVisibleWatchQuietly() {
        visibleWatchRunning.set(false)
        pollFuture?.cancel(false)
        pollFuture = null
        runCatching { hardwareMonitor.stop() }
        runCatching { cameraMonitor.stop() }
    }

    @Synchronized
    fun stopVisibleWatch(): WatchCoverage {
        stopVisibleWatchQuietly()
        return getCoverage()
    }

    fun getCoverage(): WatchCoverage {
        val now = System.currentTimeMillis()
        val usageGranted = usageCollector.isUsageAccessGranted()
        val queryAllGranted = Build.VERSION.SDK_INT < 30 || ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.QUERY_ALL_PACKAGES
        ) == PackageManager.PERMISSION_GRANTED
        val notificationsGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.areNotificationsEnabled() ?: true
        }
        val allFilesGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
        }

        val cameraSupported = cameraMonitor.isSupported()
        val micSupported = hardwareMonitor.isAudioSupported()
        val usbSupported = hardwareMonitor.isUsbSupported()
        val netSupported = networkCollector.isSupported()
        val isRunning = visibleWatchRunning.get()

        val gaps = mutableListOf<String>()
        if (!usageGranted) {
            gaps.add("Usage access permission not granted")
        }
        lastUsageGap?.let { if (it !in gaps) gaps.add(it) }

        val (hwStatus, hwGap) = hardwareMonitor.currentStatus()
        if (hwGap != null) gaps.add(hwGap)

        val (camStatus, camGap) = cameraMonitor.currentStatus()
        if (camGap != null) gaps.add(camGap)

        val overallStatus = when {
            !usageGranted -> WatchStatusCode.DENIED
            lastUsageStatus == WatchStatusCode.ERROR -> WatchStatusCode.PARTIAL
            gaps.isNotEmpty() || hwStatus == WatchStatusCode.PARTIAL || camStatus != WatchStatusCode.AVAILABLE ->
                WatchStatusCode.PARTIAL
            !isRunning -> WatchStatusCode.PAUSED
            else -> WatchStatusCode.AVAILABLE
        }

        val activeSensors = hardwareMonitor.activeSensorCount().toLong() +
            cameraMonitor.unavailableCount().toLong()

        return WatchCoverage(
            usageAccessGranted = usageGranted,
            notificationsGranted = notificationsGranted,
            queryAllPackagesGranted = queryAllGranted,
            allFilesAccessGranted = allFilesGranted,
            cameraSignalSupported = cameraSupported,
            micSignalSupported = micSupported,
            usbSignalSupported = usbSupported,
            networkStatsSupported = netSupported,
            visibleWatchRunning = isRunning,
            backgroundSummariesEnabled = db.isLiveWatchSummariesEnabled(),
            lastRefreshMs = db.getLiveWatchLastRefreshMs(),
            activeSensorsCount = activeSensors,
            cameraState = cameraMonitor.currentCameraState(),
            status = overallStatus,
            source = "live_watch",
            profileScope = "current_user",
            observedAtMs = now,
            gapReason = gaps.firstOrNull(),
            gaps = gaps
        )
    }

    fun getActivityPage(
        beforeMs: Long?,
        limit: Long,
        categoryFilter: String?,
        classificationFilter: WatchClassification?,
        packageNameFilter: String?
    ): WatchActivityPage {
        val pageSize = limit.toInt().coerceIn(1, MAX_ACTIVITY_PAGE_SIZE)
        val (items, totalCount) = db.queryWatchActivities(
            beforeMs = beforeMs,
            limit = pageSize,
            categoryFilter = categoryFilter,
            classificationFilter = classificationFilter,
            packageNameFilter = packageNameFilter
        )
        val hasMore = items.size >= pageSize && items.isNotEmpty()
        val usageGranted = usageCollector.isUsageAccessGranted()
        val status = if (usageGranted) WatchStatusCode.AVAILABLE else WatchStatusCode.PARTIAL
        val gapReason = if (usageGranted) null else "Usage access not granted; showing stored history only"
        return WatchActivityPage(
            items = items,
            nextCursorMs = if (hasMore) items.lastOrNull()?.observedAtMs else null,
            hasMore = hasMore,
            totalCount = totalCount.toLong(),
            status = status,
            source = "database",
            profileScope = "current_user",
            observedAtMs = System.currentTimeMillis(),
            gapReason = gapReason
        )
    }

    fun getTrafficSummary(windowDays: Long): WatchTrafficSummary {
        val opGen = generation.get()
        networkCollector.refreshIfNeeded(
            force = false,
            expectedGeneration = opGen,
            generationProvider = { generation.get() }
        )
        return networkCollector.getTrafficSummary(windowDays)
    }

    fun reviewWatchTraffic(
        packageName: String,
        networkType: String,
        action: WatchReviewAction
    ) {
        val now = System.currentTimeMillis()
        val installIdentity = networkCollector.resolveInstallIdentity(packageName)
        when (action) {
            WatchReviewAction.MARK_EXPECTED -> {
                db.upsertWatchReviewDecision(
                    packageName = packageName,
                    networkType = networkType,
                    installIdentity = installIdentity,
                    decision = "expected",
                    mutedUntilMs = now + 7L * NetworkStatsCollector.DAY_MS,
                    updatedAtMs = now
                )
                db.updateWatchActivityReviewState(packageName, WatchReviewState.EXPECTED_MUTED, now)
            }

            WatchReviewAction.DISMISS -> {
                db.upsertWatchReviewDecision(
                    packageName = packageName,
                    networkType = networkType,
                    installIdentity = installIdentity,
                    decision = "dismissed",
                    mutedUntilMs = 0L,
                    updatedAtMs = now
                )
                db.updateWatchActivityReviewState(packageName, WatchReviewState.DISMISSED, now)
            }

            WatchReviewAction.RESET -> {
                db.deleteWatchReviewDecision(packageName, networkType)
                db.updateWatchActivityReviewState(packageName, WatchReviewState.PENDING, null)
            }
        }
    }

    @Synchronized
    fun deleteWatchHistory() {
        generation.incrementAndGet()
        visibleWatchRunning.set(false)
        pollFuture?.cancel(false)
        pollFuture = null
        runCatching { hardwareMonitor.reset() }
        runCatching { cameraMonitor.reset() }
        runCatching { usageCollector.reset() }
        lastUsageStatus = WatchStatusCode.AVAILABLE
        lastUsageGap = null
        db.deleteWatchHistory()
    }

    fun setBackgroundWatchSummaries(enabled: Boolean): Boolean {
        db.setLiveWatchSummariesEnabled(enabled)
        return enabled
    }

    /**
     * Called by AuditCoordinator / GuardianWorker on the 6h schedule when opted in.
     * Returns (packageName, utcDayMs) pairs of unmuted REVIEW items for discreet notification.
     */
    fun refreshBackgroundSummaries(): List<Pair<String, Long>> {
        if (!db.isLiveWatchSummariesEnabled()) return emptyList()
        val opGen = generation.get()
        if (usageCollector.isUsageAccessGranted()) {
            pollUsageOnce(opGen)
        }
        val netResult = runCatching { networkCollector.refreshIfNeeded(force = false) }.getOrNull()
            ?: return emptyList()
        if (generation.get() != opGen) return emptyList()

        val summary = runCatching { networkCollector.getTrafficSummary(windowDays = 1L) }.getOrNull()
            ?: return emptyList()
        val todayStartUtcMs = (System.currentTimeMillis() / NetworkStatsCollector.DAY_MS) * NetworkStatsCollector.DAY_MS
        val latestCompletedDayMs = todayStartUtcMs - NetworkStatsCollector.DAY_MS

        return summary.apps
            .filter { it.classification == WatchClassification.REVIEW && it.reviewState == WatchReviewState.PENDING }
            .map { it.packageName to latestCompletedDayMs }
            .distinct()
    }

    private fun pollUsageOnce(opGen: Long) {
        if (generation.get() != opGen) return
        val result = usageCollector.collectRecentEvents()
        if (generation.get() != opGen) return
        lastUsageStatus = result.status
        lastUsageGap = result.gapReason
        if (result.items.isNotEmpty()) {
            runCatching { db.insertWatchActivities(result.items) }
        }
    }
}

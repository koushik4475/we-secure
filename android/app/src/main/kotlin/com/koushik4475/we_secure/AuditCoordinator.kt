package com.koushik4475.we_secure

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.work.*
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** The same queue owns manual audits, scheduled audits, and all database mutations. */
class AuditCoordinator private constructor(private val context: Application) {
    companion object {
        private const val WORK = "we-secure-guardian"
        private const val CHANNEL = "privacy-changes"
        private const val CHANNEL_HIGH = "privacy-changes-high"
        private const val NOTICE = 41
        private const val PREFS_GUARDIAN = "we_secure_guardian"
        private const val KEY_WATCH_ENABLED_AT_MS = "watch_enabled_at_ms"
        private const val KEY_WATCH_NOTIFIED_PREFIX = "watch_notified_"
        private const val WATCH_NOTICE_BASE = 100
        private val TWELVE_HOURS_MS = TimeUnit.HOURS.toMillis(12)

        const val EXTRA_NAV_ROUTE = "we_secure_nav_route"
        const val ROUTE_ALERTS = "alerts"
        const val ROUTE_LIVE_WATCH = "live_watch"

        @Volatile private var instance: AuditCoordinator? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: AuditCoordinator(context.applicationContext as Application).also { instance = it }
        }
    }

    // First access is queued by the host API or made by a background worker.
    // Failed initializations remain retryable without replacing the user's data.
    val db by lazy {
        val helper = WeSecureDatabase(context)
        try {
            helper.interrupted()
            helper
        } catch (failure: Throwable) {
            helper.close()
            throw failure
        }
    }
    val scanner by lazy { DeviceAuditScanner(context, db) }
    private val liveWatchManager by lazy { LiveWatchManager.get(context, db) }
    val queue = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val manager by lazy { WorkManager.getInstance(context) }
    private val notices = context.getSystemService(NotificationManager::class.java)
    private val prefs by lazy { context.getSharedPreferences(PREFS_GUARDIAN, Context.MODE_PRIVATE) }
    private val busy = AtomicBoolean()
    private val manualCancel = AtomicBoolean()
    private val generation = AtomicLong(0)
    @Volatile var listener: ((ScanProgressEvent) -> Unit)? = null
    @Volatile private var activeScanId: String? = null
    @Volatile private var activeWorker: AtomicBoolean? = null
    @Volatile private var suspended = false
    @Volatile private var resetting = false
    @Volatile private var lastProgress: ScanProgressEvent? = null
    @Volatile private var lastTerminalProgress: ScanProgressEvent? = null

    init {
        queue.execute {
            runCatching {
                db.interrupted()
                if (db.isWatchEnabled()) {
                    if (getWatchEnabledAtMs() <= 0L) {
                        setWatchEnabledAtMs(System.currentTimeMillis())
                    }
                    ensureGuardianChannels()
                    enqueuePeriodicGuardianWork()
                }
            }
        }
    }

    fun attach(receiver: (ScanProgressEvent) -> Unit) {
        val deliver = {
            listener = receiver
            val current = lastProgress
            val terminal = lastTerminalProgress
            if (current != null) {
                receiver(current)
            } else if (terminal != null) {
                lastTerminalProgress = null
                receiver(terminal)
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) deliver() else main.post(deliver)
    }

    private fun dispatch(event: ScanProgressEvent, opGen: Long = generation.get()) {
        main.post {
            if (resetting || generation.get() != opGen) return@post
            if (event.done) {
                lastProgress = null
                if (activeScanId == event.scanId) {
                    activeScanId = null
                }
                val currentListener = listener
                if (currentListener != null) {
                    lastTerminalProgress = null
                    currentListener.invoke(event)
                } else {
                    lastTerminalProgress = event
                }
            } else {
                lastProgress = event
                listener?.invoke(event)
            }
        }
    }

    @Synchronized
    fun start(type: ScanType): String {
        check(!resetting) { "Audit data reset in progress" }
        if (!busy.compareAndSet(false, true)) {
            val existing = activeScanId
            if (existing != null) return existing
            throw IllegalStateException("A scheduled audit is currently running. Please wait a moment and retry.")
        }
        manualCancel.set(false)
        lastTerminalProgress = null
        val id = scanner.newScanId()
        activeScanId = id
        val opGen = generation.get()
        lastProgress = ScanProgressEvent(
            scanId = id,
            step = "QUEUED",
            progress = 0.0,
            currentLabel = "Starting scan...",
            done = false,
            error = null,
            processedCount = 0L,
            totalCount = 0L
        )
        queue.execute {
            try {
                if (resetting || generation.get() != opGen) return@execute
                scanner.runScan(id, type, manualCancel) { event ->
                    dispatch(event, opGen)
                }
            } catch (_: Exception) {
                if (!resetting && generation.get() == opGen) {
                    runCatching { db.interrupted("failed") }
                    dispatch(
                        ScanProgressEvent(
                            scanId = id,
                            step = "ERROR",
                            progress = 1.0,
                            currentLabel = "Scan failed",
                            done = true,
                            error = "Scan failed. Please retry.",
                            processedCount = 0L,
                            totalCount = 0L
                        ),
                        opGen
                    )
                }
            } finally {
                if (activeScanId == id) {
                    activeScanId = null
                }
                busy.set(false)
            }
        }
        return id
    }

    fun cancel() { manualCancel.set(true) }

    fun status(): WatchStatus {
        val enabled = db.isWatchEnabled() && !suspended
        val workInfos = runCatching { manager.getWorkInfosForUniqueWork(WORK).get() }.getOrDefault(emptyList())
        val scheduled = enabled && workInfos.any { !it.state.isFinished }
        val blocked = enabled && workInfos.any { it.state == WorkInfo.State.BLOCKED }
        val backgroundRestricted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isBackgroundRestricted == true
        } else {
            false
        }
        val success = db.guardianSuccess()
        val problem = db.guardianError()
        val highImportance = notices.getNotificationChannel(CHANNEL_HIGH)?.importance
        val defaultImportance = notices.getNotificationChannel(CHANNEL)?.importance
        val canNotify = notices.areNotificationsEnabled() &&
            (highImportance != NotificationManager.IMPORTANCE_NONE ||
                defaultImportance != NotificationManager.IMPORTANCE_NONE)
        val running = enabled && activeWorker != null
        val now = System.currentTimeMillis()
        val enabledAt = getWatchEnabledAtMs()
        val delayed = (success != null && now - success > TWELVE_HOURS_MS) ||
            (success == null && enabledAt > 0L && now - enabledAt > TWELVE_HOURS_MS)
        val state = when {
            !enabled -> "Off"
            backgroundRestricted || blocked -> "Restricted"
            !scheduled -> "Scheduling unavailable"
            running -> "Checking"
            problem != null -> "Failed"
            delayed -> "Delayed"
            else -> "Scheduled"
        }
        return WatchStatus(enabled, true, state, scheduled, running, canNotify, success, problem)
    }

    @Synchronized
    fun suspendWatch() {
        suspended = true
        activeWorker?.set(true)
        notices.cancel(NOTICE)
    }

    fun configure(enabled: Boolean) {
        if (!enabled) {
            suspendWatch()
            setWatchEnabledAtMs(0L)
            db.setWatchEnabled(false)
            manager.cancelUniqueWork(WORK).result.get()
            return
        }
        val opGen = generation.get()
        require(db.getLatestCompletedScan() != null) { "Run a scan first" }
        ensureGuardianChannels()
        enqueuePeriodicGuardianWork()
        if (!resetting && generation.get() == opGen) {
            if (getWatchEnabledAtMs() <= 0L) {
                setWatchEnabledAtMs(System.currentTimeMillis())
            }
            db.setWatchEnabled(true)
            suspended = false
        }
    }

    fun beginReset() {
        generation.incrementAndGet()
        resetting = true
        suspendWatch()
        cancel()
    }

    fun reset() {
        try {
            suspended = true
            activeWorker?.set(true)
            manualCancel.set(true)
            activeScanId = null
            lastProgress = null
            lastTerminalProgress = null

            val failures = mutableListOf<Throwable>()
            runCatching { liveWatchManager.deleteWatchHistory() }.onFailure { failures.add(it) }
            runCatching { prefs.edit().clear().apply() }.onFailure { failures.add(it) }
            runCatching { setWatchEnabledAtMs(0L) }.onFailure { failures.add(it) }
            runCatching { db.setWatchEnabled(false) }.onFailure { failures.add(it) }
            runCatching { manager.cancelUniqueWork(WORK).result.get() }.onFailure { failures.add(it) }
            runCatching { db.deleteAllData() }.onFailure { failures.add(it) }
            runCatching { notices.cancelAll() }.onFailure { failures.add(it) }
            if (failures.isNotEmpty()) {
                throw failures.first()
            }
        } finally {
            resetting = false
        }
    }

    fun runScheduled(stop: AtomicBoolean): Boolean {
        val opGen = generation.get()
        if (suspended || resetting || stop.get() || !db.isWatchEnabled() || generation.get() != opGen) return true
        if (!busy.compareAndSet(false, true)) return false
        activeWorker = stop
        try {
            if (suspended || resetting || generation.get() != opGen) return true
            val summary = scanner.runScan(scanner.newScanId(), ScanType.QUICK, stop) {}
            if (stop.get() || suspended || resetting || generation.get() != opGen) return true
            val ok = summary.status == "completed"
            db.setGuardianResult(ok)
            if (ok) {
                val alerts = db.getFindings(summary.id).filter {
                    it.ruleId == RiskRules.RULE_AL3_ACCESS_GAINED && it.status == FindingStatus.OPEN
                }
                if (alerts.isNotEmpty()) {
                    notifyChange(alerts)
                }
                if (db.isLiveWatchSummariesEnabled() && !stop.get() && !suspended && !resetting) {
                    val reviewCandidates = runCatching {
                        liveWatchManager.refreshBackgroundSummaries()
                    }.getOrDefault(emptyList())
                    for ((pkg, utcDayMs) in reviewCandidates) {
                        val key = "$KEY_WATCH_NOTIFIED_PREFIX$pkg"
                        if (prefs.getLong(key, -1L) != utcDayMs) {
                            prefs.edit().putLong(key, utcDayMs).apply()
                            notifyLiveWatchReview(pkg)
                        }
                    }
                }
            }
            return ok
        } catch (_: Exception) {
            if (!resetting && generation.get() == opGen) {
                runCatching { db.interrupted("failed"); db.setGuardianResult(false) }
            }
            return false
        } finally {
            activeWorker = null
            busy.set(false)
        }
    }

    private fun ensureGuardianChannels() {
        notices.createNotificationChannel(
            NotificationChannel(
                CHANNEL_HIGH,
                "Urgent privacy changes",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerts for new high-severity permission or access changes"
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            }
        )
        notices.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                "Privacy changes",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Alerts for privacy changes that need review"
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            }
        )
    }

    private fun enqueuePeriodicGuardianWork() {
        val request = PeriodicWorkRequest.Builder(GuardianWorker::class.java, 6, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()
        manager.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request).result.get()
    }

    private fun getWatchEnabledAtMs(): Long = prefs.getLong(KEY_WATCH_ENABLED_AT_MS, 0L)

    private fun setWatchEnabledAtMs(value: Long) {
        prefs.edit().apply {
            if (value <= 0L) remove(KEY_WATCH_ENABLED_AT_MS) else putLong(KEY_WATCH_ENABLED_AT_MS, value)
        }.apply()
    }

    @Synchronized
    private fun notifyChange(alerts: List<FindingItem>) {
        if (!notices.areNotificationsEnabled() || suspended || resetting) return
        ensureGuardianChannels()
        val hasHigh = alerts.any { it.severity == Severity.CRITICAL || it.severity == Severity.HIGH }
        val channelId = if (hasHigh) CHANNEL_HIGH else CHANNEL
        val open = PendingIntent.getActivity(
            context,
            NOTICE,
            Intent(context, MainActivity::class.java).putExtra(EXTRA_NAV_ROUTE, ROUTE_ALERTS),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val discreet = runCatching { db.isDiscreetNotificationsEnabled() }.getOrDefault(false)
        val privateText = when {
            discreet -> "We-Secure found a change to review."
            alerts.size == 1 -> "${alerts.first().target} gained new powerful access."
            else -> "${alerts.size} apps gained new powerful access."
        }
        val accentColor = ContextCompat.getColor(context, R.color.sentinel_amber)
        val publicFallback = Notification.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_sentinel)
            .setColor(accentColor)
            .setContentTitle("We-Secure")
            .setContentText("We-Secure found a change to review.")
            .build()
        val message = Notification.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_sentinel)
            .setColor(accentColor)
            .setContentTitle("We-Secure")
            .setContentText(privateText)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(publicFallback)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try { notices.notify(NOTICE, message) } catch (_: SecurityException) { /* permission revoked */ }
    }

    @Synchronized
    private fun notifyLiveWatchReview(packageName: String) {
        if (!notices.areNotificationsEnabled() || suspended || resetting) return
        ensureGuardianChannels()
        val open = PendingIntent.getActivity(
            context,
            WATCH_NOTICE_BASE,
            Intent(context, MainActivity::class.java).putExtra(EXTRA_NAV_ROUTE, ROUTE_LIVE_WATCH),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val discreet = runCatching { db.isDiscreetNotificationsEnabled() }.getOrDefault(true)
        val privateText = if (discreet) {
            "We-Secure found network activity to review."
        } else {
            "Review recent network activity for an app in Live Watch."
        }
        // Never expose app names or byte counts on the lock screen
        val accentColor = ContextCompat.getColor(context, R.color.sentinel_amber)
        val publicFallback = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_sentinel)
            .setColor(accentColor)
            .setContentTitle("We-Secure")
            .setContentText("We-Secure found network activity to review.")
            .build()
        val message = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_sentinel)
            .setColor(accentColor)
            .setContentTitle("We-Secure")
            .setContentText(privateText)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(publicFallback)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        val noticeId = WATCH_NOTICE_BASE + (packageName.hashCode() and 0x7FFF)
        try { notices.notify(noticeId, message) } catch (_: SecurityException) { /* permission revoked */ }
    }
}

class GuardianWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    private val stop = AtomicBoolean()
    override fun onStopped() { stop.set(true) }
    override fun doWork(): Result {
        val coordinator = AuditCoordinator.get(applicationContext)
        return try {
            val ok = coordinator.queue.submit<Boolean> { coordinator.runScheduled(stop) }.get()
            if (ok) Result.success() else if (runAttemptCount < 2) Result.retry() else Result.failure()
        } catch (_: Exception) {
            stop.set(true)
            Result.retry()
        }
    }
}

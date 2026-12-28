package com.koushik4475.we_secure

import android.app.*
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.work.*
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** The same queue owns manual audits, scheduled audits, and all database mutations. */
class AuditCoordinator private constructor(private val context: Application) {
    companion object {
        private const val WORK = "we-secure-guardian"
        private const val CHANNEL = "privacy-changes"
        private const val NOTICE = 41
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
    val queue = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val manager by lazy { WorkManager.getInstance(context) }
    private val notices = context.getSystemService(NotificationManager::class.java)
    private val busy = AtomicBoolean()
    private val manualCancel = AtomicBoolean()
    @Volatile var listener: ((ScanProgressEvent) -> Unit)? = null
    @Volatile private var activeWorker: AtomicBoolean? = null
    @Volatile private var suspended = false
    @Volatile private var resetting = false
    private var lastProgress: ScanProgressEvent? = null

    fun attach(receiver: (ScanProgressEvent) -> Unit) {
        listener = receiver
        lastProgress?.let(receiver)
    }

    private fun dispatch(event: ScanProgressEvent) {
        main.post {
            lastProgress = if (event.done) null else event
            if (!resetting) listener?.invoke(event)
        }
    }

    fun start(type: ScanType): String {
        check(!resetting && busy.compareAndSet(false, true)) { "Audit busy" }
        manualCancel.set(false)
        val id = scanner.newScanId()
        queue.execute {
            try {
                scanner.runScan(id, type, manualCancel, ::dispatch)
            } catch (_: Exception) {
                runCatching { db.interrupted("failed") }
                dispatch(ScanProgressEvent(id, "ERROR", 1.0, "Scan failed", true, "Scan failed. Please retry."))
            } finally {
                busy.set(false)
            }
        }
        return id
    }

    fun cancel() { manualCancel.set(true) }

    fun status(): WatchStatus {
        val enabled = db.isWatchEnabled() && !suspended
        val scheduled = enabled && manager.getWorkInfosForUniqueWork(WORK).get().any { !it.state.isFinished }
        val success = db.guardianSuccess()
        val problem = db.guardianError()
        val canNotify = notices.areNotificationsEnabled() &&
            notices.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
        val running = enabled && activeWorker != null
        val state = when {
            !enabled -> "Off"
            !scheduled -> "Scheduling unavailable"
            running -> "Checking"
            problem != null -> "Failed"
            success != null && System.currentTimeMillis() - success > TimeUnit.HOURS.toMillis(12) -> "Delayed"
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
            db.setWatchEnabled(false)
            manager.cancelUniqueWork(WORK).result.get()
            return
        }
        require(db.getLatestCompletedScan() != null) { "Run a scan first" }
        notices.createNotificationChannel(NotificationChannel(CHANNEL, "Privacy changes", NotificationManager.IMPORTANCE_DEFAULT))
        val request = PeriodicWorkRequest.Builder(GuardianWorker::class.java, 6, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build()).build()
        manager.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request).result.get()
        db.setWatchEnabled(true)
        suspended = false
    }

    fun beginReset() {
        resetting = true
        suspendWatch()
        cancel()
    }

    fun reset() {
        try {
            configure(false)
            db.deleteAllData()
            notices.cancel(NOTICE)
        } finally {
            resetting = false
        }
    }

    fun runScheduled(stop: AtomicBoolean): Boolean {
        if (suspended || resetting || stop.get() || !db.isWatchEnabled()) return true
        if (!busy.compareAndSet(false, true)) return false
        activeWorker = stop
        try {
            if (suspended || resetting) return true
            val summary = scanner.runScan(scanner.newScanId(), ScanType.QUICK, stop) {}
            if (stop.get() || suspended || resetting) return true
            val ok = summary.status == "completed"
            db.setGuardianResult(ok)
            if (ok && db.getFindings(summary.id).any {
                    it.ruleId == RiskRules.RULE_AL3_ACCESS_GAINED && it.status == FindingStatus.OPEN
                }) notifyChange()
            return ok
        } catch (_: Exception) {
            runCatching { db.interrupted("failed"); db.setGuardianResult(false) }
            return false
        } finally {
            activeWorker = null
            busy.set(false)
        }
    }

    @Synchronized
    private fun notifyChange() {
        if (!notices.areNotificationsEnabled() || suspended || resetting) return
        val open = PendingIntent.getActivity(context, NOTICE, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val message = Notification.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("We-Secure").setContentText("A privacy change needs review.")
            .setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(open).setAutoCancel(true).build()
        try { notices.notify(NOTICE, message) } catch (_: SecurityException) { /* permission revoked */ }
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

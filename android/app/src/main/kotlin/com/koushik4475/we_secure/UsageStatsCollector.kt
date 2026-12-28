package com.koushik4475.we_secure

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.os.UserManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

internal data class UsageCollectorResult(
    val items: List<WatchActivityItem>,
    val status: WatchStatusCode,
    val usageAccessGranted: Boolean,
    val gapReason: String?
)

/**
 * Pure, testable interval tracker and deduplicator for UsageEvents.
 * Never stores activity class names—only packageName, appLabel, coarse event type, and times.
 */
internal class UsageIntervalTracker(
    private val maxSeenEvents: Int = 2048
) {
    data class OpenInterval(
        val id: String,
        val packageName: String,
        val appLabel: String,
        val category: String,
        val signalType: String,
        val startMs: Long
    )

    data class RawUsageEvent(
        val packageName: String,
        val eventType: Int,
        val timestampMs: Long
    )

    private val seenKeys = object : LinkedHashMap<String, Long>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean {
            return size > maxSeenEvents
        }
    }

    // Keyed by "${packageName}:${category}"
    private val openIntervals = LinkedHashMap<String, OpenInterval>()
    private var lastBootTimeMs: Long = 0L

    @Synchronized
    fun reset() {
        seenKeys.clear()
        openIntervals.clear()
        lastBootTimeMs = 0L
    }

    @Synchronized
    fun openIntervalCount(): Int = openIntervals.size

    @Synchronized
    fun hasOpenInterval(packageName: String, category: String): Boolean =
        openIntervals.containsKey("$packageName:$category")

    @Synchronized
    fun processEvents(
        events: List<RawUsageEvent>,
        nowMs: Long,
        bootTimeMs: Long,
        historyAvailable: Boolean,
        labelResolver: (String) -> String
    ): List<WatchActivityItem> {
        val output = mutableListOf<WatchActivityItem>()

        // Expire open intervals on reboot or missing history
        val rebooted = lastBootTimeMs > 0L && abs(bootTimeMs - lastBootTimeMs) > 5_000L
        if (rebooted || !historyAvailable) {
            val reason = if (rebooted) {
                "Device rebooted; open interval expired"
            } else {
                "Usage history unavailable; open interval expired"
            }
            output.addAll(expireAllOpenIntervalsLocked(nowMs, WatchStatusCode.PARTIAL, reason))
        }
        lastBootTimeMs = bootTimeMs

        val sorted = events.sortedBy { it.timestampMs }
        for (ev in sorted) {
            if (ev.packageName.isBlank()) continue
            val dedupKey = "${ev.packageName}:${ev.eventType}:${ev.timestampMs}"
            if (seenKeys.containsKey(dedupKey)) continue
            seenKeys[dedupKey] = ev.timestampMs

            val label = labelResolver(ev.packageName)
            when (ev.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    val key = "${ev.packageName}:activity"
                    val id = "usage_act_${ev.packageName}_${ev.timestampMs}"
                    openIntervals[key] = OpenInterval(
                        id = id,
                        packageName = ev.packageName,
                        appLabel = label,
                        category = "activity",
                        signalType = "activity_resumed",
                        startMs = ev.timestampMs
                    )
                    output.add(
                        WatchActivityItem(
                            id = id,
                            observedAtMs = ev.timestampMs,
                            eventStartMs = ev.timestampMs,
                            eventEndMs = null,
                            category = "activity",
                            packageName = ev.packageName,
                            appLabel = label,
                            profileScope = "current_user",
                            source = "usage_stats",
                            signalType = "activity_resumed",
                            summary = "Activity resumed at ${formatTime(ev.timestampMs)}",
                            classification = WatchClassification.HISTORY,
                            reviewState = WatchReviewState.PENDING,
                            bytes = null,
                            baselineMedianBytes = null,
                            sampleCount = null,
                            status = WatchStatusCode.AVAILABLE,
                            gapReason = null,
                            reviewedAtMs = null
                        )
                    )
                }

                UsageEvents.Event.ACTIVITY_PAUSED -> {
                    val key = "${ev.packageName}:activity"
                    val open = openIntervals.remove(key)
                    val startMs = open?.startMs
                    val itemId = open?.id ?: "usage_act_pause_${ev.packageName}_${ev.timestampMs}"
                    // Never label paused apps as running
                    output.add(
                        WatchActivityItem(
                            id = itemId,
                            observedAtMs = ev.timestampMs,
                            eventStartMs = startMs,
                            eventEndMs = ev.timestampMs,
                            category = "activity",
                            packageName = ev.packageName,
                            appLabel = label,
                            profileScope = "current_user",
                            source = "usage_stats",
                            signalType = "activity_paused",
                            summary = "Activity paused at ${formatTime(ev.timestampMs)}",
                            classification = WatchClassification.HISTORY,
                            reviewState = WatchReviewState.PENDING,
                            bytes = null,
                            baselineMedianBytes = null,
                            sampleCount = null,
                            status = WatchStatusCode.AVAILABLE,
                            gapReason = null,
                            reviewedAtMs = null
                        )
                    )
                }

                UsageEvents.Event.FOREGROUND_SERVICE_START -> {
                    val key = "${ev.packageName}:service"
                    val id = "usage_svc_${ev.packageName}_${ev.timestampMs}"
                    openIntervals[key] = OpenInterval(
                        id = id,
                        packageName = ev.packageName,
                        appLabel = label,
                        category = "service",
                        signalType = "foreground_service_start",
                        startMs = ev.timestampMs
                    )
                    output.add(
                        WatchActivityItem(
                            id = id,
                            observedAtMs = ev.timestampMs,
                            eventStartMs = ev.timestampMs,
                            eventEndMs = null,
                            category = "service",
                            packageName = ev.packageName,
                            appLabel = label,
                            profileScope = "current_user",
                            source = "usage_stats",
                            signalType = "foreground_service_start",
                            summary = "Service start observed at ${formatTime(ev.timestampMs)}",
                            classification = WatchClassification.HISTORY,
                            reviewState = WatchReviewState.PENDING,
                            bytes = null,
                            baselineMedianBytes = null,
                            sampleCount = null,
                            status = WatchStatusCode.AVAILABLE,
                            gapReason = null,
                            reviewedAtMs = null
                        )
                    )
                }

                UsageEvents.Event.FOREGROUND_SERVICE_STOP -> {
                    val key = "${ev.packageName}:service"
                    val open = openIntervals.remove(key)
                    val startMs = open?.startMs
                    val itemId = open?.id ?: "usage_svc_stop_${ev.packageName}_${ev.timestampMs}"
                    val summary = if (startMs != null && ev.timestampMs >= startMs) {
                        val secs = ((ev.timestampMs - startMs) / 1000L).coerceAtLeast(0L)
                        "Service stopped at ${formatTime(ev.timestampMs)} (${secs}s)"
                    } else {
                        "Service stopped at ${formatTime(ev.timestampMs)}"
                    }
                    output.add(
                        WatchActivityItem(
                            id = itemId,
                            observedAtMs = ev.timestampMs,
                            eventStartMs = startMs,
                            eventEndMs = ev.timestampMs,
                            category = "service",
                            packageName = ev.packageName,
                            appLabel = label,
                            profileScope = "current_user",
                            source = "usage_stats",
                            signalType = "foreground_service_stop",
                            summary = summary,
                            classification = WatchClassification.HISTORY,
                            reviewState = WatchReviewState.PENDING,
                            bytes = null,
                            baselineMedianBytes = null,
                            sampleCount = null,
                            status = WatchStatusCode.AVAILABLE,
                            gapReason = null,
                            reviewedAtMs = null
                        )
                    )
                }
            }
        }
        return output
    }

    @Synchronized
    fun expireOnAccessLost(nowMs: Long): List<WatchActivityItem> {
        return expireAllOpenIntervalsLocked(
            nowMs = nowMs,
            status = WatchStatusCode.DENIED,
            reason = "Usage access revoked; open interval expired"
        )
    }

    private fun expireAllOpenIntervalsLocked(
        nowMs: Long,
        status: WatchStatusCode,
        reason: String
    ): List<WatchActivityItem> {
        if (openIntervals.isEmpty()) return emptyList()
        val expired = openIntervals.values.map { open ->
            WatchActivityItem(
                id = open.id,
                observedAtMs = nowMs,
                eventStartMs = open.startMs,
                eventEndMs = nowMs,
                category = open.category,
                packageName = open.packageName,
                appLabel = open.appLabel,
                profileScope = "current_user",
                source = "usage_stats",
                signalType = open.signalType,
                summary = if (open.category == "service") {
                    "Service start observed at ${formatTime(open.startMs)} (expired)"
                } else {
                    "Activity resumed at ${formatTime(open.startMs)} (expired)"
                },
                classification = WatchClassification.UNKNOWN,
                reviewState = WatchReviewState.PENDING,
                bytes = null,
                baselineMedianBytes = null,
                sampleCount = null,
                status = status,
                gapReason = reason,
                reviewedAtMs = null
            )
        }
        openIntervals.clear()
        return expired
    }

    private fun formatTime(timestampMs: Long): String {
        val formatter = SimpleDateFormat("HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getDefault()
        }
        return formatter.format(Date(timestampMs))
    }
}

class UsageStatsCollector(private val context: Context) {
    companion object {
        private const val OVERLAP_MS = 60_000L
        private const val INITIAL_LOOKBACK_MS = 3_600_000L // 1 hour on first poll
    }

    private val tracker = UsageIntervalTracker()
    @Volatile private var lastQueryEndMs: Long = 0L

    fun isUsageAccessGranted(): Boolean {
        return try {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
                ?: return false
            val mode = appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
            if (mode == AppOpsManager.MODE_ALLOWED) {
                true
            } else if (mode == AppOpsManager.MODE_DEFAULT) {
                context.checkCallingOrSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) ==
                    PackageManager.PERMISSION_GRANTED
            } else {
                false
            }
        } catch (_: SecurityException) {
            false
        } catch (_: Exception) {
            false
        }
    }

    fun reset() {
        lastQueryEndMs = 0L
        tracker.reset()
    }

    internal fun collectRecentEvents(nowMs: Long = System.currentTimeMillis()): UsageCollectorResult {
        if (!isUsageAccessGranted()) {
            val expired = tracker.expireOnAccessLost(nowMs)
            return UsageCollectorResult(
                items = expired,
                status = WatchStatusCode.DENIED,
                usageAccessGranted = false,
                gapReason = "Usage access permission not granted"
            )
        }

        val userManager = context.getSystemService(Context.USER_SERVICE) as? UserManager
        if (userManager != null && !userManager.isUserUnlocked) {
            return UsageCollectorResult(
                items = emptyList(),
                status = WatchStatusCode.DELAYED,
                usageAccessGranted = true,
                gapReason = "User profile is locked; usage events unavailable"
            )
        }

        val usageStatsManager = try {
            context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
        } catch (_: Exception) {
            null
        }
        if (usageStatsManager == null) {
            return UsageCollectorResult(
                items = emptyList(),
                status = WatchStatusCode.UNSUPPORTED,
                usageAccessGranted = true,
                gapReason = "UsageStatsManager unavailable"
            )
        }

        val queryStartMs = if (lastQueryEndMs > 0L) {
            (lastQueryEndMs - OVERLAP_MS).coerceAtLeast(0L)
        } else {
            (nowMs - INITIAL_LOOKBACK_MS).coerceAtLeast(0L)
        }

        return try {
            val usageEvents = usageStatsManager.queryEvents(queryStartMs, nowMs)
            if (usageEvents == null) {
                val bootTimeMs = nowMs - SystemClock.elapsedRealtime()
                val expired = tracker.processEvents(emptyList(), nowMs, bootTimeMs, false) { it }
                return UsageCollectorResult(
                    items = expired,
                    status = WatchStatusCode.PARTIAL,
                    usageAccessGranted = true,
                    gapReason = "UsageEvents returned null"
                )
            }

            val rawEvents = mutableListOf<UsageIntervalTracker.RawUsageEvent>()
            val event = UsageEvents.Event()
            while (usageEvents.hasNextEvent()) {
                if (!usageEvents.getNextEvent(event)) break
                val type = event.eventType
                val isSupportedEvent = type == UsageEvents.Event.ACTIVITY_RESUMED ||
                    type == UsageEvents.Event.ACTIVITY_PAUSED ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                        (type == UsageEvents.Event.FOREGROUND_SERVICE_START ||
                            type == UsageEvents.Event.FOREGROUND_SERVICE_STOP))
                if (isSupportedEvent && !event.packageName.isNullOrBlank()) {
                    // Never read or store event.className
                    rawEvents.add(
                        UsageIntervalTracker.RawUsageEvent(
                            packageName = event.packageName,
                            eventType = type,
                            timestampMs = event.timeStamp
                        )
                    )
                }
            }

            lastQueryEndMs = nowMs
            val bootTimeMs = nowMs - SystemClock.elapsedRealtime()
            val pm = context.packageManager
            val labelCache = HashMap<String, String>()
            val items = tracker.processEvents(
                events = rawEvents,
                nowMs = nowMs,
                bootTimeMs = bootTimeMs,
                historyAvailable = true
            ) { pkg ->
                labelCache.getOrPut(pkg) { resolveAppLabel(pm, pkg) }
            }

            UsageCollectorResult(
                items = items,
                status = WatchStatusCode.AVAILABLE,
                usageAccessGranted = true,
                gapReason = null
            )
        } catch (_: SecurityException) {
            val expired = tracker.expireOnAccessLost(nowMs)
            UsageCollectorResult(
                items = expired,
                status = WatchStatusCode.DENIED,
                usageAccessGranted = false,
                gapReason = "UsageStatsManager access denied"
            )
        } catch (_: IllegalStateException) {
            UsageCollectorResult(
                items = emptyList(),
                status = WatchStatusCode.DELAYED,
                usageAccessGranted = true,
                gapReason = "User profile locked or usage service unavailable"
            )
        } catch (e: Exception) {
            UsageCollectorResult(
                items = emptyList(),
                status = WatchStatusCode.ERROR,
                usageAccessGranted = true,
                gapReason = "Usage stats query failed: ${e.javaClass.simpleName}"
            )
        }
    }

    private fun resolveAppLabel(pm: PackageManager, packageName: String): String {
        return try {
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            pm.getApplicationLabel(appInfo).toString().ifBlank { packageName }
        } catch (_: Exception) {
            packageName
        }
    }
}

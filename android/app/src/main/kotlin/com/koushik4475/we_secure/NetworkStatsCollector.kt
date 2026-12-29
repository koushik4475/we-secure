package com.koushik4475.we_secure

import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.os.Build
import android.os.RemoteException
import android.os.UserManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal data class NetworkRefreshResult(
    val status: WatchStatusCode,
    val missingIntervals: List<String>,
    val gapReason: String?,
    val reviewRows: List<WeSecureDatabase.WatchTrafficSummaryRow>
)

class NetworkStatsCollector(
    private val context: Context,
    private val db: WeSecureDatabase,
    private val usageStatsCollector: UsageStatsCollector
) {
    companion object {
        const val DAY_MS = 86_400_000L
        const val REFRESH_COOLDOWN_MS = 15L * 60L * 1000L
        private const val BASELINE_HISTORY_DAYS = 14
        private const val NETWORK_WIFI = "wifi"
        private const val NETWORK_MOBILE = "mobile"
    }

    private data class UidByteTotals(
        var allTx: Long = 0L,
        var allRx: Long = 0L,
        var hasAllState: Boolean = false,
        var splitTx: Long = 0L,
        var splitRx: Long = 0L
    ) {
        fun effectiveTx(): Long = if (hasAllState) allTx else splitTx
        fun effectiveRx(): Long = if (hasAllState) allRx else splitRx
    }

    private data class PackageIdentity(
        val packageName: String,
        val appLabel: String,
        val uid: Int,
        val installIdentity: String,
        val unique: Boolean,
        val firstInstallTimeMs: Long
    )

    @Volatile
    private var cachedMissingDays: Map<Long, List<String>> = emptyMap()
    @Volatile
    private var cachedRefreshStatus: WatchStatusCode = WatchStatusCode.AVAILABLE
    @Volatile
    private var cachedGapReason: String? = null

    fun isSupported(): Boolean =
        runCatching { context.getSystemService(Context.NETWORK_STATS_SERVICE) as? NetworkStatsManager != null }
            .getOrDefault(false)

    fun resolveInstallIdentity(packageName: String): String {
        val pm = context.packageManager
        return try {
            val info = getPackageInfoCompat(pm, packageName)
            val uid = info.applicationInfo?.uid ?: -1
            val certHash = computeSignerHash(info)
            "current_user:$uid:${info.packageName}:${info.firstInstallTime}:$certHash"
        } catch (_: Exception) {
            ""
        }
    }

    internal fun refreshIfNeeded(
        force: Boolean = false,
        nowMs: Long = System.currentTimeMillis(),
        expectedGeneration: Long = 0L,
        generationProvider: () -> Long = { 0L }
    ): NetworkRefreshResult {
        val lastRefresh = db.getLiveWatchLastRefreshMs()
        if (!force && lastRefresh != null && nowMs >= lastRefresh && (nowMs - lastRefresh) < REFRESH_COOLDOWN_MS) {
            return NetworkRefreshResult(
                status = cachedRefreshStatus,
                missingIntervals = cachedMissingDays.values.flatten(),
                gapReason = cachedGapReason,
                reviewRows = emptyList()
            )
        }
        return refresh(nowMs, expectedGeneration, generationProvider)
    }

    internal fun refresh(
        nowMs: Long = System.currentTimeMillis(),
        expectedGeneration: Long = 0L,
        generationProvider: () -> Long = { 0L }
    ): NetworkRefreshResult {
        val usageAccessGranted = usageStatsCollector.isUsageAccessGranted()
        if (!usageAccessGranted) {
            return NetworkRefreshResult(
                status = WatchStatusCode.DENIED,
                missingIntervals = listOf("All intervals (usage access denied)"),
                gapReason = "Usage access permission required for per-app network stats",
                reviewRows = emptyList()
            )
        }

        val userManager = context.getSystemService(Context.USER_SERVICE) as? UserManager
        if (userManager != null && !userManager.isUserUnlocked) {
            return NetworkRefreshResult(
                status = WatchStatusCode.DELAYED,
                missingIntervals = listOf("User profile locked"),
                gapReason = "User profile is locked; network stats unavailable",
                reviewRows = emptyList()
            )
        }

        val nsm = try {
            context.getSystemService(Context.NETWORK_STATS_SERVICE) as? NetworkStatsManager
        } catch (_: Exception) {
            null
        }
        if (nsm == null) {
            return NetworkRefreshResult(
                status = WatchStatusCode.UNSUPPORTED,
                missingIntervals = listOf("NetworkStatsManager unavailable"),
                gapReason = "NetworkStatsManager unavailable",
                reviewRows = emptyList()
            )
        }

        val lastRefresh = db.getLiveWatchLastRefreshMs()
        val clockDiscontinuity = lastRefresh != null && nowMs < (lastRefresh - 60_000L)

        val todayStartUtcMs = (nowMs / DAY_MS) * DAY_MS
        val historyStartUtcMs = todayStartUtcMs - BASELINE_HISTORY_DAYS.toLong() * DAY_MS
        val existingRows = db.getWatchTrafficSummaries(historyStartUtcMs)
        val existingById = existingRows.associateBy { it.id }

        val identitiesByUid = buildPackageIdentitiesByUid()
        val missingIntervals = mutableListOf<String>()
        val missingByDay = LinkedHashMap<Long, MutableList<String>>()
        val collectedRows = mutableListOf<WeSecureDatabase.WatchTrafficSummaryRow>()
        val collectedById = LinkedHashMap<String, WeSecureDatabase.WatchTrafficSummaryRow>()

        // Distinct, non-overlapping completed UTC day intervals (excluding today)
        val networkTypes = listOf(
            ConnectivityManager.TYPE_WIFI to NETWORK_WIFI,
            ConnectivityManager.TYPE_MOBILE to NETWORK_MOBILE
        )

        var anyError = false
        for (dayOffset in BASELINE_HISTORY_DAYS downTo 1) {
            val dayStartMs = todayStartUtcMs - dayOffset.toLong() * DAY_MS
            val dayEndMs = dayStartMs + DAY_MS

            for ((androidNetType, netLabel) in networkTypes) {
                val bucketsResult = queryNetworkDay(nsm, androidNetType, dayStartMs, dayEndMs)
                if (bucketsResult == null) {
                    anyError = true
                    val label = "${formatUtcDate(dayStartMs)} ($netLabel)"
                    missingIntervals.add(label)
                    missingByDay.getOrPut(dayStartMs) { mutableListOf() }.add(label)
                    continue
                }

                for ((uid, totals) in bucketsResult) {
                    val tx = totals.effectiveTx()
                    val rx = totals.effectiveRx()
                    if (tx <= 0L && rx <= 0L) continue

                    val identity = identitiesByUid[uid] ?: PackageIdentity(
                        packageName = "uid:$uid",
                        appLabel = "UID $uid",
                        uid = uid,
                        installIdentity = "current_user:$uid:unknown",
                        unique = false,
                        firstInstallTimeMs = 0L
                    )
                    if (identity.firstInstallTimeMs > 0L && dayEndMs <= identity.firstInstallTimeMs) {
                        continue
                    }

                    val rowId = "${dayStartMs}_${identity.packageName}_$netLabel"
                    val mergedById = HashMap<String, WeSecureDatabase.WatchTrafficSummaryRow>(existingById.size + collectedById.size)
                    mergedById.putAll(existingById)
                    mergedById.putAll(collectedById)

                    // Require 7 preceding consecutive comparable UTC days for baseline.
                    val priorSamples = (1..TrafficReviewClassifier.MIN_SAMPLES).mapNotNull { offset ->
                        val priorDayMs = dayStartMs - offset.toLong() * DAY_MS
                        if (identity.firstInstallTimeMs > 0L && (priorDayMs + DAY_MS) <= identity.firstInstallTimeMs) {
                            return@mapNotNull null
                        }
                        val priorId = "${priorDayMs}_${identity.packageName}_$netLabel"
                        val priorRow = mergedById[priorId]
                        if (priorRow != null &&
                            priorRow.installIdentity == identity.installIdentity &&
                            priorRow.status == WatchStatusCode.AVAILABLE
                        ) {
                            priorRow.txBytes
                        } else {
                            null
                        }
                    }

                    val median = computeMedian(priorSamples)
                    val sampleCount = priorSamples.size
                    val validWindow = !clockDiscontinuity && (dayEndMs - dayStartMs == DAY_MS)
                    val sameIdentity = existingById[rowId]?.let { it.installIdentity == identity.installIdentity } ?: true

                    val classification = TrafficReviewClassifier.classify(
                        TrafficClassificationInput(
                            allowed = usageAccessGranted,
                            complete = true,
                            sameIdentity = sameIdentity,
                            unique = identity.unique,
                            validWindow = validWindow,
                            bytes = tx,
                            samples = sampleCount,
                            median = median
                        )
                    )

                    val row = WeSecureDatabase.WatchTrafficSummaryRow(
                        id = rowId,
                        utcDayMs = dayStartMs,
                        packageName = identity.packageName,
                        appLabel = identity.appLabel,
                        profileScope = "current_user",
                        installIdentity = identity.installIdentity,
                        networkType = netLabel,
                        txBytes = tx,
                        rxBytes = rx,
                        medianBytes = median,
                        sampleCount = sampleCount.toLong(),
                        classification = classification,
                        status = WatchStatusCode.AVAILABLE,
                        gapReason = if (clockDiscontinuity) "Clock discontinuity detected" else null,
                        updatedAtMs = nowMs
                    )
                    collectedRows.add(row)
                    collectedById[rowId] = row
                }
            }
        }

        if (generationProvider() != expectedGeneration) {
            return NetworkRefreshResult(
                status = WatchStatusCode.PAUSED,
                missingIntervals = emptyList(),
                gapReason = "Watch history cleared during refresh",
                reviewRows = emptyList()
            )
        }

        if (collectedRows.isNotEmpty()) {
            db.upsertWatchTrafficSummaries(collectedRows, nowMs)
        }
        db.setLiveWatchLastRefreshMs(nowMs)

        val status = when {
            clockDiscontinuity -> WatchStatusCode.PARTIAL
            anyError && collectedRows.isEmpty() -> WatchStatusCode.ERROR
            anyError -> WatchStatusCode.PARTIAL
            else -> WatchStatusCode.AVAILABLE
        }
        val gapReason = when {
            clockDiscontinuity -> "System clock discontinuity detected; baseline window reset"
            anyError -> "Some network stat intervals could not be queried"
            else -> null
        }
        cachedMissingDays = missingByDay
        cachedRefreshStatus = status
        cachedGapReason = gapReason
        val reviewRows = collectedRows.filter { it.classification == WatchClassification.REVIEW }
        return NetworkRefreshResult(
            status = status,
            missingIntervals = missingIntervals,
            gapReason = gapReason,
            reviewRows = reviewRows
        )
    }

    fun getTrafficSummary(windowDays: Long, nowMs: Long = System.currentTimeMillis()): WatchTrafficSummary {
        val clampedDays = windowDays.coerceIn(1L, 14L)
        val refreshResult = refreshIfNeeded(force = false, nowMs = nowMs)

        val todayStartUtcMs = (nowMs / DAY_MS) * DAY_MS
        val windowStartMs = todayStartUtcMs - clampedDays * DAY_MS
        val windowEndMs = todayStartUtcMs

        val rows = db.getWatchTrafficSummaries(windowStartMs)
            .filter { it.utcDayMs in windowStartMs until windowEndMs }
        val decisions = db.getWatchReviewDecisions()
        val currentIdentities = buildCurrentIdentitiesByPackage()

        val grouped = rows.groupBy { it.packageName to it.networkType }
        val appSummaries = mutableListOf<WatchTrafficAppSummary>()
        var totalTx = 0L
        var totalRx = 0L
        var reviewCount = 0L

        val retentionDays = db.getDataRetentionDays()
        val windowMissingIntervals = mutableListOf<String>()
        if (!usageStatsCollector.isUsageAccessGranted()) {
            windowMissingIntervals.add("Usage Access not granted (app activity and network intervals unavailable)")
        }
        for ((dayStartMs, labels) in cachedMissingDays) {
            if (dayStartMs in windowStartMs until windowEndMs) {
                windowMissingIntervals.addAll(labels)
            }
        }

        for ((key, pkgRows) in grouped) {
            val (pkgName, netType) = key
            val latest = pkgRows.maxByOrNull { it.utcDayMs } ?: continue
            val sumTx = pkgRows.sumOf { it.txBytes }
            val sumRx = pkgRows.sumOf { it.rxBytes }
            totalTx += sumTx
            totalRx += sumRx

            val currentIdentity = currentIdentities[pkgName] ?: latest.installIdentity
            val identityMatches = latest.installIdentity == currentIdentity
            val decision = decisions[pkgName to netType]
            val reviewState = resolveReviewState(decision, currentIdentity, nowMs)

            val effectiveClassification = when {
                !identityMatches -> WatchClassification.UNKNOWN
                pkgRows.any { it.classification == WatchClassification.REVIEW } -> WatchClassification.REVIEW
                pkgRows.any { it.classification == WatchClassification.UNKNOWN } -> WatchClassification.UNKNOWN
                else -> WatchClassification.HISTORY
            }

            if (effectiveClassification == WatchClassification.REVIEW && reviewState == WatchReviewState.PENDING) {
                reviewCount++
            }

            val explanation = when (effectiveClassification) {
                WatchClassification.REVIEW ->
                    if (clampedDays > 1L) {
                        "Transmit traffic (${formatMib(latest.txBytes)} on latest day; ${formatMib(sumTx)} over ${clampedDays}d) exceeded 5x baseline median (${formatMib(latest.medianBytes)}) across ${latest.sampleCount} consecutive prior days."
                    } else {
                        "Transmit traffic (${formatMib(latest.txBytes)}) exceeded 5x baseline median (${formatMib(latest.medianBytes)}) across ${latest.sampleCount} consecutive prior days."
                    }
                WatchClassification.HISTORY ->
                    if (retentionDays < 8) {
                        "Data retention is set to $retentionDays days, which prevents a 7-day baseline (increase retention to 30+ days in Settings)."
                    } else if (latest.sampleCount < TrafficReviewClassifier.MIN_SAMPLES) {
                        "Building baseline (${latest.sampleCount}/${TrafficReviewClassifier.MIN_SAMPLES} consecutive completed days)."
                    } else {
                        "Within expected baseline (${formatMib(latest.medianBytes)} median)."
                    }
                WatchClassification.UNKNOWN ->
                    if (pkgName.startsWith("shared_uid:") || pkgName.startsWith("uid:")) {
                        "Shared or unattributed UID; single-app attribution unavailable."
                    } else {
                        latest.gapReason ?: "Incomplete identity or measurement window."
                    }
            }

            appSummaries.add(
                WatchTrafficAppSummary(
                    packageName = pkgName,
                    appLabel = latest.appLabel,
                    profileScope = latest.profileScope,
                    networkType = netType,
                    txBytes = sumTx,
                    rxBytes = sumRx,
                    medianBytes = latest.medianBytes,
                    sampleCount = latest.sampleCount,
                    classification = effectiveClassification,
                    reviewState = reviewState,
                    windowStartMs = windowStartMs,
                    windowEndMs = windowEndMs,
                    observedAtMs = latest.updatedAtMs,
                    source = "network_stats",
                    status = latest.status,
                    gapReason = latest.gapReason,
                    explanation = explanation
                )
            )
        }

        val sortedApps = appSummaries.sortedWith(
            compareByDescending<WatchTrafficAppSummary> { it.classification == WatchClassification.REVIEW && it.reviewState == WatchReviewState.PENDING }
                .thenByDescending { it.txBytes + it.rxBytes }
        )

        return WatchTrafficSummary(
            windowDays = clampedDays,
            windowStartMs = windowStartMs,
            windowEndMs = windowEndMs,
            totalTxBytes = totalTx,
            totalRxBytes = totalRx,
            reviewCount = reviewCount,
            apps = sortedApps,
            missingIntervals = windowMissingIntervals.distinct(),
            status = refreshResult.status,
            source = "network_stats",
            profileScope = "current_user",
            observedAtMs = nowMs,
            gapReason = refreshResult.gapReason
        )
    }

    private fun resolveReviewState(
        decision: WeSecureDatabase.WatchReviewDecisionRow?,
        currentIdentity: String,
        nowMs: Long
    ): WatchReviewState {
        if (decision == null) return WatchReviewState.PENDING
        // Invalidate decision on reinstall / identity change
        if (decision.installIdentity.isNotBlank() && decision.installIdentity != currentIdentity) {
            return WatchReviewState.PENDING
        }
        return when (decision.decision) {
            "expected" -> if (decision.mutedUntilMs > nowMs) WatchReviewState.EXPECTED_MUTED else WatchReviewState.PENDING
            "dismissed" -> WatchReviewState.DISMISSED
            else -> WatchReviewState.PENDING
        }
    }

    private fun queryNetworkDay(
        nsm: NetworkStatsManager,
        networkType: Int,
        startMs: Long,
        endMs: Long
    ): Map<Int, UidByteTotals>? {
        return try {
            val stats = nsm.querySummary(networkType, null, startMs, endMs) ?: return null
            val totalsByUid = HashMap<Int, UidByteTotals>()
            stats.use { s ->
                val bucket = NetworkStats.Bucket()
                while (s.hasNextBucket()) {
                    if (!s.getNextBucket(bucket)) break
                    // Exclude tagged sub-buckets so transmit bytes are counted once per UID
                    if (bucket.tag != NetworkStats.Bucket.TAG_NONE) continue
                    val entry = totalsByUid.getOrPut(bucket.uid) { UidByteTotals() }
                    if (bucket.state == NetworkStats.Bucket.STATE_ALL) {
                        entry.hasAllState = true
                        entry.allTx += bucket.txBytes.coerceAtLeast(0L)
                        entry.allRx += bucket.rxBytes.coerceAtLeast(0L)
                    } else {
                        entry.splitTx += bucket.txBytes.coerceAtLeast(0L)
                        entry.splitRx += bucket.rxBytes.coerceAtLeast(0L)
                    }
                }
            }
            totalsByUid
        } catch (_: SecurityException) {
            null
        } catch (_: RemoteException) {
            null
        } catch (_: IllegalStateException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun buildPackageIdentitiesByUid(): Map<Int, PackageIdentity> {
        val pm = context.packageManager
        val packages = try {
            val flags = PackageManager.GET_SIGNING_CERTIFICATES
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(flags)
            }
        } catch (_: Exception) {
            emptyList()
        }

        val byUid = packages.groupBy { it.applicationInfo?.uid ?: -1 }
        val result = HashMap<Int, PackageIdentity>()
        for ((uid, pkgList) in byUid) {
            if (uid < 0 || pkgList.isEmpty()) continue
            if (pkgList.size == 1) {
                val pkg = pkgList.first()
                val label = runCatching {
                    pkg.applicationInfo?.let { pm.getApplicationLabel(it).toString() }
                }.getOrNull()?.takeIf { it.isNotBlank() } ?: pkg.packageName
                val certHash = computeSignerHash(pkg)
                result[uid] = PackageIdentity(
                    packageName = pkg.packageName,
                    appLabel = label,
                    uid = uid,
                    installIdentity = "current_user:$uid:${pkg.packageName}:${pkg.firstInstallTime}:$certHash",
                    unique = true,
                    firstInstallTimeMs = pkg.firstInstallTime
                )
            } else {
                // Shared UIDs grouped without single-app accusation (unique = false)
                val labels = pkgList.take(3).mapNotNull { pkg ->
                    runCatching { pkg.applicationInfo?.let { pm.getApplicationLabel(it).toString() } }.getOrNull()
                        ?.takeIf { it.isNotBlank() } ?: pkg.packageName
                }
                val suffix = if (pkgList.size > 3) " +${pkgList.size - 3} more" else ""
                result[uid] = PackageIdentity(
                    packageName = "shared_uid:$uid",
                    appLabel = "Shared UID (${labels.joinToString(", ")}$suffix)",
                    uid = uid,
                    installIdentity = "current_user:$uid:shared:${pkgList.map { it.packageName }.sorted().joinToString(",")}",
                    unique = false,
                    firstInstallTimeMs = pkgList.minOfOrNull { it.firstInstallTime } ?: 0L
                )
            }
        }
        return result
    }

    private fun buildCurrentIdentitiesByPackage(): Map<String, String> {
        val pm = context.packageManager
        val packages = try {
            val flags = PackageManager.GET_SIGNING_CERTIFICATES
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(flags)
            }
        } catch (_: Exception) {
            return emptyMap()
        }
        val result = HashMap<String, String>(packages.size)
        for (pkg in packages) {
            val uid = pkg.applicationInfo?.uid ?: -1
            val certHash = computeSignerHash(pkg)
            result[pkg.packageName] = "current_user:$uid:${pkg.packageName}:${pkg.firstInstallTime}:$certHash"
        }
        return result
    }

    private fun getPackageInfoCompat(pm: PackageManager, packageName: String): PackageInfo {
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(packageName, flags)
        }
    }

    private fun computeSignerHash(pkg: PackageInfo): String {
        val signingInfo = pkg.signingInfo ?: return ""
        val signers = if (signingInfo.hasMultipleSigners()) {
            signingInfo.apkContentsSigners
        } else {
            signingInfo.signingCertificateHistory
        } ?: emptyArray()
        return SignerIdentity.currentSet(signers.map { it.toByteArray() })
    }

    private fun computeMedian(values: List<Long>): Long {
        if (values.isEmpty()) return 0L
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) {
            sorted[mid]
        } else {
            (sorted[mid - 1] + sorted[mid]) / 2L
        }
    }

    private fun formatUtcDate(utcMs: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.format(Date(utcMs))
    }

    private fun formatMib(bytes: Long): String {
        val mib = bytes.toDouble() / TrafficReviewClassifier.MIB.toDouble()
        return String.format(Locale.US, "%.1f MiB", mib)
    }
}

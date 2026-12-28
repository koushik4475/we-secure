package com.koushik4475.we_secure

import android.content.ContentValues
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import net.zetetic.database.sqlcipher.SQLiteDatabase
import net.zetetic.database.sqlcipher.SQLiteOpenHelper

class WeSecureDatabase private constructor(context: Context, private val dbPassphrase: String) : SQLiteOpenHelper(
    context.applicationContext,
    ENCRYPTED_DB_NAME,
    dbPassphrase,
    null,
    DB_VERSION,
    0,
    null,
    null,
    true
) {

    constructor(context: Context) : this(
        context.applicationContext,
        loadPassphrase(context.applicationContext)
    )

    private val appContext = context.applicationContext

    init {
        DatabaseEncryption.migratePlaintextDatabase(appContext, dbPassphrase)
    }

    companion object {
        private fun loadPassphrase(context: Context): String {
            System.loadLibrary("sqlcipher")
            return DatabaseEncryption.databasePassphrase(context)
        }

        const val DB_NAME = "we_secure.db"
        const val ENCRYPTED_DB_NAME = "we_secure_encrypted.db"
        const val DB_VERSION = 5

        private const val TABLE_SCAN = "scan"
        private const val TABLE_APP = "app"
        private const val TABLE_FINDING = "finding"
        private const val TABLE_TRUSTED = "trusted"
        private const val TABLE_EVENT = "event"
        private const val TABLE_META = "meta"
        private const val TABLE_WATCH_ACTIVITY = "watch_activity"
        private const val TABLE_WATCH_TRAFFIC_SUMMARY = "watch_traffic_summary"
        private const val TABLE_WATCH_REVIEW_DECISION = "watch_review_decision"

        private const val META_FIRST_RUN_ACK = "first_run_acknowledged"
        private const val META_LAST_SCAN_TIME_MS = "last_scan_time_ms"
        private const val META_WATCH_ENABLED = "watch_enabled"
        private const val META_SCREEN_SHIELD_ENABLED = "screen_shield_enabled"
        private const val META_DISCREET_NOTIFICATIONS_ENABLED = "discreet_notifications_enabled"
        private const val META_DATA_RETENTION_DAYS = "data_retention_days"
        private const val META_CACHED_UPDATE_INFO = "cached_update_info"
        private const val META_LIVE_WATCH_SUMMARIES_ENABLED = "live_watch_summaries_enabled"
        private const val META_LIVE_WATCH_LAST_REFRESH_MS = "live_watch_last_refresh_ms"

        private const val WATCH_ACTIVITY_MAX_DAYS = 7
        private const val WATCH_ACTIVITY_MAX_ROWS = 10_000
        private const val WATCH_TRAFFIC_MAX_DAYS = 14
        private const val DAY_MS = 86_400_000L
    }

    data class WatchTrafficSummaryRow(
        val id: String,
        val utcDayMs: Long,
        val packageName: String,
        val appLabel: String,
        val profileScope: String,
        val installIdentity: String,
        val networkType: String,
        val txBytes: Long,
        val rxBytes: Long,
        val medianBytes: Long,
        val sampleCount: Long,
        val classification: WatchClassification,
        val status: WatchStatusCode,
        val gapReason: String?,
        val updatedAtMs: Long
    )

    data class WatchReviewDecisionRow(
        val packageName: String,
        val networkType: String,
        val installIdentity: String,
        val decision: String,
        val mutedUntilMs: Long,
        val updatedAtMs: Long
    )

    private fun hasColumn(db: SQLiteDatabase, table: String, column: String): Boolean {
        db.rawQuery("PRAGMA table_info($table)", null).use { cursor ->
            val nameIdx = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                if (nameIdx >= 0 && cursor.getString(nameIdx) == column) return true
            }
        }
        return false
    }

    private fun ensureColumn(db: SQLiteDatabase, table: String, column: String, definition: String) {
        if (!hasColumn(db, table, column)) {
            db.execSQL("ALTER TABLE $table ADD COLUMN $column $definition")
        }
    }

    private fun createEvidenceTables(db: SQLiteDatabase) {
        ensureColumn(db, TABLE_APP, "evidence_json", "TEXT")
        ensureColumn(db, TABLE_APP, "installed_at", "INTEGER")
        ensureColumn(db, TABLE_APP, "signer_hashes_json", "TEXT")
        ensureColumn(db, TABLE_FINDING, "observed_at_ms", "INTEGER")
        ensureColumn(db, TABLE_FINDING, "manual_fix_steps", "TEXT")
        db.execSQL("CREATE TABLE IF NOT EXISTS acknowledgements (pkg TEXT, rule TEXT, fingerprint TEXT NOT NULL, expires INTEGER NOT NULL, PRIMARY KEY(pkg,rule))")
    }

    private fun createWatchTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_WATCH_ACTIVITY (
                id TEXT PRIMARY KEY,
                observed_at_ms INTEGER NOT NULL,
                event_start_ms INTEGER,
                event_end_ms INTEGER,
                category TEXT NOT NULL,
                package_name TEXT,
                app_label TEXT,
                profile_scope TEXT NOT NULL,
                source TEXT NOT NULL,
                signal_type TEXT NOT NULL,
                summary TEXT NOT NULL,
                classification TEXT NOT NULL,
                review_state TEXT NOT NULL DEFAULT 'pending',
                bytes INTEGER,
                baseline_median_bytes INTEGER,
                sample_count INTEGER,
                status TEXT NOT NULL,
                gap_reason TEXT,
                reviewed_at_ms INTEGER
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_WATCH_TRAFFIC_SUMMARY (
                id TEXT PRIMARY KEY,
                utc_day_ms INTEGER NOT NULL,
                package_name TEXT NOT NULL,
                app_label TEXT NOT NULL,
                profile_scope TEXT NOT NULL,
                install_identity TEXT NOT NULL,
                network_type TEXT NOT NULL,
                tx_bytes INTEGER NOT NULL,
                rx_bytes INTEGER NOT NULL,
                median_bytes INTEGER NOT NULL,
                sample_count INTEGER NOT NULL,
                classification TEXT NOT NULL,
                status TEXT NOT NULL,
                gap_reason TEXT,
                updated_at_ms INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_WATCH_REVIEW_DECISION (
                package_name TEXT NOT NULL,
                network_type TEXT NOT NULL,
                install_identity TEXT NOT NULL,
                decision TEXT NOT NULL,
                muted_until_ms INTEGER NOT NULL,
                updated_at_ms INTEGER NOT NULL,
                PRIMARY KEY(package_name, network_type)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_watch_activity_observed ON $TABLE_WATCH_ACTIVITY(observed_at_ms DESC)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_watch_activity_pkg_observed ON $TABLE_WATCH_ACTIVITY(package_name, observed_at_ms DESC)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_watch_traffic_day_pkg ON $TABLE_WATCH_TRAFFIC_SUMMARY(utc_day_ms DESC, package_name)")
    }

    @Synchronized
    fun interrupted(status: String = "interrupted") {
        writableDatabase.execSQL("UPDATE scan SET status=?, finished_at_ms=? WHERE status='running'",
            arrayOf<Any>(status, System.currentTimeMillis()))
    }

    @Synchronized
    fun acknowledge(id: String, verify: (AuditedApp) -> Boolean) {
        acknowledge(id, 168, verify)
    }

    @Synchronized
    fun acknowledge(id: String, durationHours: Int, verify: (AuditedApp) -> Boolean) {
        val finding = requireNotNull(getFindingById(id))
        require(finding.scanId == getLatestCompletedScan()?.id && finding.canTrust)
        val app = requireNotNull(getApp(requireNotNull(finding.packageName)))
        val key = requireNotNull(Acknowledgement.key(app, finding))
        require(verify(app)) { "Identity changed. Scan again." }
        val expiresAt = if (durationHours <= 0) {
            Long.MAX_VALUE
        } else {
            System.currentTimeMillis() + durationHours.toLong() * 3_600_000L
        }
        writableDatabase.execSQL("INSERT OR REPLACE INTO acknowledgements VALUES(?,?,?,?)",
            arrayOf<Any>(app.packageName, finding.ruleId, key, expiresAt))
    }

    @Synchronized
    fun unacknowledgeFinding(findingId: String) {
        val finding = getFindingById(findingId) ?: return
        val pkg = finding.packageName ?: return
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("acknowledgements", "pkg = ? AND rule = ?", arrayOf(pkg, finding.ruleId))
            db.delete(TABLE_TRUSTED, "package_name = ?", arrayOf(pkg))
            val appValues = ContentValues().apply { put("is_trusted", 0) }
            db.update(TABLE_APP, appValues, "package_name = ?", arrayOf(pkg))
            val findingValues = ContentValues().apply { put("status", FindingStatus.OPEN.raw) }
            db.update(
                TABLE_FINDING,
                findingValues,
                "id = ? AND status = ?",
                arrayOf(findingId, FindingStatus.TRUSTED.raw.toString())
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        logEvent("FINDING_UNACKNOWLEDGED", pkg, finding.ruleId)
    }

    @Synchronized
    fun markFindingResolved(findingId: String) {
        val values = ContentValues().apply { put("status", FindingStatus.RESOLVED.raw) }
        writableDatabase.update(TABLE_FINDING, values, "id = ?", arrayOf(findingId))
    }

    private fun visibleFindings(rows: List<FindingItem>): List<FindingItem> {
        val keys = mutableMapOf<Pair<String, String>, String>()
        readableDatabase.rawQuery("SELECT pkg, rule, fingerprint FROM acknowledgements WHERE expires > ?",
            arrayOf(System.currentTimeMillis().toString())).use {
            while (it.moveToNext()) keys[it.getString(0) to it.getString(1)] = it.getString(2)
        }
        if (keys.isEmpty()) return rows
        val appsByPkg = getAppsMap()
        return rows.map { row ->
            if (row.status != FindingStatus.OPEN) return@map row
            val pkg = row.packageName ?: return@map row
            val key = keys[pkg to row.ruleId] ?: return@map row
            val app = appsByPkg[pkg] ?: return@map row
            if (Acknowledgement.key(app, row) == key) row.copy(status = FindingStatus.TRUSTED) else row
        }
    }

    @Synchronized
    fun commitScan(summary: ScanSummary, apps: List<AuditedApp>, findings: List<FindingItem>, invalidated: Set<String>) {
        val db = writableDatabase
        val now = requireNotNull(summary.finishedAtMs)
        val cutoff = now - getDataRetentionDays().toLong() * 86400000L
        db.beginTransaction()
        try {
            val previous = getAppsMap()
            val current = apps.associateBy { it.packageName }
            val fullVisibility = (android.os.Build.VERSION.SDK_INT < 30 || appContext.checkSelfPermission(android.Manifest.permission.QUERY_ALL_PACKAGES) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED) && current.containsKey(appContext.packageName)
            for ((pkg, old) in previous) {
                val fresh = current[pkg]
                if (fresh == null && (!fullVisibility || (old.isSystem && summary.type == ScanType.QUICK))) continue
                if (fresh == null) db.delete(TABLE_APP, "package_name=?", arrayOf(pkg))
                if (fresh == null || !Acknowledgement.sameSnapshot(old, fresh) || pkg in invalidated) {
                    db.delete("acknowledgements", "pkg=?", arrayOf(pkg))
                    db.delete(TABLE_TRUSTED, "package_name=?", arrayOf(pkg))
                }
            }
            upsertApps(apps)
            replaceFindingsForScan(summary.id, findings)
            upsertScan(summary)
            setLastScanTimeMs(now)
            logEvent("SCAN_COMPLETED", null, null)
            db.execSQL("DELETE FROM acknowledgements WHERE expires <= ?", arrayOf(now))
            db.execSQL("DELETE FROM event WHERE created_at_ms < ?", arrayOf(cutoff))
            db.execSQL("DELETE FROM finding WHERE scan_id IN (SELECT id FROM scan WHERE finished_at_ms < ?)", arrayOf(cutoff))
            db.execSQL("DELETE FROM scan WHERE finished_at_ms < ?", arrayOf(cutoff))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun setGuardianResult(success: Boolean) {
        setMeta("guardian_error", if (success) "" else "Scheduled audit failed")
        if (success) setMeta("guardian_success", System.currentTimeMillis().toString())
    }

    fun guardianSuccess() = getMeta("guardian_success")?.toLongOrNull()
    fun guardianError() = getMeta("guardian_error")?.takeIf { it.isNotBlank() }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_SCAN (
                id TEXT PRIMARY KEY,
                type INTEGER NOT NULL,
                started_at_ms INTEGER NOT NULL,
                finished_at_ms INTEGER,
                status TEXT NOT NULL,
                skipped_checks TEXT NOT NULL,
                critical_count INTEGER NOT NULL DEFAULT 0,
                high_count INTEGER NOT NULL DEFAULT 0,
                medium_count INTEGER NOT NULL DEFAULT 0,
                low_count INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE $TABLE_APP (
                package_name TEXT PRIMARY KEY,
                label TEXT NOT NULL,
                certificate_hash TEXT NOT NULL,
                version_code INTEGER NOT NULL,
                version_name TEXT NOT NULL,
                install_source TEXT,
                is_known_store INTEGER NOT NULL,
                is_system INTEGER NOT NULL,
                has_launcher INTEGER NOT NULL,
                has_accessibility INTEGER NOT NULL,
                has_notification_access INTEGER NOT NULL,
                is_device_admin INTEGER NOT NULL,
                has_overlay INTEGER NOT NULL,
                has_all_files INTEGER NOT NULL,
                has_camera INTEGER NOT NULL,
                has_mic INTEGER NOT NULL,
                has_location INTEGER NOT NULL,
                has_background_location INTEGER NOT NULL DEFAULT 0,
                has_media_access INTEGER NOT NULL DEFAULT 0,
                has_sms_access INTEGER NOT NULL DEFAULT 0,
                is_trusted INTEGER NOT NULL,
                updated_at_ms INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE $TABLE_FINDING (
                id TEXT PRIMARY KEY,
                scan_id TEXT NOT NULL,
                target TEXT NOT NULL,
                package_name TEXT,
                rule_id TEXT NOT NULL,
                severity INTEGER NOT NULL,
                confidence INTEGER NOT NULL,
                title TEXT NOT NULL,
                evidence TEXT NOT NULL,
                fix_action TEXT,
                has_fix_action INTEGER NOT NULL,
                can_trust INTEGER NOT NULL,
                status INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_finding_scan_id ON $TABLE_FINDING(scan_id)")
        db.execSQL("CREATE INDEX idx_finding_pkg ON $TABLE_FINDING(package_name)")

        db.execSQL(
            """
            CREATE TABLE $TABLE_TRUSTED (
                package_name TEXT PRIMARY KEY,
                label TEXT NOT NULL,
                certificate_hash TEXT NOT NULL,
                permissions TEXT NOT NULL,
                trusted_at_ms INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE $TABLE_EVENT (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                created_at_ms INTEGER NOT NULL,
                event_type TEXT NOT NULL,
                package_name TEXT,
                details TEXT
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE $TABLE_META (
                key TEXT PRIMARY KEY,
                value TEXT NOT NULL
            )
            """.trimIndent()
        )
        createEvidenceTables(db)
        createWatchTables(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            ensureColumn(db, TABLE_APP, "has_background_location", "INTEGER NOT NULL DEFAULT 0")
            ensureColumn(db, TABLE_APP, "has_media_access", "INTEGER NOT NULL DEFAULT 0")
            ensureColumn(db, TABLE_APP, "has_sms_access", "INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 3) {
            createEvidenceTables(db)
            // Old booleans described declarations, not verified access.
            db.execSQL("UPDATE app SET has_camera=0,has_mic=0,has_location=0,has_background_location=0,has_media_access=0,has_sms_access=0,has_overlay=0,has_all_files=0,is_trusted=0")
            db.delete(TABLE_TRUSTED, null, null)
            db.delete(TABLE_META, "key IN (?,?)", arrayOf(META_WATCH_ENABLED, META_LAST_SCAN_TIME_MS))
            db.execSQL("UPDATE scan SET status='legacy' WHERE status='completed'")
            db.execSQL("UPDATE $TABLE_FINDING SET status=${FindingStatus.OPEN.raw} WHERE status=${FindingStatus.TRUSTED.raw}")
        }
        if (oldVersion < 4) {
            createEvidenceTables(db)
            ensureColumn(db, TABLE_APP, "signer_hashes_json", "TEXT")
            ensureColumn(db, TABLE_FINDING, "observed_at_ms", "INTEGER")
            ensureColumn(db, TABLE_FINDING, "manual_fix_steps", "TEXT")
        }
        if (oldVersion < 5) {
            createWatchTables(db)
        }
    }

    @Synchronized
    fun upsertScan(scan: ScanSummary) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("id", scan.id)
            put("type", scan.type.raw)
            put("started_at_ms", scan.startedAtMs)
            if (scan.finishedAtMs != null) {
                put("finished_at_ms", scan.finishedAtMs)
            } else {
                putNull("finished_at_ms")
            }
            put("status", scan.status)
            put("skipped_checks", encodeStringList(scan.skippedChecks))
            put("critical_count", scan.criticalCount)
            put("high_count", scan.highCount)
            put("medium_count", scan.mediumCount)
            put("low_count", scan.lowCount)
        }
        check(db.insertWithOnConflict(TABLE_SCAN, null, values, SQLiteDatabase.CONFLICT_REPLACE) != -1L)
    }

    @Synchronized
    fun getLatestScan(): ScanSummary? {
        val db = readableDatabase
        db.rawQuery(
            "SELECT id, type, started_at_ms, finished_at_ms, status, skipped_checks, critical_count, high_count, medium_count, low_count FROM $TABLE_SCAN ORDER BY started_at_ms DESC LIMIT 1",
            null
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                return readScanSummary(cursor)
            }
        }
        return null
    }

    @Synchronized
    fun getLatestCompletedScan(): ScanSummary? {
        val db = readableDatabase
        db.rawQuery(
            "SELECT id, type, started_at_ms, finished_at_ms, status, skipped_checks, critical_count, high_count, medium_count, low_count FROM $TABLE_SCAN WHERE status = 'completed' ORDER BY started_at_ms DESC LIMIT 1",
            null
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                return readScanSummary(cursor)
            }
        }
        return null
    }

    @Synchronized
    fun getScanHistory(limit: Int = 50): List<ScanSummary> {
        val db = readableDatabase
        val list = mutableListOf<ScanSummary>()
        db.rawQuery(
            "SELECT id, type, started_at_ms, finished_at_ms, status, skipped_checks, critical_count, high_count, medium_count, low_count FROM $TABLE_SCAN ORDER BY started_at_ms DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(readScanSummary(cursor))
            }
        }
        return list
    }

    @Synchronized
    fun upsertApps(apps: List<AuditedApp>) {
        if (apps.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (app in apps) {
                val values = ContentValues().apply {
                    put("package_name", app.packageName)
                    put("label", app.label)
                    put("certificate_hash", app.certificateHash)
                    put("version_code", app.versionCode)
                    put("version_name", app.versionName)
                    if (app.installSource != null) {
                        put("install_source", app.installSource)
                    } else {
                        putNull("install_source")
                    }
                    put("is_known_store", if (app.isKnownStore) 1 else 0)
                    put("is_system", if (app.isSystem) 1 else 0)
                    put("has_launcher", if (app.hasLauncher) 1 else 0)
                    put("has_accessibility", if (app.hasAccessibility) 1 else 0)
                    put("has_notification_access", if (app.hasNotificationAccess) 1 else 0)
                    put("is_device_admin", if (app.isDeviceAdmin) 1 else 0)
                    put("has_overlay", if (app.hasOverlay) 1 else 0)
                    put("has_all_files", if (app.hasAllFiles) 1 else 0)
                    put("has_camera", if (app.hasCamera) 1 else 0)
                    put("has_mic", if (app.hasMic) 1 else 0)
                    put("has_location", if (app.hasLocation) 1 else 0)
                    put("has_background_location", if (app.hasBackgroundLocation) 1 else 0)
                    put("has_media_access", if (app.hasMediaAccess) 1 else 0)
                    put("has_sms_access", if (app.hasSmsAccess) 1 else 0)
                    put("is_trusted", if (app.isTrusted) 1 else 0)
                    put("updated_at_ms", app.updatedAtMs)
                    put("evidence_json", JSONObject(app.evidence.orEmpty()).toString())
                    put("installed_at", app.firstInstalledAtMs)
                    if (app.signerHashes != null) {
                        put("signer_hashes_json", encodeStringList(app.signerHashes))
                    } else {
                        putNull("signer_hashes_json")
                    }
                }
                check(db.insertWithOnConflict(TABLE_APP, null, values, SQLiteDatabase.CONFLICT_REPLACE) != -1L)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun getApps(): List<AuditedApp> {
        val db = readableDatabase
        val list = mutableListOf<AuditedApp>()
        db.rawQuery(
            """
            SELECT package_name, label, certificate_hash, version_code, version_name, install_source,
                   is_known_store, is_system, has_launcher, has_accessibility, has_notification_access,
                   is_device_admin, has_overlay, has_all_files, has_camera, has_mic, has_location,
                   has_background_location, has_media_access, has_sms_access,
                   is_trusted, updated_at_ms, evidence_json, installed_at, signer_hashes_json
            FROM $TABLE_APP
            ORDER BY label COLLATE NOCASE ASC
            """.trimIndent(),
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(readAuditedApp(cursor))
            }
        }
        return list
    }

    @Synchronized
    fun getAppsMap(): Map<String, AuditedApp> {
        return getApps().associateBy { it.packageName }
    }

    @Synchronized
    fun getApp(packageName: String): AuditedApp? {
        val db = readableDatabase
        db.rawQuery(
            """
            SELECT package_name, label, certificate_hash, version_code, version_name, install_source,
                   is_known_store, is_system, has_launcher, has_accessibility, has_notification_access,
                   is_device_admin, has_overlay, has_all_files, has_camera, has_mic, has_location,
                   has_background_location, has_media_access, has_sms_access,
                   is_trusted, updated_at_ms, evidence_json, installed_at, signer_hashes_json
            FROM $TABLE_APP
            WHERE package_name = ?
            LIMIT 1
            """.trimIndent(),
            arrayOf(packageName)
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                return readAuditedApp(cursor)
            }
        }
        return null
    }

    @Synchronized
    fun replaceFindingsForScan(scanId: String, findings: List<FindingItem>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(TABLE_FINDING, "scan_id = ?", arrayOf(scanId))
            for (item in findings) {
                val values = ContentValues().apply {
                    put("id", item.id)
                    put("scan_id", item.scanId)
                    put("target", item.target)
                    if (item.packageName != null) {
                        put("package_name", item.packageName)
                    } else {
                        putNull("package_name")
                    }
                    put("rule_id", item.ruleId)
                    put("severity", item.severity.raw)
                    put("confidence", item.confidence.raw)
                    put("title", item.title)
                    put("evidence", item.evidence)
                    if (item.fixAction != null) {
                        put("fix_action", item.fixAction)
                    } else {
                        putNull("fix_action")
                    }
                    put("has_fix_action", if (item.hasFixAction) 1 else 0)
                    put("can_trust", if (item.canTrust) 1 else 0)
                    put("status", item.status.raw)
                    if (item.observedAtMs != null) {
                        put("observed_at_ms", item.observedAtMs)
                    } else {
                        putNull("observed_at_ms")
                    }
                    if (item.manualFixSteps != null) {
                        put("manual_fix_steps", item.manualFixSteps)
                    } else {
                        putNull("manual_fix_steps")
                    }
                }
                check(db.insertWithOnConflict(TABLE_FINDING, null, values, SQLiteDatabase.CONFLICT_REPLACE) != -1L)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun getFindings(scanId: String?): List<FindingItem> {
        val latestCompletedId = getLatestCompletedScan()?.id
        val resolvedScanId = scanId ?: latestCompletedId ?: return emptyList()
        val db = readableDatabase
        val list = mutableListOf<FindingItem>()
        db.rawQuery(
            """
            SELECT id, scan_id, target, package_name, rule_id, severity, confidence,
                   title, evidence, fix_action, has_fix_action, can_trust, status,
                   observed_at_ms, manual_fix_steps
            FROM $TABLE_FINDING
            WHERE scan_id = ?
            ORDER BY severity ASC, status ASC, title COLLATE NOCASE ASC
            """.trimIndent(),
            arrayOf(resolvedScanId)
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(readFindingItem(cursor))
            }
        }
        return if (resolvedScanId == latestCompletedId) visibleFindings(list) else list
    }

    @Synchronized
    fun getFindingById(findingId: String): FindingItem? {
        val db = readableDatabase
        db.rawQuery(
            """
            SELECT id, scan_id, target, package_name, rule_id, severity, confidence,
                   title, evidence, fix_action, has_fix_action, can_trust, status,
                   observed_at_ms, manual_fix_steps
            FROM $TABLE_FINDING
            WHERE id = ?
            LIMIT 1
            """.trimIndent(),
            arrayOf(findingId)
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                return readFindingItem(cursor)
            }
        }
        return null
    }

    @Synchronized
    fun getPreviouslyFlaggedPackages(): Set<String> {
        val latestId = getLatestCompletedScan()?.id ?: return emptySet()
        val db = readableDatabase
        val result = mutableSetOf<String>()
        db.rawQuery(
            "SELECT DISTINCT package_name FROM $TABLE_FINDING WHERE scan_id = ? AND package_name IS NOT NULL",
            arrayOf(latestId)
        ).use { cursor ->
            while (cursor.moveToNext()) {
                cursor.getString(0)?.let { result.add(it) }
            }
        }
        return result
    }

    @Synchronized
    fun getTrustedApps(): List<TrustedApp> {
        val db = readableDatabase
        val list = mutableListOf<TrustedApp>()
        db.rawQuery(
            "SELECT package_name, label, certificate_hash, permissions, trusted_at_ms FROM $TABLE_TRUSTED ORDER BY label COLLATE NOCASE ASC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    TrustedApp(
                        packageName = cursor.getString(0),
                        label = cursor.getString(1),
                        certificateHash = cursor.getString(2),
                        permissions = decodeStringList(cursor.getString(3)),
                        trustedAtMs = cursor.getLong(4)
                    )
                )
            }
        }
        return list
    }

    @Synchronized
    fun getTrustedAppsMap(): Map<String, TrustedApp> {
        return getTrustedApps().associateBy { it.packageName }
    }

    @Synchronized
    fun untrustApp(packageName: String) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(TABLE_TRUSTED, "package_name = ?", arrayOf(packageName))
            val appValues = ContentValues().apply { put("is_trusted", 0) }
            db.update(TABLE_APP, appValues, "package_name = ?", arrayOf(packageName))

            val findingValues = ContentValues().apply { put("status", FindingStatus.OPEN.raw) }
            db.update(
                TABLE_FINDING,
                findingValues,
                "package_name = ? AND status = ?",
                arrayOf(packageName, FindingStatus.TRUSTED.raw.toString())
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        logEvent("APP_UNTRUSTED", packageName, null)
    }

    @Synchronized
    fun logEvent(eventType: String, packageName: String? = null, details: String? = null) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("created_at_ms", System.currentTimeMillis())
            put("event_type", eventType)
            if (packageName != null) put("package_name", packageName) else putNull("package_name")
            if (details != null) put("details", details) else putNull("details")
        }
        db.insert(TABLE_EVENT, null, values)
    }

    @Synchronized
    fun hasAcknowledgedFirstRun(): Boolean = getMeta(META_FIRST_RUN_ACK) == "true"

    @Synchronized
    fun setFirstRunAcknowledged() {
        setMeta(META_FIRST_RUN_ACK, "true")
    }

    @Synchronized
    fun getLastScanTimeMs(): Long = getMeta(META_LAST_SCAN_TIME_MS)?.toLongOrNull() ?: 0L

    @Synchronized
    fun setLastScanTimeMs(timeMs: Long) {
        setMeta(META_LAST_SCAN_TIME_MS, timeMs.toString())
    }

    @Synchronized
    fun isWatchEnabled(): Boolean = getMeta(META_WATCH_ENABLED) == "true"

    @Synchronized
    fun setWatchEnabled(enabled: Boolean) {
        setMeta(META_WATCH_ENABLED, enabled.toString())
    }

    @Synchronized
    fun isScreenShieldEnabled(): Boolean = getMeta(META_SCREEN_SHIELD_ENABLED) == "true"

    @Synchronized
    fun setScreenShieldEnabled(enabled: Boolean) {
        setMeta(META_SCREEN_SHIELD_ENABLED, enabled.toString())
    }

    @Synchronized
    fun isDiscreetNotificationsEnabled(): Boolean =
        getMeta(META_DISCREET_NOTIFICATIONS_ENABLED)?.let { it == "true" } ?: true

    @Synchronized
    fun setDiscreetNotificationsEnabled(enabled: Boolean) {
        setMeta(META_DISCREET_NOTIFICATIONS_ENABLED, enabled.toString())
    }

    private fun normalizeRetentionDays(days: Int): Int = when {
        days <= 7 -> 7
        days <= 30 -> 30
        else -> 90
    }

    @Synchronized
    fun getDataRetentionDays(): Int =
        getMeta(META_DATA_RETENTION_DAYS)?.toIntOrNull()?.let { normalizeRetentionDays(it) } ?: 30

    @Synchronized
    fun setDataRetentionDays(days: Int) {
        setMeta(META_DATA_RETENTION_DAYS, normalizeRetentionDays(days).toString())
    }

    @Synchronized
    fun saveCachedUpdateInfo(info: AppUpdateInfo) {
        val obj = JSONObject().apply {
            put("currentVersion", info.currentVersion)
            if (info.latestVersion != null) put("latestVersion", info.latestVersion)
            put("updateAvailable", info.updateAvailable)
            if (info.releaseUrl != null) put("releaseUrl", info.releaseUrl)
            if (info.downloadUrl != null) put("downloadUrl", info.downloadUrl)
            if (info.sha256Url != null) put("sha256Url", info.sha256Url)
            put("checkedAtMs", info.checkedAtMs)
            if (info.error != null) put("error", info.error)
        }
        setMeta(META_CACHED_UPDATE_INFO, obj.toString())
    }

    @Synchronized
    fun getCachedUpdateInfo(): AppUpdateInfo? {
        val raw = getMeta(META_CACHED_UPDATE_INFO) ?: return null
        return try {
            val obj = JSONObject(raw)
            fun optNullableString(key: String): String? =
                if (obj.has(key) && !obj.isNull(key)) obj.getString(key) else null
            AppUpdateInfo(
                currentVersion = obj.getString("currentVersion"),
                latestVersion = optNullableString("latestVersion"),
                updateAvailable = obj.getBoolean("updateAvailable"),
                releaseUrl = optNullableString("releaseUrl"),
                downloadUrl = optNullableString("downloadUrl"),
                sha256Url = optNullableString("sha256Url"),
                checkedAtMs = obj.getLong("checkedAtMs"),
                error = optNullableString("error")
            )
        } catch (_: Exception) {
            null
        }
    }

    @Synchronized
    fun clearCachedUpdateInfo() {
        writableDatabase.delete(TABLE_META, "key = ?", arrayOf(META_CACHED_UPDATE_INFO))
    }

    @Synchronized
    fun isLiveWatchSummariesEnabled(): Boolean =
        getMeta(META_LIVE_WATCH_SUMMARIES_ENABLED) == "true"

    @Synchronized
    fun setLiveWatchSummariesEnabled(enabled: Boolean) {
        setMeta(META_LIVE_WATCH_SUMMARIES_ENABLED, enabled.toString())
    }

    @Synchronized
    fun getLiveWatchLastRefreshMs(): Long? =
        getMeta(META_LIVE_WATCH_LAST_REFRESH_MS)?.toLongOrNull()

    @Synchronized
    fun setLiveWatchLastRefreshMs(timeMs: Long) {
        setMeta(META_LIVE_WATCH_LAST_REFRESH_MS, timeMs.toString())
    }

    @Synchronized
    fun insertWatchActivities(items: List<WatchActivityItem>, nowMs: Long = System.currentTimeMillis()) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (item in items) {
                val values = ContentValues().apply {
                    put("id", item.id)
                    put("observed_at_ms", item.observedAtMs)
                    if (item.eventStartMs != null) put("event_start_ms", item.eventStartMs) else putNull("event_start_ms")
                    if (item.eventEndMs != null) put("event_end_ms", item.eventEndMs) else putNull("event_end_ms")
                    put("category", item.category)
                    if (item.packageName != null) put("package_name", item.packageName) else putNull("package_name")
                    if (item.appLabel != null) put("app_label", item.appLabel) else putNull("app_label")
                    put("profile_scope", item.profileScope)
                    put("source", item.source)
                    put("signal_type", item.signalType)
                    put("summary", item.summary)
                    put("classification", item.classification.name.lowercase())
                    put("review_state", encodeReviewState(item.reviewState))
                    if (item.bytes != null) put("bytes", item.bytes) else putNull("bytes")
                    if (item.baselineMedianBytes != null) put("baseline_median_bytes", item.baselineMedianBytes) else putNull("baseline_median_bytes")
                    if (item.sampleCount != null) put("sample_count", item.sampleCount) else putNull("sample_count")
                    put("status", item.status.name.lowercase())
                    if (item.gapReason != null) put("gap_reason", item.gapReason) else putNull("gap_reason")
                    if (item.reviewedAtMs != null) put("reviewed_at_ms", item.reviewedAtMs) else putNull("reviewed_at_ms")
                }
                check(db.insertWithOnConflict(TABLE_WATCH_ACTIVITY, null, values, SQLiteDatabase.CONFLICT_REPLACE) != -1L)
            }
            pruneWatchTablesLocked(db, nowMs)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun queryWatchActivities(
        beforeMs: Long?,
        limit: Int,
        categoryFilter: String?,
        classificationFilter: WatchClassification?,
        packageNameFilter: String?
    ): Pair<List<WatchActivityItem>, Int> {
        val db = readableDatabase
        val baseWhere = mutableListOf<String>()
        val baseArgs = mutableListOf<String>()

        if (!categoryFilter.isNullOrBlank()) {
            baseWhere.add("category = ?")
            baseArgs.add(categoryFilter)
        }
        if (classificationFilter != null) {
            baseWhere.add("classification = ?")
            baseArgs.add(classificationFilter.name.lowercase())
        }
        if (!packageNameFilter.isNullOrBlank()) {
            baseWhere.add("package_name = ?")
            baseArgs.add(packageNameFilter)
        }

        val countSql = buildString {
            append("SELECT COUNT(*) FROM $TABLE_WATCH_ACTIVITY")
            if (baseWhere.isNotEmpty()) {
                append(" WHERE ").append(baseWhere.joinToString(" AND "))
            }
        }
        val totalCount = db.rawQuery(countSql, baseArgs.toTypedArray()).use { cursor ->
            if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }

        val pageWhere = baseWhere.toMutableList()
        val pageArgs = baseArgs.toMutableList()
        if (beforeMs != null) {
            pageWhere.add("observed_at_ms < ?")
            pageArgs.add(beforeMs.toString())
        }

        val clampedLimit = limit.coerceIn(1, 500)
        pageArgs.add(clampedLimit.toString())

        val querySql = buildString {
            append(
                """
                SELECT id, observed_at_ms, event_start_ms, event_end_ms, category, package_name,
                       app_label, profile_scope, source, signal_type, summary, classification,
                       review_state, bytes, baseline_median_bytes, sample_count, status,
                       gap_reason, reviewed_at_ms
                FROM $TABLE_WATCH_ACTIVITY
                """.trimIndent()
            )
            if (pageWhere.isNotEmpty()) {
                append(" WHERE ").append(pageWhere.joinToString(" AND "))
            }
            append(" ORDER BY observed_at_ms DESC, id DESC LIMIT ?")
        }

        val items = mutableListOf<WatchActivityItem>()
        db.rawQuery(querySql, pageArgs.toTypedArray()).use { cursor ->
            while (cursor.moveToNext()) {
                items.add(readWatchActivityItem(cursor))
            }
        }
        return items to totalCount
    }

    @Synchronized
    fun upsertWatchTrafficSummaries(rows: List<WatchTrafficSummaryRow>, nowMs: Long = System.currentTimeMillis()) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (row in rows) {
                val values = ContentValues().apply {
                    put("id", row.id)
                    put("utc_day_ms", row.utcDayMs)
                    put("package_name", row.packageName)
                    put("app_label", row.appLabel)
                    put("profile_scope", row.profileScope)
                    put("install_identity", row.installIdentity)
                    put("network_type", row.networkType)
                    put("tx_bytes", row.txBytes)
                    put("rx_bytes", row.rxBytes)
                    put("median_bytes", row.medianBytes)
                    put("sample_count", row.sampleCount)
                    put("classification", row.classification.name.lowercase())
                    put("status", row.status.name.lowercase())
                    if (row.gapReason != null) put("gap_reason", row.gapReason) else putNull("gap_reason")
                    put("updated_at_ms", row.updatedAtMs)
                }
                check(db.insertWithOnConflict(TABLE_WATCH_TRAFFIC_SUMMARY, null, values, SQLiteDatabase.CONFLICT_REPLACE) != -1L)
            }
            pruneWatchTablesLocked(db, nowMs)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun getWatchTrafficSummaries(sinceUtcDayMs: Long): List<WatchTrafficSummaryRow> {
        val db = readableDatabase
        val list = mutableListOf<WatchTrafficSummaryRow>()
        db.rawQuery(
            """
            SELECT id, utc_day_ms, package_name, app_label, profile_scope, install_identity,
                   network_type, tx_bytes, rx_bytes, median_bytes, sample_count,
                   classification, status, gap_reason, updated_at_ms
            FROM $TABLE_WATCH_TRAFFIC_SUMMARY
            WHERE utc_day_ms >= ?
            ORDER BY utc_day_ms DESC, (tx_bytes + rx_bytes) DESC
            """.trimIndent(),
            arrayOf(sinceUtcDayMs.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    WatchTrafficSummaryRow(
                        id = cursor.getString(0),
                        utcDayMs = cursor.getLong(1),
                        packageName = cursor.getString(2),
                        appLabel = cursor.getString(3),
                        profileScope = cursor.getString(4),
                        installIdentity = cursor.getString(5),
                        networkType = cursor.getString(6),
                        txBytes = cursor.getLong(7),
                        rxBytes = cursor.getLong(8),
                        medianBytes = cursor.getLong(9),
                        sampleCount = cursor.getLong(10),
                        classification = parseWatchClassification(cursor.getString(11)),
                        status = parseWatchStatusCode(cursor.getString(12)),
                        gapReason = if (cursor.isNull(13)) null else cursor.getString(13),
                        updatedAtMs = cursor.getLong(14)
                    )
                )
            }
        }
        return list
    }

    @Synchronized
    fun upsertWatchReviewDecision(
        packageName: String,
        networkType: String,
        installIdentity: String,
        decision: String,
        mutedUntilMs: Long,
        updatedAtMs: Long = System.currentTimeMillis()
    ) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("package_name", packageName)
            put("network_type", networkType)
            put("install_identity", installIdentity)
            put("decision", decision)
            put("muted_until_ms", mutedUntilMs)
            put("updated_at_ms", updatedAtMs)
        }
        check(db.insertWithOnConflict(TABLE_WATCH_REVIEW_DECISION, null, values, SQLiteDatabase.CONFLICT_REPLACE) != -1L)
    }

    @Synchronized
    fun deleteWatchReviewDecision(packageName: String, networkType: String) {
        writableDatabase.delete(
            TABLE_WATCH_REVIEW_DECISION,
            "package_name = ? AND network_type = ?",
            arrayOf(packageName, networkType)
        )
    }

    @Synchronized
    fun getWatchReviewDecisions(): Map<Pair<String, String>, WatchReviewDecisionRow> {
        val db = readableDatabase
        val result = mutableMapOf<Pair<String, String>, WatchReviewDecisionRow>()
        db.rawQuery(
            """
            SELECT package_name, network_type, install_identity, decision, muted_until_ms, updated_at_ms
            FROM $TABLE_WATCH_REVIEW_DECISION
            """.trimIndent(),
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val row = WatchReviewDecisionRow(
                    packageName = cursor.getString(0),
                    networkType = cursor.getString(1),
                    installIdentity = cursor.getString(2),
                    decision = cursor.getString(3),
                    mutedUntilMs = cursor.getLong(4),
                    updatedAtMs = cursor.getLong(5)
                )
                result[row.packageName to row.networkType] = row
            }
        }
        return result
    }

    @Synchronized
    fun updateWatchActivityReviewState(
        packageName: String,
        reviewState: WatchReviewState,
        reviewedAtMs: Long?
    ) {
        val values = ContentValues().apply {
            put("review_state", encodeReviewState(reviewState))
            if (reviewedAtMs != null) put("reviewed_at_ms", reviewedAtMs) else putNull("reviewed_at_ms")
        }
        writableDatabase.update(
            TABLE_WATCH_ACTIVITY,
            values,
            "package_name = ?",
            arrayOf(packageName)
        )
    }

    @Synchronized
    fun pruneWatchTables(nowMs: Long = System.currentTimeMillis()) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            pruneWatchTablesLocked(db, nowMs)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun pruneWatchTablesLocked(db: SQLiteDatabase, nowMs: Long) {
        val retentionDays = getDataRetentionDays()
        val activityDays = minOf(WATCH_ACTIVITY_MAX_DAYS, retentionDays)
        val trafficDays = minOf(WATCH_TRAFFIC_MAX_DAYS, retentionDays)
        val activityCutoff = nowMs - activityDays.toLong() * DAY_MS
        val trafficCutoff = nowMs - trafficDays.toLong() * DAY_MS

        db.execSQL("DELETE FROM $TABLE_WATCH_ACTIVITY WHERE observed_at_ms < ?", arrayOf(activityCutoff))
        db.execSQL(
            """
            DELETE FROM $TABLE_WATCH_ACTIVITY
            WHERE id NOT IN (
                SELECT id FROM $TABLE_WATCH_ACTIVITY
                ORDER BY observed_at_ms DESC, id DESC
                LIMIT ?
            )
            """.trimIndent(),
            arrayOf(WATCH_ACTIVITY_MAX_ROWS)
        )
        db.execSQL("DELETE FROM $TABLE_WATCH_TRAFFIC_SUMMARY WHERE utc_day_ms < ?", arrayOf(trafficCutoff))
    }

    @Synchronized
    fun deleteWatchHistory() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(TABLE_WATCH_ACTIVITY, null, null)
            db.delete(TABLE_WATCH_TRAFFIC_SUMMARY, null, null)
            db.delete(TABLE_WATCH_REVIEW_DECISION, null, null)
            db.delete(TABLE_META, "key = ?", arrayOf(META_LIVE_WATCH_LAST_REFRESH_MS))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    @Synchronized
    fun deleteAllData() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("acknowledgements", null, null)
            db.delete(TABLE_FINDING, null, null)
            db.delete(TABLE_SCAN, null, null)
            db.delete(TABLE_APP, null, null)
            db.delete(TABLE_TRUSTED, null, null)
            db.delete(TABLE_EVENT, null, null)
            db.delete(TABLE_WATCH_ACTIVITY, null, null)
            db.delete(TABLE_WATCH_TRAFFIC_SUMMARY, null, null)
            db.delete(TABLE_WATCH_REVIEW_DECISION, null, null)
            db.delete(TABLE_META, null, null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun getMeta(key: String): String? {
        val db = readableDatabase
        db.rawQuery("SELECT value FROM $TABLE_META WHERE key = ? LIMIT 1", arrayOf(key)).use { cursor ->
            if (cursor.moveToFirst()) {
                return cursor.getString(0)
            }
        }
        return null
    }

    private fun setMeta(key: String, value: String) {
        val db = writableDatabase
        val values = ContentValues().apply {
            put("key", key)
            put("value", value)
        }
        check(db.insertWithOnConflict(TABLE_META, null, values, SQLiteDatabase.CONFLICT_REPLACE) != -1L)
    }

    private fun readScanSummary(cursor: android.database.Cursor): ScanSummary {
        val finishedAtMs = if (cursor.isNull(3)) null else cursor.getLong(3)
        return ScanSummary(
            id = cursor.getString(0),
            type = ScanType.ofRaw(cursor.getInt(1)) ?: ScanType.QUICK,
            startedAtMs = cursor.getLong(2),
            finishedAtMs = finishedAtMs,
            status = cursor.getString(4),
            skippedChecks = decodeStringList(cursor.getString(5)),
            criticalCount = cursor.getLong(6),
            highCount = cursor.getLong(7),
            mediumCount = cursor.getLong(8),
            lowCount = cursor.getLong(9)
        )
    }

    private fun readAuditedApp(cursor: android.database.Cursor): AuditedApp {
        return AuditedApp(
            packageName = cursor.getString(0),
            label = cursor.getString(1),
            certificateHash = cursor.getString(2),
            versionCode = cursor.getLong(3),
            versionName = cursor.getString(4),
            installSource = if (cursor.isNull(5)) null else cursor.getString(5),
            isKnownStore = cursor.getInt(6) == 1,
            isSystem = cursor.getInt(7) == 1,
            hasLauncher = cursor.getInt(8) == 1,
            hasAccessibility = cursor.getInt(9) == 1,
            hasNotificationAccess = cursor.getInt(10) == 1,
            isDeviceAdmin = cursor.getInt(11) == 1,
            hasOverlay = cursor.getInt(12) == 1,
            hasAllFiles = cursor.getInt(13) == 1,
            hasCamera = cursor.getInt(14) == 1,
            hasMic = cursor.getInt(15) == 1,
            hasLocation = cursor.getInt(16) == 1,
            hasBackgroundLocation = cursor.getInt(17) == 1,
            hasMediaAccess = cursor.getInt(18) == 1,
            hasSmsAccess = cursor.getInt(19) == 1,
            isTrusted = cursor.getInt(20) == 1,
            updatedAtMs = cursor.getLong(21),
            evidence = cursor.getString(22)?.let { raw ->
                val obj = JSONObject(raw)
                obj.keys().asSequence().associateWith { obj.getString(it) }
            },
            firstInstalledAtMs = if (cursor.isNull(23)) null else cursor.getLong(23),
            signerHashes = if (cursor.isNull(24)) null else decodeStringList(cursor.getString(24))
        )
    }

    private fun readFindingItem(cursor: android.database.Cursor): FindingItem {
        return FindingItem(
            id = cursor.getString(0),
            scanId = cursor.getString(1),
            target = cursor.getString(2),
            packageName = if (cursor.isNull(3)) null else cursor.getString(3),
            ruleId = cursor.getString(4),
            severity = Severity.ofRaw(cursor.getInt(5)) ?: Severity.LOW,
            confidence = Confidence.ofRaw(cursor.getInt(6)) ?: Confidence.POSSIBLE,
            title = cursor.getString(7),
            evidence = cursor.getString(8),
            fixAction = if (cursor.isNull(9)) null else cursor.getString(9),
            hasFixAction = cursor.getInt(10) == 1,
            canTrust = cursor.getInt(11) == 1,
            status = FindingStatus.ofRaw(cursor.getInt(12)) ?: FindingStatus.OPEN,
            observedAtMs = if (cursor.isNull(13)) null else cursor.getLong(13),
            manualFixSteps = if (cursor.isNull(14)) null else cursor.getString(14)
        )
    }

    private fun encodeStringList(items: List<String>): String {
        val arr = JSONArray()
        for (item in items) {
            arr.put(item)
        }
        return arr.toString()
    }

    private fun decodeStringList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            List(arr.length()) { i -> arr.getString(i) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun readWatchActivityItem(cursor: android.database.Cursor): WatchActivityItem {
        return WatchActivityItem(
            id = cursor.getString(0),
            observedAtMs = cursor.getLong(1),
            eventStartMs = if (cursor.isNull(2)) null else cursor.getLong(2),
            eventEndMs = if (cursor.isNull(3)) null else cursor.getLong(3),
            category = cursor.getString(4),
            packageName = if (cursor.isNull(5)) null else cursor.getString(5),
            appLabel = if (cursor.isNull(6)) null else cursor.getString(6),
            profileScope = cursor.getString(7),
            source = cursor.getString(8),
            signalType = cursor.getString(9),
            summary = cursor.getString(10),
            classification = parseWatchClassification(cursor.getString(11)),
            reviewState = parseWatchReviewState(cursor.getString(12)),
            bytes = if (cursor.isNull(13)) null else cursor.getLong(13),
            baselineMedianBytes = if (cursor.isNull(14)) null else cursor.getLong(14),
            sampleCount = if (cursor.isNull(15)) null else cursor.getLong(15),
            status = parseWatchStatusCode(cursor.getString(16)),
            gapReason = if (cursor.isNull(17)) null else cursor.getString(17),
            reviewedAtMs = if (cursor.isNull(18)) null else cursor.getLong(18)
        )
    }

    private fun parseWatchClassification(raw: String?): WatchClassification {
        return when (raw?.lowercase()) {
            "history" -> WatchClassification.HISTORY
            "review" -> WatchClassification.REVIEW
            else -> WatchClassification.UNKNOWN
        }
    }

    private fun encodeReviewState(state: WatchReviewState): String {
        return when (state) {
            WatchReviewState.PENDING -> "pending"
            WatchReviewState.EXPECTED_MUTED -> "expected_muted"
            WatchReviewState.DISMISSED -> "dismissed"
        }
    }

    private fun parseWatchReviewState(raw: String?): WatchReviewState {
        return when (raw?.lowercase()) {
            "expected_muted", "expectedmuted" -> WatchReviewState.EXPECTED_MUTED
            "dismissed" -> WatchReviewState.DISMISSED
            else -> WatchReviewState.PENDING
        }
    }

    private fun parseWatchStatusCode(raw: String?): WatchStatusCode {
        return when (raw?.lowercase()) {
            "available" -> WatchStatusCode.AVAILABLE
            "denied" -> WatchStatusCode.DENIED
            "unsupported" -> WatchStatusCode.UNSUPPORTED
            "delayed" -> WatchStatusCode.DELAYED
            "partial" -> WatchStatusCode.PARTIAL
            "paused" -> WatchStatusCode.PAUSED
            else -> WatchStatusCode.ERROR
        }
    }
}

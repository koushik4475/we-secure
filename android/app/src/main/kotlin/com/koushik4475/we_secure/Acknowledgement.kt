package com.koushik4475.we_secure

import java.security.MessageDigest

internal object Acknowledgement {
    fun sameSnapshot(a: AuditedApp, b: AuditedApp): Boolean =
        a.certificateHash == b.certificateHash && a.firstInstalledAtMs == b.firstInstalledAtMs &&
            a.versionCode == b.versionCode && a.evidence == b.evidence &&
            RiskRules.powerfulPermissionSignature(a) == RiskRules.powerfulPermissionSignature(b)

    fun key(app: AuditedApp, finding: FindingItem): String? {
        if (app.certificateHash.isBlank() || (app.firstInstalledAtMs ?: 0L) <= 0L || app.evidence == null ||
            finding.severity == Severity.CRITICAL || finding.packageName != app.packageName) return null
        val facts = listOf(RiskRules.VERSION, app.packageName, app.certificateHash, app.firstInstalledAtMs,
            app.versionCode, app.evidence.toSortedMap(), RiskRules.powerfulPermissionSignature(app),
            finding.ruleId, finding.severity, finding.confidence, finding.evidence)
        val bytes = facts.joinToString("") { "${it.toString().length}:$it" }.toByteArray()
        return MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}

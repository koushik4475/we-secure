package com.koushik4475.we_secure

import java.security.MessageDigest

internal object Acknowledgement {
    private val appOpsKeys = setOf("SYSTEM_ALERT_WINDOW", "MANAGE_EXTERNAL_STORAGE")

    private fun normalizeEvidence(evidence: Map<String, String>?): Map<String, String>? {
        if (evidence == null) return null
        return evidence.mapValues { (key, value) ->
            if (key in appOpsKeys && value == "unknown") "disabled" else value
        }
    }

    fun sameSnapshot(a: AuditedApp, b: AuditedApp): Boolean {
        val signersMatch = a.signerHashes == null || b.signerHashes == null ||
            a.signerHashes.sorted() == b.signerHashes.sorted()
        return a.certificateHash == b.certificateHash &&
            signersMatch &&
            a.firstInstalledAtMs == b.firstInstalledAtMs &&
            a.versionCode == b.versionCode &&
            normalizeEvidence(a.evidence) == normalizeEvidence(b.evidence) &&
            RiskRules.powerfulPermissionSignature(a) == RiskRules.powerfulPermissionSignature(b)
    }

    fun key(app: AuditedApp, finding: FindingItem): String? {
        if (app.certificateHash.isBlank() || (app.firstInstalledAtMs ?: 0L) <= 0L || app.evidence == null ||
            finding.severity == Severity.CRITICAL || finding.packageName != app.packageName) return null
        val normalizedEvidence = normalizeEvidence(app.evidence)!!.toSortedMap()
        val facts = listOf(RiskRules.VERSION, app.packageName, app.certificateHash, app.firstInstalledAtMs,
            app.versionCode, normalizedEvidence, RiskRules.powerfulPermissionSignature(app),
            finding.ruleId, finding.severity, finding.confidence, finding.evidence)
        val bytes = facts.joinToString("") { "${it.toString().length}:$it" }.toByteArray()
        return MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}

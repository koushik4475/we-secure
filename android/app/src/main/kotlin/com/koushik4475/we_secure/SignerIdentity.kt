package com.koushik4475.we_secure

import java.security.MessageDigest

/** Canonical identity for the complete current APK signer set and signing lineage. */
internal object SignerIdentity {
    data class Info(
        val certificateHash: String,
        val signerHashes: List<String>,
        val historyHashes: List<String> = emptyList(),
        val hasPastSigningCertificates: Boolean = false,
        val hasMultipleSigners: Boolean = false
    )

    fun hashCertificate(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    fun signerHashes(certificates: List<ByteArray>): List<String> {
        if (certificates.isEmpty()) return emptyList()
        return certificates.map { hashCertificate(it) }.distinct().sorted()
    }

    fun currentSet(certificates: List<ByteArray>): String {
        return signerHashes(certificates).joinToString(",")
    }

    fun fromCertificates(
        apkContentsSigners: List<ByteArray>,
        signingCertificateHistory: List<ByteArray> = emptyList(),
        hasPastSigningCertificates: Boolean = false,
        hasMultipleSigners: Boolean? = null
    ): Info {
        val current = signerHashes(apkContentsSigners)
        val history = signerHashes(signingCertificateHistory)
        val multiple = hasMultipleSigners ?: (current.size > 1)
        return Info(
            certificateHash = current.joinToString(","),
            signerHashes = current,
            historyHashes = history,
            hasPastSigningCertificates = hasPastSigningCertificates,
            hasMultipleSigners = multiple
        )
    }
}

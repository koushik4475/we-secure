package com.koushik4475.we_secure

import java.security.MessageDigest

/** Canonical identity for the complete current APK signer set. */
internal object SignerIdentity {
    fun currentSet(certificates: List<ByteArray>): String {
        if (certificates.isEmpty()) return ""
        return certificates.map { bytes ->
            MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString("") { "%02x".format(it) }
        }.distinct().sorted().joinToString(",")
    }
}

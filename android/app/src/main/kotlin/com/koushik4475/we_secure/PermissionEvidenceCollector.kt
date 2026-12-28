package com.koushik4475.we_secure

/** Point-in-time grant states. Array indices must remain paired with PackageInfo flags. */
internal object PermissionEvidenceCollector {
    const val GRANTED_FLAG = 2 // PackageInfo.REQUESTED_PERMISSION_GRANTED

    val runtimePermissions = listOf(
        "CAMERA", "RECORD_AUDIO", "ACCESS_COARSE_LOCATION", "ACCESS_FINE_LOCATION",
        "ACCESS_BACKGROUND_LOCATION", "READ_SMS", "RECEIVE_SMS", "RECEIVE_MMS",
        "RECEIVE_WAP_PUSH", "READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO", "READ_MEDIA_AUDIO",
        "READ_MEDIA_VISUAL_USER_SELECTED", "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE"
    )

    fun collect(
        requested: Array<String>?,
        flags: IntArray?,
        apiLevel: Int,
        targetSdk: Int
    ): Map<String, String> {
        val names = requested ?: return mapOf("_permissions_status" to "unknown")
        val consistentFlags = flags != null && flags.size == names.size
        val result = linkedMapOf<String, String>()
        for ((index, fullName) in names.withIndex()) {
            val name = fullName.removePrefix("android.permission.")
            if (name !in runtimePermissions) continue
            val state = when {
                !consistentFlags -> "unknown"
                (flags[index] and GRANTED_FLAG) != 0 -> "granted"
                else -> "denied"
            }
            result[name] = if (name in result && result[name] != state) "unknown" else state
        }

        // On API 33+, READ_EXTERNAL_STORAGE only reflects media access for apps targeting < 33;
        // apps targeting 33+ must use granular READ_MEDIA_* / READ_MEDIA_VISUAL_USER_SELECTED.
        if (apiLevel >= 33) {
            result["READ_EXTERNAL_STORAGE"]?.let { result["READ_EXTERNAL_STORAGE"] = "unknown" }
        }
        if (apiLevel >= 34 && result["READ_MEDIA_VISUAL_USER_SELECTED"] == "granted") {
            // The flag alone cannot distinguish selected media from full-library access.
            for (name in listOf("READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO")) {
                if (result[name] == "granted") result[name] = "unknown"
            }
        }
        if (apiLevel >= 30 && targetSdk >= 30) {
            result["WRITE_EXTERNAL_STORAGE"]?.let { result["WRITE_EXTERNAL_STORAGE"] = "unknown" }
        }
        return result
    }

    fun isGranted(evidence: Map<String, String>, vararg names: String): Boolean =
        names.any { evidence[it] == "granted" }
}

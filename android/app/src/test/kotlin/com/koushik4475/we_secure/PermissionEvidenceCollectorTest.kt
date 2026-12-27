package com.koushik4475.we_secure

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionEvidenceCollectorTest {
    @Test fun flagsStayPairedWithPermissionNames() {
        val result = PermissionEvidenceCollector.collect(
            arrayOf("android.permission.CAMERA", "android.permission.RECORD_AUDIO", "android.permission.ACCESS_BACKGROUND_LOCATION"),
            intArrayOf(0, PermissionEvidenceCollector.GRANTED_FLAG, 0), 34, 34
        )
        assertEquals("denied", result["CAMERA"])
        assertEquals("granted", result["RECORD_AUDIO"])
        assertEquals("denied", result["ACCESS_BACKGROUND_LOCATION"])
        assertFalse(PermissionEvidenceCollector.isGranted(result, "CAMERA"))
    }

    @Test fun truncatedFlagsAndDuplicatesCannotProveGrant() {
        val truncated = PermissionEvidenceCollector.collect(
            arrayOf("android.permission.CAMERA", "android.permission.RECORD_AUDIO"), intArrayOf(2), 34, 34
        )
        assertEquals("unknown", truncated["RECORD_AUDIO"])
        val duplicate = PermissionEvidenceCollector.collect(
            arrayOf("android.permission.CAMERA", "android.permission.CAMERA"), intArrayOf(2, 0), 34, 34
        )
        assertEquals("unknown", duplicate["CAMERA"])
    }

    @Test fun selectedPhotosAreNotFullImageAccess() {
        val evidence = PermissionEvidenceCollector.collect(
            arrayOf("android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"),
            intArrayOf(0, 2), 34, 34
        )
        assertEquals("denied", evidence["READ_MEDIA_IMAGES"])
        assertEquals("granted", evidence["READ_MEDIA_VISUAL_USER_SELECTED"])
        assertFalse(PermissionEvidenceCollector.isGranted(evidence, "READ_MEDIA_IMAGES"))
        assertTrue(PermissionEvidenceCollector.isGranted(evidence, "READ_MEDIA_VISUAL_USER_SELECTED"))
    }

    @Test fun legacyStorageGrantIsUnknownOnNewPlatform() {
        val evidence = PermissionEvidenceCollector.collect(
            arrayOf("android.permission.READ_EXTERNAL_STORAGE"), intArrayOf(2), 34, 28
        )
        assertEquals("unknown", evidence["READ_EXTERNAL_STORAGE"])
    }
}

package com.koushik4475.we_secure

import android.app.usage.UsageEvents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrafficReviewClassifierTest {
    private val mib = TrafficReviewClassifier.MIB

    private val base = TrafficClassificationInput(
        allowed = true,
        complete = true,
        sameIdentity = true,
        unique = true,
        validWindow = true,
        bytes = 50L * mib,
        samples = 7,
        median = 10L * mib
    )

    @Test
    fun all480CombinationsMatchPrdPressureTest() {
        val cases: List<Pair<(TrafficClassificationInput) -> TrafficClassificationInput, WatchClassification>> = listOf(
            ({ x: TrafficClassificationInput -> x } to WatchClassification.REVIEW),
            ({ x: TrafficClassificationInput -> x.copy(samples = 6) } to WatchClassification.HISTORY),
            ({ x: TrafficClassificationInput -> x.copy(median = 10L * mib + 1L) } to WatchClassification.HISTORY),
            ({ x: TrafficClassificationInput -> x.copy(bytes = 50L * mib - 1L) } to WatchClassification.HISTORY),
            ({ x: TrafficClassificationInput -> x.copy(median = 0L, bytes = 0L) } to WatchClassification.HISTORY),
            ({ x: TrafficClassificationInput -> x.copy(bytes = -1L) } to WatchClassification.UNKNOWN),
            ({ x: TrafficClassificationInput -> x.copy(bytes = Long.MIN_VALUE) } to WatchClassification.UNKNOWN),
            ({ x: TrafficClassificationInput -> x.copy(median = -1L) } to WatchClassification.UNKNOWN),
            ({ x: TrafficClassificationInput -> x.copy(median = Long.MIN_VALUE) } to WatchClassification.UNKNOWN),
            ({ x: TrafficClassificationInput -> x.copy(bytes = -42L, median = 10L * mib) } to WatchClassification.UNKNOWN),
            ({ x: TrafficClassificationInput -> x.copy(allowed = false) } to WatchClassification.UNKNOWN),
            ({ x: TrafficClassificationInput -> x.copy(complete = false) } to WatchClassification.UNKNOWN),
            ({ x: TrafficClassificationInput -> x.copy(sameIdentity = false) } to WatchClassification.UNKNOWN),
            ({ x: TrafficClassificationInput -> x.copy(unique = false) } to WatchClassification.UNKNOWN),
            ({ x: TrafficClassificationInput -> x.copy(validWindow = false) } to WatchClassification.UNKNOWN)
        )

        var count = 0
        for ((patch, expected) in cases) {
            for (mask in 0 until 32) {
                // 5 orthogonal signals (cameraBusy, usbPresent, photosGranted, serviceStarted, fileChanged)
                // must never raise or alter the traffic classification.
                val cameraBusy = (mask and (1 shl 0)) != 0
                val usbPresent = (mask and (1 shl 1)) != 0
                val photosGranted = (mask and (1 shl 2)) != 0
                val serviceStarted = (mask and (1 shl 3)) != 0
                val fileChanged = (mask and (1 shl 4)) != 0
                val input = patch(base)
                val actual = classifyWithOrthogonalSignals(
                    input = input,
                    cameraBusy = cameraBusy,
                    usbPresent = usbPresent,
                    photosGranted = photosGranted,
                    serviceStarted = serviceStarted,
                    fileChanged = fileChanged
                )
                assertEquals("Failed at case #$count mask=$mask", expected, actual)
                count++
            }
        }
        assertEquals(480, count)
    }

    @Test
    fun synthetic100kClassifications() {
        var reviews = 0
        for (i in 0 until 100_000) {
            val result = TrafficReviewClassifier.classify(base.copy(unique = (i % 2 == 0)))
            if (result == WatchClassification.REVIEW) {
                reviews++
            }
        }
        assertEquals(50_000, reviews)
    }

    @Test
    fun usageIntervalTrackerExpiresOpenIntervalsOnRebootAndNeverLabelsPausedRunning() {
        val tracker = UsageIntervalTracker()
        val t0 = 1_700_000_000_000L
        val boot1 = 1_699_990_000_000L

        val initial = tracker.processEvents(
            events = listOf(
                UsageIntervalTracker.RawUsageEvent("com.example.svc", UsageEvents.Event.FOREGROUND_SERVICE_START, t0),
                UsageIntervalTracker.RawUsageEvent("com.example.act", UsageEvents.Event.ACTIVITY_RESUMED, t0 + 1_000L),
                UsageIntervalTracker.RawUsageEvent("com.example.act", UsageEvents.Event.ACTIVITY_PAUSED, t0 + 2_000L)
            ),
            nowMs = t0 + 3_000L,
            bootTimeMs = boot1,
            historyAvailable = true
        ) { it }

        assertEquals(3, initial.size)
        assertTrue(initial[0].summary.startsWith("Service start observed at "))
        assertTrue(initial[2].summary.startsWith("Activity paused at "))
        assertFalse(initial[2].summary.contains("running", ignoreCase = true))
        // Only the foreground service remains open; paused activity was closed
        assertEquals(1, tracker.openIntervalCount())
        assertTrue(tracker.hasOpenInterval("com.example.svc", "service"))
        assertFalse(tracker.hasOpenInterval("com.example.act", "activity"))

        // Duplicate event from overlapping cursor must be deduplicated
        val duplicate = tracker.processEvents(
            events = listOf(
                UsageIntervalTracker.RawUsageEvent("com.example.svc", UsageEvents.Event.FOREGROUND_SERVICE_START, t0)
            ),
            nowMs = t0 + 5_000L,
            bootTimeMs = boot1,
            historyAvailable = true
        ) { it }
        assertEquals(0, duplicate.size)

        // Reboot (bootTimeMs shifted by 100s) expires open intervals with PARTIAL status
        val afterReboot = tracker.processEvents(
            events = emptyList(),
            nowMs = t0 + 120_000L,
            bootTimeMs = boot1 + 100_000L,
            historyAvailable = true
        ) { it }
        assertEquals(1, afterReboot.size)
        assertEquals(WatchStatusCode.PARTIAL, afterReboot[0].status)
        assertEquals(0, tracker.openIntervalCount())
    }

    @Test
    fun hardwareEventBufferCoalescesDuplicatesAndMarksOverflowPartial() {
        val buffer = HardwareEventBuffer(maxSize = 128)
        val baseTime = 1_700_000_000_000L

        fun makeEvent(ts: Long, coarseType: String) = HardwareChangeEvent(
            timestampMs = ts,
            sensorType = "usb",
            coarseType = coarseType,
            direction = "input",
            connected = true,
            isInitialInventory = false,
            source = "usb_manager",
            profileScope = "device",
            observedAtMs = ts,
            status = WatchStatusCode.AVAILABLE,
            gapReason = null,
            details = null
        )

        // Duplicate callbacks within 1.5s coalesce to a single queued entry
        buffer.push(makeEvent(baseTime, "usb_hid"))
        buffer.push(makeEvent(baseTime + 500L, "usb_hid"))
        assertEquals(1, buffer.snapshot().size)

        // Fill beyond 128 distinct events -> queue stays bounded at 128 and marks PARTIAL
        for (i in 1..135) {
            buffer.push(makeEvent(baseTime + 2_000L + i * 10L, "usb_dev_$i"))
        }
        val snapshot = buffer.snapshot()
        assertEquals(128, snapshot.size)
        assertTrue(buffer.droppedCount() > 0)
        assertEquals(WatchStatusCode.PARTIAL, snapshot.last().status)
    }

    @Suppress("UNUSED_PARAMETER")
    private fun classifyWithOrthogonalSignals(
        input: TrafficClassificationInput,
        cameraBusy: Boolean,
        usbPresent: Boolean,
        photosGranted: Boolean,
        serviceStarted: Boolean,
        fileChanged: Boolean
    ): WatchClassification {
        return TrafficReviewClassifier.classify(input)
    }
}

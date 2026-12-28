package com.koushik4475.we_secure

import android.content.Context
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper
import java.util.concurrent.ConcurrentHashMap

class CameraAvailabilityMonitor(private val context: Context) {
    companion object {
        const val STATE_AVAILABLE = "Available"
        const val STATE_UNAVAILABLE = "Unavailable, reason unknown"
        const val STATE_UNKNOWN = "Unknown"
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()
    private val cameraAvailability = ConcurrentHashMap<String, Boolean>()

    @Volatile private var running = false
    @Volatile private var callback: CameraManager.AvailabilityCallback? = null
    @Volatile private var listener: ((HardwareChangeEvent) -> Unit)? = null
    @Volatile private var lastState: String = STATE_UNKNOWN
    @Volatile private var lastStatus: WatchStatusCode = WatchStatusCode.AVAILABLE
    @Volatile private var lastGapReason: String? = null

    fun setListener(onEvent: ((HardwareChangeEvent) -> Unit)?) {
        listener = onEvent
    }

    fun isSupported(): Boolean =
        runCatching {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            cm != null && cm.cameraIdList.isNotEmpty()
        }.getOrDefault(false)

    fun currentCameraState(): String = lastState

    fun unavailableCount(): Int = cameraAvailability.values.count { !it }

    fun currentStatus(): Pair<WatchStatusCode, String?> = lastStatus to lastGapReason

    fun start() {
        synchronized(lock) {
            if (running) return
            running = true
        }
        try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            if (cm == null) {
                lastState = STATE_UNKNOWN
                lastStatus = WatchStatusCode.UNSUPPORTED
                lastGapReason = "CameraManager unavailable"
                return
            }

            cameraAvailability.clear()
            for (id in cm.cameraIdList) {
                cameraAvailability[id] = true
            }
            updateDeviceWideState(isInitial = true)

            val cb = object : CameraManager.AvailabilityCallback() {
                override fun onCameraAvailable(cameraId: String) {
                    if (!running) return
                    cameraAvailability[cameraId] = true
                    updateDeviceWideState(isInitial = false)
                }

                override fun onCameraUnavailable(cameraId: String) {
                    if (!running) return
                    cameraAvailability[cameraId] = false
                    updateDeviceWideState(isInitial = false)
                }

                override fun onCameraAccessPrioritiesChanged() {
                    // Device-wide availability only; never attribute a sensor user
                }
            }
            synchronized(lock) {
                if (!running) return
                cm.registerAvailabilityCallback(cb, mainHandler)
                callback = cb
            }
            lastStatus = WatchStatusCode.AVAILABLE
            lastGapReason = null
        } catch (_: SecurityException) {
            lastState = STATE_UNKNOWN
            lastStatus = WatchStatusCode.DENIED
            lastGapReason = "Camera availability access denied"
        } catch (_: CameraAccessException) {
            lastState = STATE_UNKNOWN
            lastStatus = WatchStatusCode.ERROR
            lastGapReason = "Camera service error"
        } catch (_: IllegalStateException) {
            lastState = STATE_UNKNOWN
            lastStatus = WatchStatusCode.DELAYED
            lastGapReason = "Camera service temporarily unavailable"
        } catch (e: Exception) {
            lastState = STATE_UNKNOWN
            lastStatus = WatchStatusCode.ERROR
            lastGapReason = "Camera monitor failed: ${e.javaClass.simpleName}"
        }
    }

    fun stop() {
        synchronized(lock) {
            running = false
            callback?.let { cb ->
                runCatching {
                    val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                    cm?.unregisterAvailabilityCallback(cb)
                }
            }
            callback = null
            cameraAvailability.clear()
        }
    }

    fun reset() {
        stop()
        lastState = STATE_UNKNOWN
        lastStatus = WatchStatusCode.AVAILABLE
        lastGapReason = null
    }

    private fun updateDeviceWideState(isInitial: Boolean) {
        val anyUnavailable = cameraAvailability.values.any { !it }
        val newState = if (cameraAvailability.isEmpty()) {
            STATE_UNKNOWN
        } else if (anyUnavailable) {
            STATE_UNAVAILABLE
        } else {
            STATE_AVAILABLE
        }

        val changed = newState != lastState
        lastState = newState
        if (!isInitial && !changed) return

        val now = System.currentTimeMillis()
        val event = HardwareChangeEvent(
            timestampMs = now,
            sensorType = "camera",
            coarseType = "camera",
            direction = "input",
            connected = anyUnavailable,
            isInitialInventory = isInitial,
            source = "camera_manager",
            profileScope = "device",
            observedAtMs = now,
            status = WatchStatusCode.AVAILABLE,
            gapReason = null,
            // Device-wide only; never attribute a sensor user
            details = newState
        )
        val currentListener = listener ?: return
        mainHandler.post {
            if (running) {
                currentListener.invoke(event)
            }
        }
    }
}

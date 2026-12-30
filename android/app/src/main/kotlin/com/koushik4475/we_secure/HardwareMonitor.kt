package com.koushik4475.we_secure

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat

/**
 * Bounded, coalescing hardware event buffer (default max 128 events).
 * Duplicate consecutive/same-signature events are coalesced; if capacity is exceeded,
 * the oldest event is dropped and subsequent/overflow status is marked PARTIAL.
 */
internal class HardwareEventBuffer(
    private val maxSize: Int = 128
) {
    private val queue = ArrayDeque<HardwareChangeEvent>(maxSize)
    private val lastBySignature = HashMap<String, HardwareChangeEvent>()
    private var droppedCount: Int = 0

    @Synchronized
    fun push(event: HardwareChangeEvent): HardwareChangeEvent {
        val signature = "${event.sensorType}|${event.coarseType}|${event.direction}|${event.connected}|${event.isInitialInventory}"
        val previous = lastBySignature[signature]
        if (previous != null &&
            previous.connected == event.connected &&
            previous.isInitialInventory == event.isInitialInventory &&
            (event.timestampMs - previous.timestampMs) in 0L..1_500L
        ) {
            // Coalesce duplicate callback within 1.5s window
            val coalesced = if (droppedCount > 0 && event.status == WatchStatusCode.AVAILABLE) {
                event.copy(
                    status = WatchStatusCode.PARTIAL,
                    gapReason = event.gapReason ?: "Coalesced; $droppedCount older event(s) dropped"
                )
            } else {
                event
            }
            lastBySignature[signature] = coalesced
            return coalesced
        }

        if (queue.size >= maxSize) {
            queue.removeFirst()
            droppedCount++
        }

        val effectiveEvent = if (droppedCount > 0 && event.status == WatchStatusCode.AVAILABLE) {
            event.copy(
                status = WatchStatusCode.PARTIAL,
                gapReason = event.gapReason ?: "Hardware event buffer full; $droppedCount event(s) dropped"
            )
        } else {
            event
        }

        queue.addLast(effectiveEvent)
        lastBySignature[signature] = effectiveEvent
        return effectiveEvent
    }

    @Synchronized
    fun snapshot(): List<HardwareChangeEvent> = queue.toList()

    @Synchronized
    fun droppedCount(): Int = droppedCount

    @Synchronized
    fun clear() {
        queue.clear()
        lastBySignature.clear()
        droppedCount = 0
    }
}

class HardwareMonitor(private val context: Context) {
    companion object {
        private const val MAX_BUFFER_SIZE = 128
    }

    private val buffer = HardwareEventBuffer(MAX_BUFFER_SIZE)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()

    @Volatile private var running = false
    @Volatile private var listener: ((HardwareChangeEvent) -> Unit)? = null
    @Volatile private var sessionId = 0
    @Volatile private var activeUsbCount = 0
    @Volatile private var activeAudioCount = 0
    @Volatile private var lastStatus = WatchStatusCode.AVAILABLE
    @Volatile private var lastGapReason: String? = null

    private var usbReceiver: BroadcastReceiver? = null
    private var audioCallback: AudioDeviceCallback? = null
    private val knownAudioDeviceIds = HashSet<Int>()

    fun setListener(onEvent: ((HardwareChangeEvent) -> Unit)?) {
        listener = onEvent
    }

    fun isUsbSupported(): Boolean =
        runCatching { context.getSystemService(Context.USB_SERVICE) as? UsbManager != null }
            .getOrDefault(false)

    fun isAudioSupported(): Boolean =
        runCatching { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager != null }
            .getOrDefault(false)

    fun activeSensorCount(): Int = (activeUsbCount + activeAudioCount).coerceAtLeast(0)

    fun currentStatus(): Pair<WatchStatusCode, String?> = lastStatus to lastGapReason

    fun recentEvents(): List<HardwareChangeEvent> = buffer.snapshot()

    fun start(): List<HardwareChangeEvent> {
        val sid: Int
        synchronized(lock) {
            if (running) return emptyList()
            running = true
            sid = ++sessionId
        }

        val initialEvents = mutableListOf<HardwareChangeEvent>()
        val now = System.currentTimeMillis()

        // 1. Initial USB inventory (coarse class/type, direction, connected; NO serials/MACs)
        try {
            val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager
            if (usbManager != null) {
                val devices = usbManager.deviceList?.values ?: emptyList()
                activeUsbCount = devices.size
                for (device in devices) {
                    val event = buffer.push(toUsbEvent(device, connected = true, isInitial = true, nowMs = now))
                    initialEvents.add(event)
                }
                synchronized(lock) {
                    if (running) registerUsbReceiverLocked()
                }
            } else {
                lastStatus = WatchStatusCode.PARTIAL
                lastGapReason = "USB service unavailable"
            }
        } catch (_: SecurityException) {
            lastStatus = WatchStatusCode.PARTIAL
            lastGapReason = "USB inventory access denied"
        } catch (_: Exception) {
            lastStatus = WatchStatusCode.PARTIAL
            lastGapReason = "USB inventory unavailable"
        }

        // 2. Initial Audio inventory (exclude blanket Bluetooth; focus on wired/USB/built-in)
        try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (audioManager != null) {
                val devices = audioManager.getDevices(
                    AudioManager.GET_DEVICES_INPUTS or AudioManager.GET_DEVICES_OUTPUTS
                )
                    .filter { isIncludedAudioDevice(it) }
                activeAudioCount = devices.size
                for (device in devices) {
                    val event = buffer.push(toAudioEvent(device, connected = true, isInitial = true, nowMs = now))
                    initialEvents.add(event)
                }
                synchronized(lock) {
                    knownAudioDeviceIds.clear()
                    for (device in devices) {
                        knownAudioDeviceIds.add(device.id)
                    }
                    if (running) registerAudioCallbackLocked(audioManager)
                }
            } else {
                lastStatus = WatchStatusCode.PARTIAL
                lastGapReason = "Audio service unavailable"
            }
        } catch (_: SecurityException) {
            lastStatus = WatchStatusCode.PARTIAL
            lastGapReason = "Audio inventory access denied"
        } catch (_: Exception) {
            lastStatus = WatchStatusCode.PARTIAL
            lastGapReason = "Audio inventory unavailable"
        }

        val currentListener = listener
        if (currentListener != null) {
            for (ev in initialEvents) {
                mainHandler.post { if (running && sessionId == sid) currentListener.invoke(ev) }
            }
        }
        return initialEvents
    }

    fun stop() {
        synchronized(lock) {
            running = false
            sessionId++
            usbReceiver?.let { receiver ->
                runCatching { context.unregisterReceiver(receiver) }
            }
            usbReceiver = null

            audioCallback?.let { cb ->
                runCatching {
                    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    am?.unregisterAudioDeviceCallback(cb)
                }
            }
            audioCallback = null
            knownAudioDeviceIds.clear()
        }
    }

    fun reset() {
        stop()
        buffer.clear()
        activeUsbCount = 0
        activeAudioCount = 0
        lastStatus = WatchStatusCode.AVAILABLE
        lastGapReason = null
    }

    private fun registerUsbReceiverLocked() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (!running || intent == null) return
                val action = intent.action ?: return
                val connected = when (action) {
                    UsbManager.ACTION_USB_DEVICE_ATTACHED -> true
                    UsbManager.ACTION_USB_DEVICE_DETACHED -> false
                    else -> return
                }
                val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                }
                refreshUsbCount()
                val now = System.currentTimeMillis()
                val ev = if (device != null) {
                    toUsbEvent(device, connected = connected, isInitial = false, nowMs = now)
                } else {
                    HardwareChangeEvent(
                        timestampMs = now,
                        sensorType = "usb",
                        coarseType = "usb_device",
                        direction = "unknown",
                        connected = connected,
                        isInitialInventory = false,
                        source = "usb_manager",
                        profileScope = "device",
                        observedAtMs = now,
                        status = WatchStatusCode.AVAILABLE,
                        gapReason = null,
                        details = if (connected) "USB device attached" else "USB device detached"
                    )
                }
                emitEvent(ev)
            }
        }
        val filter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        usbReceiver = receiver
    }

    private fun registerAudioCallbackLocked(audioManager: AudioManager) {
        val cb = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
                if (!running) return
                val filtered = synchronized(lock) {
                    addedDevices.filter { isIncludedAudioDevice(it) && knownAudioDeviceIds.add(it.id) }
                }
                if (filtered.isEmpty()) return
                refreshAudioCount(audioManager)
                val now = System.currentTimeMillis()
                for (device in filtered) {
                    emitEvent(toAudioEvent(device, connected = true, isInitial = false, nowMs = now))
                }
            }

            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
                if (!running) return
                val filtered = synchronized(lock) {
                    removedDevices.filter { isIncludedAudioDevice(it) && knownAudioDeviceIds.remove(it.id) }
                }
                if (filtered.isEmpty()) return
                refreshAudioCount(audioManager)
                val now = System.currentTimeMillis()
                for (device in filtered) {
                    emitEvent(toAudioEvent(device, connected = false, isInitial = false, nowMs = now))
                }
            }
        }
        audioManager.registerAudioDeviceCallback(cb, mainHandler)
        audioCallback = cb
    }

    private fun emitEvent(event: HardwareChangeEvent) {
        val buffered = buffer.push(event)
        val sid = sessionId
        if (!running) return
        val currentListener = listener ?: return
        mainHandler.post {
            if (running && sessionId == sid) {
                currentListener.invoke(buffered)
            }
        }
    }

    private fun refreshUsbCount() {
        runCatching {
            val um = context.getSystemService(Context.USB_SERVICE) as? UsbManager
            activeUsbCount = um?.deviceList?.size ?: 0
        }
    }

    private fun refreshAudioCount(audioManager: AudioManager) {
        runCatching {
            activeAudioCount = audioManager.getDevices(
                AudioManager.GET_DEVICES_INPUTS or AudioManager.GET_DEVICES_OUTPUTS
            )
                .count { isIncludedAudioDevice(it) }
        }
    }

    private fun isIncludedAudioDevice(info: AudioDeviceInfo): Boolean {
        val type = info.type
        if (type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            type == AudioDeviceInfo.TYPE_HEARING_AID
        ) {
            return false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                type == AudioDeviceInfo.TYPE_BLE_SPEAKER
            ) {
                return false
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            type == AudioDeviceInfo.TYPE_BLE_BROADCAST
        ) {
            return false
        }
        return true
    }

    private fun toUsbEvent(
        device: UsbDevice,
        connected: Boolean,
        isInitial: Boolean,
        nowMs: Long
    ): HardwareChangeEvent {
        // Coarse class/type only; NEVER read device.serialNumber or MAC addresses
        val coarseClass = resolveUsbCoarseType(device)
        val direction = when (coarseClass) {
            "usb_hid", "usb_video" -> "input"
            "usb_audio" -> "input_output"
            "usb_storage", "usb_comm" -> "input_output"
            else -> "unknown"
        }
        return HardwareChangeEvent(
            timestampMs = nowMs,
            sensorType = "usb",
            coarseType = coarseClass,
            direction = direction,
            connected = connected,
            isInitialInventory = isInitial,
            source = "usb_manager",
            profileScope = "device",
            observedAtMs = nowMs,
            status = WatchStatusCode.AVAILABLE,
            gapReason = null,
            details = if (isInitial) {
                "Connected $coarseClass"
            } else if (connected) {
                "Attached $coarseClass"
            } else {
                "Detached $coarseClass"
            }
        )
    }

    private fun resolveUsbCoarseType(device: UsbDevice): String {
        val classes = mutableListOf(device.deviceClass)
        for (i in 0 until device.interfaceCount) {
            classes.add(device.getInterface(i).interfaceClass)
        }
        return when {
            classes.any { it == UsbConstants.USB_CLASS_VIDEO } -> "usb_video"
            classes.any { it == UsbConstants.USB_CLASS_AUDIO } -> "usb_audio"
            classes.any { it == UsbConstants.USB_CLASS_HID } -> "usb_hid"
            classes.any { it == UsbConstants.USB_CLASS_MASS_STORAGE } -> "usb_storage"
            classes.any { it == UsbConstants.USB_CLASS_COMM || it == UsbConstants.USB_CLASS_WIRELESS_CONTROLLER } -> "usb_comm"
            else -> "usb_device"
        }
    }

    private fun toAudioEvent(
        info: AudioDeviceInfo,
        connected: Boolean,
        isInitial: Boolean,
        nowMs: Long
    ): HardwareChangeEvent {
        val coarseType = when (info.type) {
            AudioDeviceInfo.TYPE_BUILTIN_MIC -> "builtin_mic"
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "builtin_speaker"
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "builtin_earpiece"
            AudioDeviceInfo.TYPE_WIRED_HEADSET -> "wired_headset"
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "wired_headphones"
            AudioDeviceInfo.TYPE_USB_DEVICE -> "usb_audio_device"
            AudioDeviceInfo.TYPE_USB_ACCESSORY -> "usb_audio_accessory"
            AudioDeviceInfo.TYPE_USB_HEADSET -> "usb_headset"
            AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC -> "hdmi_audio"
            AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL -> "line_audio"
            else -> "audio_endpoint"
        }
        val direction = when {
            info.isSource && info.isSink -> "input_output"
            info.isSource -> "input"
            info.isSink -> "output"
            else -> "unknown"
        }
        return HardwareChangeEvent(
            timestampMs = nowMs,
            sensorType = "audio",
            coarseType = coarseType,
            direction = direction,
            connected = connected,
            isInitialInventory = isInitial,
            source = "audio_manager",
            profileScope = "device",
            observedAtMs = nowMs,
            status = WatchStatusCode.AVAILABLE,
            gapReason = null,
            details = if (isInitial) {
                "Present $coarseType ($direction)"
            } else if (connected) {
                "Added $coarseType ($direction)"
            } else {
                "Removed $coarseType ($direction)"
            }
        )
    }
}

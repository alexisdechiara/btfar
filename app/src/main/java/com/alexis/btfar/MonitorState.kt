package com.alexis.btfar

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Live state published by the service for the screen (same process, no binder needed). */
object MonitorState {
    enum class Mode { STOPPED, SCANNING, WAITING_DEVICE, PAUSED, ERROR }
    enum class Problem { NO_DEVICE, BLUETOOTH_OFF, NO_PERMISSION, SCAN_FAILED }

    /** One point per service tick, for the chart. [time] is SystemClock.elapsedRealtime. */
    data class Point(val time: Long, val raw: Int?, val average: Int?)

    data class DeviceSnapshot(
        /** False while its scan is off because it is not connected to the phone. */
        val tracking: Boolean = false,
        val lastRssi: Int? = null,
        val averageRssi: Int? = null,
        val lost: Boolean = false,
        val state: ProximityEngine.State = ProximityEngine.State.UNKNOWN,
        val connected: Boolean? = null,
        /** Connected again by hand while far: left alone until it has been back. */
        val held: Boolean = false,
        val points: List<Point> = emptyList(),
    ) {
        /** Current level, or null when there is nothing trustworthy to show. */
        val level: Int? get() = averageRssi.takeIf { tracking && !lost }
    }

    data class Snapshot(
        val mode: Mode = Mode.STOPPED,
        /** Set with [Mode.ERROR]; null there means that the scan is still starting. */
        val problem: Problem? = null,
        val devices: Map<String, DeviceSnapshot> = emptyMap(),
    ) {
        fun of(device: Device?): DeviceSnapshot = device?.let { devices[it.ble] } ?: DeviceSnapshot()
    }

    private val _snapshot = MutableStateFlow(Snapshot())
    val snapshot: StateFlow<Snapshot> = _snapshot

    fun publish(value: Snapshot) {
        _snapshot.value = value
    }
}

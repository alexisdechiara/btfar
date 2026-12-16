package com.alexis.btfar

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Live state published by the service for the screen (same process, no binder needed). */
object MonitorState {
    enum class Mode { STOPPED, SCANNING, WAITING_HEADSET, PAUSED, ERROR }

    /** One point per service tick, for the chart. [time] is SystemClock.elapsedRealtime. */
    data class Point(val time: Long, val raw: Int?, val average: Int?)

    data class Snapshot(
        val mode: Mode = Mode.STOPPED,
        val lastRssi: Int? = null,
        val averageRssi: Int? = null,
        val lost: Boolean = false,
        val state: ProximityEngine.State = ProximityEngine.State.UNKNOWN,
        val error: String? = null,
        val headsetConnected: Boolean? = null,
        val points: List<Point> = emptyList(),
    ) {
        val running get() = mode != Mode.STOPPED
    }

    private val _snapshot = MutableStateFlow(Snapshot())
    val snapshot: StateFlow<Snapshot> = _snapshot

    fun publish(value: Snapshot) {
        _snapshot.value = value
    }
}

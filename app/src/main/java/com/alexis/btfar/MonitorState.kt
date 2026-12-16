package com.alexis.btfar

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Live state published by the service for the screen (same process, no binder needed). */
object MonitorState {
    data class Snapshot(
        val running: Boolean = false,
        val lastRssi: Int? = null,
        val averageRssi: Int? = null,
        val lost: Boolean = false,
        val state: ProximityEngine.State = ProximityEngine.State.UNKNOWN,
        val error: String? = null,
        val lastAction: String? = null,
    )

    private val _snapshot = MutableStateFlow(Snapshot())
    val snapshot: StateFlow<Snapshot> = _snapshot

    fun publish(value: Snapshot) {
        _snapshot.value = value
    }
}

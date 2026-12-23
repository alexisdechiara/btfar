package com.alexis.btfar

/*
 * Tells a device that the user connected again by hand from one whose disconnection failed or that
 * came back by itself at once. Pure and clock-injected, like [ProximityEngine].
 */
class LinkWatch {
    private var cut = false
    private var offSince: Long? = null

    /** The app has just asked for the disconnection. */
    fun onDeparture() {
        cut = true
        offSince = null
    }

    /** The app has seen it return: the next connection is its own. */
    fun onReturn() {
        cut = false
        offSince = null
    }

    /** To call on every tick; true once, when it was connected again by hand after a departure. */
    fun connectedByHand(connected: Boolean?, now: Long): Boolean {
        if (!cut) return false
        if (connected == false && offSince == null) offSince = now
        val off = offSince
        if (connected != true || off == null) return false
        offSince = null
        return now - off >= BY_ITSELF_MS
    }

    private companion object {
        /** Some headsets connect again by themselves right after being disconnected. */
        const val BY_ITSELF_MS = 5_000L
    }
}

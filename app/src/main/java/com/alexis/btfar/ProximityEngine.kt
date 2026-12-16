package com.alexis.btfar

import kotlin.math.roundToInt

/*
 * Pure, clock-injected state machine (no Android classes) so it can be unit tested.
 *
 * - Keeps a sliding window of the last [windowSize] RSSI samples and exposes their mean.
 * - FAR fires when the mean stays below the threshold for [farDwellMs]. A headset that is really
 *   out of range stops advertising, so no new sample ever arrives: silence for [lostAfterMs] is
 *   therefore treated as "below threshold" too, otherwise FAR could practically never trigger.
 * - FAR is rate limited to one send per [farCooldownMs]. While the cooldown blocks it, the
 *   condition stays pending and is retried on the next tick.
 * - NEAR fires only after a FAR, when the mean climbs above threshold + [nearHysteresisDb]
 *   (default -85 -> -75 dBm).
 *
 * All times are monotonic milliseconds (SystemClock.elapsedRealtime in the service).
 */
class ProximityEngine(
    private val startedAt: Long,
    private val windowSize: Int = 5,
    private val farDwellMs: Long = 10_000,
    private val lostAfterMs: Long = 10_000,
    private val farCooldownMs: Long = 60_000,
    private val nearHysteresisDb: Int = 10,
) {
    enum class State { UNKNOWN, NEAR, FAR }
    enum class Action { FAR, NEAR }

    var state = State.UNKNOWN
        private set

    private val window = ArrayDeque<Int>()
    private var lastSampleAt: Long? = null
    private var belowSince: Long? = null
    private var lastFarSentAt: Long? = null

    fun onSample(rssi: Int, now: Long) {
        // Samples older than the loss delay no longer describe the current distance
        if (isLost(now)) window.clear()
        window.addLast(rssi)
        while (window.size > windowSize) window.removeFirst()
        lastSampleAt = now
    }

    fun average(): Int? =
        if (window.isEmpty()) null else window.average().roundToInt()

    fun isLost(now: Long): Boolean = now - (lastSampleAt ?: startedAt) >= lostAfterMs

    /** Evaluates the rules at [now]; returns the broadcast to send, if any. */
    fun tick(now: Long, farThresholdDbm: Int): Action? {
        val lost = isLost(now)
        val avg = average()

        val below = lost || (avg != null && avg < farThresholdDbm)
        if (below) {
            if (belowSince == null) belowSince = if (lost) (lastSampleAt ?: startedAt) else now
        } else {
            belowSince = null
        }

        val since = belowSince
        if (since != null && state != State.FAR && now - since >= farDwellMs) {
            val last = lastFarSentAt
            if (last == null || now - last >= farCooldownMs) {
                state = State.FAR
                lastFarSentAt = now
                return Action.FAR
            }
            return null
        }

        if (state == State.FAR && !lost && avg != null && avg > farThresholdDbm + nearHysteresisDb) {
            state = State.NEAR
            belowSince = null
            return Action.NEAR
        }
        return null
    }
}

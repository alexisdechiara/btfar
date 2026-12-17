package com.alexis.btfar

import kotlin.math.roundToInt

/*
 * Pure, clock-injected state machine (no Android classes) so it can be unit tested.
 *
 * - Keeps a sliding window of the last windowSize RSSI samples and exposes their mean.
 * - FAR fires when the mean stays below the threshold for farDwellMs. Nothing is received from a
 *   device out of range, so silence for lostAfterMs counts too, but only if the signal was already
 *   fading (halfway between both limits). Seen on a real headset: with the phone idle it can stay
 *   silent for more than 10 s at less than 1 m, which must not disconnect it.
 * - FAR is rate limited to one send per farCooldownMs. While the cooldown blocks it, the
 *   condition stays pending and is retried on the next tick.
 * - NEAR fires only after a FAR, when the mean climbs above threshold + nearHysteresisDb
 *   (default -85 -> -75 dBm).
 *
 * All times are monotonic milliseconds (SystemClock.elapsedRealtime in the service).
 */
data class EngineConfig(
    val windowSize: Int = 5,
    val farDwellMs: Long = 10_000,
    val lostAfterMs: Long = 10_000,
    val farCooldownMs: Long = 60_000,
    val nearHysteresisDb: Int = 10,
)

class ProximityEngine(
    private val startedAt: Long,
    /** Replaced live when the user changes the advanced settings. */
    var config: EngineConfig = EngineConfig(),
    /** FAR when resuming after the app disconnected the device, so that NEAR can still fire. */
    initialState: State = State.UNKNOWN,
) {
    enum class State { UNKNOWN, NEAR, FAR }
    enum class Action { FAR, NEAR }

    var state = initialState
        private set

    private val window = ArrayDeque<Int>()
    private var lastSampleAt: Long? = null
    private var belowSince: Long? = null
    private var lastFarSentAt: Long? = null

    fun onSample(rssi: Int, now: Long) {
        // Samples older than the loss delay no longer describe the current distance
        if (isLost(now)) window.clear()
        window.addLast(rssi)
        while (window.size > config.windowSize) window.removeFirst()
        lastSampleAt = now
    }

    fun average(): Int? {
        // The window size may have been reduced since the last sample
        val values = window.toList().takeLast(config.windowSize)
        return if (values.isEmpty()) null else values.average().roundToInt()
    }

    fun isLost(now: Long): Boolean = now - (lastSampleAt ?: startedAt) >= config.lostAfterMs

    /** Evaluates the rules at [now]; returns the broadcast to send, if any. */
    fun tick(now: Long, farThresholdDbm: Int): Action? {
        val lost = isLost(now)
        val avg = average()

        val silenceLimit = farThresholdDbm + config.nearHysteresisDb / 2
        val below = avg != null && avg < (if (lost) silenceLimit else farThresholdDbm)
        if (below) {
            if (belowSince == null) belowSince = if (lost) lastSampleAt ?: startedAt else now
        } else {
            belowSince = null
        }

        val since = belowSince
        if (since != null && state != State.FAR && now - since >= config.farDwellMs) {
            val last = lastFarSentAt
            if (last == null || now - last >= config.farCooldownMs) {
                state = State.FAR
                lastFarSentAt = now
                return Action.FAR
            }
            return null
        }

        if (state == State.FAR && !lost && avg != null && avg > farThresholdDbm + config.nearHysteresisDb) {
            state = State.NEAR
            belowSince = null
            return Action.NEAR
        }
        return null
    }
}

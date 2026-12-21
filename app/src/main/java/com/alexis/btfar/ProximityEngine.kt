package com.alexis.btfar

import kotlin.math.roundToInt

/*
 * Pure, clock-injected state machine (no Android classes) so it can be unit tested.
 *
 * - The level is the raw signal smoothed by [SignalFilter] or, with smoothing off, the mean of the
 *   last windowSize samples.
 * - FAR fires once the level has been below the threshold for about farDwellMs. With smoothing on,
 *   each second counts for as many points as there are dB below the threshold (or takes as many
 *   away above it): clearly gone is quick, hovering around the threshold is slow, and one stray
 *   value neither starts nor cancels a departure. With smoothing off, the delay is exact and any
 *   value above the threshold restarts it.
 * - Nothing is received from a device out of range, so silence for lostAfterMs counts too, but only
 *   if the signal was already fading (halfway between both limits). Seen on a real headset: with
 *   the phone idle it can stay silent for more than 10 s at less than 1 m, which must not
 *   disconnect it.
 * - FAR is rate limited to one send per farCooldownMs. While the cooldown blocks it, the
 *   condition stays pending and is retried on the next tick.
 * - NEAR fires only after a FAR, when the level climbs above threshold + nearHysteresisDb
 *   (default -85 -> -75 dBm), confirmed the same way with smoothing on.
 *
 * All times are monotonic milliseconds (SystemClock.elapsedRealtime in the service).
 */
data class EngineConfig(
    val smoothing: Smoothing = Smoothing.NORMAL,
    /** Only used with [smoothing] off. */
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

    /** When [state] was last entered, to give a disconnection time to show. */
    var stateSince = startedAt
        private set

    private val filter = SignalFilter()
    private val window = ArrayDeque<Int>()
    private var lastSampleAt: Long? = null
    private var lastTickAt: Long? = null
    private var lastFarSentAt: Long? = null

    /** Points in favour of leaving the current state, in dB x seconds. */
    private var evidence = 0.0

    fun onSample(rssi: Int, now: Long) {
        // Samples older than the loss delay no longer describe the current distance
        if (isLost(now)) {
            window.clear()
            filter.reset()
        }
        // Both are always fed, so switching the smoothing on or off takes effect at once
        filter.add(rssi, now, config.smoothing)
        window.addLast(rssi)
        while (window.size > config.windowSize) window.removeFirst()
        lastSampleAt = now
    }

    /** Current level in dBm, null before the first sample. */
    fun level(): Int? {
        if (config.smoothing != Smoothing.OFF) return filter.level?.roundToInt()
        // The window size may have been reduced since the last sample
        val values = window.toList().takeLast(config.windowSize)
        return if (values.isEmpty()) null else values.average().roundToInt()
    }

    fun isLost(now: Long): Boolean = now - (lastSampleAt ?: startedAt) >= config.lostAfterMs

    /** Evaluates the rules at [now]; returns the broadcast to send, if any. */
    fun tick(now: Long, farThresholdDbm: Int): Action? {
        // A late tick (sleeping phone) must not decide alone from one old level
        val seconds = (now - (lastTickAt ?: now)).coerceAtMost(MAX_STEP_MS) / 1000.0
        lastTickAt = now
        val level = level() ?: return null
        val nearLimit = farThresholdDbm + config.nearHysteresisDb
        return if (state == State.FAR) tickFar(level, nearLimit, now, seconds) else tickNear(level, farThresholdDbm, nearLimit, now, seconds)
    }

    private fun tickNear(level: Int, farLimit: Int, nearLimit: Int, now: Long, seconds: Double): Action? {
        val needed = MARGIN_DB * config.farDwellMs / 1000.0 * config.smoothing.delayFactor
        val silentFor = now - (lastSampleAt ?: startedAt)
        if (isLost(now)) {
            val fading = level < (farLimit + nearLimit) / 2
            evidence = if (fading && silentFor >= config.farDwellMs) needed else 0.0
        } else {
            collect(farLimit - level, seconds, needed)
        }
        // The tolerance absorbs rounding: ten steps of one second are exactly ten seconds
        if (evidence < needed - 1e-6) return null
        if (lastFarSentAt.let { it != null && now - it < config.farCooldownMs }) return null
        lastFarSentAt = now
        return enter(State.FAR, Action.FAR, now)
    }

    private fun tickFar(level: Int, nearLimit: Int, now: Long, seconds: Double): Action? {
        if (isLost(now)) {
            evidence = 0.0
            return null
        }
        if (config.smoothing == Smoothing.OFF) return if (level > nearLimit) enter(State.NEAR, Action.NEAR, now) else null
        val needed = NEAR_POINTS * config.smoothing.delayFactor
        collect(level - nearLimit, seconds, needed)
        return if (evidence < needed - 1e-6) null else enter(State.NEAR, Action.NEAR, now)
    }

    private fun collect(beyondDb: Int, seconds: Double, max: Double) {
        evidence = when {
            config.smoothing != Smoothing.OFF -> evidence + beyondDb.coerceIn(-MAX_DB, MAX_DB) * seconds
            beyondDb > 0 -> evidence + MARGIN_DB * seconds
            else -> 0.0
        }.coerceIn(0.0, max)
    }

    /**
     * Leaves FAR without a NEAR: the device turned out to be still (or again) connected, so the
     * departure must be able to fire again. The cooldown still applies.
     */
    fun rearm(now: Long) {
        if (state != State.FAR) return
        state = State.NEAR
        stateSince = now
        evidence = 0.0
    }

    private fun enter(next: State, action: Action, now: Long): Action {
        state = next
        stateSince = now
        evidence = 0.0
        return action
    }

    private companion object {
        /** Level beyond the limit for which the delay chosen by the user is exact. */
        const val MARGIN_DB = 6
        /** More than this beyond the limit does not count more, so that no single value decides. */
        const val MAX_DB = 8
        /** Three seconds at [MAX_DB] above the near limit. */
        const val NEAR_POINTS = 24
        const val MAX_STEP_MS = 2_000L
    }
}

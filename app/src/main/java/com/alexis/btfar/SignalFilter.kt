package com.alexis.btfar

/*
 * How much the signal is smoothed. [delayFactor] stretches the time needed to confirm a departure
 * or a return. Both levels were compared on simulated signals (see SmoothingTest).
 */
enum class Smoothing(
    val label: String,
    val medianSpanMs: Long,
    /** Noise left after the median, in dB squared. */
    val noiseVariance: Double,
    /** How much the real level may wander in one second, in dB squared. */
    val walkVariancePerS: Double,
    val delayFactor: Double,
) {
    OFF("Aucun", 3_000, 16.0, 4.0, 1.0),
    NORMAL("Normal", 3_000, 16.0, 4.0, 1.0),
    STRONG("Fort", 5_000, 25.0, 2.0, 1.33),
}

/*
 * Smooths the raw signal in two stages, both in real time units because samples come irregularly
 * (a few per second with the screen on, about one per second with it off):
 *
 * - a median over the last seconds drops the short fades caused by reflections and by a hand or a
 *   body in the way, which a mean would spread over several samples;
 * - a one-dimensional Kalman filter then follows the level. It trusts a new value more when time has
 *   passed, or when it knows little yet, so it starts at once and still keeps up with someone walking.
 */
class SignalFilter {
    private val recent = ArrayDeque<Pair<Long, Int>>()
    private var variance = 0.0
    private var lastAt = 0L

    /** Values added since the median is complete. */
    private var seen = 0

    var level: Double? = null
        private set

    fun add(rssi: Int, now: Long, smoothing: Smoothing) {
        recent.addLast(now to rssi)
        // A connected headset may only be heard every 5 to 10 s: below three values, a median drops nothing
        while (recent.size > MIN_VALUES && now - recent.first().first > smoothing.medianSpanMs) recent.removeFirst()
        val sorted = recent.map { it.second }.sorted()
        val measured = (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2.0

        val previous = level
        // The first values are not trusted one by one: the level starts from their median
        if (previous == null || recent.size < MIN_VALUES || ++seen == 1) {
            level = measured
            variance = smoothing.noiseVariance
        } else {
            variance += smoothing.walkVariancePerS * (now - lastAt) / 1000.0
            val gain = variance / (variance + smoothing.noiseVariance)
            level = previous + gain * (measured - previous)
            variance *= 1 - gain
        }
        lastAt = now
    }

    fun reset() {
        recent.clear()
        seen = 0
        level = null
    }

    companion object {
        const val MIN_VALUES = 3
    }
}

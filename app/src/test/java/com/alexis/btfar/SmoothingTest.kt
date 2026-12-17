package com.alexis.btfar

import com.alexis.btfar.ProximityEngine.Action
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random
import kotlin.random.asJavaRandom

/*
 * Compares the filter with the plain mean on simulated walks. The noise imitates what was measured
 * with a real headset kept within reach: a slow drift when the body moves, and short deep fades.
 */
class SmoothingTest {
    private val far = -79
    private val near = -67
    private val normal = EngineConfig(nearHysteresisDb = near - far)
    private val plain = normal.copy(smoothing = Smoothing.OFF)
    private val strong = normal.copy(smoothing = Smoothing.STRONG)

    /** Ticks every second for [seconds], with [rate] samples per second around [truth]. */
    private fun simulate(config: EngineConfig, seed: Int, seconds: Int, rate: Int, away: Boolean = false, truth: (Double) -> Double): List<Pair<Int, Action>> {
        val random = Random(seed).asJavaRandom()
        val e = ProximityEngine(0, config, if (away) ProximityEngine.State.FAR else ProximityEngine.State.UNKNOWN)
        val out = mutableListOf<Pair<Int, Action>>()
        var drift = 0.0
        for (i in 0 until seconds * rate) {
            val now = i * 1000L / rate
            drift = drift * Math.pow(0.6, 1.0 / rate) + random.nextGaussian() * 3.0 / Math.sqrt(rate.toDouble())
            val fade = if (random.nextDouble() < 0.12) 8 + random.nextDouble() * 12 else 0.0
            e.onSample((truth(now / 1000.0) + drift + random.nextGaussian() * 2 - fade).toInt(), now)
            if (i % rate == 0) e.tick(now, far)?.let { out += (now / 1000).toInt() to it }
        }
        return out
    }

    /** Wrong decisions over ten simulated hours at a steady [level]. */
    private fun wrong(config: EngineConfig, rate: Int, level: Double, away: Boolean) =
        (1..20).sumOf { simulate(config, it, 1800, rate, away) { level }.size }

    /** Mean delay to react to a 10 s walk between [from] and [to] starting at 30 s. */
    private fun delay(config: EngineConfig, rate: Int, from: Double, to: Double, away: Boolean): Double =
        (1..100).map { seed ->
            simulate(config, seed, 120, rate, away) { t -> from + (to - from) * ((t - 30) / 10).coerceIn(0.0, 1.0) }
                .first { it.first >= 30 }.first - 30
        }.average()

    @Test fun smoothingAvoidsWrongDecisionsWithoutBeingSlowToLeave() {
        for (rate in listOf(1, 3)) {
            fun report(c: EngineConfig) = listOf(
                wrong(c, rate, far + 4.0, away = false).toDouble(), wrong(c, rate, near - 4.0, away = true).toDouble(),
                delay(c, rate, -55.0, -90.0, away = false), delay(c, rate, -90.0, -55.0, away = true),
            )
            val (p, n, s) = listOf(plain, normal, strong).map(::report)
            println("SIM $rate/s: wrong departures, wrong returns, delay to leave, delay to return: $p / $n / $s")
            assertTrue("departures", n[0] <= p[0] / 2 && s[0] <= n[0])
            assertTrue("returns", n[1] <= p[1] / 2 && s[1] <= n[1])
            assertTrue("leaving is hardly slower", n[2] <= p[2] + 2)
            assertTrue("strong stays usable", s[2] <= p[2] + 6 && s[3] <= p[3] + 10)
        }
    }

    /** Samples of the real headset kept within reach, with the deep fades that were recorded. */
    @Test fun aFadeBarelyMovesTheLevel() {
        val filter = SignalFilter()
        listOf(-49, -48, -50, -49, -66, -49, -50).forEachIndexed { i, v -> filter.add(v, i * 300L, Smoothing.NORMAL) }
        assertEquals(-49.0, filter.level!!, 1.0)
    }
}
